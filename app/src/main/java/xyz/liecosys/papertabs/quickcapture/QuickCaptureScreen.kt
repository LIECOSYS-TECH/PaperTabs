// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.quickcapture

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.ui.components.ColorDots
import xyz.liecosys.papertabs.ui.components.FocusKeeper
import xyz.liecosys.papertabs.ui.components.KeepCursorUnderSheets
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.PaperSheet
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.editor.EditableLine
import xyz.liecosys.papertabs.ui.editor.LineField
import xyz.liecosys.papertabs.ui.editor.lineNumbers
import xyz.liecosys.papertabs.ui.editor.onLineKey
import xyz.liecosys.papertabs.ui.editor.type
import xyz.liecosys.papertabs.ui.editor.undoShortcut
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickCaptureScreen(viewModel: QuickCaptureViewModel, onOpenOtherDraft: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showDiscardConfirm by remember { mutableStateOf(false) }
    val requestClose = {
        if (!state.isSaving) {
            if (state.isBlank) viewModel.discard() else showDiscardConfirm = true
        }
    }
    BackHandler(enabled = !state.isSaving, onBack = requestClose)

    val cardColor by animateColorAsState(
        targetValue = PaperPalette.colorFromHex(state.colorHex),
        animationSpec = tween(durationMillis = 220),
        label = "quick_capture_color"
    )
    val density = LocalDensity.current
    val ime = WindowInsets.imeAnimationTarget
    val isLow = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } < 480.dp && ime.getBottom(density) > 0
    val keeper = remember(density) { FocusKeeper { ime.getBottom(density) > 0 } }
    KeepCursorUnderSheets(keeper)
    PaperSheet(
        onDismissRequest = requestClose,
        containerColor = cardColor,
        canDismiss = { viewModel.state.value.isBlank && !viewModel.state.value.isSaving },
        isForTyping = true
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onPreviewKeyEvent { it.undoShortcut() != null }
                .padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = if (isLow) 8.dp else 18.dp)
        ) {
            AnimatedVisibility(visible = !isLow) {
                Text(
                    text = stringResource(R.string.quick_capture_name),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = PaperPalette.MutedOliveTaupe
                    )
                )
            }

            AnimatedVisibility(
                visible = state.hasOtherDraft && state.arrived == null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                OtherDraft(enabled = !state.isSaving, onOpen = onOpenOtherDraft)
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f)) { TitleField(state, viewModel, keeper) }
                PaperRoundButton(
                    icon = PaperIcons.MorphCloseX,
                    label = stringResource(R.string.cancel),
                    onClick = requestClose,
                    enabled = !state.isSaving,
                    well = PaperPalette.NoteWell
                )
            }
            AnimatedVisibility(visible = !isLow) {
                ColorDots(
                    modifier = Modifier.widthIn(max = 360.dp).padding(top = 4.dp, bottom = 12.dp),
                    isChosen = { it.storedKey.equals(state.colorHex, ignoreCase = true) },
                    onChoose = { if (!state.isSaving) viewModel.selectColor(it.storedKey) }
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .heightIn(min = 130.dp, max = 210.dp)
                    .clip(RoundedCornerShape(PaperTokens.CornerMedium))
                    .background(PaperPalette.NoteWell)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val numbers = remember(state.lines) { lineNumbers(state.lines) }
                state.lines.forEachIndexed { index, line ->
                    key(line.clientKey) {
                        LineRow(
                            line = line,
                            number = numbers[index],
                            isOnlyLine = state.lines.size == 1,
                            focusAt = if (state.pendingFocusKey == line.clientKey) state.pendingFocusOffset else null,
                            enabled = !state.isSaving,
                            viewModel = viewModel,
                            keeper = keeper
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = state.error != null,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Text(
                    text = state.error.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = PaperPalette.DeleteIconTint
                    ),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = if (isLow) 6.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ListModeButton(state, viewModel)
                if (isLow) SaveButton(state.isSaving, viewModel::save, Modifier.weight(1f))
            }
            if (!isLow) SaveButton(state.isSaving, viewModel::save, Modifier.padding(top = 10.dp).fillMaxWidth())
        }
    }

    if (showDiscardConfirm) {
        PaperAlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            containerColor = PaperPalette.SurfaceCard,
            shape = RoundedCornerShape(PaperTokens.CornerLarge),
            title = { Text("Discard this note?", color = PaperPalette.PrimaryInk) },
            text = { Text("What you typed will be lost.", color = PaperPalette.MutedOliveTaupe) },
            confirmButton = {
                PaperButton(
                    primary = true,
                    contentColor = PaperPalette.DeleteIconTint,
                    onClick = viewModel::discard
                ) { Text("Discard") }
            },
            dismissButton = {
                PaperButton(onClick = { showDiscardConfirm = false }) { Text("Keep editing") }
            }
        )
    }

    if (state.arrived != null) DraftQuestion(viewModel)
}

@Composable
private fun DraftQuestion(viewModel: QuickCaptureViewModel) {
    PaperSheet(onDismissRequest = viewModel::keepDraft, containerColor = PaperPalette.SurfaceCard) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.draft_question),
                style = MaterialTheme.typography.titleLarge,
                color = PaperPalette.PrimaryInk
            )
            Text(
                text = stringResource(R.string.draft_question_about),
                style = MaterialTheme.typography.bodyMedium,
                color = PaperPalette.MutedOliveTaupe
            )
            Spacer(modifier = Modifier.height(4.dp))
            PaperButton(primary = true, onClick = viewModel::keepBoth, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.draft_keep_both))
            }
            PaperButton(onClick = viewModel::keepDraft, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.draft_keep))
            }
            PaperButton(
                onClick = viewModel::replaceDraft,
                contentColor = PaperPalette.DeleteIconTint,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.draft_replace))
            }
            Text(
                text = stringResource(R.string.draft_keep_both_about),
                style = MaterialTheme.typography.bodySmall,
                color = PaperPalette.MutedOliveTaupe
            )
        }
    }
}

@Composable
private fun OtherDraft(enabled: Boolean, onOpen: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .paperPress(enabled = enabled, pressScale = 0.97f, onClick = onOpen)
            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
            .background(PaperPalette.NoteWell)
            .heightIn(min = 44.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = stringResource(R.string.draft_waiting),
            style = MaterialTheme.typography.bodyMedium,
            color = PaperPalette.PrimaryInk,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = stringResource(R.string.draft_open),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = PaperPalette.PrimaryInk
        )
    }
}

@Composable
private fun TitleField(state: QuickCaptureState, viewModel: QuickCaptureViewModel, keeper: FocusKeeper) {
    val focus = remember { FocusRequester() }
    Box(modifier = Modifier.fillMaxWidth()) {
        if (state.title.isEmpty()) {
            Text(
                text = stringResource(R.string.title_placeholder),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    color = PaperPalette.TitlePlaceholderInk
                )
            )
        }
        PaperKeyboard {
            BasicTextField(
                value = state.title,
                onValueChange = viewModel::updateTitle,
                enabled = !state.isSaving,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(onNext = { viewModel.focusFirstLine() }),
                textStyle = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PaperPalette.PrimaryInk
                ),
                cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .onFocusChanged { keeper.onFocus(focus, it.isFocused) }
            )
        }
    }
}

@Composable
private fun LineRow(
    line: EditableLine,
    number: Int,
    isOnlyLine: Boolean,
    focusAt: Int?,
    enabled: Boolean,
    viewModel: QuickCaptureViewModel,
    keeper: FocusKeeper
) {
    val clientKey = line.clientKey
    val field = remember(clientKey) { LineField(line.text) }
    remember(field, line.text) { line.text.also(field::follow) }
    val shown = field.value
    SideEffect { field.onDrawn(shown, line.text) }
    val isDone = line.isChecklist && line.isChecked

    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LineMark(line, number, viewModel)

        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (isOnlyLine && line.text.isEmpty()) {
                Text(
                    text = when (line.lineType) {
                        NoteLineEntity.TYPE_CHECKBOX -> "One checklist item per line..."
                        NoteLineEntity.TYPE_BULLET -> "One bullet item per line..."
                        NoteLineEntity.TYPE_NUMBER -> "One numbered item per line..."
                        else -> "Jot it down..."
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        color = PaperPalette.TitlePlaceholderInk
                    )
                )
            }
            PaperKeyboard(onBackspaceAtStart = { viewModel.backspaceAtLineStart(clientKey, field.isSettled) }) {
                BasicTextField(
                    value = shown,
                    onValueChange = { viewModel.type(clientKey, field, it) },
                    enabled = enabled,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 15.sp,
                        color = if (isDone) PaperPalette.CheckedTextInk else PaperPalette.PrimaryInk,
                        textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None
                    ),
                    cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(field.focus)
                        .onFocusChanged { keeper.onFocus(field.focus, it.isFocused) }
                        .onPreviewKeyEvent { viewModel.onLineKey(line, field, it) }
                )
            }
        }

        LaunchedEffect(focusAt) {
            if (focusAt == null || viewModel.state.value.pendingFocusKey != clientKey) return@LaunchedEffect
            field.takeFocus(
                text = viewModel.line(clientKey)?.text ?: return@LaunchedEffect,
                cursor = viewModel.state.value.pendingFocusOffset
            )
            if (viewModel.state.value.pendingFocusKey == clientKey) viewModel.clearPendingFocus()
        }
    }
}

@Composable
private fun LineMark(line: EditableLine, number: Int, viewModel: QuickCaptureViewModel) {
    when (line.lineType) {
        NoteLineEntity.TYPE_CHECKBOX -> {
            PaperCheckbox(
                checked = line.isChecked,
                onCheckedChange = { viewModel.toggleChecked(line.clientKey) },
                boxSize = 17.dp
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        NoteLineEntity.TYPE_BULLET -> {
            Text(
                text = "•",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = PaperPalette.PrimaryInk
                )
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        NoteLineEntity.TYPE_NUMBER -> {
            Text(
                text = "$number.",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = PaperPalette.MutedOliveTaupe
                )
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
    }
}

@Composable
private fun ListModeButton(state: QuickCaptureState, viewModel: QuickCaptureViewModel) {
    val isListActive = state.listMode != NoteLineEntity.TYPE_TEXT
    val modeBg by animateColorAsState(
        targetValue = if (isListActive) PaperPalette.ChecklistActiveBg else PaperPalette.NoteWell,
        animationSpec = tween(durationMillis = 180),
        label = "quick_capture_mode_bg"
    )
    val modeLabel = when (state.listMode) {
        NoteLineEntity.TYPE_CHECKBOX -> "Checklist"
        NoteLineEntity.TYPE_BULLET -> "Bullets"
        NoteLineEntity.TYPE_NUMBER -> "Numbered"
        else -> "Plain"
    }
    val modeIcon = when (state.listMode) {
        NoteLineEntity.TYPE_CHECKBOX -> PaperIcons.MorphChecklistOn
        NoteLineEntity.TYPE_BULLET -> PaperIcons.MorphBulletList
        NoteLineEntity.TYPE_NUMBER -> PaperIcons.MorphNumberList
        else -> PaperIcons.MorphChecklistOff
    }
    Row(
        modifier = Modifier
            .paperPress(enabled = !state.isSaving, pressScale = 0.92f) {
                viewModel.cycleListMode()
            }
            .clip(RoundedCornerShape(PaperTokens.CornerSmall))
            .background(modeBg)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MorphIcon(
            icon = modeIcon,
            contentDescription = modeLabel,
            tint = if (isListActive) PaperPalette.ChecklistActiveTint else PaperPalette.MutedOliveTaupe,
            modifier = Modifier.size(16.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = modeLabel,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (isListActive) PaperPalette.ChecklistActiveTint else PaperPalette.PrimaryInk
            )
        )
    }
}

@Composable
private fun SaveButton(isSaving: Boolean, onSave: () -> Unit, modifier: Modifier) {
    val view = LocalView.current
    Row(
        modifier = modifier
            .paperPress(enabled = !isSaving, pressScale = 0.96f, hapticOnPress = false) {
                if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                onSave()
            }
            .clip(RoundedCornerShape(50))
            .background(PaperPalette.PrimaryInk)
            .heightIn(min = 44.dp)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        MorphIcon(
            icon = PaperIcons.MorphCheck,
            contentDescription = null,
            tint = PaperPalette.BoardCanvas,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = stringResource(if (isSaving) R.string.saving else R.string.save),
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = PaperPalette.BoardCanvas
            )
        )
    }
}
