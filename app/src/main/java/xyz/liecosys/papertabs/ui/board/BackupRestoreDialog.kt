// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.Resources
import android.net.Uri
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin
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
import xyz.liecosys.papertabs.ui.components.CopiedTextCleaner
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSteps
import xyz.liecosys.papertabs.ui.components.PaperSwitchRow
import xyz.liecosys.papertabs.ui.components.SensitiveClipboard
import xyz.liecosys.papertabs.ui.components.SheetExit
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.dateText
import xyz.liecosys.papertabs.ui.components.fadingFill
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.paperSelected
import xyz.liecosys.papertabs.ui.components.plainError
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.start.KeepScene
import xyz.liecosys.papertabs.ui.start.rememberShow
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.fadingColor

private const val NAME_CHARS = 60
private const val SHAKE_MS = 240
private val SWING = 6.dp

private enum class BackupMode { MENU, PICK, LOCKED_WARNING, EXPORT, IMPORT, CHOOSE, LOCKED_IN_BACKUP }

@Composable
fun BackupRestoreDialog(
    viewModel: MainBoardViewModel,
    onDismiss: () -> Unit,
    onOpenNote: (Long) -> Unit,
    onOpenFolder: (Long) -> Unit,
    startWith: Uri? = null,
    onlyRestore: Boolean = false
) {
    val home = if (onlyRestore) BackupMode.PICK else BackupMode.MENU
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val boardState by viewModel.uiState.collectAsStateWithLifecycle()
    val lockedCount = remember(boardState.notes) { boardState.notes.count { it.note.isLocked } }
    val hasLockedNotes = remember(boardState.notes) {
        boardState.notes.any { it.note.isLocked }
    }

    val hasCustomSettings = remember { FontStyleStore.hasCustomSettings() }
    val hasAnythingToBackup = boardState.notes.isNotEmpty() || boardState.folders.isNotEmpty() || hasCustomSettings

    var mode by rememberSaveable { mutableStateOf(if (startWith == null) home else BackupMode.IMPORT) }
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
    var preview by remember { mutableStateOf<BackupPreview?>(null) }
    val shake = remember { Animatable(0f) }
    val feel = rememberFeel()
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
        meter?.measure(passphrase) ?: PassphraseStrength(PassphraseTier.EMPTY, 0f, null, null)
    }
    val strengthProgress by animateFloatAsState(
        targetValue = strength.score,
        animationSpec = PaperMotion.move(),
        label = "backup_strength_progress"
    )
    val strengthColor by fadingColor(
        targetValue = when (strength.tier) {
            PassphraseTier.EMPTY -> PaperPalette.CanvasWell
            PassphraseTier.WEAK -> PaperPalette.DeleteIconTint
            PassphraseTier.FAIR -> if (PaperPalette.isDarkMode) Color(0xFFE0A050) else Color(0xFF8A5410)
            PassphraseTier.GOOD -> if (PaperPalette.isDarkMode) Color(0xFF6CC98A) else Color(0xFF2F6E41)
            PassphraseTier.STRONG -> PaperPalette.ChecklistActiveTint
        },
        animationSpec = PaperMotion.fade(),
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
                mode = if (isBackup) BackupMode.IMPORT else home
            }
        }
    }

    val pickBackup: () -> Unit = {
        showImportPassphrase = false
        AppLockSession.beginBriefExit()
        isPicking = true
        importLauncher.launch(arrayOf("*/*"))
    }

    var withPictures by rememberSaveable { mutableStateOf(true) }

    val build: () -> Unit = {
        errorText = null
        tooLong = null
        BiometricHelper.withLockedNotesOpen(
            activity = context as? FragmentActivity,
            needed = hasLockedNotes,
            title = resources.getString(R.string.export_locked_title),
            subtitle = resources.getString(R.string.verify_backup_locked),
            onReady = { viewModel.backup.prepare(passphrase, withPictures) },
            onDenied = { errorText = it }
        )
    }

    val pictureBytes by produceState(0L) { value = viewModel.backup.pictureBytes() }

    val weakText = stringResource(R.string.passphrase_weak)
    val saveBackup: () -> Unit = {
        val normalizedPass = BackupCryptoManager.normalizePassphrase(passphrase)
        val normalizedConfirm = BackupCryptoManager.normalizePassphrase(confirmPassphrase)
        when {
            normalizedPass.length < BackupCryptoManager.MIN_PASSPHRASE_LENGTH ->
                errorText = resources.getString(R.string.passphrase_at_least, BackupCryptoManager.MIN_PASSPHRASE_LENGTH)
            meter == null -> Unit
            strength.tier == PassphraseTier.WEAK ->
                errorText = weakText
            normalizedPass != normalizedConfirm ->
                errorText = resources.getString(R.string.passphrases_differ)
            else -> build()
        }
    }
    val openBackup: () -> Unit = openBackup@{
        val uri = pendingImportUri ?: return@openBackup
        if (importPassphrase.isEmpty()) {
            errorText = resources.getString(R.string.enter_passphrase)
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
                    else -> {
                        errorText = plainError(resources, problem)
                        if (mode == BackupMode.IMPORT) {
                            feel(HapticFeedbackType.Reject)
                            shake.snapTo(0f)
                            shake.animateTo(1f, tween(SHAKE_MS, easing = LinearEasing))
                        }
                    }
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
        mode = home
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
                    BackupMode.MENU -> stringResource(R.string.backup_and_restore)
                    BackupMode.PICK -> stringResource(R.string.restore_from_file)
                    BackupMode.LOCKED_WARNING -> stringResource(R.string.locked_included)
                    BackupMode.EXPORT -> stringResource(R.string.choose_passphrase)
                    BackupMode.IMPORT -> stringResource(R.string.type_passphrase)
                    BackupMode.CHOOSE -> stringResource(R.string.restore_title)
                    BackupMode.LOCKED_IN_BACKUP -> stringResource(R.string.locked_in_backup_title)
                },
                style = MaterialTheme.typography.titleLarge.copy(color = PaperPalette.PrimaryInk)
            )
        },
        text = {
            PaperSteps(mode, PaperPalette.BoardCanvas) { step ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (step) {
                    BackupMode.MENU -> {
                        Text(
                            text = stringResource(R.string.backup_about),
                            style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .paperPress {
                                    if (!hasAnythingToBackup) {
                                        errorText = resources.getString(R.string.nothing_to_back_up)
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
                                modifier = Modifier.size(PaperTokens.IconLarge)
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.make_backup),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = PaperPalette.PrimaryInk
                                )
                                Text(
                                    text = when {
                                        !hasAnythingToBackup -> stringResource(R.string.nothing_to_back_up)
                                        hasLockedNotes -> stringResource(R.string.backup_with_locked)
                                        else -> stringResource(R.string.backup_without_locked)
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PaperPalette.MutedOliveTaupe
                                )
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .paperPress(enabled = !isBusy, onClick = pickBackup)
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
                                modifier = Modifier.size(PaperTokens.IconLarge)
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.restore_from_file),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = PaperPalette.PrimaryInk
                                )
                                Text(
                                    text = stringResource(R.string.restore_from_file_about),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PaperPalette.MutedOliveTaupe
                                )
                            }
                        }
                        errorText?.let { err ->
                            Text(
                                text = err,
                                color = PaperPalette.DeleteIconTint,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    BackupMode.PICK -> {
                        Box(Modifier.fillMaxWidth().height(190.dp)) { KeepScene(rememberShow(isOn = true, millis = 1_450), isOpening = true) }
                        Text(
                            text = stringResource(R.string.restore_pick_about),
                            style = MaterialTheme.typography.bodyMedium,
                            color = PaperPalette.PrimaryInk
                        )
                        errorText?.let { err ->
                            Text(text = err, color = PaperPalette.DeleteIconTint, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    BackupMode.LOCKED_WARNING -> {
                        Text(
                            text = pluralStringResource(R.plurals.locked_in_new_backup, lockedCount, lockedCount),
                            style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.PrimaryInk)
                        )
                        Text(
                            text = stringResource(R.string.verify_to_continue),
                            style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe)
                        )
                        errorText?.let { err ->
                            Text(
                                text = err,
                                color = PaperPalette.DeleteIconTint,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    BackupMode.EXPORT -> {
                        Text(
                            text = stringResource(R.string.passphrase_write_down),
                            style = MaterialTheme.typography.bodySmall,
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
                                            SensitiveClipboard(clipboard, context.getSystemService(ClipboardManager::class.java)) { CopiedTextCleaner.schedule(context.applicationContext) }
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
                                            .clip(RoundedCornerShape(50))
                                            .background(PaperPalette.CanvasWell)
                                            .paperBorder(1.dp, PaperPalette.ControlBorder, RoundedCornerShape(50))
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(strengthProgress.coerceIn(0f, 1f))
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(50))
                                                .background(strengthColor)
                                        )
                                    }
                                    Text(
                                        text = strength.label?.let { stringResource(it) }.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Bold,
                                        color = strengthColor
                                    )
                                }
                                strength.warning?.let { warning ->
                                    Text(
                                        text = stringResource(warning),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PaperPalette.MutedOliveTaupe
                                    )
                                }
                            }
                        }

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
                            onAction = saveBackup,
                            modifier = Modifier.focusRequester(confirmBox)
                        )
                        errorText?.let { err ->
                            Text(
                                text = err,
                                color = PaperPalette.DeleteIconTint,
                                style = MaterialTheme.typography.bodySmall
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
                            style = MaterialTheme.typography.bodySmall,
                            color = PaperPalette.PrimaryInk
                        )
                        errorText?.let { err ->
                            Text(text = err, color = PaperPalette.DeleteIconTint, style = MaterialTheme.typography.bodySmall)
                        }
                        PaperButton(
                            primary = true,
                            enabled = !isBusy,
                            onClick = {
                                if (BiometricHelper.canAuthenticate(context)) {
                                    unlockAndRestore()
                                } else {
                                    BiometricHelper.openScreenLockSettings(context)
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

                    BackupMode.CHOOSE -> {
                        (stage as? BackupStage.Opened)?.let { preview = it.preview }
                        preview?.let { RestoreChoices(it, choice, isAlone = onlyRestore) { changed -> choice = changed } }
                        errorText?.let { err -> Text(text = err, color = PaperPalette.DeleteIconTint, style = MaterialTheme.typography.bodySmall) }
                    }

                    BackupMode.IMPORT -> {
                        Text(
                            text = stringResource(R.string.import_next),
                            color = PaperPalette.MutedOliveTaupe,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (!BiometricHelper.canAuthenticate(context)) {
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
                            onAction = openBackup,
                            modifier = Modifier
                                .graphicsLayer { translationX = SWING.toPx() * sin(shake.value * 6 * PI.toFloat()) }
                                .focusRequester(firstBox)
                        )
                        OuterSpaceNote(importPassphrase)
                        errorText?.let { err ->
                            Text(
                                text = err,
                                color = PaperPalette.DeleteIconTint,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
            }
            if (busyLabel.isNotEmpty()) BusyBar(busyLabel, (stage as? BackupStage.Restoring)?.let { it.done / it.total.coerceAtLeast(1).toFloat() })
        },
        confirmButton = {
            when (mode) {
                BackupMode.MENU, BackupMode.LOCKED_IN_BACKUP -> Unit
                BackupMode.PICK -> {
                    PaperButton(primary = true, enabled = !isBusy, onClick = pickBackup) {
                        Text(stringResource(R.string.restore_pick))
                    }
                }
                BackupMode.LOCKED_WARNING -> {
                    PaperButton(primary = true,
                        onClick = {
                            val activity = context as? FragmentActivity
                            if (activity != null && BiometricHelper.canAuthenticate(context)) {
                                BiometricHelper.authenticate(
                                    activity = activity,
                                    title = resources.getString(R.string.export_locked_title),
                                    subtitle = resources.getString(R.string.verify_backup_locked),
                                    requireLockedKey = true,
                                    onSuccess = {
                                        errorText = null
                                        mode = BackupMode.EXPORT
                                    },
                                    onError = { msg -> errorText = msg }
                                )
                            } else {
                                errorText = BiometricHelper.unavailableReason(context)
                            }
                        }
                    ) {
                        Text(stringResource(R.string.go_on))
                    }
                }
                BackupMode.EXPORT -> {
                    PaperButton(primary = true, enabled = !isBusy, onClick = saveBackup) {
                        Text(stringResource(R.string.save_backup))
                    }
                }
                BackupMode.IMPORT -> {
                    PaperButton(primary = true, enabled = !isBusy, onClick = openBackup) {
                        Text(stringResource(R.string.next))
                    }
                }
                BackupMode.CHOOSE -> {
                    val preview = (stage as? BackupStage.Opened)?.preview
                    val hasWork = preview == null || !choice.onlyMissing || preview.missing > 0 ||
                        preview.folders > 0 || (preview.hasSettings && choice.withSettings)
                    PaperButton(primary = true, enabled = !isBusy && hasWork, onClick = { restore(false) }) {
                        Text(stringResource(R.string.restore))
                    }
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode != home && !isBusy) {
                    PaperButton(
                        onClick = goBack
                    ) {
                        Text(stringResource(R.string.back))
                    }
                }
                PaperButton(enabled = !isBusy, onClick = close) {
                    Text(stringResource(R.string.close))
                }
            }
        }
    )
}

@Composable
internal fun BusyBar(words: String, share: Float?) {
    val isReduced = rememberReducedMotion()
    val way by rememberInfiniteTransition(label = "busy").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1_000, easing = LinearEasing)),
        label = "busyWay"
    )
    val done by animateFloatAsState(share ?: 0f, PaperMotion.move(), label = "busyShare")
    Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(words, style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe)
        Canvas(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape)) {
            drawRect(PaperPalette.CanvasWell)
            val width = if (share == null) size.width * 0.35f else size.width * done
            val left = if (share != null || isReduced) 0f else (size.width + width) * way - width
            drawRoundRect(PaperPalette.AccentTint, Offset(left, 0f), Size(width, size.height), CornerRadius(size.height / 2))
        }
    }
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

private fun tooLongText(resources: Resources, problem: TooLongForBackup): String = when {
    problem.folderId != null -> resources.getString(R.string.folder_too_long, problem.name.cutTo(NAME_CHARS))
    problem.isLocked && FontStyleStore.hideLockedTitles.value -> resources.getString(R.string.locked_note_too_long)
    problem.name.isBlank() -> resources.getString(R.string.nameless_note_too_long)
    else -> resources.getString(R.string.note_too_long, problem.name.trim().cutTo(NAME_CHARS))
}

@Composable
private fun RestoreChoices(preview: BackupPreview, choice: RestoreChoice, isAlone: Boolean, onChange: (RestoreChoice) -> Unit) {
    val context = LocalContext.current
    val here = preview.notes - preview.missing
    val inside = listOfNotNull(
        pluralStringResource(R.plurals.notes_count, preview.notes, preview.notes),
        pluralStringResource(R.plurals.folders_count, preview.folders, preview.folders).takeIf { preview.folders > 0 }
    ).joinToString(" \u00B7 ")
    Text(
        text = preview.exportedAt?.let {
            stringResource(R.string.backup_from, inside, dateText(context, it, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL))
        } ?: inside,
        style = MaterialTheme.typography.titleSmall,
        color = PaperPalette.PrimaryInk
    )
    if (here > 0 || !isAlone) ChoiceRow(
        label = stringResource(R.string.add_missing),
        about = if (here == 0) null else pluralStringResource(R.plurals.already_here, here, here),
        isSelected = choice.onlyMissing
    ) { onChange(choice.copy(onlyMissing = true)) }
    if (here > 0 || !isAlone) ChoiceRow(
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
            .paperPress(role = Role.RadioButton, onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
            .background(fadingFill(if (isSelected) PaperPalette.ChosenFill else PaperPalette.CanvasWell))
            .paperBorder(1.dp, if (isSelected) PaperPalette.AccentTint else PaperPalette.ControlBorder, RoundedCornerShape(PaperTokens.CornerMedium))
            .paperSelected(isSelected)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleSmall,
            color = if (isSelected) PaperPalette.AccentTint else PaperPalette.PrimaryInk
        )
        if (about != null) {
            Text(text = about, style = MaterialTheme.typography.bodySmall, color = if (isSelected) PaperPalette.AccentTint else PaperPalette.MutedOliveTaupe)
        }
    }
}
