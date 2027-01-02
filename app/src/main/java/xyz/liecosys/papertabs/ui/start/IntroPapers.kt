// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperCheckbox
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.TapeStrip
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.voice.VoiceWave
import xyz.liecosys.papertabs.ui.voice.playGlyph

private const val CIPHER = "x7#Qm9%Lv2&Rz8@Kt4*Wd6+Hn3=Jp5?Bs1"

@Composable
internal fun Paper(
    color: Color,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    hasTape: Boolean = true,
    hasHandle: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(modifier.size(width, height), contentAlignment = Alignment.TopCenter) {
        val shape = RoundedCornerShape(PaperTokens.CornerLarge)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .shadow(7.dp, shape)
                .background(color, shape)
                .paperBorder(1.dp, PaperPalette.CardBorder, shape)
                .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            content = content
        )
        if (hasTape) TapeStrip(Modifier.offset(y = (-7).dp))
        if (hasHandle) MorphIcon(
            PaperIcons.MorphDrag,
            null,
            tint = PaperPalette.MutedOliveTaupe,
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 13.dp, end = 10.dp).size(18.dp)
        )
    }
}

@Composable
internal fun Title(@StringRes words: Int) =
    Text(stringResource(words), style = MaterialTheme.typography.titleSmall, color = PaperPalette.PrimaryInk, maxLines = 1)

@Composable
internal fun Words(words: String, isDone: Boolean = false) = Text(
    words,
    style = MaterialTheme.typography.bodySmall,
    color = if (isDone) PaperPalette.CheckedTextInk else PaperPalette.PrimaryInk,
    maxLines = 1,
    softWrap = false
)

@Composable
internal fun Task(@StringRes words: Int, isDone: Boolean) = Row(
    horizontalArrangement = Arrangement.spacedBy(7.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    PaperCheckbox(isDone, null, boxSize = 15.dp)
    Words(stringResource(words), isDone)
}

@Composable
internal fun Landscape(modifier: Modifier = Modifier) {
    val sky = if (PaperPalette.isDarkMode) Color(0xFF24476B) to Color(0xFF7A5570) else Color(0xFF9CCBF2) to Color(0xFFFFE3C2)
    val sun = if (PaperPalette.isDarkMode) Color(0xFFF5E6B8) else Color(0xFFFFC94D)
    val far = if (PaperPalette.isDarkMode) Color(0xFF3A5D72) else Color(0xFF8DB7C9)
    val near = if (PaperPalette.isDarkMode) Color(0xFF1F5A47) else Color(0xFF6DB58C)
    val front = if (PaperPalette.isDarkMode) Color(0xFF123F31) else Color(0xFF3F8F68)
    Canvas(modifier.clip(RoundedCornerShape(PaperTokens.CornerMedium))) {
        val w = size.width
        val h = size.height
        drawRect(Brush.verticalGradient(listOf(sky.first, sky.second)))
        drawCircle(sun.copy(alpha = 0.3f), h * 0.24f, Offset(w * 0.72f, h * 0.34f))
        drawCircle(sun, h * 0.15f, Offset(w * 0.72f, h * 0.34f))
        drawPath(Path().apply {
            moveTo(0f, h * 0.7f)
            lineTo(w * 0.24f, h * 0.3f)
            lineTo(w * 0.42f, h * 0.58f)
            lineTo(w * 0.56f, h * 0.42f)
            lineTo(w, h * 0.82f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }, far)
        drawPath(Path().apply {
            moveTo(0f, h * 0.74f)
            cubicTo(w * 0.3f, h * 0.56f, w * 0.5f, h * 0.9f, w, h * 0.64f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }, near)
        drawPath(Path().apply {
            moveTo(0f, h * 0.94f)
            cubicTo(w * 0.35f, h * 0.76f, w * 0.7f, h * 1.02f, w, h * 0.84f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        }, front)
    }
}

private const val STALKS = 2

private fun flower(): List<Path> = buildList {
    add(Path().apply {
        moveTo(50f, 98f)
        cubicTo(48f, 84f, 52f, 74f, 50f, 62f)
    })
    add(Path().apply {
        moveTo(50f, 88f)
        cubicTo(64f, 88f, 72f, 80f, 74f, 70f)
        cubicTo(62f, 70f, 52f, 76f, 50f, 88f)
    })
    repeat(6) { petal ->
        val angle = Math.toRadians(petal * 60.0 - 90.0)
        fun x(reach: Float, turn: Double) = 50f + reach * cos(angle + turn).toFloat()
        fun y(reach: Float, turn: Double) = 32f + reach * sin(angle + turn).toFloat()
        add(Path().apply {
            moveTo(x(7f, -0.3), y(7f, -0.3))
            cubicTo(x(38f, -0.55), y(38f, -0.55), x(38f, 0.55), y(38f, 0.55), x(7f, 0.3), y(7f, 0.3))
        })
    }
}

@Composable
internal fun Drawing(show: Show, from: Float, to: Float, modifier: Modifier = Modifier) {
    val stalk = PaperPalette.ChecklistActiveTint
    val petals = PaperPalette.DeleteIconTint
    val parts = remember { flower() }
    val measure = remember { PathMeasure() }
    val drawn = remember { Path() }
    Canvas(modifier) {
        val share = show.at(from, to) * parts.size
        val step = size.minDimension / 100f
        withTransform({
            translate((size.width - 100f * step) / 2f, (size.height - 100f * step) / 2f)
            scale(step, step, Offset.Zero)
        }) {
            parts.forEachIndexed { i, part ->
                val here = (share - i).coerceIn(0f, 1f)
                if (here <= 0f) return@forEachIndexed
                drawn.reset()
                measure.setPath(part, false)
                measure.getSegment(0f, measure.length * here, drawn, true)
                drawPath(drawn, if (i < STALKS) stalk else petals, style = Stroke(4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
internal fun Voice(show: Show, from: Float, to: Float, modifier: Modifier = Modifier) = Row(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    val ink = PaperPalette.PrimaryInk
    val paper = PaperPalette.SurfaceCard
    Canvas(Modifier.size(30.dp)) {
        drawCircle(ink)
        val glyph = show.at(from - 0.05f, from + 0.05f) - show.at(to - 0.05f, to + 0.05f)
        playGlyph(glyph.coerceIn(0f, 1f), size.minDimension * 0.24f, paper)
    }
    VoiceWave(WAVE, 0f, "", Modifier.weight(1f).height(26.dp), shown = { show.at(from, to) })
}

internal fun DrawScope.finger(at: Offset, seen: Float, size: Float, ink: Color) {
    if (seen <= 0f) return
    drawCircle(ink.copy(alpha = 0.16f * seen), 21.dp.toPx() * size, at)
    drawCircle(ink.copy(alpha = 0.34f * seen), 13.dp.toPx() * size, at)
}

internal const val PLUS_X = 67
internal const val PLUS_Y = -69

@Composable
internal fun BoardOnHome(show: Show, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = modifier
            .size(180.dp, 82.dp)
            .shadow(5.dp, shape)
            .background(PaperPalette.BoardCanvas, shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Title(R.string.app_name) }
            listOf(PaperIcons.MorphMic, PaperIcons.MorphPlus).forEach { icon ->
                Box(Modifier.size(26.dp).background(PaperPalette.FabBackground, CircleShape), contentAlignment = Alignment.Center) {
                    MorphIcon(icon, null, tint = PaperPalette.PrimaryInk, modifier = Modifier.size(14.dp))
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().background(
                PaperPalette.PastelSwatches[1].color,
                RoundedCornerShape(10.dp)
            ).padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f)) { Words(stringResource(R.string.scene_shopping)) }
            val done = if (show.passed(0.24f)) 2 else if (show.passed(0.16f)) 1 else 0
            Text(
                stringResource(R.string.boxes_done, done, 2),
                style = MaterialTheme.typography.labelSmall,
                color = PaperPalette.MutedOliveTaupe
            )
        }
    }
}

@Composable
internal fun QuickNote(show: Show, modifier: Modifier = Modifier) {
    val title = stringResource(R.string.scene_gift)
    val line = stringResource(R.string.scene_gift_line)
    val titled by remember(show, title) { derivedStateOf { title.take((title.length * show.at(0.66f, 0.77f)).roundToInt()) } }
    val lined by remember(show, line) { derivedStateOf { line.take((line.length * show.at(0.79f, 0.97f)).roundToInt()) } }
    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .shadow(10.dp, shape)
            .background(PaperPalette.PastelSwatches[3].color, shape)
            .paperBorder(1.dp, PaperPalette.CardBorder, shape)
            .padding(start = 14.dp, end = 14.dp, top = 7.dp, bottom = 11.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.align(Alignment.CenterHorizontally).size(26.dp, 3.dp).background(PaperPalette.SheetHandle, CircleShape))
        Text(stringResource(R.string.quick_capture_name), style = MaterialTheme.typography.labelSmall, color = PaperPalette.MutedOliveTaupe)
        Text(
            titled.ifEmpty { stringResource(R.string.title_placeholder) },
            style = MaterialTheme.typography.titleSmall,
            color = if (titled.isEmpty()) PaperPalette.TitlePlaceholderInk else PaperPalette.PrimaryInk,
            maxLines = 1
        )
        Box(
            Modifier.fillMaxWidth().background(
                PaperPalette.NoteWell,
                RoundedCornerShape(12.dp)
            ).padding(horizontal = 10.dp, vertical = 6.dp)
        ) { Words(lined) }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(PaperPalette.FabBackground, CircleShape)
                .paperBorder(1.dp, PaperPalette.AccentTint, CircleShape)
                .padding(vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) { Text(stringResource(R.string.save), style = MaterialTheme.typography.labelMedium, color = PaperPalette.PrimaryInk) }
    }
}

private fun cipher(words: String, share: Float, line: Int): String {
    val hidden = (words.length * share).toInt()
    return buildString {
        words.forEachIndexed { i, letter -> append(if (i < hidden) CIPHER[(i * 7 + line * 11) % CIPHER.length] else letter) }
    }
}

@Composable
internal fun Secret(show: Show, @StringRes words: Int, line: Int) {
    val plain = stringResource(words)
    val shown by remember(show, plain) { derivedStateOf { cipher(plain, show.at(0.42f + line * 0.07f, 0.62f + line * 0.07f), line) } }
    Text(
        shown,
        style = MaterialTheme.typography.bodyMedium,
        color = PaperPalette.PrimaryInk,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier.fillMaxWidth().background(PaperPalette.NoteWell, CircleShape).padding(horizontal = 14.dp, vertical = 7.dp)
    )
}
