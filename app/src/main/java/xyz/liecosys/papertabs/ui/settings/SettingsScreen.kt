// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.settings

import xyz.liecosys.papertabs.ui.components.TopPillRoom
import xyz.liecosys.papertabs.ui.theme.VOICE_JUMPS
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import android.text.format.Formatter
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.security.BackupCryptoManager
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater
import xyz.liecosys.papertabs.ui.components.LocalNewLook
import xyz.liecosys.papertabs.ui.components.ColorDot
import xyz.liecosys.papertabs.ui.components.paperSelected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import xyz.liecosys.papertabs.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.ReminderCheck
import xyz.liecosys.papertabs.ui.board.BackupRestoreDialog
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.components.ColorDots
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperChips
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.PaperSwitchRow
import xyz.liecosys.papertabs.ui.components.PaperTapSurface
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPageWidth
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.sharedSource
import xyz.liecosys.papertabs.ui.components.untilText
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.security.EraseEverythingDialog
import xyz.liecosys.papertabs.ui.security.needsVerificationToErase
import xyz.liecosys.papertabs.ui.theme.AppIconColor
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperFontStyle
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.security.KeyProtection
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.reminder.NoticeBlock
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.openAppSettings
import xyz.liecosys.papertabs.ui.components.openNotificationSettings
import xyz.liecosys.papertabs.ui.components.rememberNoticeBlock
import xyz.liecosys.papertabs.ui.security.LockAgain
import xyz.liecosys.papertabs.ui.security.switchAppLock
import xyz.liecosys.papertabs.ui.start.BackupReminderChips
import xyz.liecosys.papertabs.ui.start.FirstStart
import xyz.liecosys.papertabs.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    viewModel: MainBoardViewModel,
    onNavigateBack: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenNote: (Long) -> Unit,
    onOpenFolder: (Long) -> Unit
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
    val backupReminder by FirstStart.backupReminder.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val settingsScope = rememberCoroutineScope()
    var showBackupDialog by rememberSaveable { mutableStateOf(false) }

    if (showBackupDialog) {
        BackupRestoreDialog(
            viewModel = viewModel,
            onDismiss = { showBackupDialog = false },
            onOpenNote = onOpenNote,
            onOpenFolder = onOpenFolder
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
                    if (msg != null) PaperSonarController.show(message = msg, tone = SonarTone.WARNING)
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

    val resources = LocalResources.current
    var shorterTrash by remember { mutableStateOf<Pair<Int, List<NoteWithLines>>?>(null) }
    fun setTrashDays(days: Int) {
        viewModel.shortenTrash(context, days)
        PaperSonarController.show(
            message = resources.getQuantityString(R.plurals.trash_kept_for, days, days),
            tone = SonarTone.NEUTRAL,
            key = "setting-auto-purge"
        )
    }
    shorterTrash?.let { (days, doomed) ->
        val apply = {
            shorterTrash = null
            setTrashDays(days)
        }
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { shorterTrash = null },
            title = { Text(stringResource(R.string.trash_shorter_title)) },
            text = { Text(pluralStringResource(R.plurals.trash_shorter_about, doomed.size, doomed.size, days)) },
            confirmButton = {
                PaperButton(
                    destructive = true,
                    onClick = {
                        if (doomed.any { it.note.isLocked }) BiometricHelper.lowerProtection(activity) { apply() } else apply()
                    }
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                PaperButton(onClick = { shorterTrash = null }) { Text(stringResource(R.string.cancel)) }
            }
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
                        .paperPress(onClick = onNavigateBack)
                    .clip(CircleShape)
                    .background(PaperPalette.CanvasWell)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MorphIcon(
                        icon = PaperIcons.MorphBackArrow,
                        contentDescription = stringResource(R.string.back),
                        tint = PaperPalette.PrimaryInk,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.settings),
                        style = MaterialTheme.typography.titleMedium.copy(color = PaperPalette.PrimaryInk),
                        modifier = Modifier.semantics { heading() }
                    )
                }
            }
            TopPillRoom()

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .paperPageWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                SettingsSection(stringResource(R.string.settings_look)) {
                    SettingLabel(stringResource(R.string.theme))
                    ThemeChips()
                    Hairline()
                    SettingLabel(stringResource(R.string.app_font))
                    FontChips()
                    Hairline()
                    SettingLabel(stringResource(R.string.app_icon_color), stringResource(R.string.app_icon_color_about))
                    Row(modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth()) {
                        AppIconColor.entries.forEach { iconColor ->
                            val isChosen = iconColor == currentIconColor
                            ColorDot(
                                color = PaperPalette.lightColorFromHex(iconColor.hex),
                                isChosen = isChosen,
                                modifier = Modifier.paperSelected(isChosen, stringResource(R.string.icon_named, stringResource(iconColor.label))),
                                tick = PaperPalette.SearchHighlightInk
                            ) { FontStyleStore.setAppIconColor(context, iconColor) }
                        }
                    }
                    Hairline()
                    PaperSwitchRow(
                        title = stringResource(R.string.haptics),
                        about = stringResource(R.string.haptics_about),
                        checked = hapticsEnabled
                    ) { enabled ->
                        FontStyleStore.setHapticsEnabled(context, enabled)
                        PaperSonarController.show(
                            message = if (enabled) resources.getString(R.string.haptics_on) else resources.getString(R.string.haptics_off),
                            key = "toggle-haptics",
                            tone = SonarTone.NEUTRAL
                        )
                    }
                }

                SettingsSection(stringResource(R.string.settings_notes)) {
                    SettingLabel(stringResource(R.string.new_note_color))
                    ColorDots(
                        modifier = Modifier.widthIn(max = 320.dp),
                        isChosen = { it.storedKey.equals(defaultNoteColor, ignoreCase = true) },
                        onChoose = { swatch ->
                            FontStyleStore.setDefaultNoteColor(context, swatch.storedKey)
                            PaperSonarController.show(
                                message = resources.getString(R.string.new_note_color_set, resources.getString(swatch.label)),
                                tone = SonarTone.NEUTRAL,
                                key = "setting-default-color"
                            )
                        }
                    )
                    Hairline()
                    PaperSwitchRow(
                        title = stringResource(R.string.sort_checked),
                        about = stringResource(R.string.sort_checked_about),
                        checked = autoSortChecked
                    ) { enabled ->
                        FontStyleStore.setAutoSortChecked(context, enabled)
                        PaperSonarController.show(
                            message = if (enabled) resources.getString(R.string.sort_checked_on) else resources.getString(R.string.sort_checked_off),
                            key = "toggle-auto-sort",
                            tone = SonarTone.NEUTRAL
                        )
                    }
                    Hairline()
                    PictureRows()
                }

                SettingsSection(stringResource(R.string.voice_settings)) { VoiceRows() }

                SettingsSection(stringResource(R.string.reminders_and_timers)) { ReminderRows(viewModel.lastReminderCheck()) }

                SettingsSection(stringResource(R.string.settings_privacy)) {
                    PaperSwitchRow(
                        title = stringResource(R.string.app_lock),
                        about = stringResource(R.string.app_lock_about),
                        checked = appLockEnabled
                    ) { switchAppLock(activity, it) }
                    AnimatedVisibility(
                        visible = appLockEnabled,
                        enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
                        exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade())
                    ) { LockAgainChoice(activity) }
                    Hairline()
                    PaperSwitchRow(
                        title = stringResource(R.string.hide_titles),
                        about = stringResource(R.string.hide_titles_about),
                        checked = hideLockedTitles
                    ) { enabled ->
                        val apply = {
                            FontStyleStore.setHideLockedTitles(context, enabled)
                            PaperSonarController.show(
                                message = if (enabled) resources.getString(R.string.titles_hidden) else resources.getString(R.string.titles_shown),
                                key = "toggle-hide-titles",
                                tone = SonarTone.NEUTRAL
                            )
                        }
                        if (enabled) apply() else BiometricHelper.lowerProtection(activity) { apply() }
                    }
                    Hairline()
                    PaperSwitchRow(
                        title = stringResource(R.string.block_screenshots),
                        about = stringResource(R.string.block_screenshots_about),
                        checked = flagSecureEnabled
                    ) { enabled ->
                        val apply = {
                            FontStyleStore.setFlagSecureEnabled(context, enabled)
                            PaperSonarController.show(
                                message = if (enabled) resources.getString(R.string.screenshots_blocked) else resources.getString(R.string.screenshots_allowed),
                                key = "toggle-screenshots",
                                tone = SonarTone.NEUTRAL
                            )
                        }
                        if (enabled) apply() else BiometricHelper.lowerProtection(activity) { apply() }
                    }
                    Hairline()
                    val privateKeyboard by FontStyleStore.privateKeyboard.collectAsStateWithLifecycle()
                    PaperSwitchRow(
                        title = stringResource(R.string.private_keyboard),
                        about = stringResource(R.string.private_keyboard_about),
                        checked = privateKeyboard
                    ) { enabled ->
                        val apply = {
                            FontStyleStore.setPrivateKeyboard(context, enabled)
                        }
                        if (enabled) apply() else BiometricHelper.lowerProtection(activity) { apply() }
                    }
                    Hairline()
                    KeptOnThisPhone()
                }

                SettingsSection(stringResource(R.string.settings_keep)) {
                    SettingsRow(
                        title = stringResource(R.string.backup_and_restore),
                        about = stringResource(R.string.backup_row_about),
                        icon = PaperIcons.MorphBackup,
                        onClick = { showBackupDialog = true }
                    )
                    SettingLabel(stringResource(R.string.backup_reminder), stringResource(R.string.backup_reminder_about))
                    BackupReminderChips(backupReminder) { FirstStart.setBackupReminder(context, it) }
                    Hairline()
                    SettingsRow(
                        title = stringResource(R.string.trash),
                        about = if (uiState.trashedNotes.isEmpty()) {
                            stringResource(R.string.trash_is_empty)
                        } else {
                            pluralStringResource(R.plurals.notes_count, uiState.trashedNotes.size, uiState.trashedNotes.size)
                        },
                        icon = PaperIcons.MorphTrashIdle,
                        tint = PaperPalette.DeleteIconTint,
                        modifier = Modifier.sharedSource("trash"),
                        onClick = onOpenTrash
                    )
                    SettingLabel(stringResource(R.string.trash_after))
                    PaperChips {
                        FontStyleStore.TRASH_RETENTION_CHOICES.forEach { days ->
                            PaperChip(pluralStringResource(R.plurals.days, days, days), trashRetentionDays == days, {
                                val doomed = uiState.trashedNotes.filter { it.isOlderThan(days) }
                                if (doomed.isEmpty()) setTrashDays(days) else shorterTrash = days to doomed
                            })
                        }
                    }
                    Hairline()
                    SettingsRow(
                        title = stringResource(R.string.clear_all_data),
                        about = stringResource(R.string.clear_all_data_about),
                        icon = PaperIcons.MorphCircleX,
                        tint = PaperPalette.DeleteIconTint,
                        ink = PaperPalette.DeleteIconTint,
                        onClick = askToErase
                    )
                }

                SettingsSection(stringResource(R.string.about)) {
                    SettingsRow(
                        title = stringResource(R.string.about_row),
                        about = stringResource(R.string.about_row_about),
                        icon = PaperIcons.MorphInfoCircle,
                        onClick = { showAboutDialog = true }
                    )
                    Hairline()
                    SettingsRow(
                        title = stringResource(R.string.show_intro),
                        about = stringResource(R.string.show_intro_about),
                        icon = PaperIcons.MorphPage,
                        onClick = FirstStart::showAgain
                    )
                    Hairline()
                    SettingsRow(
                        title = stringResource(R.string.check_updates),
                        about = stringResource(R.string.check_updates_about),
                        icon = PaperIcons.MorphExternalLink,
                        onClick = { ExternalLinks.open(context, ExternalLinks.releasesUrl(context)) }
                    )
                    Hairline()
                    SettingsRow(
                        title = stringResource(R.string.report_problem),
                        about = stringResource(R.string.report_problem_about),
                        icon = PaperIcons.MorphExternalLink,
                        onClick = { ExternalLinks.open(context, ExternalLinks.PROBLEM_URL) }
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "PaperTabs by LIECOSYS",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = stringResource(R.string.version_label, remember { ExternalLinks.versionName(context) }),
                        style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe)
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) {
                        FooterLink(stringResource(R.string.website), ExternalLinks.SITE_URL)
                        FooterLink("liecosys.xyz", ExternalLinks.LIECOSYS_URL)
                        FooterLink("GitHub", ExternalLinks.GITHUB_URL)
                        FooterLink(stringResource(R.string.source_code), ExternalLinks.REPO_URL)
                    }
                }
            }
        }
    }

    if (showAboutDialog) {
        val versionLabel = remember { ExternalLinks.versionName(context) }
        var showCredits by rememberSaveable { mutableStateOf(false) }
        val signingCert = remember { ExternalLinks.signingCertSha256(context) }
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { showAboutDialog = false },
            containerColor = PaperPalette.BoardCanvas,
            title = {
                Column {
                    Text(text = "PaperTabs by LIECOSYS", style = MaterialTheme.typography.titleLarge)
                    Text(
                        text = stringResource(R.string.version_label, versionLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = PaperPalette.MutedOliveTaupe
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.about_offline),
                        style = MaterialTheme.typography.bodySmall,
                        color = PaperPalette.PrimaryInk
                    )
                    signingCert?.let { cert ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .paperPress {
                                    ExternalLinks.copy(context, "PaperTabs signing key", cert)
                                    Toast.makeText(context, resources.getString(R.string.signing_key_copied), Toast.LENGTH_SHORT).show()
                                }
                                .clip(RoundedCornerShape(PaperTokens.CornerSmall))
                                .padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(stringResource(R.string.signing_key), style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = remember(cert) { inFours(cert) },
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                            )
                            Text(stringResource(R.string.signing_key_about), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.SITE_URL) }) {
                            Text(stringResource(R.string.website))
                        }
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.LIECOSYS_URL) }) {
                            Text("LIECOSYS")
                        }
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.GITHUB_URL) }) {
                            Text("GitHub")
                        }
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.REPO_URL) }) {
                            Text(stringResource(R.string.source_code))
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.TERMS_URL) }) {
                            Text(stringResource(R.string.terms))
                        }
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.PRIVACY_URL) }) {
                            Text(stringResource(R.string.privacy))
                        }
                        PaperButton(onClick = { ExternalLinks.open(context, ExternalLinks.AUP_URL) }) {
                            Text(stringResource(R.string.acceptable_use))
                        }
                    }
                    Text(
                        text = stringResource(R.string.licenses_heading),
                        style = MaterialTheme.typography.labelSmall
                    )
                    Text(
                        text = stringResource(R.string.licenses_list),
                        style = MaterialTheme.typography.labelSmall.copy(textIndent = BulletIndent)
                    )
                    PaperButton(onClick = { showCredits = true }) {
                        Text(stringResource(R.string.license_texts))
                    }
                }
            },
            confirmButton = {
                PaperButton(primary = true, onClick = { showAboutDialog = false }) {
                    Text(stringResource(R.string.close))
                }
            }
        )
        if (showCredits) CreditsSheet(onClose = { showCredits = false })
    }
}

private fun NoteWithLines.isOlderThan(days: Int): Boolean =
    (note.deletedAt ?: return false) < System.currentTimeMillis() - days * DateUtils.DAY_IN_MILLIS

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(PaperTokens.CornerMedium)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(color = PaperPalette.PrimaryInk),
            modifier = Modifier.padding(start = 16.dp, top = 8.dp).semantics { heading() }
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(PaperPalette.CanvasWell)
                .paperBorder(1.dp, PaperPalette.CardBorder, shape)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
private fun Hairline() = Box(Modifier.fillMaxWidth().height(1.dp).background(PaperPalette.CardBorder))

@Composable
private fun SettingLabel(title: String, about: String? = null) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall.copy(color = PaperPalette.PrimaryInk))
        if (about != null) Text(about, style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe))
    }
}

@Composable
private fun SettingsRow(
    title: String,
    about: String,
    icon: MorphIconData,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = PaperPalette.MutedOliveTaupe,
    ink: Color = PaperPalette.PrimaryInk
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .paperPress(onClick = onClick)
            .heightIn(min = PaperTokens.Touch),
        horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space3),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(color = ink))
            Text(about, style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe))
        }
        MorphIcon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(PaperTokens.IconMedium))
    }
}

@Composable
private fun LockAgainChoice(activity: FragmentActivity?) {
    val context = LocalContext.current
    val chosen by FontStyleStore.lockAgain.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingLabel(stringResource(R.string.lock_again), stringResource(R.string.lock_again_about))
        PaperChips {
            LockAgain.entries.forEach { choice ->
                PaperChip(stringResource(choice.label), choice == chosen, {
                    val apply = { FontStyleStore.setLockAgain(context, choice) }
                    if (choice.graceMs <= chosen.graceMs) apply() else BiometricHelper.lowerProtection(activity) { apply() }
                })
            }
        }
    }
}

@Composable
private fun KeptOnThisPhone() {
    val small = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe)
    var showTechDetails by rememberSaveable { mutableStateOf(false) }
    val isOpen = stringResource(if (showTechDetails) R.string.expanded else R.string.collapsed)
    Text(text = stringResource(R.string.security_points), style = small.copy(textIndent = BulletIndent))
    PaperButton(onClick = { showTechDetails = !showTechDetails }, modifier = Modifier.semantics { stateDescription = isOpen }) {
        Text(if (showTechDetails) stringResource(R.string.hide_details) else stringResource(R.string.technical_details))
    }
    AnimatedVisibility(
        visible = showTechDetails,
        enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
        exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade())
    ) {
        val protection by produceState<KeyProtection?>(null) { value = withContext(Dispatchers.IO) { NoteCryptoVault.keyProtection() } }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            protection?.let { level ->
                val name = when (level) {
                    KeyProtection.StrongBox -> R.string.key_strongbox
                    KeyProtection.Hardware -> R.string.key_hardware
                    KeyProtection.Software -> R.string.key_software
                }
                Text(stringResource(R.string.key_protection, stringResource(name)), style = small.copy(color = PaperPalette.PrimaryInk))
                if (level == KeyProtection.Software) {
                    Text(stringResource(R.string.key_software_warning), style = small.copy(color = PaperPalette.DeleteIconTint))
                }
            }
            Text(text = stringResource(R.string.security_details), style = small.copy(textIndent = BulletIndent))
        }
    }
}

@Composable
private fun ReminderRows(lastCheck: ReminderCheck?) {
    val context = LocalContext.current
    val tellsAfterDestruct by FontStyleStore.tellsAfterDestruct.collectAsStateWithLifecycle()
    val block by rememberNoticeBlock(ReminderNotices.REMINDERS)
    val isBlocked = block != NoticeBlock.None
    SettingsRow(
        title = stringResource(R.string.notifications),
        about = stringResource(if (isBlocked) R.string.notifications_off else R.string.state_on),
        icon = if (isBlocked) PaperIcons.MorphBell else PaperIcons.MorphBellActive,
        tint = if (isBlocked) PaperPalette.DeleteIconTint else PaperPalette.MutedOliveTaupe,
        onClick = { openNotificationSettings(context, ReminderNotices.REMINDERS) }
    )
    if (!remember(block) { NoteReminderScheduler.isExact(context) }) {
        Hairline()
        SettingsRow(
            title = stringResource(R.string.exact_reminders),
            about = stringResource(R.string.exact_reminders_about),
            icon = PaperIcons.MorphBell,
            tint = PaperPalette.DeleteIconTint,
            onClick = { openAppSettings(context) }
        )
    }
    if (lastCheck != null) {
        Text(
            text = stringResource(
                if (lastCheck.worked) R.string.reminders_checked else R.string.reminders_check_failed,
                untilText(context, lastCheck.at)
            ),
            style = MaterialTheme.typography.bodySmall.copy(
                color = if (lastCheck.worked) PaperPalette.MutedOliveTaupe else PaperPalette.DeleteIconTint
            )
        )
    }
    Hairline()
    PaperSwitchRow(
        title = stringResource(R.string.tell_after_destruct),
        about = stringResource(R.string.tell_after_destruct_about),
        checked = tellsAfterDestruct
    ) { enabled ->
        FontStyleStore.setTellsAfterDestruct(context, enabled)
    }
}

private val BulletIndent = TextIndent(restLine = 0.75.em)

internal fun inFours(key: String): String = key.chunked(4).joinToString(" ")

@Composable
private fun FooterLink(text: String, url: String) {
    val context = LocalContext.current
    PaperTapSurface(onClick = { ExternalLinks.open(context, url) }) {
        Text(text, style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VoiceRows() {
    val context = LocalContext.current
    val isHigh by FontStyleStore.highQualityVoice.collectAsStateWithLifecycle()
    val onCards by FontStyleStore.voiceOnCards.collectAsStateWithLifecycle()
    val jump by FontStyleStore.voiceJumpSeconds.collectAsStateWithLifecycle()
    PaperSwitchRow(
        title = stringResource(R.string.voice_high_quality),
        about = stringResource(R.string.voice_high_quality_hint),
        checked = isHigh
    ) { FontStyleStore.setHighQualityVoice(context, it) }
    PaperSwitchRow(
        title = stringResource(R.string.voice_on_cards),
        about = stringResource(R.string.voice_on_cards_hint),
        checked = onCards
    ) { FontStyleStore.setVoiceOnCards(context, it) }
    Text(
        stringResource(R.string.voice_jump),
        style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.PrimaryInk),
        modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        VOICE_JUMPS.forEach { seconds ->
            PaperChip(stringResource(R.string.voice_seconds, seconds), jump == seconds, { FontStyleStore.setVoiceJumpSeconds(context, seconds) })
        }
    }
}

@Composable
private fun PictureRows() {
    val context = LocalContext.current
    val onBoard by FontStyleStore.boardPictures.collectAsStateWithLifecycle()
    val onWidgets by FontStyleStore.widgetPictures.collectAsStateWithLifecycle()
    val isFull by FontStyleStore.fullPictures.collectAsStateWithLifecycle()
    var isWarning by remember { mutableStateOf(false) }
    val used by produceState(0L) {
        value = withContext(Dispatchers.IO) { PictureStore(context.applicationContext).totalBytes() }
    }
    PaperSwitchRow(
        title = stringResource(R.string.pictures_on_board),
        about = stringResource(R.string.pictures_on_board_about),
        checked = onBoard
    ) { FontStyleStore.setBoardPictures(context, it) }
    PaperSwitchRow(
        title = stringResource(R.string.pictures_on_widgets),
        about = stringResource(R.string.pictures_on_widgets_about),
        checked = onWidgets
    ) {
        FontStyleStore.setWidgetPictures(context, it)
        PaperNoteWidgetUpdater.request(context.applicationContext)
    }
    PaperSwitchRow(
        title = stringResource(R.string.full_quality),
        about = stringResource(
            R.string.full_quality_about,
            Formatter.formatShortFileSize(context, used),
            Formatter.formatShortFileSize(context, BackupCryptoManager.LARGEST_PICTURES)
        ),
        checked = isFull
    ) { if (it) isWarning = true else FontStyleStore.setFullPictures(context, false) }
    if (isWarning) {
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { isWarning = false },
            title = { Text(stringResource(R.string.full_quality_warning_title)) },
            text = { Text(stringResource(R.string.full_quality_warning)) },
            dismissButton = { PaperButton(onClick = { isWarning = false }) { Text(stringResource(R.string.cancel)) } },
            confirmButton = {
                PaperButton(primary = true, onClick = {
                    isWarning = false
                    FontStyleStore.setFullPictures(context, true)
                }) { Text(stringResource(R.string.turn_on)) }
            }
        )
    }
}
