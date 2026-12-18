// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs

import android.app.Application
import android.app.NotificationManager
import android.content.Context
import xyz.liecosys.papertabs.data.local.PaperTabsDatabase
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.data.security.VaultInitState
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.ui.theme.AppIconColor
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.ui.theme.ThemeBootstrap
import xyz.liecosys.papertabs.data.AppStorage

class PaperTabsApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _vaultState = MutableStateFlow<VaultInitState?>(null)
    val vaultState: StateFlow<VaultInitState?> = _vaultState.asStateFlow()

    val database: PaperTabsDatabase by lazy {
        PaperTabsDatabase.getInstance(this)
    }

    val repository: NoteRepository by lazy {
        NoteRepository(
            database = database,
            noteDao = database.noteDao(),
            appContext = applicationContext
        )
    }

    override fun onCreate() {
        super.onCreate()
        ThemeBootstrap.apply(this, FontStyleStore.getThemeModeSync(this))

        appScope.launch {
            val state = NoteCryptoVault.checkVaultState(applicationContext)
            _vaultState.value = state
            runCatching {
                database.openHelper.readableDatabase
            }
        }
    }

    fun migrateLockedNotes() {
        appScope.launch {
            runCatching { repository.migrateLockedNotes() }
        }
    }

    fun refreshWidgets() {
        appScope.launch {
            runCatching { PaperNoteWidgetUpdater.updateAll(applicationContext) }
        }
    }

    fun recheckVaultState() {
        appScope.launch {
            _vaultState.value = NoteCryptoVault.checkVaultState(applicationContext)
        }
    }

    suspend fun performFullWipe(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext

        runCatching {
            val ids = database.noteDao().getAllNoteIdsOnce()
            ids.forEach { id ->
                NoteReminderScheduler.cancelReminder(appCtx, id)
                NoteReminderScheduler.cancelDestruct(appCtx, id)
            }
        }
        runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancelAll()
        }

        runCatching { database.close() }
        appCtx.deleteDatabase(AppStorage.DATABASE_NAME)
        appCtx.getDatabasePath(AppStorage.DATABASE_NAME + "-wal").delete()
        appCtx.getDatabasePath(AppStorage.DATABASE_NAME + "-shm").delete()

        NoteCryptoVault.wipeVault(appCtx)
        xyz.liecosys.papertabs.data.security.LockedNoteVault.wipe(appCtx)

        runCatching { FontStyleStore.setAppIconColor(appCtx, AppIconColor.BLUE) }
        appCtx.getSharedPreferences(AppStorage.PREFS_NAME, MODE_PRIVATE).edit().clear().commit()
        appCtx.getSharedPreferences(AppStorage.WIDGET_PREFS_NAME, MODE_PRIVATE).edit().clear().commit()
        appCtx.getSharedPreferences(AppStorage.SNOOZE_PREFS_NAME, MODE_PRIVATE).edit().clear().commit()
        appCtx.filesDir.deleteRecursively()
        appCtx.cacheDir.deleteRecursively()

        runCatching { PaperNoteWidgetUpdater.updateAll(appCtx) }
    }
}
