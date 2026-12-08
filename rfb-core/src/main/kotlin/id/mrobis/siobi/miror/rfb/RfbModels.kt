package id.mrobis.siobi.miror.rfb

data class RfbVersion(
    val major: Int,
    val minor: Int
) : Comparable<RfbVersion> {
    override fun compareTo(other: RfbVersion): Int {
        val majorCmp = major.compareTo(other.major)
        return if (majorCmp != 0) majorCmp else minor.compareTo(other.minor)
    }

    fun toWireString(): String = "RFB %03d.%03d\n".format(major, minor)

    override fun toString(): String = "$major.$minor"

    companion object {
        val V3_3 = RfbVersion(3, 3)
        val V3_7 = RfbVersion(3, 7)
        val V3_8 = RfbVersion(3, 8)

        fun parse(wire: String): RfbVersion {
            if (wire.length != 12 || !wire.startsWith("RFB ") || wire[7] != '.' || wire[11] != '\n') {
                throw RfbProtocolException("Format versi RFB tidak valid: '${wire.replace("\n", "\\n")}'")
            }
            val major = wire.substring(4, 7).toIntOrNull()
                ?: throw RfbProtocolException("Versi mayor RFB tidak valid")
            val minor = wire.substring(8, 11).toIntOrNull()
                ?: throw RfbProtocolException("Versi minor RFB tidak valid")
            return RfbVersion(major, minor)
        }

        fun negotiate(serverVersion: RfbVersion): RfbVersion {
            if (serverVersion.major != 3 || serverVersion.minor < 3) {
                throw RfbProtocolException(
                    "Versi protokol server RFB $serverVersion tidak didukung (minimal RFB 3.3)."
                )
            }
            return when {
                serverVersion >= V3_8 -> V3_8
                serverVersion >= V3_7 -> V3_7
                else -> V3_3
            }
        }
    }
}

enum class RfbSecurityType(val code: Int, val labelId: String) {
    INVALID(0, "Tidak valid"),
    NONE(1, "Tanpa kata sandi"),
    VNC_AUTH(2, "Autentikasi VNC");

    companion object {
        fun fromCode(code: Int): RfbSecurityType? = entries.firstOrNull { it.code == code }
    }
}

object RfbEncoding {
    const val RAW = 0
    const val COPY_RECT = 1
    const val ZRLE = 16
    const val DESKTOP_SIZE = -223
    const val CURSOR = -239
}

/**
 * Bentuk kursor dari server RFB melalui pseudo-encoding Cursor (-239) sesuai RFC 6143 Section 7.8.1.
 * Setiap elemen [pixels] berformat ARGB_8888: 0xFFRRGGBB saat bit mask = 1, 0x00000000 saat bit mask = 0.
 */
data class RfbCursorShape(
    val width: Int,
    val height: Int,
    val hotspotX: Int,
    val hotspotY: Int,
    val pixels: IntArray
) {
    val isEmpty: Boolean
        get() = width <= 0 || height <= 0 || pixels.isEmpty()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RfbCursorShape) return false
        return width == other.width &&
            height == other.height &&
            hotspotX == other.hotspotX &&
            hotspotY == other.hotspotY &&
            pixels.contentEquals(other.pixels)
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + hotspotX
        result = 31 * result + hotspotY
        result = 31 * result + pixels.contentHashCode()
        return result
    }

    companion object {
        const val MAX_CURSOR_DIMENSION = 1024

        fun maskRowBytes(width: Int): Int = if (width <= 0) 0 else (width + 7) / 8

        fun decode(
            width: Int,
            height: Int,
            hotspotX: Int,
            hotspotY: Int,
            pixelBytes: ByteArray,
            maskBytes: ByteArray,
            pixelFormat: PixelFormat
        ): RfbCursorShape? {
            if (width == 0 || height == 0) {
                return null
            }
            if (width < 0 || height < 0 || width > MAX_CURSOR_DIMENSION || height > MAX_CURSOR_DIMENSION) {
                throw RfbProtocolException("Dimensi kursor RFB tidak valid: ${width}x${height}")
            }
            val bpp = pixelFormat.bytesPerPixel
            val expectedPixelBytes = width.toLong() * height.toLong() * bpp.toLong()
            if (pixelBytes.size < expectedPixelBytes) {
                throw RfbProtocolException(
                    "Data piksel kursor terlalu pendek: butuh $expectedPixelBytes byte, diterima ${pixelBytes.size} byte."
                )
            }
            val rowMaskBytes = maskRowBytes(width)
            val expectedMaskBytes = rowMaskBytes.toLong() * height.toLong()
            if (maskBytes.size < expectedMaskBytes) {
                throw RfbProtocolException(
                    "Data bitmask kursor terlalu pendek: butuh $expectedMaskBytes byte, diterima ${maskBytes.size} byte."
                )
            }

            val argbPixels = IntArray(width * height)
            val fastRgb888Le = pixelFormat.isStandardRgb888Le()
            var pixelOffset = 0
            var outIdx = 0

            for (row in 0 until height) {
                val maskRowOffset = row * rowMaskBytes
                for (col in 0 until width) {
                    val maskByte = maskBytes[maskRowOffset + (col ushr 3)].toInt() and 0xFF
                    val isVisible = (maskByte and (0x80 ushr (col and 7))) != 0
                    argbPixels[outIdx] = if (isVisible) {
                        if (fastRgb888Le) {
                            val b = pixelBytes[pixelOffset].toInt() and 0xFF
                            val g = pixelBytes[pixelOffset + 1].toInt() and 0xFF
                            val r = pixelBytes[pixelOffset + 2].toInt() and 0xFF
                            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        } else {
                            pixelFormat.decodeBytesToArgb(pixelBytes, pixelOffset)
                        }
                    } else {
                        0x00000000
                    }
                    pixelOffset += bpp
                    outIdx++
                }
            }

            return RfbCursorShape(
                width = width,
                height = height,
                hotspotX = hotspotX.coerceIn(0, (width - 1).coerceAtLeast(0)),
                hotspotY = hotspotY.coerceIn(0, (height - 1).coerceAtLeast(0)),
                pixels = argbPixels
            )
        }
    }
}

data class PixelFormat(
    val bitsPerPixel: Int,
    val depth: Int,
    val bigEndian: Boolean,
    val trueColor: Boolean,
    val redMax: Int,
    val greenMax: Int,
    val blueMax: Int,
    val redShift: Int,
    val greenShift: Int,
    val blueShift: Int
) {
    val bytesPerPixel: Int
        get() = bitsPerPixel / 8

    fun isStandardRgb888Le(): Boolean {
        return bitsPerPixel == 32 &&
            depth == 24 &&
            !bigEndian &&
            trueColor &&
            redMax == 255 &&
            greenMax == 255 &&
            blueMax == 255 &&
            redShift == 16 &&
            greenShift == 8 &&
            blueShift == 0
    }

    /**
     * Sesuai RFC 6143 Section 7.7.6: CPIXEL berukuran 3 byte jika trueColor=true,
     * bpp=32, depth<=24, dan semua bit signifikan R/G/B masuk di 3 byte paling bawah
     * atau 3 byte paling atas.
     */
    fun cpixelSize(): Int {
        if (!trueColor || bitsPerPixel != 32 || depth > 24) return bytesPerPixel
        val fitsInLow24 = fitsInLow3Bytes()
        val fitsInHigh24 = fitsInHigh3Bytes()
        return if (fitsInLow24 || fitsInHigh24) 3 else 4
    }

    fun fitsInLow3Bytes(): Boolean {
        val rMask = redMax.toLong() shl redShift
        val gMask = greenMax.toLong() shl greenShift
        val bMask = blueMax.toLong() shl blueShift
        val combined = rMask or gMask or bMask
        return (combined and 0xFF000000L) == 0L
    }

    fun fitsInHigh3Bytes(): Boolean {
        val rMask = redMax.toLong() shl redShift
        val gMask = greenMax.toLong() shl greenShift
        val bMask = blueMax.toLong() shl blueShift
        val combined = rMask or gMask or bMask
        return (combined and 0x000000FFL) == 0L
    }

    fun decodeRawValueToArgb(rawPixel: Long): Int {
        if (!trueColor) {
            val gray = (rawPixel and 0xFFL).toInt()
            return (0xFF shl 24) or (gray shl 16) or (gray shl 8) or gray
        }
        val r = scaleChannel(((rawPixel ushr redShift) and redMax.toLong()).toInt(), redMax)
        val g = scaleChannel(((rawPixel ushr greenShift) and greenMax.toLong()).toInt(), greenMax)
        val b = scaleChannel(((rawPixel ushr blueShift) and blueMax.toLong()).toInt(), blueMax)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun decodeBytesToArgb(data: ByteArray, offset: Int): Int {
        val raw = when (bytesPerPixel) {
            4 -> {
                val b0 = data[offset].toLong() and 0xFFL
                val b1 = data[offset + 1].toLong() and 0xFFL
                val b2 = data[offset + 2].toLong() and 0xFFL
                val b3 = data[offset + 3].toLong() and 0xFFL
                if (bigEndian) (b0 shl 24) or (b1 shl 16) or (b2 shl 8) or b3
                else b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
            }
            2 -> {
                val b0 = data[offset].toLong() and 0xFFL
                val b1 = data[offset + 1].toLong() and 0xFFL
                if (bigEndian) (b0 shl 8) or b1 else b0 or (b1 shl 8)
            }
            1 -> data[offset].toLong() and 0xFFL
            else -> throw RfbProtocolException("Ukuran piksel tidak didukung: $bitsPerPixel bpp")
        }
        return decodeRawValueToArgb(raw)
    }

    fun decodeCpixelToArgb(data: ByteArray, offset: Int): Int {
        val size = cpixelSize()
        if (size != 3) {
            return decodeBytesToArgb(data, offset)
        }
        val b0 = data[offset].toLong() and 0xFFL
        val b1 = data[offset + 1].toLong() and 0xFFL
        val b2 = data[offset + 2].toLong() and 0xFFL
        val raw: Long = if (fitsInLow3Bytes()) {
            if (bigEndian) (b0 shl 16) or (b1 shl 8) or b2
            else b0 or (b1 shl 8) or (b2 shl 16)
        } else {
            // fitsInHigh3Bytes
            if (bigEndian) (b0 shl 24) or (b1 shl 16) or (b2 shl 8)
            else (b0 shl 8) or (b1 shl 16) or (b2 shl 24)
        }
        return decodeRawValueToArgb(raw)
    }

    private fun scaleChannel(value: Int, max: Int): Int {
        if (max <= 0) return 0
        if (max == 255) return value.coerceIn(0, 255)
        return ((value * 255) / max).coerceIn(0, 255)
    }

    companion object {
        val RGB888_32BPP_LE = PixelFormat(
            bitsPerPixel = 32,
            depth = 24,
            bigEndian = false,
            trueColor = true,
            redMax = 255,
            greenMax = 255,
            blueMax = 255,
            redShift = 16,
            greenShift = 8,
            blueShift = 0
        )
    }
}

data class ServerInit(
    val width: Int,
    val height: Int,
    val pixelFormat: PixelFormat,
    val desktopName: String
)

data class RfbConfig(
    val host: String,
    val port: Int = 5900,
    val password: String? = null,
    val sharedSession: Boolean = true,
    val connectTimeoutMs: Int = 10_000,
    val enableZrle: Boolean = true,
    /** 0 jernih, 1 seimbang, 2 hemat data. */
    val qualityMode: Int = 1
) {
    override fun toString(): String {
        return "RfbConfig(host='$host', port=$port, hasPassword=${!password.isNullOrEmpty()}, sharedSession=$sharedSession, enableZrle=$enableZrle)"
    }
}

sealed interface RfbConnectionState {
    data object Disconnected : RfbConnectionState

    data class Connecting(val stage: String) : RfbConnectionState

    data class Connected(
        val width: Int,
        val height: Int,
        val desktopName: String,
        val negotiatedVersion: RfbVersion,
        val securityType: RfbSecurityType
    ) : RfbConnectionState

    data class Error(
        val message: String,
        val causeName: String? = null
    ) : RfbConnectionState
}

open class RfbException(message: String, cause: Throwable? = null) : Exception(message, cause)
class RfbProtocolException(message: String, cause: Throwable? = null) : RfbException(message, cause)
class RfbAuthException(message: String, cause: Throwable? = null) : RfbException(message, cause)
class RfbConnectionException(message: String, cause: Throwable? = null) : RfbException(message, cause)
