// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.res.Configuration
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.reminder.OpenNote
import xyz.liecosys.papertabs.ui.components.CopiedTextCleaner
import xyz.liecosys.papertabs.ui.components.KeepCursorUnderSheets
import xyz.liecosys.papertabs.ui.components.LocalPageOpening
import xyz.liecosys.papertabs.ui.components.PaperSheetRegistry
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SensitiveClipboard
import xyz.liecosys.papertabs.ui.pictures.imagesIn
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.sketch.drawingProblem
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.voice.VoiceStart
import xyz.liecosys.papertabs.ui.voice.rememberMicrophone

private const val CURSOR_AT = 0.6f

@Composable
internal fun NotePage.ClosesWithItsNote(picture: PagePicture, onClosed: (NoteClosed) -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnClosed by rememberUpdatedState(onClosed)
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
}

@Composable
internal fun NotePage.StartsTyping() {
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
    val hasAppLock by AppSettings.appLockEnabled.collectAsStateWithLifecycle()
    val isAppUnlocked by AppLockSession.isUnlocked.collectAsStateWithLifecycle()
    val canType = canUse && uiState.isLoaded && (isAppUnlocked || !hasAppLock)
    LaunchedEffect(canType) { if (canType) linesController.giveBack() }
}

@Composable
internal fun NotePage.SavesWhenLeft() {
    val lifecycleOwner = LocalLifecycleOwner.current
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
}

@Composable
internal fun NotePage.FindsWords() {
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
    LaunchedEffect(canUse, uiState.isLoaded) {
        if (!canUse) {
            linesController.find.close()
            linesController.tapped = null
        } else if (uiState.isLoaded) {
            viewModel.takeWordsToFind()?.let(linesController.find::open)
        }
    }
}

@Composable
internal fun NotePage.KnowsTheKeyboard() {
    val typing = LocalFocusManager.current
    val softKeyboard = LocalSoftwareKeyboardController.current
    val density = LocalDensity.current
    val ime = WindowInsets.imeAnimationTarget
    val hasHardKeyboard = LocalConfiguration.current.run {
        keyboard == Configuration.KEYBOARD_QWERTY && hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_YES
    }
    SideEffect { linesController.isKeyboardOpen = { hasHardKeyboard || ime.getBottom(density) > 0 } }
    SideEffect {
        linesController.showKeyboard = { softKeyboard?.show() }
        linesController.clearTyping = { typing.clearFocus() }
    }
    SideEffect { linesController.onUnreadable = { didNotWork(drawingProblem(it, R.string.board_unreadable)) } }
    SideEffect { linesController.isReady = uiState.isLoaded }
    KeepCursorUnderSheets(linesController)
    LaunchedEffect(canUse, uiState.isLoaded) {
        if (canUse && uiState.isLoaded) viewModel.findRetouch()?.let { key ->
            linesController.viewing = key
            PaperSonarController.show(resources.getString(R.string.retouch_is_back))
        }
    }
}

@Composable
internal fun NotePage.TakesVoice() {
    val voiceApp = context.applicationContext as PaperTabsApp
    val microphone = rememberMicrophone()
    withMicrophone = { microphone(it) }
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
}

@Composable
internal fun NotePage.AsksToNotify() {
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        AppLockSession.whenUnlocked { if (keepsListAfterAsking) keepInNotifications() else showReminderDialog = true }
    }
    askToNotify = { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}

@Composable
internal fun NotePage.rememberDropTarget(): DragAndDropTarget =
    remember(this) {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val drag = event.toAndroidDragEvent()
                (context as? Activity)?.requestDragAndDropPermissions(drag)
                val uris = imagesIn(context, drag.clipData)
                if (uris.isEmpty()) return false
                addingAt = linesController.focusedKey
                dropped = uris
                return true
            }
        }
    }

@Composable
internal fun NotePage.rememberNoteClipboard(): Clipboard {
    val clipboard = LocalClipboard.current
    return remember(clipboard, uiState.isLocked) {
        if (uiState.isLocked) {
            SensitiveClipboard(clipboard, context.getSystemService(ClipboardManager::class.java)) {
                CopiedTextCleaner.schedule(context.applicationContext)
            }
        } else {
            clipboard
        }
    }
}
