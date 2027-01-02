// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.roundToInt
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.SketchClipboard
import xyz.liecosys.papertabs.data.sketch.SketchEdits
import xyz.liecosys.papertabs.data.sketch.SketchItem
import xyz.liecosys.papertabs.data.sketch.Words
import xyz.liecosys.papertabs.data.sketch.shownColor
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.pictures.SizeSlider
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val MOST_BUTTONS = 7

@Composable
internal fun PickOptions(session: SketchSession, onFull: () -> Unit, onCrop: (Photo) -> Unit, onSharePicked: () -> Unit) {
    val picked = session.picked
    var panel by remember { mutableStateOf<Panel?>(null) }
    if (picked.isEmpty()) {
        ChooseHint(session, onFull)
        return
    }
    val shapes = picked.filterIsInstance<Shape>()
    val lines = picked.filter { it.lineWidth != null }
    val inks = picked.mapNotNull { it.ink }
    val shown = panel?.takeIf {
        when (it) {
            Panel.Color -> inks.isNotEmpty()
            Panel.Fill -> shapes.isNotEmpty()
            Panel.Line -> lines.isNotEmpty()
            Panel.Order -> true
            Panel.Strength -> picked.any { it is Photo }
        }
    }
    AnimatedVisibility(
        shown != null,
        enter = expandVertically(PaperMotion.move(), Alignment.Bottom) + fadeIn(PaperMotion.fade()),
        exit = shrinkVertically(PaperMotion.move(), Alignment.Bottom) + fadeOut(PaperMotion.fade())
    ) {
        Column {
            PanelFor(shown, session, picked)
        }
    }
    val onlyPhoto = picked.singleOrNull() as? Photo
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        PaperChip(stringResource(R.string.add_to_choice), session.isAdding, { session.isAdding = !session.isAdding })
        if (onlyPhoto != null) PaperButton(onClick = { session.lockChosen(isAtBack = true) }) {
            Text(stringResource(R.string.back_and_lock), maxLines = 1)
        }
    }
    var showsMore by remember { mutableStateOf(false) }
    val only = picked.singleOrNull()
    val canWrite = only is Shape || only is Words
    val shownButtons = listOf(inks.isNotEmpty(), shapes.isNotEmpty(), lines.isNotEmpty(), canWrite).count { it } + 5
    val hasTurn = shownButtons <= MOST_BUTTONS
    val hasCopy = shownButtons - (if (hasTurn) 0 else 1) <= MOST_BUTTONS
    Row(Modifier.fillMaxWidth()) {
        fun toggle(next: Panel): () -> Unit = { panel = if (shown == next) null else next }
        if (inks.isNotEmpty()) {
            SketchButton(PaperIcons.MorphPalette, stringResource(R.string.color), shown == Panel.Color, onClick = toggle(Panel.Color))
        }
        if (shapes.isNotEmpty()) {
            SketchButton(PaperIcons.MorphDrop, stringResource(R.string.fill_shape), shown == Panel.Fill, onClick = toggle(Panel.Fill))
        }
        if (lines.isNotEmpty()) {
            SketchButton(PaperIcons.MorphLineDashed, stringResource(R.string.line_style), shown == Panel.Line, onClick = toggle(Panel.Line))
        }
        if (canWrite) SketchButton(PaperIcons.MorphLetter, stringResource(R.string.edit_text)) { session.edit(checkNotNull(only)) }
        if (hasCopy) SketchButton(PaperIcons.MorphClipboard, stringResource(R.string.copy)) { session.copyChosen() }
        SketchButton(PaperIcons.MorphOrder, stringResource(R.string.order), shown == Panel.Order, onClick = toggle(Panel.Order))
        if (hasTurn) SketchButton(PaperIcons.MorphTurn, stringResource(R.string.turn_90)) { session.turnChosen(PI / 2) }
        SketchButton(PaperIcons.MorphMore, stringResource(R.string.more_for_picked)) { showsMore = true }
        SketchButton(
            PaperIcons.MorphTrashIdle,
            stringResource(R.string.delete),
            tint = PaperPalette.DeleteIconTint
        ) { session.deleteChosen() }
    }
    PickedMenu(
        isOpen = showsMore,
        session = session,
        picked = picked,
        hasCopy = hasCopy,
        hasTurn = hasTurn,
        onClose = { showsMore = false },
        onFull = onFull,
        onCrop = onCrop,
        onStrength = { panel = Panel.Strength },
        onShare = onSharePicked
    )
}

@Composable
private fun ChooseHint(session: SketchSession, onFull: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.choose_hint), style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        if (session.sketch.items.any { !it.isLocked }) PaperButton(onClick = { session.chooseAll() }) {
            Text(stringResource(R.string.choose_all))
        }
        if (SketchClipboard.items.isNotEmpty()) PaperButton(onClick = { if (!session.paste()) onFull() }) {
            Text(stringResource(R.string.paste_drawing))
        }
    }
}

@Composable
private fun PanelFor(shown: Panel?, session: SketchSession, picked: List<SketchItem>) {
    val isDark = boardIsDark(session)
    val density = LocalDensity.current.density
    val shapes = picked.filterIsInstance<Shape>()
    val lines = picked.filter { it.lineWidth != null }
    val inks = picked.mapNotNull { it.ink }
    when (shown) {
        Panel.Color -> InkRow(session, inks.distinct().singleOrNull(), isDark) { session.colorChosen(it) }
        Panel.Fill -> {
            val fill = shapes.map { it.fill }.distinct().singleOrNull()
            val isSolid = shapes.any { it.isSolid }
            InkRow(session, fill?.takeIf { it != 0 }, isDark) { session.fillChosen(it, isSolid) }
            Row(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 6.dp)) {
                PaperChip(stringResource(R.string.fill_none), fill == 0, { session.fillChosen(0, isSolid) })
                if (fill != 0) {
                    val color = shapes.first { it.fill != 0 }.fill
                    PaperChip(
                        stringResource(R.string.fill_light),
                        !isSolid,
                        { session.fillChosen(fill ?: color, false) },
                        Modifier.padding(start = 6.dp)
                    )
                    PaperChip(
                        stringResource(R.string.fill_solid),
                        isSolid,
                        { session.fillChosen(fill ?: color, true) },
                        Modifier.padding(start = 6.dp)
                    )
                }
            }
        }
        Panel.Line -> {
            val scale = session.view?.scale ?: 1.0
            val width = (lines.first().lineWidth ?: 0.0) * scale / density
            val dashes = lines.mapNotNull { it.lineDash }
            SizeRow(
                width.toFloat().coerceIn(SketchTools.THINNEST, SketchTools.THICKEST), SketchTools.THINNEST, SketchTools.THICKEST,
                stringResource(R.string.pen_size), inks.firstOrNull()?.let { Color(shownColor(it, isDark)) } ?: PaperPalette.PrimaryInk,
                dashes.firstOrNull(), { dashes.firstOrNull()?.let { session.dashChosen(after(it)) } }, session::keepDraft
            ) { session.previewWidth(it, density) }
        }
        Panel.Order -> FlowRow(
            Modifier.fillMaxWidth().padding(
                horizontal = 12.dp,
                vertical = 6.dp
            ), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf<Pair<Int, (List<SketchItem>, Set<Long>) -> List<SketchItem>>>(
                R.string.to_front to SketchEdits::toFront, R.string.go_forward to SketchEdits::forward,
                R.string.go_backward to SketchEdits::backward, R.string.to_back to SketchEdits::toBack
            ).forEach { (name, edit) ->
                val next = remember(session.sketch.items, session.chosen) { session.orderedAs(edit) }
                PaperButton(onClick = { next?.let(session::commit) }, enabled = next != null) { Text(stringResource(name)) }
            }
        }
        Panel.Strength -> {
            val strength = (picked.first { it is Photo }).extra.strength / 255f
            Text(
                stringResource(R.string.see_through), style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp)
            )
            SizeSlider(
                ((1f - strength) / 0.8f).coerceIn(0f, 1f), stringResource(R.string.see_through),
                PaperPalette.ControlBorder, PaperPalette.AccentTint,
                Modifier.padding(horizontal = 16.dp), session::keepDraft
            ) { session.strengthChosen(((1f - it * 0.8f) * 255).roundToInt()) }
        }
        null -> Unit
    }
}

@Composable
private fun PickedMenu(
    isOpen: Boolean,
    session: SketchSession,
    picked: List<SketchItem>,
    hasCopy: Boolean,
    hasTurn: Boolean,
    onClose: () -> Unit,
    onFull: () -> Unit,
    onCrop: (Photo) -> Unit,
    onStrength: () -> Unit,
    onShare: () -> Unit
) {
    val onlyPhoto = picked.singleOrNull() as? Photo
    PaperMenuSheet(isOpen, onClose) {
        @Composable
        fun row(name: Int, icon: MorphIconData, enabled: Boolean = true, onClick: () -> Unit) =
            PaperMenuRow(stringResource(name), icon, enabled = enabled, onClick = {
                onClose()
                onClick()
            })
        if (!hasCopy) row(R.string.copy, PaperIcons.MorphClipboard) { session.copyChosen() }
        row(R.string.duplicate, PaperIcons.MorphDuplicate) { if (!session.duplicateChosen()) onFull() }
        row(R.string.cut_item, PaperIcons.MorphCut) { session.cutChosen() }
        if (!hasTurn) row(R.string.turn_90, PaperIcons.MorphTurn) { session.turnChosen(PI / 2) }
        row(R.string.flip_across, PaperIcons.MorphFlipAcross) { session.flipChosen(isAcross = true) }
        row(R.string.flip_down, PaperIcons.MorphFlipDown) { session.flipChosen(isAcross = false) }
        if (onlyPhoto != null) {
            row(R.string.crop_photo, PaperIcons.MorphCrop) { onCrop(onlyPhoto) }
            row(R.string.see_through, PaperIcons.MorphDrop, onClick = onStrength)
        }
        row(R.string.lock_item, PaperIcons.MorphLockClosed) { session.lockChosen() }
        val isGroup = picked.size > 1 && picked.map { it.extra.group }.distinct().singleOrNull()?.let { it != 0L } == true
        if (picked.size > 1) {
            row(if (isGroup) R.string.ungroup_items else R.string.group_items, PaperIcons.MorphGroup) { session.groupChosen() }
        }
        row(R.string.share_this, PaperIcons.MorphShare, onClick = onShare)
    }
}
