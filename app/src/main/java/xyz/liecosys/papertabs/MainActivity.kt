// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.repository.readBoardAhead
import xyz.liecosys.papertabs.data.security.VaultInitState
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.LauncherIcon
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.VoiceWaves
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.ui.board.NoteSharing
import xyz.liecosys.papertabs.ui.components.KeyShortcuts
import xyz.liecosys.papertabs.ui.components.PaperSheetRegistry
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.FirstFrameHold
import xyz.liecosys.papertabs.ui.security.OverlayGuard
import xyz.liecosys.papertabs.ui.start.FirstStart
import xyz.liecosys.papertabs.ui.start.IconSwap
import xyz.liecosys.papertabs.ui.start.Intro
import xyz.liecosys.papertabs.ui.start.SplashGoes
import xyz.liecosys.papertabs.ui.start.SplashName
import xyz.liecosys.papertabs.ui.start.foldSplash
import xyz.liecosys.papertabs.ui.start.splashThemeOf
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme
import xyz.liecosys.papertabs.widget.WidgetPreviews

class MainActivity : FragmentActivity() {
    companion object {
        const val EXTRA_NOTE_ID = "extra_note_id"
        const val EXTRA_BACK_UP = "extra_back_up"
        const val EXTRA_RECORD = "extra_record_voice"
        const val EXTRA_KEEP_NOTE_ID = "extra_keep_note_id"
        const val EXTRA_KEEP_TIME = "extra_keep_time"
        private const val SHARED_FOR_MS = 10 * 60 * 1000L
    }

    private val arrivals = Arrivals()
    private var readingAhead: Job? = null
    private var isVeiled = false
    private var pageNow: () -> String? = { null }
    private var isCovered by mutableStateOf(false)
    private val contentView: View get() = findViewById(android.R.id.content)
    private val cover: () -> Unit = { coverContent() }

    override fun onCreate(savedInstanceState: Bundle?) {
        val isPlainStart = savedInstanceState == null && intent?.action == Intent.ACTION_MAIN && !OwnIntents.isOurs(this, intent)
        val keptState = if (isPlainStart) IconSwap.takeState() else null
        val keptPage = IconSwap.takePage(this).takeIf { isPlainStart && keptState == null }
        super.onCreate(savedInstanceState ?: keptState)
        enableEdgeToEdge()
        OverlayGuard.hideOverlays(window)
        AppSettings.init(this)
        window.setBackgroundDrawableResource(
            if (PaperPalette.isDarkThemeActive(this)) R.color.paper_canvas_dark else R.color.paper_canvas_light
        )
        foldSplash {
            when {
                AppSettings.appLockEnabled.value && !AppLockSession.isUnlocked.value -> SplashGoes.ToPadlock
                FirstStart.intro.value != Intro.Hidden -> SplashGoes.Nowhere
                else -> SplashGoes.ToName
            }
        }
        blockScreenshots(AppSettings.flagSecureEnabled.value)
        setRecentsScreenshotEnabled(!AppSettings.appLockEnabled.value)
        AppLockSession.addCover(cover)
        AppLockSession.syncWithPreference(AppSettings.appLockEnabled.value)
        ReminderNotices.ensureChannels(this)
        lifecycleScope.launch(Dispatchers.IO) {
            LauncherIcon.renewShortcutsIfChanged(applicationContext)
            NoteSharing.cleanupTempFiles(applicationContext)
            runCatching { WidgetPreviews.publish(applicationContext) }
        }
        val state = savedInstanceState ?: keptState
        if (state == null) arrivals.read(this, intent) else arrivals.restore(state)
        keptPage?.substringAfter("editor/", "")?.toLongOrNull()?.let { arrivals.noteId = it }

        val app = application as PaperTabsApp
        val repository = app.repository
        val firstFrame = FirstFrameHold(contentView)
        if (AppLockSession.isUnlocked.value) {
            readingAhead = lifecycleScope.launch(Dispatchers.Default) {
                if (app.awaitVault() == VaultInitState.Ready) runCatching { repository.readBoardAhead() }
            }
        }

        setContent {
            FollowsTheSettings()
            val themeMode by AppSettings.themeMode.collectAsStateWithLifecycle()
            val fontStyle by AppSettings.currentStyle.collectAsStateWithLifecycle()
            PaperTabsTheme(fontStyle = fontStyle, themeMode = themeMode) {
                UncoversAgain()
                AppContent(this, arrivals, firstFrame, keptPage) { pageNow = it }
            }
        }
    }

    private fun blockScreenshots(isOn: Boolean) =
        window.setFlags(if (isOn) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE)

    @Composable
    private fun FollowsTheSettings() {
        val themeMode by AppSettings.themeMode.collectAsStateWithLifecycle()
        val appLockEnabled by AppSettings.appLockEnabled.collectAsStateWithLifecycle()
        val flagSecureEnabled by AppSettings.flagSecureEnabled.collectAsStateWithLifecycle()
        val isLockedNoteOpen by AppLockSession.isLockedNoteOpen.collectAsState()
        LaunchedEffect(appLockEnabled, isLockedNoteOpen) {
            setRecentsScreenshotEnabled(!AppLockSession.hidesFromRecents)
        }

        val iconColor by AppSettings.iconColor.collectAsStateWithLifecycle()
        LaunchedEffect(iconColor, themeMode) { splashScreen.setSplashScreenTheme(splashThemeOf(iconColor, themeMode)) }
        LaunchedEffect(flagSecureEnabled) { blockScreenshots(flagSecureEnabled) }
    }

    @Composable
    private fun UncoversAgain() {
        if (isCovered) {
            LaunchedEffect(Unit) {
                repeat(3) { withFrameNanos { } }
                if (!isVeiled) contentView.visibility = View.VISIBLE
                isCovered = false
            }
        }
    }

    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val isOpen = !AppSettings.appLockEnabled.value || AppLockSession.isUnlocked.value
        if (isOpen && KeyShortcuts.press(event)) return true
        if (super.dispatchKeyEvent(event)) return true
        if (event.keyCode != KeyEvent.KEYCODE_ESCAPE || event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0) return false
        onBackPressedDispatcher.onBackPressed()
        return true
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        OverlayGuard.watch(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) SplashName.touched()
        return super.dispatchTouchEvent(event)
    }

    override fun onStart() {
        super.onStart()
        (application as PaperTabsApp).removeExpiredNotes()
        removeSharedPictures()
        IconSwap.isBack()
        AppLockSession.onForeground()
    }

    override fun onDestroy() {
        AppLockSession.removeCover(cover)
        super.onDestroy()
    }

    private fun removeSharedPictures() {
        lifecycleScope.launch(Dispatchers.IO) {
            NoteSharing.cleanupTempFiles(applicationContext, SHARED_FOR_MS)
            delay(SHARED_FOR_MS)
            NoteSharing.cleanupTempFiles(applicationContext, SHARED_FOR_MS)
        }
    }

    private fun coverContent() {
        contentView.visibility = View.INVISIBLE
        isCovered = true
        removeSharedPictures()
        PaperSheetRegistry.closeForLock()
    }

    override fun onPause() {
        super.onPause()
        if (AppLockSession.hidesFromRecents) {
            isVeiled = true
            contentView.visibility = View.INVISIBLE
        }
    }

    override fun onResume() {
        super.onResume()
        if (isVeiled) {
            isVeiled = false
            if (!isCovered) contentView.visibility = View.VISIBLE
        }
        AppLockSession.endBriefExit()
    }

    override fun onStop() {
        super.onStop()
        readingAhead?.cancel()
        if (isChangingConfigurations) return
        IconSwap.left(this, pageNow())
        VoicePlayer.forgetIfLocked()
        VoiceWaves.forget()
        AppLockSession.onBackground()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        arrivals.save(outState)
        if (!isChangingConfigurations) IconSwap.keep(this, outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        arrivals.read(this, intent)
    }
}
