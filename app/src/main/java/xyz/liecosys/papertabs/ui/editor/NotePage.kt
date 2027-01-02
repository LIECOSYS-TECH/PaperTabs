// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.repository.Duplicate
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.SketchFormat
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.reminder.KeptLists
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.ui.components.Feel
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import xyz.liecosys.papertabs.ui.components.openNotificationSettings
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.FirstLockWarning
import xyz.liecosys.papertabs.ui.security.OwnerCheck

@Stable
internal class NotePage(
    val viewModel: NoteEditorViewModel,
    val linesController: EditorLinesController,
    val fullState: State<NoteEditorUiState>,
    val context: Context,
    val feel: Feel,
    val scope: CoroutineScope,
    exits: State<NoteExits>,
    keyboardAndFocus: State<FocusManager>,
    drawingsAs: MutableState<SketchFormat>,
    addingAt: MutableState<Long?>,
    showsColors: MutableState<Boolean>
) {
    private val exits by exits
    private val focus by keyboardAndFocus
    val resources: Resources get() = context.resources
    val uiState by derivedStateOf { fullState.value.copy(title = "", lines = emptyList(), pendingFocusKey = null, pendingFocusOffset = 0) }
    var drawingsAs by drawingsAs
    var addingAt by addingAt
    var showsColors by showsColors
    var askToNotify: () -> Unit = {}
    var keepsListAfterAsking = false
    var withMicrophone: (() -> Unit) -> Unit = {}

    var showReminderDialog by mutableStateOf(false)
    var showDestructDialog by mutableStateOf(false)
    var showInfoDialog by mutableStateOf(false)
    var showMoreMenu by mutableStateOf(false)
    var showLockWarning by mutableStateOf(false)
    var showLockedExportWarning by mutableStateOf(false)
    var pendingExportAction by mutableStateOf<(() -> Unit)?>(null)
    var pictureChoice by mutableStateOf<((Boolean) -> Unit)?>(null)
    var asksFormat by mutableStateOf(false)
    var showDoneItems by mutableStateOf(false)
    var showDiscardDialog by mutableStateOf(false)
    private var isSavingToLeave by mutableStateOf(false)
    var suggestedMoment by mutableStateOf<LocalDateTime?>(null)
    var asksDeleteForever by mutableStateOf(false)
    var sharedSketch by mutableStateOf<SharedSketch?>(null)
    var croppedPhoto by mutableStateOf<Photo?>(null)
    var showAddPicture by mutableStateOf(false)
    var asksDiscard by mutableStateOf(false)
    var dropped by mutableStateOf<List<Uri>?>(null)
    var showsSharing by mutableStateOf(false)
    var showMoveSheet by mutableStateOf(false)

    val hasNote get() = uiState.closed == null && !uiState.decryptionError && !uiState.notFoundError
    val canUse get() = hasNote && !uiState.requiresUnlock

    fun canNotify() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openReminderPicker() {
        keepsListAfterAsking = false
        if (!canNotify()) {
            leaveAppOnce {
                AppLockSession.beginBriefExit()
                askToNotify()
            }
        } else {
            showReminderDialog = true
        }
    }

    fun keepInNotifications() {
        if (!canNotify() && !keepsListAfterAsking) {
            keepsListAfterAsking = true
            leaveAppOnce {
                AppLockSession.beginBriefExit()
                askToNotify()
            }
            return
        }
        keepsListAfterAsking = false
        KeptLists.ensureChannel(context)
        if (!ReminderNotices.canShow(context, KeptLists.CHANNEL)) {
            PaperSonarController.show(
                message = resources.getString(R.string.kept_blocked),
                tone = SonarTone.WARNING,
                actionLabel = resources.getString(R.string.turn_on),
                onAction = { openNotificationSettings(context, KeptLists.CHANNEL) }
            )
            return
        }
        viewModel.saveThen { isSaved ->
            if (!isSaved) return@saveThen didNotWork(R.string.save_failed)
            KeptLists.keep(context, uiState.noteId)
            PaperSonarController.show(resources.getString(R.string.kept_now), tone = SonarTone.SUCCESS, morphIcon = PaperIcons.MorphBellActive)
        }
    }

    fun stopKeeping() {
        val noteId = uiState.noteId
        scope.launch { KeptLists.stop(context.applicationContext, noteId) }
    }

    fun askPictures(canChooseFormat: Boolean, action: (Boolean) -> Unit) {
        val shown = viewModel.shownPictures()
        asksFormat = canChooseFormat && shown.any { it.isSketch }
        if (shown.isEmpty()) action(false) else pictureChoice = action
    }

    fun guardLockedExport(action: () -> Unit) {
        if (!uiState.isLoaded) return
        if (uiState.isLocked) {
            pendingExportAction = action
            showLockedExportWarning = true
        } else {
            action()
        }
    }

    fun didNotWork(message: Int) {
        feel(HapticFeedbackType.Reject)
        PaperSonarController.show(resources.getString(message), tone = SonarTone.DESTRUCTIVE)
    }

    fun lockNote() {
        (context as? FragmentActivity)?.let { activity ->
            OwnerCheck.authenticate(
                activity = activity,
                title = resources.getString(R.string.lock_note),
                subtitle = resources.getString(R.string.verify_lock_note),
                requireLockedKey = true,
                onSuccess = {
                    viewModel.lockAndHide { worked ->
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

    fun finish(left: NoteLeft?) {
        if (left is NoteLeft.Trashed || left is NoteLeft.Removed) {
            PaperSonarController.toasts.value.filter { it.source == LINE_DELETED }.forEach { PaperSonarController.dismiss(it.uid) }
        }
        when (left) {
            null -> Unit
            is NoteLeft.Trashed -> exits.onDeleted(left)
            else -> exits.onNavigateBack()
        }
    }

    fun handleBack() {
        if (viewModel.wouldLoseEdits()) {
            showDiscardDialog = true
        } else if (uiState.saveError != null) {
            if (!isSavingToLeave) {
                isSavingToLeave = true
                viewModel.saveThen { isSaved ->
                    isSavingToLeave = false
                    if (isSaved) finish(viewModel.leave()) else showDiscardDialog = true
                }
            }
        } else {
            finish(viewModel.leave())
        }
    }

    fun unlockThen(action: () -> Unit) {
        (context as? FragmentActivity)?.let { activity ->
            OwnerCheck.authenticate(
                activity = activity,
                title = resources.getString(R.string.unlock_note),
                subtitle = resources.getString(R.string.verify_open_note),
                requireLockedKey = true,
                onSuccess = action
            )
        }
    }

    fun toggleLock() {
        val activity = context as? FragmentActivity
        if (uiState.isLocked) {
            OwnerCheck.authenticate(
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
            if (OwnerCheck.canAuthenticate(context)) {
                if (FirstLockWarning.isNeeded(context)) showLockWarning = true else lockNote()
            } else {
                OwnerCheck.sayUnavailable(context)
            }
        }
    }

    fun togglePin() {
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

    fun leaveKeyboard() {
        viewModel.forgetCursor()
        focus.clearFocus()
    }

    fun record(continuing: Picture?) {
        if (VoiceRecorder.live.value != null) {
            PaperSonarController.show(resources.getString(R.string.voice_busy))
            return
        }
        withMicrophone { VoiceRecorder.start(context.applicationContext as PaperTabsApp, uiState.noteId, continuing) }
    }

    fun staysHere() {
        showDiscardDialog = false
        exits.onStay()
    }

    fun discardEdits() {
        viewModel.discardEdits()
        exits.onNavigateBack()
    }

    fun backUp() = exits.onBackUp()

    fun duplicate() = viewModel.duplicateNote({ exits.onDuplicated(it) }) { didNotWork(R.string.duplicate_failed) }
}

internal class NoteExits(
    val onNavigateBack: () -> Unit,
    val onBackUp: () -> Unit,
    val onDuplicated: (Duplicate) -> Unit,
    val onDeleted: (NoteLeft.Trashed) -> Unit,
    val onStay: () -> Unit = {}
)

@Composable
internal fun rememberNotePage(viewModel: NoteEditorViewModel, exits: NoteExits): NotePage {
    val fullState = viewModel.uiState.collectAsStateWithLifecycle()
    val linesController = rememberEditorLinesController(viewModel)
    val context = LocalContext.current
    val feel = rememberFeel()
    val scope = rememberCoroutineScope()
    val currentExits = rememberUpdatedState(exits)
    val focus = rememberUpdatedState(LocalFocusManager.current)
    val drawingsAs = rememberSaveable { mutableStateOf(SketchFormat.Png) }
    val addingAt = rememberSaveable { mutableStateOf<Long?>(null) }
    val showsColors = rememberSaveable { mutableStateOf(false) }
    return remember(viewModel, linesController, fullState, context, feel) {
        NotePage(viewModel, linesController, fullState, context, feel, scope, currentExits, focus, drawingsAs, addingAt, showsColors)
    }
}
