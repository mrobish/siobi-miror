package id.mrobis.siobi.miror.rfb

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.util.zip.Inflater

/**
 * Encoder dan decoder pesan biner protokol RFB (RFC 6143: versi 3.3, 3.7, 3.8).
 */
object RfbProtocolCodec {

    private const val MAX_REASON_BYTES = 64 * 1024
    private const val MAX_DESKTOP_NAME_BYTES = 64 * 1024
    private const val MAX_CUT_TEXT_BYTES = 1024 * 1024
    private const val MAX_ZRLE_PAYLOAD_BYTES = 64 * 1024 * 1024

    fun readServerVersion(input: DataInputStream): RfbVersion {
        val buf = ByteArray(12)
        input.readFully(buf)
        val wire = String(buf, Charsets.US_ASCII)
        return RfbVersion.parse(wire)
    }

    fun writeClientVersion(output: DataOutputStream, version: RfbVersion) {
        output.write(version.toWireString().toByteArray(Charsets.US_ASCII))
        output.flush()
    }

    fun performSecurityHandshake(
        input: DataInputStream,
        output: DataOutputStream,
        version: RfbVersion,
        password: String?
    ): RfbSecurityType {
        return when (version) {
            RfbVersion.V3_3 -> performSecurityV33(input, output, password)
            RfbVersion.V3_7 -> performSecurityV37Or38(input, output, version, password)
            RfbVersion.V3_8 -> performSecurityV37Or38(input, output, version, password)
            else -> throw RfbProtocolException("Versi RFB tidak didukung: $version")
        }
    }

    private fun performSecurityV33(
        input: DataInputStream,
        output: DataOutputStream,
        password: String?
    ): RfbSecurityType {
        val code = input.readInt()
        return when (code) {
            RfbSecurityType.INVALID.code -> {
                val reason = readReasonString(input)
                throw RfbAuthException("Server menolak koneksi: $reason")
            }
            RfbSecurityType.NONE.code -> RfbSecurityType.NONE
            RfbSecurityType.VNC_AUTH.code -> {
                completeVncAuthChallenge(input, output, password)
                val result = input.readInt()
                if (result != 0) {
                    throw RfbAuthException("Autentikasi VNC gagal. Periksa kembali kata sandi Anda.")
                }
                RfbSecurityType.VNC_AUTH
            }
            else -> throw RfbAuthException(
                "Tipe keamanan server (kode $code) belum didukung. Aplikasi mendukung None dan VNC Authentication."
            )
        }
    }

    private fun performSecurityV37Or38(
        input: DataInputStream,
        output: DataOutputStream,
        version: RfbVersion,
        password: String?
    ): RfbSecurityType {
        val count = input.readUnsignedByte()
        if (count == 0) {
            val reason = readReasonString(input)
            throw RfbAuthException("Server menolak koneksi: $reason")
        }
        val offered = IntArray(count) { input.readUnsignedByte() }
        val chosen = chooseSecurityType(offered, !password.isNullOrEmpty())
            ?: throw RfbAuthException(
                "Server hanya menawarkan tipe keamanan ${offered.joinToString(", ")}. " +
                    "siobi miror mendukung None (1) dan VNC Authentication (2)."
            )

        output.writeByte(chosen.code)
        output.flush()

        when (chosen) {
            RfbSecurityType.NONE -> {
                if (version >= RfbVersion.V3_8) {
                    readSecurityResult(input, version)
                }
            }
            RfbSecurityType.VNC_AUTH -> {
                completeVncAuthChallenge(input, output, password)
                readSecurityResult(input, version)
            }
            else -> throw RfbProtocolException("Tipe keamanan tidak terduga: $chosen")
        }
        return chosen
    }

    internal fun chooseSecurityType(offeredCodes: IntArray, hasPassword: Boolean): RfbSecurityType? {
        val supportsNone = offeredCodes.any { it == RfbSecurityType.NONE.code }
        val supportsVncAuth = offeredCodes.any { it == RfbSecurityType.VNC_AUTH.code }
        return when {
            hasPassword && supportsVncAuth -> RfbSecurityType.VNC_AUTH
            supportsNone -> RfbSecurityType.NONE
            supportsVncAuth -> RfbSecurityType.VNC_AUTH
            else -> null
        }
    }

    private fun completeVncAuthChallenge(
        input: DataInputStream,
        output: DataOutputStream,
        password: String?
    ) {
        if (password.isNullOrEmpty()) {
            throw RfbAuthException("Server meminta kata sandi VNC, tetapi kata sandi belum diisi.")
        }
        val challenge = ByteArray(16)
        input.readFully(challenge)
        val response = VncDesAuth.encryptChallenge(challenge, password)
        output.write(response)
        output.flush()
    }

    private fun readSecurityResult(input: DataInputStream, version: RfbVersion) {
        val status = input.readInt()
        if (status == 0) return
        val detail = if (version >= RfbVersion.V3_8) {
            try {
                readReasonString(input)
            } catch (_: EOFException) {
                ""
            }
        } else {
            ""
        }
        val msg = if (detail.isNotBlank()) {
            "Autentikasi VNC gagal: $detail"
        } else {
            "Autentikasi VNC gagal. Periksa kembali kata sandi Anda."
        }
        throw RfbAuthException(msg)
    }

    private fun readReasonString(input: DataInputStream): String {
        val len = input.readInt()
        if (len <= 0 || len > MAX_REASON_BYTES) return "Alasan tidak tersedia"
        val bytes = ByteArray(len)
        input.readFully(bytes)
        return String(bytes, Charsets.UTF_8).trim()
    }

    fun writeClientInit(output: DataOutputStream, shared: Boolean) {
        output.writeByte(if (shared) 1 else 0)
        output.flush()
    }

    fun readServerInit(input: DataInputStream): ServerInit {
        val width = input.readUnsignedShort()
        val height = input.readUnsignedShort()
        val pixelFormat = readPixelFormat(input)
        val nameLength = input.readInt()
        if (nameLength < 0 || nameLength > MAX_DESKTOP_NAME_BYTES) {
            throw RfbProtocolException("Panjang nama desktop server tidak valid: $nameLength")
        }
        val nameBytes = ByteArray(nameLength)
        input.readFully(nameBytes)
        val desktopName = String(nameBytes, Charsets.UTF_8)
        return ServerInit(
            width = width,
            height = height,
            pixelFormat = pixelFormat,
            desktopName = desktopName
        )
    }

    fun readPixelFormat(input: DataInputStream): PixelFormat {
        val bpp = input.readUnsignedByte()
        val depth = input.readUnsignedByte()
        val bigEndian = input.readUnsignedByte() != 0
        val trueColor = input.readUnsignedByte() != 0
        val redMax = input.readUnsignedShort()
        val greenMax = input.readUnsignedShort()
        val blueMax = input.readUnsignedShort()
        val redShift = input.readUnsignedByte()
        val greenShift = input.readUnsignedByte()
        val blueShift = input.readUnsignedByte()
        input.skipBytes(3) // 3 bytes padding
        return PixelFormat(
            bitsPerPixel = bpp,
            depth = depth,
            bigEndian = bigEndian,
            trueColor = trueColor,
            redMax = redMax,
            greenMax = greenMax,
            blueMax = blueMax,
            redShift = redShift,
            greenShift = greenShift,
            blueShift = blueShift
        )
    }

    fun writePixelFormat(output: DataOutputStream, pf: PixelFormat) {
        output.writeByte(pf.bitsPerPixel)
        output.writeByte(pf.depth)
        output.writeByte(if (pf.bigEndian) 1 else 0)
        output.writeByte(if (pf.trueColor) 1 else 0)
        output.writeShort(pf.redMax)
        output.writeShort(pf.greenMax)
        output.writeShort(pf.blueMax)
        output.writeByte(pf.redShift)
        output.writeByte(pf.greenShift)
        output.writeByte(pf.blueShift)
        output.writeByte(0)
        output.writeByte(0)
        output.writeByte(0)
    }

    fun writeSetPixelFormat(output: DataOutputStream, pf: PixelFormat) {
        output.writeByte(0) // message type: SetPixelFormat
        output.writeByte(0)
        output.writeByte(0)
        output.writeByte(0)
        writePixelFormat(output, pf)
        output.flush()
    }

    fun writeSetEncodings(output: DataOutputStream, encodings: IntArray) {
        output.writeByte(2) // message type: SetEncodings
        output.writeByte(0) // padding
        output.writeShort(encodings.size)
        for (enc in encodings) {
            output.writeInt(enc)
        }
        output.flush()
    }

    fun writeFramebufferUpdateRequest(
        output: DataOutputStream,
        incremental: Boolean,
        x: Int,
        y: Int,
        width: Int,
        height: Int
    ) {
        output.writeByte(3) // message type: FramebufferUpdateRequest
        output.writeByte(if (incremental) 1 else 0)
        output.writeShort(x)
        output.writeShort(y)
        output.writeShort(width)
        output.writeShort(height)
        output.flush()
    }

    fun writeKeyEvent(output: DataOutputStream, keySym: Int, down: Boolean) {
        output.writeByte(4) // message type: KeyEvent
        output.writeByte(if (down) 1 else 0)
        output.writeShort(0) // padding
        output.writeInt(keySym)
        output.flush()
    }

    fun writePointerEvent(output: DataOutputStream, buttonMask: Int, x: Int, y: Int) {
        output.writeByte(5) // message type: PointerEvent
        output.writeByte(buttonMask and 0xFF)
        output.writeShort(x.coerceIn(0, 65535))
        output.writeShort(y.coerceIn(0, 65535))
        output.flush()
    }

    fun writeClientCutText(output: DataOutputStream, text: String) {
        val bytes = text.toByteArray(Charsets.ISO_8859_1)
        output.writeByte(6) // message type: ClientCutText
        output.writeByte(0)
        output.writeByte(0)
        output.writeByte(0)
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }

    sealed interface ServerEvent {
        data class FrameUpdated(
            val desktopResized: Boolean,
            val newWidth: Int,
            val newHeight: Int,
            val cursorUpdated: Boolean = false,
            val cursorShape: RfbCursorShape? = null
        ) : ServerEvent
        data object Bell : ServerEvent
        data class CutText(val text: String) : ServerEvent
        data object ColourMapIgnored : ServerEvent
    }

    fun readNextServerMessage(
        input: DataInputStream,
        framebuffer: RfbFramebuffer,
        pixelFormat: PixelFormat,
        zrleInflater: Inflater
    ): ServerEvent {
        val messageType = input.readUnsignedByte()
        return when (messageType) {
            0 -> readFramebufferUpdate(input, framebuffer, pixelFormat, zrleInflater)
            1 -> {
                // SetColourMapEntries
                input.readUnsignedByte() // padding
                input.readUnsignedShort() // firstColour
                val numColours = input.readUnsignedShort()
                val skipBytes = numColours * 6
                val discard = ByteArray(skipBytes)
                input.readFully(discard)
                ServerEvent.ColourMapIgnored
            }
            2 -> ServerEvent.Bell
            3 -> {
                // ServerCutText
                input.readFully(ByteArray(3)) // padding
                val length = input.readInt()
                if (length < 0 || length > MAX_CUT_TEXT_BYTES) {
                    throw RfbProtocolException("Panjang teks clipboard server tidak valid: $length")
                }
                val bytes = ByteArray(length)
                input.readFully(bytes)
                ServerEvent.CutText(String(bytes, Charsets.ISO_8859_1))
            }
            else -> throw RfbProtocolException("Tipe pesan server RFB tidak dikenal: $messageType")
        }
    }

    private fun readFramebufferUpdate(
        input: DataInputStream,
        framebuffer: RfbFramebuffer,
        pixelFormat: PixelFormat,
        zrleInflater: Inflater
    ): ServerEvent.FrameUpdated {
        input.readUnsignedByte() // padding
        val rectCount = input.readUnsignedShort()
        var resized = false
        var cursorUpdated = false
        var latestCursor: RfbCursorShape? = null

        for (i in 0 until rectCount) {
            val x = input.readUnsignedShort()
            val y = input.readUnsignedShort()
            val w = input.readUnsignedShort()
            val h = input.readUnsignedShort()
            val encoding = input.readInt()

            when (encoding) {
                RfbEncoding.RAW -> {
                    val byteLen = w.toLong() * h.toLong() * pixelFormat.bytesPerPixel.toLong()
                    if (byteLen < 0 || byteLen > MAX_ZRLE_PAYLOAD_BYTES) {
                        throw RfbProtocolException("Ukuran rectangle Raw tidak masuk akal: ${w}x${h}")
                    }
                    val data = ByteArray(byteLen.toInt())
                    input.readFully(data)
                    framebuffer.applyRawRect(x, y, w, h, data, pixelFormat)
                }

                RfbEncoding.COPY_RECT -> {
                    val srcX = input.readUnsignedShort()
                    val srcY = input.readUnsignedShort()
                    framebuffer.applyCopyRect(x, y, w, h, srcX, srcY)
                }

                RfbEncoding.ZRLE -> {
                    val compressedLen = input.readInt()
                    if (compressedLen < 0 || compressedLen > MAX_ZRLE_PAYLOAD_BYTES) {
                        throw RfbProtocolException("Panjang data ZRLE tidak valid: $compressedLen")
                    }
                    val compressed = ByteArray(compressedLen)
                    input.readFully(compressed)
                    framebuffer.applyZrleRect(x, y, w, h, compressed, zrleInflater, pixelFormat)
                }

                RfbEncoding.DESKTOP_SIZE -> {
                    framebuffer.resize(w, h)
                    resized = true
                }

                RfbEncoding.CURSOR -> {
                    cursorUpdated = true
                    if (w == 0 || h == 0) {
                        latestCursor = null
                    } else {
                        if (w > RfbCursorShape.MAX_CURSOR_DIMENSION || h > RfbCursorShape.MAX_CURSOR_DIMENSION) {
                            throw RfbProtocolException("Dimensi kursor RFB tidak masuk akal: ${w}x${h}")
                        }
                        val pixelLen = w.toLong() * h.toLong() * pixelFormat.bytesPerPixel.toLong()
                        val maskLen = RfbCursorShape.maskRowBytes(w).toLong() * h.toLong()
                        if (pixelLen < 0 || pixelLen > MAX_ZRLE_PAYLOAD_BYTES || maskLen < 0 || maskLen > MAX_ZRLE_PAYLOAD_BYTES) {
                            throw RfbProtocolException("Ukuran payload kursor RFB tidak valid: ${w}x${h}")
                        }
                        val pixelData = ByteArray(pixelLen.toInt())
                        val maskData = ByteArray(maskLen.toInt())
                        input.readFully(pixelData)
                        input.readFully(maskData)
                        latestCursor = RfbCursorShape.decode(
                            width = w,
                            height = h,
                            hotspotX = x,
                            hotspotY = y,
                            pixelBytes = pixelData,
                            maskBytes = maskData,
                            pixelFormat = pixelFormat
                        )
                    }
                }

                else -> throw RfbProtocolException(
                    "Encoding RFB tidak didukung: $encoding (rectangle ${w}x${h} di $x,$y)"
                )
            }
        }
        return ServerEvent.FrameUpdated(
            desktopResized = resized,
            newWidth = framebuffer.width,
            newHeight = framebuffer.height,
            cursorUpdated = cursorUpdated,
            cursorShape = latestCursor
        )
    }
}
