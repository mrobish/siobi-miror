package id.mrobis.siobi.miror

import id.mrobis.siobi.miror.data.HostOsType
import id.mrobis.siobi.miror.data.HostProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HostProfileTest {

    @Test
    fun defaultPortIs5900AndPasswordFlagDefaultsFalse() {
        val host = HostProfile(name = "Laptop Linux", address = "100.64.0.10")
        assertEquals(5900, host.port)
        assertFalse(host.hasSavedPassword)
        assertEquals(HostOsType.LINUX_WAYLAND, host.osType)
    }

    @Test
    fun osTypeFallbackHandlesUnknownValue() {
        assertEquals(HostOsType.WINDOWS, HostOsType.fromNameOrDefault("WINDOWS"))
        assertEquals(HostOsType.LINUX_X11, HostOsType.fromNameOrDefault("LINUX_X11"))
        assertEquals(HostOsType.LINUX_WAYLAND, HostOsType.fromNameOrDefault("UNKNOWN"))
    }
}
