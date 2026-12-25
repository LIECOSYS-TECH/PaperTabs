// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import xyz.liecosys.papertabs.ui.components.brandTyping
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import xyz.liecosys.papertabs.ui.components.SpokenField
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import xyz.liecosys.papertabs.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.BarHeight
import xyz.liecosys.papertabs.ui.components.ColorDots
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PageSource
import xyz.liecosys.papertabs.ui.components.PaperActiveChip
import xyz.liecosys.papertabs.ui.components.PaperBarAction
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperChips
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperTapSurface
import xyz.liecosys.papertabs.ui.components.paperBarSurface
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.PastelSwatch
import xyz.liecosys.papertabs.ui.theme.written

internal enum class BoardFilterType(@StringRes val label: Int) {
    ALL(R.string.filter_all),
    CHECKLISTS(R.string.filter_checklists),
    REMINDERS(R.string.filter_reminders),
    OVERDUE(R.string.filter_overdue)
}

@Composable
internal fun BoardTopRow(
    title: String,
    count: String,
    saysCount: Boolean = false,
    start: (@Composable () -> Unit)?,
    end: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = if (start == null) 16.dp else 12.dp, end = 12.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        if (start != null) {
            start()
            Spacer(Modifier.width(6.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            AnimatedContent(
                targetState = title,
                transitionSpec = { fadeIn(PaperMotion.move()) togetherWith fadeOut(PaperMotion.fade()) using SizeTransform(clip = false) },
                contentAlignment = Alignment.CenterStart,
                label = "boardTitle"
            ) { shown ->
                Text(
                    text = shown,
                    style = MaterialTheme.typography.headlineLarge.copy(color = PaperPalette.PrimaryInk),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
            }
            Text(
                text = count,
                style = MaterialTheme.typography.bodySmall,
                color = PaperPalette.MutedOliveTaupe,
                maxLines = 1,
                modifier = if (saysCount) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier
            )
        }
        end()
    }
}

internal class ActiveChip(val label: String, val clearLabel: String, val onClear: () -> Unit)

@Composable
internal fun ActiveChips(chips: List<ActiveChip>) {
    AnimatedVisibility(chips.isNotEmpty()) {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            chips.forEach { PaperActiveChip(it.label, it.clearLabel, it.onClear) }
        }
    }
}

@Composable
internal fun BoardMenuRows(
    hasNotes: Boolean,
    isListView: Boolean,
    onSortAndFilter: () -> Unit,
    onSwitchView: () -> Unit,
    onSelect: () -> Unit,
    onSettings: () -> Unit
) {
    PaperMenuRow(stringResource(R.string.sort_and_filter), PaperIcons.MorphSort, onSortAndFilter, enabled = hasNotes)
    PaperMenuRow(
        text = stringResource(if (isListView) R.string.show_as_grid else R.string.show_as_list),
        icon = if (isListView) PaperIcons.MorphGrid else PaperIcons.MorphList,
        onClick = onSwitchView,
        enabled = hasNotes
    )
    PaperMenuRow(stringResource(R.string.select_notes), PaperIcons.MorphSelectCircle, onSelect, enabled = hasNotes)
    PaperMenuRow(stringResource(R.string.settings), PaperIcons.MorphSettingsGear, onSettings)
}

@Composable
internal fun ColumnScope.SortAndFilter(
    sort: BoardSortMode,
    onSort: (BoardSortMode) -> Unit,
    type: BoardFilterType,
    onType: (BoardFilterType) -> Unit,
    colorKey: String?,
    onColor: (String?) -> Unit
) {
    Column(
        modifier = Modifier.padding(horizontal = PaperTokens.Space4, vertical = PaperTokens.Space2),
        verticalArrangement = Arrangement.spacedBy(PaperTokens.Space2)
    ) {
        MenuHeading(R.string.sort_heading)
        PaperChips { BoardSortMode.entries.forEach { PaperChip(stringResource(it.label), sort == it, { onSort(it) }) } }
        MenuHeading(R.string.filter_heading)
        PaperChips { BoardFilterType.entries.forEach { PaperChip(stringResource(it.label), type == it, { onType(it) }) } }
        ColorDots(
            isChosen = { it.storedKey.equals(colorKey, ignoreCase = true) },
            onChoose = { onColor(it.storedKey.takeUnless { key -> key.equals(colorKey, ignoreCase = true) }) }
        )
    }
}

@Composable
private fun MenuHeading(@StringRes text: Int) = Text(
    text = stringResource(text),
    style = MaterialTheme.typography.bodySmall,
    color = PaperPalette.MutedOliveTaupe,
    modifier = Modifier.semantics { heading() }
)

internal fun addButtonSource() = PageSource(PaperPalette.AddButtonFill, BarHeight / 2)

@Composable
internal fun RowScope.BoardBar(isSelecting: Boolean, onSearch: (() -> Unit)?, content: @Composable (Boolean) -> Unit) {
    Box(
        modifier = Modifier
            .weight(1f)
            .then(if (onSearch != null && !isSelecting) Modifier.paperPress(pressScale = 0.98f, onClick = onSearch) else Modifier)
            .paperBarSurface(RoundedCornerShape(BarHeight / 2))
    ) {
        AnimatedContent(
            targetState = isSelecting,
            transitionSpec = {
                fadeIn(PaperMotion.move()) togetherWith fadeOut(PaperMotion.fade()) using SizeTransform(clip = false) { _, _ -> PaperMotion.move() }
            },
            contentAlignment = Alignment.BottomStart,
            label = "boardBar"
        ) { content(it) }
    }
}

@Composable
internal fun SearchPill(
    hint: String,
    isOpen: Boolean,
    query: String,
    focus: FocusRequester,
    onFocus: () -> Unit,
    onQuery: (String) -> Unit,
    onDone: () -> Unit,
    onClose: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = BarHeight)
            .then(if (isOpen) Modifier.pointerInput(onFocus) { detectTapGestures { onFocus() } } else Modifier)
            .padding(start = 20.dp, end = if (isOpen) 4.dp else 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MorphIcon(PaperIcons.MorphSearch, contentDescription = null, tint = PaperPalette.MutedOliveTaupe, modifier = Modifier.size(PaperTokens.IconMedium))
        Spacer(Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (query.isEmpty() || !isOpen) {
                Text(hint, style = MaterialTheme.typography.bodyMedium.written(), color = PaperPalette.MutedOliveTaupe, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (isOpen) {
                PaperKeyboard {
                    BasicTextField(
                        value = query,
                        visualTransformation = brandTyping(),
                        onValueChange = onQuery,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onDone() }),
                        textStyle = MaterialTheme.typography.bodyMedium.written(),
                        cursorBrush = SolidColor(PaperPalette.PrimaryInk),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        decorationBox = { SpokenField(hint, it) }
                    )
                }
            }
        }
        if (isOpen) {
            PaperTapSurface(onClick = onClose, pressScale = 0.88f) {
                MorphIcon(
                    PaperIcons.MorphCloseX,
                    contentDescription = stringResource(R.string.close_search),
                    tint = PaperPalette.PrimaryInk,
                    modifier = Modifier.size(PaperTokens.IconSmall)
                )
            }
        }
    }
}

@Composable
internal fun SelectionBar(
    hasSelection: Boolean,
    showsColors: Boolean,
    pins: Boolean,
    onColors: () -> Unit,
    onColor: (PastelSwatch) -> Unit,
    onMove: () -> Unit,
    onPin: () -> Unit,
    onTrash: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = showsColors && hasSelection,
            enter = expandVertically(PaperMotion.move(), Alignment.Bottom) + fadeIn(PaperMotion.fade()),
            exit = shrinkVertically(PaperMotion.move(), Alignment.Bottom) + fadeOut(PaperMotion.fade())
        ) {
            ColorDots(modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp), onChoose = onColor)
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            PaperBarAction(stringResource(R.string.color), PaperIcons.MorphPalette, onColors, hasSelection)
            PaperBarAction(stringResource(R.string.move), PaperIcons.MorphFolder, onMove, hasSelection)
            PaperBarAction(
                text = stringResource(if (pins) R.string.pin else R.string.unpin),
                icon = if (pins) PaperIcons.MorphPinOn else PaperIcons.MorphPinOff,
                onClick = onPin,
                enabled = hasSelection
            )
            PaperBarAction(stringResource(R.string.trash), PaperIcons.MorphTrashIdle, onTrash, hasSelection, PaperPalette.DeleteIconTint)
        }
    }
}

@Composable
internal fun NewNoteButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = Modifier
            .size(BarHeight)
            .paperPress(pressScale = 0.90f, onClick = onClick)
            .then(modifier)
            .paperBarSurface(CircleShape),
        contentAlignment = Alignment.Center
    ) {
        MorphIcon(
            icon = PaperIcons.MorphPlus,
            contentDescription = stringResource(R.string.new_note),
            tint = PaperPalette.PrimaryInk,
            modifier = Modifier.size(PaperTokens.IconLarge)
        )
    }
}

@Composable
internal fun SelectAllButton(allSelected: Boolean, onClick: () -> Unit) {
    PaperTapSurface(onClick = onClick, pressScale = 0.94f, modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(
            text = stringResource(if (allSelected) R.string.select_none else R.string.select_all),
            style = MaterialTheme.typography.titleSmall,
            color = PaperPalette.AccentTint
        )
    }
}
