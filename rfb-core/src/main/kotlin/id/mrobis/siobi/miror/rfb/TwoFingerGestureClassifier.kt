package id.mrobis.siobi.miror.rfb

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Jenis gestur dua jari yang sedang aktif pada layar mirror.
 */
enum class TwoFingerGesture {
    UNDECIDED,
    ZOOM_PAN,
    SCROLL_VERTICAL,
    SCROLL_HORIZONTAL
}

/**
 * Aksi yang dipicu saat semua jari terangkat setelah interaksi dua jari.
 */
enum class TwoFingerReleaseAction {
    NONE,
    RIGHT_CLICK
}

/**
 * Ambang batas keputusan untuk membedakan ketuk dua jari, scroll dua jari (vertikal/horizontal),
 * dan cubit zoom + geser tampilan.
 */
data class TwoFingerGestureConfig(
    val tapTimeoutMs: Long = 320L,
    val scaleThreshold: Float = 0.18f,
    val axisDominanceRatio: Float = 1.25f,
    val minMoveThresholdPx: Float = 12f,
    val minSpanDeltaPx: Float = 48f,
    val panDominanceOverSpanRatio: Float = 1.2f,
    val diagonalScrollFallbackMultiplier: Float = 1.6f,
    val singleFingerGraceWindowMs: Long = 65L
)

/**
 * Logika murni keputusan gestur dua jari (berlaku seragam di mode Sentuh, Mouse, dan Gulir):
 * - Ketuk dua jari cepat tanpa banyak gerak/cubit -> Klik kanan.
 * - Jarak antar jari berubah signifikan -> Cubit zoom + geser tampilan.
 * - Dua jari digeser sejajar -> Scroll vertikal (atas/bawah) atau horizontal (kiri/kanan).
 * - Tiga jari atau lebih -> Diabaikan (tidak ada gestur tiga jari) agar tidak memicu aksi tak sengaja.
 */
object TwoFingerGestureClassifier {

    fun classifyOngoing(
        currentGesture: TwoFingerGesture,
        cumulativeZoom: Float,
        cumulativePanX: Float,
        cumulativePanY: Float,
        touchSlopPx: Float,
        spanDeltaPx: Float = 0f,
        maxPointerCount: Int = 2,
        panOnlyMode: Boolean = false,
        scrollOnlyMode: Boolean = false,
        isZoomed: Boolean = false,
        config: TwoFingerGestureConfig = TwoFingerGestureConfig()
    ): TwoFingerGesture {
        if (maxPointerCount >= 3) {
            return TwoFingerGesture.UNDECIDED
        }
        if (currentGesture != TwoFingerGesture.UNDECIDED) {
            return currentGesture
        }
        if (!cumulativeZoom.isFinite() || !cumulativePanX.isFinite() || !cumulativePanY.isFinite() || !spanDeltaPx.isFinite()) {
            return TwoFingerGesture.UNDECIDED
        }

        val safeTouchSlop = if (touchSlopPx.isFinite() && touchSlopPx > 0f) touchSlopPx else config.minMoveThresholdPx
        val moveThreshold = maxOf(safeTouchSlop, config.minMoveThresholdPx)
        val minSpanThreshold = maxOf(safeTouchSlop * 1.25f, config.minSpanDeltaPx)

        val scaleDiff = abs(cumulativeZoom - 1f)
        val absPanX = abs(cumulativePanX)
        val absPanY = abs(cumulativePanY)
        val panDistance = hypot(absPanX, absPanY)
        val absSpanDelta = abs(spanDeltaPx)

        if (scrollOnlyMode && !panOnlyMode) {
            // Mode Gulir: dua jari selalu scroll, tidak pernah jadi zoom/geser tampilan.
            if (panDistance > moveThreshold) {
                return if (absPanY >= absPanX) {
                    TwoFingerGesture.SCROLL_VERTICAL
                } else {
                    TwoFingerGesture.SCROLL_HORIZONTAL
                }
            }
            return TwoFingerGesture.UNDECIDED
        }

        if (panOnlyMode) {
            return if (scaleDiff >= config.scaleThreshold || panDistance > moveThreshold || absSpanDelta >= minSpanThreshold) {
                TwoFingerGesture.ZOOM_PAN
            } else {
                TwoFingerGesture.UNDECIDED
            }
        }

        // Jika kedua jari digeser jauh secara sejajar dengan perubahan jarak kecil (wobble),
        // prioritaskan scroll daripada cubit zoom agar tidak salah deteksi saat jari rapat.
        val panDominatesOverWobble = absSpanDelta > 0f &&
            panDistance > moveThreshold &&
            panDistance >= absSpanDelta * config.panDominanceOverSpanRatio

        val hasScalePinch = scaleDiff >= config.scaleThreshold && !panDominatesOverWobble
        val hasSpanPinch = absSpanDelta >= minSpanThreshold && absSpanDelta >= panDistance * 0.9f

        if (hasScalePinch || hasSpanPinch) {
            return TwoFingerGesture.ZOOM_PAN
        }

        if (panDistance > moveThreshold) {
            if (absPanY >= absPanX * config.axisDominanceRatio) {
                return TwoFingerGesture.SCROLL_VERTICAL
            }
            if (absPanX >= absPanY * config.axisDominanceRatio) {
                return TwoFingerGesture.SCROLL_HORIZONTAL
            }
            // Arah diagonal: saat tampilan sedang zoom izinkan geser tampilan;
            // saat tidak zoom tunggu sedikit lebih jauh lalu pilih sumbu scroll dominan.
            if (isZoomed) {
                return TwoFingerGesture.ZOOM_PAN
            }
            if (panDistance >= moveThreshold * config.diagonalScrollFallbackMultiplier) {
                return if (absPanY >= absPanX) {
                    TwoFingerGesture.SCROLL_VERTICAL
                } else {
                    TwoFingerGesture.SCROLL_HORIZONTAL
                }
            }
        }

        return TwoFingerGesture.UNDECIDED
    }

    fun classifyOnRelease(
        decidedGesture: TwoFingerGesture,
        durationMs: Long,
        cumulativeZoom: Float,
        cumulativePanX: Float,
        cumulativePanY: Float,
        touchSlopPx: Float,
        spanDeltaPx: Float = 0f,
        maxPointerCount: Int = 2,
        panOnlyMode: Boolean = false,
        config: TwoFingerGestureConfig = TwoFingerGestureConfig()
    ): TwoFingerReleaseAction {
        if (panOnlyMode || maxPointerCount != 2 || decidedGesture != TwoFingerGesture.UNDECIDED) {
            return TwoFingerReleaseAction.NONE
        }
        if (durationMs < 0L || durationMs > config.tapTimeoutMs) {
            return TwoFingerReleaseAction.NONE
        }
        if (!cumulativeZoom.isFinite() || !cumulativePanX.isFinite() || !cumulativePanY.isFinite() || !spanDeltaPx.isFinite()) {
            return TwoFingerReleaseAction.NONE
        }

        val safeTouchSlop = if (touchSlopPx.isFinite() && touchSlopPx > 0f) touchSlopPx else config.minMoveThresholdPx
        val moveThreshold = maxOf(safeTouchSlop, config.minMoveThresholdPx)
        val minSpanThreshold = maxOf(safeTouchSlop * 1.25f, config.minSpanDeltaPx)

        val scaleDiff = abs(cumulativeZoom - 1f)
        val panDistance = hypot(cumulativePanX, cumulativePanY)
        val absSpanDelta = abs(spanDeltaPx)

        return if (scaleDiff < config.scaleThreshold && panDistance <= moveThreshold && absSpanDelta < minSpanThreshold) {
            TwoFingerReleaseAction.RIGHT_CLICK
        } else {
            TwoFingerReleaseAction.NONE
        }
    }

    /**
     * Jeda singkat untuk mencegah jari pertama langsung memicu drag/scroll/gerak mouse
     * sesaat sebelum jari kedua menyentuh layar pada gestur multi-touch.
     */
    fun shouldDelaySingleFingerStart(
        elapsedSinceFirstDownMs: Long,
        movedDistancePx: Float,
        touchSlopPx: Float,
        config: TwoFingerGestureConfig = TwoFingerGestureConfig()
    ): Boolean {
        if (elapsedSinceFirstDownMs < 0L || elapsedSinceFirstDownMs >= config.singleFingerGraceWindowMs) {
            return false
        }
        if (!movedDistancePx.isFinite()) return false
        val safeTouchSlop = if (touchSlopPx.isFinite() && touchSlopPx > 0f) touchSlopPx else config.minMoveThresholdPx
        val fastSwipeThreshold = maxOf(safeTouchSlop, config.minMoveThresholdPx) * 2.5f
        return movedDistancePx < fastSwipeThreshold
    }
}
