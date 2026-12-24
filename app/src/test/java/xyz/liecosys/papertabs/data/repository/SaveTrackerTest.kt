package xyz.liecosys.papertabs.data.repository

import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SaveTrackerTest {
    @Test
    fun waitsForEverySave() = runBlocking {
        val saves = SaveTracker()
        saves.begin()
        saves.begin()
        val idle = async { saves.awaitIdle() }
        yield()
        saves.end()
        yield()
        assertFalse(idle.isCompleted)
        saves.end()
        assertTrue(idle.await())
    }

    @Test
    fun givesUpAfterTheTimeout() = runBlocking {
        val saves = SaveTracker()
        saves.begin()
        assertFalse(saves.awaitIdle(timeoutMs = 20))
    }
}
