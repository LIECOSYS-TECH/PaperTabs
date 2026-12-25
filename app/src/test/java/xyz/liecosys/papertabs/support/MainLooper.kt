package xyz.liecosys.papertabs.support

import androidx.compose.ui.test.junit4.ComposeTestRule
import android.os.Looper
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.robolectric.Shadows.shadowOf
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.security.VaultInitState

fun waitUntil(what: String, timeoutMs: Long = 20_000, runTimers: Boolean = false, condition: () -> Boolean) {
    val end = System.nanoTime() + timeoutMs * 1_000_000
    while (!condition()) {
        if (System.nanoTime() > end) throw AssertionError("Timed out waiting: $what")
        val looper = shadowOf(Looper.getMainLooper())
        if (runTimers) looper.idleFor(Duration.ofMillis(10)) else looper.idle()
        Thread.sleep(5)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
fun <T> offMain(block: suspend () -> T): T {
    val work = CoroutineScope(Dispatchers.IO).async { block() }
    waitUntil("background work") { work.isCompleted }
    return work.getCompleted()
}

fun waitForVault(app: PaperTabsApp) {
    waitUntil("vault check") { app.vaultState.value != null }
    check(app.vaultState.value == VaultInitState.Ready) { "${app.vaultState.value}" }
}

fun ComposeTestRule.waitFor(timeoutMs: Long = 20_000, condition: () -> Boolean) = waitUntil(timeoutMs) {
    shadowOf(Looper.getMainLooper()).idle()
    condition()
}
