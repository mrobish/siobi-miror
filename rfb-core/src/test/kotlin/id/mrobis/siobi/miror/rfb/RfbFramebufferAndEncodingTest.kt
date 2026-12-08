package id.mrobis.siobi.miror.rfb

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import java.util.zip.Inflater

class RfbFramebufferAndEncodingTest {

    @Test
    fun rawEncoding32bppLittleEndianAppliesExactColors() {
        val fb = RfbFramebuffer(4, 3)
        // Rect 2x2 di (1, 1) dengan format RGB888_32BPP_LE: [B, G, R, 0]
        val raw = byteArrayOf(
            // (1,1) merah #FF0000
            0x00, 0x00, 0xFF.toByte(), 0x00,
            // (2,1) hijau #00FF00
            0x00, 0xFF.toByte(), 0x00, 0x00,
            // (1,2) biru #0000FF
            0xFF.toByte(), 0x00, 0x00, 0x00,
            // (2,2) kuning #FFFF00
            0x00, 0xFF.toByte(), 0xFF.toByte(), 0x00
        )

        fb.applyRawRect(1, 1, 2, 2, raw, PixelFormat.RGB888_32BPP_LE)

        assertEquals(0xFFFF0000.toInt(), fb.getPixel(1, 1))
        assertEquals(0xFF00FF00.toInt(), fb.getPixel(2, 1))
        assertEquals(0xFF0000FF.toInt(), fb.getPixel(1, 2))
        assertEquals(0xFFFFFF00.toInt(), fb.getPixel(2, 2))
        // Piksel luar tetap hitam
        assertEquals(0xFF000000.toInt(), fb.getPixel(0, 0))
    }

    @Test
    fun copyRectHandlesOverlappingRegionsInBothDirections() {
        val fb = RfbFramebuffer(6, 4)
        // Isi tiap piksel dengan warna unik 0xFF000000 | (y*10 + x)
        for (y in 0 until 4) {
            for (x in 0 until 6) {
                fb.setPixel(x, y, 0xFF000000.toInt() or (y * 10 + x))
            }
        }

        // Overlap geser ke kanan-bawah: salin 3x2 dari (0,0) ke (1,1)
        fb.applyCopyRect(dstX = 1, dstY = 1, rectWidth = 3, rectHeight = 2, srcX = 0, srcY = 0)
        assertEquals(0xFF000000.toInt() or 0, fb.getPixel(1, 1))
        assertEquals(0xFF000000.toInt() or 1, fb.getPixel(2, 1))
        assertEquals(0xFF000000.toInt() or 2, fb.getPixel(3, 1))
        assertEquals(0xFF000000.toInt() or 10, fb.getPixel(1, 2))
        assertEquals(0xFF000000.toInt() or 11, fb.getPixel(2, 2))
        assertEquals(0xFF000000.toInt() or 12, fb.getPixel(3, 2))

        // Overlap geser ke kiri-atas: salin 3x2 dari (1,1) kembali ke (0,0)
        fb.applyCopyRect(dstX = 0, dstY = 0, rectWidth = 3, rectHeight = 2, srcX = 1, srcY = 1)
        assertEquals(0xFF000000.toInt() or 0, fb.getPixel(0, 0))
        assertEquals(0xFF000000.toInt() or 2, fb.getPixel(2, 0))
        assertEquals(0xFF000000.toInt() or 12, fb.getPixel(2, 1))
    }

    @Test
    fun zrleDecodesSolidRawPackedPalettePlainRlePaletteRleAndStatefulStream() {
        val fb = RfbFramebuffer(70, 70)
        val deflater = Deflater()
        val inflater = Inflater()
        val pf = PixelFormat.RGB888_32BPP_LE

        try {
            // 1) Multi-tile 70x70 (4 tile: 64x64, 6x64, 64x6, 6x6):
            //    Tile (0,0) = Solid merah #AA1122
            //    Tile (64,0) = Plain RLE (6*64=384 piksel): 300 hijau #00CC44 + 84 biru #1133EE
            //    Tile (0,64) = Packed palette 2 warna (1-bit) bergantian tiap piksel
            //    Tile (64,64) = Palette RLE 3 warna (subencoding 131)
            val frame1Raw = ByteArrayOutputStream().apply {
                // Tile (0,0): Solid #AA1122
                write(1)
                writeCpixelLe(this, 0xAA, 0x11, 0x22)

                // Tile (64,0): Plain RLE (300 + 84 = 384)
                write(128)
                writeCpixelLe(this, 0x00, 0xCC, 0x44)
                // runLength 300 -> 1 + 255 + 44
                write(255)
                write(44)
                writeCpixelLe(this, 0x11, 0x33, 0xEE)
                // runLength 84 -> 1 + 83
                write(83)

                // Tile (0,64): Packed palette 2 warna (64x6)
                write(2)
                writeCpixelLe(this, 0x10, 0x20, 0x30) // idx 0
                writeCpixelLe(this, 0xF0, 0xE0, 0xD0) // idx 1
                // 64 piksel per baris -> 8 byte per baris, pola 0b10101010 (0xAA)
                repeat(6) {
                    repeat(8) { write(0xAA) }
                }

                // Tile (64,64): Palette RLE 3 warna (6x6 = 36 piksel)
                write(128 + 3)
                writeCpixelLe(this, 0x11, 0x11, 0x11) // idx 0
                writeCpixelLe(this, 0x22, 0x22, 0x22) // idx 1
                writeCpixelLe(this, 0x33, 0x33, 0x33) // idx 2
                // 1 piksel idx 0 (tanpa bit RLE)
                write(0)
                // 10 piksel idx 1 (bit 0x80 set, length 10 -> byte 9)
                write(0x80 or 1)
                write(9)
                // 25 piksel idx 2 (bit 0x80 set, length 25 -> byte 24)
                write(0x80 or 2)
                write(24)
            }.toByteArray()

            val compressed1 = deflateSyncFlush(deflater, frame1Raw)
            fb.applyZrleRect(0, 0, 70, 70, compressed1, inflater, pf)

            // Verifikasi Tile (0,0)
            assertEquals(0xFFAA1122.toInt(), fb.getPixel(0, 0))
            assertEquals(0xFFAA1122.toInt(), fb.getPixel(63, 63))

            // Verifikasi Tile (64,0)
            assertEquals(0xFF00CC44.toInt(), fb.getPixel(64, 0))
            assertEquals(0xFF00CC44.toInt(), fb.getPixel(64 + 5, 49)) // piksel ke-299
            assertEquals(0xFF1133EE.toInt(), fb.getPixel(64 + 0, 50)) // piksel ke-300
            assertEquals(0xFF1133EE.toInt(), fb.getPixel(69, 63))     // piksel ke-383

            // Verifikasi Tile (0,64) pola 0xAA = 1,0,1,0,...
            assertEquals(0xFFF0E0D0.toInt(), fb.getPixel(0, 64))
            assertEquals(0xFF102030.toInt(), fb.getPixel(1, 64))

            // Verifikasi Tile (64,64)
            assertEquals(0xFF111111.toInt(), fb.getPixel(64, 64)) // pos 0
            assertEquals(0xFF222222.toInt(), fb.getPixel(65, 64)) // pos 1
            assertEquals(0xFF222222.toInt(), fb.getPixel(68, 65)) // pos 10
            assertEquals(0xFF333333.toInt(), fb.getPixel(69, 65)) // pos 11
            assertEquals(0xFF333333.toInt(), fb.getPixel(69, 69)) // pos 35

            // 2) Frame kedua di stream zlib YANG SAMA (stateful!) memakai subencoding 0 (Raw tile 2x2)
            val frame2Raw = ByteArrayOutputStream().apply {
                write(0)
                writeCpixelLe(this, 0xDE, 0xAD, 0xBE)
                writeCpixelLe(this, 0xCA, 0xFE, 0x01)
                writeCpixelLe(this, 0x02, 0x03, 0x04)
                writeCpixelLe(this, 0x05, 0x06, 0x07)
            }.toByteArray()
            val compressed2 = deflateSyncFlush(deflater, frame2Raw)
            fb.applyZrleRect(10, 10, 2, 2, compressed2, inflater, pf)

            assertEquals(0xFFDEADBE.toInt(), fb.getPixel(10, 10))
            assertEquals(0xFFCAFE01.toInt(), fb.getPixel(11, 10))
            assertEquals(0xFF020304.toInt(), fb.getPixel(10, 11))
            assertEquals(0xFF050607.toInt(), fb.getPixel(11, 11))
        } finally {
            deflater.end()
            inflater.end()
        }
    }

    private fun writeCpixelLe(out: ByteArrayOutputStream, r: Int, g: Int, b: Int) {
        // RGB888_32BPP_LE low 3 bytes = [B, G, R]
        out.write(b)
        out.write(g)
        out.write(r)
    }

    private fun deflateSyncFlush(deflater: Deflater, input: ByteArray): ByteArray {
        deflater.setInput(input)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (true) {
            val count = deflater.deflate(buf, 0, buf.size, Deflater.SYNC_FLUSH)
            if (count > 0) {
                out.write(buf, 0, count)
            } else {
                break
            }
        }
        return out.toByteArray()
    }
}
