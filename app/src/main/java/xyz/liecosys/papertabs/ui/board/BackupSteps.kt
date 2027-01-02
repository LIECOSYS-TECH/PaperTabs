// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.ClipData
import android.content.ClipboardManager
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.CopiedTextCleaner
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.SensitiveClipboard
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.security.OwnerCheck
import xyz.liecosys.papertabs.ui.start.KeepScene
import xyz.liecosys.papertabs.ui.start.rememberShow
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

private val SWING = 6.dp

@Composable
internal fun BackupForm.MenuStep(pickBackup: () -> Unit) {
    Text(
        text = stringResource(R.string.backup_about),
        style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe)
    )
    Spacer(modifier = Modifier.height(4.dp))
    BigChoice(
        icon = PaperIcons.MorphBackup,
        tint = PaperPalette.AccentTint,
        fill = PaperPalette.PastelSkyBlue,
        title = stringResource(R.string.make_backup),
        about = stringResource(
            when {
                !hasAnythingToBackup -> R.string.nothing_to_back_up
                lockedCount > 0 -> R.string.backup_with_locked
                else -> R.string.backup_without_locked
            }
        ),
        onClick = { startBackup() }
    )
    BigChoice(
        icon = PaperIcons.MorphRestoreArrow,
        tint = PaperPalette.PrimaryInk,
        fill = PaperPalette.SurfaceCard,
        title = stringResource(R.string.restore_from_file),
        about = stringResource(R.string.restore_from_file_about),
        isEnabled = !isBusy,
        onClick = pickBackup
    )
    Problem(errorText)
}

@Composable
private fun BigChoice(
    icon: MorphIconData,
    tint: Color,
    fill: Color,
    title: String,
    about: String,
    isEnabled: Boolean = true,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .paperPress(enabled = isEnabled, onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
            .background(fill)
            .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(PaperTokens.CornerMedium))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MorphIcon(
            icon = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(PaperTokens.IconLarge)
        )
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = PaperPalette.PrimaryInk
            )
            Text(
                text = about,
                style = MaterialTheme.typography.bodySmall,
                color = PaperPalette.MutedOliveTaupe
            )
        }
    }
}

@Composable
internal fun BackupForm.SavedStep() {
    val done = saved ?: return
    val shape = RoundedCornerShape(PaperTokens.CornerMedium)
    val small = MaterialTheme.typography.bodySmall
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(PaperPalette.PastelSkyBlue)
            .paperBorder(1.dp, PaperPalette.CardBorder, shape)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MorphIcon(PaperIcons.MorphBackup, null, tint = PaperPalette.AccentTint, modifier = Modifier.size(PaperTokens.IconLarge))
        Column {
            Text(done.name, style = small, color = PaperPalette.PrimaryInk)
            if (done.isTextOnly) Text(stringResource(R.string.backup_was_text_only), style = small, color = PaperPalette.MutedOliveTaupe)
            done.missing.forEach { Text(it, style = small, color = PaperPalette.DeleteIconTint) }
        }
    }
    Text(
        text = stringResource(R.string.backup_copy_elsewhere),
        style = MaterialTheme.typography.bodyMedium,
        color = PaperPalette.PrimaryInk
    )
}

@Composable
internal fun Problem(text: String?) {
    if (text != null) Text(text = text, color = PaperPalette.DeleteIconTint, style = MaterialTheme.typography.bodySmall)
}

@Composable
internal fun BackupForm.PickStep() {
    Box(Modifier.fillMaxWidth().height(190.dp)) { KeepScene(rememberShow(isOn = true, millis = 1_450), isOpening = true) }
    Text(
        text = stringResource(R.string.restore_pick_about),
        style = MaterialTheme.typography.bodyMedium,
        color = PaperPalette.PrimaryInk
    )
    Problem(errorText)
}

@Composable
internal fun BackupForm.LockedWarningStep() {
    Text(
        text = pluralStringResource(R.plurals.locked_in_new_backup, lockedCount, lockedCount),
        style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.PrimaryInk)
    )
    Text(
        text = stringResource(R.string.verify_to_continue),
        style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe)
    )
    Problem(errorText)
    if (isKeyLost) {
        Text(
            text = pluralStringResource(R.plurals.backup_key_lost, lockedCount, lockedCount),
            style = MaterialTheme.typography.bodySmall,
            color = PaperPalette.PrimaryInk
        )
        PaperButton(primary = true, onClick = { goOnWithoutLocked() }) { Text(stringResource(R.string.back_up_without_locked)) }
    }
}

@Composable
internal fun BackupForm.ExportStep() {
    val clipboard = LocalClipboard.current
    val pictureBytes by produceState(0L) { value = viewModel.backup.pictureBytes() }
    Text(
        text = stringResource(R.string.passphrase_write_down),
        style = MaterialTheme.typography.bodySmall,
        color = PaperPalette.PrimaryInk
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PaperButton(
            enabled = !isBusy && meter != null,
            onClick = { suggest() }
        ) { Text(stringResource(R.string.suggest_passphrase)) }
        if (showPassphrase && passphrase.isNotEmpty()) {
            PaperButton(
                enabled = !isBusy,
                onClick = {
                    scope.launch {
                        SensitiveClipboard(clipboard, context.getSystemService(ClipboardManager::class.java)) {
                            CopiedTextCleaner.schedule(context.applicationContext)
                        }
                            .setClipEntry(ClipEntry(ClipData.newPlainText("", passphrase)))
                    }
                }
            ) { Text(stringResource(R.string.copy_passphrase)) }
        }
    }
    PassphraseField(
        value = passphrase,
        onValueChange = { passphrase = it; errorText = null },
        label = stringResource(R.string.passphrase),
        isShown = showPassphrase,
        onShownChange = { showPassphrase = it },
        enabled = !isBusy,
        contentType = ContentType.NewPassword,
        imeAction = ImeAction.Next,
        onAction = { confirmBox.requestFocus() },
        modifier = Modifier.focusRequester(firstBox)
    )
    OuterSpaceNote(passphrase)
    StrengthMeter(strength)
    if (pictureBytes > 0L) {
        ChoiceRow(
            label = stringResource(R.string.backup_with_pictures),
            about = stringResource(R.string.backup_pictures_size, Formatter.formatShortFileSize(context, pictureBytes)),
            isSelected = withPictures
        ) { withPictures = true }
        ChoiceRow(
            label = stringResource(R.string.backup_text_only),
            about = stringResource(R.string.backup_text_only_about),
            isSelected = !withPictures
        ) { withPictures = false }
    }

    PassphraseField(
        value = confirmPassphrase,
        onValueChange = { confirmPassphrase = it; errorText = null },
        label = stringResource(R.string.repeat_passphrase),
        isShown = showConfirmPassphrase,
        onShownChange = { showConfirmPassphrase = it },
        enabled = !isBusy,
        contentType = ContentType.NewPassword,
        imeAction = ImeAction.Done,
        onAction = { saveBackup() },
        modifier = Modifier.focusRequester(confirmBox)
    )
    Problem(errorText)
    tooLong?.let { problem ->
        PaperButton(onClick = { showTooLong(problem) }) {
            Text(stringResource(if (problem.noteId != null) R.string.open_note else R.string.open_folder))
        }
    }
}

@Composable
internal fun BackupForm.LockedInBackupStep() {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val hasScreenLock = remember(lifecycleState) { OwnerCheck.canAuthenticate(context) }
    Text(
        text = stringResource(
            if (hasScreenLock) R.string.locked_in_backup_verify else R.string.locked_in_backup_no_lock
        ),
        style = MaterialTheme.typography.bodySmall,
        color = PaperPalette.PrimaryInk
    )
    Problem(errorText)
    PaperButton(
        primary = true,
        enabled = !isBusy,
        onClick = {
            if (OwnerCheck.canAuthenticate(context)) {
                unlockAndRestore()
            } else {
                OwnerCheck.openScreenLockSettings(context)
            }
        }
    ) {
        Text(
            stringResource(
                if (hasScreenLock) R.string.unlock_then_restore else R.string.set_lock_then_restore
            )
        )
    }
    PaperButton(enabled = !isBusy, onClick = { restore(true) }) {
        Text(stringResource(R.string.restore_without_locked))
    }
}

@Composable
internal fun BackupForm.ChooseStep() {
    (stage as? BackupStage.Opened)?.let { preview = it.preview }
    preview?.let { RestoreChoices(it, choice, isAlone = onlyRestore) { changed -> choice = changed } }
    Problem(errorText)
}

@Composable
internal fun BackupForm.ImportStep() {
    Text(
        text = stringResource(R.string.import_next),
        color = PaperPalette.MutedOliveTaupe,
        style = MaterialTheme.typography.bodySmall
    )
    if (!OwnerCheck.canAuthenticate(context)) {
        Text(
            text = stringResource(R.string.import_no_lock),
            color = PaperPalette.DeleteIconTint,
            style = MaterialTheme.typography.bodySmall
        )
    }
    PassphraseField(
        value = importPassphrase,
        onValueChange = { importPassphrase = it; errorText = null },
        label = stringResource(R.string.backup_passphrase),
        isShown = showImportPassphrase,
        onShownChange = { showImportPassphrase = it },
        enabled = !isBusy,
        contentType = ContentType.Password,
        imeAction = ImeAction.Done,
        onAction = { openBackup() },
        modifier = Modifier
            .graphicsLayer { translationX = SWING.toPx() * sin(shake.value * 6 * PI.toFloat()) }
            .focusRequester(firstBox)
    )
    OuterSpaceNote(importPassphrase)
    Problem(errorText)
}

@Composable
private fun OuterSpaceNote(passphrase: String) {
    if (!hasOuterSpace(passphrase)) return
    Text(
        text = stringResource(R.string.passphrase_outer_space),
        style = MaterialTheme.typography.bodySmall,
        color = PaperPalette.DeleteIconTint
    )
}
