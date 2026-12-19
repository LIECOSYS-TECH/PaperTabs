// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperDatePickerDialog
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import xyz.liecosys.papertabs.ui.components.PaperButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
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
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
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
import java.util.TimeZone
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import androidx.compose.ui.semantics.Role
import xyz.liecosys.papertabs.ui.components.paperSelected
import androidx.compose.animation.animateContentSize

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoteEditorScreen(
    viewModel: NoteEditorViewModel,
    onNavigateBack: () -> Unit,
    onDuplicated: (Long) -> Unit,
    onDeleted: (NoteWithLines?) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val currentLines by rememberUpdatedState(uiState.lines)
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val view = LocalView.current
    val context = LocalContext.current
    val editorScrollState = rememberScrollState()
    var didAutoFocusNewNote by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(uiState.isLoaded) {
        if (!didAutoFocusNewNote && uiState.isLoaded &&
            uiState.title.isEmpty() &&
            uiState.lines.size == 1 &&
            uiState.lines[0].text.isEmpty()
        ) {
            didAutoFocusNewNote = true
            viewModel.focusFirstLine()
        }
    }
    val lineSpacingPx = with(LocalDensity.current) { 8.dp.toPx() }

    val backgroundColor by animateColorAsState(
        targetValue = PaperPalette.colorFromHex(uiState.colorHex),
        animationSpec = tween(durationMillis = 220),
        label = "noteBackgroundColor"
    )

    val focusRequesters = remember { mutableMapOf<Long, FocusRequester>() }
    val bringIntoViewRequesters = remember { mutableMapOf<Long, BringIntoViewRequester>() }
    val textFieldValues = remember { mutableStateMapOf<Long, TextFieldValue>() }
    val rowHeights = remember { mutableStateMapOf<Long, Int>() }
    var draggingLineKey by remember { mutableStateOf<Long?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showDestructDialog by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showLockedExportWarning by remember { mutableStateOf(false) }
    var pendingExportAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        showReminderDialog = true
    }

    val openReminderPicker = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            AppLockSession.suppressNextBackgroundLock = true
notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            showReminderDialog = true
        }
    }

    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.formatAsMarkdown().toByteArray(StandardCharsets.UTF_8))
                }
            }.onSuccess {
                PaperSonarController.show(
                    message = "Exported Markdown (.md)",
                    tone = SonarTone.SUCCESS,
                    icon = PaperIcons.ExportFile
                )
            }.onFailure {
                PaperSonarController.show(
                    message = "Failed to export file",
                    tone = SonarTone.DESTRUCTIVE,
                    icon = PaperIcons.ExportFile
                )
            }
        }
    }

    val exportTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.formatAsPlainText().toByteArray(StandardCharsets.UTF_8))
                }
            }.onSuccess {
                PaperSonarController.show(
                    message = "Exported Plain Text (.txt)",
                    tone = SonarTone.SUCCESS,
                    icon = PaperIcons.ExportFile
                )
            }.onFailure {
                PaperSonarController.show(
                    message = "Failed to export file",
                    tone = SonarTone.DESTRUCTIVE,
                    icon = PaperIcons.ExportFile
                )
            }
        }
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
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.flushSave()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(uiState.pendingFocusKey, uiState.pendingFocusAtEnd, uiState.lines) {
        val key = uiState.pendingFocusKey ?: return@LaunchedEffect
        val requester = focusRequesters[key]
        val bringRequester = bringIntoViewRequesters[key]
        if (requester != null) {
            val targetLine = uiState.lines.firstOrNull { it.clientKey == key }
            if (targetLine != null) {
                val cursorPos = if (uiState.pendingFocusAtEnd) targetLine.text.length else 0
                textFieldValues[key] = TextFieldValue(
                    text = targetLine.text,
                    selection = TextRange(cursorPos)
                )
            }
            runCatching { requester.requestFocus() }
            runCatching { bringRequester?.bringIntoView() }
            viewModel.clearPendingFocus()
        }
    }

    val handleBack = {
        viewModel.flushOrDiscardEmpty()
        onNavigateBack()
    }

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

            Row(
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
                                        onSuccess = {
                                            viewModel.setLocked(false)
                                            PaperSonarController.show(
                                                message = "Note unlocked",
                                                tone = SonarTone.NEUTRAL,
                                                morphIcon = PaperIcons.MorphLockOpen
                                            )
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
                                    BiometricHelper.authenticate(
                                        activity = activity,
                                        title = "Lock Note",
                                        subtitle = "Verify biometrics or device PIN to lock this note",
                                        onSuccess = {
                                            viewModel.setLocked(true)
                                            PaperSonarController.show(
                                                message = "Note locked",
                                                tone = SonarTone.SUCCESS,
                                                morphIcon = PaperIcons.MorphLockClosed
                                            )
                                        }
                                    )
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
                            val nowPinned = viewModel.togglePin()
                            PaperSonarController.show(
                                message = if (nowPinned) "Note pinned" else "Note unpinned",
                                tone = if (nowPinned) SonarTone.SUCCESS else SonarTone.NEUTRAL,
                                morphIcon = if (nowPinned) PaperIcons.MorphPinOn else PaperIcons.MorphPinOff
                            )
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
                                        AppLockSession.suppressNextBackgroundLock = true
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
                                            title = uiState.title,
                                            colorHex = uiState.colorHex,
                                            isPinned = uiState.isPinned,
                                            isLocked = uiState.isLocked
                                        ),
                                        lines = uiState.lines.mapIndexed { idx, l ->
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
                                    AppLockSession.suppressNextBackgroundLock = true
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
                                    AppLockSession.suppressNextBackgroundLock = true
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
                                Icon(PaperIcons.Bell, contentDescription = null, modifier = Modifier.size(18.dp))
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
                                viewModel.duplicateNote(onDuplicated)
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
                            viewModel.deleteNote(onDeleted)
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

        if (uiState.decryptionError || uiState.notFoundError) {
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
            }
        } else {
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(editorScrollState)
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(6.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            ) {
                if (uiState.title.isEmpty()) {
                    Text(
                        text = stringResource(R.string.title_placeholder),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 22.sp,
                            color = PaperPalette.TitlePlaceholderInk
                        )
                    )
                }
                BasicTextField(
                    value = uiState.title,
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

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                var numberCounter = 0
                uiState.lines.forEachIndexed { index, line ->
                    if (line.lineType == NoteLineEntity.TYPE_NUMBER) {
                        numberCounter += 1
                    } else {
                        numberCounter = 0
                    }
                    val currentLineNumber = numberCounter
                    key(line.clientKey) {

                    val requester = remember(line.clientKey) {
                        focusRequesters.getOrPut(line.clientKey) { FocusRequester() }
                    }
                    val bringRequester = remember(line.clientKey) {
                        bringIntoViewRequesters.getOrPut(line.clientKey) { BringIntoViewRequester() }
                    }
                    val currentTfv = textFieldValues[line.clientKey]
                    val displayTfv = if (currentTfv != null && currentTfv.text == line.text) {
                        currentTfv
                    } else {
                        TextFieldValue(
                            text = line.text,
                            selection = TextRange(line.text.length)
                        ).also { textFieldValues[line.clientKey] = it }
                    }

                    val isDragging = draggingLineKey == line.clientKey
                    val lineScale by animateFloatAsState(
                        targetValue = if (isDragging) 1.015f else 1f,
                        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        label = "lineScale"
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewRequester(bringRequester)
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                scaleX = lineScale
                                scaleY = lineScale
                                if (isDragging) {
                                    translationY = dragOffsetY
                                }
                            }
                            .onGloballyPositioned { coords ->
                                rowHeights[line.clientKey] = coords.size.height
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {

                        Box(
                            modifier = Modifier
                                .size(width = 28.dp, height = 38.dp)
                                .pointerInput(line.clientKey) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            viewModel.beginLineDrag()
                                            draggingLineKey = line.clientKey
                                            dragOffsetY = 0f
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount
                                            val linesSnapshot = currentLines
                                            val currentIndex = linesSnapshot.indexOfFirst {
                                                it.clientKey == line.clientKey
                                            }
                                            if (currentIndex == -1) return@detectVerticalDragGestures
                                            val approxRowHeight =
                                                (rowHeights[line.clientKey] ?: 110).toFloat()
                                            val stepPx = approxRowHeight + lineSpacingPx
                                            val threshold = stepPx * 0.52f

                                            if (dragOffsetY > threshold && currentIndex < linesSnapshot.lastIndex) {
                                                if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                viewModel.moveLineDuringDrag(currentIndex, currentIndex + 1)
                                                dragOffsetY -= stepPx
                                            } else if (dragOffsetY < -threshold && currentIndex > 0) {
                                                if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                viewModel.moveLineDuringDrag(currentIndex, currentIndex - 1)
                                                dragOffsetY += stepPx
                                            }
                                        },
                                        onDragEnd = {
                                            viewModel.endLineDrag(cancelled = false)
                                            draggingLineKey = null
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            viewModel.endLineDrag(cancelled = true)
                                            draggingLineKey = null
                                            dragOffsetY = 0f
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = PaperIcons.DragEquals,
                                contentDescription = "Reorder line",
                                tint = if (isDragging) PaperPalette.PrimaryInk else PaperPalette.MutedOliveTaupe,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(PaperPalette.LineBoxFill)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            when (line.lineType) {
                                NoteLineEntity.TYPE_CHECKBOX -> {
                                    PaperCheckbox(
                                        checked = line.isChecked,
                                        onCheckedChange = {
                                            if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            viewModel.toggleLineChecked(line.clientKey)
                                        },
                                        boxSize = 18.dp
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                NoteLineEntity.TYPE_BULLET -> {
                                    Text(
                                        text = "•",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PaperPalette.PrimaryInk
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                }
                                NoteLineEntity.TYPE_NUMBER -> {
                                    Text(
                                        text = "$currentLineNumber.",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = PaperPalette.MutedOliveTaupe
                                        )
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                            }

                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (line.text.isEmpty() && index == 0 && uiState.lines.size == 1) {
                                    Text(
                                        text = "Write a note...",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 15.sp,
                                            color = PaperPalette.TitlePlaceholderInk
                                        )
                                    )
                                }
                                BasicTextField(
                                    value = displayTfv,
                                    onValueChange = { updatedTfv ->
                                        if (line.lineType != NoteLineEntity.TYPE_TEXT && updatedTfv.text.contains('\n')) {
                                            if (uiState.pendingFocusKey != null) {
                                                textFieldValues[line.clientKey] = TextFieldValue(
                                                    text = line.text,
                                                    selection = TextRange(line.text.length)
                                                )
                                                return@BasicTextField
                                            }
                                            val firstSeg = updatedTfv.text.substringBefore('\n')
                                            textFieldValues[line.clientKey] = TextFieldValue(
                                                text = firstSeg,
                                                selection = TextRange(firstSeg.length)
                                            )
                                            viewModel.handleListLineInput(line.clientKey, updatedTfv.text)
                                        } else {
                                            textFieldValues[line.clientKey] = updatedTfv
                                            if (updatedTfv.text != line.text) {
                                                viewModel.updateLineText(line.clientKey, updatedTfv.text)
                                            }
                                        }
                                    },
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.Sentences
                                    ),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 15.sp,
                                        color = if (line.isChecklist && line.isChecked) {
                                            PaperPalette.CheckedTextInk
                                        } else {
                                            PaperPalette.PrimaryInk
                                        },
                                        textDecoration = if (line.isChecklist && line.isChecked) {
                                            TextDecoration.LineThrough
                                        } else {
                                            TextDecoration.None
                                        }
                                    ),
                                    cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(requester)
                                        .onPreviewKeyEvent { keyEvent ->
                                            if (keyEvent.type == KeyEventType.KeyDown &&
                                                keyEvent.key == Key.Enter &&
                                                line.lineType != NoteLineEntity.TYPE_TEXT
                                            ) {
                                                if (uiState.pendingFocusKey == null) {
                                                    val cur = textFieldValues[line.clientKey] ?: displayTfv
                                                    val pos = cur.selection.start.coerceIn(0, cur.text.length)
                                                    val combined = cur.text.substring(0, pos) + "\n" + cur.text.substring(pos)
                                                    val firstSeg = combined.substringBefore('\n')
                                                    textFieldValues[line.clientKey] = TextFieldValue(
                                                        text = firstSeg,
                                                        selection = TextRange(firstSeg.length)
                                                    )
                                                    viewModel.handleListLineInput(line.clientKey, combined)
                                                }
                                                true
                                            } else if (keyEvent.type == KeyEventType.KeyDown &&
                                                keyEvent.key == Key.Backspace &&
                                                line.text.isEmpty() &&
                                                uiState.lines.size > 1
                                            ) {
                                                viewModel.removeEmptyLineOnBackspace(line.clientKey)
                                                true
                                            } else {
                                                false
                                            }
                                        }
                                )
                            }

                            Spacer(modifier = Modifier.width(6.dp))

                            val isStyledLine = line.lineType != NoteLineEntity.TYPE_TEXT
                            val modeBg by animateColorAsState(
                                targetValue = if (isStyledLine) {
                                    PaperPalette.ChecklistActiveBg
                                } else {
                                    Color.Transparent
                                },
                                animationSpec = tween(durationMillis = 180),
                                label = "lineTypeToggleBg"
                            )
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(modeBg)
                                    .paperPress(pressScale = 0.86f) {
                                        viewModel.cycleLineType(line.clientKey)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                val lineMorphIcon = when (line.lineType) {
                                    NoteLineEntity.TYPE_CHECKBOX -> PaperIcons.MorphChecklistOn
                                    NoteLineEntity.TYPE_BULLET -> PaperIcons.MorphBulletList
                                    NoteLineEntity.TYPE_NUMBER -> PaperIcons.MorphNumberList
                                    else -> PaperIcons.MorphChecklistOff
                                }
                                MorphIcon(
                                    icon = lineMorphIcon,
                                    contentDescription = "Cycle line type",
                                    tint = if (isStyledLine) {
                                        PaperPalette.ChecklistActiveTint
                                    } else {
                                        PaperPalette.MutedOliveTaupe
                                    },
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val hasCheckedItems = remember(uiState.lines) {
                uiState.lines.any { it.isChecklist && it.isChecked }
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

            Spacer(modifier = Modifier.height(140.dp))
        }
        }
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
                viewModel.setReminder(timestampMs, repeat)
                showReminderDialog = false
                PaperSonarController.show(
                    message = "Reminder set",
                    tone = SonarTone.SUCCESS,
                    icon = PaperIcons.Bell
                )
            },
            onClearReminder = {
                viewModel.setReminder(null, null)
                showReminderDialog = false
                PaperSonarController.show(
                    message = "Reminder cleared",
                    tone = SonarTone.NEUTRAL,
                    icon = PaperIcons.Bell
                )
            },
            onDismiss = { showReminderDialog = false }
        )
    }

    if (showDestructDialog) {
        SelfDestructDialog(
            currentDestructAt = uiState.destructAt,
            currentNotifyMinutes = uiState.destructNotifyMinutes,
            onSelectDestruct = { destructAtMs, notifyMins ->
                viewModel.setDestruct(destructAtMs, notifyMins)
                showDestructDialog = false
                PaperSonarController.show(
                    message = "Self-destruct armed",
                    tone = SonarTone.WARNING,
                    icon = PaperIcons.Bell
                )
            },
            onClearDestruct = {
                viewModel.setDestruct(null, null)
                showDestructDialog = false
                PaperSonarController.show(
                    message = "Self-destruct disabled",
                    tone = SonarTone.NEUTRAL,
                    icon = PaperIcons.Bell
                )
            },
            onDismiss = { showDestructDialog = false }
        )
    }

    if (showInfoDialog) {
        val wordCount = remember(uiState.title, uiState.lines) {
            countWords(uiState.title, uiState.lines)
        }
        val charCount = remember(uiState.title, uiState.lines) {
            countCharacters(uiState.title, uiState.lines)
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
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var pickedUtcDateMillis by remember { mutableStateOf<Long?>(null) }
    var selectedRepeat by remember { mutableStateOf(currentRepeat) }
    var timeError by remember { mutableStateOf<String?>(null) }
    val notificationsGranted by rememberNotificationsAllowed()
    val exactAlarmsAllowed by rememberExactAlarmsAllowed()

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
                } else if (!exactAlarmsAllowed) {
                    Text(
                        text = "Exact alarms are off, so reminders may arrive late.",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            color = PaperPalette.MutedOliveTaupe
                        )
                    )
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        PaperButton(onClick = {
                                AppLockSession.suppressNextBackgroundLock = true
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                            android.net.Uri.parse("package:${context.packageName}")
                                        )
                                    )
                                }
                            }
                        ) {
                            Text("Allow exact alarms")
                        }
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
                    onClick = { showDatePicker = true }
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

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = currentReminderAt ?: System.currentTimeMillis()
        )
        PaperDatePickerDialog(
            shape = RoundedCornerShape(24.dp),
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                PaperButton(primary = true,
                    onClick = {
                        pickedUtcDateMillis = datePickerState.selectedDateMillis ?: System.currentTimeMillis()
                        showDatePicker = false
                        showTimePicker = true
                    }
                ) {
                    Text("Next")
                }
            },
            dismissButton = {
                PaperButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val initCal = remember(currentReminderAt) {
            Calendar.getInstance().apply {
                if (currentReminderAt != null && currentReminderAt > System.currentTimeMillis()) {
                    timeInMillis = currentReminderAt
                } else {
                    add(Calendar.HOUR_OF_DAY, 1)
                    set(Calendar.MINUTE, 0)
                }
            }
        }
        val timePickerState = rememberTimePickerState(
            initialHour = initCal.get(Calendar.HOUR_OF_DAY),
            initialMinute = initCal.get(Calendar.MINUTE)
        )
        PaperAlertDialog(
            shape = RoundedCornerShape(24.dp),
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = {
                timeError = null
                showTimePicker = false
            },
            title = { Text("Pick time") },
            text = {
                Column(
                modifier = Modifier.animateContentSize(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMediumLow)
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                    TimePicker(state = timePickerState)
                    timeError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 12.sp,
                                color = PaperPalette.DeleteIconTint
                            )
                        )
                    }
                }
            },
            confirmButton = {
                PaperButton(primary = true,
                    onClick = {
                        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                            timeInMillis = pickedUtcDateMillis ?: System.currentTimeMillis()
                        }
                        val localCal = Calendar.getInstance().apply {
                            set(Calendar.YEAR, utcCal.get(Calendar.YEAR))
                            set(Calendar.MONTH, utcCal.get(Calendar.MONTH))
                            set(Calendar.DAY_OF_MONTH, utcCal.get(Calendar.DAY_OF_MONTH))
                            set(Calendar.HOUR_OF_DAY, timePickerState.hour)
                            set(Calendar.MINUTE, timePickerState.minute)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }
                        if (localCal.timeInMillis <= System.currentTimeMillis()) {
                            timeError = "Pick a time in the future."
                        } else {
                            timeError = null
                            showTimePicker = false
                            onSelectReminder(localCal.timeInMillis, selectedRepeat)
                        }
                    }
                ) {
                    Text("Set reminder")
                }
            },
            dismissButton = {
                PaperButton(onClick = {
                        timeError = null
                        showTimePicker = false
                    }
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun SelfDestructDialog(
    currentDestructAt: Long?,
    currentNotifyMinutes: Int?,
    onSelectDestruct: (Long, Int?) -> Unit,
    onClearDestruct: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var notifyMinutes by remember { mutableIntStateOf(currentNotifyMinutes ?: 15) }
    val warnOptions = listOf(
        0 to "None",
        5 to "5m",
        15 to "15m",
        60 to "1h",
        1440 to "1d"
    )

    PaperAlertDialog(
        shape = RoundedCornerShape(24.dp),
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Self-destruct timer",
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
                Text(
                    text = "The note will be permanently deleted when the timer ends and cannot be recovered.",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 12.sp,
                        color = PaperPalette.DeleteIconTint
                    )
                )
                val destructNotificationsAllowed by rememberNotificationsAllowed()
                if (!destructNotificationsAllowed) {
                    Text(
                        text = "Notifications are off, so you will not get a warning before this note is deleted.",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 12.sp,
                            color = PaperPalette.DeleteIconTint
                        )
                    )
                    PaperButton(onClick = { openNotificationSettings(context) }) {
                        Text("Notification settings")
                    }
                }
                if (currentDestructAt != null) {
                    Text(
                        text = "Deletes at ${formatFullDateTime(context, currentDestructAt)}",
                        style = MaterialTheme.typography.bodySmall.copy(
                            color = PaperPalette.DeleteIconTint,
                            fontWeight = FontWeight.Medium
                        )
                    )
                }

                Text(
                    text = "Warn before deletion:",
                    style = MaterialTheme.typography.labelSmall.copy(color = PaperPalette.MutedOliveTaupe)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    warnOptions.forEach { (mins, label) ->
                        val active = notifyMinutes == mins
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(50))
                                .background(
                                    if (active) PaperPalette.ChecklistActiveBg else PaperPalette.LineBoxFill
                                )
                                .paperSelected(active)
                                .paperPress(pressScale = 0.94f, role = Role.RadioButton) { notifyMinutes = mins }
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

                val chosenWarn = notifyMinutes.takeIf { it > 0 }
                ReminderPresetRow("In 15 minutes") {
                    onSelectDestruct(System.currentTimeMillis() + 15 * 60_000L, chosenWarn)
                }
                ReminderPresetRow("In 1 hour") {
                    onSelectDestruct(System.currentTimeMillis() + 60 * 60_000L, chosenWarn)
                }
                ReminderPresetRow("In 24 hours") {
                    onSelectDestruct(System.currentTimeMillis() + 24 * 60 * 60_000L, chosenWarn)
                }
                ReminderPresetRow("In 7 days") {
                    onSelectDestruct(System.currentTimeMillis() + 7 * 24 * 60 * 60_000L, chosenWarn)
                }
            }
        },
        confirmButton = {
            if (currentDestructAt != null) {
                PaperButton(primary = true, onClick = onClearDestruct) {
                    Text("Disable timer", color = PaperPalette.DeleteIconTint)
                }
            }
        },
        dismissButton = {
            PaperButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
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
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }

private fun openNotificationSettings(context: android.content.Context) {
    AppLockSession.suppressNextBackgroundLock = true
    runCatching {
        context.startActivity(
            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
        )
    }
}

@Composable
private fun rememberNotificationsAllowed(): androidx.compose.runtime.State<Boolean> {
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

@Composable
private fun rememberExactAlarmsAllowed(): androidx.compose.runtime.State<Boolean> {
    val context = LocalContext.current
    val state = remember { mutableStateOf(NoteReminderScheduler.canScheduleExactAlarms(context)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                state.value = NoteReminderScheduler.canScheduleExactAlarms(context)
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return state
}
