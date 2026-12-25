// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.PaperButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import xyz.liecosys.papertabs.R
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import xyz.liecosys.papertabs.ui.components.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.OwnIntents
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPageWidth
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme
import xyz.liecosys.papertabs.ui.theme.PaperTokens

class ManageSpaceActivity : FragmentActivity() {

    private var authed by mutableStateOf(false)
    private var showConfirmWipe by mutableStateOf(false)

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        OverlayGuard.watch(event)
        return super.dispatchTouchEvent(event)
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            authed = false
            showConfirmWipe = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        OverlayGuard.hideOverlays(window)
        FontStyleStore.init(this)
        if (FontStyleStore.flagSecureEnabled.value) {
            window.addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
        }

        val repository = (application as PaperTabsApp).repository

        setContent {
            val fontStyle by FontStyleStore.currentStyle.collectAsStateWithLifecycle()
            val themeMode by FontStyleStore.themeMode.collectAsStateWithLifecycle()

            var noteCount by remember { mutableIntStateOf(0) }
            var needsAuth by remember { mutableStateOf(true) }
            var loaded by remember { mutableStateOf(false) }

            fun promptUnlock() {
                if (BiometricHelper.canAuthenticate(this@ManageSpaceActivity)) {
                    BiometricHelper.authenticate(
                        activity = this@ManageSpaceActivity,
                        title = getString(R.string.storage_title),
                        subtitle = getString(R.string.verify_storage),
                        unlockNotes = false,
                        onSuccess = { authed = true },
                        onError = { msg ->
                            if (msg != null) PaperSonarController.show(msg, tone = SonarTone.WARNING)
                        }
                    )
                } else {
                    PaperSonarController.show(BiometricHelper.unavailableReason(this@ManageSpaceActivity), tone = SonarTone.WARNING)
                }
            }

            LaunchedEffect(Unit) {
                withContext(Dispatchers.IO) {
                    noteCount = runCatching { repository.getActiveNoteCountOnce() }.getOrDefault(0)
                    needsAuth = BiometricHelper.canAuthenticate(this@ManageSpaceActivity) ||
                        needsVerificationToErase(this@ManageSpaceActivity)
                }
                loaded = true
            }

            LaunchedEffect(loaded) {
                if (loaded && needsAuth && !authed) promptUnlock()
            }

            val shown by animateFloatAsState(if (loaded) 1f else 0f, PaperMotion.fade(), label = "loaded")

            PaperTabsTheme(fontStyle = fontStyle, themeMode = themeMode) {
                PaperSheetProvider(pill = true) {
                Box(modifier = Modifier.fillMaxSize().background(PaperPalette.BoardCanvas)) {
                if (loaded) Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = shown }
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .paperPageWidth(480.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    val isOpen = authed || !needsAuth
                    Text(
                        text = stringResource(R.string.storage_title),
                        style = MaterialTheme.typography.titleLarge.copy(color = PaperPalette.PrimaryInk),
                        modifier = Modifier.semantics { heading() }
                    )
                    if (isOpen) {
                        Text(
                            text = pluralStringResource(R.plurals.notes_count, noteCount, noteCount),
                            style = MaterialTheme.typography.labelSmall.copy(color = PaperPalette.MutedOliveTaupe)
                        )
                    }
                    Text(
                        text = stringResource(if (isOpen) R.string.storage_about else R.string.storage_locked),
                        style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe)
                    )
                    if (isOpen) {
                        StorageChoice(stringResource(R.string.clear_cache_about)) {
                            PaperButton(
                                onClick = {
                                    val cleared = cacheDir.deleteRecursively()
                                    PaperSonarController.show(
                                        getString(if (cleared) R.string.cache_cleared else R.string.cache_not_cleared),
                                        tone = if (cleared) SonarTone.SUCCESS else SonarTone.DESTRUCTIVE
                                    )
                                }
                            ) { Text(stringResource(R.string.clear_cache)) }
                        }
                        StorageChoice(stringResource(R.string.erase_about)) {
                            PaperButton(
                                destructive = true,
                                modifier = Modifier.ignoreCoveredTouches(),
                                onClick = { showConfirmWipe = true }
                            ) { Text(stringResource(R.string.erase_everything)) }
                        }
                    } else {
                        PaperButton(primary = true, onClick = { promptUnlock() }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.unlock))
                        }
                    }
                    PaperButton(onClick = { finish() }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.close)) }
                }
                }

                if (showConfirmWipe && (authed || !needsAuth)) {
                    EraseEverythingDialog(
                        activity = this@ManageSpaceActivity,
                        onBackUp = {
                            showConfirmWipe = false
                            startActivity(
                                OwnIntents.mark(this@ManageSpaceActivity, Intent(this@ManageSpaceActivity, MainActivity::class.java))
                                    .putExtra(MainActivity.EXTRA_BACK_UP, true)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            )
                            finish()
                        },
                        onDismiss = { showConfirmWipe = false }
                    )
                }
            }
}
        }
    }
}

@Composable
private fun StorageChoice(about: String, button: @Composable () -> Unit) {
    val shape = RoundedCornerShape(PaperTokens.CornerMedium)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PaperPalette.CanvasWell)
            .paperBorder(1.dp, PaperPalette.CardBorder, shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(text = about, style = MaterialTheme.typography.bodyMedium, color = PaperPalette.PrimaryInk)
        button()
    }
}
