// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.content.ClipboardManager
import xyz.liecosys.papertabs.ui.components.CopiedTextCleaner
import xyz.liecosys.papertabs.ui.components.SensitiveClipboard
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.LocalAlwaysPrivateKeyboard
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import xyz.liecosys.papertabs.ui.components.PaperButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import xyz.liecosys.papertabs.ui.security.FirstLockWarning
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.board.NotePngShareHelper
import xyz.liecosys.papertabs.reminder.NoteReminderScheduler
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.paperButtonSurface
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import xyz.liecosys.papertabs.data.deleteDocumentIfEmpty
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import androidx.compose.ui.semantics.Role
import xyz.liecosys.papertabs.ui.components.paperSelected
import androidx.compose.animation.animateContentSize


@Composable
fun NoteEditorScreen(
    viewModel: NoteEditorViewModel,
    onNavigateBack: () -> Unit,
    onBackUp: () -> Unit,
    onDuplicated: (Long) -> Unit,
    onDeleted: (NoteWithLines?) -> Unit,
    onClosed: (NoteClosed) -> Unit = {}
) {
    val fullState = viewModel.uiState.collectAsStateWithLifecycle()
    val uiState by remember(fullState) {
        derivedStateOf { fullState.value.copy(title = "", lines = emptyList(), pendingFocusKey = null, pendingFocusAtEnd = false) }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnClosed by rememberUpdatedState(onClosed)
    LaunchedEffect(uiState.closed) { uiState.closed?.let { currentOnClosed(it) } }
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    val context = LocalContext.current
    val linesController = rememberEditorLinesController(viewModel)
    var didAutoFocusNewNote by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(uiState.isLoaded) {
        val loaded = fullState.value
        if (!didAutoFocusNewNote && loaded.isLoaded &&
            loaded.title.isEmpty() &&
            loaded.lines.size == 1 &&
            loaded.lines[0].text.isEmpty()
        ) {
            didAutoFocusNewNote = true
            viewModel.focusFirstLine()
        }
    }
    if (uiState.isLocked) {
        DisposableEffect(Unit) {
            AppLockSession.lockedNoteOpened()
            onDispose { AppLockSession.lockedNoteClosed() }
        }
    }
    val backgroundColor by animateColorAsState(
        targetValue = PaperPalette.colorFromHex(uiState.colorHex),
        animationSpec = tween(durationMillis = 220),
        label = "noteBackgroundColor"
    )

    var showReminderDialog by remember { mutableStateOf(false) }
    var showDestructDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showLockWarning by remember { mutableStateOf(false) }
    var showLockedExportWarning by remember { mutableStateOf(false) }
    var pendingExportAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        AppLockSession.whenUnlocked { showReminderDialog = true }
    }

    val openReminderPicker = {
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            AppLockSession.beginBriefExit()
notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            showReminderDialog = true
        }
    }

    val writeExport: (android.net.Uri, String, () -> String) -> Unit = { uri, doneMessage, format ->
        AppLockSession.whenUnlocked {
            viewModel.whenReadable { readable ->
                val saved = readable && runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(format().toByteArray(StandardCharsets.UTF_8))
                    } ?: error("Unable to open destination file.")
                }.isSuccess
                if (!saved) deleteDocumentIfEmpty(context, uri)
                PaperSonarController.show(
                    message = if (saved) doneMessage else "Failed to export file",
                    tone = if (saved) SonarTone.SUCCESS else SonarTone.DESTRUCTIVE,
                    icon = PaperIcons.ExportFile
                )
            }
        }
    }

    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null) writeExport(uri, "Exported Markdown (.md)", viewModel::formatAsMarkdown)
    }

    val exportTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) writeExport(uri, "Exported Plain Text (.txt)", viewModel::formatAsPlainText)
    }

    val guardLockedExport: (() -> Unit) -> Unit = { action ->
        if (uiState.isLocked) {
            pendingExportAction = action
            showLockedExportWarning = true
        } else {
            action()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) viewModel.closeIfExpired()
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.flushSave()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val resources = LocalResources.current
    val didNotWork: (Int) -> Unit = { message ->
        PaperSonarController.show(resources.getString(message), tone = SonarTone.DESTRUCTIVE)
    }

    val lockNote: () -> Unit = {
        (context as? FragmentActivity)?.let { activity ->
            BiometricHelper.authenticate(
                activity = activity,
                title = "Lock Note",
                subtitle = "Verify biometrics or device PIN to lock this note",
                requireLockedKey = true,
                onSuccess = {
                    viewModel.setLocked(true) { worked ->
                        if (worked) {
                            PaperSonarController.show(
                                message = "Note locked",
                                tone = SonarTone.SUCCESS,
                                morphIcon = PaperIcons.MorphLockClosed
                            )
                        } else {
                            didNotWork(R.string.lock_failed)
                        }
                    }
                }
            )
        }
    }

    var showDiscardDialog by remember { mutableStateOf(false) }
    val handleBack = {
        if (viewModel.wouldLoseEdits()) {
            showDiscardDialog = true
        } else {
            viewModel.flushOrDiscardEmpty()
            onNavigateBack()
        }
    }
    val unlockThen: (() -> Unit) -> Unit = { action ->
        (context as? FragmentActivity)?.let { activity ->
            BiometricHelper.authenticate(
                activity = activity,
                title = "Unlock Note",
                subtitle = "Verify your identity to open this note",
                requireLockedKey = true,
                onSuccess = action
            )
        }
    }
    val hasNote = uiState.closed == null && !uiState.decryptionError && !uiState.notFoundError

    BackHandler(onBack = handleBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
    ) {

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .paperPress(pressScale = 0.92f, onClick = handleBack)
                    .paperButtonSurface()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MorphIcon(
                    icon = PaperIcons.MorphBackArrow,
                    contentDescription = stringResource(R.string.back),
                    tint = PaperPalette.PrimaryInk,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.back),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = PaperPalette.PrimaryInk
                    )
                )
            }

            if (!uiState.requiresUnlock && hasNote) Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(PaperPalette.LineBoxFill)
                        .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape)
                        .alpha(if (uiState.canUndo) 1f else 0.38f)
                        .paperPress(enabled = uiState.canUndo, pressScale = 0.88f) {
                            val count = viewModel.undo()
                            if (count > 0) {
                                PaperSonarController.show(
                                    message = "Undid change",
                                    tone = SonarTone.NEUTRAL,
                                    morphIcon = PaperIcons.MorphUndoArrow,
                                    rewindCount = count
                                )
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    MorphIcon(
                        icon = PaperIcons.MorphUndoArrow,
                        contentDescription = "Undo",
                        tint = PaperPalette.PrimaryInk,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(PaperPalette.LineBoxFill)
                        .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape)
                        .alpha(if (uiState.canRedo) 1f else 0.38f)
                        .paperPress(enabled = uiState.canRedo, pressScale = 0.88f) {
                            viewModel.redo()
                            PaperSonarController.show(
                                message = "Redid change",
                                tone = SonarTone.NEUTRAL,
                                morphIcon = PaperIcons.MorphRedoArrow
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    MorphIcon(
                        icon = PaperIcons.MorphRedoArrow,
                        contentDescription = "Redo",
                        tint = PaperPalette.PrimaryInk,
                        modifier = Modifier.size(16.dp)
                    )
                }

                val hasReminder = uiState.reminderAt != null
                val reminderBg by animateColorAsState(
                    targetValue = if (hasReminder) PaperPalette.ChecklistActiveBg else PaperPalette.LineBoxFill,
                    animationSpec = tween(durationMillis = 180),
                    label = "reminderBg"
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(reminderBg)
                        .paperPress(pressScale = 0.88f) {
                            openReminderPicker()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    MorphIcon(
                        icon = if (hasReminder) PaperIcons.MorphBellActive else PaperIcons.MorphBell,
                        contentDescription = "Reminder",
                        tint = if (hasReminder) PaperPalette.ChecklistActiveTint else PaperPalette.PrimaryInk,
                        modifier = Modifier.size(16.dp)
                    )
                }

                val lockBg by animateColorAsState(
                    targetValue = if (uiState.isLocked) PaperPalette.ChecklistActiveBg else PaperPalette.LineBoxFill,
                    animationSpec = tween(durationMillis = 180),
                    label = "lockBg"
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(lockBg)
                        .paperPress(pressScale = 0.88f) {
                            val activity = context as? FragmentActivity
                            if (uiState.isLocked) {
                                if (activity != null && BiometricHelper.canAuthenticate(context)) {
                                    BiometricHelper.authenticate(
                                        activity = activity,
                                        title = "Unlock Note",
                                        subtitle = "Verify biometrics or device PIN to remove lock",
                                        requireLockedKey = true,
                                        onSuccess = {
                                            viewModel.setLocked(false) { worked ->
                                                if (worked) {
                                                    PaperSonarController.show(
                                                        message = "Note unlocked",
                                                        tone = SonarTone.NEUTRAL,
                                                        morphIcon = PaperIcons.MorphLockOpen
                                                    )
                                                } else {
                                                    didNotWork(R.string.unlock_failed)
                                                }
                                            }
                                        }
                                    )
                                } else {
                                    PaperSonarController.show(
                                        message = "Set a device PIN or biometric lock to unlock this note",
                                        tone = SonarTone.WARNING,
                                        morphIcon = PaperIcons.MorphLockClosed
                                    )
                                }
                            } else {
                                if (activity != null && BiometricHelper.canAuthenticate(context)) {
                                    if (FirstLockWarning.isNeeded(context)) showLockWarning = true else lockNote()
                                } else {
                                    PaperSonarController.show(
                                        message = "Set a device PIN or biometric lock in Android Settings first",
                                        tone = SonarTone.WARNING,
                                        morphIcon = PaperIcons.MorphLockClosed
                                    )
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    MorphIcon(
                        icon = if (uiState.isLocked) PaperIcons.MorphLockClosed else PaperIcons.MorphLockOpen,
                        contentDescription = if (uiState.isLocked) "Unlock note" else "Lock note",
                        tint = if (uiState.isLocked) PaperPalette.ChecklistActiveTint else PaperPalette.PrimaryInk,
                        modifier = Modifier.size(16.dp)
                    )
                }

                val pinBg by animateColorAsState(
                    targetValue = if (uiState.isPinned) PaperPalette.ChecklistActiveBg else PaperPalette.LineBoxFill,
                    animationSpec = tween(durationMillis = 180),
                    label = "pinBg"
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(pinBg)
                        .paperPress(pressScale = 0.88f) {
                            viewModel.togglePin { worked, nowPinned ->
                                if (worked) {
                                    PaperSonarController.show(
                                        message = if (nowPinned) "Note pinned" else "Note unpinned",
                                        tone = if (nowPinned) SonarTone.SUCCESS else SonarTone.NEUTRAL,
                                        morphIcon = if (nowPinned) PaperIcons.MorphPinOn else PaperIcons.MorphPinOff
                                    )
                                } else {
                                    didNotWork(if (nowPinned) R.string.pin_failed else R.string.unpin_failed)
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    MorphIcon(
                        icon = if (uiState.isPinned) PaperIcons.MorphPinOn else PaperIcons.MorphPinOff,
                        contentDescription = if (uiState.isPinned) "Unpin note" else "Pin note",
                        tint = if (uiState.isPinned) PaperPalette.ChecklistActiveTint else PaperPalette.MutedOliveTaupe,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Box {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(PaperPalette.LineBoxFill)
                            .paperBorder(1.dp, PaperPalette.CardBorder, CircleShape)
                            .paperPress(pressScale = 0.88f) { showMoreMenu = true },
                        contentAlignment = Alignment.Center
                    ) {
                        MorphIcon(
                            icon = PaperIcons.MorphInfoCircle,
                            contentDescription = "More options",
                            tint = PaperPalette.PrimaryInk,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    PaperMenuSheet(
                        expanded = showMoreMenu,
                        onDismissRequest = { showMoreMenu = false },
                        shape = RoundedCornerShape(18.dp),
                        containerColor = PaperPalette.BoardCanvas
                    ) {
                        DropdownMenuItem(
                            colors = MenuDefaults.itemColors(textColor = PaperPalette.PrimaryInk, leadingIconColor = PaperPalette.PrimaryInk),
                            text = { Text("Share text") },
                            leadingIcon = {
                                Icon(PaperIcons.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showMoreMenu = false
                                guardLockedExport {
                                    val text = viewModel.formatAsShareText()
                                    if (text.isNotEmpty()) {
                                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, text)
                                        }
                                        AppLockSession.beginBriefExit()
context.startActivity(Intent.createChooser(sendIntent, "Share note"))
                                    }
                                }
                            }
                        )
                        DropdownMenuItem(
                            colors = MenuDefaults.itemColors(textColor = PaperPalette.PrimaryInk, leadingIconColor = PaperPalette.PrimaryInk),
                            text = { Text("Share as PNG") },
                            leadingIcon = {
                                Icon(PaperIcons.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showMoreMenu = false
                                guardLockedExport {
                                    val snapshot = NoteWithLines(
                                        note = xyz.liecosys.papertabs.data.local.NoteEntity(
                                            id = uiState.noteId,
                                            title = fullState.value.title,
                                            colorHex = uiState.colorHex,
                                            isPinned = uiState.isPinned,
                                            isLocked = uiState.isLocked
                                        ),
                                        lines = fullState.value.lines.mapIndexed { idx, l ->
                                            NoteLineEntity(
                                                id = l.dbId,
                                                noteId = uiState.noteId,
                                                text = l.text,
                                                isChecklist = l.isChecklist,
                                                isChecked = l.isChecked,
                                                lineOrder = idx,
                                                lineType = l.lineType
                                            )
                                        }
                                    )
                                    NotePngShareHelper.shareNoteAsPng(context, snapshot)
                                }
                            }
                        )
                        DropdownMenuItem(
                            colors = MenuDefaults.itemColors(textColor = PaperPalette.PrimaryInk, leadingIconColor = PaperPalette.PrimaryInk),
                            text = { Text("Export Markdown (.md)") },
                            leadingIcon = {
                                Icon(PaperIcons.ExportFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showMoreMenu = false
                                guardLockedExport {
                                    AppLockSession.beginBriefExit()
exportMarkdownLauncher.launch("${viewModel.suggestedExportBaseName()}.md")
                                }
                            }
                        )
                        DropdownMenuItem(
                            colors = MenuDefaults.itemColors(textColor = PaperPalette.PrimaryInk, leadingIconColor = PaperPalette.PrimaryInk),
                            text = { Text("Export Plain Text (.txt)") },
                            leadingIcon = {
                                Icon(PaperIcons.ExportFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showMoreMenu = false
                                guardLockedExport {
                                    AppLockSession.beginBriefExit()
exportTextLauncher.launch("${viewModel.suggestedExportBaseName()}.txt")
                                }
                            }
                        )
                        DropdownMenuItem(
                            colors = MenuDefaults.itemColors(textColor = PaperPalette.PrimaryInk, leadingIconColor = PaperPalette.PrimaryInk),
                            text = {
                                Text(if (uiState.destructAt != null) "Self-destruct timer (Active)" else "Self-destruct timer")
                            },
                            leadingIcon = {
                                Icon(PaperIcons.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showMoreMenu = false
                                showDestructDialog = true
                            }
                        )
                        DropdownMenuItem(
                            colors = MenuDefaults.itemColors(textColor = PaperPalette.PrimaryInk, leadingIconColor = PaperPalette.PrimaryInk),
                            text = { Text("Duplicate note") },
                            leadingIcon = {
                                Icon(PaperIcons.Duplicate, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showMoreMenu = false
                                if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.duplicateNote(onDuplicated) { didNotWork(R.string.duplicate_failed) }
                            }
                        )
                        DropdownMenuItem(
                            colors = MenuDefaults.itemColors(textColor = PaperPalette.PrimaryInk, leadingIconColor = PaperPalette.PrimaryInk),
                            text = { Text("Note info") },
                            leadingIcon = {
                                Icon(PaperIcons.InfoCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            onClick = {
                                showMoreMenu = false
                                showInfoDialog = true
                            }
                        )
                    }
                }

                val trashInteraction = remember { MutableInteractionSource() }
                val isTrashPressed by trashInteraction.collectIsPressedAsState()
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(PaperPalette.DeleteIconBg)
                        .clickable(
                            interactionSource = trashInteraction,
                            indication = null
                        ) {
                            if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            viewModel.deleteNote(onDeleted) { didNotWork(R.string.delete_failed) }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    MorphIcon(
                        icon = if (isTrashPressed) PaperIcons.MorphTrashOpen else PaperIcons.MorphTrashIdle,
                        contentDescription = stringResource(R.string.delete_note),
                        tint = PaperPalette.DeleteIconTint,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        if (uiState.requiresUnlock) {
            LockedNotePanel(onUnlock = { unlockThen { viewModel.reveal() } })
        } else if (uiState.closed != null) {
            Spacer(modifier = Modifier.fillMaxSize())
        } else if (uiState.decryptionError || uiState.notFoundError) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                MorphIcon(
                    icon = PaperIcons.MorphLockClosed,
                    contentDescription = null,
                    tint = PaperPalette.DeleteIconTint,
                    modifier = Modifier.size(36.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (uiState.notFoundError) "This note no longer exists" else "Could not decrypt this note",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PaperPalette.PrimaryInk
                    )
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (uiState.notFoundError) {
                        "It may have been deleted or self-destructed."
                    } else {
                        "Editing is disabled so the encrypted data is not overwritten."
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        color = PaperPalette.MutedOliveTaupe
                    )
                )
                if (uiState.decryptionError) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperButton(
                            onClick = {
                                viewModel.deleteNote(onDeleted) { didNotWork(R.string.delete_failed) }
                            }
                        ) { Text(stringResource(R.string.delete_note), color = PaperPalette.DeleteIconTint) }
                        PaperButton(
                            primary = true,
                            onClick = {
                                if (BiometricHelper.canAuthenticate(context)) {
                                    unlockThen { viewModel.tryAgain() }
                                } else {
                                    viewModel.tryAgain()
                                }
                            }
                        ) { Text(stringResource(R.string.try_again)) }
                    }
                }
            }
        } else {
        if (uiState.saveNeedsUnlock) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.not_saved_yet),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 12.sp,
                        color = PaperPalette.DeleteIconTint
                    ),
                    modifier = Modifier.weight(1f)
                )
                PaperButton(onClick = { unlockThen { viewModel.unlockAndSave() } }) {
                    Text(stringResource(R.string.unlock_to_save))
                }
            }
        }
        if (uiState.saveError != null) {
            Text(
                text = "Save failed: ${uiState.saveError}",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 12.sp,
                    color = PaperPalette.DeleteIconTint
                ),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
            )
        }
        val clipboard = LocalClipboard.current
        val noteClipboard = remember(clipboard, uiState.isLocked) {
            if (uiState.isLocked) {
                SensitiveClipboard(clipboard, context.getSystemService(ClipboardManager::class.java)) {
                    CopiedTextCleaner.schedule(context.applicationContext)
                }
            } else {
                clipboard
            }
        }
        CompositionLocalProvider(
            LocalClipboard provides noteClipboard,
            LocalAlwaysPrivateKeyboard provides uiState.isLocked
        ) {
        EditorLines(
            state = fullState,
            controller = linesController,
            header = {
                val title by remember(fullState) { derivedStateOf { fullState.value.title } }
                Column {
                    Spacer(modifier = Modifier.height(6.dp))

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    ) {
                        if (title.isEmpty()) {
                            Text(
                                text = stringResource(R.string.title_placeholder),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 22.sp,
                                    color = PaperPalette.TitlePlaceholderInk
                                )
                            )
                        }
                        PaperKeyboard {
                            BasicTextField(
                                value = title,
                                onValueChange = { viewModel.updateTitle(it.replace("\n", "")) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(
                                    onNext = { viewModel.focusFirstLine() }
                                ),
                                textStyle = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 22.sp,
                                    color = PaperPalette.PrimaryInk
                                ),
                                cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PaperPalette.PastelSwatches.forEach { swatch ->
                            val isSelected = swatch.hex.equals(uiState.colorHex, ignoreCase = true)
                            val swatchScale by animateFloatAsState(
                                targetValue = if (isSelected) 1.12f else 1f,
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                    stiffness = Spring.StiffnessMedium
                                ),
                                label = "swatchScale"
                            )
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .graphicsLayer {
                                        scaleX = swatchScale
                                        scaleY = swatchScale
                                    }
                                    .clip(CircleShape)
                                    .background(swatch.color)
                                    .paperBorder(
                                        width = if (isSelected) 2.5.dp else 1.dp,
                                        color = if (isSelected) PaperPalette.PrimaryInk else PaperPalette.SwatchBorder,
                                        shape = CircleShape
                                    )
                                    .paperSelected(isSelected, swatch.name)
                                    .paperPress(pressScale = 0.88f, hapticOnPress = false, role = Role.RadioButton) {
                                        if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        viewModel.selectColor(swatch.hex)
                                    }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))
                }
            },
            footer = {
                Column {
                    Spacer(modifier = Modifier.height(2.dp))

                    val hasCheckedItems by remember(fullState) {
                        derivedStateOf { fullState.value.lines.any { it.isChecklist && it.isChecked } }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 32.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.add_line),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = PaperPalette.MutedOliveTaupe
                            ),
                            modifier = Modifier
                                .clip(CircleShape)
                                .paperPress(pressScale = 0.93f) { viewModel.appendLineAtEnd() }
                                .paperButtonSurface()
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )

                        if (hasCheckedItems) {
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = "Uncheck all",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.MutedOliveTaupe
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(PaperPalette.LineBoxFill)
                                    .paperPress(pressScale = 0.94f) {
                                        viewModel.uncheckAllChecklistLines()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                            Text(
                                text = "Clear done",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.DeleteIconTint
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(PaperPalette.DeleteIconBg)
                                    .paperPress(pressScale = 0.94f) {
                                        viewModel.clearCompletedChecklistLines()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    val reminderAt = uiState.reminderAt
                    if (reminderAt != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        val repeatSuffix = when (uiState.reminderRepeat) {
                            NoteReminderScheduler.REPEAT_DAILY -> " · Daily"
                            NoteReminderScheduler.REPEAT_WEEKDAYS -> " · Weekdays"
                            NoteReminderScheduler.REPEAT_WEEKLY -> " · Weekly"
                            else -> ""
                        }
                        val reminderLabel = remember(reminderAt, repeatSuffix) {
                            formatReminderBadge(context, reminderAt) + repeatSuffix
                        }
                        Row(
                            modifier = Modifier
                                .padding(start = 32.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(PaperPalette.ChecklistActiveBg)
                                .paperPress(pressScale = 0.95f) { openReminderPicker() }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = PaperIcons.Bell,
                                contentDescription = null,
                                tint = PaperPalette.ChecklistActiveTint,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = reminderLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.ChecklistActiveTint
                                )
                            )
                        }
                    }

                    val destructAt = uiState.destructAt
                    if (destructAt != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .padding(start = 32.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(PaperPalette.DeleteIconBg)
                                .paperPress(pressScale = 0.95f) { showDestructDialog = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "⏳ Self-destructs ${formatFullDateTime(context, destructAt)}",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.DeleteIconTint
                                )
                            )
                        }
                    }

                    if (uiState.updatedAt > 0L) {
                        Spacer(modifier = Modifier.height(16.dp))
                        val editedLabel = remember(uiState.updatedAt) {
                            formatEditedTime(context, uiState.updatedAt)
                        }
                        Text(
                            text = editedLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                color = PaperPalette.MutedOliveTaupe
                            ),
                            modifier = Modifier
                                .padding(start = 32.dp)
                                .clip(CircleShape)
                                .paperPress(pressScale = 0.95f) { showInfoDialog = true }
                                .paperButtonSurface()
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        )
        }
        }
    }

    if (showDiscardDialog) {
        PaperAlertDialog(
            shape = RoundedCornerShape(24.dp),
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.discard_title)) },
            text = { Text(stringResource(R.string.discard_body)) },
            dismissButton = {
                PaperButton(
                    onClick = {
                        showDiscardDialog = false
                        viewModel.discardEdits()
                        onNavigateBack()
                    }
                ) { Text(stringResource(R.string.discard), color = PaperPalette.DeleteIconTint) }
            },
            confirmButton = {
                PaperButton(
                    primary = true,
                    onClick = {
                        showDiscardDialog = false
                        unlockThen { viewModel.unlockAndSave() }
                    }
                ) { Text(stringResource(R.string.unlock_to_save)) }
            }
        )
    }

    if (showLockWarning) {
        FirstLockWarning.Sheet(
            onBackUp = {
                showLockWarning = false
                onBackUp()
            },
            onLock = {
                showLockWarning = false
                lockNote()
            },
            onDismiss = { showLockWarning = false }
        )
    }

    if (showLockedExportWarning) {
        PaperAlertDialog(
            shape = RoundedCornerShape(24.dp),
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = {
                showLockedExportWarning = false
                pendingExportAction = null
            },
            title = {
                Text(
                    text = "Export Locked Note?",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = PaperPalette.PrimaryInk
                    )
                )
            },
            text = {
                Text(
                    text = "This note is locked inside PaperTabs. Exporting or sharing it creates an unencrypted plain-text copy outside the app.",
                    style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.PrimaryInk)
                )
            },
            confirmButton = {
                PaperButton(primary = true,
                    onClick = {
                        val action = pendingExportAction
                        showLockedExportWarning = false
                        pendingExportAction = null
                        action?.invoke()
                    }
                ) {
                    Text("Export Anyway", color = PaperPalette.DeleteIconTint)
                }
            },
            dismissButton = {
                PaperButton(onClick = {
                        showLockedExportWarning = false
                        pendingExportAction = null
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showReminderDialog) {
        ReminderPickerDialog(
            currentReminderAt = uiState.reminderAt,
            currentRepeat = uiState.reminderRepeat,
            onSelectReminder = { timestampMs, repeat ->
                showReminderDialog = false
                viewModel.setReminder(timestampMs, repeat) { worked ->
                    if (worked) {
                        PaperSonarController.show(
                            message = "Reminder set",
                            tone = SonarTone.SUCCESS,
                            icon = PaperIcons.Bell
                        )
                    } else {
                        didNotWork(R.string.reminder_failed)
                    }
                }
            },
            onClearReminder = {
                showReminderDialog = false
                viewModel.setReminder(null, null) { worked ->
                    if (worked) {
                        PaperSonarController.show(
                            message = "Reminder cleared",
                            tone = SonarTone.NEUTRAL,
                            icon = PaperIcons.Bell
                        )
                    } else {
                        didNotWork(R.string.reminder_failed)
                    }
                }
            },
            onDismiss = { showReminderDialog = false }
        )
    }

    if (showDestructDialog) {
        SelfDestructDialog(
            currentDestructAt = uiState.destructAt,
            currentNotifyMinutes = uiState.destructNotifyMinutes,
            onSelectDestruct = { destructAtMs, notifyMins ->
                showDestructDialog = false
                val before = uiState.destructAt
                val warningBefore = uiState.destructNotifyMinutes
                viewModel.setDestruct(destructAtMs, notifyMins) { worked ->
                    if (worked) {
                        PaperSonarController.show(
                            message = resources.getString(R.string.destruct_set, formatShortMoment(context, destructAtMs)),
                            tone = SonarTone.WARNING,
                            morphIcon = PaperIcons.MorphTimer,
                            actionLabel = resources.getString(R.string.undo),
                            onAction = {
                                viewModel.setDestruct(before, warningBefore) { undone ->
                                    if (!undone) didNotWork(R.string.destruct_failed)
                                }
                            }
                        )
                    } else {
                        didNotWork(R.string.destruct_failed)
                    }
                }
            },
            onClearDestruct = {
                showDestructDialog = false
                viewModel.setDestruct(null, null) { worked ->
                    if (worked) {
                        PaperSonarController.show(
                            message = "Self-destruct disabled",
                            tone = SonarTone.NEUTRAL,
                            morphIcon = PaperIcons.MorphTimer
                        )
                    } else {
                        didNotWork(R.string.destruct_failed)
                    }
                }
            },
            onDismiss = { showDestructDialog = false }
        )
    }

    if (showInfoDialog) {
        val wordCount = remember(fullState.value.title, fullState.value.lines) {
            countWords(fullState.value.title, fullState.value.lines)
        }
        val charCount = remember(fullState.value.title, fullState.value.lines) {
            countCharacters(fullState.value.title, fullState.value.lines)
        }
        NoteInfoDialog(
            createdAt = uiState.createdAt,
            updatedAt = uiState.updatedAt,
            wordCount = wordCount,
            charCount = charCount,
            reminderAt = uiState.reminderAt,
            destructAt = uiState.destructAt,
            onDismiss = { showInfoDialog = false }
        )
    }
}

@Composable
private fun LockedNotePanel(onUnlock: () -> Unit) {
    val currentOnUnlock by rememberUpdatedState(onUnlock)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { currentOnUnlock() } }
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MorphIcon(
                icon = PaperIcons.MorphLockClosed,
                contentDescription = null,
                tint = PaperPalette.PrimaryInk,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = stringResource(R.string.note_is_locked),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PaperPalette.PrimaryInk
                )
            )
            PaperButton(onClick = onUnlock) { Text(stringResource(R.string.tap_to_unlock)) }
        }
    }
}

private fun formatEditedTime(context: android.content.Context, timestampMs: Long): String {
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val timeFmt = SimpleDateFormat(if (is24) "HH:mm" else "h:mm a", Locale.getDefault())
    val dateFmt = SimpleDateFormat(if (is24) "MMM d, HH:mm" else "MMM d, h:mm a", Locale.getDefault())
    return if (DateUtils.isToday(timestampMs)) {
        "Edited Today, ${timeFmt.format(Date(timestampMs))}"
    } else {
        "Edited ${dateFmt.format(Date(timestampMs))}"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderPickerDialog(
    currentReminderAt: Long?,
    currentRepeat: String?,
    onSelectReminder: (Long, String?) -> Unit,
    onClearReminder: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var showPicker by remember { mutableStateOf(false) }
    var selectedRepeat by remember { mutableStateOf(currentRepeat) }
    val notificationsGranted by rememberNotificationsAllowed()

    val repeatOptions = listOf(
        null to "Once",
        NoteReminderScheduler.REPEAT_DAILY to "Daily",
        NoteReminderScheduler.REPEAT_WEEKDAYS to "Weekdays",
        NoteReminderScheduler.REPEAT_WEEKLY to "Weekly"
    )

    PaperAlertDialog(
        shape = RoundedCornerShape(24.dp),
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Note reminder",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = PaperPalette.PrimaryInk
                )
            )
        },
        text = {
            Column(
                modifier = Modifier.animateContentSize(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!notificationsGranted) {
                    Text(
                        text = "Notifications are disabled. Grant permission in system Settings so reminders can alert you.",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            color = PaperPalette.DeleteIconTint
                        )
                    )
                    PaperButton(onClick = { openNotificationSettings(context) }) {
                        Text("Notification settings")
                    }
                }
                if (currentReminderAt != null) {
                    Text(
                        text = "Scheduled: ${formatFullDateTime(context, currentReminderAt)}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = PaperPalette.ChecklistActiveTint,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }

                Text(
                    text = "Repeat:",
                    style = MaterialTheme.typography.labelSmall.copy(color = PaperPalette.MutedOliveTaupe)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    repeatOptions.forEach { (key, label) ->
                        val active = selectedRepeat == key
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (active) PaperPalette.ChecklistActiveBg else PaperPalette.LineBoxFill
                                )
                                .paperSelected(active)
                                .paperPress(pressScale = 0.94f, role = Role.RadioButton) { selectedRepeat = key }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = if (active) PaperPalette.ChecklistActiveTint else PaperPalette.PrimaryInk
                                )
                            )
                        }
                    }
                }

                ReminderPresetRow(
                    label = "In 1 hour",
                    onClick = { onSelectReminder(System.currentTimeMillis() + 60L * 60L * 1000L, selectedRepeat) }
                )

                val eveningTarget = remember { computeNextEveningMillis() }
                ReminderPresetRow(
                    label = if (DateUtils.isToday(eveningTarget)) "Later today · 6:00 PM" else "Tomorrow · 6:00 PM",
                    onClick = { onSelectReminder(eveningTarget, selectedRepeat) }
                )

                val tomorrowMorning = remember { computeTomorrowMorningMillis() }
                ReminderPresetRow(
                    label = "Tomorrow morning · 9:00 AM",
                    onClick = { onSelectReminder(tomorrowMorning, selectedRepeat) }
                )

                ReminderPresetRow(
                    label = "Pick date & time...",
                    onClick = { showPicker = true }
                )
            }
        },
        confirmButton = {
            if (currentReminderAt != null) {
                PaperButton(primary = true, onClick = onClearReminder) {
                    Text("Clear reminder", color = PaperPalette.DeleteIconTint)
                }
            }
        },
        dismissButton = {
            PaperButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    if (showPicker) {
        MomentPicker(
            current = currentReminderAt,
            confirmLabel = stringResource(R.string.set_reminder),
            onPick = { onSelectReminder(it, selectedRepeat) },
            onDismiss = { showPicker = false }
        )
    }
}

@Composable
private fun ReminderPresetRow(
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PaperPalette.LineBoxFill)
            .paperPress(pressScale = 0.97f, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(
                color = PaperPalette.PrimaryInk,
                fontWeight = FontWeight.Medium
            )
        )
    }
}

@Composable
private fun NoteInfoDialog(
    createdAt: Long,
    updatedAt: Long,
    wordCount: Int,
    charCount: Int,
    reminderAt: Long?,
    destructAt: Long?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    PaperAlertDialog(
        shape = RoundedCornerShape(24.dp),
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Note info",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.SemiBold,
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
                NoteInfoRow(
                    label = "Created",
                    value = if (createdAt > 0L) formatFullDateTime(context, createdAt) else "Just now"
                )
                NoteInfoRow(
                    label = "Last edited",
                    value = if (updatedAt > 0L) formatFullDateTime(context, updatedAt) else "Just now"
                )
                NoteInfoRow(label = "Words", value = wordCount.toString())
                NoteInfoRow(label = "Characters", value = charCount.toString())
                NoteInfoRow(
                    label = "Reminder",
                    value = if (reminderAt != null) formatFullDateTime(context, reminderAt) else "None"
                )
                NoteInfoRow(
                    label = "Self-destruct",
                    value = if (destructAt != null) formatFullDateTime(context, destructAt) else "Off"
                )
            }
        },
        confirmButton = {
            PaperButton(primary = true, onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun NoteInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                color = PaperPalette.PrimaryInk,
                fontWeight = FontWeight.Medium
            )
        )
    }
}

private fun countWords(title: String, lines: List<EditableLine>): Int {
    val wordRegex = Regex("\\S+")
    var total = wordRegex.findAll(title).count()
    for (line in lines) {
        if (line.text.isNotBlank()) {
            total += wordRegex.findAll(line.text).count()
        }
    }
    return total
}

private fun countCharacters(title: String, lines: List<EditableLine>): Int {
    var total = title.length
    for (line in lines) {
        total += line.text.length
    }
    return total
}

private fun computeNextEveningMillis(): Long {
    val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 18)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    if (cal.timeInMillis <= System.currentTimeMillis() + 5 * 60 * 1000L) {
        cal.add(Calendar.DAY_OF_YEAR, 1)
    }
    return cal.timeInMillis
}

private fun computeTomorrowMorningMillis(): Long {
    return Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, 9)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private fun formatFullDateTime(context: android.content.Context, timestampMs: Long): String {
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val fmt = SimpleDateFormat(if (is24) "MMM d, yyyy · HH:mm" else "MMM d, yyyy · h:mm a", Locale.getDefault())
    return fmt.format(Date(timestampMs))
}

private fun formatReminderBadge(context: android.content.Context, timestampMs: Long): String {
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val timeFmt = SimpleDateFormat(if (is24) "HH:mm" else "h:mm a", Locale.getDefault())
    val dateFmt = SimpleDateFormat(if (is24) "MMM d, HH:mm" else "MMM d, h:mm a", Locale.getDefault())
    return if (DateUtils.isToday(timestampMs)) {
        "Reminder · Today, ${timeFmt.format(Date(timestampMs))}"
    } else {
        "Reminder · ${dateFmt.format(Date(timestampMs))}"
    }
}

private fun notificationsAllowed(context: android.content.Context): Boolean =
    ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED

internal fun openNotificationSettings(context: android.content.Context) {
    AppLockSession.beginBriefExit()
    runCatching {
        context.startActivity(
            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    }
}

@Composable
internal fun rememberNotificationsAllowed(): androidx.compose.runtime.State<Boolean> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(notificationsAllowed(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state.value = notificationsAllowed(context)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return state
}
