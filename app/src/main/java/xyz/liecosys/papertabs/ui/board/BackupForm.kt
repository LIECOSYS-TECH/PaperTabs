// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.Context
import android.content.res.Resources
import android.net.Uri
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.cutTo
import xyz.liecosys.papertabs.data.security.BackupCipher
import xyz.liecosys.papertabs.data.security.LockedKeyException
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.PassphraseMeter
import xyz.liecosys.papertabs.data.security.PassphraseStrength
import xyz.liecosys.papertabs.data.security.PassphraseTier
import xyz.liecosys.papertabs.data.security.TooLongForBackup
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.plainError
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.OwnerCheck

private const val NAME_CHARS = 60
private const val SHAKE_MS = 240

internal enum class BackupStep(val title: Int, val isHeld: Boolean = false) {
    Menu(R.string.backup_and_restore),
    Pick(R.string.restore_from_file),
    LockedWarning(R.string.locked_included),
    Export(R.string.choose_passphrase, isHeld = true),
    Import(R.string.type_passphrase, isHeld = true),
    Choose(R.string.restore_title, isHeld = true),
    LockedInBackup(R.string.locked_in_backup_title),
    Saved(R.string.backup_saved)
}

internal class BackupExits(val onDismiss: () -> Unit, val onOpenNote: (Long) -> Unit, val onOpenFolder: (Long) -> Unit)

@Stable
internal class BackupForm(
    val viewModel: MainBoardViewModel,
    val context: Context,
    val scope: CoroutineScope,
    val onlyRestore: Boolean,
    startWith: Uri?,
    boardState: State<MainBoardUiState>,
    stage: State<BackupStage>,
    exits: State<BackupExits>
) {
    val home = if (onlyRestore) BackupStep.Pick else BackupStep.Menu
    val boardState by boardState
    val stage by stage
    private val exits by exits
    val resources: Resources get() = context.resources
    val firstBox = FocusRequester()
    val confirmBox = FocusRequester()
    val shake = Animatable(0f)

    var mode by mutableStateOf(if (startWith == null) home else BackupStep.Import)
    var pendingImportUri by mutableStateOf(startWith)
    var isPicking by mutableStateOf(false)
    var withPictures by mutableStateOf(true)
    var withoutLocked by mutableStateOf(false)
    var passphrase by mutableStateOf("")
    var confirmPassphrase by mutableStateOf("")
    var importPassphrase by mutableStateOf("")
    var showPassphrase by mutableStateOf(false)
    var showConfirmPassphrase by mutableStateOf(false)
    var showImportPassphrase by mutableStateOf(false)
    var errorText by mutableStateOf<String?>(null)
    var isChecking by mutableStateOf(false)
    var isKeyLost by mutableStateOf(false)
    var preview by mutableStateOf<BackupPreview?>(null)
    var saved by mutableStateOf<BackupStage.Saved?>(null)
    var tooLong by mutableStateOf<TooLongForBackup?>(null)
    var meter by mutableStateOf<PassphraseMeter?>(null)
    var choice by mutableStateOf(RestoreChoice(withSettings = this.boardState.isLoaded && this.boardState.notes.isEmpty()))

    val lockedCount by derivedStateOf { this.boardState.notes.count { it.note.isLocked } }
    val hasAnythingToBackup by derivedStateOf {
        this.boardState.notes.isNotEmpty() || this.boardState.folders.isNotEmpty() || AppSettings.isCustom
    }
    val strength by derivedStateOf { meter?.measure(passphrase) ?: PassphraseStrength(PassphraseTier.EMPTY, 0f, null, null) }
    val isBusy get() = isPicking || isChecking || stage is BackupStage.Working || stage is BackupStage.Restoring

    fun hidePassphrases() {
        showPassphrase = false
        showConfirmPassphrase = false
        showImportPassphrase = false
    }

    fun startBackup() {
        if (!hasAnythingToBackup) {
            errorText = resources.getString(R.string.nothing_to_back_up)
            return
        }
        hidePassphrases()
        errorText = null
        mode = if (lockedCount > 0) BackupStep.LockedWarning else BackupStep.Export
    }

    suspend fun check(uri: Uri) {
        isChecking = true
        val isBackup = withContext(Dispatchers.IO) { isBackupFile(context, uri) }
        isChecking = false
        pendingImportUri = uri.takeIf { isBackup }
        importPassphrase = ""
        errorText = if (isBackup) null else resources.getString(R.string.not_a_backup)
        mode = if (isBackup) BackupStep.Import else home
    }

    fun suggest() {
        passphrase = meter?.suggest().orEmpty()
        confirmPassphrase = ""
        showPassphrase = true
        errorText = null
    }

    private fun lockedKeyFailed(said: String?) {
        errorText = said
        scope.launch { isKeyLost = withContext(Dispatchers.IO) { LockedNoteVault.isLostForGood(context) } }
    }

    fun confirmLocked() {
        val activity = context as? FragmentActivity
        if (activity != null && OwnerCheck.canAuthenticate(context)) {
            OwnerCheck.authenticate(
                activity = activity,
                title = resources.getString(R.string.export_locked_title),
                subtitle = resources.getString(R.string.verify_backup_locked),
                requireLockedKey = true,
                onSuccess = {
                    errorText = null
                    mode = BackupStep.Export
                },
                onError = ::lockedKeyFailed
            )
        } else {
            lockedKeyFailed(OwnerCheck.unavailableReason(context))
        }
    }

    fun goOnWithoutLocked() {
        errorText = null
        withoutLocked = true
        mode = BackupStep.Export
    }

    private fun build() {
        errorText = null
        tooLong = null
        OwnerCheck.withLockedNotesOpen(
            activity = context as? FragmentActivity,
            needed = lockedCount > 0 && !withoutLocked,
            title = resources.getString(R.string.export_locked_title),
            subtitle = resources.getString(R.string.verify_backup_locked),
            onReady = { viewModel.backup.prepare(passphrase, withPictures, withoutLocked) },
            onDenied = { errorText = it }
        )
    }

    fun saveBackup() {
        val normalizedPass = BackupCipher.normalizePassphrase(passphrase)
        val normalizedConfirm = BackupCipher.normalizePassphrase(confirmPassphrase)
        when {
            normalizedPass.length < BackupCipher.MIN_PASSPHRASE_LENGTH ->
                errorText = resources.getString(R.string.passphrase_at_least, BackupCipher.MIN_PASSPHRASE_LENGTH)
            meter == null -> Unit
            strength.tier == PassphraseTier.WEAK ->
                errorText = resources.getString(R.string.passphrase_weak)
            normalizedPass != normalizedConfirm ->
                errorText = resources.getString(R.string.passphrases_differ)
            else -> build()
        }
    }

    fun openBackup() {
        val uri = pendingImportUri ?: return
        if (importPassphrase.isEmpty()) {
            errorText = resources.getString(R.string.enter_passphrase)
        } else {
            errorText = null
            viewModel.backup.open(context.applicationContext, uri, importPassphrase)
        }
    }

    fun restore(skipLocked: Boolean) {
        val uri = pendingImportUri ?: return
        errorText = null
        viewModel.backup.restore(context.applicationContext, uri, importPassphrase, choice.copy(skipLocked = skipLocked))
    }

    fun unlockAndRestore() {
        errorText = null
        val activity = context as? FragmentActivity
        if (activity != null && OwnerCheck.canAuthenticate(context)) {
            OwnerCheck.authenticate(
                activity = activity,
                title = resources.getString(R.string.restore_locked_title),
                subtitle = resources.getString(R.string.restore_locked_reason),
                requireLockedKey = true,
                onSuccess = { restore(false) },
                onError = { msg ->
                    errorText = msg
                    mode = BackupStep.LockedInBackup
                }
            )
        } else {
            mode = BackupStep.LockedInBackup
        }
    }

    fun goBack() {
        viewModel.backup.reset()
        withoutLocked = false
        tooLong = null
        mode = home
        errorText = null
        hidePassphrases()
    }

    fun close() {
        viewModel.backup.reset()
        exits.onDismiss()
    }

    fun showTooLong(problem: TooLongForBackup) {
        close()
        problem.noteId?.let(exits.onOpenNote)
        problem.folderId?.let(exits.onOpenFolder)
    }

    companion object {
        fun saver(make: () -> BackupForm) = listSaver<BackupForm, Any?>(
            save = { listOf(it.mode.name, it.pendingImportUri, it.isPicking, it.withPictures, it.withoutLocked) },
            restore = { saved ->
                make().apply {
                    mode = BackupStep.valueOf(saved[0] as String).takeIf { it != BackupStep.Saved } ?: home
                    pendingImportUri = saved[1] as Uri?
                    isPicking = saved[2] as Boolean
                    withPictures = saved[3] as Boolean
                    withoutLocked = saved[4] as Boolean
                }
            }
        )
    }
}

@Composable
internal fun rememberBackupForm(viewModel: MainBoardViewModel, startWith: Uri?, onlyRestore: Boolean, exits: BackupExits): BackupForm {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val boardState = viewModel.uiState.collectAsStateWithLifecycle()
    val stage = viewModel.backup.stage.collectAsStateWithLifecycle()
    val currentExits = rememberUpdatedState(exits)
    val make = { BackupForm(viewModel, context, scope, onlyRestore, startWith, boardState, stage, currentExits) }
    return rememberSaveable(viewModel, saver = BackupForm.saver(make), init = make)
}

@Composable
internal fun BackupForm.FollowsTheWork(exportLauncher: ManagedActivityResultLauncher<String, Uri?>) {
    val feel = rememberFeel()
    LaunchedEffect(Unit) { meter = PassphraseMeter.load(context) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { hidePassphrases() }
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
            is BackupStage.Opened -> mode = BackupStep.Choose
            is BackupStage.Saved -> {
                saved = now
                passphrase = ""
                confirmPassphrase = ""
                mode = BackupStep.Saved
            }
            is BackupStage.Failed -> {
                val problem = now.problem
                viewModel.backup.settle()
                when {
                    problem is LockedKeyException -> AppLockSession.whenUnlocked { unlockAndRestore() }
                    problem is TooLongForBackup -> {
                        tooLong = problem
                        errorText = tooLongText(resources, problem)
                    }
                    else -> {
                        errorText = plainError(resources, problem)
                        if (mode == BackupStep.Import) {
                            feel(HapticFeedbackType.Reject)
                            shake.snapTo(0f)
                            shake.animateTo(1f, tween(SHAKE_MS, easing = LinearEasing))
                        }
                    }
                }
            }
            BackupStage.Done -> {
                close()
            }
            BackupStage.Idle -> if (mode == BackupStep.Choose) mode = BackupStep.Import
            else -> Unit
        }
    }
    LaunchedEffect(mode) {
        if (mode != BackupStep.Export && mode != BackupStep.Import) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        runCatching { firstBox.requestFocus() }
    }
}

private fun tooLongText(resources: Resources, problem: TooLongForBackup): String = when {
    problem.folderId != null -> resources.getString(R.string.folder_too_long, problem.name.cutTo(NAME_CHARS))
    problem.isLocked && AppSettings.hideLockedTitles.value -> resources.getString(R.string.locked_note_too_long)
    problem.name.isBlank() -> resources.getString(R.string.nameless_note_too_long)
    else -> resources.getString(R.string.note_too_long, problem.name.trim().cutTo(NAME_CHARS))
}
