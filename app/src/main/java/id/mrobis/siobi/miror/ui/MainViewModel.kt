package id.mrobis.siobi.miror.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import id.mrobis.siobi.miror.data.HostProfile
import id.mrobis.siobi.miror.data.HostRepository
import id.mrobis.siobi.miror.network.LocalWifiNetworkInfo
import id.mrobis.siobi.miror.network.WifiSubnetDetectionResult
import id.mrobis.siobi.miror.rfb.DiscoveredVncHost
import id.mrobis.siobi.miror.rfb.RfbClient
import id.mrobis.siobi.miror.rfb.RfbConfig
import id.mrobis.siobi.miror.rfb.RfbConnectionState
import id.mrobis.siobi.miror.rfb.RfbCursorShape
import id.mrobis.siobi.miror.rfb.RfbPointerButton
import id.mrobis.siobi.miror.rfb.ScrollDirection
import id.mrobis.siobi.miror.rfb.VncNetworkScanner
import id.mrobis.siobi.miror.rfb.WakeOnLan
import id.mrobis.siobi.miror.rfb.X11KeySyms
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

enum class AppScreen {
    HOST_LIST,
    MIRROR,
    GUIDE,
    FILES
}

data class FrameRenderState(
    val bitmap: Bitmap? = null,
    val width: Int = 0,
    val height: Int = 0,
    val revision: Long = 0L
)

data class CursorRenderState(
    val bitmap: Bitmap? = null,
    val width: Int = 0,
    val height: Int = 0,
    val hotspotX: Int = 0,
    val hotspotY: Int = 0,
    val revision: Long = 0L
)

data class PointerState(
    val x: Int = 0,
    val y: Int = 0,
    val initialized: Boolean = false,
    val lastActivityMs: Long = 0L
)

data class NetworkScanUiState(
    val isOpen: Boolean = false,
    val isScanning: Boolean = false,
    val cidrLabel: String? = null,
    val scannedCount: Int = 0,
    val totalCount: Int = 0,
    val results: List<DiscoveredVncHost> = emptyList(),
    val errorMessage: String? = null,
    val wasCancelled: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = HostRepository(application)
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val hosts: StateFlow<List<HostProfile>> = repository.hosts

    private val _screen = MutableStateFlow(AppScreen.HOST_LIST)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _selectedHostId = MutableStateFlow<String?>(null)
    val selectedHostId: StateFlow<String?> = _selectedHostId.asStateFlow()

    private val _activeHost = MutableStateFlow<HostProfile?>(null)
    val activeHost: StateFlow<HostProfile?> = _activeHost.asStateFlow()

    private val _frameState = MutableStateFlow(FrameRenderState())
    val frameState: StateFlow<FrameRenderState> = _frameState.asStateFlow()

    private val _cursorState = MutableStateFlow(CursorRenderState())
    val cursorState: StateFlow<CursorRenderState> = _cursorState.asStateFlow()

    private val _pointerState = MutableStateFlow(PointerState())
    val pointerState: StateFlow<PointerState> = _pointerState.asStateFlow()

    private val _scanState = MutableStateFlow(NetworkScanUiState())
    val scanState: StateFlow<NetworkScanUiState> = _scanState.asStateFlow()

    private val _showMirrorIntro = MutableStateFlow(!prefs.getBoolean(KEY_MIRROR_INTRO_SEEN, false))
    val showMirrorIntro: StateFlow<Boolean> = _showMirrorIntro.asStateFlow()

    private val _ctrlActive = MutableStateFlow(false)
    val ctrlActive: StateFlow<Boolean> = _ctrlActive.asStateFlow()

    private val _altActive = MutableStateFlow(false)
    val altActive: StateFlow<Boolean> = _altActive.asStateFlow()

    /** Status online per host: true siap, false tidak terjangkau, belum ada = memeriksa. */
    private val _hostOnline = MutableStateFlow<Map<String, Boolean>>(emptyMap())
    val hostOnline: StateFlow<Map<String, Boolean>> = _hostOnline.asStateFlow()

    /** Mode hanya lihat: sentuhan dan keyboard tidak diteruskan ke laptop. */
    private val _viewOnly = MutableStateFlow(false)
    val viewOnly: StateFlow<Boolean> = _viewOnly.asStateFlow()

    /** Teks clipboard terakhir yang diterima dari laptop. */
    private val _remoteClipboard = MutableStateFlow<String?>(null)
    val remoteClipboard: StateFlow<String?> = _remoteClipboard.asStateFlow()

    /** Pesan singkat untuk ditampilkan ke pengguna. */
    private val _notice = MutableStateFlow<String?>(null)
    val notice: StateFlow<String?> = _notice.asStateFlow()

    private var userWantsDisconnect = false
    private var reconnectAttempts = 0

    /** Kualitas gambar: 0 jernih, 1 seimbang, 2 hemat data. */
    private val _qualityMode = MutableStateFlow(prefs.getInt(KEY_QUALITY_MODE, 1))
    val qualityMode: StateFlow<Int> = _qualityMode.asStateFlow()

    /** Statistik koneksi: frame per detik. */
    private val _statsFps = MutableStateFlow(0)
    val statsFps: StateFlow<Int> = _statsFps.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val recorder = SessionRecorder(application)
    private var recordJob: Job? = null

    private val bitmapLock = Any()
    private var pixelScratch = IntArray(0)
    private var bufferA: Bitmap? = null
    private var bufferB: Bitmap? = null
    private var useBufferA = true
    private var cursorRevision = 0L

    private var scanJob: Job? = null

    private val rfbClient = RfbClient(
        onFrameUpdated = { publishLatestFrame() },
        onServerCutText = { text -> _remoteClipboard.value = text },
        onCursorUpdated = { shape -> publishCursorShape(shape) }
    )

    private fun startHostOnlinePolling() {
        viewModelScope.launch {
            while (isActive) {
                if (_screen.value == AppScreen.HOST_LIST) {
                    val currentHosts = hosts.value
                    if (currentHosts.isNotEmpty()) {
                        val results = withContext(Dispatchers.IO) {
                            currentHosts.associate { host ->
                                host.id to probeHost(host.address, host.port)
                            }
                        }
                        _hostOnline.value = results
                    }
                }
                delay(15_000)
            }
        }
    }

    private fun probeHost(address: String, port: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(address, port), 1_500)
                true
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun startAutoReconnect() {
        viewModelScope.launch {
            connectionState.collect { state ->
                when (state) {
                    is RfbConnectionState.Connected -> {
                        reconnectAttempts = 0
                        val host = _activeHost.value
                        if (host != null) {
                            val updated = host.copy(
                                lastConnectedAt = System.currentTimeMillis()
                            )
                            _activeHost.value = updated
                            repository.saveHost(updated, null, false)
                        }
                    }
                    is RfbConnectionState.Error -> {
                        val host = _activeHost.value
                        if (!userWantsDisconnect && host != null &&
                            (_screen.value == AppScreen.MIRROR ||
                                _screen.value == AppScreen.FILES) && reconnectAttempts < 5
                        ) {
                            reconnectAttempts++
                            _notice.value =
                                "Koneksi terputus, menyambung ulang ($reconnectAttempts/5)..."
                            delay(3_000)
                            if (!userWantsDisconnect &&
                                (_screen.value == AppScreen.MIRROR ||
                                    _screen.value == AppScreen.FILES)
                            ) {
                                connectInternal(host)
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun startStats() {
        viewModelScope.launch {
            var lastFrames = 0L
            while (isActive) {
                delay(1_000)
                val frames = rfbClient.framesReceived
                _statsFps.value = (frames - lastFrames).toInt().coerceAtLeast(0)
                lastFrames = frames
            }
        }
    }

    fun cycleQualityMode() {
        val next = (_qualityMode.value + 1) % 3
        _qualityMode.value = next
        prefs.edit().putInt(KEY_QUALITY_MODE, next).apply()
        _notice.value = when (next) {
            0 -> "Kualitas Jernih. Berlaku pada koneksi berikutnya."
            2 -> "Kualitas Hemat data. Berlaku pada koneksi berikutnya."
            else -> "Kualitas Seimbang. Berlaku pada koneksi berikutnya."
        }
    }

    fun toggleRecording() {
        if (_isRecording.value) {
            recordJob?.cancel()
            recordJob = null
            viewModelScope.launch(Dispatchers.IO) {
                val saved = recorder.stop()
                withContext(Dispatchers.Main) {
                    _isRecording.value = false
                    _notice.value = if (saved) {
                        "Rekaman tersimpan di Movies/siobi miror."
                    } else {
                        "Rekaman gagal disimpan."
                    }
                }
            }
            return
        }
        val frame = _frameState.value
        if (frame.bitmap == null) {
            _notice.value = "Belum ada gambar layar untuk direkam."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val started = recorder.start(frame.width, frame.height)
            withContext(Dispatchers.Main) {
                if (!started) {
                    _notice.value = "Rekaman gagal dimulai."
                    return@withContext
                }
                _isRecording.value = true
                _notice.value = "Merekam sesi..."
                recordJob = viewModelScope.launch(Dispatchers.IO) {
                    while (isActive) {
                        val bitmap = _frameState.value.bitmap
                        if (bitmap != null) recorder.writeFrame(bitmap)
                        delay(100)
                    }
                }
            }
        }
    }

    fun togglePin(host: HostProfile) {
        repository.saveHost(host.copy(pinned = !host.pinned), null, false)
    }

    fun exportHostsJson(): String = repository.exportHostsJson()

    fun importHostsJson(text: String) {
        try {
            val added = repository.importHostsJson(text)
            _notice.value = if (added > 0) {
                "$added host berhasil diimpor."
            } else {
                "Tidak ada host baru yang diimpor."
            }
        } catch (e: Exception) {
            _notice.value = "Berkas impor tidak valid."
        }
    }

    fun wakeAndConnect(host: HostProfile) {
        if (host.macAddress.isBlank()) {
            _notice.value = "Isi alamat MAC host dulu lewat Ubah Host."
            return
        }
        viewModelScope.launch {
            val sent = withContext(Dispatchers.IO) { WakeOnLan.send(host.macAddress) }
            if (!sent) {
                _notice.value = "Paket bangun gagal terkirim."
                return@launch
            }
            _notice.value = "Membangunkan ${host.name}, menunggu siap..."
            repeat(20) {
                delay(3_000)
                val online = withContext(Dispatchers.IO) { probeHost(host.address, host.port) }
                if (online) {
                    connectToHost(host)
                    return@launch
                }
            }
            _notice.value = "${host.name} belum siap setelah 60 detik."
        }
    }

    fun wakeHost(host: HostProfile) {
        if (host.macAddress.isBlank()) {
            _notice.value = "Isi alamat MAC host dulu lewat Ubah Host untuk Wake-on-LAN."
            return
        }
        viewModelScope.launch {
            val sent = withContext(Dispatchers.IO) { WakeOnLan.send(host.macAddress) }
            _notice.value = if (sent) {
                "Paket bangun terkirim ke ${host.name}. Tunggu beberapa detik lalu Sambung."
            } else {
                "Alamat MAC tidak valid atau paket gagal terkirim."
            }
        }
    }

    fun toggleViewOnly() {
        _viewOnly.value = !_viewOnly.value
        if (_viewOnly.value) releaseActiveModifiers()
        _notice.value = if (_viewOnly.value) {
            "Mode hanya lihat aktif, sentuhan tidak diteruskan."
        } else {
            "Mode hanya lihat mati."
        }
    }

    fun sendClipboardText(text: String) {
        if (text.isBlank()) {
            _notice.value = "Clipboard tablet kosong."
            return
        }
        rfbClient.sendCutText(text)
        _notice.value = "Clipboard terkirim ke laptop."
    }

    fun clearNotice() {
        _notice.value = null
    }

    fun clearRemoteClipboard() {
        _remoteClipboard.value = null
    }

    fun sendShortcut(keys: List<Int>) {
        if (_viewOnly.value) return
        for (key in keys) rfbClient.sendKeyEvent(key, true)
        for (key in keys.asReversed()) rfbClient.sendKeyEvent(key, false)
    }

    fun currentFrameBitmap(): Bitmap? = _frameState.value.bitmap

    val connectionState: StateFlow<RfbConnectionState> = rfbClient.state

    init {
        startHostOnlinePolling()
        startAutoReconnect()
        startStats()
    }


    fun selectHost(hostId: String?) {
        _selectedHostId.value = hostId
    }

    fun openGuide() {
        _screen.value = AppScreen.GUIDE
    }

    fun closeGuide() {
        _screen.value = AppScreen.HOST_LIST
    }

    fun dismissMirrorIntro() {
        _showMirrorIntro.value = false
        prefs.edit().putBoolean(KEY_MIRROR_INTRO_SEEN, true).apply()
    }

    fun saveHost(
        profile: HostProfile,
        newPassword: String?,
        clearSavedPassword: Boolean
    ) {
        val saved = repository.saveHost(
            profile = profile,
            newPassword = newPassword,
            clearSavedPassword = clearSavedPassword
        )
        _selectedHostId.value = saved.id
    }

    fun deleteHost(hostId: String) {
        if (_activeHost.value?.id == hostId) {
            disconnectAndExitMirror()
        }
        repository.deleteHost(hostId)
        if (_selectedHostId.value == hostId) {
            _selectedHostId.value = hosts.value.firstOrNull()?.id
        }
    }

    // --- Pindai Jaringan Lokal ---

    fun startNetworkScan() {
        scanJob?.cancel()
        scanJob = null

        val detection = LocalWifiNetworkInfo.detectLocalWifiSubnet(getApplication())
        when (detection) {
            is WifiSubnetDetectionResult.Unavailable -> {
                _scanState.value = NetworkScanUiState(
                    isOpen = true,
                    isScanning = false,
                    errorMessage = detection.reason
                )
                return
            }

            is WifiSubnetDetectionResult.Available -> {
                val plan = try {
                    VncNetworkScanner.buildSubnetPlan(detection.localIp, detection.prefixLength)
                } catch (e: IllegalArgumentException) {
                    _scanState.value = NetworkScanUiState(
                        isOpen = true,
                        isScanning = false,
                        errorMessage = e.message ?: "Subnet Wi-Fi lokal tidak dapat dipindai."
                    )
                    return
                }

                _scanState.value = NetworkScanUiState(
                    isOpen = true,
                    isScanning = true,
                    cidrLabel = plan.cidrLabel,
                    scannedCount = 0,
                    totalCount = plan.targets.size * VncNetworkScanner.SCAN_PORTS.size * 2,
                    results = emptyList(),
                    errorMessage = null,
                    wasCancelled = false
                )

                scanJob = viewModelScope.launch {
                    try {
                        val finalList = VncNetworkScanner.scanSubnet(
                            plan = plan,
                            ports = VncNetworkScanner.SCAN_PORTS,
                            timeoutMs = VncNetworkScanner.DEFAULT_TIMEOUT_MS,
                            maxConcurrency = VncNetworkScanner.DEFAULT_CONCURRENCY,
                            onProgress = { scanned, total ->
                                _scanState.update { cur ->
                                    if (!cur.isScanning) cur
                                    else cur.copy(scannedCount = scanned, totalCount = total)
                                }
                            },
                            onHostFound = { found ->
                                _scanState.update { cur ->
                                    val merged = (cur.results + found)
                                        .distinctBy { "${it.ip}:${it.port}" }
                                        .sortedBy { host ->
                                            VncNetworkScanner.parseIpv4(host.ip)
                                                ?.let { VncNetworkScanner.ipv4ToLong(it) }
                                                ?: Long.MAX_VALUE
                                        }
                                    cur.copy(results = merged)
                                }
                            }
                        )
                        _scanState.update { cur ->
                            cur.copy(
                                isScanning = false,
                                scannedCount = cur.totalCount,
                                totalCount = cur.totalCount,
                                results = finalList,
                                wasCancelled = false
                            )
                        }
                    } catch (_: CancellationException) {
                        _scanState.update { cur ->
                            cur.copy(isScanning = false, wasCancelled = true)
                        }
                    } catch (e: Exception) {
                        _scanState.update { cur ->
                            cur.copy(
                                isScanning = false,
                                errorMessage = e.message ?: "Terjadi kesalahan saat memindai jaringan."
                            )
                        }
                    }
                }
            }
        }
    }

    fun cancelNetworkScan() {
        scanJob?.cancel()
        scanJob = null
        _scanState.update { cur ->
            cur.copy(isScanning = false, wasCancelled = true)
        }
    }

    fun dismissNetworkScan() {
        scanJob?.cancel()
        scanJob = null
        _scanState.update { cur ->
            cur.copy(isOpen = false, isScanning = false)
        }
    }

    // --- Koneksi Sesi RFB ---

    fun connectToHost(host: HostProfile) {
        userWantsDisconnect = false
        reconnectAttempts = 0
        connectInternal(host)
    }

    private fun connectInternal(host: HostProfile) {
        cancelNetworkScan()
        _activeHost.value = host
        _selectedHostId.value = host.id
        _screen.value = AppScreen.MIRROR
        resetModifiersStateOnly()
        clearFrameAndCursorState()

        val password = repository.getPassword(host.id)
        rfbClient.connect(
            RfbConfig(
                host = host.address,
                port = host.port,
                password = password,
                sharedSession = true,
                enableZrle = true,
                qualityMode = _qualityMode.value
            )
        )
    }

    fun reconnectActiveHost() {
        val host = _activeHost.value ?: return
        connectToHost(host)
    }

    /** Buka penjelajah berkas server untuk sesi aktif (port 5911). */
    fun openFiles() {
        if (_activeHost.value == null) return
        _screen.value = AppScreen.FILES
    }

    fun closeFiles() {
        _screen.value =
            if (_activeHost.value != null) AppScreen.MIRROR else AppScreen.HOST_LIST
    }

    /**
     * Alamat + kata sandi sesi aktif untuk akses file.
     * Kata sandi yang sama dengan sesi RFB, diambil dari vault tersimpan.
     */
    fun fileTransferTarget(): Pair<String, String?>? {
        val host = _activeHost.value ?: return null
        return host.address to repository.getPassword(host.id)
    }

    fun disconnectSession() {
        userWantsDisconnect = true
        releaseActiveModifiers()
        rfbClient.disconnect()
    }

    fun disconnectAndExitMirror() {
        if (_isRecording.value) toggleRecording()
        disconnectSession()
        clearFrameAndCursorState()
        _activeHost.value = null
        _screen.value = AppScreen.HOST_LIST
    }

    fun requestFullRefresh() {
        rfbClient.requestFullUpdate()
    }

    // --- Input Mouse / Sentuh / Scroll ---

    private fun recordPointer(fbX: Int, fbY: Int) {
        val w = _frameState.value.width
        val h = _frameState.value.height
        val cx = if (w > 0) fbX.coerceIn(0, w - 1) else fbX.coerceAtLeast(0)
        val cy = if (h > 0) fbY.coerceIn(0, h - 1) else fbY.coerceAtLeast(0)
        _pointerState.value = PointerState(
            x = cx,
            y = cy,
            initialized = true,
            lastActivityMs = System.currentTimeMillis()
        )
    }

    fun sendPointerMove(fbX: Int, fbY: Int) {
        if (_viewOnly.value) return
        recordPointer(fbX, fbY)
        val p = _pointerState.value
        rfbClient.sendPointerEvent(RfbPointerButton.NONE, p.x, p.y)
    }

    fun sendLeftClick(fbX: Int, fbY: Int) {
        if (_viewOnly.value) return
        recordPointer(fbX, fbY)
        val p = _pointerState.value
        rfbClient.sendPointerClick(RfbPointerButton.LEFT, p.x, p.y)
    }

    fun sendRightClick(fbX: Int, fbY: Int) {
        if (_viewOnly.value) return
        recordPointer(fbX, fbY)
        val p = _pointerState.value
        rfbClient.sendPointerClick(RfbPointerButton.RIGHT, p.x, p.y)
    }

    fun sendLeftDragStart(fbX: Int, fbY: Int) {
        if (_viewOnly.value) return
        recordPointer(fbX, fbY)
        val p = _pointerState.value
        rfbClient.sendPointerEvent(RfbPointerButton.LEFT, p.x, p.y)
    }

    fun sendLeftDragMove(fbX: Int, fbY: Int) {
        if (_viewOnly.value) return
        recordPointer(fbX, fbY)
        val p = _pointerState.value
        rfbClient.sendPointerEvent(RfbPointerButton.LEFT, p.x, p.y)
    }

    fun sendLeftDragEnd(fbX: Int, fbY: Int) {
        if (_viewOnly.value) return
        recordPointer(fbX, fbY)
        val p = _pointerState.value
        rfbClient.sendPointerEvent(RfbPointerButton.NONE, p.x, p.y)
    }

    fun sendScrollWheel(directions: List<ScrollDirection>, fbX: Int, fbY: Int) {
        if (_viewOnly.value || directions.isEmpty()) return
        recordPointer(fbX, fbY)
        val p = _pointerState.value
        rfbClient.sendScrollWheel(directions, p.x, p.y)
    }

    // --- Input Keyboard & Tombol Khusus ---

    fun toggleCtrl() {
        val next = !_ctrlActive.value
        _ctrlActive.value = next
        rfbClient.sendKeyEvent(X11KeySyms.CONTROL_L, next)
    }

    fun toggleAlt() {
        val next = !_altActive.value
        _altActive.value = next
        rfbClient.sendKeyEvent(X11KeySyms.ALT_L, next)
    }

    fun sendSpecialKey(keySym: Int) {
        if (_viewOnly.value) return
        rfbClient.sendKeyTap(keySym)
        releaseActiveModifiers()
    }

    fun sendTypedText(text: String) {
        if (_viewOnly.value) return
        for (ch in text) {
            val keySym = X11KeySyms.fromChar(ch) ?: continue
            rfbClient.sendKeyTap(keySym)
        }
        if (text.isNotEmpty()) {
            releaseActiveModifiers()
        }
    }

    private fun releaseActiveModifiers() {
        if (_ctrlActive.value) {
            _ctrlActive.value = false
            rfbClient.sendKeyEvent(X11KeySyms.CONTROL_L, false)
        }
        if (_altActive.value) {
            _altActive.value = false
            rfbClient.sendKeyEvent(X11KeySyms.ALT_L, false)
        }
    }

    private fun resetModifiersStateOnly() {
        _ctrlActive.value = false
        _altActive.value = false
    }

    private fun publishCursorShape(shape: RfbCursorShape?) {
        cursorRevision++
        if (shape == null || shape.isEmpty) {
            _cursorState.value = CursorRenderState(revision = cursorRevision)
            return
        }
        val bmp = Bitmap.createBitmap(shape.width, shape.height, Bitmap.Config.ARGB_8888)
        bmp.setPixels(shape.pixels, 0, shape.width, 0, 0, shape.width, shape.height)
        _cursorState.value = CursorRenderState(
            bitmap = bmp,
            width = shape.width,
            height = shape.height,
            hotspotX = shape.hotspotX,
            hotspotY = shape.hotspotY,
            revision = cursorRevision
        )
    }

    private fun publishLatestFrame() {
        val fb = rfbClient.framebuffer
        val w = fb.width
        val h = fb.height
        if (w <= 0 || h <= 0) return

        synchronized(bitmapLock) {
            val needed = w * h
            if (pixelScratch.size != needed) {
                pixelScratch = IntArray(needed)
            }
            val (actualW, actualH, revision) = fb.copyInto(pixelScratch)
            if (actualW != w || actualH != h || actualW <= 0 || actualH <= 0) return

            val targetBitmap = obtainBackBitmap(actualW, actualH)
            targetBitmap.setPixels(pixelScratch, 0, actualW, 0, 0, actualW, actualH)
            useBufferA = !useBufferA

            _frameState.value = FrameRenderState(
                bitmap = targetBitmap,
                width = actualW,
                height = actualH,
                revision = revision
            )

            // Inisialisasi posisi pointer di tengah layar saat frame pertama masuk
            val curPointer = _pointerState.value
            if (!curPointer.initialized) {
                _pointerState.value = PointerState(
                    x = actualW / 2,
                    y = actualH / 2,
                    initialized = true,
                    lastActivityMs = System.currentTimeMillis()
                )
            } else if (curPointer.x >= actualW || curPointer.y >= actualH) {
                _pointerState.value = curPointer.copy(
                    x = curPointer.x.coerceIn(0, actualW - 1),
                    y = curPointer.y.coerceIn(0, actualH - 1)
                )
            }
        }
    }

    private fun obtainBackBitmap(width: Int, height: Int): Bitmap {
        val existing = if (useBufferA) bufferA else bufferB
        if (existing != null && existing.width == width && existing.height == height && !existing.isRecycled) {
            return existing
        }
        val created = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        if (useBufferA) {
            bufferA = created
        } else {
            bufferB = created
        }
        return created
    }

    private fun clearFrameAndCursorState() {
        synchronized(bitmapLock) {
            _frameState.value = FrameRenderState()
            _cursorState.value = CursorRenderState()
            _pointerState.value = PointerState()
        }
    }

    override fun onCleared() {
        super.onCleared()
        scanJob?.cancel()
        rfbClient.disconnect()
        synchronized(bitmapLock) {
            bufferA?.recycle()
            bufferB?.recycle()
            bufferA = null
            bufferB = null
        }
    }

    companion object {
        private const val PREFS_NAME = "siobi_miror_prefs"
        private const val KEY_MIRROR_INTRO_SEEN = "mirror_intro_seen"
        private const val KEY_QUALITY_MODE = "quality_mode"
    }
}
