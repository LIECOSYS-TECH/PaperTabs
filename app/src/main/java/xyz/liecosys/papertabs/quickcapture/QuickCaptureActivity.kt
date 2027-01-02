// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.quickcapture

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.security.VaultInitState
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.board.readTextFile
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.OverlayGuard
import xyz.liecosys.papertabs.ui.security.OwnerCheck
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

class QuickCaptureActivity : FragmentActivity() {

    private lateinit var viewModel: QuickCaptureViewModel
    private var isVerifying = false
    private var wasLeft = false

    private val isAppLocked: Boolean
        get() = AppSettings.appLockEnabled.value && !AppLockSession.isUnlocked.value

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        OverlayGuard.hideOverlays(window)
        AppSettings.init(this)
        if (AppSettings.flagSecureEnabled.value) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        val app = application as PaperTabsApp
        viewModel = ViewModelProvider(
            this,
            viewModelFactory {
                initializer {
                    QuickCaptureViewModel(
                        repository = app.repository,
                        appScope = app.appScope,
                        text = app::getString,
                        isVaultReady = { app.awaitVault() == VaultInitState.Ready },
                        isAppLocked = { AppSettings.appLockEnabled.value && !AppLockSession.isUnlocked.value },
                        readFile = { readTextFile(app, it) },
                        onSaveFailed = { UnsavedNoteNotice.show(app) },
                        onSaved = { isAdded ->
                            if (AppSettings.hapticsEnabled.value) window.decorView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                            Toast.makeText(app, if (isAdded) R.string.added_to_note else R.string.saved_to_app, Toast.LENGTH_SHORT).show()
                        },
                        rememberFolder = { AppSettings.quickFolder.set(app, it) }
                    )
                }
            }
        )[QuickCaptureViewModel::class.java]
        viewModel.open(if (savedInstanceState == null) sharedFrom(intent) else null)
        UnsavedNoteNotice.clear(this)
        lifecycleScope.launch {
            viewModel.state.map { it.isClosed }.distinctUntilChanged().collectLatest { isClosed ->
                if (!isClosed) return@collectLatest
                delay(SLIDE_OUT_MS)
                finishAndRemoveTask()
            }
        }

        setContent {
            val fontStyle by AppSettings.currentStyle.collectAsStateWithLifecycle()
            val themeMode by AppSettings.themeMode.collectAsStateWithLifecycle()
            val flagSecure by AppSettings.flagSecureEnabled.collectAsStateWithLifecycle()

            LaunchedEffect(flagSecure) {
                if (flagSecure) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            PaperTabsTheme(fontStyle = fontStyle, themeMode = themeMode) {
                PaperSheetProvider {
                    QuickCaptureScreen(
                        viewModel,
                        onOpenOtherDraft = ::openOtherDraft,
                        onShowFolders = ::showFolders,
                        onGone = ::finishAndRemoveTask
                    )
                }
            }
        }
    }

    private fun openOtherDraft() =
        whenVerified(R.string.draft_unlock_title, R.string.draft_unlock_reason, viewModel::openOtherDraft)

    private fun showFolders(onAllowed: () -> Unit) =
        whenVerified(R.string.folders_unlock_title, R.string.folders_unlock_reason, onAllowed)

    private fun whenVerified(title: Int, reason: Int, onAllowed: () -> Unit) {
        if (!isAppLocked) {
            onAllowed()
            return
        }
        isVerifying = true
        OwnerCheck.authenticate(
            activity = this,
            title = getString(title),
            subtitle = getString(reason),
            unlockNotes = false,
            onSuccess = {
                isVerifying = false
                onAllowed()
            },
            onError = { message ->
                isVerifying = false
                message?.let(viewModel::showError)
            }
        )
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        wasLeft = true
    }

    override fun onResume() {
        super.onResume()
        wasLeft = false
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations || isVerifying) return
        viewModel.storeForLater()
        if (wasLeft || viewModel.state.value.isBlank || AppSettings.appLockEnabled.value) finishAndRemoveTask()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        viewModel.open(sharedFrom(intent))
    }

    private fun sharedFrom(intent: Intent?): Incoming? {
        if (intent?.action == Intent.ACTION_PROCESS_TEXT) {
            return Incoming.of(subject = null, text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT), file = null)
        }
        if (intent?.action != Intent.ACTION_SEND) return null
        return Incoming.of(
            subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT),
            text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
            file = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        )
    }

    private companion object {
        const val SLIDE_OUT_MS = 900L
    }
}
