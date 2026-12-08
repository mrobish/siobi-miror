package id.mrobis.siobi.miror.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import id.mrobis.siobi.miror.rfb.VncNetworkScanner
import java.net.Inet4Address
import java.net.NetworkInterface

sealed interface WifiSubnetDetectionResult {
    data class Available(
        val localIp: String,
        val prefixLength: Int
    ) : WifiSubnetDetectionResult

    data class Unavailable(
        val reason: String
    ) : WifiSubnetDetectionResult
}

/**
 * Mengambil alamat IPv4 privat RFC1918 dan prefix length dari jaringan Wi-Fi aktif tablet
 * hanya dengan izin ACCESS_NETWORK_STATE / ACCESS_WIFI_STATE (tanpa izin lokasi).
 */
object LocalWifiNetworkInfo {

    fun detectLocalWifiSubnet(context: Context): WifiSubnetDetectionResult {
        val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return WifiSubnetDetectionResult.Unavailable(
                "Layanan jaringan Android tidak tersedia di perangkat ini."
            )

        // Prioritaskan jaringan Wi-Fi aktif (termasuk saat VPN/Tailscale juga aktif di atas Wi-Fi)
        val wifiNetworks = findWifiNetworks(cm)
        var foundPublicOnly = false

        for (network in wifiNetworks) {
            val linkProps = cm.getLinkProperties(network) ?: continue
            for (linkAddr in linkProps.linkAddresses) {
                val addr = linkAddr.address
                if (addr !is Inet4Address || addr.isLoopbackAddress) continue
                val ipText = addr.hostAddress ?: continue
                if (VncNetworkScanner.isPrivateRfc1918(ipText)) {
                    val prefix = linkAddr.prefixLength.coerceIn(0, 32)
                    return WifiSubnetDetectionResult.Available(localIp = ipText, prefixLength = prefix)
                } else {
                    foundPublicOnly = true
                }
            }
        }

        // Fallback baca antarmuka Wi-Fi langsung jika LinkProperties tidak melaporkan IPv4
        val fallback = detectFromNetworkInterfaces()
        if (fallback != null) {
            return fallback
        }

        return if (foundPublicOnly) {
            WifiSubnetDetectionResult.Unavailable(
                "Alamat IPv4 Wi-Fi saat ini bukan subnet privat lokal (RFC1918). Pemindaian hanya diizinkan pada jaringan lokal privat."
            )
        } else {
            WifiSubnetDetectionResult.Unavailable(
                "Tablet tidak terhubung ke Wi-Fi lokal atau alamat IPv4 lokal belum tersedia. Sambungkan tablet ke Wi-Fi yang sama dengan laptop Anda."
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun findWifiNetworks(cm: ConnectivityManager): List<Network> {
        val result = mutableListOf<Network>()
        val active = cm.activeNetwork
        if (active != null) {
            val caps = cm.getNetworkCapabilities(active)
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                result.add(active)
            }
        }
        val all = cm.allNetworks
        for (net in all) {
            if (net == active) continue
            val caps = cm.getNetworkCapabilities(net) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            ) {
                result.add(net)
            }
        }
        return result
    }

    private fun detectFromNetworkInterfaces(): WifiSubnetDetectionResult.Available? {
        return try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                val name = nif.name.lowercase()
                val looksLikeWifi = name.startsWith("wlan") || name.startsWith("wifi") || name.startsWith("ap")
                if (!looksLikeWifi) continue
                for (ifaceAddr in nif.interfaceAddresses) {
                    val addr = ifaceAddr.address
                    if (addr !is Inet4Address || addr.isLoopbackAddress) continue
                    val ipText = addr.hostAddress ?: continue
                    if (VncNetworkScanner.isPrivateRfc1918(ipText)) {
                        val prefix = ifaceAddr.networkPrefixLength.toInt().coerceIn(0, 32)
                        return WifiSubnetDetectionResult.Available(localIp = ipText, prefixLength = prefix)
                    }
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }
}
