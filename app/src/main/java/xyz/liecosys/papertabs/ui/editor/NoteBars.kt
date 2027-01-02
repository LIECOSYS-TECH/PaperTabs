// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.voice.VoiceRecorder
import xyz.liecosys.papertabs.ui.components.LocalAlwaysPrivateKeyboard
import xyz.liecosys.papertabs.ui.components.NoteTransitionKeys
import xyz.liecosys.papertabs.ui.components.daysUntil
import xyz.liecosys.papertabs.ui.components.rememberNow
import xyz.liecosys.papertabs.ui.components.sharedSource
import xyz.liecosys.papertabs.ui.components.timeText
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.voice.RecorderBar

@Composable
internal fun NotePage.TopRow() {
    val saveError = uiState.saveError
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
            uiState.saveNeedsUnlock -> SaveWarning(
                stringResource(R.string.not_saved_yet),
                stringResource(R.string.unlock_to_save)
            ) { unlockThen { viewModel.unlockAndSave() } }
            saveError != null -> SaveWarning(saveError, stringResource(R.string.retry), onAction = { viewModel.flushSave() })
            uiState.updatedAt > 0L -> EditedLabel(
                remember(uiState.updatedAt, today) { formatEditedTime(context, uiState.updatedAt) }
            ) { showInfoDialog = true }
        }
    }
}

@Composable
internal fun NotePage.FindOverTheTopRow(modifier: Modifier) {
    val find = linesController.find
    FindSlide(
        visible = find.isOpen && canUse,
        enter = expandHorizontally(FindMotion(), Alignment.End) + fadeIn(FindMotion()),
        exit = shrinkHorizontally(FindMotion(), Alignment.End) + fadeOut(FindMotion()),
        modifier = modifier.wrapContentWidth(Alignment.End)
    ) {
        CompositionLocalProvider(LocalAlwaysPrivateKeyboard provides uiState.isLocked) {
            Box(Modifier.fillMaxWidth().background(PaperPalette.colorFromHex(uiState.colorHex))) { FindBar(find) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
private fun <T> FindMotion() = tween<T>(durationMillis = 360, easing = FastOutSlowInEasing)

@Composable
private fun FindSlide(visible: Boolean, enter: EnterTransition, exit: ExitTransition, modifier: Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(visible = visible, modifier = modifier, enter = enter, exit = exit) { content() }
}

@Composable
internal fun NotePage.BottomBar(showsLock: Boolean, onHeight: (Dp) -> Unit) {
    val recording by VoiceRecorder.live.collectAsStateWithLifecycle()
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
                    .windowInsetsPadding(
                        WindowInsets.ime.union(
                            WindowInsets.navigationBars.add(WindowInsets(bottom = PaperTokens.Space2))
                        ).only(WindowInsetsSides.Bottom)
                    )
                    .padding(start = PaperTokens.Space3, end = PaperTokens.Space3, top = PaperTokens.Space1),
                contentAlignment = Alignment.BottomCenter
            ) {
                RecorderBar(
                    shown,
                    { asksDiscard = true },
                    Modifier.onSizeChanged { onHeight(with(density) { it.height.toDp() } + PaperTokens.Space2) },
                    canUndo = uiState.canUndo,
                    onUndo = linesController::undo
                )
            }
        } else EditorToolbar(
            state = uiState,
            lineType = focusedType,
            showsColors = showsColors,
            showsLock = showsLock,
            actions = ToolbarActions(
                undo = linesController::undo,
                redo = linesController::redo,
                changeLineType = linesController::openMenuForCursor,
                showColors = { showsColors = !showsColors },
                chooseColor = viewModel::selectColor,
                openReminder = { openReminderPicker() },
                togglePin = { togglePin() },
                toggleLock = { toggleLock() },
                addPicture = {
                    addingAt = linesController.focusedKey
                    showAddPicture = true
                }
            ),
            onHeight = onHeight
        )
    }
}

private fun formatEditedTime(context: Context, at: Long): String =
    if (DateUtils.isToday(at)) {
        context.getString(R.string.edited_today, timeText(context, at))
    } else {
        context.getString(R.string.edited_on, fullMoment(context, at))
    }
