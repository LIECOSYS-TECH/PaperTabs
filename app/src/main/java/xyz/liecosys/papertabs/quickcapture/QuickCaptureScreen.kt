// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.quickcapture

import androidx.compose.ui.platform.LocalContext
import xyz.liecosys.papertabs.widget.recordIntent
import xyz.liecosys.papertabs.ui.theme.fadingColor
import xyz.liecosys.papertabs.ui.components.rememberStrike
import xyz.liecosys.papertabs.ui.components.brandTyping
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import xyz.liecosys.papertabs.ui.components.LineDirection
import xyz.liecosys.papertabs.ui.components.SpokenField
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.RowScope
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
import xyz.liecosys.papertabs.ui.components.Text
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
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
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.flow.first
import xyz.liecosys.papertabs.ui.board.CurrentFolder
import xyz.liecosys.papertabs.ui.board.MoveToFolderSheet
import xyz.liecosys.papertabs.ui.components.LocalPaperSheets
import xyz.liecosys.papertabs.ui.components.paperSelected
import xyz.liecosys.papertabs.ui.editor.FolderChip
import xyz.liecosys.papertabs.ui.editor.lineTypeIcon
import xyz.liecosys.papertabs.ui.editor.lineTypeName
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.written

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickCaptureScreen(
    viewModel: QuickCaptureViewModel,
    onOpenOtherDraft: () -> Unit,
    onShowFolders: (() -> Unit) -> Unit = { it() },
    onGone: () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showDiscardConfirm by remember { mutableStateOf(false) }
    val requestClose = {
        if (!state.isSaving) {
            if (state.isBlank) viewModel.discard() else showDiscardConfirm = true
        }
    }
    BackHandler(enabled = !state.isSaving, onBack = requestClose)

    val cardColor by fadingColor(
        targetValue = PaperPalette.colorFromHex(state.colorHex),
        animationSpec = PaperMotion.fade(),
        label = "quick_capture_color"
    )
    val density = LocalDensity.current
    val ime = WindowInsets.imeAnimationTarget
    val isLow = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } < 480.dp && ime.getBottom(density) > 0
    val keeper = remember(density) { FocusKeeper { ime.getBottom(density) > 0 } }
    KeepCursorUnderSheets(keeper)
    val sheets = LocalPaperSheets.current
    LaunchedEffect(state.isClosed) {
        if (!state.isClosed || sheets == null) return@LaunchedEffect
        withFrameNanos { }
        snapshotFlow { sheets.entries.isEmpty() }.first { it }
        onGone()
    }
    var showFolders by remember { mutableStateOf(false) }
    if (!state.isClosed) PaperSheet(
        onDismissRequest = requestClose,
        containerColor = cardColor,
        canDismiss = { viewModel.state.value.isBlank && !viewModel.state.value.isSaving },
        isForTyping = true
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onPreviewKeyEvent { event ->
                    val saves = event.isCtrlPressed && (event.key == Key.Enter || event.key == Key.NumPadEnter)
                    if (saves && event.type == KeyEventType.KeyDown && !state.isSaving) viewModel.save()
                    saves || event.undoShortcut() != null
                }
                .padding(start = 18.dp, end = 18.dp, top = 2.dp, bottom = if (isLow) 8.dp else 18.dp)
        ) {
            AnimatedVisibility(visible = !isLow) {
                Text(
                    text = stringResource(R.string.quick_capture_name),
                    style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe)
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
                AnimatedVisibility(visible = state.isBlank && !state.isSaving) {
                    val context = LocalContext.current
                    PaperRoundButton(
                        icon = PaperIcons.MorphMic,
                        label = stringResource(R.string.voice_record_voice),
                        onClick = {
                            context.startActivity(recordIntent(context))
                            requestClose()
                        },
                        modifier = Modifier.padding(end = 8.dp),
                        well = PaperPalette.NoteWell
                    )
                }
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
                    .heightIn(min = 130.dp)
                    .clip(RoundedCornerShape(PaperTokens.CornerMedium))
                    .background(PaperPalette.NoteWell)
                    .pointerInput(viewModel) { detectTapGestures { if (!viewModel.state.value.isSaving) viewModel.writeAtTheEnd() } }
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
                            position = index + 1,
                            count = state.lines.size,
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
                    style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.DeleteIconTint),
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = if (isLow) 6.dp else 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ListModes(state.listMode, enabled = !state.isSaving, viewModel::setListMode)
                if (isLow) {
                    SaveButton(state.isSaving, viewModel::save, Modifier.weight(1f))
                } else {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                        ChosenFolder(viewModel, onShowFolders) { showFolders = true }
                    }
                }
            }
            if (!isLow) SaveButton(state.isSaving, viewModel::save, Modifier.padding(top = 10.dp).fillMaxWidth())
        }
    }

    if (showFolders) {
        val folders by viewModel.folders.collectAsStateWithLifecycle(emptyList())
        MoveToFolderSheet(
            folders = folders,
            current = CurrentFolder(FontStyleStore.quickFolder.collectAsStateWithLifecycle().value),
            onMove = { folderId, _ ->
                showFolders = false
                viewModel.chooseFolder(folderId)
            },
            onMoveToNew = { name ->
                showFolders = false
                viewModel.chooseNewFolder(name)
            },
            onDismiss = { showFolders = false }
        )
    }

    if (showDiscardConfirm && !state.isClosed) {
        PaperAlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            containerColor = PaperPalette.SurfaceCard,
            title = { Text(stringResource(R.string.discard_note_title), color = PaperPalette.PrimaryInk) },
            text = { Text(stringResource(R.string.discard_note_about), color = PaperPalette.MutedOliveTaupe) },
            confirmButton = {
                PaperButton(
                    destructive = true,
                    onClick = viewModel::discard
                ) { Text(stringResource(R.string.discard)) }
            },
            dismissButton = {
                PaperButton(onClick = { showDiscardConfirm = false }) { Text(stringResource(R.string.keep_editing)) }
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
                color = PaperPalette.PrimaryInk,
                modifier = Modifier.semantics { heading() }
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
                destructive = true,
                onClick = viewModel::replaceDraft,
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
            .paperPress(enabled = enabled, onClick = onOpen)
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
            style = MaterialTheme.typography.labelLarge,
            color = PaperPalette.PrimaryInk
        )
    }
}

@Composable
private fun TitleField(state: QuickCaptureState, viewModel: QuickCaptureViewModel, keeper: FocusKeeper) {
    val focus = remember { FocusRequester() }
    val label = stringResource(R.string.title)
    Box(modifier = Modifier.fillMaxWidth()) {
        if (state.title.isEmpty()) {
            Text(
                text = stringResource(R.string.title_placeholder),
                style = MaterialTheme.typography.titleMedium.copy(color = PaperPalette.TitlePlaceholderInk).written()
            )
        }
        PaperKeyboard {
            BasicTextField(
                value = state.title,
                visualTransformation = brandTyping(),
                onValueChange = viewModel::updateTitle,
                enabled = !state.isSaving,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(onNext = { viewModel.focusFirstLine() }),
                textStyle = MaterialTheme.typography.titleMedium.written(),
                cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    .onFocusChanged { keeper.onFocus(focus, it.isFocused) },
                decorationBox = { SpokenField(label, it) }
            )
        }
    }
}

@Composable
private fun LineRow(
    line: EditableLine,
    number: Int,
    position: Int,
    count: Int,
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
    val strike = rememberStrike(line.isChecklist && line.isChecked)
    val place = if (isOnlyLine) stringResource(R.string.note_text) else stringResource(R.string.item_of, position, count)

    LineDirection(line.text) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        LineMark(line, number, viewModel)

        Box(modifier = Modifier.weight(1f).then(if (line.hasMark) Modifier.alignByBaseline() else Modifier), contentAlignment = Alignment.CenterStart) {
            if (isOnlyLine && line.text.isEmpty()) {
                Text(
                    text = when (line.lineType) {
                        NoteLineEntity.TYPE_CHECKBOX -> stringResource(R.string.hint_checklist)
                        NoteLineEntity.TYPE_BULLET -> stringResource(R.string.hint_bullets)
                        NoteLineEntity.TYPE_NUMBER -> stringResource(R.string.hint_numbers)
                        else -> stringResource(R.string.hint_plain)
                    },
                    style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.TitlePlaceholderInk).written()
                )
            }
            PaperKeyboard(onBackspaceAtStart = { viewModel.backspaceAtLineStart(clientKey, field.isSettled) }) {
                BasicTextField(
                    value = shown,
                    visualTransformation = brandTyping(),
                    onValueChange = { viewModel.type(clientKey, field, it) },
                    enabled = enabled,
                    onTextLayout = strike.onLayout,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = strike.color).written(),
                    cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(strike.line)
                        .focusRequester(field.focus)
                        .onFocusChanged { keeper.onFocus(field.focus, it.isFocused) }
                        .onPreviewKeyEvent { viewModel.onLineKey(line, field, it) },
                    decorationBox = { SpokenField(place, it) }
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
}

@Composable
private fun RowScope.LineMark(line: EditableLine, number: Int, viewModel: QuickCaptureViewModel) {
    when (line.lineType) {
        NoteLineEntity.TYPE_CHECKBOX -> {
            PaperCheckbox(
                checked = line.isChecked,
                onCheckedChange = { viewModel.toggleChecked(line.clientKey) },
                boxSize = 17.dp,
                label = line.text.ifBlank { stringResource(R.string.empty_line) }
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        NoteLineEntity.TYPE_BULLET -> {
            Text(
                text = "•",
                style = MaterialTheme.typography.titleSmall.written(),
                modifier = Modifier.alignByBaseline()
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        NoteLineEntity.TYPE_NUMBER -> {
            Text(
                text = "$number.",
                style = MaterialTheme.typography.bodyMedium.copy(color = PaperPalette.MutedOliveTaupe).written(),
                modifier = Modifier.alignByBaseline()
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
    }
}

@Composable
private fun ChosenFolder(viewModel: QuickCaptureViewModel, onShowFolders: (() -> Unit) -> Unit, onOpen: () -> Unit) {
    val hasAppLock by FontStyleStore.appLockEnabled.collectAsStateWithLifecycle()
    val isUnlocked by AppLockSession.isUnlocked.collectAsStateWithLifecycle()
    var isVerified by remember { mutableStateOf(false) }
    val chosen by FontStyleStore.quickFolder.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle(emptyList())
    val folder = folders.firstOrNull { it.id == chosen }
    val hidesNames = hasAppLock && !isUnlocked && !isVerified
    FolderChip(
        modifier = Modifier,
        name = if (folder != null && hidesNames) stringResource(R.string.last_folder) else folder?.name
    ) {
        onShowFolders {
            isVerified = true
            onOpen()
        }
    }
}

@Composable
private fun ListModes(chosen: String, enabled: Boolean, onChoose: (String) -> Unit) {
    Row(modifier = Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(NoteLineEntity.TYPE_TEXT, NoteLineEntity.TYPE_CHECKBOX, NoteLineEntity.TYPE_BULLET, NoteLineEntity.TYPE_NUMBER).forEach { mode ->
            val isChosen = mode == chosen
            val fill by fadingColor(
                targetValue = if (isChosen) PaperPalette.ChosenFill else PaperPalette.ChosenFill.copy(alpha = 0f),
                animationSpec = PaperMotion.fade(),
                label = "listMode"
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .paperSelected(isChosen, stringResource(lineTypeName(mode)))
                    .paperPress(enabled = enabled, role = Role.RadioButton) { onChoose(mode) }
                    .clip(CircleShape)
                    .background(fill),
                contentAlignment = Alignment.Center
            ) {
                MorphIcon(
                    icon = if (mode == NoteLineEntity.TYPE_TEXT) PaperIcons.MorphTextPage else lineTypeIcon(mode),
                    contentDescription = null,
                    tint = if (isChosen) PaperPalette.AccentTint else PaperPalette.MutedOliveTaupe,
                    modifier = Modifier.size(PaperTokens.IconMedium)
                )
            }
        }
    }
}

@Composable
private fun SaveButton(isSaving: Boolean, onSave: () -> Unit, modifier: Modifier) {
    PaperButton(
        primary = true,
        enabled = !isSaving,
        onClick = onSave,
        modifier = modifier
    ) {
        MorphIcon(
            icon = PaperIcons.MorphCheck,
            contentDescription = null,
            tint = PaperPalette.PrimaryInk,
            modifier = Modifier.padding(end = 6.dp).size(PaperTokens.IconSmall)
        )
        Text(stringResource(R.string.save))
    }
}
