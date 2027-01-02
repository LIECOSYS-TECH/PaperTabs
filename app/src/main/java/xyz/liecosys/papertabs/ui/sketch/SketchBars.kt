// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlin.math.sqrt
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.BLACK_INK
import xyz.liecosys.papertabs.data.sketch.BoardColors
import xyz.liecosys.papertabs.data.sketch.Dash
import xyz.liecosys.papertabs.data.sketch.Photo
import xyz.liecosys.papertabs.data.sketch.WHITE_INK
import xyz.liecosys.papertabs.data.sketch.shownColor
import xyz.liecosys.papertabs.ui.components.ColorDot
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PALE
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.PaperTapSurface
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperPress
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

internal enum class Panel { Color, Fill, Line, Order, Strength }

private fun nameSeen(seen: Int, name: Int) = when (seen or 0xFF000000.toInt()) {
    BLACK_INK -> R.string.ink_black
    WHITE_INK -> R.string.ink_white
    else -> name
}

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

internal fun after(dash: Dash) = Dash.entries[(dash.ordinal + 1) % Dash.entries.size]

@Composable
internal fun RowScope.SketchButton(
    icon: MorphIconData, label: String, isOn: Boolean = false, enabled: Boolean = true,
    tint: Color = PaperPalette.PrimaryInk, state: String? = null,
    isTool: Boolean = false, repeats: (() -> Unit)? = null, onClick: () -> Unit
) {
    val fill by fadingColor(
        if (isOn) PaperPalette.ChosenFill else PaperPalette.ChosenFill.copy(alpha = 0f),
        PaperMotion.fade(),
        label = "sketchFill"
    )
    PaperTapSurface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        color = fill,
        outer = Modifier.weight(1f).height(PaperTokens.Touch).padding(vertical = 4.dp)
            .then(if (isTool) Modifier.paperSelected(isOn) else Modifier)
            .then(if (repeats != null) Modifier.repeatsWhileHeld(enabled, repeats) else Modifier)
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
internal fun InkRow(
    session: SketchSession,
    chosen: Int?,
    isDark: Boolean,
    onDropper: () -> Unit = {},
    isTool: Boolean = false,
    canFade: Boolean = false,
    onChoose: (Int) -> Unit
) {
    val context = LocalContext.current
    val board = session.sketch.board
    val warning = PaperPalette.DeleteIconTint
    fun seen(color: Int) = shownColor(if (isTool) BoardColors.onBoard(color, board) else color, isDark)
    fun ring(color: Int) = if (isTool && chosen == color && BoardColors.isHardToSee(seen(color), session.seenBoard)) Modifier.drawBehind {
        drawCircle(warning, 21.dp.toPx(), style = Stroke(1.dp.toPx()))
    } else Modifier
    fun take(seen: Int) {
        val color = shownColor(seen, isDark)
        if (InkColors.none { (known, _) -> known == color }) AppSettings.keepOwnColor(context, seen)
        onChoose(color)
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
        InkColors.forEach { (color, name) ->
            val shown = Color(seen(color))
            ColorDot(
                shown,
                chosen == color,
                ring(color).paperSelected(chosen == color, stringResource(nameSeen(seen(color), name))),
                tick = tickOn(shown)
            ) { onChoose(color) }
        }
        val known = chosen?.takeIf { it != 0 }
        WheelDot(known?.let(::seen), known != null && InkColors.none { (color, _) -> color == known }, {
            onDropper()
            session.dropper = Dropper(::take)
        }.takeUnless { session.sketch.isEmpty }, canFade, ::take)
    }
}

private fun shareOf(value: Float, least: Float, most: Float) = sqrt(((value - least) / (most - least)).coerceIn(0f, 1f))

private fun valueOf(share: Float, least: Float, most: Float) = least + share * share * (most - least)

@Composable
internal fun SizeRow(
    value: Float, least: Float, most: Float, label: String, dot: Color?, dash: Dash? = null, onDash: () -> Unit = {},
    onDone: () -> Unit = {},
    sizes: List<Float> = emptyList(), sizeAt: Int = 0, onSize: (Int) -> Unit = {}, onChange: (Float) -> Unit
) {
    val ring = PaperPalette.PrimaryInk
    Row(
        Modifier.fillMaxWidth().padding(start = if (sizes.isEmpty()) 10.dp else 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        sizes.forEachIndexed { index, size ->
            SizeDot(size, dot ?: ring, index == sizeAt, stringResource(R.string.pen_size_number, index + 1)) { onSize(index) }
        }
        if (sizes.isEmpty()) Canvas(Modifier.size(40.dp)) {
            val radius = (value.dp.toPx() / if (dot == null) 1f else 2f).coerceIn(0.75.dp.toPx(), size.minDimension / 2f)
            if (dot == null) drawCircle(ring, radius, style = Stroke(1.5.dp.toPx())) else drawCircle(dot, radius)
        }
        SizeSlider(
            shareOf(value, least, most), label, PaperPalette.ControlBorder, PaperPalette.AccentTint,
            Modifier.weight(1f).padding(horizontal = 6.dp), onDone
        ) { onChange(valueOf(it, least, most)) }
        if (dash != null) {
            Row(Modifier.size(PaperTokens.Touch)) {
                SketchButton(dashIcon(dash), stringResource(R.string.line_style), state = stringResource(dashName(dash)), onClick = onDash)
            }
        }
    }
}

@Composable
private fun SizeDot(size: Float, color: Color, isOn: Boolean, label: String, onClick: () -> Unit) {
    val fill by fadingColor(
        if (isOn) PaperPalette.ChosenFill else PaperPalette.ChosenFill.copy(alpha = 0f),
        PaperMotion.fade(),
        label = "sizeFill"
    )
    val state = size.roundToInt().toString()
    Canvas(
        Modifier.size(
            width = 44.dp,
            height = PaperTokens.Touch
        ).paperSelected(isOn, label).semantics { stateDescription = state }.paperPress(
            role = Role.RadioButton,
            onClick = onClick
        )
    ) {
        drawCircle(fill, 19.dp.toPx())
        drawCircle(color, (size.dp.toPx() / 2f).coerceIn(1.dp.toPx(), 12.dp.toPx()))
    }
}

@Composable
internal fun SketchOptions(session: SketchSession, onFull: () -> Unit, onCrop: (Photo) -> Unit = {}, onSharePicked: () -> Unit = {}) {
    val resources = LocalResources.current
    val isDark = boardIsDark(session)
    AnimatedContent(
        targetState = session.tool.takeIf { session.dropper == null },
        transitionSpec = {
            (fadeIn(PaperMotion.fade()) togetherWith fadeOut(PaperMotion.fade())).using(SizeTransform { _, _ -> PaperMotion.move() })
        },
        label = "sketchOptions"
    ) { tool ->
        Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            when (tool) {
                SketchTool.Pen -> {
                    InkRow(session, SketchTools.color, isDark, isTool = true, canFade = true) { SketchTools.color = it }
                    SizeRow(
                        SketchTools.pen, SketchTools.THINNEST, SketchTools.THICKEST, stringResource(R.string.pen_size),
                        Color(toolColor(session, SketchTools.color, isDark)),
                        SketchTools.dash, { SketchTools.dash = after(SketchTools.dash) }, sizes = SketchTools.pens,
                        sizeAt = SketchTools.penAt, onSize = { SketchTools.penAt = it }
                    ) { SketchTools.pen = it }
                }
                SketchTool.Highlighter -> {
                    InkRow(session, SketchTools.markerColor, isDark) { SketchTools.markerColor = it }
                    SizeRow(
                        SketchTools.marker, SketchTools.THINNEST, SketchTools.THICKEST, stringResource(R.string.pen_size),
                        Color(shownColor(SketchTools.markerColor, isDark)).copy(alpha = 0.43f),
                        sizes = SketchTools.markers, sizeAt = SketchTools.markerAt,
                        onSize = { SketchTools.markerAt = it }
                    ) { SketchTools.marker = it }
                }
                SketchTool.Rubber -> {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(
                            start = 10.dp,
                            end = 4.dp,
                            top = 6.dp
                        ), horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            RubWay.Part to R.string.rub_part,
                            RubWay.Whole to R.string.rub_whole,
                            RubWay.Highlighter to R.string.rub_highlighter
                        ).forEach { (way, name) ->
                            PaperChip(stringResource(name), SketchTools.rubWay == way, { SketchTools.rubWay = way })
                        }
                        val label = stringResource(R.string.clear_board)
                        val canClear = session.sketch.items.any { !it.isLocked }
                        Text(
                            label, color = PaperPalette.DeleteIconTint.copy(alpha = if (canClear) 1f else PALE),
                            style = MaterialTheme.typography.labelLarge, maxLines = 1,
                            modifier = Modifier.paperPress(enabled = canClear) {
                                session.clear()
                                PaperSonarController.show(
                                    resources.getString(R.string.board_cleared),
                                    actionLabel = resources.getString(R.string.undo), onAction = { session.undo() },
                                    key = "clear"
                                )
                            }.padding(horizontal = 8.dp, vertical = 12.dp)
                        )
                    }
                    SizeRow(
                        SketchTools.rubber, SketchTools.SMALLEST_RUBBER, SketchTools.LARGEST_RUBBER,
                        stringResource(R.string.eraser_size), null
                    ) { SketchTools.rubber = it }
                }
                SketchTool.Type -> {
                    InkRow(session, SketchTools.textColor, isDark, isTool = true) { SketchTools.textColor = it }
                    SizeRow(
                        SketchTools.text, SketchTools.SMALLEST_TEXT, SketchTools.LARGEST_TEXT, stringResource(R.string.text_size),
                        Color(toolColor(session, SketchTools.textColor, isDark))
                    ) { SketchTools.text = it }
                    Hint(stringResource(R.string.type_hint))
                }
                SketchTool.Pick -> PickOptions(session, onFull, onCrop, onSharePicked)
                null -> Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 14.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.dropper_hint), style = MaterialTheme.typography.bodySmall,
                        color = PaperPalette.MutedOliveTaupe,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    PaperButton(onClick = { session.dropper = null }) { Text(stringResource(R.string.cancel)) }
                }
                SketchTool.Bucket -> {
                    InkRow(session, SketchTools.bucket, isDark, isTool = true, canFade = true) { SketchTools.bucket = it }
                    Hint(stringResource(R.string.bucket_hint))
                }
            }
        }
    }
}

private fun toolColor(session: SketchSession, color: Int, isDark: Boolean) =
    shownColor(BoardColors.onBoard(color, session.sketch.board), isDark)

@Composable
private fun Hint(text: String) = Text(
    text, style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe, modifier = Modifier.padding(
        start = 14.dp,
        end = 14.dp,
        bottom = 6.dp
    )
)
