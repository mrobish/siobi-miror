package id.mrobis.siobi.miror.rfb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlinx.coroutines.runBlocking
import java.net.ServerSocket
import kotlin.concurrent.thread

class VncNetworkScannerTest {

    @Test
    fun buildsSlash24TargetsExcludingLocalIpAndNetworkBroadcast() {
        val plan = VncNetworkScanner.buildSubnetPlan("192.168.1.50", 24)
        assertEquals("192.168.1.0/24", plan.cidrLabel)
        assertEquals("192.168.1.50", plan.localIp)
        // 254 host minus 1 alamat tablet sendiri = 253 target
        assertEquals(253, plan.targets.size)
        assertTrue(plan.targets.contains("192.168.1.1"))
        assertTrue(plan.targets.contains("192.168.1.254"))
        assertFalse(plan.targets.contains("192.168.1.0"))
        assertFalse(plan.targets.contains("192.168.1.255"))
        assertFalse(plan.targets.contains("192.168.1.50"))
        assertTrue(plan.targets.all { VncNetworkScanner.isPrivateRfc1918(it) })
    }

    @Test
    fun capsWiderPrefixesToSlash24AroundLocalIp() {
        val plan8 = VncNetworkScanner.buildSubnetPlan("10.20.30.40", 8)
        assertEquals("10.20.30.0/24", plan8.cidrLabel)
        assertEquals(253, plan8.targets.size)
        assertEquals("10.20.30.1", plan8.targets.first())
        assertEquals("10.20.30.254", plan8.targets.last())

        val plan16 = VncNetworkScanner.buildSubnetPlan("172.16.5.9", 16)
        assertEquals("172.16.5.0/24", plan16.cidrLabel)
        assertEquals(253, plan16.targets.size)
        assertFalse(plan16.targets.contains("172.16.5.9"))

        val plan20 = VncNetworkScanner.buildSubnetPlan("192.168.4.12", 20)
        assertEquals("192.168.4.0/24", plan20.cidrLabel)
        assertEquals(253, plan20.targets.size)
    }

    @Test
    fun respectsNarrowerSubnetPrefixSuchAsSlash26() {
        val plan = VncNetworkScanner.buildSubnetPlan("192.168.10.65", 26)
        assertEquals("192.168.10.64/26", plan.cidrLabel)
        // /26 = 62 host (65..126), minus .65 sendiri = 61 target
        assertEquals(61, plan.targets.size)
        assertEquals("192.168.10.66", plan.targets.first())
        assertEquals("192.168.10.126", plan.targets.last())
    }

    @Test
    fun rejectsPublicAndNonRfc1918Addresses() {
        val rejected = listOf(
            "8.8.8.8",
            "1.1.1.1",
            "127.0.0.1",
            "100.64.0.5",
            "169.254.1.10",
            "172.15.0.1",
            "172.32.0.1",
            "192.169.1.1",
            "203.0.113.5",
            "not.an.ip"
        )
        for (ip in rejected) {
            assertFalse("Seharusnya bukan RFC1918: $ip", VncNetworkScanner.isPrivateRfc1918(ip))
            try {
                VncNetworkScanner.buildSubnetPlan(ip, 24)
                fail("Seharusnya menolak pemindaian alamat non-RFC1918: $ip")
            } catch (_: IllegalArgumentException) {
                // diharapkan
            }
        }
    }

    @Test
    fun parsesValidRfbBannersAndRejectsInvalidOnes() {
        assertEquals(RfbVersion(3, 8), VncNetworkScanner.parseRfbBanner("RFB 003.008\n"))
        assertEquals(RfbVersion(3, 7), VncNetworkScanner.parseRfbBanner("RFB 003.007\n"))
        assertEquals(RfbVersion(3, 3), VncNetworkScanner.parseRfbBanner("RFB 003.003\n"))
        assertEquals(
            RfbVersion(3, 8),
            VncNetworkScanner.parseRfbBanner("RFB 003.008\nextra".toByteArray(Charsets.US_ASCII), 12)
        )

        val invalid = listOf(
            "",
            "RFB 003.008",      // kurang newline
            "RFB 003.00\n",     // terpotong
            "RFB 00a.008\n",    // bukan digit
            "RFB 002.008\n",    // versi major < 3
            "HTTP/1.1 200\n",   // bukan RFB
            "SSH-2.0-Open\n",   // SSH
            "RFB 003-008\n"     // pemisah salah
        )
        for (bad in invalid) {
            assertNull("Banner tidak sah harus menghasilkan null: '$bad'", VncNetworkScanner.parseRfbBanner(bad))
        }
        assertNull(VncNetworkScanner.parseRfbBanner("RFB 003".toByteArray(Charsets.US_ASCII), 7))
    }

    @Test
    fun probeHostReadsBannerAndClosesImmediatelyWithoutAuthAttempt() {
        FakeRfbServer(
            serverVersion = RfbVersion.V3_8,
            offeredSecurity = listOf(RfbSecurityType.VNC_AUTH),
            expectedPassword = "rahasia"
        ).use { server ->
            val discovered = VncNetworkScanner.probeHost(
                ip = "127.0.0.1",
                port = server.port,
                timeoutMs = 1000
            )
            assertNotNull(discovered)
            discovered!!
            assertEquals("127.0.0.1", discovered.ip)
            assertEquals(server.port, discovered.port)
            assertEquals(RfbVersion.V3_8, discovered.rfbVersion)

            // Beri jeda singkat untuk memastikan tidak ada negosiasi klien yang dikirim
            Thread.sleep(60)
            assertNull(
                "Pemindai DILARANG mengirim versi klien atau mencoba autentikasi",
                server.negotiatedClientVersion
            )
        }
    }

    @Test
    fun scanPortsDefaultIncludesVncAndAlternatePort() {
        assertEquals(listOf(5900, 5910), VncNetworkScanner.SCAN_PORTS)
        assertEquals(5910, VncNetworkScanner.ALTERNATE_VNC_PORT)
    }

    @Test
    fun scanSubnetProbesBothPortsAndReportsFoundPorts() {
        // Dua server banner RFB sungguhan di port efemeral berbeda pada host yang sama,
        // meniru VNC di port 5900 dan 5910 berjalan berdampingan.
        val servers = List(2) { ServerSocket(0) }
        try {
            val threads = servers.map { server ->
                thread(isDaemon = true) {
                    try {
                        server.accept().use { socket ->
                            socket.getOutputStream().write("RFB 003.008\n".toByteArray(Charsets.US_ASCII))
                            socket.getOutputStream().flush()
                            Thread.sleep(30)
                        }
                    } catch (_: Exception) {
                        // Server ditutup saat tes selesai.
                    }
                }
            }
            val ports = servers.map { it.localPort }.sorted()
            val plan = SubnetScanPlan(
                cidrLabel = "127.0.0.0/32",
                localIp = "127.0.0.2",
                targets = listOf("127.0.0.1")
            )
            var maxProgress: Pair<Int, Int>? = null
            val foundViaCallback = java.util.Collections.synchronizedList(mutableListOf<DiscoveredVncHost>())
            val results = runBlocking {
                VncNetworkScanner.scanSubnet(
                    plan = plan,
                    ports = ports,
                    timeoutMs = 1000,
                    maxConcurrency = 4,
                    onProgress = { scanned, total ->
                        // Callback bisa datang tidak berurutan dari probe paralel.
                        if (scanned >= (maxProgress?.first ?: 0)) maxProgress = scanned to total
                    },
                    onHostFound = { foundViaCallback.add(it) }
                )
            }
            threads.forEach { it.join(2000) }

            assertEquals(2, results.size)
            assertEquals(ports, results.map { it.port })
            assertTrue(results.all { it.ip == "127.0.0.1" && it.rfbVersion == RfbVersion(3, 8) })
            assertEquals(ports.toSet(), foundViaCallback.map { it.port }.toSet())
            // Kemajuan dari total maksimum dua putaran: 1 alamat x 2 port x 2 = 4,
            // dan di akhir dilaporkan penuh.
            assertEquals(4 to 4, maxProgress)
        } finally {
            servers.forEach { runCatching { it.close() } }
        }
    }

    @Test
    fun mergeDiscoveredHostsDeduplicatesSameIpPortKeepsDifferentPortsStableOrder() {
        val first = listOf(
            DiscoveredVncHost("192.168.1.10", 5900, RfbVersion(3, 8)),
            DiscoveredVncHost("192.168.1.11", 5910, RfbVersion(3, 8))
        )
        val second = listOf(
            // Duplikat alamat+port yang sama dari putaran kedua: digabung satu.
            DiscoveredVncHost("192.168.1.10", 5900, RfbVersion(3, 8)),
            // Alamat sama port beda: tetap dua entri.
            DiscoveredVncHost("192.168.1.10", 5910, RfbVersion(3, 8)),
            // Temuan baru putaran kedua.
            DiscoveredVncHost("192.168.1.12", 5900, RfbVersion(3, 7))
        )
        val merged = VncNetworkScanner.mergeDiscoveredHosts(first, second)
        assertEquals(
            listOf(
                "192.168.1.10" to 5900,
                "192.168.1.11" to 5910,
                "192.168.1.10" to 5910,
                "192.168.1.12" to 5900
            ),
            merged.map { it.ip to it.port }
        )
        // Putaran kosong tidak mengubah hasil.
        assertEquals(first, VncNetworkScanner.mergeDiscoveredHosts(first, emptyList()))
        assertEquals(second, VncNetworkScanner.mergeDiscoveredHosts(emptyList(), second))
    }

    @Test
    fun scanDefaultsUseLongerTimeoutAndHigherConcurrency() {
        assertEquals(900, VncNetworkScanner.DEFAULT_TIMEOUT_MS)
        assertEquals(64, VncNetworkScanner.DEFAULT_CONCURRENCY)
    }
}
