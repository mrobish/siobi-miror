package id.mrobis.siobi.miror.rfb

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class RfbHandshakeAndAuthTest {

    @Test
    fun parseAndNegotiateSupportedVersions() {
        assertEquals(RfbVersion.V3_3, RfbVersion.parse("RFB 003.003\n"))
        assertEquals(RfbVersion.V3_7, RfbVersion.parse("RFB 003.007\n"))
        assertEquals(RfbVersion.V3_8, RfbVersion.parse("RFB 003.008\n"))

        assertEquals(RfbVersion.V3_3, RfbVersion.negotiate(RfbVersion(3, 3)))
        assertEquals(RfbVersion.V3_3, RfbVersion.negotiate(RfbVersion(3, 5)))
        assertEquals(RfbVersion.V3_7, RfbVersion.negotiate(RfbVersion(3, 7)))
        assertEquals(RfbVersion.V3_8, RfbVersion.negotiate(RfbVersion(3, 8)))
        assertEquals(RfbVersion.V3_8, RfbVersion.negotiate(RfbVersion(3, 9)))

        assertEquals("RFB 003.008\n", RfbVersion.V3_8.toWireString())
    }

    @Test
    fun rejectInvalidOrTooOldVersion() {
        assertThrows(RfbProtocolException::class.java) {
            RfbVersion.parse("HTTP/1.1 200")
        }
        assertThrows(RfbProtocolException::class.java) {
            RfbVersion.negotiate(RfbVersion(3, 2))
        }
        assertThrows(RfbProtocolException::class.java) {
            RfbVersion.negotiate(RfbVersion(2, 8))
        }
    }

    @Test
    fun desMatchesStandardFips46TestVector() {
        // Test vector standar FIPS 46-3 / Menezes:
        // Key = 133457799BBCDFF1, Plain = 0123456789ABCDEF -> Cipher = 85E813540F0AB405
        val key = hexToBytes("133457799BBCDFF1")
        val plain = hexToBytes("0123456789ABCDEF")
        val expected = hexToBytes("85E813540F0AB405")

        val actual = VncDesAuth.encryptBlock(plain, key)
        assertArrayEquals(expected, actual)
    }

    @Test
    fun vncAuthChallengeMatchesJceDesWithBitReversedKey() {
        val challenge = ByteArray(16) { i -> (i * 17 + 5).toByte() }
        val passwords = listOf("a", "rahasia", "12345678", "kataSandiLebihDari8")

        for (pwd in passwords) {
            val actual = VncDesAuth.encryptChallenge(challenge, pwd)

            // Referensi menggunakan JCE DES/ECB/NoPadding dengan kunci bit-reversed
            val key = VncDesAuth.deriveVncKey(pwd)
            val cipher = Cipher.getInstance("DES/ECB/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "DES"))
            val expected = cipher.doFinal(challenge)

            assertArrayEquals("Mismatch untuk panjang sandi ${pwd.length}", expected, actual)
        }
    }

    @Test
    fun vncPasswordTruncatesAtEightBytes() {
        val challenge = hexToBytes("00112233445566778899AABBCCDDEEFF")
        val r1 = VncDesAuth.encryptChallenge(challenge, "12345678")
        val r2 = VncDesAuth.encryptChallenge(challenge, "12345678EXTRA")
        assertArrayEquals(r1, r2)
    }

    @Test
    fun rfbConfigToStringNeverExposesPassword() {
        val secret = "SandiRahasiaBos99"
        val cfg = RfbConfig(host = "100.64.0.10", port = 5900, password = secret)
        assertFalse(cfg.toString().contains(secret))
        assertTrue(cfg.toString().contains("hasPassword=true"))
    }

    @Test
    fun securityHandshake38WithNoneAndReasonOnFailure() {
        // Skenario 3.8: server tawarkan [1 (None), 2 (VncAuth)], password kosong -> pilih None, SecurityResult=0
        val serverBytes = ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeByte(2) // 2 security types
                writeByte(1) // None
                writeByte(2) // VncAuth
                writeInt(0)  // SecurityResult OK
            }
        }.toByteArray()
        val clientOut = ByteArrayOutputStream()

        val chosen = RfbProtocolCodec.performSecurityHandshake(
            input = DataInputStream(ByteArrayInputStream(serverBytes)),
            output = DataOutputStream(clientOut),
            version = RfbVersion.V3_8,
            password = null
        )
        assertEquals(RfbSecurityType.NONE, chosen)
        assertArrayEquals(byteArrayOf(1), clientOut.toByteArray())

        // Skenario 3.8 gagal dengan reason string
        val reason = "Sandi tidak cocok"
        val failBytes = ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeByte(1)
                writeByte(2) // VncAuth
                write(ByteArray(16) { 0x42 })
                writeInt(1) // SecurityResult Failed
                val reasonUtf8 = reason.toByteArray(Charsets.UTF_8)
                writeInt(reasonUtf8.size)
                write(reasonUtf8)
            }
        }.toByteArray()

        val ex = assertThrows(RfbAuthException::class.java) {
            RfbProtocolCodec.performSecurityHandshake(
                input = DataInputStream(ByteArrayInputStream(failBytes)),
                output = DataOutputStream(ByteArrayOutputStream()),
                version = RfbVersion.V3_8,
                password = "salah"
            )
        }
        assertTrue(ex.message!!.contains(reason))
    }

    @Test
    fun securityHandshake33WithVncAuth() {
        val challenge = ByteArray(16) { it.toByte() }
        val serverBytes = ByteArrayOutputStream().apply {
            DataOutputStream(this).apply {
                writeInt(2) // VncAuth
                write(challenge)
                writeInt(0) // OK
            }
        }.toByteArray()
        val clientOut = ByteArrayOutputStream()

        val chosen = RfbProtocolCodec.performSecurityHandshake(
            input = DataInputStream(ByteArrayInputStream(serverBytes)),
            output = DataOutputStream(clientOut),
            version = RfbVersion.V3_3,
            password = "bosku"
        )
        assertEquals(RfbSecurityType.VNC_AUTH, chosen)
        assertArrayEquals(VncDesAuth.encryptChallenge(challenge, "bosku"), clientOut.toByteArray())
    }

    private fun hexToBytes(hex: String): ByteArray {
        val len = hex.length / 2
        return ByteArray(len) { i ->
            hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}
