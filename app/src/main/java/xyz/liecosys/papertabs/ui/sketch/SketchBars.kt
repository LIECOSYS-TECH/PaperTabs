// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.sketch.BLACK_INK
import xyz.liecosys.papertabs.data.sketch.Dash
import xyz.liecosys.papertabs.data.sketch.Shape
import xyz.liecosys.papertabs.data.sketch.SketchClipboard
import xyz.liecosys.papertabs.data.sketch.WHITE_INK
import xyz.liecosys.papertabs.data.sketch.Words
import xyz.liecosys.papertabs.data.sketch.shownColor
import xyz.liecosys.papertabs.ui.components.ColorDot
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PALE
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperTapSurface
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperSelected
import xyz.liecosys.papertabs.ui.pictures.SizeSlider
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.fadingColor

private val InkColors = listOf(
    BLACK_INK to R.string.ink_black,
    WHITE_INK to R.string.ink_white,
    0xFFD93025.toInt() to R.string.ink_red,
    0xFF0B57D0.toInt() to R.string.ink_blue,
    0xFF188038.toInt() to R.string.ink_green,
    0xFFFBBC04.toInt() to R.string.ink_yellow
)

private enum class Panel { Color, Fill, Line }

private fun dashIcon(dash: Dash) = when (dash) {
    Dash.Solid -> PaperIcons.MorphLineSolid
    Dash.Dashed -> PaperIcons.MorphLineDashed
    Dash.Dotted -> PaperIcons.MorphLineDotted
}

private fun dashName(dash: Dash) = when (dash) {
    Dash.Solid -> R.string.line_solid
    Dash.Dashed -> R.string.line_dashed
    Dash.Dotted -> R.string.line_dotted
}

private fun after(dash: Dash) = Dash.entries[(dash.ordinal + 1) % Dash.entries.size]

@Composable
internal fun RowScope.SketchButton(
    icon: MorphIconData, label: String, isOn: Boolean = false, enabled: Boolean = true, tint: Color = PaperPalette.PrimaryInk, state: String? = null,
    isTool: Boolean = false, onClick: () -> Unit
) {
    val fill by fadingColor(if (isOn) PaperPalette.ChosenFill else PaperPalette.ChosenFill.copy(alpha = 0f), PaperMotion.fade(), label = "sketchFill")
    PaperTapSurface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        color = fill,
        outer = Modifier.weight(1f).height(PaperTokens.Touch).padding(vertical = 4.dp)
            .then(if (isTool) Modifier.paperSelected(isOn) else Modifier)
            .semantics { if (state != null) stateDescription = state },
        modifier = Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 2.dp)
    ) {
        MorphIcon(
            icon, contentDescription = label, tint = (if (isOn) PaperPalette.AccentTint else tint).copy(alpha = if (enabled) 1f else PALE),
            modifier = Modifier.size(PaperTokens.IconMedium)
        )
    }
}

@Composable
internal fun InkRow(session: SketchSession, chosen: Int?, isDark: Boolean, onDropper: () -> Unit = {}, onChoose: (Int) -> Unit) {
    val context = LocalContext.current
    fun take(seen: Int) {
        val color = shownColor(seen, isDark)
        if (InkColors.none { (known, _) -> known == color }) FontStyleStore.keepOwnColor(context, seen)
        onChoose(color)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
        InkColors.forEach { (color, name) ->
            val shown = Color(shownColor(color, isDark))
            ColorDot(shown, chosen == color, Modifier.paperSelected(chosen == color, stringResource(name)), tick = tickOn(shown)) { onChoose(color) }
        }
        val known = chosen?.takeIf { it != 0 }
        WheelDot(known?.let { shownColor(it, isDark) }, known != null && InkColors.none { (color, _) -> color == known }, {
            onDropper()
            session.dropper = Dropper(::take)
        }.takeUnless { session.sketch.isEmpty }, ::take)
    }
}

private fun shareOf(value: Float, least: Float, most: Float) = sqrt(((value - least) / (most - least)).coerceIn(0f, 1f))

private fun valueOf(share: Float, least: Float, most: Float) = least + share * share * (most - least)

@Composable
private fun SizeRow(value: Float, least: Float, most: Float, label: String, dot: Color?, dash: Dash? = null, onDash: () -> Unit = {}, onDone: () -> Unit = {}, onChange: (Float) -> Unit) {
    val ring = PaperPalette.PrimaryInk
    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(40.dp)) {
            val radius = (value.dp.toPx() / if (dot == null) 1f else 2f).coerceIn(0.75.dp.toPx(), size.minDimension / 2f)
            if (dot == null) drawCircle(ring, radius, style = Stroke(1.5.dp.toPx())) else drawCircle(dot, radius)
        }
        SizeSlider(
            shareOf(value, least, most), label, PaperPalette.ControlBorder, PaperPalette.AccentTint, Modifier.weight(1f).padding(horizontal = 6.dp), onDone
        ) { onChange(valueOf(it, least, most)) }
        if (dash != null) {
            Row(Modifier.size(PaperTokens.Touch)) {
                SketchButton(dashIcon(dash), stringResource(R.string.line_style), state = stringResource(dashName(dash)), onClick = onDash)
            }
        }
    }
}

@Composable
internal fun SketchOptions(session: SketchSession, onFull: () -> Unit) {
    val isDark = boardIsDark(session)
    AnimatedContent(
        targetState = session.tool.takeIf { session.dropper == null },
        transitionSpec = { (fadeIn(PaperMotion.fade()) togetherWith fadeOut(PaperMotion.fade())).using(SizeTransform { _, _ -> PaperMotion.move() }) },
        label = "sketchOptions"
    ) { tool ->
        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            when (tool) {
                SketchTool.Pen -> {
                    InkRow(session, SketchTools.color, isDark) { SketchTools.color = it }
                    SizeRow(
                        SketchTools.pen, SketchTools.THINNEST, SketchTools.THICKEST, stringResource(R.string.pen_size), Color(shownColor(SketchTools.color, isDark)),
                        SketchTools.dash, { SketchTools.dash = after(SketchTools.dash) }
                    ) { SketchTools.pen = it }
                }
                SketchTool.Highlighter -> {
                    InkRow(session, SketchTools.markerColor, isDark) { SketchTools.markerColor = it }
                    SizeRow(
                        SketchTools.marker, SketchTools.THINNEST, SketchTools.THICKEST, stringResource(R.string.pen_size),
                        Color(shownColor(SketchTools.markerColor, isDark)).copy(alpha = 0.43f)
                    ) { SketchTools.marker = it }
                }
                SketchTool.Rubber -> SizeRow(
                    SketchTools.rubber, SketchTools.SMALLEST_RUBBER, SketchTools.LARGEST_RUBBER, stringResource(R.string.eraser_size), null
                ) { SketchTools.rubber = it }
                SketchTool.Type -> {
                    InkRow(session, SketchTools.color, isDark) { SketchTools.color = it }
                    SizeRow(
                        SketchTools.text, SketchTools.SMALLEST_TEXT, SketchTools.LARGEST_TEXT, stringResource(R.string.text_size),
                        Color(shownColor(SketchTools.color, isDark))
                    ) { SketchTools.text = it }
                    Hint(stringResource(R.string.type_hint))
                }
                SketchTool.Pick -> PickOptions(session, onFull)
                null -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.dropper_hint), style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    PaperButton(onClick = { session.dropper = null }) { Text(stringResource(R.string.cancel)) }
                }
                SketchTool.Bucket -> {
                    InkRow(session, SketchTools.bucket, isDark) { SketchTools.bucket = it }
                    Hint(stringResource(R.string.bucket_hint))
                }
            }
        }
    }
}

@Composable
private fun Hint(text: String) = Text(
    text, style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 6.dp)
)

@Composable
private fun PickOptions(session: SketchSession, onFull: () -> Unit) {
    val picked = session.picked
    val isDark = boardIsDark(session)
    var panel by remember { mutableStateOf<Panel?>(null) }
    if (picked.isEmpty()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.choose_hint), style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe,
                modifier = Modifier.weight(1f).padding(end = 8.dp)
            )
            if (SketchClipboard.items.isNotEmpty()) PaperButton(onClick = { if (!session.paste()) onFull() }) { Text(stringResource(R.string.paste_drawing)) }
        }
        return
    }
    val density = LocalDensity.current.density
    val shapes = picked.filterIsInstance<Shape>()
    val lines = picked.filter { it.lineWidth != null }
    val inks = picked.mapNotNull { it.ink }
    val shown = panel?.takeIf {
        when (it) {
            Panel.Color -> inks.isNotEmpty()
            Panel.Fill -> shapes.isNotEmpty()
            Panel.Line -> lines.isNotEmpty()
        }
    }
    AnimatedVisibility(
        shown != null,
        enter = expandVertically(PaperMotion.move(), Alignment.Bottom) + fadeIn(PaperMotion.fade()),
        exit = shrinkVertically(PaperMotion.move(), Alignment.Bottom) + fadeOut(PaperMotion.fade())
    ) {
        Column {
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
                            PaperChip(stringResource(R.string.fill_light), !isSolid, { session.fillChosen(fill ?: color, false) }, Modifier.padding(start = 6.dp))
                            PaperChip(stringResource(R.string.fill_solid), isSolid, { session.fillChosen(fill ?: color, true) }, Modifier.padding(start = 6.dp))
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
                null -> Unit
            }
        }
    }
    Row(Modifier.fillMaxWidth()) {
        fun toggle(next: Panel): () -> Unit = { panel = if (shown == next) null else next }
        if (inks.isNotEmpty()) SketchButton(PaperIcons.MorphPalette, stringResource(R.string.color), shown == Panel.Color, onClick = toggle(Panel.Color))
        if (shapes.isNotEmpty()) SketchButton(PaperIcons.MorphDrop, stringResource(R.string.fill_shape), shown == Panel.Fill, onClick = toggle(Panel.Fill))
        if (lines.isNotEmpty()) SketchButton(PaperIcons.MorphLineDashed, stringResource(R.string.line_style), shown == Panel.Line, onClick = toggle(Panel.Line))
        val only = picked.singleOrNull()
        if (only is Shape || only is Words) SketchButton(PaperIcons.MorphLetter, stringResource(R.string.edit_text)) { session.edit(only) }
        SketchButton(PaperIcons.MorphClipboard, stringResource(R.string.copy)) { session.copyChosen() }
        SketchButton(PaperIcons.MorphDuplicate, stringResource(R.string.duplicate)) { if (!session.duplicateChosen()) onFull() }
        SketchButton(PaperIcons.MorphTrashIdle, stringResource(R.string.delete), tint = PaperPalette.DeleteIconTint) { session.deleteChosen() }
    }
}
