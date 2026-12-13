package id.mrobis.siobi.miror.ui.screens

import android.app.Activity
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FiberManualRecord
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import id.mrobis.siobi.miror.data.HostProfile
import id.mrobis.siobi.miror.rfb.CoordinateMapper
import id.mrobis.siobi.miror.rfb.RfbConnectionState
import id.mrobis.siobi.miror.rfb.ScrollDirection
import id.mrobis.siobi.miror.rfb.ScrollWheelMapper
import id.mrobis.siobi.miror.rfb.TwoFingerGesture
import id.mrobis.siobi.miror.rfb.TwoFingerGestureClassifier
import id.mrobis.siobi.miror.rfb.TwoFingerGestureConfig
import id.mrobis.siobi.miror.rfb.TwoFingerReleaseAction
import id.mrobis.siobi.miror.rfb.ViewportFitMode
import id.mrobis.siobi.miror.rfb.X11KeySyms
import id.mrobis.siobi.miror.ui.CursorRenderState
import id.mrobis.siobi.miror.ui.FrameRenderState
import id.mrobis.siobi.miror.ui.PointerState
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class MirrorInputMode(val label: String, val icon: ImageVector) {
    TOUCH("Sentuh", Icons.Rounded.TouchApp),
    MOUSE("Mouse", Icons.Rounded.Mouse),
    SCROLL("Gulir", Icons.Rounded.SwapVert)
}

@Composable
fun MirrorScreen(
    host: HostProfile?,
    connectionState: RfbConnectionState,
    frameState: FrameRenderState,
    cursorState: CursorRenderState,
    pointerState: PointerState,
    showFirstTimeHint: Boolean,
    ctrlActive: Boolean,
    altActive: Boolean,
    onDismissFirstTimeHint: () -> Unit,
    onDisconnect: () -> Unit,
    onReconnect: () -> Unit,
    onExit: () -> Unit,
    onPointerMove: (Int, Int) -> Unit,
    onLeftClick: (Int, Int) -> Unit,
    onRightClick: (Int, Int) -> Unit,
    onLeftDragStart: (Int, Int) -> Unit,
    onLeftDragMove: (Int, Int) -> Unit,
    onLeftDragEnd: (Int, Int) -> Unit,
    onScrollWheel: (List<ScrollDirection>, Int, Int) -> Unit,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onSpecialKey: (Int) -> Unit,
    onTypedText: (String) -> Unit,
    viewOnly: Boolean = false,
    onToggleViewOnly: () -> Unit = {},
    onSendClipboard: () -> Unit = {},
    onShortcut: (List<Int>) -> Unit = {},
    onScreenshot: () -> Unit = {},
    qualityMode: Int = 1,
    onCycleQuality: () -> Unit = {},
    isRecording: Boolean = false,
    onToggleRecording: () -> Unit = {},
    statsFps: Int = 0,
    onOpenFiles: () -> Unit = {}
) {
    // Kontrol (bilah atas + dock bawah) tampil sebentar lalu sembunyi sendiri
    // agar layar cermin lega; ketuk gagang ramping di atas untuk memunculkan lagi.
    var controlsVisible by remember { mutableStateOf(true) }
    var controlsTick by remember { mutableIntStateOf(0) }
    var showMoreSheet by remember { mutableStateOf(false) }
    var portraitHintDismissed by rememberSaveable { mutableStateOf(false) }
    var showSpecialKeys by remember { mutableStateOf(false) }
    var inputMode by remember { mutableStateOf(MirrorInputMode.TOUCH) }
    var panMode by remember { mutableStateOf(false) }
    var showGestureHelp by remember { mutableStateOf(false) }
    var showDisconnectConfirm by remember { mutableStateOf(false) }
    var connectedSinceMs by remember { mutableStateOf(0L) }
    var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(connectionState) {
        if (connectionState is RfbConnectionState.Connected) {
            controlsVisible = true
            if (connectedSinceMs == 0L) connectedSinceMs = System.currentTimeMillis()
            while (true) {
                nowMs = System.currentTimeMillis()
                kotlinx.coroutines.delay(1_000)
            }
        } else {
            connectedSinceMs = 0L
        }
    }
    val durationLabel = if (connectedSinceMs > 0L) {
        val totalSec = ((nowMs - connectedSinceMs) / 1_000).coerceAtLeast(0)
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val sec = totalSec % 60
        if (h > 0) "Durasi %d:%02d:%02d".format(h, m, sec)
        else "Durasi %02d:%02d".format(m, sec)
    } else {
        ""
    }
    var fullscreen by remember { mutableStateOf(false) }

    val isPortrait =
        LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    fun bumpControls() {
        controlsVisible = true
        controlsTick++
    }

    // Sembunyikan kontrol sesudah 4 detik tanpa sentuhan kontrol.
    // Ditahan selama sheet/dialog/bilah tombol khusus/keyboard terbuka,
    // dan selama belum terhubung (overlay status yang tampil).
    val isConnected = connectionState is RfbConnectionState.Connected
    LaunchedEffect(
        controlsVisible, controlsTick, showMoreSheet, showSpecialKeys,
        showDisconnectConfirm, showGestureHelp, imeVisible, isConnected
    ) {
        if (controlsVisible && isConnected &&
            !showMoreSheet && !showSpecialKeys && !showDisconnectConfirm &&
            !showGestureHelp && !imeVisible
        ) {
            delay(4_000)
            controlsVisible = false
        }
    }

    // Penuhi bersifat opsional: bawaan mati (perbandingan asli, mungkin ada
    // hitam di sisi). Pilihan pengguna diingat untuk koneksi berikutnya.
    // Kunci v2 supaya pilihan lama yang bawaannya aktif tidak terbawa.
    val displayPrefs = LocalContext.current.getSharedPreferences(
        "display_preferences", android.content.Context.MODE_PRIVATE
    )
    var fillScreen by rememberSaveable {
        mutableStateOf(displayPrefs.getBoolean("fill_screen_v2", false))
    }
    var scale by remember { mutableFloatStateOf(1.0f) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var gestureHint by remember { mutableStateOf<String?>(null) }
    var cursorDimmed by remember { mutableStateOf(false) }

    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val haptic = LocalHapticFeedback.current

    // Reset mode geser bila zoom kembali ke 1x
    LaunchedEffect(scale) {
        if (scale <= 1.01f && panMode) {
            panMode = false
        }
    }

    // Hilangkan hint singkat secara otomatis
    LaunchedEffect(gestureHint) {
        if (gestureHint != null) {
            delay(1100)
            gestureHint = null
        }
    }

    // Redupkan penanda pointer secara wajar setelah beberapa detik idle (kecuali di mode Mouse)
    LaunchedEffect(pointerState.lastActivityMs, inputMode) {
        cursorDimmed = false
        if (inputMode != MirrorInputMode.MOUSE) {
            delay(4000)
            cursorDimmed = true
        }
    }

    // Mode fullscreen: sembunyikan bar sistem Android secara immersive
    val view = LocalView.current
    DisposableEffect(fullscreen) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            if (fullscreen) {
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (window != null) {
                WindowCompat.getInsetsController(window, view)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    val latestFrame by rememberUpdatedState(frameState)
    val latestPointer by rememberUpdatedState(pointerState)
    val latestViewport by rememberUpdatedState(viewportSize)
    val latestInputMode by rememberUpdatedState(inputMode)
    val latestPanMode by rememberUpdatedState(panMode)
    val latestIsConnected by rememberUpdatedState(connectionState is RfbConnectionState.Connected)
    val latestFillScreen by rememberUpdatedState(fillScreen)

    fun toggleFillScreen() {
        fillScreen = !fillScreen
        displayPrefs.edit().putBoolean("fill_screen_v2", fillScreen).apply()
        scale = 1.0f
        panX = 0f
        panY = 0f
        panMode = false
        gestureHint = if (fillScreen) {
            "Penuhi layar: desktop utuh memenuhi layar"
        } else {
            "Utuh: perbandingan asli, mungkin ada hitam di sisi"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0F12))
            .imePadding()
    ) {
        // Input tersembunyi untuk menerima teks dari Keyboard Android
        HiddenSoftKeyboardBridge(
            focusRequester = focusRequester,
            onTypedText = onTypedText,
            onBackspace = { onSpecialKey(X11KeySyms.BACKSPACE) },
            onEnter = { onSpecialKey(X11KeySyms.RETURN) }
        )

        // Area Kanvas Layar Mirror Penuh
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewportSize = it }
                .pointerInput(Unit) {
                    val longPressTimeoutMs = 450L
                    val touchSlop = viewConfiguration.touchSlop
                    val gestureConfig = TwoFingerGestureConfig()

                    awaitEachGesture {
                        val firstDown = awaitFirstDown(requireUnconsumed = false)
                        val mode = latestInputMode
                        val downPos = firstDown.position
                        val downTime = System.currentTimeMillis()

                        fun mapToFb(pos: Offset) = CoordinateMapper.touchToFramebuffer(
                            touchX = pos.x,
                            touchY = pos.y,
                            viewWidth = latestViewport.width.toFloat(),
                            viewHeight = latestViewport.height.toFloat(),
                            fbWidth = latestFrame.width,
                            fbHeight = latestFrame.height,
                            scale = scale,
                            panX = panX,
                            panY = panY,
                            fitMode = if (latestFillScreen) ViewportFitMode.FILL else ViewportFitMode.FIT
                        )

                        fun applyViewZoomAndPan(zoomFactor: Float, panDelta: Offset, focal: Offset) {
                            val vw = latestViewport.width.toFloat()
                            val vh = latestViewport.height.toFloat()
                            val fw = latestFrame.width
                            val fh = latestFrame.height
                            if (vw <= 0f || vh <= 0f || fw <= 0 || fh <= 0) return
                            val layout = CoordinateMapper.applyZoomAndPan(
                                viewWidth = vw,
                                viewHeight = vh,
                                fbWidth = fw,
                                fbHeight = fh,
                                currentScale = scale,
                                currentPanX = panX,
                                currentPanY = panY,
                                zoomFactor = zoomFactor,
                                panDeltaX = panDelta.x,
                                panDeltaY = panDelta.y,
                                focalX = focal.x,
                                focalY = focal.y,
                                fitMode = if (latestFillScreen) ViewportFitMode.FILL else ViewportFitMode.FIT
                            )
                            if (layout.scaledWidth > 0f && layout.scaledHeight > 0f) {
                                scale = layout.scale
                                panX = layout.panX
                                panY = layout.panY
                            }
                        }

                        var movedBeyondSlop = false
                        var singleFingerStarted = false
                        var isDragging = false
                        var isScrolling = false
                        var longPressTriggered = false
                        var blockSelect = false
                        var lastSinglePos = downPos

                        var isMultiTouch = false
                        var maxPointerCount = 1
                        var waitForAllFingersUp = false
                        var twoFingerStartTime = 0L
                        var twoFingerGesture = TwoFingerGesture.UNDECIDED
                        var twoFingerIdA: PointerId? = null
                        var twoFingerIdB: PointerId? = null
                        var prevPosA = Offset.Zero
                        var prevPosB = Offset.Zero
                        var initialSpan = 0f
                        var latestSpanDelta = 0f
                        var twoFingerInitialMidpoint = downPos
                        var twoFingerLastMidpoint = downPos
                        var twoFingerAnchorFb = mapToFb(downPos)
                        var cumulativeZoom = 1f
                        var cumulativePan = Offset.Zero
                        var scrollAccY = 0f
                        var scrollAccX = 0f

                        // Jika dua jari atau lebih sudah mendarat bersamaan pada frame pertama
                        val initialPressed = currentEvent.changes.filter { it.pressed }
                        if (initialPressed.size >= 2) {
                            isMultiTouch = true
                            maxPointerCount = initialPressed.size
                            if (initialPressed.size == 2) {
                                val p0 = initialPressed[0]
                                val p1 = initialPressed[1]
                                twoFingerStartTime = downTime
                                twoFingerIdA = p0.id
                                twoFingerIdB = p1.id
                                prevPosA = p0.position
                                prevPosB = p1.position
                                initialSpan = (prevPosA - prevPosB).getDistance()
                                twoFingerInitialMidpoint = (prevPosA + prevPosB) / 2f
                                twoFingerLastMidpoint = twoFingerInitialMidpoint
                                twoFingerAnchorFb = mapToFb(twoFingerInitialMidpoint)
                            } else {
                                waitForAllFingersUp = true
                            }
                        }

                        val scrollAnchorFb = mapToFb(downPos)
                        var mouseFbX = latestPointer.x.toFloat()
                        var mouseFbY = latestPointer.y.toFloat()
                        var lastMouseIntX = latestPointer.x
                        var lastMouseIntY = latestPointer.y

                        fun twoFingerTargetFb(): Pair<Int, Int>? {
                            if (latestFrame.width <= 0 || latestFrame.height <= 0) return null
                            return if (mode == MirrorInputMode.MOUSE) {
                                lastMouseIntX to lastMouseIntY
                            } else {
                                val pt = twoFingerAnchorFb ?: mapToFb(twoFingerLastMidpoint)
                                pt?.let { it.x to it.y }
                            }
                        }

                        while (true) {
                            val remainingLongPress = if (
                                latestIsConnected &&
                                !latestPanMode &&
                                !isMultiTouch &&
                                !movedBeyondSlop &&
                                !singleFingerStarted &&
                                !longPressTriggered
                            ) {
                                (longPressTimeoutMs - (System.currentTimeMillis() - downTime)).coerceAtLeast(1L)
                            } else {
                                null
                            }

                            val event = if (remainingLongPress != null) {
                                withTimeoutOrNull(remainingLongPress) { awaitPointerEvent() }
                            } else {
                                awaitPointerEvent()
                            }

                            // Timeout tercapai saat satu jari masih diam -> Klik Kanan
                            if (event == null) {
                                val targetPt = if (mode == MirrorInputMode.MOUSE) {
                                    if (latestFrame.width > 0 && latestFrame.height > 0) {
                                        lastMouseIntX to lastMouseIntY
                                    } else {
                                        null
                                    }
                                } else {
                                    mapToFb(downPos)?.let { it.x to it.y }
                                }
                                if (targetPt != null) {
                                    longPressTriggered = true
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (mode == MirrorInputMode.TOUCH) {
                                        // Seperti HP: tahan lalu geser untuk memblok.
                                        blockSelect = true
                                        isDragging = true
                                        singleFingerStarted = true
                                        onLeftDragStart(targetPt.first, targetPt.second)
                                        gestureHint = "Blok: geser jari"
                                    } else {
                                        onRightClick(targetPt.first, targetPt.second)
                                        gestureHint = "Klik kanan"
                                    }
                                }
                                continue
                            }

                            val pressedPointers = event.changes.filter { it.pressed }

                            // Semua jari terangkat
                            if (pressedPointers.isEmpty()) {
                                val upPos = event.changes.firstOrNull()?.position ?: lastSinglePos
                                if (latestIsConnected) {
                                    if (isMultiTouch) {
                                        val releaseAction = TwoFingerGestureClassifier.classifyOnRelease(
                                            decidedGesture = twoFingerGesture,
                                            durationMs = System.currentTimeMillis() - twoFingerStartTime,
                                            cumulativeZoom = cumulativeZoom,
                                            cumulativePanX = cumulativePan.x,
                                            cumulativePanY = cumulativePan.y,
                                            touchSlopPx = touchSlop,
                                            spanDeltaPx = latestSpanDelta,
                                            maxPointerCount = maxPointerCount,
                                            panOnlyMode = latestPanMode,
                                            config = gestureConfig
                                        )
                                        if (releaseAction == TwoFingerReleaseAction.RIGHT_CLICK) {
                                            twoFingerTargetFb()?.let { (rx, ry) ->
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onRightClick(rx, ry)
                                                gestureHint = "Klik kanan"
                                            }
                                        }
                                    } else if (!latestPanMode) {
                                        when (mode) {
                                            MirrorInputMode.TOUCH -> {
                                                if (isDragging) {
                                                    mapToFb(upPos)?.let { onLeftDragEnd(it.x, it.y) }
                                                } else if (!movedBeyondSlop && !longPressTriggered) {
                                                    mapToFb(upPos)?.let { onLeftClick(it.x, it.y) }
                                                }
                                            }

                                            MirrorInputMode.MOUSE -> {
                                                if (!movedBeyondSlop && !longPressTriggered &&
                                                    latestFrame.width > 0 && latestFrame.height > 0
                                                ) {
                                                    onLeftClick(lastMouseIntX, lastMouseIntY)
                                                }
                                            }

                                            MirrorInputMode.SCROLL -> {
                                                if (!isScrolling && !movedBeyondSlop && !longPressTriggered) {
                                                    mapToFb(upPos)?.let { onLeftClick(it.x, it.y) }
                                                }
                                            }
                                        }
                                    }
                                }
                                break
                            }

                            // Tiga jari atau lebih: abaikan dengan aman hingga semua jari terangkat
                            if (pressedPointers.size >= 3) {
                                if (isDragging) {
                                    mapToFb(lastSinglePos)?.let { onLeftDragEnd(it.x, it.y) }
                                    isDragging = false
                                }
                                isMultiTouch = true
                                maxPointerCount = maxOf(maxPointerCount, pressedPointers.size)
                                waitForAllFingersUp = true
                                event.changes.forEach { it.consume() }
                                continue
                            }

                            // Multi-touch dua jari (berlaku seragam di mode Sentuh, Mouse, dan Gulir)
                            if (pressedPointers.size == 2) {
                                if (isDragging) {
                                    mapToFb(lastSinglePos)?.let { onLeftDragEnd(it.x, it.y) }
                                    isDragging = false
                                }
                                maxPointerCount = maxOf(maxPointerCount, 2)

                                if (waitForAllFingersUp) {
                                    event.changes.forEach { it.consume() }
                                    continue
                                }

                                if (!isMultiTouch) {
                                    isMultiTouch = true
                                    twoFingerStartTime = System.currentTimeMillis()
                                    twoFingerGesture = TwoFingerGesture.UNDECIDED
                                    cumulativeZoom = 1f
                                    cumulativePan = Offset.Zero
                                    latestSpanDelta = 0f
                                    scrollAccY = 0f
                                    scrollAccX = 0f
                                    val p0 = pressedPointers[0]
                                    val p1 = pressedPointers[1]
                                    twoFingerIdA = p0.id
                                    twoFingerIdB = p1.id
                                    prevPosA = p0.position
                                    prevPosB = p1.position
                                    initialSpan = (prevPosA - prevPosB).getDistance()
                                    twoFingerInitialMidpoint = (prevPosA + prevPosB) / 2f
                                    twoFingerLastMidpoint = twoFingerInitialMidpoint
                                    twoFingerAnchorFb = mapToFb(twoFingerInitialMidpoint)
                                    event.changes.forEach { it.consume() }
                                    continue
                                }

                                val curA = pressedPointers.firstOrNull { it.id == twoFingerIdA }
                                val curB = pressedPointers.firstOrNull { it.id == twoFingerIdB }
                                if (curA == null || curB == null) {
                                    val p0 = pressedPointers[0]
                                    val p1 = pressedPointers[1]
                                    twoFingerIdA = p0.id
                                    twoFingerIdB = p1.id
                                    prevPosA = p0.position
                                    prevPosB = p1.position
                                    event.changes.forEach { it.consume() }
                                    continue
                                }

                                val curPosA = curA.position
                                val curPosB = curB.position
                                val prevSpan = (prevPosA - prevPosB).getDistance()
                                val curSpan = (curPosA - curPosB).getDistance()
                                val prevMid = (prevPosA + prevPosB) / 2f
                                val curMid = (curPosA + curPosB) / 2f
                                val framePan = curMid - prevMid
                                val frameZoom = if (prevSpan > 2f && curSpan > 2f) {
                                    (curSpan / prevSpan).coerceIn(0.5f, 2.0f)
                                } else {
                                    1f
                                }

                                prevPosA = curPosA
                                prevPosB = curPosB
                                twoFingerLastMidpoint = curMid

                                cumulativeZoom *= frameZoom
                                cumulativePan += framePan
                                latestSpanDelta = abs(curSpan - initialSpan)

                                val previousGesture = twoFingerGesture
                                twoFingerGesture = TwoFingerGestureClassifier.classifyOngoing(
                                    currentGesture = previousGesture,
                                    cumulativeZoom = cumulativeZoom,
                                    cumulativePanX = cumulativePan.x,
                                    cumulativePanY = cumulativePan.y,
                                    touchSlopPx = touchSlop,
                                    spanDeltaPx = latestSpanDelta,
                                    maxPointerCount = maxPointerCount,
                                    panOnlyMode = latestPanMode,
                                    scrollOnlyMode = latestInputMode == MirrorInputMode.SCROLL,
                                    isZoomed = scale > 1.01f,
                                    config = gestureConfig
                                )
                                val justDecided = previousGesture == TwoFingerGesture.UNDECIDED &&
                                    twoFingerGesture != TwoFingerGesture.UNDECIDED

                                when (twoFingerGesture) {
                                    TwoFingerGesture.ZOOM_PAN -> {
                                        val stepZoom = if (justDecided) cumulativeZoom else frameZoom
                                        val stepPan = if (justDecided) cumulativePan else framePan
                                        applyViewZoomAndPan(stepZoom, stepPan, curMid)
                                    }

                                    TwoFingerGesture.SCROLL_VERTICAL -> {
                                        val deltaY = if (justDecided) cumulativePan.y else framePan.y
                                        if (latestIsConnected && deltaY != 0f) {
                                            val step = ScrollWheelMapper.accumulate(scrollAccY, deltaY)
                                            scrollAccY = step.remainingAccumulatorPx
                                            if (step.events.isNotEmpty()) {
                                                twoFingerTargetFb()?.let { (tx, ty) ->
                                                    onScrollWheel(step.events, tx, ty)
                                                }
                                            }
                                        }
                                    }

                                    TwoFingerGesture.SCROLL_HORIZONTAL -> {
                                        val deltaX = if (justDecided) cumulativePan.x else framePan.x
                                        if (latestIsConnected && deltaX != 0f) {
                                            val step = ScrollWheelMapper.accumulateHorizontal(scrollAccX, deltaX)
                                            scrollAccX = step.remainingAccumulatorPx
                                            if (step.events.isNotEmpty()) {
                                                twoFingerTargetFb()?.let { (tx, ty) ->
                                                    onScrollWheel(step.events, tx, ty)
                                                }
                                            }
                                        }
                                    }

                                    TwoFingerGesture.UNDECIDED -> {
                                        // Tunggu melewati ambang untuk membedakan ketuk 2 jari, scroll, atau cubit
                                    }
                                }

                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                                continue
                            }

                            // 1 jari masih ditekan
                            if (isMultiTouch) {
                                // Sesudah gestur multi-touch, tunggu semua jari terangkat sebelum menerima gestur baru
                                waitForAllFingersUp = true
                                event.changes.forEach { it.consume() }
                                continue
                            }

                            val change = pressedPointers.first()
                            val currentPos = change.position
                            val delta = currentPos - lastSinglePos
                            lastSinglePos = currentPos

                            if (latestPanMode && scale > 1.01f) {
                                applyViewZoomAndPan(1f, delta, currentPos)
                                change.consume()
                                continue
                            }

                            val distFromDown = (currentPos - downPos).getDistance()
                            if (!movedBeyondSlop && distFromDown > touchSlop) {
                                movedBeyondSlop = true
                            }

                            if (movedBeyondSlop && !singleFingerStarted && latestIsConnected && !longPressTriggered) {
                                val elapsed = System.currentTimeMillis() - downTime
                                if (!TwoFingerGestureClassifier.shouldDelaySingleFingerStart(
                                        elapsedSinceFirstDownMs = elapsed,
                                        movedDistancePx = distFromDown,
                                        touchSlopPx = touchSlop,
                                        config = gestureConfig
                                    )
                                ) {
                                    singleFingerStarted = true
                                    when (mode) {
                                        MirrorInputMode.TOUCH -> {
                                            // Seperti HP: geser 1 jari = scroll.
                                            isScrolling = true
                                        }

                                        MirrorInputMode.SCROLL -> {
                                            isScrolling = true
                                        }

                                        MirrorInputMode.MOUSE -> {
                                            // Mulai gerak relatif kursor dari posisi pointer terakhir
                                            mouseFbX = latestPointer.x.toFloat()
                                            mouseFbY = latestPointer.y.toFloat()
                                            lastMouseIntX = latestPointer.x
                                            lastMouseIntY = latestPointer.y
                                        }
                                    }
                                }
                            }

                            if (singleFingerStarted && latestIsConnected && (!longPressTriggered || blockSelect) && change.positionChanged()) {
                                when (mode) {
                                    MirrorInputMode.TOUCH -> {
                                        if (blockSelect && isDragging) {
                                            mapToFb(currentPos)?.let { onLeftDragMove(it.x, it.y) }
                                        } else if (isScrolling) {
                                            val anchor = scrollAnchorFb ?: mapToFb(currentPos)
                                            if (anchor != null) {
                                                if (delta.y != 0f) {
                                                    val stepY = ScrollWheelMapper.accumulate(scrollAccY, delta.y)
                                                    scrollAccY = stepY.remainingAccumulatorPx
                                                    if (stepY.events.isNotEmpty()) {
                                                        onScrollWheel(stepY.events, anchor.x, anchor.y)
                                                    }
                                                }
                                                if (delta.x != 0f) {
                                                    val stepX = ScrollWheelMapper.accumulateHorizontal(scrollAccX, delta.x)
                                                    scrollAccX = stepX.remainingAccumulatorPx
                                                    if (stepX.events.isNotEmpty()) {
                                                        onScrollWheel(stepX.events, anchor.x, anchor.y)
                                                    }
                                                }
                                            }
                                        }
                                        change.consume()
                                    }

                                    MirrorInputMode.MOUSE -> {
                                        val fbW = latestFrame.width
                                        val fbH = latestFrame.height
                                        if (fbW > 0 && fbH > 0) {
                                            val layout = CoordinateMapper.computeLayout(
                                                viewWidth = latestViewport.width.toFloat(),
                                                viewHeight = latestViewport.height.toFloat(),
                                                fbWidth = fbW,
                                                fbHeight = fbH,
                                                scale = scale,
                                                panX = panX,
                                                panY = panY,
                                                fitMode = if (latestFillScreen) ViewportFitMode.FILL else ViewportFitMode.FIT
                                            )
                                            val baseRatio = if (layout.baseWidth > 0f) {
                                                (fbW.toFloat() / layout.baseWidth) * 1.15f
                                            } else {
                                                1.5f
                                            }
                                            val sensitivity = (baseRatio / sqrt(scale)).coerceIn(0.6f, 4.0f)
                                            mouseFbX = (mouseFbX + delta.x * sensitivity)
                                                .coerceIn(0f, (fbW - 1).coerceAtLeast(0).toFloat())
                                            mouseFbY = (mouseFbY + delta.y * sensitivity)
                                                .coerceIn(0f, (fbH - 1).coerceAtLeast(0).toFloat())
                                            val nextX = mouseFbX.roundToInt()
                                            val nextY = mouseFbY.roundToInt()
                                            if (nextX != lastMouseIntX || nextY != lastMouseIntY) {
                                                lastMouseIntX = nextX
                                                lastMouseIntY = nextY
                                                onPointerMove(nextX, nextY)
                                            }
                                        }
                                        change.consume()
                                    }

                                    MirrorInputMode.SCROLL -> {
                                        if (isScrolling && delta.y != 0f) {
                                            val step = ScrollWheelMapper.accumulate(scrollAccY, delta.y)
                                            scrollAccY = step.remainingAccumulatorPx
                                            if (step.events.isNotEmpty()) {
                                                val anchor = scrollAnchorFb ?: mapToFb(currentPos)
                                                if (anchor != null) {
                                                    onScrollWheel(step.events, anchor.x, anchor.y)
                                                }
                                            }
                                        }
                                        change.consume()
                                    }
                                }
                            }
                        }
                    }
                }
        ) {
            // Render framebuffer + overlay kursor mouse
            val bmp = frameState.bitmap
            val rev = frameState.revision
            val cursorBmp = cursorState.bitmap
            val cursorRev = cursorState.revision
            val cursorAlpha = if (cursorDimmed) 0.38f else 1.0f

            if (bmp != null && !bmp.isRecycled && frameState.width > 0 && frameState.height > 0) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    // Baca rev & cursorRev agar Compose selalu menggambar ulang saat frame/kursor diperbarui
                    @Suppress("UNUSED_EXPRESSION")
                    rev
                    @Suppress("UNUSED_EXPRESSION")
                    cursorRev

                    val layout = CoordinateMapper.computeLayout(
                        viewWidth = size.width,
                        viewHeight = size.height,
                        fbWidth = frameState.width,
                        fbHeight = frameState.height,
                        scale = scale,
                        panX = panX,
                        panY = panY,
                        fitMode = if (fillScreen) ViewportFitMode.FILL else ViewportFitMode.FIT
                    )
                    if (layout.scaledWidth > 0f && layout.scaledHeight > 0f) {
                        drawImage(
                            image = bmp.asImageBitmap(),
                            dstOffset = IntOffset(layout.left.roundToInt(), layout.top.roundToInt()),
                            dstSize = IntSize(layout.scaledWidth.roundToInt(), layout.scaledHeight.roundToInt()),
                            filterQuality = FilterQuality.Medium
                        )

                        // Gambar kursor mouse (bentuk dari server -239 atau penanda lokal)
                        if (connectionState is RfbConnectionState.Connected && pointerState.initialized) {
                            val cursorPos = CoordinateMapper.framebufferToViewport(
                                fbX = pointerState.x.toFloat(),
                                fbY = pointerState.y.toFloat(),
                                layout = layout,
                                fbWidth = frameState.width,
                                fbHeight = frameState.height
                            )
                            if (cursorPos != null) {
                                val (vx, vy) = cursorPos
                                val pixelScaleX = layout.scaledWidth / frameState.width.toFloat()
                                val pixelScaleY = layout.scaledHeight / frameState.height.toFloat()

                                if (cursorBmp != null && !cursorBmp.isRecycled &&
                                    cursorState.width > 0 && cursorState.height > 0
                                ) {
                                    // Pastikan kursor dari server tetap jelas di layar kecil sambil menjaga posisi hotspot akurat
                                    val drawScaleX = maxOf(pixelScaleX, 0.85f)
                                    val drawScaleY = maxOf(pixelScaleY, 0.85f)
                                    val drawW = (cursorState.width * drawScaleX).roundToInt().coerceAtLeast(1)
                                    val drawH = (cursorState.height * drawScaleY).roundToInt().coerceAtLeast(1)
                                    val drawLeft = (vx - cursorState.hotspotX * drawScaleX).roundToInt()
                                    val drawTop = (vy - cursorState.hotspotY * drawScaleY).roundToInt()

                                    drawImage(
                                        image = cursorBmp.asImageBitmap(),
                                        dstOffset = IntOffset(drawLeft, drawTop),
                                        dstSize = IntSize(drawW, drawH),
                                        alpha = cursorAlpha,
                                        filterQuality = FilterQuality.Low
                                    )
                                } else {
                                    drawLocalPointerMarker(
                                        x = vx,
                                        y = vy,
                                        alpha = cursorAlpha
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Overlay status ketika belum terhubung / terputus / galat
            if (connectionState !is RfbConnectionState.Connected) {
                ConnectionOverlay(
                    host = host,
                    state = connectionState,
                    onReconnect = onReconnect,
                    onExit = onExit
                )
            }

            // Indikator singkat saat klik kanan atau ganti mode
            if (gestureHint != null) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(16.dp),
                    color = Color(0xCC161D20),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text(
                        text = gestureHint!!,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }

        // Bilah atas ramping: nama host, status + durasi kecil, Putuskan.
        AnimatedVisibility(
            visible = controlsVisible,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            MirrorTopBar(
                host = host,
                connectionState = connectionState,
                scale = scale,
                durationLabel = durationLabel,
                isRecording = isRecording,
                onBack = onExit,
                onDisconnect = { showDisconnectConfirm = true }
            )
        }

        // Gagang ramping saat kontrol sembunyi: ketuk untuk memunculkan lagi.
        // Area sentuh 120x48dp, visual hanya pil kecil semi-transparan.
        if (!controlsVisible) {
            Surface(
                onClick = { bumpControls() },
                color = Color.Transparent,
                contentColor = Color.White,
                shape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .width(120.dp)
                    .height(48.dp)
            ) {
                Box(contentAlignment = Alignment.TopCenter) {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp)
                            .width(52.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.White.copy(alpha = 0.45f))
                    )
                }
            }
        }

        // Area bawah: petunjuk pertama masuk, petunjuk potret,
        // bilah tombol khusus, lalu dock melayang tengah bawah.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showFirstTimeHint && connectionState is RfbConnectionState.Connected) {
                FirstTimeMirrorHintBanner(
                    onOpenHelp = {
                        onDismissFirstTimeHint()
                        showGestureHelp = true
                    },
                    onDismiss = onDismissFirstTimeHint,
                    modifier = Modifier.widthIn(max = 520.dp)
                )
            }

            AnimatedVisibility(
                visible = controlsVisible && isPortrait && !portraitHintDismissed &&
                    connectionState is RfbConnectionState.Connected,
                enter = fadeIn() + slideInVertically(initialOffsetY = { it / 2 }),
                exit = fadeOut() + slideOutVertically(targetOffsetY = { it / 2 })
            ) {
                PortraitHintChip(
                    fillScreen = fillScreen,
                    onToggleFillScreen = {
                        bumpControls()
                        toggleFillScreen()
                    },
                    onDismiss = { portraitHintDismissed = true }
                )
            }

            if (showSpecialKeys && connectionState is RfbConnectionState.Connected) {
                SpecialKeysBar(
                    ctrlActive = ctrlActive,
                    altActive = altActive,
                    onToggleCtrl = onToggleCtrl,
                    onToggleAlt = onToggleAlt,
                    onSpecialKey = onSpecialKey,
                    onOpenKeyboard = {
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            AnimatedVisibility(
                visible = controlsVisible,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                MirrorDock(
                    inputMode = inputMode,
                    panMode = panMode,
                    viewOnly = viewOnly,
                    isRecording = isRecording,
                    filesEnabled = connectionState is RfbConnectionState.Connected,
                    onSelectMode = { selected ->
                        bumpControls()
                        inputMode = selected
                        panMode = false
                        gestureHint = "Mode ${selected.label}"
                    },
                    onToggleViewOnly = {
                        bumpControls()
                        gestureHint = if (viewOnly) {
                            "Mode Kontrol aktif"
                        } else {
                            "Mode Lihat: kontrol dimatikan"
                        }
                        onToggleViewOnly()
                    },
                    onOpenKeyboard = {
                        bumpControls()
                        focusRequester.requestFocus()
                        keyboardController?.show()
                    },
                    onOpenFiles = {
                        bumpControls()
                        onOpenFiles()
                    },
                    onOpenMore = { showMoreSheet = true }
                )
            }
        }
    }

    if (showMoreSheet) {
        MirrorMoreSheet(
            viewOnly = viewOnly,
            fillScreen = fillScreen,
            fullscreen = fullscreen,
            qualityMode = qualityMode,
            isRecording = isRecording,
            showSpecialKeys = showSpecialKeys,
            statsFps = statsFps,
            scale = scale,
            panMode = panMode,
            ctrlActive = ctrlActive,
            altActive = altActive,
            onDismiss = { showMoreSheet = false },
            onToggleFillScreen = { toggleFillScreen() },
            onToggleFullscreen = { fullscreen = !fullscreen },
            onCycleQuality = onCycleQuality,
            onTogglePanMode = { panMode = !panMode },
            onResetZoom = {
                scale = 1.0f
                panX = 0f
                panY = 0f
                panMode = false
            },
            onToggleCtrl = onToggleCtrl,
            onToggleAlt = onToggleAlt,
            onSpecialKey = onSpecialKey,
            onToggleSpecialKeys = { showSpecialKeys = !showSpecialKeys },
            onToggleViewOnly = onToggleViewOnly,
            onSendClipboard = onSendClipboard,
            onShortcut = onShortcut,
            onScreenshot = onScreenshot,
            onToggleRecording = onToggleRecording,
            onReconnect = onReconnect,
            onOpenGestureHelp = { showGestureHelp = true }
        )
    }

    if (showDisconnectConfirm) {
        AlertDialog(
            onDismissRequest = { showDisconnectConfirm = false },
            title = { Text("Putuskan sambungan?") },
            text = {
                Text(
                    "Sambungan ke ${host?.name ?: "host"} akan diputus" +
                        if (durationLabel.isNotEmpty()) " ($durationLabel)." else "."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDisconnectConfirm = false
                    onDisconnect()
                }) { Text("Putuskan") }
            },
            dismissButton = {
                TextButton(onClick = { showDisconnectConfirm = false }) { Text("Batal") }
            }
        )
    }

    if (showGestureHelp) {
        MirrorGestureHelpDialog(
            currentMode = inputMode,
            onDismiss = { showGestureHelp = false }
        )
    }
}

private fun DrawScope.drawLocalPointerMarker(
    x: Float,
    y: Float,
    alpha: Float
) {
    val s = 18.dp.toPx()
    val arrowPath = Path().apply {
        moveTo(x, y)
        lineTo(x, y + s * 1.15f)
        lineTo(x + s * 0.34f, y + s * 0.86f)
        lineTo(x + s * 0.62f, y + s * 1.32f)
        lineTo(x + s * 0.82f, y + s * 1.20f)
        lineTo(x + s * 0.54f, y + s * 0.74f)
        lineTo(x + s * 0.94f, y + s * 0.72f)
        close()
    }

    // Cincin lembut kecil tepat di hotspot agar titik klik mudah terlihat
    drawCircle(
        color = Color(0xFF1E5D6B).copy(alpha = 0.45f * alpha),
        radius = 4.dp.toPx(),
        center = Offset(x, y)
    )
    drawPath(
        path = arrowPath,
        color = Color.Black.copy(alpha = 0.9f * alpha),
        style = Stroke(
            width = 2.6.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
    drawPath(
        path = arrowPath,
        color = Color.White.copy(alpha = alpha)
    )
}

@Composable
private fun FirstTimeMirrorHintBanner(
    onOpenHelp: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = Color(0xEE182328),
        contentColor = Color.White,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0x5583C9D7))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Petunjuk Cepat Gestur",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF83C9D7)
            )
            Text(
                text = "Cubit 2 jari untuk zoom, geser 2 jari sejajar untuk scroll, ketuk 2 jari untuk klik kanan. Pilih mode Sentuh, Mouse, atau Gulir di dock bawah, atau buka Lainnya untuk panduan.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFE1E8EA)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onOpenHelp) {
                    Text("Lihat Panduan", color = Color(0xFF83C9D7), maxLines = 1, softWrap = false)
                }
                Spacer(modifier = Modifier.width(4.dp))
                TextButton(onClick = onDismiss) {
                    Text("Mengerti", color = Color.White, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

@Composable
private fun MirrorGestureHelpDialog(
    currentMode: MirrorInputMode,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Panduan Gestur Layar Mirror",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GestureModeHelpSection(
                    title = "Multi-Touch 2 Jari (Semua Mode)",
                    active = false,
                    items = listOf(
                        "Cubit 2 jari (ubah jarak jari): perbesar/perkecil tampilan (1x–5x) dan geser area layar saat zoom.",
                        "Ketuk 2 jari cepat: klik kanan (di titik tengah jari pada mode Sentuh/Gulir, atau di posisi kursor pada mode Mouse).",
                        "Geser 2 jari sejajar atas/bawah: scroll vertikal.",
                        "Geser 2 jari sejajar kiri/kanan: scroll horizontal.",
                        "Saat sedang zoom, tombol Geser di menu Lainnya (Tampilan) juga bisa dipakai untuk menggeser tampilan dengan 1 atau 2 jari.",
                        "Tombol Penuhi di menu Lainnya (Tampilan, aktif secara bawaan): desktop utuh ditarik dinamis memenuhi layar HP/tablet tanpa hitam di sisi. Matikan untuk perbandingan asli."
                    )
                )

                GestureModeHelpSection(
                    title = "Mode Sentuh (bawaan)",
                    active = currentMode == MirrorInputMode.TOUCH,
                    items = listOf(
                        "Ketuk 1 jari: klik kiri di titik sentuh.",
                        "Geser 1 jari: scroll seperti di HP.",
                        "Tahan 1 jari (±0,5 detik) lalu geser: memblok teks seperti di HP.",
                        "Ketuk 2 jari: klik kanan."
                    )
                )

                GestureModeHelpSection(
                    title = "Mode Mouse (trackpad)",
                    active = currentMode == MirrorInputMode.MOUSE,
                    items = listOf(
                        "Seret 1 jari: gerakkan kursor secara relatif.",
                        "Ketuk 1 jari: klik kiri di posisi kursor.",
                        "Ketuk 2 jari atau tahan 1 jari: klik kanan di posisi kursor."
                    )
                )

                GestureModeHelpSection(
                    title = "Mode Gulir",
                    active = currentMode == MirrorInputMode.SCROLL,
                    items = listOf(
                        "Seret 1 jari vertikal: scroll wheel (jari ke atas = konten naik).",
                        "Ketuk 1 jari: klik kiri di titik sentuh.",
                        "Tahan 1 jari: klik kanan di titik sentuh."
                    )
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Catatan Batas Protokol VNC",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = "Protokol VNC hanya mengirim satu pointer mouse ke laptop, jadi multi-touch asli di dalam aplikasi PC (seperti cubit zoom di aplikasi laptop atau gestur 3–4 jari Windows/Hyprland) tidak dapat diteruskan lewat VNC. Multi-touch di tablet dipakai untuk mengendalikan tampilan layar dan tombol/roda mouse.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                Text(
                    text = "Tip: Gunakan tombol Keyboard di dock bawah, atau tombol khusus (Esc, Tab, Ctrl, Alt, panah, Enter, Hapus) di menu Lainnya (Masukan) untuk mengetik dan pintasan. Kontrol sembunyi sendiri sesudah beberapa detik; ketuk pil kecil di atas layar untuk memunculkannya lagi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup", maxLines = 1, softWrap = false)
            }
        }
    )
}

@Composable
private fun GestureModeHelpSection(
    title: String,
    active: Boolean,
    items: List<String>
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (active) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        },
        border = if (active) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = if (active) "$title • Aktif" else title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            items.forEach { line ->
                Text(
                    text = "• $line",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/**
 * Bilah atas ramping semi-transparan: kembali, nama host,
 * status + durasi kecil, indikator rekam, dan Putuskan.
 * Mode dan aksi lain pindah ke dock bawah dan sheet Lainnya.
 */
@Composable
private fun MirrorTopBar(
    host: HostProfile?,
    connectionState: RfbConnectionState,
    scale: Float,
    durationLabel: String,
    isRecording: Boolean,
    onBack: () -> Unit,
    onDisconnect: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        shadowElevation = 10.dp,
        color = Color(0xD9121E24),
        contentColor = Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
    ) {
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Kembali ke daftar host",
                    tint = Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 2.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = host?.name ?: "Layar Mirror",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                StatusBadgeRow(
                    connectionState = connectionState,
                    scale = scale,
                    durationLabel = durationLabel
                )
            }

            if (isRecording) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(Color(0xFFEF5350), CircleShape)
                    )
                    Text(
                        text = "Rekam",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (connectionState is RfbConnectionState.Connected ||
                connectionState is RfbConnectionState.Connecting
            ) {
                Surface(
                    onClick = onDisconnect,
                    color = Color.White.copy(alpha = 0.10f),
                    contentColor = Color.White,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = "Putuskan",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

/**
 * Dock melayang kecil tengah bawah: segmented Sentuh/Mouse/Gulir +
 * Kontrol, Keyboard, Berkas, Lainnya. Semua target sentuh >= 48dp.
 * Layar sempit (potret): dua baris ringkas agar label tidak terpotong.
 */
@Composable
private fun MirrorDock(
    inputMode: MirrorInputMode,
    panMode: Boolean,
    viewOnly: Boolean,
    isRecording: Boolean,
    filesEnabled: Boolean,
    onSelectMode: (MirrorInputMode) -> Unit,
    onToggleViewOnly: () -> Unit,
    onOpenKeyboard: () -> Unit,
    onOpenFiles: () -> Unit,
    onOpenMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(26.dp),
        shadowElevation = 12.dp,
        color = Color(0xE6121E24),
        contentColor = Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
    ) {
        BoxWithConstraints {
            val segmented: @Composable () -> Unit = {
                Surface(
                    color = Color.White.copy(alpha = 0.08f),
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MirrorInputMode.entries.forEach { mode ->
                            val selected = mode == inputMode && !panMode
                            Surface(
                                onClick = { onSelectMode(mode) },
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    Color.Transparent
                                },
                                contentColor = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    Color.White.copy(alpha = 0.85f)
                                },
                                shape = RoundedCornerShape(15.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .padding(horizontal = 12.dp, vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = mode.icon,
                                        contentDescription = null,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) {
                                            FontWeight.SemiBold
                                        } else {
                                            FontWeight.Normal
                                        },
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
            val actions: @Composable () -> Unit = {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DockAction(
                        label = if (viewOnly) "Lihat" else "Kontrol",
                        icon = if (viewOnly) {
                            Icons.Rounded.Visibility
                        } else {
                            Icons.Rounded.PanTool
                        },
                        highlighted = viewOnly,
                        onClick = onToggleViewOnly
                    )
                    DockAction(
                        label = "Keyboard",
                        icon = Icons.Rounded.Keyboard,
                        highlighted = false,
                        onClick = onOpenKeyboard
                    )
                    DockAction(
                        label = "Berkas",
                        icon = Icons.Rounded.Folder,
                        highlighted = false,
                        enabled = filesEnabled,
                        onClick = onOpenFiles
                    )
                    DockAction(
                        label = "Lainnya",
                        icon = Icons.Rounded.MoreHoriz,
                        highlighted = isRecording,
                        onClick = onOpenMore
                    )
                }
            }

            if (maxWidth < 600.dp) {
                Column(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    segmented()
                    actions()
                }
            } else {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    segmented()
                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(36.dp)
                            .background(Color.White.copy(alpha = 0.16f))
                    )
                    actions()
                }
            }
        }
    }
}

@Composable
private fun DockAction(
    label: String,
    icon: ImageVector,
    highlighted: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = if (highlighted) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
        } else {
            Color.Transparent
        },
        contentColor = when {
            !enabled -> Color.White.copy(alpha = 0.35f)
            highlighted -> Color.White
            else -> Color.White.copy(alpha = 0.88f)
        },
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 56.dp)
                .heightIn(min = 52.dp)
                .padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(21.dp),
                tint = if (highlighted && enabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.Unspecified
                }
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/** Petunjuk halus khusus potret: putar ke lanskap + Penuhi mudah dijangkau. */
@Composable
private fun PortraitHintChip(
    fillScreen: Boolean,
    onToggleFillScreen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        shadowElevation = 8.dp,
        color = Color(0xD9121E24),
        contentColor = Color.White,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ScreenRotation,
                contentDescription = null,
                modifier = Modifier.size(17.dp),
                tint = Color.White.copy(alpha = 0.8f)
            )
            Text(
                text = "Putar ke lanskap agar lebih lega",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Surface(
                onClick = onToggleFillScreen,
                color = if (fillScreen) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.White.copy(alpha = 0.12f)
                },
                contentColor = if (fillScreen) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    Color.White
                },
                shape = RoundedCornerShape(13.dp)
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AspectRatio,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (fillScreen) "Penuhi aktif" else "Penuhi",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Sembunyikan petunjuk potret",
                    tint = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/**
 * Sheet Lainnya berkelompok: Tampilan, Masukan, Lainnya.
 * Tombol khusus (Esc/Tab/Ctrl/Alt/Enter/Hapus/panah) tidak menutup sheet
 * agar bisa ditekan berurutan dan digabung dengan Ctrl/Alt.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MirrorMoreSheet(
    viewOnly: Boolean,
    fillScreen: Boolean,
    fullscreen: Boolean,
    qualityMode: Int,
    isRecording: Boolean,
    showSpecialKeys: Boolean,
    statsFps: Int,
    scale: Float,
    panMode: Boolean,
    ctrlActive: Boolean,
    altActive: Boolean,
    onDismiss: () -> Unit,
    onToggleFillScreen: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onCycleQuality: () -> Unit,
    onTogglePanMode: () -> Unit,
    onResetZoom: () -> Unit,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onSpecialKey: (Int) -> Unit,
    onToggleSpecialKeys: () -> Unit,
    onToggleViewOnly: () -> Unit,
    onSendClipboard: () -> Unit,
    onShortcut: (List<Int>) -> Unit,
    onScreenshot: () -> Unit,
    onToggleRecording: () -> Unit,
    onReconnect: () -> Unit,
    onOpenGestureHelp: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Lainnya",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (statsFps > 0) {
                    Text(
                        text = "$statsFps fps",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SheetSection(title = "Tampilan") {
                SheetTileRow {
                    SheetTile(
                        label = if (fillScreen) "Penuhi aktif" else "Penuhi",
                        icon = Icons.Rounded.AspectRatio,
                        highlighted = fillScreen,
                        modifier = Modifier.weight(1f)
                    ) { onToggleFillScreen(); onDismiss() }
                    SheetTile(
                        label = if (fullscreen) "Keluar Layar Penuh" else "Layar Penuh",
                        icon = if (fullscreen) {
                            Icons.Rounded.FullscreenExit
                        } else {
                            Icons.Rounded.Fullscreen
                        },
                        highlighted = fullscreen,
                        modifier = Modifier.weight(1f)
                    ) { onToggleFullscreen(); onDismiss() }
                    SheetTile(
                        label = "Kualitas: " + when (qualityMode) {
                            0 -> "Jernih"
                            2 -> "Hemat"
                            else -> "Seimbang"
                        },
                        icon = Icons.Rounded.HighQuality,
                        highlighted = qualityMode != 1,
                        modifier = Modifier.weight(1f)
                    ) { onCycleQuality() }
                }
                if (scale > 1.01f) {
                    SheetTileRow {
                        SheetTile(
                            label = "Geser",
                            icon = Icons.Rounded.PanTool,
                            highlighted = panMode,
                            modifier = Modifier.weight(1f)
                        ) { onTogglePanMode(); onDismiss() }
                        SheetTile(
                            label = "Zoom 100%",
                            icon = Icons.Rounded.ZoomOutMap,
                            highlighted = false,
                            modifier = Modifier.weight(1f)
                        ) { onResetZoom(); onDismiss() }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            SheetSection(title = "Masukan") {
                SheetTileRow {
                    SheetTile("Esc", Icons.Rounded.Keyboard, false, Modifier.weight(1f)) {
                        onSpecialKey(X11KeySyms.ESCAPE)
                    }
                    SheetTile("Tab", Icons.Rounded.Keyboard, false, Modifier.weight(1f)) {
                        onSpecialKey(X11KeySyms.TAB)
                    }
                    SheetTile("Ctrl", Icons.Rounded.Keyboard, ctrlActive, Modifier.weight(1f)) {
                        onToggleCtrl()
                    }
                    SheetTile("Alt", Icons.Rounded.Keyboard, altActive, Modifier.weight(1f)) {
                        onToggleAlt()
                    }
                }
                SheetTileRow {
                    SheetTile("Enter", Icons.Rounded.Keyboard, false, Modifier.weight(1f)) {
                        onSpecialKey(X11KeySyms.RETURN)
                    }
                    SheetTile("Hapus", Icons.Rounded.Keyboard, false, Modifier.weight(1f)) {
                        onSpecialKey(X11KeySyms.BACKSPACE)
                    }
                    SheetTile(
                        label = "Tombol Khusus",
                        icon = Icons.Rounded.Keyboard,
                        highlighted = showSpecialKeys,
                        modifier = Modifier.weight(2f)
                    ) { onToggleSpecialKeys(); onDismiss() }
                }
                SheetTileRow {
                    SheetTile(
                        "Kiri", Icons.Rounded.KeyboardArrowLeft, false, Modifier.weight(1f)
                    ) { onSpecialKey(X11KeySyms.LEFT) }
                    SheetTile(
                        "Atas", Icons.Rounded.KeyboardArrowUp, false, Modifier.weight(1f)
                    ) { onSpecialKey(X11KeySyms.UP) }
                    SheetTile(
                        "Bawah", Icons.Rounded.KeyboardArrowDown, false, Modifier.weight(1f)
                    ) { onSpecialKey(X11KeySyms.DOWN) }
                    SheetTile(
                        "Kanan", Icons.Rounded.KeyboardArrowRight, false, Modifier.weight(1f)
                    ) { onSpecialKey(X11KeySyms.RIGHT) }
                }
                SheetTileRow {
                    SheetTile(
                        "Ctrl+Alt+Del", Icons.Rounded.Keyboard, false, Modifier.weight(1f)
                    ) {
                        onShortcut(
                            listOf(
                                X11KeySyms.CONTROL_L,
                                X11KeySyms.ALT_L,
                                X11KeySyms.DELETE
                            )
                        )
                        onDismiss()
                    }
                    SheetTile(
                        "Alt+Tab", Icons.Rounded.Keyboard, false, Modifier.weight(1f)
                    ) {
                        onShortcut(listOf(X11KeySyms.ALT_L, X11KeySyms.TAB))
                        onDismiss()
                    }
                    SheetTile(
                        "Super", Icons.Rounded.Keyboard, false, Modifier.weight(1f)
                    ) {
                        onShortcut(listOf(X11KeySyms.SUPER_L))
                        onDismiss()
                    }
                }
            }

            SheetSection(title = "Lainnya") {
                SheetTileRow {
                    SheetTile(
                        label = if (viewOnly) "Lihat aktif" else "Lihat",
                        icon = Icons.Rounded.Visibility,
                        highlighted = viewOnly,
                        modifier = Modifier.weight(1f)
                    ) { onToggleViewOnly(); onDismiss() }
                    SheetTile(
                        "Clipboard", Icons.Rounded.ContentPaste, false, Modifier.weight(1f)
                    ) { onSendClipboard(); onDismiss() }
                    SheetTile(
                        "Foto", Icons.Rounded.PhotoCamera, false, Modifier.weight(1f)
                    ) { onScreenshot(); onDismiss() }
                    SheetTile(
                        label = if (isRecording) "Stop Rekam" else "Rekam",
                        icon = Icons.Rounded.FiberManualRecord,
                        highlighted = isRecording,
                        modifier = Modifier.weight(1f)
                    ) { onToggleRecording(); onDismiss() }
                }
                SheetTileRow {
                    SheetTile(
                        "Sambung Ulang", Icons.Rounded.Refresh, false, Modifier.weight(1f)
                    ) { onReconnect(); onDismiss() }
                    SheetTile(
                        label = "Bantuan Gestur",
                        icon = Icons.AutoMirrored.Rounded.HelpOutline,
                        highlighted = false,
                        modifier = Modifier.weight(1f)
                    ) { onOpenGestureHelp(); onDismiss() }
                    Spacer(modifier = Modifier.weight(2f))
                }
            }
        }
    }
}

@Composable
private fun SheetSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        content()
    }
}

@Composable
private fun SheetTileRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        content()
    }
}

@Composable
private fun SheetTile(
    label: String,
    icon: ImageVector,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = modifier.heightIn(min = 64.dp),
        shape = RoundedCornerShape(16.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        },
        contentColor = if (highlighted) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        border = if (highlighted) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
        } else {
            null
        }
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = if (highlighted) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.Unspecified
                }
            )
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun StatusBadgeRow(
    connectionState: RfbConnectionState,
    scale: Float,
    durationLabel: String = ""
) {
    val (dotColor, label) = when (connectionState) {
        is RfbConnectionState.Connecting -> Color(0xFFF5B749) to connectionState.stage
        is RfbConnectionState.Connected -> {
            val zoomText = if (scale > 1.01f) " • ${(scale * 100).roundToInt()}%" else ""
            val durText = durationLabel.removePrefix("Durasi ")
                .takeIf { it.isNotEmpty() }?.let { " • $it" } ?: ""
            Color(0xFF4CD080) to "Terhubung • ${connectionState.width}x${connectionState.height}$durText$zoomText"
        }
        RfbConnectionState.Disconnected -> Color(0xFF98A6AD) to "Terputus"
        is RfbConnectionState.Error -> Color(0xFFEF6C64) to "Galat: ${connectionState.message}"
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(dotColor, CircleShape)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFDCE5E8),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SpecialKeysBar(
    ctrlActive: Boolean,
    altActive: Boolean,
    onToggleCtrl: () -> Unit,
    onToggleAlt: () -> Unit,
    onSpecialKey: (Int) -> Unit,
    onOpenKeyboard: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = Color(0xCC12181C),
        contentColor = Color.White
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            KeyCapButton(label = "Esc", onClick = { onSpecialKey(X11KeySyms.ESCAPE) })
            KeyCapButton(label = "Tab", onClick = { onSpecialKey(X11KeySyms.TAB) })
            KeyCapButton(label = "Ctrl", active = ctrlActive, onClick = onToggleCtrl)
            KeyCapButton(label = "Alt", active = altActive, onClick = onToggleAlt)
            KeyCapButton(label = "←", onClick = { onSpecialKey(X11KeySyms.LEFT) })
            KeyCapButton(label = "↑", onClick = { onSpecialKey(X11KeySyms.UP) })
            KeyCapButton(label = "↓", onClick = { onSpecialKey(X11KeySyms.DOWN) })
            KeyCapButton(label = "→", onClick = { onSpecialKey(X11KeySyms.RIGHT) })
            KeyCapButton(label = "Enter", onClick = { onSpecialKey(X11KeySyms.RETURN) })
            KeyCapButton(label = "Backspace", onClick = { onSpecialKey(X11KeySyms.BACKSPACE) })
            KeyCapButton(label = "Keyboard", onClick = onOpenKeyboard)
        }
    }
}

@Composable
private fun KeyCapButton(
    label: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (active) MaterialTheme.colorScheme.primary else Color(0xFF263238),
        contentColor = if (active) MaterialTheme.colorScheme.onPrimary else Color.White,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun ConnectionOverlay(
    host: HostProfile?,
    state: RfbConnectionState,
    onReconnect: () -> Unit,
    onExit: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB30B0F12))
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (state) {
                    is RfbConnectionState.Connecting -> {
                        CircularProgressIndicator()
                        Text(
                            text = "Menghubungkan...",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = state.stage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (host != null) {
                            Text(
                                text = "${host.name} (${host.address}:${host.port})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedButton(
                            onClick = onExit,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Batalkan", maxLines = 1, softWrap = false)
                        }
                    }

                    RfbConnectionState.Disconnected -> {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Koneksi Terputus",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = host?.let { "Sesi ke ${it.name} (${it.address}:${it.port}) telah dihentikan." }
                                ?: "Sesi VNC tidak aktif.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onReconnect,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Sambung Ulang", maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = onExit,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Daftar Host", maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    is RfbConnectionState.Error -> {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            modifier = Modifier.size(44.dp),
                            tint = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = "Gagal Terhubung",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = state.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onReconnect,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Coba Lagi", maxLines = 1, softWrap = false)
                            }
                            FilledTonalButton(
                                onClick = onExit,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Daftar Host", maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    is RfbConnectionState.Connected -> {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HiddenSoftKeyboardBridge(
    focusRequester: FocusRequester,
    onTypedText: (String) -> Unit,
    onBackspace: () -> Unit,
    onEnter: () -> Unit
) {
    val sentinel = "\u200B"
    var fieldValue by remember {
        mutableStateOf(TextFieldValue(text = sentinel, selection = TextRange(sentinel.length)))
    }

    BasicTextField(
        value = fieldValue,
        onValueChange = { updated ->
            val raw = updated.text
            if (raw.length < sentinel.length) {
                onBackspace()
            } else {
                val added = raw.replace(sentinel, "")
                if (added.isNotEmpty()) {
                    onTypedText(added)
                }
            }
            fieldValue = TextFieldValue(text = sentinel, selection = TextRange(sentinel.length))
        },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Text,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Send
        ),
        keyboardActions = KeyboardActions(
            onSend = { onEnter() },
            onDone = { onEnter() }
        ),
        modifier = Modifier
            .size(1.dp)
            .alpha(0f)
            .focusRequester(focusRequester)
    )
}
