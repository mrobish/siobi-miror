package id.mrobis.siobi.miror.rfb

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Collections
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.Deflater
import kotlin.concurrent.thread

data class RecordedPointerEvent(val buttonMask: Int, val x: Int, val y: Int)
data class RecordedKeyEvent(val keySym: Int, val down: Boolean)
data class RecordedUpdateRequest(val incremental: Boolean, val x: Int, val y: Int, val w: Int, val h: Int)

/**
 * Server RFB palsu lokal berbasis TCP loopback untuk uji integrasi end-to-end.
 */
class FakeRfbServer(
    private val serverVersion: RfbVersion = RfbVersion.V3_8,
    private val offeredSecurity: List<RfbSecurityType> = listOf(RfbSecurityType.NONE),
    private val expectedPassword: String? = null,
    private val desktopName: String = "Laptop-Bos",
    private val initialWidth: Int = 32,
    private val initialHeight: Int = 32,
    private val enableResizeOnStep4: Boolean = false,
    private val sendCursorOnStep1: Boolean = false
) : Closeable {

    private val serverSocket = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
    val port: Int get() = serverSocket.localPort

    private val running = AtomicBoolean(true)
    private val activeSockets = Collections.synchronizedList(mutableListOf<Socket>())

    @Volatile
    var negotiatedClientVersion: RfbVersion? = null
        private set

    @Volatile
    var receivedSharedFlag: Boolean? = null
        private set

    @Volatile
    var receivedPixelFormat: PixelFormat? = null
        private set

    @Volatile
    var receivedEncodings: IntArray = intArrayOf()
        private set

    val pointerEvents = CopyOnWriteArrayList<RecordedPointerEvent>()
    val keyEvents = CopyOnWriteArrayList<RecordedKeyEvent>()
    val updateRequests = CopyOnWriteArrayList<RecordedUpdateRequest>()

    private val acceptThread: Thread = thread(isDaemon = true, name = "fake-rfb-accept") {
        while (running.get()) {
            try {
                val client = serverSocket.accept()
                activeSockets.add(client)
                thread(isDaemon = true, name = "fake-rfb-client") {
                    handleClient(client)
                }
            } catch (_: IOException) {
                break
            }
        }
    }

    private fun handleClient(socket: Socket) {
        val deflater = Deflater()
        try {
            val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

            // 1. ProtocolVersion
            output.write(serverVersion.toWireString().toByteArray(Charsets.US_ASCII))
            output.flush()
            val clientVerBuf = ByteArray(12)
            input.readFully(clientVerBuf)
            val clientVer = RfbVersion.parse(String(clientVerBuf, Charsets.US_ASCII))
            negotiatedClientVersion = clientVer

            // 2. Security
            val authOk = handleSecurity(clientVer, input, output)
            if (!authOk) {
                return
            }

            // 3. ClientInit & ServerInit
            receivedSharedFlag = input.readUnsignedByte() != 0
            output.writeShort(initialWidth)
            output.writeShort(initialHeight)
            RfbProtocolCodec.writePixelFormat(output, PixelFormat.RGB888_32BPP_LE)
            val nameBytes = desktopName.toByteArray(Charsets.UTF_8)
            output.writeInt(nameBytes.size)
            output.write(nameBytes)
            output.flush()

            // 4. Client-to-Server message loop
            var updateStep = 0
            while (running.get() && !socket.isClosed) {
                val msgType = try {
                    input.readUnsignedByte()
                } catch (_: EOFException) {
                    break
                }

                when (msgType) {
                    0 -> { // SetPixelFormat
                        input.skipBytes(3)
                        receivedPixelFormat = RfbProtocolCodec.readPixelFormat(input)
                    }
                    2 -> { // SetEncodings
                        input.readUnsignedByte()
                        val count = input.readUnsignedShort()
                        receivedEncodings = IntArray(count) { input.readInt() }
                    }
                    3 -> { // FramebufferUpdateRequest
                        val inc = input.readUnsignedByte() != 0
                        val x = input.readUnsignedShort()
                        val y = input.readUnsignedShort()
                        val w = input.readUnsignedShort()
                        val h = input.readUnsignedShort()
                        updateRequests.add(RecordedUpdateRequest(inc, x, y, w, h))

                        updateStep++
                        sendScriptedUpdate(output, updateStep, deflater)
                    }
                    4 -> { // KeyEvent
                        val down = input.readUnsignedByte() != 0
                        input.readUnsignedShort()
                        val keySym = input.readInt()
                        keyEvents.add(RecordedKeyEvent(keySym, down))
                    }
                    5 -> { // PointerEvent
                        val mask = input.readUnsignedByte()
                        val x = input.readUnsignedShort()
                        val y = input.readUnsignedShort()
                        pointerEvents.add(RecordedPointerEvent(mask, x, y))
                    }
                    else -> break
                }
            }
        } catch (_: IOException) {
            // Koneksi selesai atau ditutup klien
        } finally {
            deflater.end()
            try {
                socket.close()
            } catch (_: IOException) {
            }
        }
    }

    private fun handleSecurity(
        version: RfbVersion,
        input: DataInputStream,
        output: DataOutputStream
    ): Boolean {
        val chosen: RfbSecurityType
        if (version == RfbVersion.V3_3) {
            chosen = offeredSecurity.first()
            output.writeInt(chosen.code)
            output.flush()
        } else {
            output.writeByte(offeredSecurity.size)
            for (sec in offeredSecurity) {
                output.writeByte(sec.code)
            }
            output.flush()
            val selectedCode = input.readUnsignedByte()
            chosen = RfbSecurityType.fromCode(selectedCode) ?: return false
        }

        return when (chosen) {
            RfbSecurityType.NONE -> {
                if (version >= RfbVersion.V3_8) {
                    output.writeInt(0)
                    output.flush()
                }
                true
            }
            RfbSecurityType.VNC_AUTH -> {
                val challenge = ByteArray(16) { idx -> (0xA0 + idx).toByte() }
                output.write(challenge)
                output.flush()
                val clientResp = ByteArray(16)
                input.readFully(clientResp)

                val expected = VncDesAuth.encryptChallenge(challenge, expectedPassword.orEmpty())
                val matched = clientResp.contentEquals(expected)
                if (matched) {
                    output.writeInt(0)
                    output.flush()
                    true
                } else {
                    output.writeInt(1)
                    if (version >= RfbVersion.V3_8) {
                        val msg = "Kata sandi salah di server tes".toByteArray(Charsets.UTF_8)
                        output.writeInt(msg.size)
                        output.write(msg)
                    }
                    output.flush()
                    false
                }
            }
            else -> false
        }
    }

    private fun sendScriptedUpdate(output: DataOutputStream, step: Int, deflater: Deflater) {
        when (step) {
            1 -> {
                // Frame 1: Raw 16x16 di (0,0) warna merah #FF2200 (+ opsional Cursor -239 bila diaktifkan)
                val includeCursor = sendCursorOnStep1 && receivedEncodings.contains(RfbEncoding.CURSOR)
                output.writeByte(0) // FramebufferUpdate
                output.writeByte(0)
                output.writeShort(if (includeCursor) 2 else 1)
                output.writeShort(0)
                output.writeShort(0)
                output.writeShort(16)
                output.writeShort(16)
                output.writeInt(RfbEncoding.RAW)
                val raw = ByteArray(16 * 16 * 4)
                for (i in 0 until 16 * 16) {
                    raw[i * 4 + 0] = 0x00 // B
                    raw[i * 4 + 1] = 0x22 // G
                    raw[i * 4 + 2] = 0xFF.toByte() // R
                    raw[i * 4 + 3] = 0x00
                }
                output.write(raw)
                if (includeCursor) {
                    // Cursor 3x2 hotspot (1, 1)
                    output.writeShort(1)
                    output.writeShort(1)
                    output.writeShort(3)
                    output.writeShort(2)
                    output.writeInt(RfbEncoding.CURSOR)
                    val curPixels = ByteArray(3 * 2 * 4)
                    for (i in 0 until 6) {
                        curPixels[i * 4 + 0] = 0xFF.toByte()
                        curPixels[i * 4 + 1] = 0xFF.toByte()
                        curPixels[i * 4 + 2] = 0xFF.toByte()
                        curPixels[i * 4 + 3] = 0x00
                    }
                    output.write(curPixels)
                    // Row 0: 101_00000 = 0xA0, Row 1: 010_00000 = 0x40
                    output.writeByte(0xA0)
                    output.writeByte(0x40)
                }
                output.flush()
            }
            2 -> {
                // Frame 2: CopyRect 16x16 dari (0,0) ke (16,0)
                output.writeByte(0)
                output.writeByte(0)
                output.writeShort(1)
                output.writeShort(16)
                output.writeShort(0)
                output.writeShort(16)
                output.writeShort(16)
                output.writeInt(RfbEncoding.COPY_RECT)
                output.writeShort(0)
                output.writeShort(0)
                output.flush()
            }
            3 -> {
                // Frame 3: ZRLE (bila klien mendukung ZRLE) atau Raw di (0,16) 16x16 warna hijau #00DD55
                val supportsZrle = receivedEncodings.contains(RfbEncoding.ZRLE)
                output.writeByte(0)
                output.writeByte(0)
                output.writeShort(1)
                output.writeShort(0)
                output.writeShort(16)
                output.writeShort(16)
                output.writeShort(16)
                if (supportsZrle) {
                    output.writeInt(RfbEncoding.ZRLE)
                    // Solid tile #00DD55 -> [subencoding=1, B=0x55, G=0xDD, R=0x00]
                    val tile = byteArrayOf(1, 0x55, 0xDD.toByte(), 0x00)
                    val compressed = deflateSync(deflater, tile)
                    output.writeInt(compressed.size)
                    output.write(compressed)
                } else {
                    output.writeInt(RfbEncoding.RAW)
                    val raw = ByteArray(16 * 16 * 4)
                    for (i in 0 until 16 * 16) {
                        raw[i * 4 + 0] = 0x55
                        raw[i * 4 + 1] = 0xDD.toByte()
                        raw[i * 4 + 2] = 0x00
                        raw[i * 4 + 3] = 0x00
                    }
                    output.write(raw)
                }
                output.flush()
            }
            4 -> {
                if (enableResizeOnStep4) {
                    // Kirim DesktopSize pseudo-encoding 64x48
                    output.writeByte(0)
                    output.writeByte(0)
                    output.writeShort(1)
                    output.writeShort(0)
                    output.writeShort(0)
                    output.writeShort(64)
                    output.writeShort(48)
                    output.writeInt(RfbEncoding.DESKTOP_SIZE)
                    output.flush()
                }
            }
            5 -> {
                if (enableResizeOnStep4) {
                    // Kirim Raw biru #1144FF 8x8 di (0,0) setelah resize
                    output.writeByte(0)
                    output.writeByte(0)
                    output.writeShort(1)
                    output.writeShort(0)
                    output.writeShort(0)
                    output.writeShort(8)
                    output.writeShort(8)
                    output.writeInt(RfbEncoding.RAW)
                    val raw = ByteArray(8 * 8 * 4)
                    for (i in 0 until 8 * 8) {
                        raw[i * 4 + 0] = 0xFF.toByte()
                        raw[i * 4 + 1] = 0x44
                        raw[i * 4 + 2] = 0x11
                        raw[i * 4 + 3] = 0x00
                    }
                    output.write(raw)
                    output.flush()
                }
            }
        }
    }

    private fun deflateSync(deflater: Deflater, data: ByteArray): ByteArray {
        deflater.setInput(data)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(256)
        while (true) {
            val n = deflater.deflate(buf, 0, buf.size, Deflater.SYNC_FLUSH)
            if (n > 0) out.write(buf, 0, n) else break
        }
        return out.toByteArray()
    }

    override fun close() {
        running.set(false)
        try {
            serverSocket.close()
        } catch (_: IOException) {
        }
        synchronized(activeSockets) {
            for (s in activeSockets) {
                try {
                    s.close()
                } catch (_: IOException) {
                }
            }
            activeSockets.clear()
        }
        acceptThread.join(1000)
    }
}
