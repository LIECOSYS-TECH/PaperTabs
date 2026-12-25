// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSheetRegistry
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

@Composable
fun AppLockScreen(activity: FragmentActivity) {
    var lockError by remember { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current

    fun promptUnlock() {
        if (BiometricHelper.canAuthenticate(activity)) {
            AppLockSession.beginBriefExit(AppLockSession.VERIFY_MS)
            BiometricHelper.authenticate(
                activity = activity,
                title = "Unlock PaperTabs",
                subtitle = "Verify your identity to open your notes",
                unlockNotes = false,
                onSuccess = {
                    AppLockSession.endBriefExit()
                    lockError = null
                    AppLockSession.unlock()
                },
                onError = { msg ->
                    AppLockSession.endBriefExit()
                    lockError = msg
                }
            )
        } else {
            lockError = "Device screen lock was removed. Set a PIN, pattern, or biometric lock in device Settings to unlock PaperTabs."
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
                    .clip(CircleShape)
                    .background(PaperPalette.PastelSkyBlue)
                    .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                MorphIcon(
                    icon = PaperIcons.MorphLockClosed,
                    contentDescription = "Locked",
                    tint = PaperPalette.PrimaryInk,
                    modifier = Modifier.size(32.dp)
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "PaperTabs is Locked",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PaperPalette.PrimaryInk
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = lockError ?: "Authenticate with biometrics or device PIN",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    color = PaperPalette.MutedOliveTaupe
                ),
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(20.dp))
            Box(
                modifier = Modifier
                    .paperPress(pressScale = 0.94f, onClick = ::promptUnlock)
                    .clip(RoundedCornerShape(PaperTokens.CornerMedium))
                    .background(PaperPalette.FabBackground)
                    .paperBorder(1.dp, PaperPalette.FabBorder, RoundedCornerShape(PaperTokens.CornerMedium))
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Text(
                    text = "Unlock",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PaperPalette.PrimaryInk
                    )
                )
            }
        }
    }
}
