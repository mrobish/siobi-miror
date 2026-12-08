package id.mrobis.siobi.miror.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface PasswordVault {
    fun savePassword(hostId: String, password: String)
    fun getPassword(hostId: String): String?
    fun deletePassword(hostId: String)
    fun hasPassword(hostId: String): Boolean
}

/**
 * Penyimpan kata sandi VNC terenkripsi memakai Android Keystore (AES-256-GCM).
 * Tidak pernah menyimpan kata sandi teks biasa ke disk dan tidak pernah mencatatnya ke log.
 */
class KeystorePasswordVault(context: Context) : PasswordVault {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    override fun savePassword(hostId: String, password: String) {
        if (password.isEmpty()) {
            deletePassword(hostId)
            return
        }
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val plainBytes = password.toByteArray(Charsets.UTF_8)
        val cipherBytes = try {
            cipher.doFinal(plainBytes)
        } finally {
            plainBytes.fill(0)
        }

        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val cipherB64 = Base64.encodeToString(cipherBytes, Base64.NO_WRAP)
        prefs.edit().putString(keyFor(hostId), "$ivB64:$cipherB64").apply()
    }

    override fun getPassword(hostId: String): String? {
        val stored = prefs.getString(keyFor(hostId), null) ?: return null
        val parts = stored.split(":", limit = 2)
        if (parts.size != 2) return null

        return try {
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherBytes = Base64.decode(parts[1], Base64.NO_WRAP)
            val secretKey = getOrCreateSecretKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            val plainBytes = cipher.doFinal(cipherBytes)
            try {
                String(plainBytes, Charsets.UTF_8)
            } finally {
                plainBytes.fill(0)
            }
        } catch (_: Exception) {
            // Jangan pernah memunculkan detail rahasia saat dekripsi gagal
            null
        }
    }

    override fun deletePassword(hostId: String) {
        prefs.edit().remove(keyFor(hostId)).apply()
    }

    override fun hasPassword(hostId: String): Boolean {
        return prefs.contains(keyFor(hostId))
    }

    private fun keyFor(hostId: String): String = "pwd_$hostId"

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "siobi_miror_vnc_pwd_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val PREFS_NAME = "siobi_miror_encrypted_vault"
    }
}
