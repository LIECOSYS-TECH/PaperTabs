// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.text.StaticLayout
import android.util.LruCache
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import xyz.liecosys.papertabs.data.PhoneMemory

private const val OPAQUE = 0xFF000000.toInt()

fun shownColor(color: Int, isDark: Boolean): Int = when {
    !isDark -> color
    color or OPAQUE == BLACK_INK -> BoardColors.swapped(color, BLACK_INK, WHITE_INK)
    color or OPAQUE == WHITE_INK -> BoardColors.swapped(color, WHITE_INK, BLACK_INK)
    else -> color
}

internal class SketchPainter(
    private val context: Context,
    private val mostPoints: Int = MOST_POINTS,
    private val decode: ((() -> Unit) -> Unit)? = null
) {
    private class Drawn(val path: Path?, val x: Double, val y: Double, val scale: Double, val near: Bounds?, val cost: Int)

    private class Written(val layout: StaticLayout, val color: Int, val contours: List<DoubleArray>?)

    private val drawn = LinkedHashMap<Any, Drawn>(256, 0.75f, true)
    private var cost = 0
    private val written = LruCache<Words, Written>(MOST_WRITTEN)
    private val photos = object : LruCache<Pair<SketchImage, Int>, Bitmap>(PhoneMemory.share(96, 24, 64).toInt()) {
        override fun sizeOf(key: Pair<SketchImage, Int>, value: Bitmap) = value.allocationByteCount
    }
    private val waiting: MutableSet<Pair<SketchImage, Int>> = ConcurrentHashMap.newKeySet()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clear = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private val photoPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val box = RectF()
    var board = 0
    var ahead = 1.0

    fun forget() {
        drawn.clear()
        cost = 0
        written.evictAll()
        photos.evictAll()
    }

    fun draw(canvas: Canvas, items: List<SketchItem>, view: SketchView, width: Float, height: Float, isDark: Boolean) {
        val shown = view.shown(width.toDouble(), height.toDouble())
        items.forEach { if (it.bounds.touches(shown)) draw(canvas, it, view, shown, width, height, isDark) }
    }

    private fun draw(canvas: Canvas, item: SketchItem, view: SketchView, shown: Bounds, width: Float, height: Float, isDark: Boolean) {
        val size = max(item.bounds.width, item.bounds.height) * view.scale
        if (size < SMALLEST) return
        if (item is Photo) {
            return placed(canvas, item.middleX, item.middleY, item.extra, view, shown, width, height) {
                draw(canvas, item, view, it, width, height)
            }
        }
        if (item is Words) {
            return placed(canvas, item.middleX, item.middleY, item.extra, view, shown, width, height) {
                draw(canvas, item, view, it, width, height, isDark)
            }
        }
        val inkColor = shownColor(item.ink ?: BLACK_INK, isDark)
        val rubs = item.rubs.filter { it.bounds.touches(shown) }
        canvas.save()
        if (rubs.isNotEmpty()) {
            box.set(
                view.screenX(max(item.bounds.left, shown.left), width.toDouble()).toFloat() - 1f,
                view.screenY(max(item.bounds.top, shown.top), height.toDouble()).toFloat() - 1f,
                view.screenX(minOf(item.bounds.right, shown.right), width.toDouble()).toFloat() + 1f,
                view.screenY(minOf(item.bounds.bottom, shown.bottom), height.toDouble()).toFloat() + 1f
            )
            canvas.saveLayer(box, null)
        }
        fun paint(key: Any, bounds: Bounds, with: Paint, fill: (Outline) -> Unit) {
            val made = drawnOf(key, bounds, view, shown, fill = fill)
            val path = made.path ?: return
            canvas.save()
            place(canvas, made.x, made.y, view.scale / made.scale, view, width, height)
            canvas.drawPath(path, with)
            canvas.restore()
        }
        if (item is Shape && item.fill != 0) {
            paint.color = shownColor(item.fill, isDark)
            if (!item.isSolid) paint.alpha = LIGHT_FILL_ALPHA * paint.alpha / 255
            paint(item.outlines, item.bounds, paint) { it.fill(item.outlines[0]) }
        }
        if (item is Fill) {
            paint.color = inkColor
            paint(item.contours, item.bounds, paint) { outline -> item.contours.forEach(outline::fill) }
        }
        paint.color = inkColor
        if (item is Ink && item.isMarker) paint.alpha = markerAlpha(isDark) * paint.alpha / 255
        if (item is Ink && isThin(item, size, view.scale)) {
            line.color = paint.color
            val made = drawnOf(item.points, item.bounds, view, shown, isLine = true) { outline ->
                item.traces.forEach { outline.contours += it.curves.flat(outline.tolerance) }
            }
            line.strokeWidth = (item.width * (item.weights?.average() ?: 1.0) * made.scale).toFloat()
            made.path?.let {
                canvas.save()
                place(canvas, made.x, made.y, view.scale / made.scale, view, width, height)
                canvas.drawPath(it, line)
                canvas.restore()
            }
        } else if (item.traces.isNotEmpty()) paint(item.traces, item.bounds, paint) { outline -> item.traces.forEach(outline::stroke) }
        rubs.forEach { rub -> paint(rub, rub.bounds, clear) { it.stroke(Trace(Curves.through(rub.points, null), rub.width)) } }
        if (rubs.isNotEmpty()) canvas.restore()
        canvas.restore()
        if (item is Shape) item.words?.let { draw(canvas, it as SketchItem, view, shown, width, height, isDark) }
    }

    private fun isThin(item: Ink, size: Double, scale: Double) =
        item.width * scale <= (if (item.weights == null) THIN else THIN_UNEVEN) && size * 2 <= WHOLE_UP_TO

    fun markerAlpha(isDark: Boolean) = if (isDark || BoardColors.isDark(board)) DARK_MARKER_ALPHA else MARKER_ALPHA

    private fun placed(
        canvas: Canvas, x: Double, y: Double, extra: Extra, view: SketchView, shown: Bounds, width: Float,
        height: Float, paint: (Bounds) -> Unit
    ) {
        if (extra.angle == 0.0 && !extra.isMirrored) return paint(shown)
        val left = view.screenX(x, width.toDouble()).toFloat()
        val top = view.screenY(y, height.toDouble()).toFloat()
        canvas.save()
        canvas.rotate(Math.toDegrees(extra.angle).toFloat(), left, top)
        if (extra.isMirrored) canvas.scale(-1f, 1f, left, top)
        val corners = Turn(x, y, -extra.angle).all(
            doubleArrayOf(shown.left, shown.top, shown.right, shown.top, shown.right, shown.bottom, shown.left, shown.bottom)
        )
        val near = Bounds.of(corners)
        paint(if (extra.isMirrored) Bounds(2 * x - near.right, near.top, 2 * x - near.left, near.bottom) else near)
        canvas.restore()
    }

    fun drawKept(canvas: Canvas, items: List<SketchItem>, view: SketchView, width: Float, height: Float, isDark: Boolean) {
        val shown = view.shown(width.toDouble(), height.toDouble())
        items.forEach { item ->
            if (!item.bounds.touches(shown)) return@forEach
            when (item) {
                is Words, is Photo -> draw(canvas, item as SketchItem, view, shown, width, height, isDark)
                is Shape -> item.words?.let { draw(canvas, it as SketchItem, view, shown, width, height, isDark) }
                is Ink, is Arrow, is Fill -> if (item.isLocked) draw(canvas, item, view, shown, width, height, isDark)
            }
        }
    }

    private fun place(canvas: Canvas, x: Double, y: Double, scale: Double, view: SketchView, width: Float, height: Float) {
        canvas.translate(view.screenX(x, width.toDouble()).toFloat(), view.screenY(y, height.toDouble()).toFloat())
        canvas.scale(scale.toFloat(), scale.toFloat())
    }

    private fun drawnOf(
        key: Any,
        bounds: Bounds,
        view: SketchView,
        shown: Bounds,
        isLine: Boolean = false,
        fill: (Outline) -> Unit
    ): Drawn {
        val turn = if (ahead > 1.0) turnOf(bounds) else 0.5
        val scale = if (ahead > 1.0) 2.0.pow(ceil(log2(view.scale) - turn) + turn) else 2.0.pow(log2(view.scale).roundToInt())
        val known = drawn[key]
        if (known != null && known.scale in scale..scale * STILL_FINE && (known.near == null || known.near.holds(shown))) return known
        return drawnAt(
            key,
            bounds,
            view,
            shown,
            if (max(bounds.width, bounds.height) * scale * ahead <= WHOLE_UP_TO) scale * ahead else scale,
            turn,
            isLine,
            fill
        )
    }

    private fun turnOf(bounds: Bounds) = (bounds.left.hashCode() * 31 + bounds.top.hashCode()).mod(97) / 97.0

    private fun drawnAt(
        key: Any,
        bounds: Bounds,
        view: SketchView,
        shown: Bounds,
        scale: Double,
        turn: Double,
        isLine: Boolean,
        fill: (Outline) -> Unit
    ): Drawn {
        val isSmall = max(bounds.width, bounds.height) * scale <= WHOLE_UP_TO
        val near = if (isSmall) null else shown.grown(max(shown.width, shown.height) * (0.25 + turn / 2))
        val x = if (isSmall) bounds.centerX else view.x
        val y = if (isSmall) bounds.centerY else view.y
        val outline = Outline(TOLERANCE / scale, near).also(fill)
        val path = if (outline.contours.isEmpty()) null else pathOf(outline.contours, x, y, scale, !isLine)
        val made = Drawn(path, x, y, scale, near, outline.contours.sumOf { it.size / 2 })
        drawn.put(key, made)?.let { cost -= it.cost }
        cost += made.cost
        val oldest = drawn.entries.iterator()
        while (cost > mostPoints && drawn.size > 1 && oldest.hasNext()) {
            val entry = oldest.next()
            if (entry.key === key) break
            cost -= entry.value.cost
            oldest.remove()
        }
        return made
    }

    private fun draw(canvas: Canvas, words: Words, view: SketchView, shown: Bounds, width: Float, height: Float, isDark: Boolean) {
        val size = words.size * view.scale
        if (size < SMALLEST_TEXT) return
        val color = shownColor(words.color, isDark)
        var known = written.get(words)
        if (known == null || known.color != color) {
            known = Written(SketchText.layout(context, words, color, isDark), color, null)
            written.put(words, known)
        }
        val layout = known.layout
        if (size > TRACED_FROM && SketchText.canBeTraced(layout)) {
            val contours = known.contours ?: SketchText.contours(words, layout).also { written.put(words, Written(layout, color, it)) }
            val near = shown.grown(max(shown.width, shown.height) / 4)
            val outline = Outline(0.0, near)
            contours.forEach { if (near.touches(Bounds.of(it))) outline.fill(it) }
            if (outline.contours.isEmpty()) return
            paint.color = color
            canvas.save()
            place(canvas, view.x, view.y, 1.0, view, width, height)
            canvas.drawPath(pathOf(outline.contours, view.x, view.y, view.scale), paint)
            canvas.restore()
            return
        }
        canvas.save()
        place(canvas, words.x, SketchText.top(words, layout), size / SketchText.DRAWN_SIZE, view, width, height)
        layout.draw(canvas)
        canvas.restore()
    }

    private fun draw(canvas: Canvas, photo: Photo, view: SketchView, shown: Bounds, width: Float, height: Float) {
        val image = photo.image
        var sample = 1
        val pixels = max(photo.wide, photo.tall) * view.scale
        while (max(image.width, image.height) / (sample * 2) >= pixels && sample < 64) sample *= 2
        val bitmap = bitmapOf(image, sample)
        val left = view.screenX(photo.x, width.toDouble())
        val top = view.screenY(photo.y, height.toDouble())
        if (bitmap == null) {
            paint.color = PHOTO_WAITING
            canvas.drawRect(
                max(left, -10.0).toFloat(), max(top, -10.0).toFloat(),
                minOf(
                    left + photo.wide * view.scale,
                    width + 10.0
                ).toFloat(), minOf(top + photo.tall * view.scale, height + 10.0).toFloat(), paint
            )
            return
        }
        val dot = photo.wide / bitmap.width
        val line = photo.tall / bitmap.height
        val from = Rect(
            floor((shown.left - photo.x) / dot).coerceIn(0.0, bitmap.width - 1.0).toInt(),
            floor((shown.top - photo.y) / line).coerceIn(0.0, bitmap.height - 1.0).toInt(),
            floor((shown.right - photo.x) / dot + 1).coerceIn(1.0, bitmap.width.toDouble()).toInt(),
            floor((shown.bottom - photo.y) / line + 1).coerceIn(1.0, bitmap.height.toDouble()).toInt()
        )
        if (pixels < MOST_PIXELS) from.set(0, 0, bitmap.width, bitmap.height)
        box.set(
            view.screenX(photo.x + from.left * dot, width.toDouble()).toFloat(), view.screenY(
                photo.y + from.top * line,
                height.toDouble()
            ).toFloat(),
            view.screenX(photo.x + from.right * dot, width.toDouble()).toFloat(), view.screenY(
                photo.y + from.bottom * line,
                height.toDouble()
            ).toFloat()
        )
        photoPaint.alpha = photo.extra.strength
        canvas.drawBitmap(bitmap, from, box, photoPaint)
    }

    private fun bitmapOf(image: SketchImage, sample: Int): Bitmap? {
        val key = image to sample
        photos.get(key)?.let { return it }
        val later = decode
        if (later == null) return decoded(image, sample)?.also { photos.put(key, it) }
        if (waiting.add(key)) later {
            decoded(image, sample)?.let {
                photos.put(key, it)
                waiting.remove(key)
            }
        }
        return photos.snapshot().entries.firstOrNull { it.key.first === image }?.value
    }

    private fun decoded(image: SketchImage, sample: Int): Bitmap? =
        BitmapFactory.decodeByteArray(image.bytes, 0, image.bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })

    companion object {
        const val SMALLEST = 0.3
        private const val THIN = 8.0
        private const val THIN_UNEVEN = 1.5
        private const val STILL_FINE = 8.0
        private const val SMALLEST_TEXT = 1.0
        private const val TRACED_FROM = 420.0
        private const val TOLERANCE = 0.18
        private const val WHOLE_UP_TO = 3_000.0
        private const val MOST_POINTS = 1_500_000
        private const val MOST_WRITTEN = 400
        private const val MOST_PIXELS = 20_000.0
        private const val PHOTO_WAITING = 0x33888888

        private fun pathOf(contours: List<DoubleArray>, x: Double, y: Double, scale: Double, isClosed: Boolean = true) = Path().apply {
            contours.forEach { points ->
                moveTo(((points[0] - x) * scale).toFloat(), ((points[1] - y) * scale).toFloat())
                for (i in 1 until points.size / 2) lineTo(
                    ((points[i * 2] - x) * scale).toFloat(),
                    ((points[i * 2 + 1] - y) * scale).toFloat()
                )
                if (isClosed) close()
            }
        }
    }
}
