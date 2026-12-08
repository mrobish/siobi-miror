package id.mrobis.siobi.miror.rfb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeOnLanTest {

    @Test
    fun parseMacFormats() {
        val expected = listOf(0xAA, 0xBB, 0xCC, 0xDD, 0xEE, 0xFF)
        for (raw in listOf("AA:BB:CC:DD:EE:FF", "aa-bb-cc-dd-ee-ff", "AABBCCDDEEFF")) {
            val parsed = WakeOnLan.parseMacAddress(raw)
            assertTrue(parsed != null)
            assertEquals(expected, parsed!!.map { it.toInt() and 0xFF })
        }
        assertNull(WakeOnLan.parseMacAddress("bukan-mac"))
        assertNull(WakeOnLan.parseMacAddress("AA:BB:CC"))
    }

    @Test
    fun magicPacketShape() {
        val mac = WakeOnLan.parseMacAddress("01:02:03:04:05:06")!!
        val packet = WakeOnLan.buildMagicPacket(mac)
        assertEquals(102, packet.size)
        assertTrue(packet.take(6).all { it == 0xFF.toByte() })
        assertEquals(mac.toList(), packet.drop(6).take(6))
        assertEquals(mac.toList(), packet.drop(96).take(6))
    }
}
