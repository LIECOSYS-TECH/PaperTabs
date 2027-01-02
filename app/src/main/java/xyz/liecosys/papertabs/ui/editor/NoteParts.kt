// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.reminder.localTime
import xyz.liecosys.papertabs.ui.components.LineDirection
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.SpokenField
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.momentText
import xyz.liecosys.papertabs.ui.components.paperButtonSurface
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.repeatText
import xyz.liecosys.papertabs.ui.components.untilText
import xyz.liecosys.papertabs.ui.security.OwnerCheck
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.written

@Composable
internal fun NotePage.TitleAndFolder(folders: List<FolderEntity>) {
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
                        readOnly = !uiState.isLoaded,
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
                            .tapOnSpan(
                                titleSpans,
                                { field.layout },
                                { linesController.isTyping && linesController.isTitleFocused }
                            ) { linesController.tapped = TappedSpan(it, null) }
                            .onFocusChanged { linesController.isTitleFocused = it.isFocused }
                            .onPreviewKeyEvent(linesController::onTitleKey),
                        decorationBox = { SpokenField(titleLabel, it) }
                    )
                }
            }
        }

        if (uiState.isLoaded || uiState.folderId != null) {
            LineDirection(title) {
                Box(Modifier.fillMaxWidth()) {
                    FolderChip(
                        Modifier.padding(start = TextEdge, end = PageMargin),
                        folders.firstOrNull { it.id == uiState.folderId }?.name
                    ) { showMoveSheet = true }
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
    }
}

@Composable
internal fun NotePage.BelowTheLines() {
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

@Composable
internal fun NoteProblem(page: NotePage) = with(page) {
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
                stringResource(if (uiState.isLocked) R.string.note_unreadable_about else R.string.note_damaged_about)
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
                        if (OwnerCheck.canAuthenticate(context)) {
                            unlockThen { viewModel.tryAgain() }
                        } else {
                            viewModel.tryAgain()
                        }
                    }
                ) { Text(stringResource(R.string.try_again)) }
            }
        }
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
        MorphIcon(
            PaperIcons.MorphFolder,
            contentDescription = null,
            tint = PaperPalette.MutedOliveTaupe,
            modifier = Modifier.size(PaperTokens.IconSmall)
        )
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
internal fun LockedNotePanel(onUnlock: () -> Unit) {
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
