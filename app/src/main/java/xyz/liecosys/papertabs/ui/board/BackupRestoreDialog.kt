// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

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
import androidx.compose.foundation.border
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import xyz.liecosys.papertabs.ui.components.PaperButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import xyz.liecosys.papertabs.ui.components.PaperIconButton
import xyz.liecosys.papertabs.ui.components.PaperFieldShape
import xyz.liecosys.papertabs.ui.components.paperTextFieldColors
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring

private enum class BackupMode { MENU, LOCKED_WARNING, EXPORT, IMPORT }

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
    val boardState by viewModel.uiState.collectAsStateWithLifecycle()
    val hasLockedNotes = remember(boardState.notes) {
        boardState.notes.any { it.note.isLocked }
    }

    val hasCustomSettings = remember { FontStyleStore.hasCustomSettings() }
    val hasAnythingToBackup = boardState.notes.isNotEmpty() || boardState.folders.isNotEmpty() || hasCustomSettings

    var mode by remember { mutableStateOf(BackupMode.MENU) }
    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var showConfirmPassphrase by remember { mutableStateOf(false) }
    var showImportPassphrase by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var busyLabel by remember { mutableStateOf("") }

    val strength = remember(passphrase) {
        BackupCryptoManager.evaluatePassphraseStrength(passphrase)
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
        if (uri == null) return@rememberLauncherForActivityResult
        isBusy = true
        busyLabel = "Encrypting & verifying..."
        scope.launch {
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
                isBusy = false
                busyLabel = ""
                onDismiss()
                onStatusMessage("Verified encrypted backup saved")
            }.onFailure { err ->
                isBusy = false
                busyLabel = ""
                errorText = err.message ?: "Export failed"
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = resolveDisplayName(context, uri)
            if (!fileName.endsWith(".ptabs", ignoreCase = true)) {
                pendingImportUri = null
                errorText = "Only .ptabs backup files are supported."
                mode = BackupMode.MENU
            } else {
                pendingImportUri = uri
                passphrase = ""
                errorText = null
                mode = BackupMode.IMPORT
            }
        }
    }

    PaperAlertDialog(
        shape = RoundedCornerShape(24.dp),
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = { if (!isBusy) onDismiss() },
        containerColor = PaperPalette.BoardCanvas,
        title = {
            Text(
                text = when (mode) {
                    BackupMode.MENU -> "Offline Encrypted Backup"
                    BackupMode.LOCKED_WARNING -> "Locked Notes Included"
                    BackupMode.EXPORT -> "Set Backup Passphrase"
                    BackupMode.IMPORT -> "Enter Backup Passphrase"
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
                                    passphrase = ""
                                    confirmPassphrase = ""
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
                                    AppLockSession.suppressNextBackgroundLock = true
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
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it; errorText = null },
                            label = { Text("Passphrase (min 12 chars)") },
                            visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                PaperIconButton(
                                    onClick = { showPassphrase = !showPassphrase },
                                    contentDescription = if (showPassphrase) "Hide passphrase" else "Show passphrase",
                                    stateDescription = if (showPassphrase) "Passphrase visible" else "Passphrase hidden",
                                    selected = showPassphrase,
                                    size = 36.dp,
                                    modifier = Modifier.padding(end = 8.dp)
                                ) {
                                    MorphIcon(
                                        icon = if (showPassphrase) PaperIcons.MorphEyeOpen else PaperIcons.MorphEyeClosed,
                                        contentDescription = null,
                                        tint = if (showPassphrase) PaperPalette.AccentTint else PaperPalette.MutedOliveTaupe,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            singleLine = true,
                            enabled = !isBusy,
                            shape = PaperFieldShape,
                            colors = paperTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )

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
                                if (strength.warning != null) {
                                    Text(
                                        text = strength.warning,
                                        fontSize = 12.sp,
                                        color = PaperPalette.MutedOliveTaupe
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = confirmPassphrase,
                            onValueChange = { confirmPassphrase = it; errorText = null },
                            label = { Text("Confirm passphrase") },
                            visualTransformation = if (showConfirmPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                PaperIconButton(
                                    onClick = { showConfirmPassphrase = !showConfirmPassphrase },
                                    contentDescription = if (showConfirmPassphrase) "Hide passphrase" else "Show passphrase",
                                    stateDescription = if (showConfirmPassphrase) "Passphrase visible" else "Passphrase hidden",
                                    selected = showConfirmPassphrase,
                                    size = 36.dp,
                                    modifier = Modifier.padding(end = 8.dp)
                                ) {
                                    MorphIcon(
                                        icon = if (showConfirmPassphrase) PaperIcons.MorphEyeOpen else PaperIcons.MorphEyeClosed,
                                        contentDescription = null,
                                        tint = if (showConfirmPassphrase) PaperPalette.AccentTint else PaperPalette.MutedOliveTaupe,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            singleLine = true,
                            enabled = !isBusy,
                            shape = PaperFieldShape,
                            colors = paperTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        errorText?.let { err ->
                            Text(
                                text = err,
                                color = PaperPalette.DeleteIconTint,
                                fontSize = 12.sp
                            )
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
                        OutlinedTextField(
                            value = passphrase,
                            onValueChange = { passphrase = it; errorText = null },
                            label = { Text("Backup passphrase") },
                            visualTransformation = if (showImportPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                PaperIconButton(
                                    onClick = { showImportPassphrase = !showImportPassphrase },
                                    contentDescription = if (showImportPassphrase) "Hide passphrase" else "Show passphrase",
                                    stateDescription = if (showImportPassphrase) "Passphrase visible" else "Passphrase hidden",
                                    selected = showImportPassphrase,
                                    size = 36.dp,
                                    modifier = Modifier.padding(end = 8.dp)
                                ) {
                                    MorphIcon(
                                        icon = if (showImportPassphrase) PaperIcons.MorphEyeOpen else PaperIcons.MorphEyeClosed,
                                        contentDescription = null,
                                        tint = if (showImportPassphrase) PaperPalette.AccentTint else PaperPalette.MutedOliveTaupe,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            },
                            singleLine = true,
                            enabled = !isBusy,
                            shape = PaperFieldShape,
                            colors = paperTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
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
                BackupMode.MENU -> Unit
                BackupMode.LOCKED_WARNING -> {
                    PaperButton(primary = true,
                        onClick = {
                            val activity = context as? FragmentActivity
                            if (activity != null && BiometricHelper.canAuthenticate(context)) {
                                BiometricHelper.authenticate(
                                    activity = activity,
                                    title = "Verify Export",
                                    subtitle = "Confirm identity to export locked notes",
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
                    PaperButton(enabled = !isBusy,
                        onClick = {
                            val normalizedPass = BackupCryptoManager.normalizePassphrase(passphrase)
                            val normalizedConfirm = BackupCryptoManager.normalizePassphrase(confirmPassphrase)
                            when {
                                normalizedPass.length < BackupCryptoManager.MIN_PASSPHRASE_LENGTH ->
                                    errorText = "Use at least ${BackupCryptoManager.MIN_PASSPHRASE_LENGTH} characters."
                                normalizedPass != normalizedConfirm ->
                                    errorText = "Passphrases don't match."
                                else -> {
                                    val stamp = SimpleDateFormat("dd-MM-yyyy-HH-mm-ss", Locale.US).format(Date())
                                    AppLockSession.suppressNextBackgroundLock = true
                                    exportLauncher.launch("PaperTabs-Backup-$stamp.ptabs")
                                }
                            }
                        }
                    ) {
                        Text(if (isBusy) busyLabel.ifEmpty { "Saving..." } else "Choose File")
                    }
                }
                BackupMode.IMPORT -> {
                    PaperButton(enabled = !isBusy,
                        onClick = {
                            val uri = pendingImportUri ?: return@PaperButton
                            if (passphrase.isEmpty()) {
                                errorText = "Enter your backup passphrase."
                                return@PaperButton
                            }
                            isBusy = true
                            busyLabel = "Decrypting & importing..."
                            scope.launch {
                                runCatching {
                                    val blob = withContext(Dispatchers.IO) {
                                        context.contentResolver.openInputStream(uri)?.use { input ->
                                            readBoundedBytes(input, BackupCryptoManager.MAX_BACKUP_BYTES)
                                        } ?: error("Unable to read backup file.")
                                    }
                                    viewModel.importEncryptedBackup(blob, passphrase)
                                }.onSuccess { count ->
                                    isBusy = false
                                    busyLabel = ""
                                    onDismiss()
                                    onStatusMessage(if (count == 0) "Backup settings restored" else "Restored $count note${if (count == 1) "" else "s"}")
                                }.onFailure { err ->
                                    isBusy = false
                                    busyLabel = ""
                                    errorText = err.message ?: "Wrong passphrase or invalid file."
                                }
                            }
                        }
                    ) {
                        Text(if (isBusy) busyLabel.ifEmpty { "Restoring..." } else "Restore")
                    }
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (mode != BackupMode.MENU && !isBusy) {
                    PaperButton(onClick = { mode = BackupMode.MENU; errorText = null }) {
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
