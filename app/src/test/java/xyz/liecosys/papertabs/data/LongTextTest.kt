package xyz.liecosys.papertabs.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LongTextTest {
    @Test
    fun shortTextStaysWhole() = assertEquals(listOf("one\ntwo"), LongText.split("one\ntwo", 7))

    @Test
    fun splitsAtTheLastLineBreak() =
        assertEquals(listOf("aaa\nbbb", "ccc ddd"), LongText.split("aaa\nbbb\nccc ddd", 9))

    @Test
    fun splitsAfterASpaceAndKeepsEveryCharacter() {
        val text = "word ".repeat(100)
        val parts = LongText.split(text, 33)
        assertTrue(parts.all { it.length <= 33 })
        assertTrue(parts.dropLast(1).all { it.endsWith(' ') })
        assertEquals(text, parts.joinToString(""))
    }

    @Test
    fun neverSplitsInsideAnEmoji() {
        val emojis = listOf("👨‍👩‍👧‍👦", "👍🏽", "🇵🇰", "❤️", "😀", "é")
        for (emoji in emojis) for (max in 20..34) {
            val text = emoji.repeat(40)
            val parts = LongText.split(text, max)
            assertEquals(text, parts.joinToString(""))
            assertTrue("$emoji at $max: $parts", parts.all { it.length <= max && it.replace(emoji, "").isEmpty() })
        }
    }

    @Test
    fun plainLongWordIsCutAtTheLimit() =
        assertEquals(listOf(100_000, 100_000, 50_000), LongText.split("x".repeat(250_000)).map { it.length })
}
