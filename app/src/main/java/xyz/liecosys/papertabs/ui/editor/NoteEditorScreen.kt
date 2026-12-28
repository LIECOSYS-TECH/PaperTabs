// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import xyz.liecosys.papertabs.data.isEmptyDocument
import xyz.liecosys.papertabs.data.sketch.DrawingTooBig
import xyz.liecosys.papertabs.ui.components.TopPillRoom
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.add
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.scaleOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContent
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.ui.voice.VoiceStart
import xyz.liecosys.papertabs.ui.voice.rememberMicrophone
import xyz.liecosys.papertabs.ui.voice.RecorderBar
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.ui.security.ignoreCoveredTouches
import xyz.liecosys.papertabs.ui.sketch.SketchScreen
import xyz.liecosys.papertabs.ui.pictures.ShareDrawing
import xyz.liecosys.papertabs.data.sketch.SketchFormat
import xyz.liecosys.papertabs.data.sketch.NewerDrawing
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.ui.sketch.drawingProblem
import androidx.activity.result.PickVisualMediaRequest
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import xyz.liecosys.papertabs.ui.board.writeNoteWithPictures
import xyz.liecosys.papertabs.ui.pictures.PictureChoice
import androidx.compose.runtime.key
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.ui.pictures.AddPicture
import xyz.liecosys.papertabs.ui.pictures.PictureViewer
import xyz.liecosys.papertabs.ui.pictures.ViewedPicture
import xyz.liecosys.papertabs.ui.pictures.imagesIn
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import java.time.LocalDateTime
import xyz.liecosys.papertabs.ui.components.NewUnderTheFinger
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import xyz.liecosys.papertabs.ui.components.PaperSheetRegistry
import xyz.liecosys.papertabs.ui.components.rememberPagePhoto
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import xyz.liecosys.papertabs.ui.components.LocalPageOpening
import xyz.liecosys.papertabs.ui.theme.fadingColor
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.components.sharedSource
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.brandTyping
import xyz.liecosys.papertabs.ui.components.daysUntil
import xyz.liecosys.papertabs.ui.components.rememberNow
import xyz.liecosys.papertabs.ui.components.dateText
import xyz.liecosys.papertabs.ui.components.timeText
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.contentDescription
import xyz.liecosys.papertabs.ui.components.SpokenField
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
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import xyz.liecosys.papertabs.ui.components.LineDirection
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.EnterExitState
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
import androidx.compose.material3.MaterialTheme
import xyz.liecosys.papertabs.ui.components.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import android.content.ClipData
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import xyz.liecosys.papertabs.reminder.OpenNote
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.nio.charset.StandardCharsets
import java.time.ZoneId
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.NoteRepository
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.reminder.ReminderPlan
import xyz.liecosys.papertabs.reminder.localTime
import xyz.liecosys.papertabs.ui.board.CurrentFolder
import xyz.liecosys.papertabs.ui.board.MoveToFolderSheet
import xyz.liecosys.papertabs.ui.board.movedMessage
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
import xyz.liecosys.papertabs.ui.theme.written


private const val CURSOR_AT = 0.6f

@OptIn(ExperimentalLayoutApi::class)
private fun <T> FindMotion() = tween<T>(durationMillis = 360, easing = FastOutSlowInEasing)

@Composable
private fun FindSlide(visible: Boolean, enter: EnterTransition, exit: ExitTransition, modifier: Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible, modifier = modifier, enter = enter, exit = exit) { content() }
}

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
    val photo = rememberPagePhoto()
    val picture = remember(photo) { PagePicture(photo) }
    val burn = LocalPageBurn.current
    val softKeyboard = LocalSoftwareKeyboardController.current
    val typing = LocalFocusManager.current
    LaunchedEffect(uiState.destructAt, uiState.isLocked) {
        if (uiState.closed == null) picture.prepare(uiState.destructAt, uiState.isLocked)
    }
    LaunchedEffect(uiState.closed) {
        val reason = uiState.closed ?: return@LaunchedEffect
        if (reason == NoteClosed.SelfDestructed && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            PaperSheetRegistry.closeForLock()
            typing.clearFocus(force = true)
            softKeyboard?.hide()
            burn?.start(PaperPalette.colorFromHex(uiState.colorHex), picture.take(), uiState.isLocked)
        }
        currentOnClosed(reason)
    }
    val feel = rememberFeel()
    val context = LocalContext.current
    val linesController = rememberEditorLinesController(viewModel)
    var didAutoFocusNewNote by rememberSaveable { mutableStateOf(false) }
    val opening = LocalPageOpening.current
    LaunchedEffect(uiState.isLoaded) {
        val loaded = fullState.value
        if (!didAutoFocusNewNote && loaded.isLoaded &&
            loaded.title.isEmpty() &&
            loaded.lines.size == 1 &&
            loaded.lines[0].text.isEmpty() && !loaded.lines[0].isPicture
        ) {
            if (opening != null) snapshotFlow { opening.value }.first { it >= CURSOR_AT }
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
    val backgroundColor by fadingColor(
        targetValue = PaperPalette.colorFromHex(uiState.colorHex),
        animationSpec = PaperMotion.fade(),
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

    val warningPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun canNotify() = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    val openReminderPicker = {
        if (!canNotify()) {
            leaveAppOnce {
                AppLockSession.beginBriefExit()
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            showReminderDialog = true
        }
    }

    val resources = LocalResources.current
    val writeExport: (android.net.Uri, String, () -> String) -> Unit = { uri, doneMessage, format ->
        AppLockSession.whenUnlocked {
            viewModel.whenReadable { readable ->
                val isNewFile = isEmptyDocument(context, uri)
                val saved = readable && runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(format().toByteArray(StandardCharsets.UTF_8))
                    } ?: error("no stream")
                }.isSuccess
                if (!saved && isNewFile) runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                PaperSonarController.show(
                    message = if (saved) doneMessage else resources.getString(R.string.export_failed),
                    tone = if (saved) SonarTone.SUCCESS else SonarTone.DESTRUCTIVE,
                    icon = PaperIcons.ExportFile
                )
            }
        }
    }

    val exportMarkdownLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null) writeExport(uri, resources.getString(R.string.saved_markdown)) { viewModel.written(NoteText.Markdown) }
    }

    val exportTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) writeExport(uri, resources.getString(R.string.saved_plain)) { viewModel.written(NoteText.Plain) }
    }

    var pictureChoice by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    var asksFormat by remember { mutableStateOf(false) }
    var drawingsAs by rememberSaveable { mutableStateOf(SketchFormat.Png) }
    val askPictures: (Boolean, (Boolean) -> Unit) -> Unit = { canChooseFormat, action ->
        val shown = viewModel.shownPictures()
        asksFormat = canChooseFormat && shown.any { it.isSketch }
        if (shown.isEmpty()) action(false) else pictureChoice = action
    }
    val exportZipLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            AppLockSession.whenUnlocked {
                viewModel.whenReadable { readable ->
                    val app = context.applicationContext as PaperTabsApp
                    val name = viewModel.suggestedExportBaseName()
                    val title = viewModel.uiState.value.title
                    val lines = viewModel.exportLines()
                    val format = drawingsAs
                    app.repository.saves.begin()
                    app.appScope.launch(Dispatchers.Main) {
                        val isNewFile = withContext(Dispatchers.IO) { isEmptyDocument(app, uri) }
                        val missing = if (!readable) null else withContext(Dispatchers.IO) {
                            runCatching {
                                ZipOutputStream(app.contentResolver.openOutputStream(uri, "wt") ?: error("no stream")).use { zip ->
                                    writeNoteWithPictures(zip, viewModel.pictures, name, title, lines, format)
                                }
                            }.getOrNull()
                        }
                        val saved = missing != null
                        if (!saved && isNewFile) runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
                        app.repository.saves.end()
                        PaperSonarController.show(
                            message = when {
                                !saved -> app.getString(if (isNewFile || !readable) R.string.export_failed else R.string.export_damaged)
                                missing > 0 -> app.getString(R.string.saved_markdown) + ". " + app.resources.getQuantityString(R.plurals.export_skipped_pictures, missing, missing)
                                else -> app.getString(R.string.saved_markdown)
                            },
                            tone = if (!saved) SonarTone.DESTRUCTIVE else if (missing > 0) SonarTone.WARNING else SonarTone.SUCCESS,
                            icon = PaperIcons.ExportFile
                        )
                    }
                }
            }
        }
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

    LifecycleResumeEffect(uiState.noteId) {
        val shownId = uiState.noteId
        OpenNote.shown(shownId)
        onPauseOrDispose { OpenNote.gone(shownId) }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) viewModel.closeIfExpired()
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.sortTicked()
                viewModel.draftSketch()
                viewModel.flushSave()
            }
            if (event == Lifecycle.Event.ON_PAUSE && linesController.isTyping) linesController.keep()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val didNotWork: (Int) -> Unit = { message ->
        feel(HapticFeedbackType.Reject)
        PaperSonarController.show(resources.getString(message), tone = SonarTone.DESTRUCTIVE)
    }

    val lockNote: () -> Unit = {
        (context as? FragmentActivity)?.let { activity ->
            BiometricHelper.authenticate(
                activity = activity,
                title = resources.getString(R.string.lock_note),
                subtitle = resources.getString(R.string.verify_lock_note),
                requireLockedKey = true,
                onSuccess = {
                    viewModel.setLocked(true) { worked ->
                        if (worked) {
                            feel.toggle(true)
                            PaperSonarController.show(
                                message = resources.getString(R.string.note_locked),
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
                    onAction = { if (!viewModel.putLinesBack(removed)) didNotWork(R.string.undo_too_late) }
                )
            }
        }
    }

    var showDiscardDialog by remember { mutableStateOf(false) }
    val finish: (NoteLeft?) -> Unit = { left ->
        if (left is NoteLeft.Trashed || left is NoteLeft.Removed) PaperSonarController.toasts.value.filter { it.source == LINE_DELETED }.forEach { PaperSonarController.dismiss(it.uid) }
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
                title = resources.getString(R.string.unlock_note),
                subtitle = resources.getString(R.string.verify_open_note),
                requireLockedKey = true,
                onSuccess = action
            )
        }
    }
    val hasNote = uiState.closed == null && !uiState.decryptionError && !uiState.notFoundError

    val isStaying = LocalNavVisibilityScope.current?.transition?.targetState != EnterExitState.PostExit
    val isBlank by remember(fullState) { derivedStateOf { fullState.value.isBlank } }
    BackHandler(enabled = isStaying && (uiState.isLocked || isBlank), onBack = handleBack)
    BackHandler(enabled = isStaying && linesController.find.isOpen, onBack = linesController.find::close)
    LaunchedEffect(linesController) {
        val find = linesController.find
        var shown = find.moves
        snapshotFlow {
            val note = fullState.value
            val matches = if (find.isOpen) findMatches(note.title, note.lines.map { it.clientKey to it.text }, find.query) else emptyList()
            matches to find.moves
        }.collect { (matches, moves) ->
            find.matches = matches
            if (moves != shown) {
                shown = moves
                find.current?.let { linesController.showMatch(it) }
            }
        }
    }
    var suggestedMoment by remember { mutableStateOf<LocalDateTime?>(null) }

    val toggleLock: () -> Unit = {
        val activity = context as? FragmentActivity
        if (uiState.isLocked) {
            BiometricHelper.authenticate(
                activity = activity,
                title = resources.getString(R.string.unlock_note),
                subtitle = resources.getString(R.string.verify_unlock_note),
                requireLockedKey = true,
                onSuccess = {
                    viewModel.setLocked(false) { worked ->
                        if (worked) {
                            feel.toggle(false)
                            PaperSonarController.show(
                                message = resources.getString(R.string.note_unlocked),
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
            if (BiometricHelper.canAuthenticate(context)) {
                if (FirstLockWarning.isNeeded(context)) showLockWarning = true else lockNote()
            } else {
                BiometricHelper.sayUnavailable(context)
            }
        }
    }
    val togglePin: () -> Unit = {
        viewModel.togglePin { worked, nowPinned ->
            if (worked) {
                feel.toggle(nowPinned)
                PaperSonarController.show(
                    message = if (nowPinned) resources.getString(R.string.note_pinned) else resources.getString(R.string.note_unpinned),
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
    LaunchedEffect(canUse) {
        if (!canUse) {
            linesController.find.close()
            linesController.tapped = null
        }
    }
    SideEffect {
        linesController.showKeyboard = { softKeyboard?.show() }
        linesController.clearTyping = { typing.clearFocus() }
    }
    SideEffect { linesController.onUnreadable = { didNotWork(drawingProblem(it, R.string.board_unreadable)) } }
    var asksDeleteForever by remember { mutableStateOf(false) }
    var sharedSketch by remember { mutableStateOf<StoredSketch?>(null) }
    val sketchPhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.importSketchPhoto(context, uri)
    }
    var showAddPicture by remember { mutableStateOf(false) }
    val recording by VoiceRecorder.live.collectAsStateWithLifecycle()
    var asksDiscard by remember { mutableStateOf(false) }
    val withMicrophone = rememberMicrophone()
    val voiceApp = context.applicationContext as PaperTabsApp
    fun record(continuing: Picture?) {
        if (VoiceRecorder.live.value != null) {
            PaperSonarController.show(resources.getString(R.string.voice_busy))
            return
        }
        withMicrophone { VoiceRecorder.start(voiceApp, uiState.noteId, continuing) }
    }
    linesController.recordMore = { record(it) }
    LaunchedEffect(viewModel, canUse) {
        if (canUse) viewModel.takeVoice(voiceApp)
    }
    val shownBlob = VoiceStart.shownBlob
    LaunchedEffect(shownBlob, canUse) {
        if (shownBlob == null || !canUse) return@LaunchedEffect
        linesController.showVoice(shownBlob)
        VoiceStart.shownBlob = null
    }
    val startsRecording = VoiceStart.noteId == uiState.noteId
    LaunchedEffect(startsRecording, canUse) {
        if (startsRecording && canUse) {
            VoiceStart.noteId = null
            record(null)
        }
    }
    var addingAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var dropped by remember { mutableStateOf<List<android.net.Uri>?>(null) }
    val dropTarget = remember {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val drag = event.toAndroidDragEvent()
                (context as? android.app.Activity)?.requestDragAndDropPermissions(drag)
                val uris = imagesIn(drag.clipData)
                if (uris.isEmpty()) return false
                addingAt = linesController.focusedKey
                dropped = uris
                return true
            }
        }
    }
    val canType = canUse && uiState.isLoaded && (isAppUnlocked || !hasAppLock)
    LaunchedEffect(canType) { if (canType) linesController.giveBack() }
    var showsColors by rememberSaveable { mutableStateOf(false) }
    NewUnderTheFinger(showsColors)
    var showsSharing by remember { mutableStateOf(false) }
    var showMoveSheet by remember { mutableStateOf(false) }
    val folders by viewModel.folders.collectAsStateWithLifecycle(emptyList())
    val hasText by remember(fullState) {
        derivedStateOf { fullState.value.let { note -> note.title.isNotBlank() || note.lines.any { !it.isEmpty } } }
    }
    var toolbarHeight by remember { mutableStateOf(0.dp) }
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
    val scope = rememberCoroutineScope()
    val saveError = uiState.saveError
    val isLow = with(density) { windowSize.height.toDp() } < LOW_WINDOW && ime.getBottom(density) > 0

    val topRow: @Composable () -> Unit = {
        EditorTopRow(
            moreButton = Modifier.sharedSource(NoteTransitionKeys.copyKey(viewModel.noteId)),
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
            val today = daysUntil(rememberNow(), 0L)
            when {
                !canUse -> Unit
                uiState.saveNeedsUnlock -> SaveWarning(stringResource(R.string.not_saved_yet), stringResource(R.string.unlock_to_save)) { unlockThen { viewModel.unlockAndSave() } }
                saveError != null -> SaveWarning(saveError, stringResource(R.string.retry), onAction = { viewModel.flushSave() })
                uiState.updatedAt > 0L -> EditedLabel(
                    remember(uiState.updatedAt, today) { formatEditedTime(context, uiState.updatedAt) }
                ) { showInfoDialog = true }
            }
        }
    }

    val acceptsDrop = canUse && uiState.isLoaded
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(picture.modifier({ uiState.closed == NoteClosed.SelfDestructed }, burn))
            .then(photo.modifier)
            .spreadingColor(PaperPalette.colorFromHex(uiState.colorHex), uiState.isLoaded)
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event -> acceptsDrop && event.mimeTypes().any { it.startsWith("image/") } },
                target = dropTarget
            )
    ) {
    val isCovered = canUse && (linesController.viewing != null || viewModel.sketching != null)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(if (isCovered) Modifier.clearAndSetSemantics {} else Modifier)
            .windowInsetsPadding(screenInsets().only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .paperPageWidth()
    ) {
        val find = linesController.find
        AnimatedVisibility(!isLow || find.isOpen) {
            Box {
                topRow()
                FindSlide(
                    visible = find.isOpen && canUse,
                    enter = expandHorizontally(FindMotion(), Alignment.End) + fadeIn(FindMotion()),
                    exit = shrinkHorizontally(FindMotion(), Alignment.End) + fadeOut(FindMotion()),
                    modifier = Modifier.matchParentSize().wrapContentWidth(Alignment.End)
                ) {
                    CompositionLocalProvider(LocalAlwaysPrivateKeyboard provides uiState.isLocked) {
                        Box(Modifier.fillMaxWidth().background(PaperPalette.colorFromHex(uiState.colorHex))) { FindBar(find) }
                    }
                }
            }
        }

        TopPillRoom(isUnderTopRow = !isLow || find.isOpen)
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
                    modifier = Modifier.size(PaperTokens.IconLarge)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (uiState.notFoundError) stringResource(R.string.note_gone) else stringResource(R.string.widget_note_unreadable),
                    style = MaterialTheme.typography.titleMedium.copy(color = PaperPalette.PrimaryInk)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (uiState.notFoundError) {
                        stringResource(R.string.note_gone_about)
                    } else {
                        stringResource(R.string.note_unreadable_about)
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe)
                )
                if (uiState.decryptionError) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PaperButton(
                            destructive = true,
                            onClick = {
                                if (uiState.isDamaged) asksDeleteForever = true else finish(viewModel.deleteNote())
                            }
                        ) { Text(stringResource(R.string.delete_note)) }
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
        CompositionLocalProvider(
            LocalClipboard provides noteClipboard,
            LocalAlwaysPrivateKeyboard provides uiState.isLocked
        ) {
        EditorLines(
            state = fullState,
            controller = linesController,
            header = {
                val title by remember(fullState) { derivedStateOf { fullState.value.title } }
                val titleLabel = stringResource(R.string.title)
                val field = linesController.title
                remember(field, title) { title.also(field::follow) }
                val shown = field.value
                SideEffect { field.onDrawn(shown, title) }
                DisposableEffect(field) { onDispose { field.follow("") } }
                val titleSpans = rememberSpans(title)
                val titleMatches = linesController.find.matches.filter { it.key == null }
                Column {
                    Spacer(modifier = Modifier.height(6.dp))

                    LineDirection(title) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = TextEdge, end = PageMargin)
                    ) {
                        if (title.isEmpty()) {
                            Text(
                                text = stringResource(R.string.title_placeholder),
                                style = MaterialTheme.typography.titleLarge.copy(color = PaperPalette.TitlePlaceholderInk).written()
                            )
                        }
                        PaperKeyboard {
                            BasicTextField(
                                value = shown,
                                visualTransformation = noteTyping(titleSpans, titleMatches, linesController.find.current),
                                onValueChange = linesController::typeTitle,
                                onTextLayout = { field.layout = it },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(
                                    onNext = { viewModel.focusFirstLine() }
                                ),
                                textStyle = MaterialTheme.typography.titleLarge.written(),
                                cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(field.focus)
                                    .tapOnSpan(titleSpans, { field.layout }) { linesController.tapped = TappedSpan(it, null) }
                                    .onFocusChanged { linesController.isTitleFocused = it.isFocused }
                                    .onPreviewKeyEvent(linesController::onTitleKey),
                                decorationBox = { SpokenField(titleLabel, it) }
                            )
                        }
                    }
                    }

                    if (uiState.isLoaded || uiState.folderId != null) {
                        FolderChip(Modifier.padding(start = TextEdge, end = PageMargin), folders.firstOrNull { it.id == uiState.folderId }?.name) { showMoveSheet = true }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            },
            footer = {
                Column(Modifier.padding(start = TextEdge, end = PageMargin)) {
                    Spacer(modifier = Modifier.height(2.dp))

                    val hasCheckedItems by remember(fullState) {
                        derivedStateOf { fullState.value.lines.any { it.isChecklist && it.isChecked } }
                    }
                    val addLine = stringResource(R.string.add_line)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.add_line),
                            style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe),
                            modifier = Modifier
                                .semantics { contentDescription = addLine }
                                .paperPress { viewModel.appendLineAtEnd() }
                                .clip(CircleShape)
                                .paperButtonSurface(well = PaperPalette.NoteWell)
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                        )

                        if (hasCheckedItems) {
                            Text(
                                text = stringResource(R.string.done_items),
                                style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe),
                                modifier = Modifier
                                    .paperPress { showDoneItems = true }
                                    .clip(CircleShape)
                                    .paperButtonSurface(well = PaperPalette.NoteWell)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    PageNotice(uiState.reminderAt) { reminderAt ->
                        val now = System.currentTimeMillis()
                        val snoozeUntil = uiState.snoozeUntil?.takeIf { it > now }
                        val isOverdue = snoozeUntil == null && reminderAt <= now
                        NoticeRow(
                            icon = PaperIcons.MorphBell,
                            text = if (snoozeUntil != null) {
                                stringResource(R.string.snoozed_until, untilText(context, snoozeUntil))
                            } else {
                                listOfNotNull(
                                    stringResource(
                                        if (isOverdue) R.string.reminder_since else R.string.reminder_at,
                                        momentText(context, reminderAt)
                                    ),
                                    repeatText(context, uiState.reminderRepeat, uiState.reminderFirst ?: localTime(reminderAt, ZoneId.systemDefault()))
                                ).joinToString(" · ")
                            },
                            ink = if (isOverdue) PaperPalette.DestroyInk else PaperPalette.PrimaryInk,
                            fill = if (isOverdue) PaperPalette.DestroyFill else PaperPalette.NoteWell,
                            onClick = { openReminderPicker() }
                        )
                    }
                    PageNotice(uiState.destructAt) { destructAt ->
                        NoticeRow(
                            icon = PaperIcons.MorphFuse,
                            text = stringResource(R.string.self_destructs, momentText(context, destructAt)),
                            ink = PaperPalette.DestroyInk,
                            fill = PaperPalette.DestroyFill,
                            onClick = { showDestructDialog = true }
                        )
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
            val recorded = recording?.takeIf { it.noteId == uiState.noteId }
            AnimatedContent(
                targetState = recorded != null,
                transitionSpec = {
                    (fadeIn(PaperMotion.fade()) + scaleIn(PaperMotion.move(), 0.9f) + slideInVertically(PaperMotion.move()) { it / 3 }) togetherWith
                        (fadeOut(PaperMotion.fade()) + scaleOut(PaperMotion.move(), 0.9f)) using SizeTransform(clip = false)
                },
                contentAlignment = Alignment.BottomCenter,
                label = "recorder"
            ) { isRecording ->
            if (isRecording) {
                val shown = recording ?: return@AnimatedContent
                val density = LocalDensity.current
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars.add(WindowInsets(bottom = PaperTokens.Space2))).only(WindowInsetsSides.Bottom))
                        .padding(start = PaperTokens.Space3, end = PaperTokens.Space3, top = PaperTokens.Space1),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    RecorderBar(shown, { asksDiscard = true }, Modifier.onSizeChanged { toolbarHeight = with(density) { it.height.toDp() } + PaperTokens.Space2 })
                }
            } else EditorToolbar(
                state = uiState,
                lineType = focusedType,
                showsColors = showsColors,
                showsLock = hasLockInToolbar,
                actions = ToolbarActions(
                    undo = linesController::undo,
                    redo = linesController::redo,
                    changeLineType = linesController::openMenuForCursor,
                    showColors = { showsColors = !showsColors },
                    chooseColor = viewModel::selectColor,
                    openReminder = openReminderPicker,
                    togglePin = togglePin,
                    toggleLock = toggleLock,
                    addPicture = {
                        addingAt = linesController.focusedKey
                        showAddPicture = true
                    }
                ),
                onHeight = { toolbarHeight = it }
            )
            }
        }
    }
    AnimatedVisibility(
        visible = isLow && (uiState.saveNeedsUnlock || saveError != null),
        enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
        exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade()),
        modifier = Modifier.windowInsetsPadding(screenInsets().only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).paperPageWidth()
    ) {
        Box(Modifier.background(backgroundColor)) { topRow() }
    }
    val menuType by remember(fullState) {
        derivedStateOf { fullState.value.lines.firstOrNull { it.clientKey == linesController.menuKey }?.lineType }
    }
    PaperMenu(
        isOpen = menuType != null && canUse,
        title = stringResource(R.string.line_type),
        onClose = { linesController.menuKey = null },
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .windowInsetsPadding(screenInsets().union(WindowInsets.ime))
            .padding(bottom = toolbarHeight)
    ) {
        val withLine: ((Long) -> Unit) -> Unit = { action ->
            val key = linesController.menuKey
            linesController.menuKey = null
            if (key != null) action(key)
        }
        LineMenuRows(
            lineType = menuType,
            onType = { type -> withLine { linesController.changeType(it, type) } },
            onDelete = { withLine(linesController::delete) }
        )
    }
    PaperMenu(
        isOpen = showMoreMenu && canUse,
        title = stringResource(R.string.more_options),
        onClose = { showMoreMenu = false },
        modifier = Modifier
            .align(Alignment.TopEnd)
            .windowInsetsPadding(screenInsets().union(WindowInsets.ime))
            .padding(top = 48.dp),
        onBack = { showsSharing = false }.takeIf { showsSharing },
        hasPages = true
    ) {
        val choose: (() -> Unit) -> () -> Unit = { action ->
            {
                showMoreMenu = false
                action()
            }
        }
        PaperMenuPages(showsSharing, stringResource(R.string.share_or_export), PaperIcons.MorphShare, { showsSharing = false }) { isSharing ->
            if (isSharing) {
                ShareMenuRows(
                    onText = choose {
                        guardLockedExport {
                            askPictures(true) { withPictures ->
                                val text = viewModel.written(NoteText.Message)
                                if (text.isEmpty() && !withPictures) {
                                    PaperSonarController.show(resources.getString(R.string.nothing_to_share))
                                } else if (withPictures) {
                                    scope.launch {
                                        runCatching { NotePngShareHelper.shareWithPictures(context, viewModel.pictures, text, viewModel.shownPictures(), drawingsAs) }
                                            .onFailure { if (it !is CancellationException) didNotWork(R.string.share_failed) }
                                    }
                                } else {
                                    runCatching { NotePngShareHelper.shareText(context, text, viewModel.suggestedExportBaseName()) }
                                        .onFailure { didNotWork(R.string.share_failed) }
                                }
                            }
                        }
                    },
                    onCopy = choose {
                        guardLockedExport {
                            val text = viewModel.written(NoteText.Message)
                            if (text.isEmpty()) PaperSonarController.show(resources.getString(R.string.nothing_to_copy)) else scope.launch { noteClipboard.setClipEntry(ClipEntry(ClipData.newPlainText(resources.getString(R.string.app_name), text))) }
                        }
                    },
                    onPicture = choose {
                        guardLockedExport {
                            askPictures(false) { withPictures ->
                                val snapshot = NoteWithLines(
                                    note = xyz.liecosys.papertabs.data.local.NoteEntity(
                                        id = uiState.noteId,
                                        title = fullState.value.title,
                                        colorHex = uiState.colorHex,
                                        isPinned = uiState.isPinned,
                                        isLocked = uiState.isLocked
                                    ),
                                    lines = viewModel.exportLines()
                                )
                                scope.launch {
                                    runCatching { NotePngShareHelper.shareNoteAsPng(context, snapshot, viewModel.pictures.takeIf { withPictures }) }
                                        .onFailure { if (it !is CancellationException) didNotWork(R.string.share_failed) }
                                }
                            }
                        }
                    },
                    onMarkdown = choose {
                        guardLockedExport {
                            askPictures(true) { withPictures ->
                                AppLockSession.beginBriefExit()
                                if (withPictures) {
                                    exportZipLauncher.launch("${viewModel.suggestedExportBaseName()}.zip")
                                } else {
                                    exportMarkdownLauncher.launch("${viewModel.suggestedExportBaseName()}.md")
                                }
                            }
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
                    hasText = hasText,
                    actions = EditorMenuActions(
                        toggleLock = choose(toggleLock),
                        find = choose {
                            leaveKeyboard()
                            linesController.find.open()
                        },
                        move = choose { showMoveSheet = true },
                        share = { showsSharing = true },
                        destruct = choose { showDestructDialog = true },
                        duplicate = choose { viewModel.duplicateNote(onDuplicated) { didNotWork(R.string.duplicate_failed) } },
                        info = choose { showInfoDialog = true },
                        delete = choose {
                            feel(HapticFeedbackType.LongPress)
                            leaveKeyboard()
                            finish(viewModel.deleteNote())
                        }
                    )
                )
            }
        }
    }
        val viewing = linesController.viewing
        if (viewing != null && canUse) {
            val pictures by remember(fullState) {
                derivedStateOf {
                    fullState.value.lines.mapNotNull { line -> line.picture?.let(Picture::read)?.takeUnless { it.isSketch || it.isVoice }?.let { ViewedPicture(line.clientKey, it) } }
                }
            }
            key(viewing) {
                PictureViewer(
                    store = viewModel.pictures,
                    pictures = pictures,
                    first = viewing,
                    from = linesController.pictureBounds::get,
                    canChange = uiState.isLoaded,
                    onChange = { key, changed -> viewModel.changePicture(key, changed.write()) },
                    onShare = { shared ->
                        guardLockedExport {
                            scope.launch {
                                runCatching { NotePngShareHelper.sharePicture(context, viewModel.pictures, shared) }
                                    .onFailure { if (it !is CancellationException) didNotWork(R.string.share_failed) }
                            }
                        }
                    },
                    onDelete = { key ->
                        linesController.deleteDropped(key)
                    },
                    onClosed = { linesController.viewing = null }
                )
            }
        }
        val sketching = viewModel.sketching
        if (sketching != null && canUse) {
            key(sketching) {
                SketchScreen(
                    session = sketching,
                    from = { sketching.key?.let { linesController.pictureBounds[it] } },
                    clipboard = noteClipboard,
                    onSave = { done -> viewModel.saveSketch(sketching, done) },
                    onDiscard = { viewModel.discardSketch(sketching) },
                    onDelete = {
                        val lineKey = sketching.key
                        if (lineKey != null) linesController.deleteDropped(lineKey)
                    },
                    onShare = { stored -> guardLockedExport { sharedSketch = stored } },
                    onAddPhoto = {
                        leaveAppOnce {
                            AppLockSession.beginBriefExit()
                            sketchPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    },
                    onClosed = viewModel::closeSketch
                )
            }
        }
    }

    if (showMoveSheet) {
        val before = uiState.folderId
        val say: (Boolean, String) -> Unit = { worked, message ->
            if (worked) {
                PaperSonarController.show(
                    message = message,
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
                if (folderId != before) viewModel.moveToFolder(folderId) { say(it, movedMessage(resources, 1, folderId, name)) }
            },
            onMoveToNew = { name ->
                showMoveSheet = false
                viewModel.moveToNewFolder(name) { say(it, resources.getQuantityString(R.plurals.moved_notes, 1, 1, name)) }
            },
            onDismiss = { showMoveSheet = false }
        )
    }

    if (asksDiscard) {
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { asksDiscard = false },
            title = { Text(stringResource(R.string.voice_discard_title)) },
            text = { Text(stringResource(R.string.voice_discard_text)) },
            dismissButton = {
                PaperButton(destructive = true, onClick = {
                    asksDiscard = false
                    VoiceRecorder.discard()
                }) { Text(stringResource(R.string.voice_discard)) }
            },
            confirmButton = {
                PaperButton(onClick = { asksDiscard = false }) { Text(stringResource(R.string.voice_keep)) }
            }
        )
    }

    if (showDiscardDialog) {
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.discard_title)) },
            text = { Text(stringResource(R.string.discard_body)) },
            dismissButton = {
                PaperButton(
                    destructive = true,
                    onClick = {
                        showDiscardDialog = false
                        viewModel.discardEdits()
                        onNavigateBack()
                    }
                ) { Text(stringResource(R.string.discard)) }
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

    pictureChoice?.let { action ->
        PictureChoice(asksFormat, onDismiss = { pictureChoice = null }) { withPictures, format ->
            pictureChoice = null
            drawingsAs = format
            action(withPictures)
        }
    }

    if (asksDeleteForever) {
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = { asksDeleteForever = false },
            title = { Text(stringResource(R.string.delete_unreadable_title)) },
            text = { Text(stringResource(R.string.delete_unreadable_about)) },
            dismissButton = { PaperButton(onClick = { asksDeleteForever = false }) { Text(stringResource(R.string.cancel)) } },
            confirmButton = {
                PaperButton(destructive = true, modifier = Modifier.ignoreCoveredTouches(), onClick = {
                    asksDeleteForever = false
                    finish(viewModel.deleteNote())
                }) { Text(stringResource(R.string.delete_forever)) }
            }
        )
    }

    sharedSketch?.let { stored ->
        ShareDrawing(onDismiss = { sharedSketch = null }, onShareFile = { passphrase ->
            sharedSketch = null
            scope.launch {
                runCatching { NotePngShareHelper.shareDrawingFile(context, stored, passphrase) }
                    .onFailure { if (it !is CancellationException) didNotWork(when (it) {
                        is DrawingTooBig -> R.string.drawing_too_big
                        is NewerDrawing -> R.string.drawing_newer_share
                        else -> R.string.share_failed
                    }) }
            }
        }) { format ->
            sharedSketch = null
            scope.launch {
                runCatching { NotePngShareHelper.shareSketch(context, viewModel.pictures, stored.sketch, format) }
                    .onFailure { if (it !is CancellationException) didNotWork(R.string.share_failed) }
            }
        }
    }

    if (showLockedExportWarning) {
        PaperAlertDialog(
            titleContentColor = PaperPalette.PrimaryInk,
            textContentColor = PaperPalette.PrimaryInk,
            onDismissRequest = {
                showLockedExportWarning = false
                pendingExportAction = null
            },
            title = {
                Text(
                    text = stringResource(R.string.export_locked_question),
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.export_locked_about),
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
                    Text(stringResource(R.string.export_anyway))
                }
            },
            dismissButton = {
                PaperButton(onClick = {
                        showLockedExportWarning = false
                        pendingExportAction = null
                    }
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (canUse) {
        AddPicture(
            showAddPicture,
            { showAddPicture = false },
            dropped,
            { dropped = null },
            { viewModel.openSketch(null, addingAt) },
            { record(null) },
            { uris -> viewModel.importAudio(context, uris, addingAt) }
        ) { uris, isFull, leftover ->
            viewModel.importPictures(context, uris, isFull, leftover, addingAt)
        }
    }

    linesController.tapped?.let { tapped ->
        LinkCard(
            span = tapped.span,
            noteTitle = fullState.value.title,
            onCopy = { text ->
                scope.launch { noteClipboard.setClipEntry(ClipEntry(ClipData.newPlainText(resources.getString(R.string.app_name), text))) }
            },
            onDismiss = { linesController.tapped = null },
            onEdit = { linesController.editAt(tapped.key, tapped.span.end) },
            onRemind = { date ->
                suggestedMoment = date.at
                openReminderPicker()
            }
        )
    }

    if (showReminderDialog) {
        val at = uiState.reminderAt
        ReminderDialog(
            current = at?.let { ReminderPlan(it, uiState.reminderFirst ?: localTime(it, ZoneId.systemDefault()), uiState.reminderRepeat) },
            snoozeUntil = uiState.snoozeUntil?.takeIf { it > System.currentTimeMillis() },
            suggested = suggestedMoment,
            onSet = { plan ->
                showReminderDialog = false
                suggestedMoment = null
                viewModel.setReminder(plan) { worked ->
                    if (worked) {
                        feel(HapticFeedbackType.Confirm)
                        sayReminderSet(context, plan)
                    } else {
                        didNotWork(R.string.reminder_failed)
                    }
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
            onDismiss = {
                showReminderDialog = false
                suggestedMoment = null
            }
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
                        if (notifyMins != null && !canNotify()) {
                            AppLockSession.beginBriefExit()
                            warningPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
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
                            message = resources.getString(R.string.timer_off),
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
            NoteCount.words(fullState.value.title, fullState.value.lines.map { it.text })
        }
        val charCount = remember(fullState.value.title, fullState.value.lines) {
            NoteCount.characters(fullState.value.title, fullState.value.lines.map { it.text })
        }
        NoteInfoDialog(
            createdAt = uiState.createdAt,
            updatedAt = uiState.updatedAt,
            folder = folders.firstOrNull { it.id == uiState.folderId }?.name,
            wordCount = wordCount,
            charCount = charCount,
            reminderAt = uiState.reminderAt,
            destructAt = uiState.destructAt,
            onDismiss = { showInfoDialog = false }
        )
    }
}

@Composable
private fun PageNotice(moment: Long?, content: @Composable (Long) -> Unit) {
    var last by remember { mutableStateOf(moment) }
    SideEffect { if (moment != null) last = moment }
    AnimatedVisibility(
        visible = moment != null,
        enter = expandVertically(PaperMotion.move()) + fadeIn(PaperMotion.fade()),
        exit = shrinkVertically(PaperMotion.move()) + fadeOut(PaperMotion.fade())
    ) {
        Box(Modifier.padding(top = 10.dp)) { (moment ?: last)?.let { content(it) } }
    }
}

@Composable
private fun NoticeRow(icon: MorphIconData, text: String, ink: Color, fill: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .paperPress(onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerSmall))
            .background(fill)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        MorphIcon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(PaperTokens.IconSmall))
        Text(text = text, style = MaterialTheme.typography.bodySmall.copy(color = ink))
    }
}

@Composable
internal fun FolderChip(modifier: Modifier, name: String?, onClick: () -> Unit) {
    val spoken = stringResource(R.string.folder_of_note, name ?: stringResource(R.string.unfiled))
    Row(
        modifier = modifier
            .padding(top = 8.dp)
            .semantics { contentDescription = spoken }
            .paperPress(onClickLabel = stringResource(R.string.move_to_folder), onClick = onClick)
            .clip(CircleShape)
            .paperButtonSurface(well = PaperPalette.NoteWell)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MorphIcon(PaperIcons.MorphFolder, contentDescription = null, tint = PaperPalette.MutedOliveTaupe, modifier = Modifier.size(PaperTokens.IconSmall))
        Text(
            text = name ?: stringResource(R.string.unfiled),
            style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {}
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
                modifier = Modifier.size(PaperTokens.IconLarge)
            )
            Text(
                text = stringResource(R.string.note_is_locked),
                style = MaterialTheme.typography.titleMedium.copy(color = PaperPalette.PrimaryInk)
            )
            PaperButton(onClick = onUnlock, well = PaperPalette.NoteWell) { Text(stringResource(R.string.tap_to_unlock)) }
        }
    }
}

private fun formatEditedTime(context: android.content.Context, at: Long): String =
    if (DateUtils.isToday(at)) {
        context.getString(R.string.edited_today, timeText(context, at))
    } else {
        context.getString(R.string.edited_on, fullMoment(context, at))
    }

private fun fullMoment(context: android.content.Context, at: Long): String =
    dateText(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)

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
    folder: String?,
    wordCount: Int,
    charCount: Int,
    reminderAt: Long?,
    destructAt: Long?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.note_info),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NoteInfoRow(
                    label = stringResource(R.string.created),
                    value = if (createdAt > 0L) fullMoment(context, createdAt) else stringResource(R.string.unknown_time)
                )
                NoteInfoRow(
                    label = stringResource(R.string.last_edited),
                    value = if (updatedAt > 0L) fullMoment(context, updatedAt) else stringResource(R.string.unknown_time)
                )
                NoteInfoRow(label = stringResource(R.string.folder), value = folder ?: stringResource(R.string.unfiled))
                NoteInfoRow(label = stringResource(R.string.words), value = wordCount.toString())
                NoteInfoRow(label = stringResource(R.string.characters), value = charCount.toString())
                NoteInfoRow(
                    label = stringResource(R.string.reminder),
                    value = if (reminderAt != null) fullMoment(context, reminderAt) else stringResource(R.string.none)
                )
                NoteInfoRow(
                    label = stringResource(R.string.self_destruct),
                    value = if (destructAt != null) fullMoment(context, destructAt) else stringResource(R.string.off)
                )
            }
        },
        confirmButton = {
            PaperButton(primary = true, onClick = onDismiss) {
                Text(stringResource(R.string.close))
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
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun DoneItemsRow(label: String, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .paperPress(onClick = onClick)
            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyLarge.copy(color = color))
    }
}
