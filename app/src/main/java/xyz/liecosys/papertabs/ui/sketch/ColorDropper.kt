// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal class Dropper(val onPick: (Int) -> Unit) {
    var at by mutableStateOf<Offset?>(null)
}

internal class DropTouch(
    session: SketchSession,
    density: Float,
    private val dropper: Dropper,
    private val onPicked: () -> Unit
) : SketchTouch(session, density) {
    override fun begin(x: Float, y: Float, time: Long): Boolean {
        dropper.at = Offset(x, y)
        return true
    }

    override fun move(x: Float, y: Float, time: Long) {
        dropper.at = Offset(x, y)
    }

    override fun end(x: Float, y: Float, time: Long) {
        session.dropper = null
        dropper.onPick(session.colorAt(x, y))
        onPicked()
    }

    override fun cancel() {
        dropper.at = null
    }
}

private const val CELLS = 11

@Composable
internal fun Magnifier(session: SketchSession, modifier: Modifier = Modifier) {
    val edge = PaperPalette.ControlBorder
    Canvas(modifier) {
        val at = session.dropper?.at ?: return@Canvas
        val radius = 54.dp.toPx()
        val away = 96.dp.toPx()
        val middle = Offset(
            at.x.coerceIn(radius, (size.width - radius).coerceAtLeast(radius)),
            if (at.y - away - radius > 0f) at.y - away else at.y + away
        )
        val color = Color(session.colorAt(at.x, at.y))
        val cell = 2 * radius / CELLS
        clipPath(Path().apply { addOval(Rect(middle, radius)) }) {
            for (row in 0 until CELLS) for (column in 0 until CELLS) {
                val seen = session.colorAt(at.x + column - CELLS / 2, at.y + row - CELLS / 2)
                drawRect(Color(seen), Offset(middle.x - radius + column * cell, middle.y - radius + row * cell), Size(cell + 1f, cell + 1f))
            }
        }
        val square = Offset(middle.x - cell / 2, middle.y - cell / 2)
        drawRect(Color.White, square, Size(cell, cell), style = Stroke(3.dp.toPx()))
        drawRect(Color(0xFF1E1D1A), square, Size(cell, cell), style = Stroke(1.dp.toPx()))
        drawCircle(Color.White, radius, middle, style = Stroke(16.dp.toPx()))
        drawCircle(color, radius, middle, style = Stroke(10.dp.toPx()))
        drawCircle(edge, radius + 8.dp.toPx(), middle, style = Stroke(1.dp.toPx()))
        drawCircle(edge, radius - 8.dp.toPx(), middle, style = Stroke(1.dp.toPx()))
        drawCircle(Color.White, 5.dp.toPx(), at, style = Stroke(3.dp.toPx()))
        drawCircle(Color(0xFF1E1D1A), 5.dp.toPx(), at, style = Stroke(1.dp.toPx()))
    }
}
