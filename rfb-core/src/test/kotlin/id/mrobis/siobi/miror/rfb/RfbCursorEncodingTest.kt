package id.mrobis.siobi.miror.rfb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.Inflater

class RfbCursorEncodingTest {

    @Test
    fun decodesCursorPixelsBitmaskAndHotspotWithNonByteAlignedWidth() {
        // Kursor 5x3 (width bukan kelipatan 8 -> maskRowBytes = ceil(5/8) = 1 byte per baris)
        // Hotspot di (2, 1)
        val width = 5
        val height = 3
        val pf = PixelFormat.RGB888_32BPP_LE
        val pixelBytes = ByteArray(width * height * 4)

        // Isi setiap piksel dengan warna unik: R = (row+1)*50, G = (col+1)*40, B = 0xAA
        for (row in 0 until height) {
            for (col in 0 until width) {
                val off = (row * width + col) * 4
                pixelBytes[off + 0] = 0xAA.toByte()
                pixelBytes[off + 1] = ((col + 1) * 40).toByte()
                pixelBytes[off + 2] = ((row + 1) * 50).toByte()
                pixelBytes[off + 3] = 0x00
            }
        }

        // Bitmask MSB-first per baris:
        // Row 0: 10101_000 = 0xA8 -> tampak di col 0, 2, 4; transparan di col 1, 3
        // Row 1: 01110_000 = 0x70 -> tampak di col 1, 2, 3; transparan di col 0, 4
        // Row 2: 10000_000 = 0x80 -> tampak di col 0 saja
        val maskBytes = byteArrayOf(0xA8.toByte(), 0x70, 0x80.toByte())

        val cursor = RfbCursorShape.decode(
            width = width,
            height = height,
            hotspotX = 2,
            hotspotY = 1,
            pixelBytes = pixelBytes,
            maskBytes = maskBytes,
            pixelFormat = pf
        )

        assertNotNull(cursor)
        cursor!!
        assertEquals(5, cursor.width)
        assertEquals(3, cursor.height)
        assertEquals(2, cursor.hotspotX)
        assertEquals(1, cursor.hotspotY)

        // Row 0
        assertEquals(argb(50, 40, 0xAA), cursor.pixels[0 * 5 + 0])
        assertEquals(0x00000000, cursor.pixels[0 * 5 + 1])
        assertEquals(argb(50, 120, 0xAA), cursor.pixels[0 * 5 + 2])
        assertEquals(0x00000000, cursor.pixels[0 * 5 + 3])
        assertEquals(argb(50, 200, 0xAA), cursor.pixels[0 * 5 + 4])

        // Row 1
        assertEquals(0x00000000, cursor.pixels[1 * 5 + 0])
        assertEquals(argb(100, 80, 0xAA), cursor.pixels[1 * 5 + 1])
        assertEquals(argb(100, 120, 0xAA), cursor.pixels[1 * 5 + 2])
        assertEquals(argb(100, 160, 0xAA), cursor.pixels[1 * 5 + 3])
        assertEquals(0x00000000, cursor.pixels[1 * 5 + 4])

        // Row 2
        assertEquals(argb(150, 40, 0xAA), cursor.pixels[2 * 5 + 0])
        assertEquals(0x00000000, cursor.pixels[2 * 5 + 1])
        assertEquals(0x00000000, cursor.pixels[2 * 5 + 4])
    }

    @Test
    fun decodesWideCursorAcrossMultipleMaskBytesPerRow() {
        // Kursor 10x2 -> maskRowBytes = (10 + 7) / 8 = 2 byte per baris
        val width = 10
        val height = 2
        val pf = PixelFormat.RGB888_32BPP_LE
        val pixelBytes = ByteArray(width * height * 4)
        for (i in 0 until width * height) {
            pixelBytes[i * 4 + 0] = 0x11 // B
            pixelBytes[i * 4 + 1] = 0x22 // G
            pixelBytes[i * 4 + 2] = 0x33 // R
        }
        // Row 0: byte0 = 0x01 (hanya col 7), byte1 = 0xC0 (col 8 dan col 9)
        // Row 1: byte0 = 0x80 (hanya col 0), byte1 = 0x00
        val maskBytes = byteArrayOf(
            0x01, 0xC0.toByte(),
            0x80.toByte(), 0x00
        )

        val cursor = RfbCursorShape.decode(
            width = width,
            height = height,
            hotspotX = 9,
            hotspotY = 1,
            pixelBytes = pixelBytes,
            maskBytes = maskBytes,
            pixelFormat = pf
        )!!

        val expectedColor = argb(0x33, 0x22, 0x11)
        assertEquals(0x00000000, cursor.pixels[0])
        assertEquals(0x00000000, cursor.pixels[6])
        assertEquals(expectedColor, cursor.pixels[7])
        assertEquals(expectedColor, cursor.pixels[8])
        assertEquals(expectedColor, cursor.pixels[9])

        assertEquals(expectedColor, cursor.pixels[10])
        assertEquals(0x00000000, cursor.pixels[11])
        assertEquals(0x00000000, cursor.pixels[19])
    }

    @Test
    fun emptyCursorZeroDimensionReturnsNull() {
        val cursor = RfbCursorShape.decode(
            width = 0,
            height = 0,
            hotspotX = 0,
            hotspotY = 0,
            pixelBytes = ByteArray(0),
            maskBytes = ByteArray(0),
            pixelFormat = PixelFormat.RGB888_32BPP_LE
        )
        assertNull(cursor)
    }

    @Test
    fun truncatedMaskThrowsProtocolException() {
        try {
            RfbCursorShape.decode(
                width = 4,
                height = 2,
                hotspotX = 0,
                hotspotY = 0,
                pixelBytes = ByteArray(4 * 2 * 4),
                maskBytes = ByteArray(1), // butuh 2 byte
                pixelFormat = PixelFormat.RGB888_32BPP_LE
            )
            fail("Harus melempar RfbProtocolException saat bitmask terpotong")
        } catch (e: RfbProtocolException) {
            assertTrue(e.message!!.contains("bitmask", ignoreCase = true))
        }
    }

    @Test
    fun protocolCodecReadsCursorPseudoEncodingRectInFramebufferUpdate() {
        val fb = RfbFramebuffer(16, 16)
        val inflater = Inflater()
        try {
            val out = ByteArrayOutputStream()
            val dos = DataOutputStream(out)

            // FramebufferUpdate dengan 1 rect: Cursor (-239) 2x2 hotspot (1, 0)
            dos.writeByte(0) // messageType = FramebufferUpdate
            dos.writeByte(0) // padding
            dos.writeShort(1) // rectCount = 1
            dos.writeShort(1) // hotspotX = 1
            dos.writeShort(0) // hotspotY = 0
            dos.writeShort(2) // width = 2
            dos.writeShort(2) // height = 2
            dos.writeInt(RfbEncoding.CURSOR)

            // 4 piksel RGB888_32BPP_LE: putih, merah, hijau, biru
            dos.write(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x00))
            dos.write(byteArrayOf(0x00, 0x00, 0xFF.toByte(), 0x00))
            dos.write(byteArrayOf(0x00, 0xFF.toByte(), 0x00, 0x00))
            dos.write(byteArrayOf(0xFF.toByte(), 0x00, 0x00, 0x00))

            // Bitmask 2x2: row 0 = 11_000000 (0xC0), row 1 = 01_000000 (0x40)
            dos.writeByte(0xC0)
            dos.writeByte(0x40)
            dos.flush()

            val event = RfbProtocolCodec.readNextServerMessage(
                input = DataInputStream(ByteArrayInputStream(out.toByteArray())),
                framebuffer = fb,
                pixelFormat = PixelFormat.RGB888_32BPP_LE,
                zrleInflater = inflater
            ) as RfbProtocolCodec.ServerEvent.FrameUpdated

            assertTrue(event.cursorUpdated)
            val cursor = event.cursorShape
            assertNotNull(cursor)
            cursor!!
            assertEquals(2, cursor.width)
            assertEquals(2, cursor.height)
            assertEquals(1, cursor.hotspotX)
            assertEquals(0, cursor.hotspotY)
            assertEquals(0xFFFFFFFF.toInt(), cursor.pixels[0])
            assertEquals(0xFFFF0000.toInt(), cursor.pixels[1])
            assertEquals(0x00000000, cursor.pixels[2])
            assertEquals(0xFF0000FF.toInt(), cursor.pixels[3])
        } finally {
            inflater.end()
        }
    }

    private fun argb(r: Int, g: Int, b: Int): Int {
        return (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
    }
}
