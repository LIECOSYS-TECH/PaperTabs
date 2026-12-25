// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.boundsInRoot
import xyz.liecosys.papertabs.ui.components.PaperButton
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import xyz.liecosys.papertabs.R
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import xyz.liecosys.papertabs.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSheetRegistry
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

@Composable
fun AppLockScreen(activity: FragmentActivity, padlock: PadlockPlace? = null) {
    var lockError by remember { mutableStateOf<String?>(null) }
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val hasScreenLock = remember(lifecycleState) { BiometricHelper.canAuthenticate(activity) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    fun promptUnlock() {
        if (BiometricHelper.canAuthenticate(activity)) {
            AppLockSession.beginBriefExit(AppLockSession.VERIFY_MS)
            BiometricHelper.authenticate(
                activity = activity,
                title = activity.getString(R.string.unlock_papertabs),
                subtitle = activity.getString(R.string.use_screen_lock),
                unlockNotes = false,
                onSuccess = {
                    AppLockSession.endBriefExit()
                    lockError = null
                    AppLockSession.unlock()
                },
                onError = { msg ->
                    AppLockSession.endBriefExit()
                    lockError = msg ?: activity.getString(R.string.tap_unlock_again)
                }
            )
        } else {
            lockError = activity.getString(R.string.screen_lock_removed)
        }
    }

    LaunchedEffect(Unit) {
        PaperSheetRegistry.closeForLock()
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        promptUnlock()
    }
    BackHandler { activity.moveTaskToBack(true) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PaperPalette.BoardCanvas)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent().changes.forEach { it.consume() }
                }
            }
            .safeDrawingPadding()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.widthIn(max = 480.dp).verticalScroll(rememberScrollState())
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .onPlaced { padlock?.bounds = it.boundsInRoot() }
                    .clip(CircleShape)
                    .background(PaperPalette.PastelSkyBlue)
                    .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                MorphIcon(
                    icon = PaperIcons.MorphLockClosed,
                    contentDescription = null,
                    tint = PaperPalette.PrimaryInk,
                    modifier = Modifier.size(PaperTokens.IconLarge)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.papertabs_locked),
                style = MaterialTheme.typography.titleLarge.copy(color = PaperPalette.PrimaryInk)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = lockError ?: stringResource(R.string.use_screen_lock),
                style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            PaperButton(
                primary = true,
                onClick = { if (hasScreenLock) promptUnlock() else BiometricHelper.openScreenLockSettings(activity) }
            ) { Text(stringResource(if (hasScreenLock) R.string.unlock else R.string.open_settings)) }
        }
    }
}
