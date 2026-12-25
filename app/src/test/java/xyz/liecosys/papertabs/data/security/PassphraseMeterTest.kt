package xyz.liecosys.papertabs.data.security

import xyz.liecosys.papertabs.R
import java.io.File
import java.security.SecureRandom
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PassphraseMeterTest {
    private fun read(name: String) = File("src/main/assets/passphrases/$name").readLines()
    private val meter = PassphraseMeter(read("common.txt"), read("words.txt"))

    @Test
    fun wellKnownPassphrasesAreWeak() {
        listOf(
            "Password1234", "Qwerty123456", "password!!!!!!", "P@ssw0rd2024", "aaaaaaaaaaaaaa", "iloveyou20032008",
            "abcdefghijkl", "123456789012", "qwertyuiopasdf", "abcabcabcabc", "Letmein12345"
        ).forEach { assertEquals(it, PassphraseTier.WEAK, meter.measure(it).tier) }
    }

    private class SameEveryTime(seed: Long) : SecureRandom() {
        private val source = Random(seed)
        val drawn = mutableListOf<Int>()
        override fun nextInt(bound: Int) = source.nextInt(bound).also(drawn::add)
    }

    @Test
    fun suggestionsAreAlwaysStrong() {
        val words = read("words.txt")
        val random = SameEveryTime(1)
        repeat(500) {
            random.drawn.clear()
            val suggestion = meter.suggest(random)
            assertEquals(6, random.drawn.size)
            assertEquals(random.drawn.joinToString("-") { words[it] }, suggestion)
            assertEquals("$suggestion ${meter.effortBits(suggestion)}", PassphraseTier.STRONG, meter.measure(suggestion).tier)
        }
    }

    @Test
    fun fourRandomWordsAreAccepted() {
        val words = read("words.txt")
        val random = SameEveryTime(2)
        repeat(200) {
            val text = List(4) { words[random.nextInt(words.size)] }.joinToString(" ")
            if (text.length >= 12) assertTrue(text, meter.measure(text).tier != PassphraseTier.WEAK)
        }
        assertEquals(R.string.passphrase_short, meter.measure("short").label)
        assertEquals(PassphraseTier.EMPTY, meter.measure("").tier)
    }

    @Test
    fun theWordListIsComplete() {
        assertEquals(7776, read("words.txt").toSet().size)
    }
}
