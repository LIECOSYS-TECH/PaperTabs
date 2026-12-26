package xyz.liecosys.papertabs.support

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.job
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.PaperTabsDatabase
import xyz.liecosys.papertabs.data.repository.DecryptCache
import xyz.liecosys.papertabs.data.security.NoteCryptoVault

private fun clearInstance(owner: Class<*>): Any? {
    val field = owner.getDeclaredField("INSTANCE").apply { isAccessible = true }
    return field.get(null).also { field.set(null, null) }
}

fun forgetVault() {
    stopAll()
    DecryptCache.clear()
    clearInstance(NoteCryptoVault::class.java)
}

private val running = mutableListOf<ViewModel>()

fun <T : ViewModel> stopAtEnd(model: T): T = model.also(running::add)

private fun stopAll() {
    offMain {
        running.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() }
        val app = ApplicationProvider.getApplicationContext<PaperTabsApp>()
        app.repository.saves.awaitIdle(5_000)
        app.appScope.coroutineContext.job.children.toList().forEach { it.cancelAndJoin() }
    }
    running.clear()
}

fun forgetDatabase() {
    stopAll()
    (clearInstance(PaperTabsDatabase::class.java) as PaperTabsDatabase?)?.close()
}
