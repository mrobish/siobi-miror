package id.mrobis.siobi.miror.rfb

import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Inflater

data class FrameSnapshot(
    val width: Int,
    val height: Int,
    val pixels: IntArray,
    val revision: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is FrameSnapshot) return false
        return width == other.width &&
            height == other.height &&
            revision == other.revision &&
            pixels.contentEquals(other.pixels)
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + revision.hashCode()
        result = 31 * result + pixels.contentHashCode()
        return result
    }
}

/**
 * Buffer piksel 32-bit ARGB_8888 (0xFFRRGGBB) untuk layar mirror VNC.
 * Thread-safe untuk ditulis oleh thread pembaca RFB dan disalin oleh thread UI.
 */
class RfbFramebuffer(
    initialWidth: Int = 0,
    initialHeight: Int = 0
) {
    private val lock = Any()
    private var fbWidth: Int = initialWidth.coerceAtLeast(0)
    private var fbHeight: Int = initialHeight.coerceAtLeast(0)
    private var pixels: IntArray = IntArray(fbWidth * fbHeight) { 0xFF000000.toInt() }
    private var revision: Long = 0L

    val width: Int
        get() = synchronized(lock) { fbWidth }

    val height: Int
        get() = synchronized(lock) { fbHeight }

    fun resize(newWidth: Int, newHeight: Int) {
        require(newWidth >= 0 && newHeight >= 0) {
            "Dimensi framebuffer tidak boleh negatif: ${newWidth}x${newHeight}"
        }
        synchronized(lock) {
            if (newWidth == fbWidth && newHeight == fbHeight) return
            fbWidth = newWidth
            fbHeight = newHeight
            pixels = IntArray(newWidth * newHeight) { 0xFF000000.toInt() }
            revision++
        }
    }

    fun getPixel(x: Int, y: Int): Int = synchronized(lock) {
        require(x in 0 until fbWidth && y in 0 until fbHeight) {
            "Koordinat ($x, $y) di luar framebuffer ${fbWidth}x${fbHeight}"
        }
        pixels[y * fbWidth + x]
    }

    fun setPixel(x: Int, y: Int, argb: Int) = synchronized(lock) {
        if (x in 0 until fbWidth && y in 0 until fbHeight) {
            pixels[y * fbWidth + x] = argb
            revision++
        }
    }

    fun snapshot(): FrameSnapshot = synchronized(lock) {
        FrameSnapshot(
            width = fbWidth,
            height = fbHeight,
            pixels = pixels.copyOf(),
            revision = revision
        )
    }

    fun copyInto(target: IntArray): Triple<Int, Int, Long> = synchronized(lock) {
        val count = fbWidth * fbHeight
        if (target.size >= count && count > 0) {
            System.arraycopy(pixels, 0, target, 0, count)
        }
        Triple(fbWidth, fbHeight, revision)
    }

    fun applyRawRect(
        x: Int,
        y: Int,
        rectWidth: Int,
        rectHeight: Int,
        rawBytes: ByteArray,
        pixelFormat: PixelFormat
    ) {
        if (rectWidth <= 0 || rectHeight <= 0) return
        val bpp = pixelFormat.bytesPerPixel
        val expectedBytes = rectWidth.toLong() * rectHeight.toLong() * bpp.toLong()
        if (rawBytes.size < expectedBytes) {
            throw RfbProtocolException(
                "Data Raw terlalu pendek: butuh $expectedBytes byte, diterima ${rawBytes.size} byte."
            )
        }

        synchronized(lock) {
            if (fbWidth <= 0 || fbHeight <= 0) return
            val fastRgb888Le = pixelFormat.isStandardRgb888Le()
            val rowStrideBytes = rectWidth * bpp

            for (row in 0 until rectHeight) {
                val dstY = y + row
                if (dstY !in 0 until fbHeight) continue
                val dstRowOffset = dstY * fbWidth
                val srcRowOffset = row * rowStrideBytes

                val startCol = maxOf(0, -x)
                val endCol = minOf(rectWidth, fbWidth - x)
                if (startCol >= endCol) continue

                if (fastRgb888Le) {
                    var srcOff = srcRowOffset + startCol * 4
                    var dstIdx = dstRowOffset + x + startCol
                    for (col in startCol until endCol) {
                        val b = rawBytes[srcOff].toInt() and 0xFF
                        val g = rawBytes[srcOff + 1].toInt() and 0xFF
                        val r = rawBytes[srcOff + 2].toInt() and 0xFF
                        pixels[dstIdx] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                        srcOff += 4
                        dstIdx++
                    }
                } else {
                    var srcOff = srcRowOffset + startCol * bpp
                    var dstIdx = dstRowOffset + x + startCol
                    for (col in startCol until endCol) {
                        pixels[dstIdx] = pixelFormat.decodeBytesToArgb(rawBytes, srcOff)
                        srcOff += bpp
                        dstIdx++
                    }
                }
            }
            revision++
        }
    }

    fun applyCopyRect(
        dstX: Int,
        dstY: Int,
        rectWidth: Int,
        rectHeight: Int,
        srcX: Int,
        srcY: Int
    ) {
        if (rectWidth <= 0 || rectHeight <= 0) return

        synchronized(lock) {
            if (fbWidth <= 0 || fbHeight <= 0) return

            // Clip terhadap batas sumber dan tujuan secara bersamaan
            var copyW = rectWidth
            var copyH = rectHeight
            var sX = srcX
            var sY = srcY
            var dX = dstX
            var dY = dstY

            if (sX < 0) {
                val shift = -sX
                sX = 0; dX += shift; copyW -= shift
            }
            if (dX < 0) {
                val shift = -dX
                dX = 0; sX += shift; copyW -= shift
            }
            if (sY < 0) {
                val shift = -sY
                sY = 0; dY += shift; copyH -= shift
            }
            if (dY < 0) {
                val shift = -dY
                dY = 0; sY += shift; copyH -= shift
            }

            copyW = minOf(copyW, fbWidth - sX, fbWidth - dX)
            copyH = minOf(copyH, fbHeight - sY, fbHeight - dY)
            if (copyW <= 0 || copyH <= 0) return

            // Salin area sumber ke buffer sementara agar overlap ke segala arah 100% aman
            val temp = IntArray(copyW * copyH)
            for (row in 0 until copyH) {
                System.arraycopy(pixels, (sY + row) * fbWidth + sX, temp, row * copyW, copyW)
            }
            for (row in 0 until copyH) {
                System.arraycopy(temp, row * copyW, pixels, (dY + row) * fbWidth + dX, copyW)
            }
            revision++
        }
    }

    /**
     * Mendekode satu rectangle ZRLE (RFC 6143 Section 7.7.6) menggunakan
     * Inflater zlib persisten per sesi.
     */
    fun applyZrleRect(
        x: Int,
        y: Int,
        rectWidth: Int,
        rectHeight: Int,
        compressedData: ByteArray,
        inflater: Inflater,
        pixelFormat: PixelFormat
    ) {
        if (rectWidth <= 0 || rectHeight <= 0) return
        val inflated = inflateChunk(inflater, compressedData)
        val reader = ByteCursor(inflated)
        val cpixelSize = pixelFormat.cpixelSize()

        synchronized(lock) {
            if (fbWidth <= 0 || fbHeight <= 0) return

            var tileY = 0
            while (tileY < rectHeight) {
                val tileH = minOf(64, rectHeight - tileY)
                var tileX = 0
                while (tileX < rectWidth) {
                    val tileW = minOf(64, rectWidth - tileX)
                    decodeZrleTile(
                        reader = reader,
                        baseX = x + tileX,
                        baseY = y + tileY,
                        tileW = tileW,
                        tileH = tileH,
                        cpixelSize = cpixelSize,
                        pixelFormat = pixelFormat
                    )
                    tileX += 64
                }
                tileY += 64
            }
            revision++
        }
    }

    private fun decodeZrleTile(
        reader: ByteCursor,
        baseX: Int,
        baseY: Int,
        tileW: Int,
        tileH: Int,
        cpixelSize: Int,
        pixelFormat: PixelFormat
    ) {
        val subencoding = reader.readUnsignedByte()
        val tilePixels = tileW * tileH

        when {
            subencoding == 0 -> {
                // Raw tile
                for (ty in 0 until tileH) {
                    val dy = baseY + ty
                    for (tx in 0 until tileW) {
                        val argb = reader.readCpixel(cpixelSize, pixelFormat)
                        val dx = baseX + tx
                        if (dx in 0 until fbWidth && dy in 0 until fbHeight) {
                            pixels[dy * fbWidth + dx] = argb
                        }
                    }
                }
            }

            subencoding == 1 -> {
                // Solid tile
                val color = reader.readCpixel(cpixelSize, pixelFormat)
                for (ty in 0 until tileH) {
                    val dy = baseY + ty
                    if (dy !in 0 until fbHeight) continue
                    val startX = maxOf(0, baseX)
                    val endX = minOf(fbWidth, baseX + tileW)
                    val rowOff = dy * fbWidth
                    for (dx in startX until endX) {
                        pixels[rowOff + dx] = color
                    }
                }
            }

            subencoding in 2..16 -> {
                // Packed palette
                val palette = IntArray(subencoding) { reader.readCpixel(cpixelSize, pixelFormat) }
                val bitsPerIndex = when (subencoding) {
                    2 -> 1
                    3, 4 -> 2
                    else -> 4
                }
                val mask = (1 shl bitsPerIndex) - 1
                val pixelsPerByte = 8 / bitsPerIndex

                for (ty in 0 until tileH) {
                    val dy = baseY + ty
                    var tx = 0
                    while (tx < tileW) {
                        val packed = reader.readUnsignedByte()
                        var shift = 8 - bitsPerIndex
                        var count = 0
                        while (count < pixelsPerByte && tx < tileW) {
                            val idx = (packed ushr shift) and mask
                            if (idx >= palette.size) {
                                throw RfbProtocolException("Indeks palet ZRLE di luar batas: $idx/${palette.size}")
                            }
                            val dx = baseX + tx
                            if (dx in 0 until fbWidth && dy in 0 until fbHeight) {
                                pixels[dy * fbWidth + dx] = palette[idx]
                            }
                            shift -= bitsPerIndex
                            count++
                            tx++
                        }
                    }
                }
            }

            subencoding == 128 -> {
                // Plain RLE
                var written = 0
                while (written < tilePixels) {
                    val color = reader.readCpixel(cpixelSize, pixelFormat)
                    val runLen = reader.readZrleRunLength()
                    if (written + runLen > tilePixels) {
                        throw RfbProtocolException("Panjang run Plain RLE ZRLE melebihi ukuran tile.")
                    }
                    fillTileRun(baseX, baseY, tileW, written, runLen, color)
                    written += runLen
                }
            }

            subencoding in 130..255 -> {
                // Palette RLE
                val paletteSize = subencoding - 128
                val palette = IntArray(paletteSize) { reader.readCpixel(cpixelSize, pixelFormat) }
                var written = 0
                while (written < tilePixels) {
                    val b = reader.readUnsignedByte()
                    val idx = b and 0x7F
                    if (idx >= paletteSize) {
                        throw RfbProtocolException("Indeks palet RLE ZRLE di luar batas: $idx/$paletteSize")
                    }
                    val runLen = if ((b and 0x80) != 0) reader.readZrleRunLength() else 1
                    if (written + runLen > tilePixels) {
                        throw RfbProtocolException("Panjang run Palette RLE ZRLE melebihi ukuran tile.")
                    }
                    fillTileRun(baseX, baseY, tileW, written, runLen, palette[idx])
                    written += runLen
                }
            }

            else -> {
                throw RfbProtocolException("Subencoding ZRLE tidak didukung: $subencoding")
            }
        }
    }

    private fun fillTileRun(
        baseX: Int,
        baseY: Int,
        tileW: Int,
        startOffset: Int,
        runLength: Int,
        argb: Int
    ) {
        var pos = startOffset
        val end = startOffset + runLength
        while (pos < end) {
            val ty = pos / tileW
            val tx = pos % tileW
            val dx = baseX + tx
            val dy = baseY + ty
            if (dx in 0 until fbWidth && dy in 0 until fbHeight) {
                pixels[dy * fbWidth + dx] = argb
            }
            pos++
        }
    }

    private fun inflateChunk(inflater: Inflater, compressedData: ByteArray): ByteArray {
        inflater.setInput(compressedData)
        val out = ByteArrayOutputStream(maxOf(1024, compressedData.size * 2))
        val buffer = ByteArray(8192)
        try {
            while (!inflater.needsInput() && !inflater.finished()) {
                val count = inflater.inflate(buffer)
                if (count > 0) {
                    out.write(buffer, 0, count)
                } else {
                    if (inflater.needsDictionary()) {
                        throw RfbProtocolException("Stream zlib ZRLE memerlukan kamus yang tidak didukung.")
                    }
                    break
                }
            }
        } catch (e: DataFormatException) {
            throw RfbProtocolException("Data kompresi ZRLE rusak: ${e.message}", e)
        }
        return out.toByteArray()
    }

    private class ByteCursor(private val data: ByteArray) {
        var offset: Int = 0
            private set

        fun readUnsignedByte(): Int {
            if (offset >= data.size) {
                throw RfbProtocolException("Data ZRLE terpotong sebelum seluruh tile selesai dibaca.")
            }
            return data[offset++].toInt() and 0xFF
        }

        fun readCpixel(cpixelSize: Int, pixelFormat: PixelFormat): Int {
            if (offset + cpixelSize > data.size) {
                throw RfbProtocolException("Data CPIXEL ZRLE terpotong.")
            }
            val argb = pixelFormat.decodeCpixelToArgb(data, offset)
            offset += cpixelSize
            return argb
        }

        fun readZrleRunLength(): Int {
            var length = 1
            while (true) {
                val b = readUnsignedByte()
                length += b
                if (b != 255) break
            }
            return length
        }
    }
}
