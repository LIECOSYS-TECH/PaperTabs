// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.pictures

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.util.LruCache
import kotlin.math.max
import kotlin.math.roundToInt
import xyz.liecosys.papertabs.data.sketch.SketchPicture
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

object PictureBitmaps {
    private const val CACHE_BYTES = 48 * 1024 * 1024
    private const val MARKER_ALPHA = 110

    private val cache = object : LruCache<String, Bitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    private fun key(picture: Picture, side: Int, isDark: Boolean) =
        "${picture.blob}:$side:${picture.write().hashCode()}${if (picture.isSketch) ":$isDark:${FontStyleStore.currentStyle.value}" else ""}"

    fun ready(picture: Picture, side: Int, isDark: Boolean = false): Bitmap? = synchronized(cache) { cache.get(key(picture, side, isDark)) }

    fun load(store: PictureStore, picture: Picture, side: Int, isDark: Boolean = false): Bitmap? {
        if (picture.isVoice) return null
        ready(picture, side, isDark)?.let { return it }
        if (picture.isSketch) {
            val sketch = runCatching { store.sketch(picture).sketch }.getOrNull() ?: return null
            return runCatching { SketchPicture.drawn(store.context, sketch, side, isDark) }.getOrNull()
                ?.also { synchronized(cache) { cache.put(key(picture, side, isDark), it) } }
        }
        val bytes = store.read(picture) ?: return null
        val shown = runCatching { render(bytes, picture, side) }.getOrNull()
        bytes.fill(0)
        if (shown != null) synchronized(cache) { cache.put(key(picture, side, isDark), shown) }
        return shown
    }

    fun problemWith(store: PictureStore, picture: Picture): Throwable? =
        runCatching { store.sketch(picture) }.exceptionOrNull() ?: OutOfMemoryError()

    fun clear() = synchronized(cache) { cache.evictAll() }

    fun render(bytes: ByteArray, picture: Picture, side: Int): Bitmap? {
        val shownSide = max(picture.shownWidth, picture.shownHeight)
        var sample = 1
        while (shownSide / (sample * 2) >= side) sample *= 2
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inMutable = picture.strokes.isNotEmpty()
        }
        val whole = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        if (picture.strokes.isNotEmpty()) draw(Canvas(whole), picture.strokes, whole.width.toFloat(), whole.height.toFloat())
        val turned = if (picture.turns == 0) {
            whole
        } else {
            Bitmap.createBitmap(whole, 0, 0, whole.width, whole.height, Matrix().apply { postRotate(picture.turns * 90f) }, true)
        }
        val left = (picture.left * turned.width).roundToInt().coerceIn(0, turned.width - 1)
        val top = (picture.top * turned.height).roundToInt().coerceIn(0, turned.height - 1)
        val width = ((picture.right - picture.left) * turned.width).roundToInt().coerceIn(1, turned.width - left)
        val height = ((picture.bottom - picture.top) * turned.height).roundToInt().coerceIn(1, turned.height - top)
        return if (width == turned.width && height == turned.height) turned else Bitmap.createBitmap(turned, left, top, width, height)
    }

    fun draw(
        canvas: Canvas,
        strokes: List<Stroke>,
        width: Float,
        height: Float,
        at: (Float, Float) -> Pair<Float, Float> = { x, y -> x * width to y * height }
    ) {
        val layer = canvas.saveLayer(null, null)
        strokes.forEach { draw(canvas, it, paintFor(it, width, height), at) }
        canvas.restoreToCount(layer)
    }

    private fun paintFor(stroke: Stroke, width: Float, height: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = stroke.color
        if (stroke.isMarker) alpha = MARKER_ALPHA
        if (stroke.isEraser) xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
        strokeWidth = stroke.width * max(width, height)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private fun draw(canvas: Canvas, stroke: Stroke, paint: Paint, at: (Float, Float) -> Pair<Float, Float>) {
        val count = stroke.points.size / 2
        if (count == 0) return
        val spots = List(count) { at(stroke.points[it * 2], stroke.points[it * 2 + 1]) }
        val (startX, startY) = spots[0]
        if (stroke.weights.size == count && count > 1) {
            val whole = paint.strokeWidth
            for (i in 1 until count) {
                paint.strokeWidth = whole * (stroke.weights[i - 1] + stroke.weights[i]) / 2f
                canvas.drawLine(spots[i - 1].first, spots[i - 1].second, spots[i].first, spots[i].second, paint)
            }
            return
        }
        val path = Path()
        path.moveTo(startX, startY)
        if (count == 1) path.lineTo(startX, startY + 0.01f)
        for (i in 1 until count) path.lineTo(spots[i].first, spots[i].second)
        canvas.drawPath(path, paint)
    }
}
