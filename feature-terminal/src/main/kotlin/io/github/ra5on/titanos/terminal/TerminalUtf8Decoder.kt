package io.github.ra5on.titanos.terminal

/** Keeps an incomplete UTF-8 code point between input chunks. */
internal class TerminalUtf8Decoder(private val codepoint: (Int) -> Unit) {
    private var utfNeed = 0
    private var utfCode = 0
    private var utfMin = 0

    fun accept(b: Int) {
        if (utfNeed > 0) {
            if (b and 0xC0 == 0x80) {
                utfCode = (utfCode shl 6) or (b and 0x3F)
                utfNeed--
                if (utfNeed == 0) codepoint(if (utfCode < utfMin || utfCode in 0xD800..0xDFFF || utfCode > 0x10FFFF) 0xFFFD else utfCode)
                return
            }
            utfNeed = 0
            codepoint(0xFFFD)
        }
        when {
            b < 0x80 -> codepoint(b)
            b and 0xE0 == 0xC0 -> { utfNeed = 1; utfCode = b and 0x1F; utfMin = 0x80 }
            b and 0xF0 == 0xE0 -> { utfNeed = 2; utfCode = b and 0x0F; utfMin = 0x800 }
            b and 0xF8 == 0xF0 -> { utfNeed = 3; utfCode = b and 0x07; utfMin = 0x10000 }
            else -> codepoint(0xFFFD)
        }
    }
}
