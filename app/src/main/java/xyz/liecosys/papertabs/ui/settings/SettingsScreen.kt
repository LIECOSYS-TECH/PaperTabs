// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.settings

import xyz.liecosys.papertabs.ui.security.needsVerificationToErase
import xyz.liecosys.papertabs.ui.security.EraseEverythingDialog
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.R
import androidx.compose.ui.res.stringResource
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.sharedContainer
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import xyz.liecosys.papertabs.ui.components.PaperButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.ui.board.BackupRestoreDialog
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.components.BrandText
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.paperButtonSurface
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.theme.AppIconColor
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperFontStyle
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.ThemeMode
import xyz.liecosys.papertabs.ui.theme.fontFamilyFor
import androidx.compose.ui.semantics.Role
import xyz.liecosys.papertabs.ui.components.paperSelected
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.clickable
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll

@Composable
fun SettingsScreen(
    viewModel: MainBoardViewModel,
    onNavigateBack: () -> Unit,
    onOpenTrash: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentFontStyle by FontStyleStore.currentStyle.collectAsStateWithLifecycle()
    val currentThemeMode by FontStyleStore.themeMode.collectAsStateWithLifecycle()
    val currentIconColor by FontStyleStore.iconColor.collectAsStateWithLifecycle()
    val appLockEnabled by FontStyleStore.appLockEnabled.collectAsStateWithLifecycle()
    val autoSortChecked by FontStyleStore.autoSortChecked.collectAsStateWithLifecycle()
    val hideLockedTitles by FontStyleStore.hideLockedTitles.collectAsStateWithLifecycle()
    val defaultNoteColor by FontStyleStore.defaultNoteColor.collectAsStateWithLifecycle()
    val trashRetentionDays by FontStyleStore.trashRetentionDays.collectAsStateWithLifecycle()
    var showAboutDialog by remember { mutableStateOf(false) }
    val flagSecureEnabled by FontStyleStore.flagSecureEnabled.collectAsStateWithLifecycle()
    val hapticsEnabled by FontStyleStore.hapticsEnabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val settingsScope = rememberCoroutineScope()
    val view = LocalView.current
    var showBackupDialog by remember { mutableStateOf(false) }

    if (showBackupDialog) {
        BackupRestoreDialog(
            viewModel = viewModel,
            onDismiss = { showBackupDialog = false },
            onStatusMessage = { msg ->
                PaperSonarController.show(
                    message = msg,
                    tone = SonarTone.SUCCESS,
                    icon = PaperIcons.BackupShield
                )
            }
        )
    }

    val activity = context as? FragmentActivity
    var showEraseDialog by remember { mutableStateOf(false) }
    val verifyTitle = stringResource(R.string.erase_verify_title)
    val verifyReason = stringResource(R.string.erase_verify_reason)
    val askToErase: () -> Unit = {
        settingsScope.launch {
            if (activity == null) return@launch
            if (!needsVerificationToErase(activity)) {
                showEraseDialog = true
                return@launch
            }
            AppLockSession.beginBriefExit(AppLockSession.VERIFY_MS)
            BiometricHelper.authenticate(
                activity = activity,
                title = verifyTitle,
                subtitle = verifyReason,
                unlockNotes = false,
                onSuccess = {
                    AppLockSession.endBriefExit()
                    showEraseDialog = true
                },
                onError = { msg ->
                    AppLockSession.endBriefExit()
                    PaperSonarController.show(message = msg, tone = SonarTone.WARNING)
                }
            )
        }
    }
    if (showEraseDialog && activity != null) {
        EraseEverythingDialog(
            activity = activity,
            onBackUp = {
                showEraseDialog = false
                showBackupDialog = true
            },
            onDismiss = { showEraseDialog = false }
        )
    }

    Scaffold(
        containerColor = PaperPalette.BoardCanvas,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PaperPalette.BoardCanvas)
                .padding(innerPadding)
        ) {

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .paperPress(pressScale = 0.94f, onClick = onNavigateBack)
                    .paperButtonSurface()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MorphIcon(
                        icon = PaperIcons.MorphBackArrow,
                        contentDescription = "Back",
                        tint = PaperPalette.PrimaryInk,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Medium,
                            color = PaperPalette.PrimaryInk
                        )
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(PaperPalette.PastelSkyBlue)
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MorphIcon(
                            icon = when (currentThemeMode) {
                                ThemeMode.LIGHT -> PaperIcons.MorphSun
                                ThemeMode.DARK -> PaperIcons.MorphMoon
                                ThemeMode.SYSTEM -> PaperIcons.MorphMonitor
                            },
                            contentDescription = null,
                            tint = PaperPalette.PrimaryInk,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Appearance",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = PaperPalette.PrimaryInk
                            )
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemeMode.entries.forEach { mode ->
                            val selected = mode == currentThemeMode
                            val chipBg by animateColorAsState(
                                targetValue = if (selected) PaperPalette.AccentBg else PaperPalette.LineBoxFill,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                label = "themeChipBg"
                            )
                            val chipBorder by animateColorAsState(
                                targetValue = if (selected) PaperPalette.AccentTint else PaperPalette.CardBorder,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                label = "themeChipBorder"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .background(chipBg)
                                    .paperBorder(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = chipBorder,
                                        shape = RoundedCornerShape(50)
                                    )
                                    .paperPress(pressScale = 0.94f) {
                                        FontStyleStore.setThemeMode(context, mode)
                                        settingsScope.launch { PaperNoteWidgetUpdater.updateAll(context) }
                                        PaperSonarController.show(
                                            message = "Theme: ${mode.label}",
                                            tone = SonarTone.NEUTRAL,
                                            key = "setting-theme"
                                        )
                                    }
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = mode.label,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (selected) PaperPalette.AccentTint else PaperPalette.PrimaryInk
                                    )
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "App Icon Color",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = PaperPalette.PrimaryInk
                        )
                    )
                    Text(
                        text = "Changes the launcher icon only",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            color = PaperPalette.MutedOliveTaupe
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIconColor.entries.forEach { iconColor ->
                            val selected = iconColor == currentIconColor
                            val swatchScale by animateFloatAsState(
                                targetValue = if (selected) 1.14f else 1.0f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                ),
                                label = "iconSwatchScale"
                            )
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .graphicsLayer {
                                        scaleX = swatchScale
                                        scaleY = swatchScale
                                    }
                                    .clip(CircleShape)
                                    .background(PaperPalette.lightColorFromHex(iconColor.hex))
                                    .paperBorder(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) PaperPalette.PrimaryInk else PaperPalette.SwatchBorder,
                                        shape = CircleShape
                                    )
                                    .paperPress(pressScale = 0.85f) {
                                        FontStyleStore.setAppIconColor(context, iconColor)
                                        PaperSonarController.show(
                                            message = "Launcher icon updated",
                                            tone = SonarTone.SUCCESS,
                                            morphIcon = PaperIcons.MorphCheck
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    MorphIcon(
                                        icon = PaperIcons.MorphCheck,
                                        contentDescription = "Selected",
                                        tint = Color(0xFF1E1D1A),
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(PaperPalette.PastelSkyBlue)
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "App Font",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            color = PaperPalette.PrimaryInk
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PaperFontStyle.entries.forEach { style ->
                            val selected = style == currentFontStyle
                            val fontBg by animateColorAsState(
                                targetValue = if (selected) PaperPalette.AccentBg else PaperPalette.LineBoxFill,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                label = "fontChipBg"
                            )
                            val fontBorder by animateColorAsState(
                                targetValue = if (selected) PaperPalette.AccentTint else PaperPalette.CardBorder,
                                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                                label = "fontChipBorder"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .background(fontBg)
                                    .paperBorder(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = fontBorder,
                                        shape = RoundedCornerShape(50)
                                    )
                                    .paperPress(pressScale = 0.94f) {
                                        FontStyleStore.setStyle(context, style)
                                        PaperSonarController.show(
                                            message = "Font: ${style.label}",
                                            tone = SonarTone.NEUTRAL,
                                            key = "setting-font"
                                        )
                                    }
                                    .padding(vertical = 10.dp, horizontal = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = style.label,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = fontFamilyFor(style),
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (selected) PaperPalette.AccentTint else PaperPalette.PrimaryInk
                                    )
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(PaperPalette.PastelLavender)
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "App Lock (Biometric / PIN)",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.PrimaryInk
                                )
                            )
                            Text(
                                text = "Require fingerprint, face, or device PIN on launch",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    color = PaperPalette.MutedOliveTaupe
                                )
                            )
                        }
                        Switch(
                            checked = appLockEnabled,
                            onCheckedChange = { wantEnable ->
                                if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                val activity = context as? FragmentActivity
                                if (wantEnable) {
                                    if (activity != null && BiometricHelper.canAuthenticate(context)) {
                                        BiometricHelper.authenticate(
                                            activity = activity,
                                            title = "Enable App Lock",
                                            subtitle = "Confirm biometrics or device PIN",
                                            onSuccess = {
                                                FontStyleStore.setAppLockEnabled(context, true)
                                                PaperSonarController.show(
                                                    message = "App lock enabled",
                                                    tone = SonarTone.SUCCESS,
                                                    icon = PaperIcons.LockClosed
                                                )
                                            },
                                            onError = { msg ->
                                                PaperSonarController.show(
                                                    message = msg,
                                                    tone = SonarTone.WARNING
                                                )
                                            }
                                        )
                                    } else {
                                        PaperSonarController.show(
                                            message = "Set a device PIN or biometric lock first",
                                            tone = SonarTone.WARNING
                                        )
                                    }
                                } else {
                                    if (activity != null && BiometricHelper.canAuthenticate(context)) {
                                        BiometricHelper.authenticate(
                                            activity = activity,
                                            title = "Disable App Lock",
                                            subtitle = "Verify your identity to turn off App Lock",
                                            onSuccess = {
                                                FontStyleStore.setAppLockEnabled(context, false)
                                                PaperSonarController.show(
                                                    message = "App lock disabled",
                                                    tone = SonarTone.NEUTRAL,
                                                    morphIcon = PaperIcons.MorphLockOpen
                                                )
                                            },
                                            onError = { msg ->
                                                PaperSonarController.show(
                                                    message = msg,
                                                    tone = SonarTone.WARNING
                                                )
                                            }
                                        )
                                    } else {
                                        PaperSonarController.show(
                                            message = BiometricHelper.unavailableReason(
                                                BiometricHelper.getAuthStatus(context)
                                            ),
                                            tone = SonarTone.WARNING
                                        )
                                    }
                                }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PaperPalette.BoardCanvas,
                                checkedTrackColor = PaperPalette.ChecklistActiveTint
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-Sort Checked Items",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.PrimaryInk
                                )
                            )
                            Text(
                                text = "Move completed checklist items to the bottom",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    color = PaperPalette.MutedOliveTaupe
                                )
                            )
                        }
                        Switch(
                            checked = autoSortChecked,
                            onCheckedChange = { enabled ->
                                if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                FontStyleStore.setAutoSortChecked(context, enabled)
                                PaperSonarController.show(
                                    message = if (enabled) "Checked items move to the bottom" else "Checked items stay in place",
                                    key = "toggle-auto-sort",
                                    tone = SonarTone.NEUTRAL
                                )
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PaperPalette.BoardCanvas,
                                checkedTrackColor = PaperPalette.ChecklistActiveTint
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Hide Locked Note Titles",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.PrimaryInk
                                )
                            )
                            Text(
                                text = "Show \"Private Note\" in notifications & Trash",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    color = PaperPalette.MutedOliveTaupe
                                )
                            )
                        }
                        Switch(
                            checked = hideLockedTitles,
                            onCheckedChange = { enabled ->
                                if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                val apply = {
                                    FontStyleStore.setHideLockedTitles(context, enabled)
                                    PaperSonarController.show(
                                        message = if (enabled) "Locked titles hidden in alerts & Trash" else "Locked titles visible",
                                        key = "toggle-hide-titles",
                                        tone = SonarTone.NEUTRAL
                                    )
                                }
                                if (enabled) apply() else BiometricHelper.lowerProtection(activity) { apply() }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PaperPalette.BoardCanvas,
                                checkedTrackColor = PaperPalette.ChecklistActiveTint
                            )
                        )
                    }

                    val privateKeyboard by FontStyleStore.privateKeyboard.collectAsStateWithLifecycle()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.private_keyboard),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.PrimaryInk
                                )
                            )
                            Text(
                                text = stringResource(R.string.private_keyboard_about),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    color = PaperPalette.MutedOliveTaupe
                                )
                            )
                        }
                        Switch(
                            checked = privateKeyboard,
                            onCheckedChange = { enabled ->
                                if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                val apply = {
                                    FontStyleStore.setPrivateKeyboard(context, enabled)
                                }
                                if (enabled) apply() else BiometricHelper.lowerProtection(activity) { apply() }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PaperPalette.BoardCanvas,
                                checkedTrackColor = PaperPalette.ChecklistActiveTint
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Hide Content in Recents",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.PrimaryInk
                                )
                            )
                            Text(
                                text = "Block screenshots and hide preview in app switcher",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    color = PaperPalette.MutedOliveTaupe
                                )
                            )
                        }
                        Switch(
                            checked = flagSecureEnabled,
                            onCheckedChange = { enabled ->
                                if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                val apply = {
                                    FontStyleStore.setFlagSecureEnabled(context, enabled)
                                    PaperSonarController.show(
                                        message = if (enabled) "Screenshots & recents preview blocked" else "Screenshots allowed",
                                        key = "toggle-screenshots",
                                        tone = SonarTone.NEUTRAL
                                    )
                                }
                                if (enabled) apply() else BiometricHelper.lowerProtection(activity) { apply() }
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PaperPalette.BoardCanvas,
                                checkedTrackColor = PaperPalette.ChecklistActiveTint
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Haptic Feedback",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.PrimaryInk
                                )
                            )
                            Text(
                                text = "Vibrate lightly when you tap buttons",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    color = PaperPalette.MutedOliveTaupe
                                )
                            )
                        }
                        Switch(
                            checked = hapticsEnabled,
                            onCheckedChange = { enabled ->
                                FontStyleStore.setHapticsEnabled(context, enabled)
                                if (enabled) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                PaperSonarController.show(
                                    message = if (enabled) "Haptic feedback on" else "Haptic feedback off",
                                    key = "toggle-haptics",
                                    tone = SonarTone.NEUTRAL
                                )
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = PaperPalette.BoardCanvas,
                                checkedTrackColor = PaperPalette.ChecklistActiveTint
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .sharedContainer("trash", 16.dp, small = true)
                        .clip(RoundedCornerShape(16.dp))
                        .background(PaperPalette.PastelPeach)
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                        .paperPress(pressScale = 0.97f, onClick = onOpenTrash)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(PaperPalette.DeleteIconBg),
                        contentAlignment = Alignment.Center
                    ) {
                        MorphIcon(
                            icon = PaperIcons.MorphTrashIdle,
                            contentDescription = null,
                            tint = PaperPalette.DeleteIconTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Recently Deleted",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = PaperPalette.PrimaryInk
                            )
                        )
                        Text(
                            text = if (uiState.trashedNotes.isEmpty()) {
                                "Trash is empty · $trashRetentionDays-day retention"
                            } else {
                                "${uiState.trashedNotes.size} deleted note${if (uiState.trashedNotes.size == 1) "" else "s"} · tap to restore"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(PaperPalette.PastelMintGreen)
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                        .paperPress(pressScale = 0.97f) { showBackupDialog = true }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(PaperPalette.ChecklistActiveBg),
                        contentAlignment = Alignment.Center
                    ) {
                        MorphIcon(
                            icon = PaperIcons.MorphBackupShield,
                            contentDescription = null,
                            tint = PaperPalette.ChecklistActiveTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Encrypted Local Backup",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = PaperPalette.PrimaryInk
                            )
                        )
                        Text(
                            text = "Export or restore a passphrase-locked .ptabs backup",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(PaperPalette.LineBoxFill)
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                        .paperPress(pressScale = 0.97f, onClick = askToErase)
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(PaperPalette.DeleteIconBg),
                        contentAlignment = Alignment.Center
                    ) {
                        MorphIcon(
                            icon = PaperIcons.MorphCircleX,
                            contentDescription = null,
                            tint = PaperPalette.DeleteIconTint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.clear_all_data),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                color = PaperPalette.DeleteIconTint
                            )
                        )
                        Text(
                            text = stringResource(R.string.clear_all_data_about),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(PaperPalette.LineBoxFill)
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Notes & Trash",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = PaperPalette.PrimaryInk
                        )
                    )
                    Text(
                        text = "Default New Note Color",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = PaperPalette.PrimaryInk
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PaperPalette.PastelSwatches.forEach { swatch ->
                            val selected = swatch.hex.equals(defaultNoteColor, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(swatch.color)
                                    .paperBorder(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) PaperPalette.PrimaryInk else PaperPalette.SwatchBorder,
                                        shape = CircleShape
                                    )
                                    .paperSelected(selected, swatch.name)
                                    .paperPress(pressScale = 0.85f, role = Role.RadioButton) {
                                        FontStyleStore.setDefaultNoteColor(context, swatch.hex)
                                        PaperSonarController.show(
                                            message = "Default color: ${swatch.name}",
                                            tone = SonarTone.NEUTRAL,
                                            key = "setting-default-color"
                                        )
                                    }
                            )
                        }
                    }

                    Text(
                        text = "Auto-Purge Trash After",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = PaperPalette.PrimaryInk
                        )
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FontStyleStore.TRASH_RETENTION_CHOICES.forEach { days ->
                            val selected = trashRetentionDays == days
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        if (selected) PaperPalette.ChecklistActiveBg else PaperPalette.BoardCanvas
                                    )
                                    .paperBorder(
                                        width = if (selected) 1.5.dp else 1.dp,
                                        color = if (selected) PaperPalette.AccentTint else PaperPalette.CardBorder,
                                        shape = RoundedCornerShape(50)
                                    )
                                    .paperPress(pressScale = 0.92f) {
                                        FontStyleStore.setTrashRetentionDays(context, days)
                                        PaperSonarController.show(
                                            message = "Auto-purge after $days ${if (days == 1) "day" else "days"}",
                                            tone = SonarTone.NEUTRAL,
                                            key = "setting-auto-purge"
                                        )
                                    }
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${days}d",
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (selected) PaperPalette.AccentTint else PaperPalette.PrimaryInk
                                )
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(PaperPalette.LineBoxFill)
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "On-Device Security",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = PaperPalette.PrimaryInk
                        )
                    )
                    Text(
                        text = "• Works fully offline, with no internet permission and no cloud sync\n" +
                            "• Your notes are encrypted on this phone with a key that only Android's secure key storage can unlock\n" +
                            "• Backups are locked with a passphrase you choose",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            color = PaperPalette.MutedOliveTaupe
                        )
                    )
                    var showTechDetails by rememberSaveable { mutableStateOf(false) }
                    PaperButton(onClick = { showTechDetails = !showTechDetails }) {
                        Text(if (showTechDetails) "Hide technical details" else "Technical details")
                    }
                    if (showTechDetails) {
                        Text(
                            text = "• Android Keystore (StrongBox when available) wraps the vault key\n" +
                                "• Each note: XChaCha20-Poly1305 → Serpent-256-GCM → AES-256-GCM\n" +
                                "• .ptabs backups: Argon2id, then XChaCha20-Poly1305 → AES-256-GCM\n" +
                                "• Manage Space wipe protection",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(PaperPalette.LineBoxFill)
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                        .paperPress(pressScale = 0.98f) { showAboutDialog = true }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "About PaperTabs & Licenses",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = PaperPalette.PrimaryInk
                            )
                        )
                        Text(
                            text = "Version info, offline privacy pledge & font/library licenses",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                    }
                    MorphIcon(
                        icon = PaperIcons.MorphInfoCircle,
                        contentDescription = "About",
                        tint = PaperPalette.MutedOliveTaupe,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(PaperPalette.LineBoxFill)
                        .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                        .paperPress(pressScale = 0.98f) {
                            ExternalLinks.open(context, ExternalLinks.releasesUrl(context))
                        }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Check for updates",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = PaperPalette.PrimaryInk
                            )
                        )
                        Text(
                            text = "Opens papertabs.liecosys.xyz in your browser. PaperTabs has no internet access, so your browser makes the connection. The link includes your version number so the site can tell you if an update is out. The site doesn't keep it.",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                    }
                    MorphIcon(
                        icon = PaperIcons.MorphExternalLink,
                        contentDescription = "Check for updates",
                        tint = PaperPalette.MutedOliveTaupe,
                        modifier = Modifier
                            .padding(start = 12.dp)
                            .size(20.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BrandText(
                        text = "PaperTabs by LIECOSYS",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            text = "Website",
                            style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe),
                            modifier = Modifier.paperPress(pressScale = 0.96f) { ExternalLinks.open(context, ExternalLinks.SITE_URL) }
                        )
                        Text(
                            text = "liecosys.xyz",
                            style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe),
                            modifier = Modifier.paperPress(pressScale = 0.96f) { ExternalLinks.open(context, ExternalLinks.LIECOSYS_URL) }
                        )
                        Text(
                            text = "GitHub",
                            style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe),
                            modifier = Modifier.paperPress(pressScale = 0.96f) { ExternalLinks.open(context, ExternalLinks.GITHUB_URL) }
                        )
                        Text(
                            text = "Source code",
                            style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe),
                            modifier = Modifier.paperPress(pressScale = 0.96f) { ExternalLinks.open(context, ExternalLinks.REPO_URL) }
                        )
                    }
                }
            }
        }
    }

    if (showAboutDialog) {
        val pkgInfo = remember {
            runCatching {
                context.packageManager.getPackageInfo(context.packageName, 0)
            }.getOrNull()
        }
        val versionLabel = pkgInfo?.versionName ?: "0.1.0"
        val signingCert = remember { ExternalLinks.signingCertSha256(context) }
        PaperAlertDialog(
            shape = RoundedCornerShape(24.dp),
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { showAboutDialog = false },
            containerColor = PaperPalette.BoardCanvas,
            title = {
                BrandText(
                    text = "PaperTabs by LIECOSYS · v$versionLabel",
                    style = MaterialTheme.typography.headlineSmall
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "PaperTabs works fully offline. It has no internet permission and never sends notes, telemetry, or analytics off your device.",
                        fontSize = 13.sp,
                        color = PaperPalette.PrimaryInk
                    )
                    signingCert?.let { cert ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .paperPress(pressScale = 0.98f) {
                                    ExternalLinks.copy(context, "PaperTabs signing key", cert)
                                    Toast.makeText(context, "Fingerprint copied", Toast.LENGTH_SHORT).show()
                                }
                                .padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Signing key SHA-256: ${cert.take(16)}…",
                                fontSize = 12.sp,
                                color = PaperPalette.PrimaryInk
                            )
                            Text(
                                text = "Tap to copy. It should match the fingerprint in the README on GitHub.",
                                fontSize = 12.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.SITE_URL) }) {
                            Text("Website")
                        }
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.LIECOSYS_URL) }) {
                            BrandText("LIECOSYS")
                        }
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.GITHUB_URL) }) {
                            Text("GitHub")
                        }
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.REPO_URL) }) {
                            Text("Source code")
                        }
                    }
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.TERMS_URL) }) {
                            Text("Terms")
                        }
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.PRIVACY_URL) }) {
                            Text("Privacy")
                        }
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.AUP_URL) }) {
                            Text("Acceptable use")
                        }
                    }
                    Text(
                        text = "Source-Available License (LICENSE.md) · Third-Party Open-Source & Font Licenses:\n" +
                            "• AndroidX, Room, Glance & Jetpack Compose (Apache License 2.0)\n" +
                            "• Bouncy Castle Crypto APIs (Bouncy Castle License, MIT-style)\n" +
                            "• Lucide icon shapes (ISC License)\n" +
                            "• Plus Jakarta Sans, Caveat & Comic Neue (SIL Open Font License 1.1)",
                        fontSize = 12.sp,
                        color = PaperPalette.MutedOliveTaupe
                    )
                }
            },
            confirmButton = {
                PaperButton(primary = true, onClick = { showAboutDialog = false }) {
                    Text("Close", color = PaperPalette.PrimaryInk)
                }
            }
        )
    }
}
