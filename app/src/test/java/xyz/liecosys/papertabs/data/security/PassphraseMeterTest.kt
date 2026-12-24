package xyz.liecosys.papertabs.data.security

import java.io.File
import java.security.SecureRandom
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

    @Test
    fun suggestionsAreAlwaysStrong() {
        val random = SecureRandom()
        repeat(500) {
            val suggestion = meter.suggest(random)
            assertEquals(6, suggestion.replace("t-shirt", "x").replace("yo-yo", "x").replace("felt-tip", "x").replace("drop-down", "x").split("-").size)
            assertEquals("$suggestion ${meter.effortBits(suggestion)}", PassphraseTier.STRONG, meter.measure(suggestion).tier)
        }
    }

    @Test
    fun fourRandomWordsAreAccepted() {
        val words = read("words.txt")
        val random = SecureRandom()
        repeat(200) {
            val text = List(4) { words[random.nextInt(words.size)] }.joinToString(" ")
            if (text.length >= 12) assertTrue(text, meter.measure(text).tier != PassphraseTier.WEAK)
        }
        assertEquals("Too short", meter.measure("short").label)
        assertEquals(PassphraseTier.EMPTY, meter.measure("").tier)
    }

    @Test
    fun theWordListIsComplete() {
        assertEquals(7776, read("words.txt").toSet().size)
    }
}
