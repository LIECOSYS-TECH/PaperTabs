// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.app.admin.DevicePolicyManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.net.Uri
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.cutTo
import xyz.liecosys.papertabs.data.security.BackupCryptoManager
import xyz.liecosys.papertabs.data.security.LockedKeyException
import xyz.liecosys.papertabs.data.security.PassphraseMeter
import xyz.liecosys.papertabs.data.security.PassphraseStrength
import xyz.liecosys.papertabs.data.security.PassphraseTier
import xyz.liecosys.papertabs.data.security.TooLongForBackup
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSwitchRow
import xyz.liecosys.papertabs.ui.components.SensitiveClipboard
import xyz.liecosys.papertabs.ui.components.SheetExit
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.paperSelected
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

private const val NAME_CHARS = 60

private enum class BackupMode { MENU, LOCKED_WARNING, EXPORT, IMPORT, CHOOSE, LOCKED_IN_BACKUP }

@Composable
fun BackupRestoreDialog(
    viewModel: MainBoardViewModel,
    onDismiss: () -> Unit,
    onOpenNote: (Long) -> Unit,
    onOpenFolder: (Long) -> Unit,
    startWith: Uri? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val boardState by viewModel.uiState.collectAsStateWithLifecycle()
    val hasLockedNotes = remember(boardState.notes) {
        boardState.notes.any { it.note.isLocked }
    }

    val hasCustomSettings = remember { FontStyleStore.hasCustomSettings() }
    val hasAnythingToBackup = boardState.notes.isNotEmpty() || boardState.folders.isNotEmpty() || hasCustomSettings

    var mode by rememberSaveable { mutableStateOf(if (startWith == null) BackupMode.MENU else BackupMode.IMPORT) }
    var passphrase by remember { mutableStateOf("") }
    var importPassphrase by remember { mutableStateOf("") }
    val firstBox = remember { FocusRequester() }
    val confirmBox = remember { FocusRequester() }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var showConfirmPassphrase by remember { mutableStateOf(false) }
    var showImportPassphrase by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var pendingImportUri by rememberSaveable { mutableStateOf(startWith) }
    var isPicking by rememberSaveable { mutableStateOf(false) }
    var isChecking by remember { mutableStateOf(false) }
    var choice by remember { mutableStateOf(RestoreChoice(withSettings = boardState.isLoaded && boardState.notes.isEmpty())) }
    var tooLong by remember { mutableStateOf<TooLongForBackup?>(null) }
    val resources = LocalResources.current
    val stage by viewModel.backup.stage.collectAsStateWithLifecycle()
    val isBusy = isPicking || isChecking || stage is BackupStage.Working || stage is BackupStage.Restoring
    val busyLabel = when (val now = stage) {
        is BackupStage.Working -> resources.getString(now.label)
        is BackupStage.Restoring -> resources.getString(R.string.restoring_notes, now.done, now.total)
        else -> ""
    }

    val meter by produceState<PassphraseMeter?>(null) { value = PassphraseMeter.load(context) }
    val strength = remember(passphrase, meter) {
        meter?.measure(passphrase) ?: PassphraseStrength(PassphraseTier.EMPTY, 0f, "", null)
    }
    val strengthProgress by animateFloatAsState(
        targetValue = strength.score,
        animationSpec = tween(durationMillis = 240),
        label = "backup_strength_progress"
    )
    val strengthColor by animateColorAsState(
        targetValue = when (strength.tier) {
            PassphraseTier.EMPTY -> PaperPalette.CanvasWell
            PassphraseTier.WEAK -> PaperPalette.DeleteIconTint
            PassphraseTier.FAIR -> if (PaperPalette.isDarkMode) Color(0xFFE0A050) else Color(0xFF8A5410)
            PassphraseTier.GOOD -> if (PaperPalette.isDarkMode) Color(0xFF6CC98A) else Color(0xFF2F6E41)
            PassphraseTier.STRONG -> PaperPalette.ChecklistActiveTint
        },
        animationSpec = tween(durationMillis = 220),
        label = "backup_strength_color"
    )

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        isPicking = false
        if (uri == null) viewModel.backup.reset() else viewModel.backup.save(context.applicationContext, uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        isPicking = false
        if (uri != null) AppLockSession.whenUnlocked {
            scope.launch {
                isChecking = true
                val isBackup = withContext(Dispatchers.IO) { isBackupFile(context, uri) }
                isChecking = false
                pendingImportUri = uri.takeIf { isBackup }
                importPassphrase = ""
                errorText = if (isBackup) null else resources.getString(R.string.not_a_backup)
                mode = if (isBackup) BackupMode.IMPORT else BackupMode.MENU
            }
        }
    }

    val build: () -> Unit = {
        errorText = null
        tooLong = null
        BiometricHelper.withLockedNotesOpen(
            activity = context as? FragmentActivity,
            needed = hasLockedNotes,
            title = "Verify Export",
            subtitle = "Confirm identity to export locked notes",
            onReady = { viewModel.backup.prepare(passphrase) },
            onDenied = { errorText = it }
        )
    }

    val weakText = stringResource(R.string.passphrase_weak)
    val saveBackup: () -> Unit = {
        val normalizedPass = BackupCryptoManager.normalizePassphrase(passphrase)
        val normalizedConfirm = BackupCryptoManager.normalizePassphrase(confirmPassphrase)
        when {
            normalizedPass.length < BackupCryptoManager.MIN_PASSPHRASE_LENGTH ->
                errorText = "Use at least ${BackupCryptoManager.MIN_PASSPHRASE_LENGTH} characters."
            meter == null -> Unit
            strength.tier == PassphraseTier.WEAK ->
                errorText = weakText
            normalizedPass != normalizedConfirm ->
                errorText = "Passphrases don't match."
            else -> build()
        }
    }
    val openBackup: () -> Unit = openBackup@{
        val uri = pendingImportUri ?: return@openBackup
        if (importPassphrase.isEmpty()) {
            errorText = "Enter your backup passphrase."
        } else {
            errorText = null
            viewModel.backup.open(context.applicationContext, uri, importPassphrase)
        }
    }
    val restore: (Boolean) -> Unit = restore@{ skipLocked ->
        val uri = pendingImportUri ?: return@restore
        errorText = null
        viewModel.backup.restore(context.applicationContext, uri, importPassphrase, choice.copy(skipLocked = skipLocked))
    }
    val unlockAndRestore: () -> Unit = {
        errorText = null
        val activity = context as? FragmentActivity
        if (activity != null && BiometricHelper.canAuthenticate(context)) {
            BiometricHelper.authenticate(
                activity = activity,
                title = resources.getString(R.string.restore_locked_title),
                subtitle = resources.getString(R.string.restore_locked_reason),
                requireLockedKey = true,
                onSuccess = { restore(false) },
                onError = { msg ->
                    errorText = msg
                    mode = BackupMode.LOCKED_IN_BACKUP
                }
            )
        } else {
            mode = BackupMode.LOCKED_IN_BACKUP
        }
    }
    LaunchedEffect(stage) {
        when (val now = stage) {
            BackupStage.Ready -> if (!isPicking) {
                val stamp = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
                AppLockSession.beginBriefExit()
                isPicking = true
                runCatching { exportLauncher.launch("PaperTabs-Backup-$stamp.ptabs") }.onFailure {
                    isPicking = false
                    viewModel.backup.reset()
                    errorText = resources.getString(R.string.backup_not_saved)
                }
            }
            is BackupStage.Opened -> mode = BackupMode.CHOOSE
            is BackupStage.Failed -> {
                val problem = now.problem
                viewModel.backup.settle()
                when {
                    problem is LockedKeyException -> AppLockSession.whenUnlocked(unlockAndRestore)
                    problem is TooLongForBackup -> {
                        tooLong = problem
                        errorText = tooLongText(resources, problem)
                    }
                    else -> errorText = problem.message ?: "Wrong passphrase or invalid file."
                }
            }
            BackupStage.Done -> {
                viewModel.backup.reset()
                onDismiss()
            }
            BackupStage.Idle -> if (mode == BackupMode.CHOOSE) mode = BackupMode.IMPORT
            else -> Unit
        }
    }
    LaunchedEffect(mode) {
        if (mode != BackupMode.EXPORT && mode != BackupMode.IMPORT) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        runCatching { firstBox.requestFocus() }
    }

    val goBack: () -> Unit = {
        viewModel.backup.reset()
        tooLong = null
        mode = BackupMode.MENU
        errorText = null
        showPassphrase = false
        showConfirmPassphrase = false
        showImportPassphrase = false
    }

    val close: () -> Unit = {
        viewModel.backup.reset()
        onDismiss()
    }

    PaperAlertDialog(
        shape = RoundedCornerShape(PaperTokens.CornerLarge),
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = { if (!isBusy) close() },
        keepOnLock = isBusy,
        canDismiss = { !isBusy && mode != BackupMode.EXPORT && mode != BackupMode.IMPORT && mode != BackupMode.CHOOSE },
        onHeld = { exit -> if (!isBusy && exit != SheetExit.TapOutside) goBack() },
        containerColor = PaperPalette.BoardCanvas,
        title = {
            Text(
                text = when (mode) {
                    BackupMode.MENU -> "Offline Encrypted Backup"
                    BackupMode.LOCKED_WARNING -> "Locked Notes Included"
                    BackupMode.EXPORT -> "Set Backup Passphrase"
                    BackupMode.IMPORT -> "Enter Backup Passphrase"
                    BackupMode.CHOOSE -> stringResource(R.string.restore_title)
                    BackupMode.LOCKED_IN_BACKUP -> stringResource(R.string.locked_in_backup_title)
                },
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 20.sp,
                    color = PaperPalette.PrimaryInk
                )
            )
        },
        text = {
            Column(
                modifier = Modifier.animateContentSize(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (mode) {
                    BackupMode.MENU -> {
                        Text(
                            text = "Protected with Argon2id + XChaCha20-Poly1305 + AES-256-GCM. Active and locked notes are included; Trash is not backed up.",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .paperPress(pressScale = 0.96f) {
                                    if (!hasAnythingToBackup) {
                                        errorText = "Nothing to back up — no notes, folders, or custom settings found."
                                        return@paperPress
                                    }
                                    showPassphrase = false
                                    showConfirmPassphrase = false
                                    errorText = null
                                    mode = if (hasLockedNotes) BackupMode.LOCKED_WARNING else BackupMode.EXPORT
                                }
                                .clip(RoundedCornerShape(PaperTokens.CornerMedium))
                                .background(PaperPalette.PastelSkyBlue)
                                .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(PaperTokens.CornerMedium))
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MorphIcon(
                                icon = PaperIcons.MorphBackup,
                                contentDescription = null,
                                tint = PaperPalette.AccentTint,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = "Export encrypted backup (.ptabs)",
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.PrimaryInk
                                )
                                Text(
                                    text = when {
                                        !hasAnythingToBackup -> "Nothing to back up yet"
                                        hasLockedNotes -> "Includes locked notes & settings · requires verification"
                                        else -> "Save active notes, folders & settings to a locked file"
                                    },
                                    fontSize = 12.sp,
                                    color = PaperPalette.MutedOliveTaupe
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .paperPress(pressScale = 0.96f) {
                                    showImportPassphrase = false
                                    AppLockSession.beginBriefExit()
                                    isPicking = true
                                    importLauncher.launch(arrayOf("*/*"))
                                }
                                .clip(RoundedCornerShape(PaperTokens.CornerMedium))
                                .background(PaperPalette.SurfaceCard)
                                .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(PaperTokens.CornerMedium))
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MorphIcon(
                                icon = PaperIcons.MorphRestoreArrow,
                                contentDescription = null,
                                tint = PaperPalette.PrimaryInk,
                                modifier = Modifier.size(22.dp)
                            )
                            Column {
                                Text(
                                    text = "Restore from backup file",
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.PrimaryInk
                                )
                                Text(
                                    text = "Decrypt and import notes & settings from a .ptabs file",
                                    fontSize = 12.sp,
                                    color = PaperPalette.MutedOliveTaupe
                                )
                            }
                        }
                        errorText?.let { err ->
                            Text(
                                text = err,
                                color = PaperPalette.DeleteIconTint,
                                fontSize = 12.sp
                            )
                        }
                    }

                    BackupMode.LOCKED_WARNING -> {
                        Text(
                            text = "Your board contains one or more locked notes. Exporting a full app backup will include those locked notes inside the passphrase-encrypted .ptabs archive.",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 13.sp,
                                color = PaperPalette.PrimaryInk
                            )
                        )
                        Text(
                            text = "Verify your identity with biometrics or device PIN to continue.",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                color = PaperPalette.MutedOliveTaupe
                            )
                        )
                        errorText?.let { err ->
                            Text(
                                text = err,
                                color = PaperPalette.DeleteIconTint,
                                fontSize = 12.sp
                            )
                        }
                    }

                    BackupMode.EXPORT -> {
                        Text(
                            text = stringResource(R.string.passphrase_write_down),
                            fontSize = 13.sp,
                            color = PaperPalette.PrimaryInk
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PaperButton(
                                enabled = !isBusy && meter != null,
                                onClick = {
                                    passphrase = meter?.suggest().orEmpty()
                                    confirmPassphrase = ""
                                    showPassphrase = true
                                    errorText = null
                                }
                            ) { Text(stringResource(R.string.suggest_passphrase)) }
                            if (showPassphrase && passphrase.isNotEmpty()) {
                                PaperButton(
                                    enabled = !isBusy,
                                    onClick = {
                                        scope.launch {
                                            SensitiveClipboard(clipboard, context.getSystemService(ClipboardManager::class.java))
                                                .setClipEntry(ClipEntry(ClipData.newPlainText("", passphrase)))
                                        }
                                    }
                                ) { Text(stringResource(R.string.copy_passphrase)) }
                            }
                        }
                        PassphraseField(
                            value = passphrase,
                            onValueChange = { passphrase = it; errorText = null },
                            label = "Passphrase",
                            isShown = showPassphrase,
                            onShownChange = { showPassphrase = it },
                            enabled = !isBusy,
                            contentType = ContentType.NewPassword,
                            imeAction = ImeAction.Next,
                            onAction = { confirmBox.requestFocus() },
                            modifier = Modifier.focusRequester(firstBox)
                        )
                        OuterSpaceNote(passphrase)

                        AnimatedVisibility(
                            visible = strength.tier != PassphraseTier.EMPTY,
                            enter = fadeIn() + expandVertically(),
                            exit = fadeOut() + shrinkVertically()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    MorphIcon(
                                        icon = when (strength.tier) {
                                            PassphraseTier.STRONG -> PaperIcons.MorphBackupShield
                                            PassphraseTier.GOOD, PassphraseTier.FAIR -> PaperIcons.MorphLockClosed
                                            else -> PaperIcons.MorphLockOpen
                                        },
                                        contentDescription = null,
                                        tint = strengthColor,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(PaperPalette.CanvasWell)
                                            .paperBorder(1.dp, PaperPalette.ControlBorder, RoundedCornerShape(5.dp))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(strengthProgress.coerceIn(0f, 1f))
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(5.dp))
                                                .background(strengthColor)
                                        )
                                    }
                                    Text(
                                        text = strength.label,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = strengthColor
                                    )
                                }
                                strength.warning?.let { warning ->
                                    Text(
                                        text = warning,
                                        fontSize = 12.sp,
                                        color = PaperPalette.MutedOliveTaupe
                                    )
                                }
                            }
                        }

                        PassphraseField(
                            value = confirmPassphrase,
                            onValueChange = { confirmPassphrase = it; errorText = null },
                            label = "Confirm passphrase",
                            isShown = showConfirmPassphrase,
                            onShownChange = { showConfirmPassphrase = it },
                            enabled = !isBusy,
                            contentType = ContentType.NewPassword,
                            imeAction = ImeAction.Done,
                            onAction = saveBackup,
                            modifier = Modifier.focusRequester(confirmBox)
                        )
                        errorText?.let { err ->
                            Text(
                                text = err,
                                color = PaperPalette.DeleteIconTint,
                                fontSize = 12.sp
                            )
                        }
                        tooLong?.let { problem ->
                            PaperButton(
                                onClick = {
                                    close()
                                    problem.noteId?.let(onOpenNote)
                                    problem.folderId?.let(onOpenFolder)
                                }
                            ) { Text(stringResource(if (problem.noteId != null) R.string.open_note else R.string.open_folder)) }
                        }
                    }

                    BackupMode.LOCKED_IN_BACKUP -> {
                        val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
                        val hasScreenLock = remember(lifecycleState) { BiometricHelper.canAuthenticate(context) }
                        Text(
                            text = stringResource(
                                if (hasScreenLock) R.string.locked_in_backup_verify else R.string.locked_in_backup_no_lock
                            ),
                            fontSize = 13.sp,
                            color = PaperPalette.PrimaryInk
                        )
                        errorText?.let { err ->
                            Text(text = err, color = PaperPalette.DeleteIconTint, fontSize = 12.sp)
                        }
                        PaperButton(
                            primary = true,
                            enabled = !isBusy,
                            onClick = {
                                if (BiometricHelper.canAuthenticate(context)) {
                                    unlockAndRestore()
                                } else {
                                    AppLockSession.beginBriefExit()
                                    openScreenLockSettings(context)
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
                            Text(if (isBusy) busyLabel else stringResource(R.string.restore_without_locked))
                        }
                    }

                    BackupMode.CHOOSE -> {
                        (stage as? BackupStage.Opened)?.let { RestoreChoices(it.preview, choice) { changed -> choice = changed } }
                        errorText?.let { err -> Text(text = err, color = PaperPalette.DeleteIconTint, fontSize = 12.sp) }
                    }

                    BackupMode.IMPORT -> {
                        Text(
                            text = "Next you see what is in the backup. Your app lock and screen protection settings stay as they are on this phone.",
                            color = PaperPalette.MutedOliveTaupe,
                            fontSize = 12.sp
                        )
                        if (!BiometricHelper.canAuthenticate(context)) {
                            Text(
                                text = "This phone has no screen lock or biometrics set up, so app lock and locked notes cannot protect anything until you set one up in Android settings.",
                                color = PaperPalette.DeleteIconTint,
                                fontSize = 12.sp
                            )
                        }
                        PassphraseField(
                            value = importPassphrase,
                            onValueChange = { importPassphrase = it; errorText = null },
                            label = "Backup passphrase",
                            isShown = showImportPassphrase,
                            onShownChange = { showImportPassphrase = it },
                            enabled = !isBusy,
                            contentType = ContentType.Password,
                            imeAction = ImeAction.Done,
                            onAction = openBackup,
                            modifier = Modifier.focusRequester(firstBox)
                        )
                        OuterSpaceNote(importPassphrase)
                        errorText?.let { err ->
                            Text(
                                text = err,
                                color = PaperPalette.DeleteIconTint,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (mode) {
                BackupMode.MENU, BackupMode.LOCKED_IN_BACKUP -> Unit
                BackupMode.LOCKED_WARNING -> {
                    PaperButton(primary = true,
                        onClick = {
                            val activity = context as? FragmentActivity
                            if (activity != null && BiometricHelper.canAuthenticate(context)) {
                                BiometricHelper.authenticate(
                                    activity = activity,
                                    title = "Verify Export",
                                    subtitle = "Confirm identity to export locked notes",
                                    requireLockedKey = true,
                                    onSuccess = {
                                        errorText = null
                                        mode = BackupMode.EXPORT
                                    },
                                    onError = { msg -> errorText = msg }
                                )
                            } else {
                                errorText = BiometricHelper.unavailableReason(
                                    BiometricHelper.getAuthStatus(context)
                                )
                            }
                        }
                    ) {
                        Text("Verify & Continue")
                    }
                }
                BackupMode.EXPORT -> {
                    PaperButton(primary = true, enabled = !isBusy, onClick = saveBackup) {
                        Text(if (isBusy) busyLabel else stringResource(R.string.save_backup))
                    }
                }
                BackupMode.IMPORT -> {
                    PaperButton(primary = true, enabled = !isBusy, onClick = openBackup) {
                        Text(if (isBusy) busyLabel else stringResource(R.string.next))
                    }
                }
                BackupMode.CHOOSE -> {
                    val preview = (stage as? BackupStage.Opened)?.preview
                    val hasWork = preview == null || !choice.onlyMissing || preview.missing > 0 ||
                        preview.folders > 0 || (preview.hasSettings && choice.withSettings)
                    PaperButton(primary = true, enabled = !isBusy && hasWork, onClick = { restore(false) }) {
                        Text(if (isBusy) busyLabel else stringResource(R.string.restore))
                    }
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode != BackupMode.MENU && !isBusy) {
                    PaperButton(
                        onClick = goBack
                    ) {
                        Text("Back")
                    }
                }
                PaperButton(enabled = !isBusy, onClick = close) {
                    Text("Close")
                }
            }
        }
    )
}

private fun openScreenLockSettings(context: Context) {
    runCatching { context.startActivity(Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD)) }
        .recoverCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
}

@Composable
private fun OuterSpaceNote(passphrase: String) {
    if (!hasOuterSpace(passphrase)) return
    Text(
        text = stringResource(R.string.passphrase_outer_space),
        fontSize = 12.sp,
        color = PaperPalette.DeleteIconTint
    )
}

private fun tooLongText(resources: Resources, problem: TooLongForBackup): String = when {
    problem.folderId != null -> resources.getString(R.string.folder_too_long, problem.name.cutTo(NAME_CHARS))
    problem.isLocked && FontStyleStore.hideLockedTitles.value -> resources.getString(R.string.locked_note_too_long)
    problem.name.isBlank() -> resources.getString(R.string.nameless_note_too_long)
    else -> resources.getString(R.string.note_too_long, problem.name.trim().cutTo(NAME_CHARS))
}

@Composable
private fun RestoreChoices(preview: BackupPreview, choice: RestoreChoice, onChange: (RestoreChoice) -> Unit) {
    val context = LocalContext.current
    val here = preview.notes - preview.missing
    val inside = listOfNotNull(
        pluralStringResource(R.plurals.notes_count, preview.notes, preview.notes),
        pluralStringResource(R.plurals.folders_count, preview.folders, preview.folders).takeIf { preview.folders > 0 }
    ).joinToString(" \u00B7 ")
    Text(
        text = preview.exportedAt?.let {
            stringResource(R.string.backup_from, inside, DateUtils.formatDateTime(context, it, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL))
        } ?: inside,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        color = PaperPalette.PrimaryInk
    )
    ChoiceRow(
        label = stringResource(R.string.add_missing),
        about = if (here == 0) null else pluralStringResource(R.plurals.already_here, here, here),
        isSelected = choice.onlyMissing
    ) { onChange(choice.copy(onlyMissing = true)) }
    ChoiceRow(
        label = stringResource(R.string.add_everything),
        about = stringResource(R.string.add_everything_about).takeIf { here > 0 },
        isSelected = !choice.onlyMissing
    ) { onChange(choice.copy(onlyMissing = false)) }
    if (preview.hasSettings) {
        PaperSwitchRow(
            title = stringResource(R.string.also_settings),
            checked = choice.withSettings
        ) { onChange(choice.copy(withSettings = it)) }
    }
}

@Composable
private fun ChoiceRow(label: String, about: String?, isSelected: Boolean, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .paperPress(pressScale = 0.97f, role = Role.RadioButton, onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
            .background(if (isSelected) PaperPalette.ChosenFill else PaperPalette.CanvasWell)
            .paperBorder(1.dp, if (isSelected) PaperPalette.AccentTint else PaperPalette.ControlBorder, RoundedCornerShape(PaperTokens.CornerMedium))
            .paperSelected(isSelected)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            fontWeight = FontWeight.Medium,
            color = if (isSelected) PaperPalette.AccentTint else PaperPalette.PrimaryInk
        )
        if (about != null) {
            Text(text = about, fontSize = 12.sp, color = if (isSelected) PaperPalette.AccentTint else PaperPalette.MutedOliveTaupe)
        }
    }
}
