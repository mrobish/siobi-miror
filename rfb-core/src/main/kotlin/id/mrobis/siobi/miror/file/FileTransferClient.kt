package id.mrobis.siobi.miror.file

import id.mrobis.siobi.miror.update.JsonValue
import id.mrobis.siobi.miror.update.MinimalJsonParser
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.withLock

/** Satu entri berkas/folder di server. [modified] = epoch milidetik. */
data class RemoteEntry(
    val name: String,
    val size: Long,
    val isDir: Boolean,
    val modified: Long
)

/** Akar virtual yang diekspos server, mis. "Dokumen". */
data class RemoteRoot(val name: String)

data class DownloadResult(val name: String, val size: Long)

/** Kesalahan transfer berkas; [message] siap ditampilkan (Bahasa Indonesia). */
open class FileTransferException(message: String, cause: Throwable? = null) :
    IOException(message, cause)

/** Server file tidak terjangkau / tidak menjawab (port 5911 mati). */
class FileTransferUnavailableException(cause: Throwable? = null) :
    FileTransferException(MESSAGE, cause) {
    companion object {
        const val MESSAGE =
            "Akses file mati di server. Hidupkan saat pemasangan Veil Defender."
    }
}

/** Transfer dibatalkan pengguna lewat [FileTransferClient.cancelActiveTransfer]. */
class FileTransferCancelledException :
    FileTransferException("Transfer dibatalkan.")

/**
 * Framing protokol transfer berkas:
 * [4 byte big-endian panjang header][header JSON UTF-8][payload biner].
 * Panjang payload dinyatakan field "payload" pada header.
 */
object FileTransferFraming {
    const val MAX_HEADER_BYTES = 1 * 1024 * 1024
    const val MAX_PAYLOAD_BYTES = 16 * 1024 * 1024

    class Frame(val header: JsonValue.JsonObject, val payload: ByteArray) {
        val op: String get() = header.stringOrNull("op").orEmpty()
        val id: Int get() = header.longOrNull("id")?.toInt() ?: 0
    }

    /** Tulis satu frame. [fields] berurutan; nilai String/Long/Int/Boolean/null. */
    fun writeFrame(
        out: DataOutputStream,
        fields: List<Pair<String, Any?>>,
        payload: ByteArray? = null,
        payloadOffset: Int = 0,
        payloadLength: Int = payload?.size ?: 0
    ) {
        val all = if (payloadLength > 0 || fields.none { it.first == "payload" }) {
            fields + ("payload" to payloadLength)
        } else {
            fields
        }
        val headerBytes = buildJsonObject(all).toByteArray(Charsets.UTF_8)
        out.writeInt(headerBytes.size)
        out.write(headerBytes)
        if (payload != null && payloadLength > 0) {
            out.write(payload, payloadOffset, payloadLength)
        }
        out.flush()
    }

    fun readFrame(input: DataInputStream): Frame {
        val headerLength = input.readInt()
        if (headerLength <= 0 || headerLength > MAX_HEADER_BYTES) {
            throw FileTransferException("Header transfer berkas tidak valid dari server.")
        }
        val headerBytes = ByteArray(headerLength)
        input.readFully(headerBytes)
        val parsed = try {
            MinimalJsonParser.parse(String(headerBytes, Charsets.UTF_8))
        } catch (e: IllegalArgumentException) {
            throw FileTransferException("Header transfer berkas tidak valid dari server.", e)
        }
        val header = parsed as? JsonValue.JsonObject
            ?: throw FileTransferException("Header transfer berkas tidak valid dari server.")
        val payloadLength = (header.longOrNull("payload") ?: 0L).toInt()
        if (payloadLength < 0 || payloadLength > MAX_PAYLOAD_BYTES) {
            throw FileTransferException("Payload transfer berkas terlalu besar dari server.")
        }
        val payload = ByteArray(payloadLength)
        if (payloadLength > 0) input.readFully(payload)
        return Frame(header, payload)
    }

    internal fun buildJsonObject(fields: List<Pair<String, Any?>>): String {
        val sb = StringBuilder("{")
        fields.forEachIndexed { index, (key, value) ->
            if (index > 0) sb.append(',')
            sb.append('"').append(escapeJson(key)).append("\":")
            when (value) {
                null -> sb.append("null")
                is String -> sb.append('"').append(escapeJson(value)).append('"')
                is Boolean, is Int, is Long -> sb.append(value.toString())
                else -> throw IllegalArgumentException("Tipe field JSON tidak didukung: $key")
            }
        }
        return sb.append('}').toString()
    }

    internal fun escapeJson(value: String): String {
        val sb = StringBuilder(value.length)
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u%04x".format(ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        return sb.toString()
    }
}

/**
 * Klien transfer berkas Siobi Miror (port tetap [DEFAULT_PORT], terpisah dari RFB).
 *
 * API blocking: panggil dari thread IO. Satu operasi berjalan pada satu waktu;
 * [cancelActiveTransfer] aman dipanggil dari thread lain saat download/upload berjalan.
 * Jalur virtual: segmen pertama nama root, mis. "Dokumen/sub/berkas.txt";
 * "" atau "/" = daftar root.
 */
class FileTransferClient(
    private val host: String,
    private val password: String?,
    private val port: Int = DEFAULT_PORT,
    private val connectTimeoutMs: Int = 5_000,
    private val readTimeoutMs: Int = 60_000
) {
    companion object {
        const val DEFAULT_PORT = 5911
        const val MAX_CHUNK_BYTES = 64 * 1024
        private const val PROTOCOL_VERSION = 1
        private const val CANCEL_DRAIN_TIMEOUT_MS = 3_000
    }

    private val opLock = ReentrantLock()
    private val writeLock = ReentrantLock()
    private val nextId = AtomicInteger(1)
    private val cancelledIds: MutableSet<Int> = ConcurrentHashMap.newKeySet()

    @Volatile
    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: DataOutputStream? = null

    @Volatile
    private var activeTransferId: Int = 0

    @Volatile
    var roots: List<RemoteRoot> = emptyList()
        private set

    val isConnected: Boolean get() = socket?.let { it.isConnected && !it.isClosed } == true

    /**
     * Sambungkan + autentikasi HMAC-SHA256(kata sandi, nonce server).
     * @throws FileTransferUnavailableException bila port mati/timeout.
     * @throws FileTransferException bila server menolak (pesan dari server).
     */
    fun connect() {
        opLock.withLock {
            check(!isConnected) { "Sudah tersambung." }
            val sock = Socket()
            try {
                sock.tcpNoDelay = true
                sock.connect(InetSocketAddress(host, port), connectTimeoutMs)
            } catch (e: ConnectException) {
                closeQuietly(sock)
                throw FileTransferUnavailableException(e)
            } catch (e: SocketTimeoutException) {
                closeQuietly(sock)
                throw FileTransferUnavailableException(e)
            } catch (e: IOException) {
                closeQuietly(sock)
                throw FileTransferUnavailableException(e)
            }
            socket = sock
            input = DataInputStream(BufferedInputStream(sock.getInputStream()))
            output = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))
            try {
                sock.soTimeout = readTimeoutMs
                val hello = readFrameOrUnavailable()
                if (hello.op == "error") throw serverError(hello)
                if (hello.op != "hello") {
                    throw FileTransferUnavailableException()
                }
                val version = hello.header.longOrNull("version")?.toInt()
                if (version != null && version != PROTOCOL_VERSION) {
                    throw FileTransferException(
                        "Versi akses file server ($version) tidak didukung aplikasi ini."
                    )
                }
                val nonceB64 = hello.header.stringOrNull("nonce")
                    ?: throw FileTransferException("Server tidak mengirim nonce autentikasi.")
                val nonce = try {
                    Base64.getDecoder().decode(nonceB64)
                } catch (e: IllegalArgumentException) {
                    throw FileTransferException("Nonce autentikasi dari server tidak valid.", e)
                }
                writeFrameLocked(
                    listOf("op" to "auth", "hmac" to hmacHex(password.orEmpty(), nonce))
                )
                val reply = readFrameOrUnavailable()
                when (reply.op) {
                    "auth-ok" -> {
                        roots = reply.header.arrayOrNull("roots").orEmpty().mapNotNull { item ->
                            (item as? JsonValue.JsonObject)
                                ?.stringOrNull("name")
                                ?.takeIf { it.isNotBlank() }
                                ?.let { RemoteRoot(it) }
                        }
                    }
                    "error" -> throw serverError(reply)
                    else -> throw FileTransferException(
                        "Jawaban autentikasi tidak dikenal dari server."
                    )
                }
            } catch (e: FileTransferException) {
                close()
                throw e
            } catch (e: IOException) {
                close()
                throw FileTransferUnavailableException(e)
            }
        }
    }

    /** Daftar isi [path]; "" atau "/" untuk daftar root. */
    fun list(path: String): List<RemoteEntry> = opLock.withLock {
        ensureConnected()
        val id = nextId.getAndIncrement()
        writeFrameLocked(listOf("op" to "list", "id" to id, "path" to path))
        val frame = awaitFrame(id)
        if (frame.op == "error") throw serverError(frame)
        if (frame.op != "list-result") {
            throw FileTransferException("Jawaban daftar berkas tidak dikenal dari server.")
        }
        frame.header.arrayOrNull("entries").orEmpty().mapNotNull { item ->
            val obj = item as? JsonValue.JsonObject ?: return@mapNotNull null
            val name = obj.stringOrNull("name")?.takeIf { it.isNotEmpty() }
                ?: return@mapNotNull null
            RemoteEntry(
                name = name,
                size = obj.longOrNull("size") ?: 0L,
                isDir = obj.booleanOrNull("isDir") ?: false,
                modified = obj.longOrNull("modified") ?: 0L
            )
        }
    }

    /**
     * Unduh [path] ke [sink] (tidak ditutup di sini).
     * [onProgress] dipanggil dari thread pemanggil: (byte diterima, total).
     */
    fun download(
        path: String,
        sink: OutputStream,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> }
    ): DownloadResult = opLock.withLock {
        ensureConnected()
        val id = nextId.getAndIncrement()
        activeTransferId = id
        try {
            writeFrameLocked(listOf("op" to "download", "id" to id, "path" to path))
            var total = -1L
            var name = path.substringAfterLast('/')
            var received = 0L
            while (true) {
                val frame = try {
                    awaitFrame(id)
                } catch (e: FileTransferException) {
                    // Setelah cancel, server mungkin berhenti tanpa frame penutup
                    // atau menutup sambungan: laporkan batal, bukan galat server.
                    if (cancelledIds.contains(id)) {
                        close()
                        throw FileTransferCancelledException()
                    }
                    throw e
                }
                when (frame.op) {
                    "download-start" -> {
                        total = frame.header.longOrNull("size") ?: -1L
                        name = frame.header.stringOrNull("name")?.takeIf { it.isNotBlank() } ?: name
                        onProgress(0L, total)
                    }
                    "chunk" -> {
                        if (!cancelledIds.contains(id)) {
                            sink.write(frame.payload)
                            received += frame.payload.size
                            onProgress(received, total)
                        }
                        // Bila dibatalkan: payload dibuang sampai frame penutup
                        // agar aliran tetap sinkron untuk operasi berikutnya.
                    }
                    "download-end" -> {
                        if (cancelledIds.contains(id)) throw FileTransferCancelledException()
                        sink.flush()
                        onProgress(received, if (total >= 0) total else received)
                        return@withLock DownloadResult(name, received)
                    }
                    "error" -> {
                        if (cancelledIds.contains(id)) throw FileTransferCancelledException()
                        throw serverError(frame)
                    }
                    else -> throw FileTransferException(
                        "Jawaban unduhan tidak dikenal dari server."
                    )
                }
            }
            @Suppress("UNREACHABLE_CODE")
            throw FileTransferException("Unduhan terputus.")
        } finally {
            activeTransferId = 0
            cancelledIds.remove(id)
            restoreReadTimeout()
        }
    }

    /**
     * Unggah tepat [size] byte dari [source] (tidak ditutup di sini) ke [path].
     * @throws FileTransferException pesan server bila berkas sudah ada dan
     *         [overwrite] false, atau kegagalan lain.
     */
    fun upload(
        path: String,
        size: Long,
        overwrite: Boolean,
        source: InputStream,
        onProgress: (done: Long, total: Long) -> Unit = { _, _ -> }
    ): Unit = opLock.withLock {
        ensureConnected()
        require(size >= 0) { "Ukuran berkas tidak valid." }
        val id = nextId.getAndIncrement()
        activeTransferId = id
        try {
            writeFrameLocked(
                listOf(
                    "op" to "upload-start", "id" to id, "path" to path,
                    "size" to size, "overwrite" to overwrite
                )
            )
            val ready = awaitFrame(id)
            if (ready.op == "error") throw serverError(ready)
            if (ready.op != "upload-ready") {
                throw FileTransferException("Jawaban unggahan tidak dikenal dari server.")
            }
            val buffer = ByteArray(MAX_CHUNK_BYTES)
            var sent = 0L
            onProgress(0L, size)
            while (sent < size) {
                if (cancelledIds.contains(id)) {
                    throw FileTransferCancelledException()
                }
                val want = minOf(buffer.size.toLong(), size - sent).toInt()
                val read = source.read(buffer, 0, want)
                if (read < 0) {
                    runCatching { writeFrameLocked(listOf("op" to "cancel", "id" to id)) }
                    throw FileTransferException(
                        "Berkas sumber berubah saat diunggah, unggahan dibatalkan."
                    )
                }
                if (read == 0) continue
                writeFrameLocked(
                    listOf("op" to "chunk", "id" to id, "offset" to sent),
                    payload = buffer, payloadLength = read
                )
                sent += read
                onProgress(sent, size)
            }
            if (cancelledIds.contains(id)) throw FileTransferCancelledException()
            writeFrameLocked(listOf("op" to "upload-end", "id" to id))
            val done = awaitFrame(id)
            when (done.op) {
                "ok" -> onProgress(size, size)
                "error" -> {
                    if (cancelledIds.contains(id)) throw FileTransferCancelledException()
                    throw serverError(done)
                }
                else -> throw FileTransferException(
                    "Jawaban akhir unggahan tidak dikenal dari server."
                )
            }
        } catch (e: FileTransferException) {
            if (e !is FileTransferCancelledException && cancelledIds.contains(id)) {
                close()
                throw FileTransferCancelledException()
            }
            throw e
        } finally {
            activeTransferId = 0
            cancelledIds.remove(id)
            restoreReadTimeout()
        }
    }

    fun mkdir(path: String) = simpleOp("mkdir", path)

    fun delete(path: String) = simpleOp("delete", path)

    private fun simpleOp(op: String, path: String): Unit = opLock.withLock {
        ensureConnected()
        val id = nextId.getAndIncrement()
        writeFrameLocked(listOf("op" to op, "id" to id, "path" to path))
        val frame = awaitFrame(id)
        when (frame.op) {
            "ok" -> Unit
            "error" -> throw serverError(frame)
            else -> throw FileTransferException("Jawaban server tidak dikenal.")
        }
    }

    /**
     * Batalkan download/upload yang sedang berjalan. Aman dari thread lain.
     * Download: frame cancel dikirim, sisa chunk dibuang sampai penutup.
     * Upload: pengiriman chunk berhenti dan frame cancel dikirim; server
     * membuang berkas sebagian. Frame balasan sisa (id lama) diabaikan
     * operasi berikutnya.
     */
    fun cancelActiveTransfer() {
        val id = activeTransferId
        if (id == 0) return
        cancelledIds.add(id)
        // Persingkat timeout baca agar download yang dibatalkan tidak
        // menggantung bila server berhenti tanpa frame penutup.
        runCatching { socket?.soTimeout = CANCEL_DRAIN_TIMEOUT_MS }
        runCatching { writeFrameLocked(listOf("op" to "cancel", "id" to id)) }
    }

    fun close() {
        val sock = socket
        socket = null
        input = null
        output = null
        roots = emptyList()
        activeTransferId = 0
        if (sock != null) closeQuietly(sock)
    }

    // --- internal ---

    private fun ensureConnected() {
        if (!isConnected || input == null || output == null) {
            throw FileTransferUnavailableException()
        }
    }

    private fun restoreReadTimeout() {
        runCatching { socket?.soTimeout = readTimeoutMs }
    }

    private fun writeFrameLocked(
        fields: List<Pair<String, Any?>>,
        payload: ByteArray? = null,
        payloadLength: Int = payload?.size ?: 0
    ) {
        val out = output ?: throw FileTransferUnavailableException()
        writeLock.withLock {
            try {
                FileTransferFraming.writeFrame(out, fields, payload, 0, payloadLength)
            } catch (e: IOException) {
                if (e is FileTransferException) throw e
                throw FileTransferException("Sambungan akses file terputus dari server.", e)
            }
        }
    }

    private fun readFrameOrUnavailable(): FileTransferFraming.Frame {
        val inp = input ?: throw FileTransferUnavailableException()
        return try {
            FileTransferFraming.readFrame(inp)
        } catch (e: EOFException) {
            throw FileTransferUnavailableException(e)
        } catch (e: SocketTimeoutException) {
            throw FileTransferUnavailableException(e)
        }
    }

    /** Baca frame berikutnya untuk [id]; frame id lain (sisa cancel) dilewati. */
    private fun awaitFrame(id: Int): FileTransferFraming.Frame {
        val inp = input ?: throw FileTransferUnavailableException()
        while (true) {
            val frame = try {
                FileTransferFraming.readFrame(inp)
            } catch (e: EOFException) {
                close()
                throw FileTransferException("Sambungan akses file terputus dari server.", e)
            } catch (e: SocketTimeoutException) {
                throw FileTransferException(
                    "Server akses file tidak menjawab. Coba lagi.", e
                )
            } catch (e: IOException) {
                if (e is FileTransferException) throw e
                close()
                throw FileTransferException("Sambungan akses file terputus dari server.", e)
            }
            if (frame.id == id || frame.id == 0) return frame
            // Frame sisa operasi lama (mis. balasan cancel): payload sudah
            // terkonsumsi readFrame, aman dilewati.
        }
    }

    private fun serverError(frame: FileTransferFraming.Frame): FileTransferException {
        val message = frame.header.stringOrNull("message")?.takeIf { it.isNotBlank() }
            ?: "Server menolak permintaan akses file."
        return FileTransferException(message)
    }

    private fun closeQuietly(sock: Socket) {
        runCatching { sock.close() }
    }
}

/** HMAC-SHA256 hex huruf kecil; kunci kata sandi UTF-8, pesan nonce mentah. */
internal fun hmacHex(password: String, nonce: ByteArray): String {
    val keyBytes = password.toByteArray(Charsets.UTF_8)
    // Kunci kosong setara kunci satu byte nol pada HMAC (keduanya di-pad nol
    // sampai ukuran blok), dan SecretKeySpec menolak kunci kosong.
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(if (keyBytes.isEmpty()) byteArrayOf(0) else keyBytes, "HmacSHA256"))
    return mac.doFinal(nonce).joinToString("") { "%02x".format(it) }
}
