package id.mrobis.siobi.miror.rfb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ScrollWheelMapperTest {

    @Test
    fun draggingFingerUpEmitsScrollDownBit4NaturalDirection() {
        // Jari digeser ke atas (deltaY negatif) -> konten naik -> scroll ke bawah (bit 4 = 16)
        val step = ScrollWheelMapper.accumulate(
            currentAccumulatorPx = 0f,
            deltaYPx = -48f,
            thresholdPx = 48f
        )
        assertEquals(listOf(ScrollDirection.DOWN), step.events)
        assertEquals(16, step.events.first().buttonMask)
        assertEquals(0f, step.remainingAccumulatorPx, 0.001f)
    }

    @Test
    fun draggingFingerDownEmitsScrollUpBit3NaturalDirection() {
        // Jari digeser ke bawah (deltaY positif) -> konten turun -> scroll ke atas (bit 3 = 8)
        val step = ScrollWheelMapper.accumulate(
            currentAccumulatorPx = 0f,
            deltaYPx = 48f,
            thresholdPx = 48f
        )
        assertEquals(listOf(ScrollDirection.UP), step.events)
        assertEquals(8, step.events.first().buttonMask)
        assertEquals(0f, step.remainingAccumulatorPx, 0.001f)
    }

    @Test
    fun smallDeltasAccumulateAcrossEventsUntilThreshold() {
        var acc = 0f

        val s1 = ScrollWheelMapper.accumulate(acc, -20f, 48f)
        assertTrue(s1.events.isEmpty())
        acc = s1.remainingAccumulatorPx
        assertEquals(-20f, acc, 0.001f)

        val s2 = ScrollWheelMapper.accumulate(acc, -20f, 48f)
        assertTrue(s2.events.isEmpty())
        acc = s2.remainingAccumulatorPx
        assertEquals(-40f, acc, 0.001f)

        val s3 = ScrollWheelMapper.accumulate(acc, -15f, 48f)
        assertEquals(listOf(ScrollDirection.DOWN), s3.events)
        assertEquals(-7f, s3.remainingAccumulatorPx, 0.001f)
    }

    @Test
    fun longDragEmitsMultipleNotchesAndPreservesRemainder() {
        val upSwipe = ScrollWheelMapper.accumulate(0f, -150f, 48f)
        assertEquals(
            listOf(ScrollDirection.DOWN, ScrollDirection.DOWN, ScrollDirection.DOWN),
            upSwipe.events
        )
        assertEquals(-6f, upSwipe.remainingAccumulatorPx, 0.001f)

        // Balik arah dengan seret jauh ke bawah (+110px dari sisa -6px => +104px => 2 takik UP, sisa +8px)
        val downSwipe = ScrollWheelMapper.accumulate(upSwipe.remainingAccumulatorPx, 110f, 48f)
        assertEquals(listOf(ScrollDirection.UP, ScrollDirection.UP), downSwipe.events)
        assertEquals(8f, downSwipe.remainingAccumulatorPx, 0.001f)
    }

    @Test
    fun rejectsNonPositiveThreshold() {
        try {
            ScrollWheelMapper.accumulate(0f, 50f, thresholdPx = 0f)
            fail("Harus menolak threshold <= 0")
        } catch (_: IllegalArgumentException) {
            // diharapkan
        }
        try {
            ScrollWheelMapper.accumulateHorizontal(0f, 50f, thresholdPx = -1f)
            fail("Harus menolak threshold horizontal <= 0")
        } catch (_: IllegalArgumentException) {
            // diharapkan
        }
    }

    @Test
    fun horizontalDraggingEmitsScrollLeftBit5AndScrollRightBit6NaturalDirection() {
        // Jari digeser ke kiri (deltaX negatif) -> konten ke kiri -> scroll ke kanan (bit 6 = 64)
        val swipeLeft = ScrollWheelMapper.accumulateHorizontal(0f, -52f, thresholdPx = 48f)
        assertEquals(listOf(ScrollDirection.RIGHT), swipeLeft.events)
        assertEquals(64, swipeLeft.events.first().buttonMask)
        assertEquals(-4f, swipeLeft.remainingAccumulatorPx, 0.001f)

        // Jari digeser ke kanan (deltaX positif) -> konten ke kanan -> scroll ke kiri (bit 5 = 32)
        val swipeRight = ScrollWheelMapper.accumulateHorizontal(0f, 100f, thresholdPx = 48f)
        assertEquals(listOf(ScrollDirection.LEFT, ScrollDirection.LEFT), swipeRight.events)
        assertEquals(32, swipeRight.events.first().buttonMask)
        assertEquals(4f, swipeRight.remainingAccumulatorPx, 0.001f)
    }
}
