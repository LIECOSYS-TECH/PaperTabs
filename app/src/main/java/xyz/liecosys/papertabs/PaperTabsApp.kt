// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs

import android.app.Application
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.AppCache
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.PhoneMemory
import xyz.liecosys.papertabs.data.local.DamagedNotes
import xyz.liecosys.papertabs.data.local.OldDetails
import xyz.liecosys.papertabs.data.local.PaperTabsDatabase
import xyz.liecosys.papertabs.data.repository.DecryptCache
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.data.repository.cleanupExpiredDestructNotes
import xyz.liecosys.papertabs.data.repository.fillNewFields
import xyz.liecosys.papertabs.data.repository.makeReadable
import xyz.liecosys.papertabs.data.repository.migrateLockedNotes
import xyz.liecosys.papertabs.data.repository.purgeExpiredTrash
import xyz.liecosys.papertabs.data.repository.tidyUp
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.data.security.VaultInitState
import xyz.liecosys.papertabs.data.settings.AppIconColor
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.BoardPlaces
import xyz.liecosys.papertabs.data.voice.VOICE_PLACES
import xyz.liecosys.papertabs.data.voice.VoiceInbox
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.reminder.KeptLists
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.ui.board.BackupWork
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.ThemeBootstrap
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater
import xyz.liecosys.papertabs.widget.PhoneTheme
import xyz.liecosys.papertabs.widget.WidgetPreviews
import xyz.liecosys.papertabs.widget.WidgetTextRenderer

private const val BACKUP_WAIT_MS = 60_000L

class PaperTabsApp : Application() {

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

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
        PhoneMemory.init(this)
        PhoneMemory.whenTight(WidgetTextRenderer::forget)
        AppSettings.load(this)
        KeptLists.load(this)
        ThemeBootstrap.apply(this, AppSettings.themeMode.value)
        AppLockSession.sealer = ::sealAfterSaves
        ContextCompat.registerReceiver(
            this,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    DecryptCache.clear()
                    AppLockSession.hide()
                }
            },
            IntentFilter(Intent.ACTION_SCREEN_OFF),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        appScope.launch { DamagedNotes.isFound.collect { if (it) _vaultState.value = VaultInitState.NotesDamaged } }

        PhoneTheme.watch(this, ::refreshWidgets)

        appScope.launch(Dispatchers.IO) { runCatching { database.openHelper.readableDatabase } }
        appScope.launch {
            openVault()
            VoiceInbox.deliverNow(this@PaperTabsApp)
            vaultState.first { it == VaultInitState.Ready }
            KeptLists.follow(this@PaperTabsApp)
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level != TRIM_MEMORY_UI_HIDDEN) PhoneMemory.giveBack()
    }

    private fun sealAfterSaves() {
        val ticket = LockedNoteVault.requestSeal()
        appScope.launch {
            repository.saves.awaitIdle()
            BackupWork.running.awaitIdle(BACKUP_WAIT_MS)
            LockedNoteVault.sealIfStillRequested(ticket)
        }
    }

    fun migrateLockedNotes() {
        repository.saves.begin()
        appScope.launch {
            try {
                runCatching { repository.migrateLockedNotes() }
            } finally {
                repository.saves.end()
            }
        }
    }

    fun refreshWidgets() {
        appScope.launch {
            runCatching { PaperNoteWidgetUpdater.updateAll(applicationContext) }
        }
    }

    fun removeExpiredNotes() {
        appScope.launch {
            if (awaitVault() != VaultInitState.Ready) return@launch
            runCatching { repository.cleanupExpiredDestructNotes() }
            runCatching { repository.purgeExpiredTrash(AppSettings.trashRetentionDays.value.toLong()) }
        }
    }

    fun recheckVaultState() {
        _vaultState.value = null
        appScope.launch { openVault() }
    }

    private suspend fun openVault() {
        if (withContext(Dispatchers.IO) { DamagedNotes.isStillDamaged(applicationContext, database) }) {
            _vaultState.value = VaultInitState.NotesDamaged
            return
        }
        var state = NoteCryptoVault.checkVaultState(applicationContext)
        if (state == VaultInitState.Ready) {
            runCatching { database.sealOldDetails() }.onFailure {
                state = VaultInitState.TransientError(it.message ?: it.javaClass.simpleName)
            }
        }
        if (state == VaultInitState.Ready) {
            repository.tidyUp()
            repository.makeReadable()
        }
        if (DamagedNotes.isFound.value) state = VaultInitState.NotesDamaged
        _vaultState.value = state
        if (state != VaultInitState.Ready) return
        runCatching { repository.cleanupExpiredDestructNotes() }
        repository.fillNewFields()
        repository.checkReminders()
        if (!DamagedNotes.isSetAside(applicationContext)) runCatching { OldDetails.forgetCopy(applicationContext) }
    }

    suspend fun awaitVault(): VaultInitState = vaultState.filterNotNull().first()

    suspend fun performFullWipe(context: Context) = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext

        VoiceRecorder.discard()
        VoiceRecorder.awaitEnd()
        VoicePlayer.stop()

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

        appCtx.getSharedPreferences("papertabs_voice_waiting", MODE_PRIVATE).edit().clear().commit()
        appCtx.getSharedPreferences(VOICE_PLACES, MODE_PRIVATE).edit().clear().commit()
        BoardPlaces.forget(appCtx) { true }

        runCatching { database.close() }
        DamagedNotes.forget()
        appCtx.deleteDatabase(AppStorage.DATABASE_NAME)
        appCtx.getDatabasePath(AppStorage.DATABASE_NAME + "-wal").delete()
        appCtx.getDatabasePath(AppStorage.DATABASE_NAME + "-shm").delete()

        NoteCryptoVault.wipeVault(appCtx)
        LockedNoteVault.wipe(appCtx)

        runCatching { AppSettings.iconColor.set(appCtx, AppIconColor.BLUE) }
        appCtx.getSharedPreferences(AppStorage.PREFS_NAME, MODE_PRIVATE).edit().clear().commit()
        KeptLists.load(appCtx)
        appCtx.getSharedPreferences(AppStorage.WIDGET_PREFS_NAME, MODE_PRIVATE).edit().clear().commit()
        appCtx.filesDir.deleteRecursively()
        AppCache.clear(appCtx)

        WidgetTextRenderer.forget()
        runCatching { WidgetPreviews.showNothing(appCtx) }
    }
}
