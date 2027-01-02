// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.graphics.Color.HSVToColor
import android.graphics.Color.colorToHSV
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.ColorDot
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.pictures.SizeSlider
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

private const val LEAST_SEEN = 0.2f
private val Hues = (0..6).map { Color(HSVToColor(floatArrayOf(it * 60f % 360f, 1f, 1f))) }

internal fun tickOn(color: Color) = if (color.red * 0.3f + color.green * 0.6f + color.blue * 0.1f > 0.6f) Color(0xFF1E1D1A) else Color.White

@Composable
internal fun RowScope.WheelDot(
    color: Int?,
    isChosen: Boolean,
    onDropper: (() -> Unit)?,
    canFade: Boolean = false,
    onChoose: (Int) -> Unit
) {
    var isOpen by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(R.string.more_colors)
    val state = if (isChosen) stringResource(R.string.own_color_chosen) else ""
    val ring = PaperPalette.AccentTint
    Box(
        Modifier
            .weight(1f)
            .height(PaperTokens.Touch)
            .semantics {
                contentDescription = label
                if (isChosen) stateDescription = state
            }
            .paperPress { isOpen = true }
            .drawBehind {
                val dot = 16.dp.toPx()
                drawCircle(Brush.sweepGradient(Hues, center), dot)
                if (isChosen && color != null) {
                    drawCircle(Color(color), 10.dp.toPx())
                    drawCircle(ring, dot + 3.dp.toPx(), style = Stroke(2.dp.toPx()))
                } else {
                    drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center, dot), dot)
                }
            }
    )
    ColorSheet(isOpen, color ?: 0xFFD93025.toInt(), { isOpen = false }, onDropper, canFade) {
        isOpen = false
        onChoose(it)
    }
}

@Composable
private fun ColorSheet(isOpen: Boolean, start: Int, onClose: () -> Unit, onDropper: (() -> Unit)?, canFade: Boolean, onUse: (Int) -> Unit) {
    PaperMenuSheet(isOpen, onClose) {
        val first = remember { FloatArray(3).also { colorToHSV(start, it) } }
        var hue by remember { mutableFloatStateOf(first[0]) }
        var strength by remember { mutableFloatStateOf(first[1]) }
        var light by remember { mutableFloatStateOf(first[2]) }
        var seen by remember { mutableFloatStateOf(if (canFade) (start ushr 24) / 255f else 1f) }
        val color = HSVToColor((seen * 255).roundToInt(), floatArrayOf(hue.coerceIn(0f, 359.99f), strength, light))
        val own by AppSettings.ownColors.collectAsStateWithLifecycle()
        val edge = PaperPalette.ControlBorder
        Text(
            stringResource(R.string.more_colors),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
        )
        if (onDropper != null) PaperMenuRow(stringResource(R.string.dropper), PaperIcons.MorphDropper, onClick = {
            onClose()
            onDropper()
        })
        ColorWheel(hue, strength, light, { nextHue, nextStrength ->
            hue = nextHue
            strength = nextStrength
            if (light < 0.02f) light = 1f
        }, Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp).size(224.dp))
        SizeSlider(light, stringResource(R.string.color_light), edge, Color(color), Modifier.padding(horizontal = 16.dp)) { light = it }
        if (canFade) {
            Text(
                stringResource(R.string.see_through),
                style = MaterialTheme.typography.bodySmall,
                color = PaperPalette.MutedOliveTaupe,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp)
            )
            SizeSlider(
                1f - (seen - LEAST_SEEN) / (1f - LEAST_SEEN),
                stringResource(R.string.see_through),
                edge,
                Color(color),
                Modifier.padding(horizontal = 16.dp)
            ) {
                seen = ((1f - it * (1f - LEAST_SEEN)) * 10).roundToInt() / 10f
            }
        }
        if (own.isNotEmpty()) {
            Text(
                stringResource(R.string.own_colors),
                style = MaterialTheme.typography.bodySmall,
                color = PaperPalette.MutedOliveTaupe,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp)
            )
            Row(Modifier.padding(horizontal = 10.dp).fillMaxWidth()) {
                own.forEachIndexed { index, known ->
                    val name = stringResource(R.string.own_color, index + 1)
                    ColorDot(
                        Color(known),
                        false,
                        Modifier.semantics { contentDescription = name },
                        tick = tickOn(Color(known))
                    ) { onUse(known) }
                }
                repeat(AppSettings.MOST_OWN_COLORS - own.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)
        ) {
            Canvas(Modifier.size(40.dp)) {
                drawCircle(Color(color))
                drawCircle(edge, style = Stroke(1.dp.toPx()))
            }
            Spacer(Modifier.width(4.dp).weight(1f))
            PaperButton(onClick = onClose) { Text(stringResource(R.string.cancel)) }
            PaperButton(primary = true, onClick = { onUse(color) }) { Text(stringResource(R.string.use_color)) }
        }
    }
}

@Composable
internal fun ColorWheel(hue: Float, strength: Float, light: Float, onChange: (Float, Float) -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.color_wheel)
    val now = rememberUpdatedState(onChange)
    val strengthNow = rememberUpdatedState(strength)
    val edge = PaperPalette.ControlBorder
    Canvas(
        modifier
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun take(at: Offset) {
                        val x = at.x - size.width / 2f
                        val y = at.y - size.height / 2f
                        val angle = (atan2(y, x) * 180f / PI.toFloat() + 360f) % 360f
                        now.value(angle, (hypot(x, y) / (minOf(size.width, size.height) / 2f)).coerceIn(0f, 1f))
                    }
                    take(down.position)
                    down.consume()
                    do {
                        val moved = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        take(moved.position)
                        moved.consume()
                    } while (moved.pressed)
                }
            }
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(hue, 0f..360f)
                setProgress {
                    now.value(it.coerceIn(0f, 359f), strengthNow.value.coerceAtLeast(0.5f))
                    true
                }
            }
    ) {
        val radius = size.minDimension / 2f
        drawCircle(Brush.sweepGradient(Hues, center), radius)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center, radius), radius)
        drawCircle(Color.Black.copy(alpha = 1f - light), radius)
        drawCircle(edge, radius - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
        val angle = hue * PI.toFloat() / 180f
        val far = strength * (radius - 13.dp.toPx())
        val spot = Offset(center.x + cos(angle) * far, center.y + sin(angle) * far)
        drawCircle(Color.White, 13.dp.toPx(), spot)
        drawCircle(edge, 13.dp.toPx(), spot, style = Stroke(1.dp.toPx()))
        drawCircle(Color(HSVToColor(floatArrayOf(hue.coerceIn(0f, 359.99f), strength, light))), 10.dp.toPx(), spot)
    }
}
