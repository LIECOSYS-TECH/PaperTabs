// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.settings

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.repository.ReminderCheck
import xyz.liecosys.papertabs.data.security.BackupCipher
import xyz.liecosys.papertabs.data.security.KeyProtection
import xyz.liecosys.papertabs.data.security.NoteCryptoVault
import xyz.liecosys.papertabs.data.settings.AppIconColor
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.VOICE_JUMPS
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.reminder.NoticeBlock
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.ui.components.ColorDot
import xyz.liecosys.papertabs.ui.components.ColorDots
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperChips
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.PaperTapSurface
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.openAppSettings
import xyz.liecosys.papertabs.ui.components.openNotificationSettings
import xyz.liecosys.papertabs.ui.components.paperSelected
import xyz.liecosys.papertabs.ui.components.rememberNoticeBlock
import xyz.liecosys.papertabs.ui.components.sharedSource
import xyz.liecosys.papertabs.ui.components.untilText
import xyz.liecosys.papertabs.ui.security.LockAgain
import xyz.liecosys.papertabs.ui.security.OwnerCheck
import xyz.liecosys.papertabs.ui.security.rememberLastBackup
import xyz.liecosys.papertabs.ui.security.switchAppLock
import xyz.liecosys.papertabs.ui.start.BackupReminderChips
import xyz.liecosys.papertabs.ui.start.FirstStart
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater

private fun say(message: String, key: String) = PaperSonarController.show(message = message, tone = SonarTone.NEUTRAL, key = key)

@Composable
internal fun LookSection() = SettingsSection(stringResource(R.string.settings_look)) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val currentIconColor by AppSettings.iconColor.collectAsStateWithLifecycle()
    val hapticsEnabled by AppSettings.hapticsEnabled.collectAsStateWithLifecycle()
    SettingBlock {
        SettingLabel(stringResource(R.string.theme))
        ThemeChips()
    }
    Hairline()
    SettingBlock {
        SettingLabel(stringResource(R.string.app_font))
        FontChips()
    }
    Hairline()
    SettingBlock {
        SettingLabel(stringResource(R.string.app_icon_color), stringResource(R.string.app_icon_color_about))
        Row(modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth()) {
            AppIconColor.entries.forEach { iconColor ->
                val isChosen = iconColor == currentIconColor
                ColorDot(
                    color = PaperPalette.lightColorFromHex(iconColor.hex),
                    isChosen = isChosen,
                    modifier = Modifier.paperSelected(isChosen, stringResource(R.string.icon_named, stringResource(iconColor.label))),
                    tick = PaperPalette.SearchHighlightInk
                ) { AppSettings.iconColor.set(context, iconColor) }
            }
        }
    }
    Hairline()
    SettingSwitch(
        title = stringResource(R.string.haptics),
        about = stringResource(R.string.haptics_about),
        checked = hapticsEnabled
    ) { enabled ->
        AppSettings.hapticsEnabled.set(context, enabled)
        say(resources.getString(if (enabled) R.string.haptics_on else R.string.haptics_off), key = "toggle-haptics")
    }
}

@Composable
internal fun NotesSection() = SettingsSection(stringResource(R.string.settings_notes)) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val defaultNoteColor by AppSettings.defaultNoteColor.collectAsStateWithLifecycle()
    val autoSortChecked by AppSettings.autoSortChecked.collectAsStateWithLifecycle()
    val ticksOnBoard by AppSettings.ticksOnBoard.collectAsStateWithLifecycle()
    SettingBlock {
        SettingLabel(stringResource(R.string.new_note_color))
        ColorDots(
            modifier = Modifier.widthIn(max = 320.dp),
            isChosen = { it.storedKey.equals(defaultNoteColor, ignoreCase = true) },
            onChoose = { swatch ->
                AppSettings.defaultNoteColor.set(context, swatch.storedKey)
                say(resources.getString(R.string.new_note_color_set, resources.getString(swatch.label)), key = "setting-default-color")
            }
        )
    }
    Hairline()
    SettingSwitch(
        title = stringResource(R.string.sort_checked),
        about = stringResource(R.string.sort_checked_about),
        checked = autoSortChecked
    ) { enabled ->
        AppSettings.autoSortChecked.set(context, enabled)
        say(resources.getString(if (enabled) R.string.sort_checked_on else R.string.sort_checked_off), key = "toggle-auto-sort")
    }
    Hairline()
    SettingSwitch(
        title = stringResource(R.string.tick_on_board),
        about = stringResource(R.string.tick_on_board_about),
        checked = ticksOnBoard
    ) { AppSettings.ticksOnBoard.set(context, it) }
    Hairline()
    PictureRows()
}

@Composable
internal fun PrivacySection(activity: FragmentActivity?) = SettingsSection(stringResource(R.string.settings_privacy)) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val appLockEnabled by AppSettings.appLockEnabled.collectAsStateWithLifecycle()
    val hideLockedTitles by AppSettings.hideLockedTitles.collectAsStateWithLifecycle()
    val flagSecureEnabled by AppSettings.flagSecureEnabled.collectAsStateWithLifecycle()
    val privateKeyboard by AppSettings.privateKeyboard.collectAsStateWithLifecycle()
    val guarded = { isSafer: Boolean, apply: () -> Unit -> if (isSafer) apply() else OwnerCheck.lowerProtection(activity) { apply() } }
    SettingSwitch(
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
    SettingSwitch(
        title = stringResource(R.string.hide_titles),
        about = stringResource(R.string.hide_titles_about),
        checked = hideLockedTitles
    ) { enabled ->
        guarded(enabled) {
            AppSettings.hideLockedTitles.set(context, enabled)
            say(resources.getString(if (enabled) R.string.titles_hidden else R.string.titles_shown), key = "toggle-hide-titles")
        }
    }
    Hairline()
    SettingSwitch(
        title = stringResource(R.string.block_screenshots),
        about = stringResource(R.string.block_screenshots_about),
        checked = flagSecureEnabled
    ) { enabled ->
        guarded(enabled) {
            AppSettings.flagSecureEnabled.set(context, enabled)
            say(
                resources.getString(if (enabled) R.string.screenshots_blocked else R.string.screenshots_allowed),
                key = "toggle-screenshots"
            )
        }
    }
    Hairline()
    SettingSwitch(
        title = stringResource(R.string.private_keyboard),
        about = stringResource(R.string.private_keyboard_about),
        checked = privateKeyboard
    ) { enabled ->
        guarded(enabled) { AppSettings.privateKeyboard.set(context, enabled) }
    }
    Hairline()
    KeptOnThisPhone()
}

@Composable
internal fun KeepSection(
    trashed: List<NoteWithLines>,
    onBackup: () -> Unit,
    onOpenTrash: () -> Unit,
    onTrashDays: (Int) -> Unit,
    onErase: () -> Unit
) = SettingsSection(stringResource(R.string.settings_keep)) {
    val context = LocalContext.current
    val backupReminder by FirstStart.backupReminder.collectAsStateWithLifecycle()
    val trashRetentionDays by AppSettings.trashRetentionDays.collectAsStateWithLifecycle()
    SettingsRow(
        title = stringResource(R.string.backup_and_restore),
        about = stringResource(R.string.backup_row_about),
        icon = PaperIcons.MorphBackup,
        onClick = { onBackup() },
        note = rememberLastBackup()
    )
    Hairline()
    SettingBlock {
        SettingLabel(stringResource(R.string.backup_reminder), stringResource(R.string.backup_reminder_about))
        BackupReminderChips(backupReminder) { FirstStart.setBackupReminder(context, it) }
    }
    Hairline()
    SettingsRow(
        title = stringResource(R.string.trash),
        about = if (trashed.isEmpty()) {
            stringResource(R.string.trash_is_empty)
        } else {
            pluralStringResource(R.plurals.notes_count, trashed.size, trashed.size)
        },
        icon = PaperIcons.MorphTrashIdle,
        tint = PaperPalette.DeleteIconTint,
        modifier = Modifier.sharedSource("trash"),
        onClick = onOpenTrash
    )
    Hairline()
    SettingBlock {
        SettingLabel(stringResource(R.string.trash_after))
        PaperChips {
            AppSettings.TRASH_RETENTION_CHOICES.forEach { days ->
                PaperChip(pluralStringResource(R.plurals.days, days, days), trashRetentionDays == days, { onTrashDays(days) })
            }
        }
    }
    Hairline()
    SettingsRow(
        title = stringResource(R.string.clear_all_data),
        about = stringResource(R.string.clear_all_data_about),
        icon = PaperIcons.MorphCircleX,
        tint = PaperPalette.DeleteIconTint,
        ink = PaperPalette.DeleteIconTint,
        onClick = onErase
    )
}

@Composable
internal fun AboutSection(onAbout: () -> Unit) = SettingsSection(stringResource(R.string.about)) {
    val context = LocalContext.current
    SettingsRow(
        title = stringResource(R.string.about_row),
        about = stringResource(R.string.about_row_about),
        icon = PaperIcons.MorphInfoCircle,
        onClick = { onAbout() }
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
        onClick = { ExternalLinks.reportProblem(context) }
    )
    var showsStops by rememberSaveable { mutableStateOf(false) }
    Hairline()
    SettingsRow(
        title = stringResource(R.string.stops_row),
        about = stringResource(R.string.stops_row_about),
        icon = PaperIcons.MorphInfoCircle,
        onClick = { showsStops = true }
    )
    if (showsStops) StopsSheet(onClose = { showsStops = false })
}

@Composable
internal fun SettingsFooter() {
    val context = LocalContext.current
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

@Composable
private fun LockAgainChoice(activity: FragmentActivity?) {
    val context = LocalContext.current
    val chosen by AppSettings.lockAgain.collectAsStateWithLifecycle()
    Column {
        Hairline()
        SettingBlock {
            SettingLabel(stringResource(R.string.lock_again), stringResource(R.string.lock_again_about))
            PaperChips {
                LockAgain.entries.forEach { choice ->
                    PaperChip(stringResource(choice.label), choice == chosen, {
                        val apply = { AppSettings.lockAgain.set(context, choice) }
                        if (choice.graceMs <= chosen.graceMs) apply() else OwnerCheck.lowerProtection(
                            activity,
                            R.string.change_protection_reason
                        ) { apply() }
                    })
                }
            }
        }
    }
}

@Composable
private fun KeptOnThisPhone() {
    val small = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe)
    var showTechDetails by rememberSaveable { mutableStateOf(false) }
    val isOpen = stringResource(if (showTechDetails) R.string.expanded else R.string.collapsed)
    SettingBlock {
        BulletText(stringResource(R.string.security_points), small)
        Column {
            PaperButton(onClick = { showTechDetails = !showTechDetails }, modifier = Modifier.semantics { stateDescription = isOpen }) {
                Text(if (showTechDetails) stringResource(R.string.hide_details) else stringResource(R.string.technical_details))
            }
            AnimatedVisibility(
                visible = showTechDetails,
                enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
                exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade())
            ) {
                val protection by produceState<KeyProtection?>(null) { value = withContext(Dispatchers.IO) { NoteCryptoVault.keyProtection() } }
                Column(Modifier.padding(top = PaperTokens.Space2), verticalArrangement = Arrangement.spacedBy(PaperTokens.Space2)) {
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
                    BulletText(stringResource(R.string.security_details), small)
                }
            }
        }
    }
}

@Composable
internal fun ReminderRows(lastCheck: ReminderCheck?) {
    val context = LocalContext.current
    val tellsAfterDestruct by AppSettings.tellsAfterDestruct.collectAsStateWithLifecycle()
    val block by rememberNoticeBlock(ReminderNotices.REMINDERS)
    val isBlocked = block != NoticeBlock.None
    SettingsRow(
        title = stringResource(R.string.notifications),
        about = stringResource(if (isBlocked) R.string.notifications_off else R.string.state_on),
        icon = if (isBlocked) PaperIcons.MorphBell else PaperIcons.MorphBellActive,
        tint = if (isBlocked) PaperPalette.DeleteIconTint else PaperPalette.MutedOliveTaupe,
        note = lastCheck?.let {
            stringResource(if (it.worked) R.string.reminders_checked else R.string.reminders_check_failed, untilText(context, it.at))
        },
        noteInk = if (lastCheck?.worked == false) PaperPalette.DeleteIconTint else PaperPalette.MutedOliveTaupe,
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
    Hairline()
    SettingSwitch(
        title = stringResource(R.string.tell_after_destruct),
        about = stringResource(R.string.tell_after_destruct_about),
        checked = tellsAfterDestruct
    ) { enabled ->
        AppSettings.tellsAfterDestruct.set(context, enabled)
    }
}

@Composable
private fun FooterLink(text: String, url: String) {
    val context = LocalContext.current
    PaperTapSurface(onClick = { ExternalLinks.open(context, url) }) {
        Text(text, style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe))
    }
}

@Composable
internal fun VoiceRows() {
    val context = LocalContext.current
    val isHigh by AppSettings.highQualityVoice.collectAsStateWithLifecycle()
    val onCards by AppSettings.voiceOnCards.collectAsStateWithLifecycle()
    val jump by AppSettings.voiceJumpSeconds.collectAsStateWithLifecycle()
    SettingSwitch(
        title = stringResource(R.string.voice_high_quality),
        about = stringResource(R.string.voice_high_quality_hint),
        checked = isHigh
    ) { AppSettings.highQualityVoice.set(context, it) }
    Hairline()
    SettingSwitch(
        title = stringResource(R.string.voice_on_cards),
        about = stringResource(R.string.voice_on_cards_hint),
        checked = onCards
    ) { AppSettings.voiceOnCards.set(context, it) }
    Hairline()
    SettingBlock {
        SettingLabel(stringResource(R.string.voice_jump))
        PaperChips {
            VOICE_JUMPS.forEach { seconds ->
                PaperChip(
                    stringResource(R.string.voice_seconds, seconds),
                    jump == seconds,
                    { AppSettings.voiceJumpSeconds.set(context, seconds) }
                )
            }
        }
    }
}

@Composable
private fun PictureRows() {
    val context = LocalContext.current
    val onBoard by AppSettings.boardPictures.collectAsStateWithLifecycle()
    val onWidgets by AppSettings.widgetPictures.collectAsStateWithLifecycle()
    val isFull by AppSettings.fullPictures.collectAsStateWithLifecycle()
    var isWarning by remember { mutableStateOf(false) }
    val used by produceState(0L) {
        value = withContext(Dispatchers.IO) { PictureStore(context.applicationContext).totalBytes() }
    }
    SettingSwitch(
        title = stringResource(R.string.pictures_on_board),
        about = stringResource(R.string.pictures_on_board_about),
        checked = onBoard
    ) { AppSettings.boardPictures.set(context, it) }
    Hairline()
    SettingSwitch(
        title = stringResource(R.string.pictures_on_widgets),
        about = stringResource(R.string.pictures_on_widgets_about),
        checked = onWidgets
    ) {
        AppSettings.widgetPictures.set(context, it)
        PaperNoteWidgetUpdater.request(context.applicationContext)
    }
    Hairline()
    SettingSwitch(
        title = stringResource(R.string.full_quality),
        about = stringResource(
            R.string.full_quality_about,
            Formatter.formatShortFileSize(context, used),
            Formatter.formatShortFileSize(context, BackupCipher.LARGEST_PICTURES)
        ),
        checked = isFull
    ) { if (it) isWarning = true else AppSettings.fullPictures.set(context, false) }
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
                    AppSettings.fullPictures.set(context, true)
                }) { Text(stringResource(R.string.turn_on)) }
            }
        )
    }
}
