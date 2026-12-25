package xyz.liecosys.papertabs.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TextLimitsTest {
    @Test
    fun removesOnlyWhatNobodyTyped() {
        assertEquals("abcdefghi", cleanText("abc\u202Edef\u202A\u202B\u202C\u202D\u2066\u2067\u2068\u2069ghi"))
        assertEquals("a\nb\tc\ndefgh", cleanText("a\nb\tc\rd\u0000e\u0007f\u007Fg\u0085h"))
        assertEquals("# Title\nnext\nlast", cleanText("\uFEFF# Title\r\nnext\u2028last"))
        assertEquals("abc", cleanText("a\u200Bb\u2060c\uFFF9\uD83D"))
        assertEquals("x", cleanText("x\uDB40\uDC61"))
    }

    @Test
    fun keepsLanguagesEmojiAndFlags() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        val scotland = "\uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC73\uDB40\uDC63\uDB40\uDC74\uDB40\uDC7F"
        listOf("\u0645\u06CC\u200C\u062E\u0648\u0627\u0647\u0645 \u061C\u200E\u200F", family, scotland).forEach {
            assertEquals(it, cleanText(it))
        }
    }

    @Test
    fun neverCutsAnEmojiInHalf() {
        assertEquals("a", "a\uD83D\uDE00".cutTo(2))
        assertEquals("a\uD83D\uDE00", "a\uD83D\uDE00b".cutTo(3))
        assertEquals("one two", cleanLine("one\ntwo three", 7))
    }
}
