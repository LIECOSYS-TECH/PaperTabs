// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.pictures

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp

@Composable
internal fun SizeSlider(
    share: Float,
    label: String,
    track: Color,
    knob: Color,
    modifier: Modifier = Modifier,
    onDone: () -> Unit = {},
    onChange: (Float) -> Unit
) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val edge = 14.dp.toPx()
                    fun take(x: Float) = change(((x - edge) / (size.width - 2 * edge)).coerceIn(0f, 1f))
                    take(down.position.x)
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        val moved = event.changes.firstOrNull { it.id == down.id } ?: break
                        take(moved.position.x)
                        moved.consume()
                    } while (moved.pressed)
                    done()
                }
            }
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(share, 0f..1f)
                setProgress {
                    change(it.coerceIn(0f, 1f))
                    done()
                    true
                }
            }
    ) {
        val edge = 14.dp.toPx()
        val tall = 6.dp.toPx()
        val at = edge + share * (size.width - 2 * edge)
        val top = center.y - tall / 2f
        drawRoundRect(track, Offset(edge, top), Size(size.width - 2 * edge, tall), CornerRadius(tall / 2f))
        drawRoundRect(knob, Offset(edge, top), Size(at - edge, tall), CornerRadius(tall / 2f))
        drawCircle(knob, 11.dp.toPx(), Offset(at, center.y))
    }
}
