// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.pictures

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.util.LruCache
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.data.PhoneMemory
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.SketchPicture

object PictureBitmaps {
    private const val CACHE_PART = 128
    private const val COPIES = 4L
    private const val PIXEL = 4L
    private const val PHOTOS_AT_ONCE = 2
    private const val MARKER_ALPHA = 110
    private const val MOST_CUT = 0.5f

    private val cache = object : LruCache<String, Bitmap>(PhoneMemory.share(CACHE_PART, 16, 48).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    private val sketches = Any()
    private val boardTurn = Semaphore(1)
    private val photoTurn = Semaphore(PHOTOS_AT_ONCE)

    init {
        PhoneMemory.whenTight(::clear)
    }

    suspend fun loadInTurn(store: PictureStore, picture: Picture, side: Int, isDark: Boolean): Pair<Bitmap?, Throwable?> {
        ready(picture, side, isDark)?.let { return it to null }
        return (if (picture.isSketch) boardTurn else photoTurn).withPermit {
            withContext(Dispatchers.Default) {
                val bitmap = load(store, picture, side, isDark)
                bitmap to if (bitmap == null && picture.isSketch) problemWith(store, picture) else null
            }
        }
    }

    private fun key(picture: Picture, side: Int, isDark: Boolean) =
        "${picture.blob}:$side:${picture.write().hashCode()}${if (picture.isSketch) ":$isDark:${AppSettings.currentStyle.value}" else ""}"

    fun ready(picture: Picture, side: Int, isDark: Boolean = false): Bitmap? = synchronized(cache) { cache.get(key(picture, side, isDark)) }

    fun lookOf(picture: Picture, isDark: Boolean): Bitmap? = synchronized(cache) {
        val start = "${picture.blob}:"
        val end = ":$isDark:${AppSettings.currentStyle.value}"
        cache.snapshot().filter { it.key.startsWith(start) && it.key.endsWith(end) }.maxByOrNull { it.value.width }?.value
    }

    fun load(store: PictureStore, picture: Picture, side: Int, isDark: Boolean = false): Bitmap? {
        if (picture.isVoice) return null
        ready(picture, side, isDark)?.let { return it }
        val hasRoom = PhoneMemory.makeRoom(picture.bytes * COPIES, side * side * PIXEL)
        if (picture.isSketch) return synchronized(sketches) { ready(picture, side, isDark) ?: drawn(store, picture, side, isDark, hasRoom) }
        val bytes = store.read(picture) ?: return null
        val shown = runCatching { render(bytes, picture, side) }.getOrNull()
        bytes.fill(0)
        if (shown != null) synchronized(cache) { cache.put(key(picture, side, isDark), shown) }
        return shown
    }

    private fun drawn(store: PictureStore, picture: Picture, side: Int, isDark: Boolean, hasRoom: Boolean): Bitmap? {
        val sketch = runCatching { store.sketch(picture).sketch }.getOrNull() ?: return null
        val shown = runCatching { SketchPicture.drawn(store.context, sketch, if (hasRoom) side else side / 2, isDark) }.getOrNull()
        if (shown != null && hasRoom) synchronized(cache) { cache.put(key(picture, side, isDark), shown) }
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
        if ((picture.right - picture.left) * (picture.bottom - picture.top) < MOST_CUT) {
            renderPart(bytes, picture, options)?.let { return it }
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

    private fun renderPart(bytes: ByteArray, picture: Picture, options: BitmapFactory.Options): Bitmap? = runCatching {
        val decoder = BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
        try {
            val (ax, ay) = picture.originalPoint(0f, 0f)
            val (bx, by) = picture.originalPoint(1f, 1f)
            val area = Rect(
                (min(ax, bx) * decoder.width).roundToInt().coerceIn(0, decoder.width - 1),
                (min(ay, by) * decoder.height).roundToInt().coerceIn(0, decoder.height - 1),
                (max(ax, bx) * decoder.width).roundToInt().coerceAtMost(decoder.width),
                (max(ay, by) * decoder.height).roundToInt().coerceAtMost(decoder.height)
            )
            area.right = max(area.right, area.left + 1)
            area.bottom = max(area.bottom, area.top + 1)
            val part = decoder.decodeRegion(area, options) ?: return@runCatching null
            if (picture.strokes.isNotEmpty()) {
                val wide = decoder.width * part.width / area.width().toFloat()
                val high = decoder.height * part.height / area.height().toFloat()
                draw(Canvas(part), picture.strokes, wide, high) { x, y ->
                    x * wide - area.left * wide / decoder.width to y * high - area.top * high / decoder.height
                }
            }
            if (picture.turns == 0) part else Bitmap.createBitmap(
                part,
                0,
                0,
                part.width,
                part.height,
                Matrix().apply { postRotate(picture.turns * 90f) },
                true
            )
        } finally {
            decoder.recycle()
        }
    }.getOrNull()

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
