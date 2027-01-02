// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.hypot

internal const val OUTLINE_POINTS = 72

private const val STROKE = 3f

internal val IconPaper = RectF(29f, 27f, 79f, 79f)

internal class Outline(val points: List<PointF>) {
    val bounds = RectF().also { box ->
        box.set(points[0].x, points[0].y, points[0].x, points[0].y)
        points.forEach { box.union(it.x, it.y) }
    }
}

internal class LetterMorph(val from: List<Outline>, val to: List<Outline>)

internal fun outlinesOf(path: Path): List<Outline> = buildList {
    val measure = PathMeasure(path, true)
    val at = FloatArray(2)
    do {
        val length = measure.length
        if (length > 0f) add(
            Outline(List(OUTLINE_POINTS) { step ->
                measure.getPosTan(length * step / OUTLINE_POINTS, at, null)
                PointF(at[0], at[1])
            })
        )
    } while (measure.nextContour())
}

internal fun nameOutlines(text: String, typeface: Typeface, size: Float, spacing: Float): List<List<Outline>> {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = size
        letterSpacing = spacing
    }
    return text.indices.map { index ->
        val path = Path()
        paint.getTextPath(text, index, index + 1, paint.getRunAdvance(text, 0, text.length, 0, text.length, false, index), 0f, path)
        outlinesOf(path).sortedByDescending { it.bounds.width() * it.bounds.height() }
    }
}

private fun bar(x1: Float, x2: Float, y: Float) = Path().apply {
    addRoundRect(x1 - STROKE / 2, y - STROKE / 2, x2 + STROKE / 2, y + STROKE / 2, STROKE / 2, STROKE / 2, Path.Direction.CW)
}

private fun tick(): Path {
    val line = Path().apply {
        moveTo(37.5f, 43.5f)
        lineTo(40f, 46f)
        lineTo(44.5f, 41f)
    }
    val pen = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    return Path().also {
        pen.getFillPath(line, it)
        it.op(Path(), Path.Op.UNION)
    }
}

private fun pieces(x1: Float, x2: Float, y: Float, count: Int): List<Path> {
    val step = (x2 - x1) / count
    return List(count) { bar(x1 + step * it, x1 + step * (it + 1), y) }
}

internal fun iconInk(letters: Int): List<Outline> {
    val lines = letters - 1
    val top = lines / 4
    val end = lines / 4
    val paths = listOf(tick()) + pieces(48f, 68f, 44f, top) + pieces(38f, 69f, 54f, lines - top - end) + pieces(38f, 57f, 64f, end)
    val tilt = Matrix().apply { setRotate(-3f, 54f, 54f) }
    return paths.map { path ->
        path.transform(tilt)
        outlinesOf(path).maxBy { it.bounds.width() * it.bounds.height() }
    }
}

internal fun morphs(ink: List<Outline>, name: List<List<Outline>>): List<LetterMorph> = ink.zip(name) { mark, letter ->
    LetterMorph(
        from = letter.mapIndexed { index, part ->
            if (index == 0) alike(mark, part) else Outline(List(OUTLINE_POINTS) { PointF(mark.bounds.centerX(), mark.bounds.centerY()) })
        },
        to = letter
    )
}

private fun turn(outline: Outline): Float {
    val p = outline.points
    var sum = 0f
    for (i in p.indices) {
        val next = p[(i + 1) % p.size]
        sum += p[i].x * next.y - next.x * p[i].y
    }
    return sum
}

internal fun alike(from: Outline, to: Outline): Outline {
    val points = if (turn(from) * turn(to) < 0f) from.points.reversed() else from.points
    fun part(point: PointF, box: RectF) =
        (point.x - box.centerX()) / box.width().coerceAtLeast(1e-3f) to (point.y - box.centerY()) / box.height().coerceAtLeast(1e-3f)
    val ours = points.map { part(it, from.bounds) }
    val theirs = to.points.map { part(it, to.bounds) }
    val size = points.size
    val best = (0 until size).minBy { shift ->
        var sum = 0f
        for (i in 0 until size) {
            val a = ours[(i + shift) % size]
            sum += hypot(a.first - theirs[i].first, a.second - theirs[i].second)
        }
        sum
    }
    return Outline(List(size) { points[(it + best) % size] })
}
