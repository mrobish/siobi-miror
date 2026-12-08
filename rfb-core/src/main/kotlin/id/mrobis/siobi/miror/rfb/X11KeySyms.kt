package id.mrobis.siobi.miror.rfb

/**
 * Konstanta X11 keysym standar untuk pesan RFB KeyEvent (RFC 6143 Section 7.5.4).
 */
object X11KeySyms {
    const val BACKSPACE = 0xFF08
    const val TAB = 0xFF09
    const val RETURN = 0xFF0D
    const val ESCAPE = 0xFF1B
    const val DELETE = 0xFFFF

    const val HOME = 0xFF50
    const val LEFT = 0xFF51
    const val UP = 0xFF52
    const val RIGHT = 0xFF53
    const val DOWN = 0xFF54
    const val PAGE_UP = 0xFF55
    const val PAGE_DOWN = 0xFF56
    const val END = 0xFF57

    const val SHIFT_L = 0xFFE1
    const val CONTROL_L = 0xFFE3
    const val ALT_L = 0xFFE9
    const val SUPER_L = 0xFFEB

    const val F1 = 0xFFBE
    const val F2 = 0xFFBF
    const val F3 = 0xFFC0
    const val F4 = 0xFFC1
    const val F5 = 0xFFC2
    const val F6 = 0xFFC3
    const val F7 = 0xFFC4
    const val F8 = 0xFFC5
    const val F9 = 0xFFC6
    const val F10 = 0xFFC7
    const val F11 = 0xFFC8
    const val F12 = 0xFFC9

    fun fromChar(ch: Char): Int? {
        return when (ch) {
            '\n', '\r' -> RETURN
            '\t' -> TAB
            '\b' -> BACKSPACE
            else -> {
                val code = ch.code
                when {
                    code in 0x0020..0x007E -> code
                    code in 0x00A0..0x00FF -> code
                    code >= 0x0100 -> 0x01000000 or code
                    else -> null
                }
            }
        }
    }
}

object RfbPointerButton {
    const val NONE = 0
    const val LEFT = 1 shl 0
    const val MIDDLE = 1 shl 1
    const val RIGHT = 1 shl 2
    const val SCROLL_UP = 1 shl 3
    const val SCROLL_DOWN = 1 shl 4
    const val SCROLL_LEFT = 1 shl 5
    const val SCROLL_RIGHT = 1 shl 6
}
