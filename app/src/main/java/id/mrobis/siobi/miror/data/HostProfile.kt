package id.mrobis.siobi.miror.data

import java.util.UUID

enum class HostOsType(val label: String, val shortLabel: String) {
    WINDOWS("Windows (TightVNC / UltraVNC)", "Windows"),
    LINUX_WAYLAND("Linux Wayland / Hyprland (wayvnc)", "Linux Wayland"),
    LINUX_X11("Linux X11 (x11vnc)", "Linux X11"),
    LAINNYA("Lainnya", "Lainnya");

    companion object {
        fun fromNameOrDefault(name: String?): HostOsType {
            return entries.firstOrNull { it.name == name } ?: LINUX_WAYLAND
        }
    }
}

/**
 * Metadata host VNC tersimpan.
 * Kata sandi TIDAK pernah disimpan pada model ini atau pada berkas JSON host.
 */
data class HostProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val address: String,
    val port: Int = DEFAULT_VNC_PORT,
    val osType: HostOsType = HostOsType.LINUX_WAYLAND,
    val notes: String = "",
    val macAddress: String = "",
    val pinned: Boolean = false,
    val lastConnectedAt: Long = 0L,
    val hasSavedPassword: Boolean = false
) {
    companion object {
        const val DEFAULT_VNC_PORT = 5900
    }
}
