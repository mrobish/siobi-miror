package id.mrobis.siobi.miror.rfb

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.Inflater

/**
 * Klien VNC RFB sungguhan berbasis socket TCP.
 * Mendukung handshake RFB 3.3 / 3.7 / 3.8, autentikasi None & VNC Authentication,
 * sesi shared, format piksel 32bpp, pembaruan framebuffer incremental, serta encoding
 * Raw, CopyRect, ZRLE, dan DesktopSize.
 */
class RfbClient(
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val onFrameUpdated: () -> Unit = {},
    private val onServerCutText: (String) -> Unit = {},
    private val onCursorUpdated: (RfbCursorShape?) -> Unit = {}
) {
    val framebuffer = RfbFramebuffer()

    /** Jumlah pembaruan frame diterima, untuk statistik koneksi. */
    @Volatile
    var framesReceived: Long = 0L
        private set

    private val _state = MutableStateFlow<RfbConnectionState>(RfbConnectionState.Disconnected)
    val state: StateFlow<RfbConnectionState> = _state.asStateFlow()

    private val _cursorShape = MutableStateFlow<RfbCursorShape?>(null)
    val cursorShape: StateFlow<RfbCursorShape?> = _cursorShape.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val writeLock = Any()
    private val outboundQueue = Channel<() -> Unit>(Channel.UNLIMITED)
    private val userDisconnected = AtomicBoolean(false)

    init {
        scope.launch {
            for (action in outboundQueue) {
                try {
                    action()
                } catch (_: IOException) {
                    // Error baca/tulis ditangani oleh loop sesi utama
                }
            }
        }
    }

    @Volatile
    private var socket: Socket? = null

    @Volatile
    private var output: DataOutputStream? = null

    @Volatile
    private var sessionJob: Job? = null

    @Volatile
    private var activeConfig: RfbConfig? = null

    fun connect(config: RfbConfig) {
        disconnectInternal(updateState = false)
        activeConfig = config
        userDisconnected.set(false)
        _cursorShape.value = null

        sessionJob = scope.launch {
            runSession(config)
        }
    }

    fun disconnect() {
        disconnectInternal(updateState = true)
    }

    private fun disconnectInternal(updateState: Boolean) {
        userDisconnected.set(true)
        val prevJob = sessionJob
        sessionJob = null
        closeSocketQuietly()
        prevJob?.cancel()
        if (updateState) {
            _state.value = RfbConnectionState.Disconnected
        }
        _cursorShape.value = null
    }

    private fun enqueueWrite(block: (DataOutputStream) -> Unit) {
        val out = output ?: return
        outboundQueue.trySend {
            if (output !== out) return@trySend
            synchronized(writeLock) {
                block(out)
            }
        }
    }

    fun sendPointerEvent(buttonMask: Int, x: Int, y: Int) {
        enqueueWrite { out ->
            RfbProtocolCodec.writePointerEvent(out, buttonMask, x, y)
        }
    }

    fun sendPointerClick(buttonMask: Int, x: Int, y: Int) {
        enqueueWrite { out ->
            RfbProtocolCodec.writePointerEvent(out, buttonMask, x, y)
            RfbProtocolCodec.writePointerEvent(out, RfbPointerButton.NONE, x, y)
        }
    }

    fun sendScrollWheel(directions: List<ScrollDirection>, x: Int, y: Int) {
        if (directions.isEmpty()) return
        enqueueWrite { out ->
            for (dir in directions) {
                RfbProtocolCodec.writePointerEvent(out, dir.buttonMask, x, y)
                RfbProtocolCodec.writePointerEvent(out, RfbPointerButton.NONE, x, y)
            }
        }
    }

    fun sendKeyEvent(keySym: Int, down: Boolean) {
        enqueueWrite { out ->
            RfbProtocolCodec.writeKeyEvent(out, keySym, down)
        }
    }

    fun sendKeyTap(keySym: Int) {
        enqueueWrite { out ->
            RfbProtocolCodec.writeKeyEvent(out, keySym, true)
            RfbProtocolCodec.writeKeyEvent(out, keySym, false)
        }
    }

    fun sendCutText(text: String) {
        if (text.isEmpty()) return
        enqueueWrite { out ->
            RfbProtocolCodec.writeClientCutText(out, text)
        }
    }

    /** Mengganti tingkat kompresi tanpa memutus sesi. Mode 3 (Otomatis) mulai dari Seimbang. */
    fun setQualityMode(mode: Int) {
        val config = activeConfig ?: return
        val compressionPseudo = when (mode) {
            0 -> -254
            2 -> -247
            else -> -250
        }
        val baseEncodings = if (config.enableZrle) {
            intArrayOf(
                RfbEncoding.COPY_RECT,
                RfbEncoding.ZRLE,
                RfbEncoding.RAW,
                RfbEncoding.DESKTOP_SIZE,
                RfbEncoding.CURSOR
            )
        } else {
            intArrayOf(
                RfbEncoding.COPY_RECT,
                RfbEncoding.RAW,
                RfbEncoding.DESKTOP_SIZE,
                RfbEncoding.CURSOR
            )
        }
        enqueueWrite { out ->
            RfbProtocolCodec.writeSetEncodings(out, baseEncodings + compressionPseudo)
        }
    }

    fun requestFullUpdate() {
        val w = framebuffer.width
        val h = framebuffer.height
        if (w <= 0 || h <= 0) return
        enqueueWrite { out ->
            RfbProtocolCodec.writeFramebufferUpdateRequest(out, false, 0, 0, w, h)
        }
    }

    private suspend fun runSession(config: RfbConfig) {
        val zrleInflater = Inflater()
        var negotiatedVersion = RfbVersion.V3_8
        var securityType = RfbSecurityType.NONE
        var desktopName = ""

        try {
            _state.value = RfbConnectionState.Connecting("Menghubungkan ke ${config.host}:${config.port}...")

            val sock = Socket()
            sock.tcpNoDelay = true
            sock.keepAlive = true
            sock.connect(InetSocketAddress(config.host, config.port), config.connectTimeoutMs)
            socket = sock

            val input = DataInputStream(BufferedInputStream(sock.getInputStream(), 64 * 1024))
            val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream(), 16 * 1024))
            output = out

            _state.value = RfbConnectionState.Connecting("Negosiasi protokol RFB...")
            val serverVersion = RfbProtocolCodec.readServerVersion(input)
            negotiatedVersion = RfbVersion.negotiate(serverVersion)
            RfbProtocolCodec.writeClientVersion(out, negotiatedVersion)

            _state.value = RfbConnectionState.Connecting("Memeriksa autentikasi...")
            securityType = RfbProtocolCodec.performSecurityHandshake(
                input = input,
                output = out,
                version = negotiatedVersion,
                password = config.password
            )

            _state.value = RfbConnectionState.Connecting("Menginisialisasi layar...")
            RfbProtocolCodec.writeClientInit(out, config.sharedSession)
            val serverInit = RfbProtocolCodec.readServerInit(input)
            desktopName = serverInit.desktopName.ifBlank { config.host }

            framebuffer.resize(serverInit.width, serverInit.height)

            // Minta format piksel 32bpp RGB888 little-endian standar
            val targetPixelFormat = PixelFormat.RGB888_32BPP_LE
            val baseEncodings = if (config.enableZrle) {
                intArrayOf(
                    RfbEncoding.COPY_RECT,
                    RfbEncoding.ZRLE,
                    RfbEncoding.RAW,
                    RfbEncoding.DESKTOP_SIZE,
                    RfbEncoding.CURSOR
                )
            } else {
                intArrayOf(
                    RfbEncoding.COPY_RECT,
                    RfbEncoding.RAW,
                    RfbEncoding.DESKTOP_SIZE,
                    RfbEncoding.CURSOR
                )
            }
            // Pseudo-encoding tingkat kompresi: -256 (level 0) sampai -247 (level 9).
            val compressionPseudo = when (config.qualityMode) {
                0 -> -254 // level 2, jernih
                2 -> -247 // level 9, hemat data
                else -> -250 // level 6, seimbang
            }
            val encodings = baseEncodings + compressionPseudo

            synchronized(writeLock) {
                RfbProtocolCodec.writeSetPixelFormat(out, targetPixelFormat)
                RfbProtocolCodec.writeSetEncodings(out, encodings)
                RfbProtocolCodec.writeFramebufferUpdateRequest(
                    output = out,
                    incremental = false,
                    x = 0,
                    y = 0,
                    width = serverInit.width,
                    height = serverInit.height
                )
            }

            _state.value = RfbConnectionState.Connected(
                width = serverInit.width,
                height = serverInit.height,
                desktopName = desktopName,
                negotiatedVersion = negotiatedVersion,
                securityType = securityType
            )

            // Loop penerimaan pembaruan framebuffer incremental
            while (currentCoroutineContext().isActive && !userDisconnected.get()) {
                val event = RfbProtocolCodec.readNextServerMessage(
                    input = input,
                    framebuffer = framebuffer,
                    pixelFormat = targetPixelFormat,
                    zrleInflater = zrleInflater
                )

                when (event) {
                    is RfbProtocolCodec.ServerEvent.FrameUpdated -> {
                        if (event.desktopResized) {
                            _state.value = RfbConnectionState.Connected(
                                width = event.newWidth,
                                height = event.newHeight,
                                desktopName = desktopName,
                                negotiatedVersion = negotiatedVersion,
                                securityType = securityType
                            )
                        }
                        if (event.cursorUpdated) {
                            _cursorShape.value = event.cursorShape
                            onCursorUpdated(event.cursorShape)
                        }
                        framesReceived++
                        onFrameUpdated()
                        val w = framebuffer.width
                        val h = framebuffer.height
                        if (w > 0 && h > 0 && !userDisconnected.get()) {
                            synchronized(writeLock) {
                                RfbProtocolCodec.writeFramebufferUpdateRequest(
                                    output = out,
                                    incremental = !event.desktopResized,
                                    x = 0,
                                    y = 0,
                                    width = w,
                                    height = h
                                )
                            }
                        }
                    }

                    is RfbProtocolCodec.ServerEvent.CutText -> {
                        onServerCutText(event.text)
                    }

                    RfbProtocolCodec.ServerEvent.Bell,
                    RfbProtocolCodec.ServerEvent.ColourMapIgnored -> {
                        // Diabaikan secara aman
                    }
                }
            }
        } catch (_: CancellationException) {
            if (userDisconnected.get()) {
                _state.value = RfbConnectionState.Disconnected
            }
        } catch (e: Exception) {
            if (userDisconnected.get()) {
                _state.value = RfbConnectionState.Disconnected
            } else {
                _state.value = RfbConnectionState.Error(
                    message = humanReadableError(e, config),
                    causeName = e::class.java.simpleName
                )
            }
        } finally {
            zrleInflater.end()
            closeSocketQuietly()
        }
    }

    private fun closeSocketQuietly() {
        output = null
        val s = socket
        socket = null
        try {
            s?.close()
        } catch (_: IOException) {
            // Abaikan error saat menutup socket
        }
    }

    companion object {
        fun humanReadableError(error: Throwable, config: RfbConfig): String {
            return when (error) {
                is RfbAuthException -> error.message ?: "Autentikasi VNC gagal."
                is RfbProtocolException -> error.message ?: "Terjadi kesalahan protokol RFB."
                is UnknownHostException -> "Alamat '${config.host}' tidak ditemukan. Periksa IP atau nama host."
                is ConnectException -> "Koneksi ke ${config.host}:${config.port} ditolak. Pastikan server VNC berjalan dan firewall mengizinkan LAN/Tailscale."
                is SocketTimeoutException -> "Waktu koneksi ke ${config.host}:${config.port} habis. Periksa jaringan lokal atau Tailscale."
                is NoRouteToHostException -> "Host ${config.host} tidak dapat dijangkau dari jaringan ini."
                is EOFException -> "Koneksi ditutup oleh server VNC."
                is SocketException -> "Koneksi jaringan terputus: ${error.message ?: "socket tertutup"}."
                else -> error.message?.takeIf { it.isNotBlank() } ?: "Galat koneksi tidak dikenal."
            }
        }
    }
}
