package xyz.liecosys.papertabs.support

import xyz.liecosys.papertabs.data.local.PaperTabsDatabase
import xyz.liecosys.papertabs.data.repository.DecryptCache
import xyz.liecosys.papertabs.data.security.NoteCryptoVault

private fun clearInstance(owner: Class<*>): Any? {
    val field = owner.getDeclaredField("INSTANCE").apply { isAccessible = true }
    return field.get(null).also { field.set(null, null) }
}

fun forgetVault() {
    DecryptCache.clear()
    clearInstance(NoteCryptoVault::class.java)
}

fun forgetDatabase() {
    (clearInstance(PaperTabsDatabase::class.java) as PaperTabsDatabase?)?.close()
}
