// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.ui.components.BarHeight
import xyz.liecosys.papertabs.ui.components.ColorDots
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PALE
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperMenuLine
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.PaperTapSurface
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.momentText
import xyz.liecosys.papertabs.ui.components.paperBarSurface
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.fadingColor

internal val LOCK_IN_TOOLBAR = 372.dp
internal val LOW_WINDOW = 480.dp

@Composable
internal fun EditorTopRow(
    onBack: () -> Unit,
    onMore: (() -> Unit)?,
    moreButton: Modifier = Modifier,
    status: @Composable RowScope.() -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = PaperTokens.Space2, vertical = PaperTokens.Space1),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PaperRoundButton(PaperIcons.MorphBackArrow, stringResource(R.string.back), onBack, well = PaperPalette.NoteWell)
        Row(
            modifier = Modifier.weight(1f).padding(horizontal = PaperTokens.Space2),
            horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space2, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            content = status
        )
        if (onMore == null) {
            Box(Modifier.size(PaperTokens.Touch))
        } else {
            PaperRoundButton(PaperIcons.MorphMore, stringResource(R.string.more_options), onMore, moreButton, well = PaperPalette.NoteWell)
        }
    }
}

@Composable
internal fun RowScope.EditedLabel(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = PaperPalette.MutedOliveTaupe,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false).paperPress(onClick = onClick).padding(PaperTokens.Space2)
    )
}

@Composable
internal fun RowScope.SaveWarning(text: String, action: String, onAction: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = PaperPalette.DeleteIconTint,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f, fill = false)
    )
    PaperButton(onClick = onAction, well = PaperPalette.NoteWell) { Text(action) }
}

internal class ToolbarActions(
    val undo: () -> Unit,
    val redo: () -> Unit,
    val changeLineType: () -> Unit,
    val showColors: () -> Unit,
    val chooseColor: (String) -> Unit,
    val openReminder: () -> Unit,
    val togglePin: () -> Unit,
    val toggleLock: () -> Unit,
    val addPicture: () -> Unit
)

@Composable
internal fun EditorToolbar(
    state: NoteEditorUiState,
    lineType: String?,
    showsColors: Boolean,
    showsLock: Boolean,
    actions: ToolbarActions,
    onHeight: (Dp) -> Unit
) {
    val density = LocalDensity.current
    val gap = WindowInsets(bottom = PaperTokens.Space2)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars.add(gap)).only(WindowInsetsSides.Bottom))
            .padding(start = PaperTokens.Space3, end = PaperTokens.Space3, top = PaperTokens.Space1),
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .onSizeChanged { onHeight(with(density) { it.height.toDp() } + PaperTokens.Space2) }
                .paperBarSurface(RoundedCornerShape(BarHeight / 2))
                .padding(horizontal = 10.dp)
        ) {
            AnimatedVisibility(
                visible = showsColors,
                enter = expandVertically(PaperMotion.move(), Alignment.Bottom) + fadeIn(PaperMotion.fade()),
                exit = shrinkVertically(PaperMotion.move(), Alignment.Bottom) + fadeOut(PaperMotion.fade())
            ) {
                ColorDots(
                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 14.dp, bottom = 6.dp),
                    isChosen = { it.storedKey.equals(state.colorHex, ignoreCase = true) },
                    onChoose = { actions.chooseColor(it.storedKey) }
                )
            }
            Row(modifier = Modifier.fillMaxWidth().height(PaperTokens.Touch), verticalAlignment = Alignment.CenterVertically) {
                Tool(PaperIcons.MorphUndoArrow, stringResource(R.string.undo), actions.undo, enabled = state.canUndo)
                Tool(PaperIcons.MorphRedoArrow, stringResource(R.string.redo), actions.redo, enabled = state.canRedo)
                Tool(
                    icon = lineTypeIcon(lineType),
                    label = stringResource(R.string.line_type),
                    onClick = actions.changeLineType,
                    enabled = lineType != null,
                    state = lineType?.let { stringResource(lineTypeName(it)) },
                    clickLabel = stringResource(R.string.change)
                )
                Tool(PaperIcons.MorphPicture, stringResource(R.string.add_to_note), actions.addPicture)
                Tool(PaperIcons.MorphPalette, stringResource(R.string.color), actions.showColors, isOn = showsColors)
                Tool(
                    icon = if (state.reminderAt != null) PaperIcons.MorphBellActive else PaperIcons.MorphBell,
                    label = stringResource(R.string.reminder),
                    onClick = actions.openReminder,
                    isOn = state.reminderAt != null,
                    state = state.reminderAt?.let { stringResource(R.string.reminder_set_for, momentText(LocalContext.current, it)) }
                )
                Tool(
                    icon = if (state.isPinned) PaperIcons.MorphPinOn else PaperIcons.MorphPinOff,
                    label = stringResource(if (state.isPinned) R.string.unpin_note else R.string.pin_note),
                    onClick = actions.togglePin,
                    isOn = state.isPinned
                )
                if (showsLock) {
                    Tool(
                        icon = if (state.isLocked) PaperIcons.MorphLockClosed else PaperIcons.MorphLockOpen,
                        label = stringResource(if (state.isLocked) R.string.unlock_note else R.string.lock_note),
                        onClick = actions.toggleLock,
                        isOn = state.isLocked
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.Tool(
    icon: MorphIconData,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    isOn: Boolean = false,
    state: String? = null,
    clickLabel: String? = null
) {
    val fill by fadingColor(
        if (isOn) PaperPalette.ChosenFill else PaperPalette.ChosenFill.copy(alpha = 0f), PaperMotion.fade(), label = "toolFill"
    )
    val seen = animateFloatAsState(if (enabled) 1f else PALE, PaperMotion.fade(), label = "toolSeen")
    PaperTapSurface(
        onClick = onClick,
        enabled = enabled,
        onClickLabel = clickLabel,
        shape = RoundedCornerShape(50),
        color = fill,
        outer = Modifier.semantics {
            if (state != null) stateDescription = state
        }.weight(1f).height(PaperTokens.Touch).padding(vertical = 5.dp),
        modifier = Modifier.fillMaxWidth().height(38.dp).padding(horizontal = 2.dp).graphicsLayer { alpha = seen.value }
    ) {
        MorphIcon(
            icon,
            contentDescription = label,
            tint = if (isOn) PaperPalette.AccentTint else PaperPalette.PrimaryInk,
            modifier = Modifier.size(PaperTokens.IconMedium)
        )
    }
}

internal fun lineTypeName(lineType: String): Int = when (lineType) {
    NoteLineEntity.TYPE_CHECKBOX -> R.string.line_checklist
    NoteLineEntity.TYPE_BULLET -> R.string.line_bullets
    NoteLineEntity.TYPE_NUMBER -> R.string.line_numbers
    NoteLineEntity.TYPE_HEADING -> R.string.line_heading
    else -> R.string.line_text
}

internal fun lineTypeIcon(lineType: String?): MorphIconData = when (lineType) {
    NoteLineEntity.TYPE_CHECKBOX -> PaperIcons.MorphChecklistOn
    NoteLineEntity.TYPE_BULLET -> PaperIcons.MorphBulletList
    NoteLineEntity.TYPE_NUMBER -> PaperIcons.MorphNumberList
    NoteLineEntity.TYPE_HEADING -> PaperIcons.MorphHeading
    else -> PaperIcons.MorphChecklistOff
}

private val LINE_TYPES = listOf(
    NoteLineEntity.TYPE_CHECKBOX,
    NoteLineEntity.TYPE_BULLET,
    NoteLineEntity.TYPE_NUMBER,
    NoteLineEntity.TYPE_TEXT,
    NoteLineEntity.TYPE_HEADING
)

@Composable
internal fun LineMenuRows(
    lineType: String?,
    onType: (String) -> Unit,
    onDelete: () -> Unit,
    allRows: Boolean? = null,
    onAllRows: (Boolean) -> Unit = {},
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onMoveIn: (() -> Unit)? = null,
    onMoveOut: (() -> Unit)? = null
) {
    LINE_TYPES.forEach { type ->
        PaperMenuRow(
            text = stringResource(lineTypeName(type)),
            icon = if (type == NoteLineEntity.TYPE_TEXT) PaperIcons.MorphTextPage else lineTypeIcon(type),
            onClick = { onType(type) },
            modifier = Modifier.semantics { selected = type == lineType },
            tint = if (type == lineType) PaperPalette.AccentTint else PaperPalette.PrimaryInk
        )
    }
    PaperMenuLine()
    if (allRows != null) {
        PaperMenuRow(
            text = stringResource(R.string.change_all_rows),
            icon = if (allRows) PaperIcons.MorphTickCheck else PaperIcons.MorphTickDash,
            onClick = { onAllRows(!allRows) },
            modifier = Modifier.semantics { toggleableState = ToggleableState(allRows) },
            tint = if (allRows) PaperPalette.AccentTint else PaperPalette.PrimaryInk
        )
    }
    if (onMoveIn != null) PaperMenuRow(stringResource(R.string.move_in), PaperIcons.MorphMoveIn, onMoveIn)
    if (onMoveOut != null) PaperMenuRow(stringResource(R.string.move_out), PaperIcons.MorphMoveOut, onMoveOut)
    if (onMoveUp != null || onMoveDown != null) {
        PaperMenuRow(stringResource(R.string.move_up), PaperIcons.MorphArrowUp, { onMoveUp?.invoke() }, enabled = onMoveUp != null)
        PaperMenuRow(stringResource(R.string.move_down), PaperIcons.MorphArrowDown, { onMoveDown?.invoke() }, enabled = onMoveDown != null)
    }
    PaperMenuRow(stringResource(R.string.delete_line), PaperIcons.MorphTrashIdle, onDelete, tint = PaperPalette.DeleteIconTint)
}

internal class EditorMenuActions(
    val toggleLock: () -> Unit,
    val find: () -> Unit,
    val move: () -> Unit,
    val share: () -> Unit,
    val destruct: () -> Unit,
    val duplicate: () -> Unit,
    val info: () -> Unit,
    val keep: (() -> Unit)?,
    val stopKeeping: (() -> Unit)?,
    val delete: () -> Unit
)

@Composable
internal fun EditorMenuRows(state: NoteEditorUiState, showsLock: Boolean, hasText: Boolean, actions: EditorMenuActions) {
    if (showsLock) {
        PaperMenuRow(
            text = stringResource(if (state.isLocked) R.string.unlock_note else R.string.lock_note),
            icon = if (state.isLocked) PaperIcons.MorphLockClosed else PaperIcons.MorphLockOpen,
            onClick = actions.toggleLock
        )
    }
    PaperMenuRow(stringResource(R.string.find_in_note), PaperIcons.MorphSearch, actions.find, enabled = hasText)
    PaperMenuRow(stringResource(R.string.move_to_folder), PaperIcons.MorphFolder, actions.move)
    PaperMenuRow(stringResource(R.string.share_or_export), PaperIcons.MorphShare, actions.share, enabled = hasText)
    PaperMenuRow(
        text = stringResource(R.string.self_destruct_timer),
        icon = PaperIcons.MorphFuse,
        onClick = actions.destruct,
        tint = if (state.destructAt != null) PaperPalette.DeleteIconTint else PaperPalette.PrimaryInk
    )
    actions.keep?.let { PaperMenuRow(stringResource(R.string.keep_in_notifications), PaperIcons.MorphBell, it) }
    actions.stopKeeping?.let { PaperMenuRow(stringResource(R.string.remove_from_notifications), PaperIcons.MorphBellActive, it) }
    PaperMenuRow(stringResource(R.string.duplicate), PaperIcons.MorphDuplicate, actions.duplicate)
    PaperMenuRow(stringResource(R.string.note_info), PaperIcons.MorphInfoCircle, actions.info)
    PaperMenuLine()
    PaperMenuRow(stringResource(R.string.delete_note), PaperIcons.MorphTrashIdle, actions.delete, tint = PaperPalette.DeleteIconTint)
}

@Composable
internal fun ShareMenuRows(onText: () -> Unit, onCopy: () -> Unit, onPicture: () -> Unit, onMarkdown: () -> Unit, onPlainText: () -> Unit) {
    PaperMenuRow(stringResource(R.string.share_text), PaperIcons.MorphShare, onText)
    PaperMenuRow(stringResource(R.string.copy_text), PaperIcons.MorphDuplicate, onCopy)
    PaperMenuRow(stringResource(R.string.share_picture), PaperIcons.MorphPicture, onPicture)
    PaperMenuRow(stringResource(R.string.save_markdown), PaperIcons.MorphExportFile, onMarkdown)
    PaperMenuRow(stringResource(R.string.save_plain_text), PaperIcons.MorphTextPage, onPlainText)
}
