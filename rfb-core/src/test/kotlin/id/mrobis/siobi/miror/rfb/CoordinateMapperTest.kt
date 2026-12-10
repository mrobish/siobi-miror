package id.mrobis.siobi.miror.rfb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoordinateMapperTest {

    @Test
    fun portraitLetterboxMapsCenterAndEdgesAccurately() {
        // Tablet portrait 1000x1600, layar laptop 1920x1080 (16:9)
        // baseWidth = 1000, baseHeight = 562.5, top = (1600 - 562.5)/2 = 518.75
        val layout = CoordinateMapper.computeLayout(
            viewWidth = 1000f,
            viewHeight = 1600f,
            fbWidth = 1920,
            fbHeight = 1080
        )
        assertEquals(1000f, layout.baseWidth, 0.01f)
        assertEquals(562.5f, layout.baseHeight, 0.01f)
        assertEquals(0f, layout.left, 0.01f)
        assertEquals(518.75f, layout.top, 0.01f)

        // Tengah layar -> tengah framebuffer (960, 540)
        val center = CoordinateMapper.touchToFramebuffer(500f, 800f, 1000f, 1600f, 1920, 1080)!!
        assertEquals(FramebufferPoint(960, 540), center)

        // Kiri-atas gambar -> (0, 0)
        val topLeft = CoordinateMapper.touchToFramebuffer(0f, 518.75f, 1000f, 1600f, 1920, 1080)!!
        assertEquals(FramebufferPoint(0, 0), topLeft)

        // Di atas area letterbox -> ter-clamp aman ke y=0, tidak di dalam gambar
        assertFalse(CoordinateMapper.isTouchInsideFramebuffer(500f, 100f, layout))
        val clampedTop = CoordinateMapper.touchToFramebuffer(500f, 100f, 1000f, 1600f, 1920, 1080)!!
        assertEquals(0, clampedTop.y)

        // Pojok kanan-bawah -> (1919, 1079)
        val bottomRight = CoordinateMapper.touchToFramebuffer(1000f, 1600f, 1000f, 1600f, 1920, 1080)!!
        assertEquals(FramebufferPoint(1919, 1079), bottomRight)
    }

    @Test
    fun landscapePillarboxMapsAccurately() {
        // Tablet landscape 1600x900, framebuffer 800x600 (4:3)
        // baseHeight = 900, baseWidth = 1200, left = 200
        val layout = CoordinateMapper.computeLayout(1600f, 900f, 800, 600)
        assertEquals(1200f, layout.baseWidth, 0.01f)
        assertEquals(200f, layout.left, 0.01f)
        assertTrue(CoordinateMapper.isTouchInsideFramebuffer(800f, 450f, layout))
        assertFalse(CoordinateMapper.isTouchInsideFramebuffer(50f, 450f, layout))

        val pt = CoordinateMapper.touchToFramebuffer(200f + 600f, 450f, 1600f, 900f, 800, 600)!!
        assertEquals(FramebufferPoint(400, 300), pt)
    }

    @Test
    fun pinchZoomAndPanMapsCornerCorrectlyAndClampsExcessPan() {
        // Viewport 1000x500, framebuffer 1000x500 (1:1 aspect), zoom 2x -> scaled 2000x1000
        // maxPanX = (2000-1000)/2 = 500, maxPanY = (1000-500)/2 = 250
        // Pan ke +9999,+9999 harus ter-clamp ke +500,+250 sehingga left=0, top=0
        val layout = CoordinateMapper.computeLayout(
            viewWidth = 1000f,
            viewHeight = 500f,
            fbWidth = 1000,
            fbHeight = 500,
            scale = 2.0f,
            panX = 9999f,
            panY = 9999f
        )
        assertEquals(500f, layout.panX, 0.01f)
        assertEquals(250f, layout.panY, 0.01f)
        assertEquals(0f, layout.left, 0.01f)
        assertEquals(0f, layout.top, 0.01f)

        // Pada left=0, top=0, scaled=2000x1000: titik sentuh (500, 250) berada di 25% lebar & 25% tinggi -> (250, 125)
        val pt = CoordinateMapper.touchToFramebuffer(
            touchX = 500f,
            touchY = 250f,
            viewWidth = 1000f,
            viewHeight = 500f,
            fbWidth = 1000,
            fbHeight = 500,
            scale = 2.0f,
            panX = 500f,
            panY = 250f
        )!!
        assertEquals(FramebufferPoint(250, 125), pt)
    }

    @Test
    fun returnsNullForInvalidDimensions() {
        assertNull(CoordinateMapper.touchToFramebuffer(10f, 10f, 0f, 100f, 800, 600))
        assertNull(CoordinateMapper.touchToFramebuffer(10f, 10f, 100f, 100f, 0, 600))
    }

    @Test
    fun framebufferToViewportFollowsScaleAndPanForCursorOverlay() {
        val layout = CoordinateMapper.computeLayout(
            viewWidth = 1000f,
            viewHeight = 500f,
            fbWidth = 1000,
            fbHeight = 500,
            scale = 2.0f,
            panX = 500f,
            panY = 250f
        )
        // left = 0, top = 0, scaled = 2000x1000 -> fb (250, 125) harus jatuh di viewport (500, 250)
        val pos = CoordinateMapper.framebufferToViewport(250f, 125f, layout, 1000, 500)!!
        assertEquals(500f, pos.first, 0.01f)
        assertEquals(250f, pos.second, 0.01f)
    }

    @Test
    fun consecutivePinchZoomPreservesFocalPointAndDoesNotJumpBackToOne() {
        // Cubit pertama: 1x -> 2x pada titik fokus (750, 250) di viewport 1000x500
        val afterFirst = CoordinateMapper.applyZoomAndPan(
            viewWidth = 1000f,
            viewHeight = 500f,
            fbWidth = 1000,
            fbHeight = 500,
            currentScale = 1.0f,
            currentPanX = 0f,
            currentPanY = 0f,
            zoomFactor = 2.0f,
            panDeltaX = 0f,
            panDeltaY = 0f,
            focalX = 750f,
            focalY = 250f
        )
        assertEquals(2.0f, afterFirst.scale, 0.001f)
        assertEquals(-250f, afterFirst.panX, 0.01f)
        assertEquals(0f, afterFirst.panY, 0.01f)
        // Piksel framebuffer (750, 250) tetap berada tepat di bawah jari (750, 250)
        val fbUnderFinger1 = CoordinateMapper.touchToFramebuffer(
            750f, 250f, 1000f, 500f, 1000, 500, afterFirst.scale, afterFirst.panX, afterFirst.panY
        )!!
        assertEquals(FramebufferPoint(750, 250), fbUnderFinger1)

        // Cubit kedua sesudah angkat jari: 2x * 1.5x -> 3x (tidak meloncat kembali ke 1x)
        val afterSecond = CoordinateMapper.applyZoomAndPan(
            viewWidth = 1000f,
            viewHeight = 500f,
            fbWidth = 1000,
            fbHeight = 500,
            currentScale = afterFirst.scale,
            currentPanX = afterFirst.panX,
            currentPanY = afterFirst.panY,
            zoomFactor = 1.5f,
            panDeltaX = 0f,
            panDeltaY = 0f,
            focalX = 750f,
            focalY = 250f
        )
        assertEquals(3.0f, afterSecond.scale, 0.001f)
        assertEquals(-500f, afterSecond.panX, 0.01f)
        val fbUnderFinger2 = CoordinateMapper.touchToFramebuffer(
            750f, 250f, 1000f, 500f, 1000, 500, afterSecond.scale, afterSecond.panX, afterSecond.panY
        )!!
        assertEquals(FramebufferPoint(750, 250), fbUnderFinger2)

        // Geser tampilan (pure pan) saat sudah zoom 3x
        val afterPan = CoordinateMapper.applyZoomAndPan(
            viewWidth = 1000f,
            viewHeight = 500f,
            fbWidth = 1000,
            fbHeight = 500,
            currentScale = afterSecond.scale,
            currentPanX = afterSecond.panX,
            currentPanY = afterSecond.panY,
            zoomFactor = 1.0f,
            panDeltaX = 120f,
            panDeltaY = -60f,
            focalX = 500f,
            focalY = 250f
        )
        assertEquals(3.0f, afterPan.scale, 0.001f)
        assertEquals(-380f, afterPan.panX, 0.01f)
        assertEquals(-60f, afterPan.panY, 0.01f)
    }

    @Test
    fun fillModeStretchesDesktopToExactViewportWithoutLetterbox() {
        // HP sangat lebar 2048x921, desktop laptop 1280x720 (16:9).
        // FIT menyisakan pillarbox; FILL harus memenuhi viewport persis.
        val fit = CoordinateMapper.computeLayout(2048f, 921f, 1280, 720)
        assertTrue(fit.baseWidth < 2048f)
        assertTrue(fit.left > 0f)

        val fill = CoordinateMapper.computeLayout(
            viewWidth = 2048f,
            viewHeight = 921f,
            fbWidth = 1280,
            fbHeight = 720,
            fitMode = ViewportFitMode.FILL
        )
        assertEquals(2048f, fill.baseWidth, 0.01f)
        assertEquals(921f, fill.baseHeight, 0.01f)
        assertEquals(2048f, fill.scaledWidth, 0.01f)
        assertEquals(921f, fill.scaledHeight, 0.01f)
        assertEquals(0f, fill.left, 0.01f)
        assertEquals(0f, fill.top, 0.01f)
        assertEquals(2048f, fill.right, 0.01f)
        assertEquals(921f, fill.bottom, 0.01f)

        // Tablet portrait 1000x1600 juga penuh persis, tanpa letterbox.
        val portraitFill = CoordinateMapper.computeLayout(
            1000f, 1600f, 1280, 720, fitMode = ViewportFitMode.FILL
        )
        assertEquals(1000f, portraitFill.scaledWidth, 0.01f)
        assertEquals(1600f, portraitFill.scaledHeight, 0.01f)
        assertEquals(0f, portraitFill.left, 0.01f)
        assertEquals(0f, portraitFill.top, 0.01f)
    }

    @Test
    fun fillModeTouchMappingCornersAndCenterAreExact() {
        // Viewport 2048x921, desktop 1280x720, mode FILL skala 1x.
        fun map(x: Float, y: Float) = CoordinateMapper.touchToFramebuffer(
            touchX = x,
            touchY = y,
            viewWidth = 2048f,
            viewHeight = 921f,
            fbWidth = 1280,
            fbHeight = 720,
            fitMode = ViewportFitMode.FILL
        )!!

        assertEquals(FramebufferPoint(0, 0), map(0f, 0f))
        assertEquals(FramebufferPoint(640, 360), map(1024f, 460.5f))
        assertEquals(FramebufferPoint(1279, 719), map(2048f, 921f))
        // Seperempat lebar & tinggi -> seperempat desktop.
        assertEquals(FramebufferPoint(320, 180), map(512f, 230.25f))
    }

    @Test
    fun fillModeZoomAndPanStillWorkAndClamp() {
        // Zoom 2x di tengah viewport FILL 2048x921: scaled 4096x1842,
        // maxPanX = 1024, maxPanY = 460.5.
        val zoomed = CoordinateMapper.applyZoomAndPan(
            viewWidth = 2048f,
            viewHeight = 921f,
            fbWidth = 1280,
            fbHeight = 720,
            currentScale = 1.0f,
            currentPanX = 0f,
            currentPanY = 0f,
            zoomFactor = 2.0f,
            focalX = 1024f,
            focalY = 460.5f,
            fitMode = ViewportFitMode.FILL
        )
        assertEquals(2.0f, zoomed.scale, 0.001f)
        assertEquals(4096f, zoomed.scaledWidth, 0.01f)
        assertEquals(1842f, zoomed.scaledHeight, 0.01f)
        assertEquals(0f, zoomed.panX, 0.01f)
        assertEquals(0f, zoomed.panY, 0.01f)

        // Titik tengah desktop tetap di tengah layar sesudah zoom.
        val center = CoordinateMapper.touchToFramebuffer(
            1024f, 460.5f, 2048f, 921f, 1280, 720,
            zoomed.scale, zoomed.panX, zoomed.panY, ViewportFitMode.FILL
        )!!
        assertEquals(FramebufferPoint(640, 360), center)

        // Pan berlebihan ter-clamp ke batas FILL.
        val clamped = CoordinateMapper.computeLayout(
            viewWidth = 2048f,
            viewHeight = 921f,
            fbWidth = 1280,
            fbHeight = 720,
            scale = 2.0f,
            panX = 99999f,
            panY = -99999f,
            fitMode = ViewportFitMode.FILL
        )
        assertEquals(1024f, clamped.panX, 0.01f)
        assertEquals(-460.5f, clamped.panY, 0.01f)
        assertEquals(0f, clamped.left, 0.01f)
        assertEquals(-921f, clamped.top, 0.01f)
    }
}
