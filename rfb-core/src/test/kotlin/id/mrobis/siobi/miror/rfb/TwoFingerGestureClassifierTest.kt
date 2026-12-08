package id.mrobis.siobi.miror.rfb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TwoFingerGestureClassifierTest {

    private val slop = 18f

    @Test
    fun quickTwoFingerTapProducesRightClickOnRelease() {
        val ongoing = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 1.02f,
            cumulativePanX = 4f,
            cumulativePanY = -5f,
            touchSlopPx = slop,
            spanDeltaPx = 4f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerGesture.UNDECIDED, ongoing)

        val release = TwoFingerGestureClassifier.classifyOnRelease(
            decidedGesture = ongoing,
            durationMs = 120L,
            cumulativeZoom = 1.02f,
            cumulativePanX = 4f,
            cumulativePanY = -5f,
            touchSlopPx = slop,
            spanDeltaPx = 4f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerReleaseAction.RIGHT_CLICK, release)
    }

    @Test
    fun slowTwoFingerHoldDoesNotTriggerRightClick() {
        val release = TwoFingerGestureClassifier.classifyOnRelease(
            decidedGesture = TwoFingerGesture.UNDECIDED,
            durationMs = 450L,
            cumulativeZoom = 1.0f,
            cumulativePanX = 2f,
            cumulativePanY = 2f,
            touchSlopPx = slop,
            spanDeltaPx = 1f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerReleaseAction.NONE, release)
    }

    @Test
    fun threeFingersNeverTriggerGestureOrRightClick() {
        val ongoing = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 1.3f,
            cumulativePanX = 0f,
            cumulativePanY = -80f,
            touchSlopPx = slop,
            spanDeltaPx = 50f,
            maxPointerCount = 3
        )
        assertEquals(TwoFingerGesture.UNDECIDED, ongoing)

        val release = TwoFingerGestureClassifier.classifyOnRelease(
            decidedGesture = TwoFingerGesture.UNDECIDED,
            durationMs = 90L,
            cumulativeZoom = 1.0f,
            cumulativePanX = 0f,
            cumulativePanY = 0f,
            touchSlopPx = slop,
            spanDeltaPx = 0f,
            maxPointerCount = 3
        )
        assertEquals(TwoFingerReleaseAction.NONE, release)
    }

    @Test
    fun parallelVerticalSwipeClassifiesAsVerticalScroll() {
        val gesture = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 1.02f,
            cumulativePanX = 6f,
            cumulativePanY = -36f,
            touchSlopPx = slop,
            spanDeltaPx = 4f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerGesture.SCROLL_VERTICAL, gesture)

        val release = TwoFingerGestureClassifier.classifyOnRelease(
            decidedGesture = gesture,
            durationMs = 180L,
            cumulativeZoom = 1.02f,
            cumulativePanX = 6f,
            cumulativePanY = -36f,
            touchSlopPx = slop,
            spanDeltaPx = 4f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerReleaseAction.NONE, release)
    }

    @Test
    fun parallelHorizontalSwipeClassifiesAsHorizontalScroll() {
        val gesture = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 0.99f,
            cumulativePanX = 42f,
            cumulativePanY = 8f,
            touchSlopPx = slop,
            spanDeltaPx = 3f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerGesture.SCROLL_HORIZONTAL, gesture)
    }

    @Test
    fun parallelSwipeWithCloseFingersAndSmallWobblePrefersScrollOverZoom() {
        // Jari rapat (mis. jarak awal 80px) bergeser paralel 34px ke atas dengan sedikit goyang 7px (scale 1.0875)
        val gesture = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 1.0875f,
            cumulativePanX = 4f,
            cumulativePanY = -34f,
            touchSlopPx = slop,
            spanDeltaPx = 7f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerGesture.SCROLL_VERTICAL, gesture)
    }

    @Test
    fun pinchInOrOutClassifiesAsZoomPan() {
        val zoomIn = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 1.30f,
            cumulativePanX = 4f,
            cumulativePanY = 3f,
            touchSlopPx = slop,
            spanDeltaPx = 80f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerGesture.ZOOM_PAN, zoomIn)

        val zoomOut = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 0.75f,
            cumulativePanX = -3f,
            cumulativePanY = 2f,
            touchSlopPx = slop,
            spanDeltaPx = 70f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerGesture.ZOOM_PAN, zoomOut)
    }

    @Test
    fun wideSpanOneFingerAnchoredPinchStillDetectsZoomPan() {
        // Jarak awal lebar 600px, ibu jari diam, telunjuk bergerak 44px -> centroid geser 22px, scale 1.073 (< 1.08)
        val gesture = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 1.12f,
            cumulativePanX = 22f,
            cumulativePanY = 0f,
            touchSlopPx = slop,
            spanDeltaPx = 72f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerGesture.ZOOM_PAN, gesture)
    }

    @Test
    fun parallelSwipeWithModerateWobbleStillScrollsNotZoom() {
        // Geser sejajar 60px dengan goyang jarak jari 30px (scale 1.12):
        // dulu salah baca jadi zoom, sekarang harus scroll.
        val gesture = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 1.12f,
            cumulativePanX = 6f,
            cumulativePanY = -60f,
            touchSlopPx = slop,
            spanDeltaPx = 30f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerGesture.SCROLL_VERTICAL, gesture)
    }

    @Test
    fun scrollOnlyModeNeverZooms() {
        val gesture = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 1.45f,
            cumulativePanX = 5f,
            cumulativePanY = -55f,
            touchSlopPx = slop,
            spanDeltaPx = 110f,
            maxPointerCount = 2,
            scrollOnlyMode = true
        )
        assertEquals(TwoFingerGesture.SCROLL_VERTICAL, gesture)
    }

    @Test
    fun decidedGestureRemainsStickyUntilRelease() {
        val stayedScroll = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.SCROLL_VERTICAL,
            cumulativeZoom = 1.35f,
            cumulativePanX = 80f,
            cumulativePanY = -50f,
            touchSlopPx = slop,
            spanDeltaPx = 60f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerGesture.SCROLL_VERTICAL, stayedScroll)

        val stayedZoom = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.ZOOM_PAN,
            cumulativeZoom = 1.0f,
            cumulativePanX = 0f,
            cumulativePanY = -100f,
            touchSlopPx = slop,
            spanDeltaPx = 0f,
            maxPointerCount = 2
        )
        assertEquals(TwoFingerGesture.ZOOM_PAN, stayedZoom)
    }

    @Test
    fun panOnlyModeRoutesMovementToZoomPanAndSuppressesRightClick() {
        val move = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 1.0f,
            cumulativePanX = 0f,
            cumulativePanY = -30f,
            touchSlopPx = slop,
            spanDeltaPx = 0f,
            maxPointerCount = 2,
            panOnlyMode = true,
            isZoomed = true
        )
        assertEquals(TwoFingerGesture.ZOOM_PAN, move)

        val tap = TwoFingerGestureClassifier.classifyOnRelease(
            decidedGesture = TwoFingerGesture.UNDECIDED,
            durationMs = 100L,
            cumulativeZoom = 1.0f,
            cumulativePanX = 0f,
            cumulativePanY = 0f,
            touchSlopPx = slop,
            maxPointerCount = 2,
            panOnlyMode = true
        )
        assertEquals(TwoFingerReleaseAction.NONE, tap)
    }

    @Test
    fun diagonalParallelDragPansWhenZoomedAndScrollsWhenUnzoomedAfterFallback() {
        val zoomedDiag = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 1.01f,
            cumulativePanX = 22f,
            cumulativePanY = 20f,
            touchSlopPx = slop,
            spanDeltaPx = 2f,
            maxPointerCount = 2,
            isZoomed = true
        )
        assertEquals(TwoFingerGesture.ZOOM_PAN, zoomedDiag)

        // Saat tidak zoom, diagonal pendek masih menunggu arah jelas
        val unzoomedShortDiag = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 1.01f,
            cumulativePanX = 16f,
            cumulativePanY = 15f,
            touchSlopPx = slop,
            spanDeltaPx = 2f,
            maxPointerCount = 2,
            isZoomed = false
        )
        assertEquals(TwoFingerGesture.UNDECIDED, unzoomedShortDiag)

        // Setelah melewati jarak fallback diagonal, pilih sumbu dominan
        val unzoomedLongDiag = TwoFingerGestureClassifier.classifyOngoing(
            currentGesture = TwoFingerGesture.UNDECIDED,
            cumulativeZoom = 1.01f,
            cumulativePanX = 24f,
            cumulativePanY = 28f,
            touchSlopPx = slop,
            spanDeltaPx = 2f,
            maxPointerCount = 2,
            isZoomed = false
        )
        assertEquals(TwoFingerGesture.SCROLL_VERTICAL, unzoomedLongDiag)
    }

    @Test
    fun singleFingerGraceWindowPreventsAccidentalDragBeforeSecondFingerLands() {
        // Jari pertama baru 30ms dan hanya geser 22px -> tahan dulu agar jari kedua sempat menyentuh
        assertTrue(
            TwoFingerGestureClassifier.shouldDelaySingleFingerStart(
                elapsedSinceFirstDownMs = 30L,
                movedDistancePx = 22f,
                touchSlopPx = slop
            )
        )
        // Setelah 65ms berlalu -> langsung izinkan aksi 1 jari
        assertFalse(
            TwoFingerGestureClassifier.shouldDelaySingleFingerStart(
                elapsedSinceFirstDownMs = 70L,
                movedDistancePx = 22f,
                touchSlopPx = slop
            )
        )
        // Geser cepat jarak jauh tetap langsung diizinkan walau masih < 65ms
        assertFalse(
            TwoFingerGestureClassifier.shouldDelaySingleFingerStart(
                elapsedSinceFirstDownMs = 20L,
                movedDistancePx = 50f,
                touchSlopPx = slop
            )
        )
    }
}
