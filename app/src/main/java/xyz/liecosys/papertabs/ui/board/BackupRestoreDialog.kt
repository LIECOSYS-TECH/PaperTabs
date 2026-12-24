// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.ClipboardManager
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.compose.LocalLifecycleOwner
import xyz.liecosys.papertabs.data.security.LockedKeyException
import android.provider.Settings
import android.content.Intent
import android.app.admin.DevicePolicyManager
import xyz.liecosys.papertabs.ui.components.SensitiveClipboard
import xyz.liecosys.papertabs.data.security.PassphraseMeter
import xyz.liecosys.papertabs.data.security.PassphraseStrength
import xyz.liecosys.papertabs.R
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.autofill.ContentType
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.produceState
import androidx.compose.runtime.LaunchedEffect
import android.content.ClipData
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import androidx.compose.runtime.DisposableEffect
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import xyz.liecosys.papertabs.ui.components.PaperButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.data.security.BackupCryptoManager
import xyz.liecosys.papertabs.data.security.PassphraseTier
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.data.deleteDocumentIfEmpty
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import xyz.liecosys.papertabs.ui.security.BackupRecord
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring

private enum class BackupMode { MENU, LOCKED_WARNING, EXPORT, IMPORT, LOCKED_IN_BACKUP }

private fun resolveDisplayName(context: Context, uri: Uri): String {
    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
    )?.use { cursor ->
        if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) {
                val name = cursor.getString(idx)
                if (!name.isNullOrBlank()) return name
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: ""
}

private fun readBoundedBytes(input: InputStream, maxBytes: Int): ByteArray {
    val buffer = ByteArray(8192)
    val out = ByteArrayOutputStream()
    var total = 0
    while (true) {
        val read = input.read(buffer)
        if (read == -1) break
        total += read
        if (total > maxBytes) {
            throw IllegalArgumentException(
                "Backup file exceeds maximum size (${maxBytes / (1024 * 1024)} MB)."
            )
        }
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

@Composable
fun BackupRestoreDialog(
    viewModel: MainBoardViewModel,
    onDismiss: () -> Unit,
    onStatusMessage: (String) -> Unit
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

    var mode by remember { mutableStateOf(BackupMode.MENU) }
    var passphrase by remember { mutableStateOf("") }
    var importPassphrase by remember { mutableStateOf("") }
    val firstBox = remember { FocusRequester() }
    val confirmBox = remember { FocusRequester() }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var showConfirmPassphrase by remember { mutableStateOf(false) }
    var showImportPassphrase by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val isShown = remember { booleanArrayOf(true) }
    DisposableEffect(Unit) { onDispose { isShown[0] = false } }
    fun showFailure(message: String) {
        errorText = message
        if (!isShown[0]) PaperSonarController.show(message = message, tone = SonarTone.WARNING)
    }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var busyLabel by remember { mutableStateOf("") }
    var isPicking by remember { mutableStateOf(false) }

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
            PassphraseTier.EMPTY -> PaperPalette.LineBoxFill
            PassphraseTier.WEAK -> PaperPalette.DeleteIconTint
            PassphraseTier.FAIR -> Color(0xFFC47A1C)
            PassphraseTier.GOOD -> Color(0xFF3A824E)
            PassphraseTier.STRONG -> PaperPalette.ChecklistActiveTint
        },
        animationSpec = tween(durationMillis = 220),
        label = "backup_strength_color"
    )

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        isPicking = false
        if (uri == null) return@rememberLauncherForActivityResult
        isBusy = true
        busyLabel = "Encrypting & verifying..."
        val writeBackup = { BackupWork.start(context, uri) {
            runCatching {
                val blob = viewModel.exportEncryptedBackup(passphrase)
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(blob)
                        out.flush()
                    } ?: error("Unable to open destination file.")

                    val readBack = context.contentResolver.openInputStream(uri)?.use { input ->
                        readBoundedBytes(input, BackupCryptoManager.MAX_BACKUP_BYTES)
                    } ?: error("Unable to verify written backup file.")

                    withContext(Dispatchers.Default) {
                        BackupCryptoManager.decryptBackup(readBack, passphrase)
                    }
                }
            }.onSuccess {
                BackupRecord.save(context)
                isBusy = false
                busyLabel = ""
                onDismiss()
                onStatusMessage("Verified encrypted backup saved")
            }.onFailure { err ->
                withContext(Dispatchers.IO) { deleteDocumentIfEmpty(context, uri) }
                isBusy = false
                busyLabel = ""
                showFailure(err.message ?: "Export failed")
            }
        } }
        AppLockSession.whenUnlocked {
            BiometricHelper.withLockedNotesOpen(
                activity = context as? FragmentActivity,
                needed = hasLockedNotes,
                title = "Verify Export",
                subtitle = "Confirm identity to export locked notes",
                onReady = { writeBackup() },
                onDenied = { msg ->
                    scope.launch(Dispatchers.IO) { deleteDocumentIfEmpty(context, uri) }
                    isBusy = false
                    busyLabel = ""
                    errorText = msg
                }
            )
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        isPicking = false
        if (uri != null) AppLockSession.whenUnlocked {
            val fileName = resolveDisplayName(context, uri)
            if (!fileName.endsWith(".ptabs", ignoreCase = true)) {
                pendingImportUri = null
                errorText = "Only .ptabs backup files are supported."
                mode = BackupMode.MENU
            } else {
                pendingImportUri = uri
                importPassphrase = ""
                errorText = null
                mode = BackupMode.IMPORT
            }
        }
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
            else -> {
                val stamp = SimpleDateFormat("dd-MM-yyyy-HH-mm-ss", Locale.US).format(Date())
                AppLockSession.beginBriefExit()
                isPicking = true
                exportLauncher.launch("PaperTabs-Backup-$stamp.ptabs")
            }
        }
    }
    val resources = LocalResources.current
    var askForKey by remember { mutableStateOf(false) }
    val restore: (Boolean) -> Unit = restore@{ skipLocked ->
        val uri = pendingImportUri ?: return@restore
        if (importPassphrase.isEmpty()) {
            errorText = "Enter your backup passphrase."
            return@restore
        }
        isBusy = true
        busyLabel = "Decrypting & importing..."
        BackupWork.start(context, uri) {
            runCatching {
                val blob = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        readBoundedBytes(input, BackupCryptoManager.MAX_BACKUP_BYTES)
                    } ?: error("Unable to read backup file.")
                }
                viewModel.importEncryptedBackup(blob, importPassphrase, skipLocked)
            }.onSuccess { (count, leftOut) ->
                isBusy = false
                busyLabel = ""
                onDismiss()
                val restored = if (count == 0) "Backup settings restored" else "Restored $count note${if (count == 1) "" else "s"}"
                onStatusMessage(
                    if (leftOut == 0) {
                        restored
                    } else {
                        restored + ". " + resources.getQuantityString(R.plurals.locked_left_out, leftOut, leftOut)
                    }
                )
            }.onFailure { err ->
                isBusy = false
                busyLabel = ""
                if (err is LockedKeyException) askForKey = true else showFailure(err.message ?: "Wrong passphrase or invalid file.")
            }
        }
    }
    val restoreBackup: () -> Unit = { restore(false) }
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
    LaunchedEffect(askForKey) {
        if (!askForKey) return@LaunchedEffect
        askForKey = false
        AppLockSession.whenUnlocked(unlockAndRestore)
    }
    LaunchedEffect(mode) {
        if (mode != BackupMode.EXPORT && mode != BackupMode.IMPORT) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        runCatching { firstBox.requestFocus() }
    }

    PaperAlertDialog(
        shape = RoundedCornerShape(24.dp),
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = { if (!isBusy) onDismiss() },
        keepOnLock = isBusy || isPicking,
        containerColor = PaperPalette.BoardCanvas,
        title = {
            Text(
                text = when (mode) {
                    BackupMode.MENU -> "Offline Encrypted Backup"
                    BackupMode.LOCKED_WARNING -> "Locked Notes Included"
                    BackupMode.EXPORT -> "Set Backup Passphrase"
                    BackupMode.IMPORT -> "Enter Backup Passphrase"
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
                                .clip(RoundedCornerShape(16.dp))
                                .background(PaperPalette.PastelSkyBlue)
                                .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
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
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MorphIcon(
                                icon = PaperIcons.MorphBackupShield,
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
                                .clip(RoundedCornerShape(16.dp))
                                .background(PaperPalette.SurfaceCard)
                                .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(16.dp))
                                .paperPress(pressScale = 0.96f) {
                                    showImportPassphrase = false
                                    AppLockSession.beginBriefExit()
                                    isPicking = true
                                    importLauncher.launch(arrayOf("*/*"))
                                }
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
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(PaperPalette.LineBoxFill)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(strengthProgress.coerceIn(0f, 1f))
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(3.dp))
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

                    BackupMode.IMPORT -> {
                        Text(
                            text = "Restoring adds the notes from the backup. Your app lock and screen protection settings are not changed; they stay as they are on this phone.",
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
                            onAction = restoreBackup,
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
                    PaperButton(enabled = !isBusy, onClick = saveBackup) {
                        Text(if (isBusy) busyLabel.ifEmpty { "Saving..." } else stringResource(R.string.save_backup))
                    }
                }
                BackupMode.IMPORT -> {
                    PaperButton(enabled = !isBusy, onClick = restoreBackup) {
                        Text(if (isBusy) busyLabel.ifEmpty { "Restoring..." } else "Restore")
                    }
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode != BackupMode.MENU && !isBusy) {
                    PaperButton(
                        onClick = {
                            mode = BackupMode.MENU
                            errorText = null
                            showPassphrase = false
                            showConfirmPassphrase = false
                            showImportPassphrase = false
                        }
                    ) {
                        Text("Back")
                    }
                }
                PaperButton(enabled = !isBusy, onClick = onDismiss) {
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
