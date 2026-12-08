package id.mrobis.siobi.miror.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Mengelola daftar host tersimpan di penyimpanan privat aplikasi (hosts.json)
 * dan kata sandi terenkripsi melalui PasswordVault (Android Keystore).
 */
class HostRepository(
    context: Context,
    private val vault: PasswordVault = KeystorePasswordVault(context)
) {
    private val hostsFile = File(context.applicationContext.filesDir, HOSTS_FILE_NAME)

    private val _hosts = MutableStateFlow<List<HostProfile>>(emptyList())
    val hosts: StateFlow<List<HostProfile>> = _hosts.asStateFlow()

    init {
        _hosts.value = loadFromDisk()
    }

    fun saveHost(
        profile: HostProfile,
        newPassword: String? = null,
        clearSavedPassword: Boolean = false
    ): HostProfile {
        when {
            clearSavedPassword -> vault.deletePassword(profile.id)
            !newPassword.isNullOrEmpty() -> vault.savePassword(profile.id, newPassword)
        }

        val updated = profile.copy(
            name = profile.name.trim(),
            address = profile.address.trim(),
            port = profile.port.coerceIn(1, 65535),
            notes = profile.notes.trim(),
            macAddress = profile.macAddress.trim(),
            hasSavedPassword = vault.hasPassword(profile.id)
        )

        val current = _hosts.value.toMutableList()
        val idx = current.indexOfFirst { it.id == updated.id }
        if (idx >= 0) {
            current[idx] = updated
        } else {
            current.add(updated)
        }
        val sorted = current.sortedByDescending { it.pinned }
        persistToDisk(sorted)
        _hosts.value = sorted
        return updated
    }

    fun deleteHost(hostId: String) {
        vault.deletePassword(hostId)
        val updated = _hosts.value.filterNot { it.id == hostId }
        persistToDisk(updated)
        _hosts.value = updated
    }

    fun getPassword(hostId: String): String? = vault.getPassword(hostId)

    /** Ekspor daftar host sebagai JSON, tanpa kata sandi. */
    fun exportHostsJson(): String {
        val arr = JSONArray()
        for (host in _hosts.value) {
            arr.put(JSONObject().apply {
                put("name", host.name)
                put("address", host.address)
                put("port", host.port)
                put("osType", host.osType.name)
                put("notes", host.notes)
                put("macAddress", host.macAddress)
                put("pinned", host.pinned)
                put("lastConnectedAt", host.lastConnectedAt)
            })
        }
        return arr.toString(2)
    }

    /** Impor daftar host dari JSON ekspor. Mengembalikan jumlah host baru. */
    fun importHostsJson(text: String): Int {
        val arr = JSONArray(text)
        var added = 0
        val current = _hosts.value.toMutableList()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val name = obj.optString("name", "").trim()
            val address = obj.optString("address", "").trim()
            if (name.isEmpty() || address.isEmpty()) continue
            if (current.any { it.address == address && it.port == obj.optInt("port", 5900) }) continue
            current.add(
                HostProfile(
                    name = name,
                    address = address,
                    port = obj.optInt("port", HostProfile.DEFAULT_VNC_PORT).coerceIn(1, 65535),
                    osType = HostOsType.fromNameOrDefault(obj.optString("osType", null)),
                    notes = obj.optString("notes", ""),
                    macAddress = obj.optString("macAddress", ""),
                    pinned = obj.optBoolean("pinned", false),
                    lastConnectedAt = obj.optLong("lastConnectedAt", 0L)
                )
            )
            added++
        }
        if (added > 0) {
            val sorted = current.sortedByDescending { it.pinned }
            persistToDisk(sorted)
            _hosts.value = sorted
        }
        return added
    }

    private fun loadFromDisk(): List<HostProfile> {
        if (!hostsFile.exists()) return emptyList()
        return try {
            val text = hostsFile.readText(Charsets.UTF_8)
            val arr = JSONArray(text)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val id = obj.getString("id")
                    add(
                        HostProfile(
                            id = id,
                            name = obj.optString("name", ""),
                            address = obj.optString("address", ""),
                            port = obj.optInt("port", HostProfile.DEFAULT_VNC_PORT),
                            osType = HostOsType.fromNameOrDefault(obj.optString("osType", null)),
                            notes = obj.optString("notes", ""),
                            macAddress = obj.optString("macAddress", ""),
                            pinned = obj.optBoolean("pinned", false),
                            hasSavedPassword = vault.hasPassword(id)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun persistToDisk(list: List<HostProfile>) {
        val arr = JSONArray()
        for (host in list) {
            val obj = JSONObject().apply {
                put("id", host.id)
                put("name", host.name)
                put("address", host.address)
                put("port", host.port)
                put("osType", host.osType.name)
                put("notes", host.notes)
                put("macAddress", host.macAddress)
                put("pinned", host.pinned)
                put("lastConnectedAt", host.lastConnectedAt)
            }
            arr.put(obj)
        }
        val tmpFile = File(hostsFile.parentFile, "$HOSTS_FILE_NAME.tmp")
        tmpFile.writeText(arr.toString(2), Charsets.UTF_8)
        if (!tmpFile.renameTo(hostsFile)) {
            hostsFile.writeText(arr.toString(2), Charsets.UTF_8)
            tmpFile.delete()
        }
    }

    companion object {
        private const val HOSTS_FILE_NAME = "hosts.json"
    }
}
