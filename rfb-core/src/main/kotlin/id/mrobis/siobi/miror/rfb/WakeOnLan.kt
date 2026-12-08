package id.mrobis.siobi.miror.rfb

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Wake-on-LAN: paket ajaib UDP untuk membangunkan komputer dari tidur/mati.
 */
object WakeOnLan {

    fun parseMacAddress(raw: String): ByteArray? {
        val cleaned = raw.trim().replace("-", ":").replace(".", ":")
        val parts = cleaned.split(":").filter { it.isNotEmpty() }
        val hex = when {
            parts.size == 6 && parts.all { it.length == 2 } -> parts.joinToString("")
            parts.size == 1 && parts[0].length == 12 -> parts[0]
            else -> return null
        }
        if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return ByteArray(6) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    fun buildMagicPacket(mac: ByteArray): ByteArray {
        require(mac.size == 6) { "Alamat MAC harus 6 byte" }
        val packet = ByteArray(102)
        for (i in 0 until 6) packet[i] = 0xFF.toByte()
        for (repeat in 0 until 16) {
            mac.copyInto(packet, 6 + repeat * 6)
        }
        return packet
    }

    /** Kirim paket ajaib ke broadcast. Mengembalikan true bila terkirim. */
    fun send(rawMac: String, broadcastAddress: String = "255.255.255.255", port: Int = 9): Boolean {
        val mac = parseMacAddress(rawMac) ?: return false
        val payload = buildMagicPacket(mac)
        return try {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                val address = InetAddress.getByName(broadcastAddress)
                // Kirim tiga kali, UDP tidak menjamin sampai.
                repeat(3) {
                    socket.send(DatagramPacket(payload, payload.size, address, port))
                }
            }
            true
        } catch (e: Exception) {
            false
        }
    }
}
