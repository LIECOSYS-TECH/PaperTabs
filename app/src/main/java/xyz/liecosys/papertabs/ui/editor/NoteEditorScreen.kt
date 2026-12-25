// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.Manifest
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.provider.DocumentsContract
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.reminder.ReminderPlan
import xyz.liecosys.papertabs.reminder.localTime
import xyz.liecosys.papertabs.ui.board.CurrentFolder
import xyz.liecosys.papertabs.ui.board.MoveToFolderSheet
import xyz.liecosys.papertabs.ui.board.NotePngShareHelper
import xyz.liecosys.papertabs.ui.components.CopiedTextCleaner
import xyz.liecosys.papertabs.ui.components.KeepCursorUnderSheets
import xyz.liecosys.papertabs.ui.components.LocalAlwaysPrivateKeyboard
import xyz.liecosys.papertabs.ui.components.LocalNavVisibilityScope
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.PaperMenu
import xyz.liecosys.papertabs.ui.components.PaperMenuPages
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import xyz.liecosys.papertabs.ui.components.PaperMenuTitle
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SensitiveClipboard
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.momentText
import xyz.liecosys.papertabs.ui.components.openNotificationSettings
import xyz.liecosys.papertabs.ui.components.paperButtonSurface
import xyz.liecosys.papertabs.ui.components.paperPageWidth
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.repeatText
import xyz.liecosys.papertabs.ui.components.screenInsets
import xyz.liecosys.papertabs.ui.components.untilText
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.security.FirstLockWarning
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens


@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoteEditorScreen(
    viewModel: NoteEditorViewModel,
    onNavigateBack: () -> Unit,
    onBackUp: () -> Unit,
    onDuplicated: (NoteRepository.Duplicate) -> Unit,
    onDeleted: (NoteLeft.Trashed) -> Unit,
    onClosed: (NoteClosed) -> Unit = {}
) {
    val fullState = viewModel.uiState.collectAsStateWithLifecycle()
    val uiState by remember(fullState) {
        derivedStateOf { fullState.value.copy(title = "", lines = emptyList(), pendingFocusKey = null, pendingFocusOffset = 0) }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnClosed by rememberUpdatedState(onClosed)
    LaunchedEffect(uiState.closed) { uiState.closed?.let { currentOnClosed(it) } }
    val haptics = LocalHapticFeedback.current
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
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(format().toByteArray(StandardCharsets.UTF_8))
                    } ?: error("Unable to open destination file.")
                }.isSuccess
                if (!saved) runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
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
        if (uri != null) writeExport(uri, "Exported Markdown (.md)") { viewModel.written(NoteText.Markdown) }
    }

    val exportTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) writeExport(uri, "Exported Plain Text (.txt)") { viewModel.written(NoteText.Plain) }
    }

    val guardLockedExport: (() -> Unit) -> Unit = guard@{ action ->
        if (!uiState.isLoaded) return@guard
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
            if (event == Lifecycle.Event.ON_PAUSE && linesController.isTyping) linesController.keep()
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

    var showDoneItems by remember { mutableStateOf(false) }
    PaperMenuSheet(expanded = showDoneItems, onDismissRequest = { showDoneItems = false }) {
        DoneItemsRow(stringResource(R.string.uncheck_all), PaperPalette.PrimaryInk) {
            showDoneItems = false
            viewModel.uncheckAllChecklistLines()
        }
        DoneItemsRow(stringResource(R.string.delete_done_items), PaperPalette.DeleteIconTint) {
            showDoneItems = false
            val removed = viewModel.clearCompletedChecklistLines()
            if (removed.isNotEmpty()) {
                PaperSonarController.show(
                    message = resources.getQuantityString(R.plurals.deleted_done_items, removed.size, removed.size),
                    actionLabel = resources.getString(R.string.undo),
                    onAction = { viewModel.putLinesBack(removed) }
                )
            }
        }
    }

    var showDiscardDialog by remember { mutableStateOf(false) }
    val finish: (NoteLeft?) -> Unit = { left ->
        when (left) {
            null -> Unit
            is NoteLeft.Trashed -> onDeleted(left)
            else -> onNavigateBack()
        }
    }
    val handleBack = {
        if (viewModel.wouldLoseEdits()) {
            showDiscardDialog = true
        } else {
            finish(viewModel.leave())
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

    val isStaying = LocalNavVisibilityScope.current?.transition?.targetState != EnterExitState.PostExit
    BackHandler(enabled = isStaying, onBack = handleBack)

    val toggleLock: () -> Unit = {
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
    }
    val togglePin: () -> Unit = {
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
    }
    val focus = LocalFocusManager.current
    val leaveKeyboard = {
        viewModel.forgetCursor()
        focus.clearFocus()
    }
    val density = LocalDensity.current
    val windowSize = LocalWindowInfo.current.containerSize
    val hasLockInToolbar = with(density) { windowSize.width.toDp() } >= LOCK_IN_TOOLBAR
    val ime = WindowInsets.imeAnimationTarget
    val hasHardKeyboard = LocalConfiguration.current.run {
        keyboard == Configuration.KEYBOARD_QWERTY && hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_YES
    }
    SideEffect { linesController.isKeyboardOpen = { hasHardKeyboard || ime.getBottom(density) > 0 } }
    KeepCursorUnderSheets(linesController)
    val hasAppLock by FontStyleStore.appLockEnabled.collectAsStateWithLifecycle()
    val isAppUnlocked by AppLockSession.isUnlocked.collectAsStateWithLifecycle()
    val canUse = hasNote && !uiState.requiresUnlock
    val canType = canUse && uiState.isLoaded && (isAppUnlocked || !hasAppLock)
    LaunchedEffect(canType) { if (canType) linesController.giveBack() }
    var showsColors by rememberSaveable { mutableStateOf(false) }
    var showsSharing by remember { mutableStateOf(false) }
    var showMoveSheet by remember { mutableStateOf(false) }
    val saveError = uiState.saveError
    val isLow = with(density) { windowSize.height.toDp() } < LOW_WINDOW && ime.getBottom(density) > 0
    DisposableEffect(Unit) { onDispose { PaperSonarController.rest(viewModel) } }

    Box(modifier = Modifier.fillMaxSize().background(backgroundColor)) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .paperPageWidth()
    ) {
        AnimatedVisibility(!isLow || uiState.saveNeedsUnlock || saveError != null) {
            EditorTopRow(
                onBack = {
                    leaveKeyboard()
                    handleBack()
                },
                onMore = if (!canUse) null else {
                    {
                        showsSharing = false
                        showMoreMenu = true
                    }
                }
            ) {
                when {
                    !canUse -> Unit
                    uiState.saveNeedsUnlock -> SaveWarning(stringResource(R.string.not_saved_yet)) { unlockThen { viewModel.unlockAndSave() } }
                    saveError != null -> SaveWarning(stringResource(R.string.save_failed, saveError), onUnlock = null)
                    uiState.updatedAt > 0L -> EditedLabel(
                        remember(uiState.updatedAt) { formatEditedTime(context, uiState.updatedAt) }
                    ) { showInfoDialog = true }
                }
            }
        }

        Column(modifier = Modifier.weight(1f)) {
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
                    icon = if (uiState.notFoundError) PaperIcons.MorphPage else PaperIcons.MorphLockClosed,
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
                            well = PaperPalette.NoteWell,
                            onClick = {
                                finish(viewModel.deleteNote())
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
                                onValueChange = { viewModel.updateTitle(it) },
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(linesController.titleFocus)
                                    .onFocusChanged { linesController.isTitleFocused = it.isFocused }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }
            },
            footer = {
                Column {
                    Spacer(modifier = Modifier.height(2.dp))

                    val hasCheckedItems by remember(fullState) {
                        derivedStateOf { fullState.value.lines.any { it.isChecklist && it.isChecked } }
                    }
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.add_line),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = PaperPalette.MutedOliveTaupe
                            ),
                            modifier = Modifier
                                .paperPress(pressScale = 0.93f) { viewModel.appendLineAtEnd() }
                                .clip(CircleShape)
                                .paperButtonSurface(well = PaperPalette.NoteWell)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )

                        if (hasCheckedItems) {
                            Text(
                                text = stringResource(R.string.done_items),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.MutedOliveTaupe
                                ),
                                modifier = Modifier
                                    .paperPress(pressScale = 0.93f) { showDoneItems = true }
                                    .clip(CircleShape)
                                    .paperButtonSurface(well = PaperPalette.NoteWell)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    val reminderAt = uiState.reminderAt
                    if (reminderAt != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        val now = System.currentTimeMillis()
                        val snoozeUntil = uiState.snoozeUntil?.takeIf { it > now }
                        val isOverdue = snoozeUntil == null && reminderAt <= now
                        val reminderLabel = if (snoozeUntil != null) {
                            stringResource(R.string.snoozed_until, untilText(context, snoozeUntil))
                        } else {
                            listOfNotNull(
                                stringResource(
                                    if (isOverdue) R.string.reminder_since else R.string.reminder_at,
                                    momentText(context, reminderAt)
                                ),
                                repeatText(context, uiState.reminderRepeat, uiState.reminderFirst ?: localTime(reminderAt, ZoneId.systemDefault()))
                            ).joinToString(" · ")
                        }
                        val reminderInk = if (isOverdue) PaperPalette.DeleteIconTint else PaperPalette.ChecklistActiveTint
                        Row(
                            modifier = Modifier
                                .paperPress(pressScale = 0.95f) { openReminderPicker() }
                                .clip(RoundedCornerShape(PaperTokens.CornerSmall))
                                .background(if (isOverdue) PaperPalette.DeleteIconBg else PaperPalette.ChecklistActiveBg)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = PaperIcons.Bell,
                                contentDescription = null,
                                tint = reminderInk,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = reminderLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = reminderInk
                                )
                            )
                        }
                    }

                    val destructAt = uiState.destructAt
                    if (destructAt != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .paperPress(pressScale = 0.95f) { showDestructDialog = true }
                                .clip(RoundedCornerShape(PaperTokens.CornerSmall))
                                .background(PaperPalette.DeleteIconBg)
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            MorphIcon(
                                icon = PaperIcons.MorphFuse,
                                contentDescription = null,
                                tint = PaperPalette.DeleteIconTint,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.self_destructs, momentText(context, destructAt)),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.DeleteIconTint
                                )
                            )
                        }
                    }
                }
            }
        )
        }
        }
        }

        if (canUse) {
            val focusedType by remember(fullState) {
                derivedStateOf { fullState.value.lines.firstOrNull { it.clientKey == linesController.focusedKey }?.lineType }
            }
            EditorToolbar(
                state = uiState,
                lineType = focusedType,
                showsColors = showsColors,
                showsLock = hasLockInToolbar,
                actions = ToolbarActions(
                    undo = linesController::undo,
                    redo = linesController::redo,
                    changeLineType = linesController::cycleFocusedType,
                    showColors = { showsColors = !showsColors },
                    chooseColor = viewModel::selectColor,
                    openReminder = openReminderPicker,
                    togglePin = togglePin,
                    toggleLock = toggleLock
                ),
                onHeight = { PaperSonarController.liftAbove(it + 8.dp, viewModel) }
            )
        }
    }
    PaperMenu(
        isOpen = showMoreMenu && canUse,
        title = stringResource(R.string.more_options),
        onClose = { showMoreMenu = false },
        modifier = Modifier
            .align(Alignment.TopEnd)
            .windowInsetsPadding(screenInsets().union(WindowInsets.ime))
            .padding(top = 48.dp),
        onBack = { showsSharing = false }.takeIf { showsSharing }
    ) {
        val choose: (() -> Unit) -> () -> Unit = { action ->
            {
                showMoreMenu = false
                action()
            }
        }
        PaperMenuPages(showsSharing) { isSharing ->
            if (isSharing) {
                PaperMenuTitle(stringResource(R.string.share_or_export)) { showsSharing = false }
                ShareMenuRows(
                    onText = choose {
                        guardLockedExport {
                            val text = viewModel.written(NoteText.Message)
                            if (text.isNotEmpty()) {
                                runCatching { NotePngShareHelper.shareText(context, text, viewModel.suggestedExportBaseName()) }
                                    .onFailure { didNotWork(R.string.share_failed) }
                            }
                        }
                    },
                    onPicture = choose {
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
                    },
                    onMarkdown = choose {
                        guardLockedExport {
                            AppLockSession.beginBriefExit()
                            exportMarkdownLauncher.launch("${viewModel.suggestedExportBaseName()}.md")
                        }
                    },
                    onPlainText = choose {
                        guardLockedExport {
                            AppLockSession.beginBriefExit()
                            exportTextLauncher.launch("${viewModel.suggestedExportBaseName()}.txt")
                        }
                    }
                )
            } else {
                EditorMenuRows(
                    state = uiState,
                    showsLock = !hasLockInToolbar,
                    actions = EditorMenuActions(
                        toggleLock = choose(toggleLock),
                        move = choose { showMoveSheet = true },
                        share = { showsSharing = true },
                        destruct = choose { showDestructDialog = true },
                        duplicate = choose { viewModel.duplicateNote(onDuplicated) { didNotWork(R.string.duplicate_failed) } },
                        info = choose { showInfoDialog = true },
                        delete = choose {
                            if (FontStyleStore.hapticsEnabled.value) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            leaveKeyboard()
                            finish(viewModel.deleteNote())
                        }
                    )
                )
            }
        }
    }
    }

    if (showMoveSheet) {
        val folders by viewModel.folders.collectAsStateWithLifecycle(emptyList())
        val before = uiState.folderId
        val say: (Boolean, String) -> Unit = { worked, name ->
            if (worked) {
                PaperSonarController.show(
                    message = resources.getQuantityString(R.plurals.moved_notes, 1, 1, name),
                    morphIcon = PaperIcons.MorphFolder,
                    actionLabel = resources.getString(R.string.undo),
                    onAction = { viewModel.moveToFolder(before) }
                )
            } else {
                didNotWork(R.string.move_failed)
            }
        }
        MoveToFolderSheet(
            folders = folders,
            current = CurrentFolder(before),
            onMove = { folderId, name ->
                showMoveSheet = false
                if (folderId != before) viewModel.moveToFolder(folderId) { say(it, name) }
            },
            onMoveToNew = { name ->
                showMoveSheet = false
                viewModel.moveToNewFolder(name) { say(it, name) }
            },
            onDismiss = { showMoveSheet = false }
        )
    }

    if (showDiscardDialog) {
        PaperAlertDialog(
            shape = RoundedCornerShape(PaperTokens.CornerLarge),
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
            shape = RoundedCornerShape(PaperTokens.CornerLarge),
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
        val at = uiState.reminderAt
        ReminderDialog(
            current = at?.let { ReminderPlan(it, uiState.reminderFirst ?: localTime(it, ZoneId.systemDefault()), uiState.reminderRepeat) },
            snoozeUntil = uiState.snoozeUntil?.takeIf { it > System.currentTimeMillis() },
            onSet = { plan ->
                showReminderDialog = false
                viewModel.setReminder(plan) { worked ->
                    if (worked) sayReminderSet(context, plan) else didNotWork(R.string.reminder_failed)
                }
            },
            onClear = {
                showReminderDialog = false
                viewModel.setReminder(null) { worked ->
                    if (worked) {
                        PaperSonarController.show(
                            message = resources.getString(R.string.reminder_cleared),
                            tone = SonarTone.NEUTRAL,
                            icon = PaperIcons.Bell
                        )
                    } else {
                        didNotWork(R.string.reminder_failed)
                    }
                }
            },
            onCancelSnooze = {
                viewModel.cancelSnooze { worked -> if (!worked) didNotWork(R.string.reminder_failed) }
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
                            morphIcon = PaperIcons.MorphFuse,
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
                            morphIcon = PaperIcons.MorphFuse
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
            PaperButton(onClick = onUnlock, well = PaperPalette.NoteWell) { Text(stringResource(R.string.tap_to_unlock)) }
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

private fun sayReminderSet(context: android.content.Context, plan: ReminderPlan) {
    val isBlocked = !ReminderNotices.canShow(context, ReminderNotices.REMINDERS)
    val set = context.getString(R.string.reminder_set, momentText(context, plan.at))
    PaperSonarController.show(
        message = when {
            isBlocked -> context.getString(R.string.reminder_set_blocked)
            else -> listOfNotNull(set, repeatText(context, plan.repeat, plan.first)).joinToString(" · ")
        },
        tone = if (isBlocked) SonarTone.WARNING else SonarTone.SUCCESS,
        icon = PaperIcons.Bell,
        actionLabel = context.getString(R.string.turn_on).takeIf { isBlocked },
        onAction = { openNotificationSettings(context, ReminderNotices.REMINDERS) }.takeIf { isBlocked }
    )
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
        shape = RoundedCornerShape(PaperTokens.CornerLarge),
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
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
            ),
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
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

private fun formatFullDateTime(context: android.content.Context, timestampMs: Long): String {
    val is24 = android.text.format.DateFormat.is24HourFormat(context)
    val fmt = SimpleDateFormat(if (is24) "MMM d, yyyy · HH:mm" else "MMM d, yyyy · h:mm a", Locale.getDefault())
    return fmt.format(Date(timestampMs))
}

@Composable
private fun DoneItemsRow(label: String, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .paperPress(pressScale = 0.97f, onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, color = color))
    }
}
