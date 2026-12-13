package id.mrobis.siobi.miror.file

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/**
 * Fake server ditulis manual (framing Data stream + JSON string) agar tidak
 * sekadar menguji codec klien melawan dirinya sendiri.
 */
class FileTransferClientTest {

    private class FakeServer(
        private val password: String = "rahasia",
        private val handler: (FakeConn) -> Unit
    ) : AutoCloseable {
        val serverSocket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val port: Int get() = serverSocket.localPort
        val failure = AtomicReference<Throwable?>(null)
        private val worker = thread(isDaemon = true) {
            try {
                serverSocket.accept().use { socket ->
                    handler(FakeConn(socket, password))
                }
            } catch (t: Throwable) {
                failure.set(t)
            }
        }

        fun joinAndRethrow() {
            worker.join(10_000)
            assertFalse("Fake server menggantung", worker.isAlive)
            failure.get()?.let { throw AssertionError("Fake server gagal", it) }
        }

        override fun close() {
            runCatching { serverSocket.close() }
        }
    }

    private class FakeConn(socket: Socket, private val password: String) {
        private val input = DataInputStream(socket.getInputStream())
        private val output = DataOutputStream(socket.getOutputStream())
        val nonce: ByteArray = ByteArray(32) { (it * 7 + 3).toByte() }

        class Frame(val header: String, val payload: ByteArray)

        fun send(headerJson: String, payload: ByteArray = ByteArray(0)) {
            val withPayload = if (payload.isNotEmpty() && !headerJson.contains("\"payload\"")) {
                headerJson.dropLast(1) + ",\"payload\":${payload.size}}"
            } else {
                headerJson
            }
            val headerBytes = withPayload.toByteArray(Charsets.UTF_8)
            output.writeInt(headerBytes.size)
            output.write(headerBytes)
            if (payload.isNotEmpty()) output.write(payload)
            output.flush()
        }

        fun receive(): Frame {
            val headerLength = input.readInt()
            val headerBytes = ByteArray(headerLength)
            input.readFully(headerBytes)
            val header = String(headerBytes, Charsets.UTF_8)
            val payloadLength = Regex("\"payload\"\\s*:\\s*(\\d+)")
                .find(header)?.groupValues?.get(1)?.toInt() ?: 0
            val payload = ByteArray(payloadLength)
            if (payloadLength > 0) input.readFully(payload)
            return Frame(header, payload)
        }

        /** Handshake standar; mengembalikan frame auth klien untuk diperiksa. */
        fun handshake(accept: Boolean = true): Frame {
            send(
                """{"op":"hello","version":1,"nonce":"${Base64.getEncoder().encodeToString(nonce)}"}"""
            )
            val auth = receive()
            if (accept) {
                send("""{"op":"auth-ok","roots":[{"name":"Dokumen"},{"name":"Unduhan"}]}""")
            } else {
                send("""{"op":"error","message":"Kata sandi salah."}""")
            }
            return auth
        }

        fun expectedHmac(): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(
                SecretKeySpec(password.toByteArray(Charsets.UTF_8), "HmacSHA256")
            )
            return mac.doFinal(nonce).joinToString("") { "%02x".format(it) }
        }
    }

    private fun client(port: Int, password: String? = "rahasia") =
        FileTransferClient("127.0.0.1", password, port = port, connectTimeoutMs = 3_000)

    @Test
    fun framingRoundtripWithBinaryPayloadAndUnicode() {
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        val payload = byteArrayOf(0, 1, 2, -1, 127, -128)
        FileTransferFraming.writeFrame(
            out,
            listOf("op" to "chunk", "id" to 7, "path" to "Dokumen/berkas \"aneh\" \\ é.txt"),
            payload
        )
        // Periksa bentuk kawat secara manual: 4 byte BE + JSON + payload.
        val raw = bytes.toByteArray()
        val headerLength = DataInputStream(ByteArrayInputStream(raw)).readInt()
        val headerJson = String(raw, 4, headerLength, Charsets.UTF_8)
        assertTrue(headerJson.contains("\"payload\":6"))
        assertTrue(headerJson.contains("\\\"aneh\\\""))
        assertArrayEquals(payload, raw.copyOfRange(4 + headerLength, raw.size))

        val frame = FileTransferFraming.readFrame(
            DataInputStream(ByteArrayInputStream(raw))
        )
        assertEquals("chunk", frame.op)
        assertEquals(7, frame.id)
        assertEquals(
            "Dokumen/berkas \"aneh\" \\ é.txt",
            frame.header.stringOrNull("path")
        )
        assertArrayEquals(payload, frame.payload)
    }

    @Test
    fun authHmacAndListParse() {
        FakeServer { conn ->
            val auth = conn.handshake()
            assertTrue(auth.header.contains("\"op\":\"auth\""))
            assertTrue(
                "HMAC klien salah: ${auth.header}",
                auth.header.contains("\"hmac\":\"${conn.expectedHmac()}\"")
            )
            val list = conn.receive()
            assertTrue(list.header.contains("\"op\":\"list\""))
            assertTrue(list.header.contains("\"path\":\"Dokumen/sub\""))
            val id = Regex("\"id\"\\s*:\\s*(\\d+)").find(list.header)!!.groupValues[1]
            conn.send(
                """{"op":"list-result","id":$id,"path":"Dokumen/sub","entries":[""" +
                    """{"name":"laporan.pdf","size":123456,"isDir":false,"modified":1734000000000},""" +
                    """{"name":"Foto","size":0,"isDir":true,"modified":1734000001000}]}"""
            )
        }.use { server ->
            val c = client(server.port)
            c.connect()
            assertEquals(listOf("Dokumen", "Unduhan"), c.roots.map { it.name })
            val entries = c.list("Dokumen/sub")
            assertEquals(2, entries.size)
            assertEquals(RemoteEntry("laporan.pdf", 123456L, false, 1734000000000L), entries[0])
            assertEquals(RemoteEntry("Foto", 0L, true, 1734000001000L), entries[1])
            c.close()
            server.joinAndRethrow()
        }
    }

    @Test
    fun authRejectedSurfacesServerMessage() {
        FakeServer { conn -> conn.handshake(accept = false) }.use { server ->
            try {
                client(server.port, password = "salah").connect()
                fail("Seharusnya gagal autentikasi")
            } catch (e: FileTransferException) {
                assertEquals("Kata sandi salah.", e.message)
            }
            server.joinAndRethrow()
        }
    }

    @Test
    fun connectionRefusedGivesUnavailableMessage() {
        val port = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { it.localPort }
        try {
            client(port).connect()
            fail("Seharusnya tidak terjangkau")
        } catch (e: FileTransferUnavailableException) {
            assertEquals(
                "Akses file mati di server. Hidupkan saat pemasangan Veil Defender.",
                e.message
            )
        }
    }

    @Test
    fun downloadChunksWithProgress() {
        val data = ByteArray(150_000) { (it % 251).toByte() }
        FakeServer { conn ->
            conn.handshake()
            val req = conn.receive()
            assertTrue(req.header.contains("\"op\":\"download\""))
            assertTrue(req.header.contains("\"path\":\"Dokumen/besar.bin\""))
            val id = Regex("\"id\"\\s*:\\s*(\\d+)").find(req.header)!!.groupValues[1]
            conn.send("""{"op":"download-start","id":$id,"size":${data.size},"name":"besar.bin"}""")
            var offset = 0
            while (offset < data.size) {
                val len = minOf(64 * 1024, data.size - offset)
                conn.send(
                    """{"op":"chunk","id":$id,"offset":$offset}""",
                    data.copyOfRange(offset, offset + len)
                )
                offset += len
            }
            conn.send("""{"op":"download-end","id":$id}""")
        }.use { server ->
            val c = client(server.port)
            c.connect()
            val sink = ByteArrayOutputStream()
            val progress = mutableListOf<Pair<Long, Long>>()
            val result = c.download("Dokumen/besar.bin", sink) { done, total ->
                progress.add(done to total)
            }
            assertEquals("besar.bin", result.name)
            assertEquals(data.size.toLong(), result.size)
            assertArrayEquals(data, sink.toByteArray())
            assertEquals(0L to data.size.toLong(), progress.first())
            assertEquals(data.size.toLong() to data.size.toLong(), progress.last())
            c.close()
            server.joinAndRethrow()
        }
    }

    @Test
    fun uploadChunksAndOverwriteFlag() {
        val data = ByteArray(70_000) { (255 - it % 256).toByte() }
        val received = ByteArrayOutputStream()
        FakeServer { conn ->
            conn.handshake()
            val start = conn.receive()
            assertTrue(start.header.contains("\"op\":\"upload-start\""))
            assertTrue(start.header.contains("\"path\":\"Dokumen/naik.bin\""))
            assertTrue(start.header.contains("\"size\":${data.size}"))
            assertTrue(start.header.contains("\"overwrite\":true"))
            val id = Regex("\"id\"\\s*:\\s*(\\d+)").find(start.header)!!.groupValues[1]
            conn.send("""{"op":"upload-ready","id":$id}""")
            while (true) {
                val frame = conn.receive()
                when {
                    frame.header.contains("\"op\":\"chunk\"") -> {
                        assertTrue(frame.payload.size <= 64 * 1024)
                        received.write(frame.payload)
                    }
                    frame.header.contains("\"op\":\"upload-end\"") -> {
                        conn.send("""{"op":"ok","id":$id}""")
                        break
                    }
                    else -> fail("Frame tak terduga: ${frame.header}")
                }
            }
        }.use { server ->
            val c = client(server.port)
            c.connect()
            val progress = mutableListOf<Pair<Long, Long>>()
            c.upload(
                "Dokumen/naik.bin", data.size.toLong(), overwrite = true,
                ByteArrayInputStream(data)
            ) { done, total -> progress.add(done to total) }
            assertEquals(data.size.toLong() to data.size.toLong(), progress.last())
            c.close()
            server.joinAndRethrow()
            assertArrayEquals(data, received.toByteArray())
        }
    }

    @Test
    fun uploadExistsWithoutOverwriteSurfacesErrorAndSendsNoChunks() {
        FakeServer { conn ->
            conn.handshake()
            val start = conn.receive()
            assertTrue(start.header.contains("\"overwrite\":false"))
            val id = Regex("\"id\"\\s*:\\s*(\\d+)").find(start.header)!!.groupValues[1]
            conn.send(
                """{"op":"error","id":$id,"message":"Berkas sudah ada di server."}"""
            )
            // Klien tidak boleh mengirim chunk setelah error ini; operasi
            // berikutnya (list) membuktikan aliran tetap sinkron.
            val list = conn.receive()
            assertTrue(list.header.contains("\"op\":\"list\""))
            val listId = Regex("\"id\"\\s*:\\s*(\\d+)").find(list.header)!!.groupValues[1]
            conn.send("""{"op":"list-result","id":$listId,"path":"","entries":[]}""")
        }.use { server ->
            val c = client(server.port)
            c.connect()
            try {
                c.upload(
                    "Dokumen/ada.txt", 3L, overwrite = false,
                    ByteArrayInputStream("abc".toByteArray())
                )
                fail("Seharusnya ditolak karena sudah ada")
            } catch (e: FileTransferException) {
                assertEquals("Berkas sudah ada di server.", e.message)
            }
            assertTrue(c.list("").isEmpty())
            c.close()
            server.joinAndRethrow()
        }
    }

    @Test
    fun mkdirDeleteAndServerError() {
        FakeServer { conn ->
            conn.handshake()
            val mkdir = conn.receive()
            assertTrue(mkdir.header.contains("\"op\":\"mkdir\""))
            assertTrue(mkdir.header.contains("\"path\":\"Dokumen/Baru\""))
            var id = Regex("\"id\"\\s*:\\s*(\\d+)").find(mkdir.header)!!.groupValues[1]
            conn.send("""{"op":"ok","id":$id}""")

            val delete = conn.receive()
            assertTrue(delete.header.contains("\"op\":\"delete\""))
            id = Regex("\"id\"\\s*:\\s*(\\d+)").find(delete.header)!!.groupValues[1]
            conn.send("""{"op":"error","id":$id,"message":"Berkas sedang dipakai."}""")
        }.use { server ->
            val c = client(server.port)
            c.connect()
            c.mkdir("Dokumen/Baru")
            try {
                c.delete("Dokumen/terkunci.txt")
                fail("Seharusnya error dari server")
            } catch (e: FileTransferException) {
                assertEquals("Berkas sedang dipakai.", e.message)
            }
            c.close()
            server.joinAndRethrow()
        }
    }

    @Test
    fun cancelDownloadStopsAndConnectionStaysUsable() {
        val firstChunkSent = CountDownLatch(1)
        FakeServer { conn ->
            conn.handshake()
            val req = conn.receive()
            val id = Regex("\"id\"\\s*:\\s*(\\d+)").find(req.header)!!.groupValues[1]
            conn.send("""{"op":"download-start","id":$id,"size":1000000,"name":"lama.bin"}""")
            conn.send("""{"op":"chunk","id":$id,"offset":0}""", ByteArray(1024))
            firstChunkSent.countDown()
            // Tunggu frame cancel dari klien, lalu tutup transfer dengan error.
            val cancel = conn.receive()
            assertTrue(cancel.header.contains("\"op\":\"cancel\""))
            assertTrue(cancel.header.contains("\"id\":$id"))
            conn.send("""{"op":"error","id":$id,"message":"Dibatalkan server."}""")
            // Operasi berikutnya harus tetap jalan pada koneksi yang sama.
            val list = conn.receive()
            val listId = Regex("\"id\"\\s*:\\s*(\\d+)").find(list.header)!!.groupValues[1]
            conn.send("""{"op":"list-result","id":$listId,"path":"","entries":[]}""")
        }.use { server ->
            val c = client(server.port)
            c.connect()
            val canceller = thread(isDaemon = true) {
                if (firstChunkSent.await(5, TimeUnit.SECONDS)) {
                    // Beri klien kesempatan membaca chunk pertama.
                    Thread.sleep(100)
                    c.cancelActiveTransfer()
                }
            }
            try {
                c.download("Dokumen/lama.bin", ByteArrayOutputStream())
                fail("Seharusnya dibatalkan")
            } catch (e: FileTransferCancelledException) {
                // diharapkan
            }
            canceller.join(5_000)
            assertTrue(c.list("").isEmpty())
            c.close()
            server.joinAndRethrow()
        }
    }
}
