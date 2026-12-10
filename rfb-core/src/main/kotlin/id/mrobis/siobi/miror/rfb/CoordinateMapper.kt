package id.mrobis.siobi.miror.rfb

import kotlin.math.floor

/**
 * Cara gambar desktop menyesuaikan viewport HP/tablet.
 * - [FIT]: perbandingan asli dipertahankan; mungkin ada hitam di sisi (letterbox/pillarbox).
 * - [FILL]: gambar ditarik dinamis memenuhi seluruh layar; satu desktop tetap utuh
 *   tanpa hitam di sisi, tetapi perbandingan gambar mengikuti layar perangkat.
 */
enum class ViewportFitMode {
    FIT,
    FILL
}

data class FramebufferPoint(
    val x: Int,
    val y: Int
)

data class ViewportLayout(
    val baseWidth: Float,
    val baseHeight: Float,
    val scaledWidth: Float,
    val scaledHeight: Float,
    val left: Float,
    val top: Float,
    val scale: Float,
    val panX: Float,
    val panY: Float
) {
    val right: Float get() = left + scaledWidth
    val bottom: Float get() = top + scaledHeight
}

/**
 * Memetakan koordinat sentuh pada viewport (tablet landscape/portrait, dengan
 * fit-center letterbox atau fill dinamis memenuhi layar, pinch-zoom, dan pan)
 * ke koordinat piksel framebuffer VNC.
 */
object CoordinateMapper {

    const val MIN_SCALE = 1.0f
    const val MAX_SCALE = 5.0f

    fun computeLayout(
        viewWidth: Float,
        viewHeight: Float,
        fbWidth: Int,
        fbHeight: Int,
        scale: Float = 1.0f,
        panX: Float = 0f,
        panY: Float = 0f,
        fitMode: ViewportFitMode = ViewportFitMode.FIT
    ): ViewportLayout {
        if (viewWidth <= 0f || viewHeight <= 0f || fbWidth <= 0 || fbHeight <= 0) {
            return ViewportLayout(0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, 0f)
        }

        val clampedScale = scale.coerceIn(MIN_SCALE, MAX_SCALE)
        val fbAspect = fbWidth.toFloat() / fbHeight.toFloat()
        val viewAspect = viewWidth / viewHeight

        val baseWidth: Float
        val baseHeight: Float
        if (fitMode == ViewportFitMode.FILL) {
            // Dinamis penuh: desktop utuh ditarik memenuhi layar perangkat,
            // tanpa letterbox/pillarbox, apa pun perbandingan layarnya.
            baseWidth = viewWidth
            baseHeight = viewHeight
        } else if (viewAspect > fbAspect) {
            // Viewport lebih lebar dari framebuffer (pillarbox kiri/kanan)
            baseHeight = viewHeight
            baseWidth = viewHeight * fbAspect
        } else {
            // Viewport lebih tinggi dari framebuffer (letterbox atas/bawah)
            baseWidth = viewWidth
            baseHeight = viewWidth / fbAspect
        }

        val scaledWidth = baseWidth * clampedScale
        val scaledHeight = baseHeight * clampedScale

        val (clampedPanX, clampedPanY) = clampPan(
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            scaledWidth = scaledWidth,
            scaledHeight = scaledHeight,
            panX = panX,
            panY = panY
        )

        val left = (viewWidth - scaledWidth) / 2f + clampedPanX
        val top = (viewHeight - scaledHeight) / 2f + clampedPanY

        return ViewportLayout(
            baseWidth = baseWidth,
            baseHeight = baseHeight,
            scaledWidth = scaledWidth,
            scaledHeight = scaledHeight,
            left = left,
            top = top,
            scale = clampedScale,
            panX = clampedPanX,
            panY = clampedPanY
        )
    }

    fun clampPan(
        viewWidth: Float,
        viewHeight: Float,
        scaledWidth: Float,
        scaledHeight: Float,
        panX: Float,
        panY: Float
    ): Pair<Float, Float> {
        val maxPanX = ((scaledWidth - viewWidth) / 2f).coerceAtLeast(0f)
        val maxPanY = ((scaledHeight - viewHeight) / 2f).coerceAtLeast(0f)
        return Pair(
            panX.coerceIn(-maxPanX, maxPanX),
            panY.coerceIn(-maxPanY, maxPanY)
        )
    }

    /**
     * Mengonversi posisi sentuh di viewport ke koordinat piksel framebuffer [0..fbWidth-1, 0..fbHeight-1].
     * Mengembalikan null jika dimensi viewport atau framebuffer tidak valid.
     */
    fun touchToFramebuffer(
        touchX: Float,
        touchY: Float,
        viewWidth: Float,
        viewHeight: Float,
        fbWidth: Int,
        fbHeight: Int,
        scale: Float = 1.0f,
        panX: Float = 0f,
        panY: Float = 0f,
        fitMode: ViewportFitMode = ViewportFitMode.FIT
    ): FramebufferPoint? {
        if (viewWidth <= 0f || viewHeight <= 0f || fbWidth <= 0 || fbHeight <= 0) {
            return null
        }
        val layout = computeLayout(viewWidth, viewHeight, fbWidth, fbHeight, scale, panX, panY, fitMode)
        if (layout.scaledWidth <= 0f || layout.scaledHeight <= 0f) return null

        val normX = (touchX - layout.left) / layout.scaledWidth
        val normY = (touchY - layout.top) / layout.scaledHeight

        val fbX = floor(normX * fbWidth).toInt().coerceIn(0, fbWidth - 1)
        val fbY = floor(normY * fbHeight).toInt().coerceIn(0, fbHeight - 1)
        return FramebufferPoint(fbX, fbY)
    }

    fun isTouchInsideFramebuffer(
        touchX: Float,
        touchY: Float,
        layout: ViewportLayout
    ): Boolean {
        return touchX in layout.left..layout.right && touchY in layout.top..layout.bottom
    }

    /**
     * Menerapkan perubahan zoom dan pan secara inkremental pada skala/pan saat ini dengan
     * mempertahankan posisi titik fokus [focalX],[focalY] di bawah jari, lalu melakukan clamping.
     * Tidak pernah melompat kembali ke skala 1.0 saat zoom bertahap dilakukan berulang kali.
     */
    fun applyZoomAndPan(
        viewWidth: Float,
        viewHeight: Float,
        fbWidth: Int,
        fbHeight: Int,
        currentScale: Float,
        currentPanX: Float,
        currentPanY: Float,
        zoomFactor: Float,
        panDeltaX: Float = 0f,
        panDeltaY: Float = 0f,
        focalX: Float = viewWidth / 2f,
        focalY: Float = viewHeight / 2f,
        fitMode: ViewportFitMode = ViewportFitMode.FIT
    ): ViewportLayout {
        if (viewWidth <= 0f || viewHeight <= 0f || fbWidth <= 0 || fbHeight <= 0) {
            return ViewportLayout(0f, 0f, 0f, 0f, 0f, 0f, currentScale.coerceIn(MIN_SCALE, MAX_SCALE), currentPanX, currentPanY)
        }

        val oldScale = if (currentScale.isFinite()) currentScale.coerceIn(MIN_SCALE, MAX_SCALE) else MIN_SCALE
        val oldPanX = if (currentPanX.isFinite()) currentPanX else 0f
        val oldPanY = if (currentPanY.isFinite()) currentPanY else 0f
        val safeZoom = if (zoomFactor.isFinite() && zoomFactor > 0f) zoomFactor else 1f
        val safeDeltaX = if (panDeltaX.isFinite()) panDeltaX else 0f
        val safeDeltaY = if (panDeltaY.isFinite()) panDeltaY else 0f
        val safeFocalX = if (focalX.isFinite()) focalX else viewWidth / 2f
        val safeFocalY = if (focalY.isFinite()) focalY else viewHeight / 2f

        val targetScale = (oldScale * safeZoom).coerceIn(MIN_SCALE, MAX_SCALE)
        val effectiveZoom = targetScale / oldScale
        val cx = safeFocalX - viewWidth / 2f
        val cy = safeFocalY - viewHeight / 2f

        val nextPanX = oldPanX * effectiveZoom + cx * (1f - effectiveZoom) + safeDeltaX
        val nextPanY = oldPanY * effectiveZoom + cy * (1f - effectiveZoom) + safeDeltaY

        return computeLayout(
            viewWidth = viewWidth,
            viewHeight = viewHeight,
            fbWidth = fbWidth,
            fbHeight = fbHeight,
            scale = targetScale,
            panX = nextPanX,
            panY = nextPanY,
            fitMode = fitMode
        )
    }

    /**
     * Memetakan koordinat piksel framebuffer ke koordinat viewport mengikuti skala dan pan.
     * Berguna untuk menggambar overlay kursor di posisi pointer terakhir.
     */
    fun framebufferToViewport(
        fbX: Float,
        fbY: Float,
        layout: ViewportLayout,
        fbWidth: Int,
        fbHeight: Int
    ): Pair<Float, Float>? {
        if (fbWidth <= 0 || fbHeight <= 0 || layout.scaledWidth <= 0f || layout.scaledHeight <= 0f) {
            return null
        }
        val clampedX = fbX.coerceIn(0f, (fbWidth - 1).coerceAtLeast(0).toFloat())
        val clampedY = fbY.coerceIn(0f, (fbHeight - 1).coerceAtLeast(0).toFloat())
        val vx = layout.left + (clampedX / fbWidth.toFloat()) * layout.scaledWidth
        val vy = layout.top + (clampedY / fbHeight.toFloat()) * layout.scaledHeight
        return Pair(vx, vy)
    }
}
