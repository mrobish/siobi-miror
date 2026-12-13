package id.mrobis.siobi.miror.rfb

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

data class DiscoveredVncHost(
    val ip: String,
    val port: Int,
    val rfbVersion: RfbVersion
)

data class SubnetScanPlan(
    val cidrLabel: String,
    val localIp: String,
    val targets: List<String>
)

/**
 * Pemindai server VNC di subnet Wi-Fi lokal (hanya alamat privat RFC1918, maksimal /24,
 * port 5900 untuk VNC biasa dan 5910 untuk server VNC port alternatif). Pemindaian HANYA membaca
 * banner RFB lalu segera menutup koneksi;
 * tidak pernah mengirim permintaan autentikasi atau mencoba kata sandi.
 */
object VncNetworkScanner {

    const val VNC_PORT = 5900
    const val ALTERNATE_VNC_PORT = 5910

    /** Port yang dipindai secara bawaan: VNC biasa dan port alternatif. */
    val SCAN_PORTS: List<Int> = listOf(VNC_PORT, ALTERNATE_VNC_PORT)
    const val DEFAULT_TIMEOUT_MS = 900
    const val DEFAULT_CONCURRENCY = 64
    const val MAX_PREFIX_HOSTS = 254

    fun parseIpv4(ip: String): IntArray? {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return null
        val octets = IntArray(4)
        for (i in 0 until 4) {
            val part = parts[i]
            if (part.isEmpty() || part.length > 3 || !part.all { it.isDigit() }) return null
            val v = part.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            octets[i] = v
        }
        return octets
    }

    fun isPrivateRfc1918(ip: String): Boolean {
        val octets = parseIpv4(ip) ?: return false
        return isPrivateRfc1918(octets)
    }

    fun isPrivateRfc1918(octets: IntArray): Boolean {
        if (octets.size != 4) return false
        val b0 = octets[0]
        val b1 = octets[1]
        return when {
            b0 == 10 -> true
            b0 == 172 && b1 in 16..31 -> true
            b0 == 192 && b1 == 168 -> true
            else -> false
        }
    }

    fun ipv4ToLong(octets: IntArray): Long {
        return ((octets[0].toLong() and 0xFFL) shl 24) or
            ((octets[1].toLong() and 0xFFL) shl 16) or
            ((octets[2].toLong() and 0xFFL) shl 8) or
            (octets[3].toLong() and 0xFFL)
    }

    fun longToIpv4(value: Long): String {
        val b0 = (value ushr 24) and 0xFFL
        val b1 = (value ushr 16) and 0xFFL
        val b2 = (value ushr 8) and 0xFFL
        val b3 = value and 0xFFL
        return "$b0.$b1.$b2.$b3"
    }

    /**
     * Membangun daftar alamat IP target dari IPv4 lokal dan prefix length.
     * - Menolak alamat di luar rentang privat RFC1918 (10/8, 172.16/12, 192.168/16).
     * - Bila prefix lebih lebar dari /24 (mis. /16 atau /8), otomatis dibatasi ke /24
     *   di sekitar [localIp] (maksimal 254 host).
     * - Mengecualikan alamat perangkat sendiri ([localIp]).
     */
    fun buildSubnetPlan(localIp: String, prefixLength: Int): SubnetScanPlan {
        val octets = parseIpv4(localIp)
            ?: throw IllegalArgumentException("Alamat IPv4 lokal tidak valid: '$localIp'.")
        if (!isPrivateRfc1918(octets)) {
            throw IllegalArgumentException(
                "Pemindaian ditolak: alamat $localIp bukan jaringan privat RFC1918 (10.x, 172.16-31.x, 192.168.x)."
            )
        }
        require(prefixLength in 0..32) {
            "Panjang prefix subnet tidak valid: /$prefixLength"
        }

        val effectivePrefix = maxOf(prefixLength, 24)
        val ipLong = ipv4ToLong(octets)
        val hostBits = 32 - effectivePrefix
        val mask = if (effectivePrefix == 0) 0L else (0xFFFFFFFFL shl hostBits) and 0xFFFFFFFFL
        val networkAddr = ipLong and mask
        val broadcastAddr = networkAddr or (mask.inv() and 0xFFFFFFFFL)
        val cidrLabel = "${longToIpv4(networkAddr)}/$effectivePrefix"

        if (effectivePrefix >= 31) {
            return SubnetScanPlan(
                cidrLabel = cidrLabel,
                localIp = longToIpv4(ipLong),
                targets = emptyList()
            )
        }

        val firstHost = networkAddr + 1L
        val lastHost = broadcastAddr - 1L
        val hostCount = (lastHost - firstHost + 1L).coerceAtMost(MAX_PREFIX_HOSTS.toLong()).toInt()
        val targets = ArrayList<String>(hostCount)
        for (addr in firstHost..lastHost) {
            if (targets.size >= MAX_PREFIX_HOSTS) break
            if (addr == ipLong) continue
            val candidateIp = longToIpv4(addr)
            if (isPrivateRfc1918(candidateIp)) {
                targets.add(candidateIp)
            }
        }

        return SubnetScanPlan(
            cidrLabel = cidrLabel,
            localIp = longToIpv4(ipLong),
            targets = targets
        )
    }

    /**
     * Mem-parse banner protokol RFB (mis. "RFB 003.008\n").
     * Mengembalikan null jika data tidak sesuai format banner RFB yang sah.
     */
    fun parseRfbBanner(raw: ByteArray, length: Int = raw.size): RfbVersion? {
        if (length < 12 || raw.size < 12) return null
        val text = String(raw, 0, 12, Charsets.US_ASCII)
        return parseRfbBanner(text)
    }

    fun parseRfbBanner(banner: String): RfbVersion? {
        if (banner.length != 12) return null
        if (!banner.startsWith("RFB ") || banner[7] != '.' || banner[11] != '\n') return null
        val majorStr = banner.substring(4, 7)
        val minorStr = banner.substring(8, 11)
        if (!majorStr.all { it.isDigit() } || !minorStr.all { it.isDigit() }) return null
        val major = majorStr.toIntOrNull() ?: return null
        val minor = minorStr.toIntOrNull() ?: return null
        if (major < 3) return null
        return RfbVersion(major, minor)
    }

    /**
     * Menghubungi satu alamat pada [port] (bawaan 5900), membaca 12 byte banner RFB,
     * lalu langsung menutup koneksi tanpa mengirim paket autentikasi apa pun.
     */
    fun probeHost(
        ip: String,
        port: Int = VNC_PORT,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS
    ): DiscoveredVncHost? {
        val socket = Socket()
        return try {
            socket.connect(InetSocketAddress(ip, port), timeoutMs)
            socket.soTimeout = timeoutMs
            val input = socket.getInputStream()
            val buf = ByteArray(12)
            var totalRead = 0
            while (totalRead < 12) {
                val n = input.read(buf, totalRead, 12 - totalRead)
                if (n <= 0) break
                totalRead += n
            }
            val version = parseRfbBanner(buf, totalRead) ?: return null
            DiscoveredVncHost(ip = ip, port = port, rfbVersion = version)
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        } finally {
            try {
                socket.close()
            } catch (_: IOException) {
                // Abaikan error saat menutup socket
            }
        }
    }


    /**
     * Menggabungkan hasil dua putaran pindai tanpa duplikat alamat+port.
     * Urutan stabil: hasil putaran pertama lebih dulu, lalu temuan baru
     * putaran kedua sesuai urutan masuknya.
     */
    fun mergeDiscoveredHosts(
        firstRound: List<DiscoveredVncHost>,
        secondRound: List<DiscoveredVncHost>
    ): List<DiscoveredVncHost> =
        (firstRound + secondRound).distinctBy { it.ip to it.port }

    /**
     * Memindai seluruh alamat dalam [plan] pada semua [ports] (bawaan 5900 dan 5910)
     * secara paralel dengan batas konkurensi [maxConcurrency] untuk total seluruh
     * percobaan, sehingga dua port tidak menggandakan beban jaringan. Dua putaran: putaran kedua hanya mengulang alamat+port yang belum
     * menjawab. Kemajuan dilaporkan per percobaan dari total maksimum
     * dua putaran dan tidak pernah mundur. Dapat dibatalkan kapan saja melalui
     * pembatalan coroutine. Hasil membawa port yang ditemukan pada tiap host.
     */
    suspend fun scanSubnet(
        plan: SubnetScanPlan,
        ports: List<Int> = SCAN_PORTS,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        maxConcurrency: Int = DEFAULT_CONCURRENCY,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        onProgress: (scanned: Int, total: Int) -> Unit = { _, _ -> },
        onHostFound: (DiscoveredVncHost) -> Unit = {}
    ): List<DiscoveredVncHost> {
        val targets = plan.targets
        val scanPorts = ports.distinct().filter { it in 1..65535 }
        // Dua putaran: total maksimum = 2 x alamat x port. Kemajuan hanya naik;
        // di akhir dilaporkan penuh walau putaran kedua lebih sedikit.
        val total = targets.size * scanPorts.size * 2
        onProgress(0, total)
        if (total == 0) return emptyList()

        val concurrency = maxConcurrency.coerceIn(1, 64)
        val semaphore = Semaphore(concurrency)
        val scannedCounter = AtomicInteger(0)
        val reportedKeys = java.util.Collections.synchronizedSet(mutableSetOf<Pair<String, Int>>())

        suspend fun probeRound(
            attempts: List<Pair<String, Int>>
        ): Pair<List<DiscoveredVncHost>, List<Pair<String, Int>>> = coroutineScope {
            val jobs = attempts.map { (ip, port) ->
                async(ioDispatcher) {
                    semaphore.withPermit {
                        val found = try {
                            withContext(ioDispatcher) {
                                probeHost(ip = ip, port = port, timeoutMs = timeoutMs)
                            }
                        } catch (e: CancellationException) {
                            throw e
                        }
                        if (found != null && reportedKeys.add(found.ip to found.port)) {
                            onHostFound(found)
                        }
                        val done = scannedCounter.incrementAndGet()
                        onProgress(done, total)
                        (ip to port) to found
                    }
                }
            }
            val outcomes = jobs.awaitAll()
            val foundHosts = outcomes.mapNotNull { it.second }
            val unanswered = outcomes.filter { it.second == null }.map { it.first }
            foundHosts to unanswered
        }

        val firstAttempts = targets.flatMap { ip -> scanPorts.map { port -> ip to port } }
        val (firstFound, unanswered) = probeRound(firstAttempts)
        // Putaran kedua hanya mengulang alamat+port yang belum menjawab,
        // supaya laptop yang lambat menjawab tetap terdeteksi.
        val (secondFound, _) = if (unanswered.isEmpty()) {
            emptyList<DiscoveredVncHost>() to unanswered
        } else {
            probeRound(unanswered)
        }
        onProgress(total, total)

        return mergeDiscoveredHosts(firstFound, secondFound)
            .sortedWith(
                compareBy<DiscoveredVncHost> { host ->
                    parseIpv4(host.ip)?.let { ipv4ToLong(it) } ?: Long.MAX_VALUE
                }.thenBy { it.port }
            )
    }

    /** Kompatibilitas pemanggil lama yang memindai satu [port] saja. */
    suspend fun scanSubnet(
        plan: SubnetScanPlan,
        port: Int,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS,
        maxConcurrency: Int = DEFAULT_CONCURRENCY,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
        onProgress: (scanned: Int, total: Int) -> Unit = { _, _ -> },
        onHostFound: (DiscoveredVncHost) -> Unit = {}
    ): List<DiscoveredVncHost> = scanSubnet(
        plan = plan,
        ports = listOf(port),
        timeoutMs = timeoutMs,
        maxConcurrency = maxConcurrency,
        ioDispatcher = ioDispatcher,
        onProgress = onProgress,
        onHostFound = onHostFound
    )
}
