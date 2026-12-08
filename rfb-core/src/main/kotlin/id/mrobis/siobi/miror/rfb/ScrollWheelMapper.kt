package id.mrobis.siobi.miror.rfb

/**
 * Arah gulir roda mouse pada protokol RFB (RFC 6143 Section 7.5.5 dan konvensi X11/VNC).
 * - Bit 3 (nilai 8)  = scroll ke atas
 * - Bit 4 (nilai 16) = scroll ke bawah
 * - Bit 5 (nilai 32) = scroll ke kiri
 * - Bit 6 (nilai 64) = scroll ke kanan
 */
enum class ScrollDirection(val buttonMask: Int) {
    UP(RfbPointerButton.SCROLL_UP),
    DOWN(RfbPointerButton.SCROLL_DOWN),
    LEFT(RfbPointerButton.SCROLL_LEFT),
    RIGHT(RfbPointerButton.SCROLL_RIGHT)
}

data class ScrollStepResult(
    val events: List<ScrollDirection>,
    val remainingAccumulatorPx: Float
)

/**
 * Pemetaan murni jarak seret layar sentuh (dalam piksel) menjadi daftar takik scroll wheel RFB
 * dengan arah alami layar sentuh / touchpad:
 * - Vertikal:
 *   - Jari digeser ke atas (deltaYPx < 0) -> konten naik -> scroll ke bawah (bit 4 / nilai 16)
 *   - Jari digeser ke bawah (deltaYPx > 0) -> konten turun -> scroll ke atas (bit 3 / nilai 8)
 * - Horizontal:
 *   - Jari digeser ke kiri (deltaXPx < 0) -> konten geser ke kiri -> scroll ke kanan (bit 6 / nilai 64)
 *   - Jari digeser ke kanan (deltaXPx > 0) -> konten geser ke kanan -> scroll ke kiri (bit 5 / nilai 32)
 */
object ScrollWheelMapper {
    const val DEFAULT_THRESHOLD_PX = 48f

    fun accumulate(
        currentAccumulatorPx: Float,
        deltaYPx: Float,
        thresholdPx: Float = DEFAULT_THRESHOLD_PX
    ): ScrollStepResult {
        return accumulateAxis(
            currentAccumulatorPx = currentAccumulatorPx,
            deltaPx = deltaYPx,
            negativeDirection = ScrollDirection.DOWN,
            positiveDirection = ScrollDirection.UP,
            thresholdPx = thresholdPx
        )
    }

    fun accumulateHorizontal(
        currentAccumulatorPx: Float,
        deltaXPx: Float,
        thresholdPx: Float = DEFAULT_THRESHOLD_PX
    ): ScrollStepResult {
        return accumulateAxis(
            currentAccumulatorPx = currentAccumulatorPx,
            deltaPx = deltaXPx,
            negativeDirection = ScrollDirection.RIGHT,
            positiveDirection = ScrollDirection.LEFT,
            thresholdPx = thresholdPx
        )
    }

    private fun accumulateAxis(
        currentAccumulatorPx: Float,
        deltaPx: Float,
        negativeDirection: ScrollDirection,
        positiveDirection: ScrollDirection,
        thresholdPx: Float
    ): ScrollStepResult {
        require(thresholdPx > 0f) { "Ambang scroll harus lebih besar dari 0." }
        if (!deltaPx.isFinite() || !currentAccumulatorPx.isFinite()) {
            return ScrollStepResult(events = emptyList(), remainingAccumulatorPx = 0f)
        }

        var acc = currentAccumulatorPx + deltaPx
        val events = mutableListOf<ScrollDirection>()

        while (acc <= -thresholdPx) {
            events.add(negativeDirection)
            acc += thresholdPx
        }
        while (acc >= thresholdPx) {
            events.add(positiveDirection)
            acc -= thresholdPx
        }

        return ScrollStepResult(
            events = events,
            remainingAccumulatorPx = acc
        )
    }
}
