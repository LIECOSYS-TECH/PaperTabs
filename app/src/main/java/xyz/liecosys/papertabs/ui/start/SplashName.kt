// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.theme.PaperTypefaces

internal const val TO_NAME_MS = 700L
private const val HURRY_MS = 120L
private const val HANDOVER = 0.9f
private const val APPEAR_MS = 70

internal class NameSpot(
    val text: String,
    val typeface: Typeface,
    val size: Float,
    val spacing: Float,
    val baseline: Float,
    val color: Int,
    val place: LayoutCoordinates
)

internal object SplashName {
    var spot: NameSpot? = null
    var isFlying by mutableStateOf(false)
    private var hurry: (() -> Unit)? = null

    fun flown(view: IconToNameView?) {
        isFlying = view != null
        hurry = view?.let { it::hurry }
    }

    fun touched() {
        hurry?.invoke()
    }
}

@Composable
internal fun Modifier.landsHere(text: String, style: TextStyle): Modifier {
    val context = LocalContext.current
    val density = LocalDensity.current
    val font by AppSettings.currentStyle.collectAsStateWithLifecycle()
    val measurer = rememberTextMeasurer(1)
    val make: (LayoutCoordinates) -> NameSpot = remember(text, style, density, font) {
        { place ->
            with(density) {
                NameSpot(
                    text = text,
                    typeface = PaperTypefaces.of(context, font, isBold = (style.fontWeight ?: FontWeight.Normal) >= FontWeight.SemiBold),
                    size = style.fontSize.toPx(),
                    spacing = if (style.letterSpacing.isSp) style.letterSpacing.toPx() / style.fontSize.toPx() else 0f,
                    baseline = measurer.measure(text, style).firstBaseline,
                    color = style.color.toArgb(),
                    place = place
                )
            }
        }
    }
    DisposableEffect(Unit) { onDispose { SplashName.spot = null } }
    val seen = animateFloatAsState(
        if (SplashName.isFlying) 0f else 1f,
        if (SplashName.isFlying) snap() else tween(APPEAR_MS),
        label = "nameSeen"
    )
    return onPlaced {
        if (SplashName.spot?.place !== it) SplashName.spot = make(it)
    }.graphicsLayer { alpha = if (SplashName.isFlying) 0f else seen.value }
}

internal class IconToNameView(
    context: Context,
    private val spot: NameSpot,
    private val icon: RectF,
    paperColor: Int,
    private val edgeColor: Int,
    private val onGone: () -> Unit
) : View(context) {
    private val letters: List<LetterMorph>
    private val name: RectF
    private val scale = icon.width() / 108f
    private val paper = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = paperColor }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = edgeColor
    }
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private val box = RectF()
    private val soft = PathInterpolator(0.45f, 0f, 0.15f, 1f)
    private var isHurried = false
    private var isOver = false
    private val clock = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = TO_NAME_MS
        interpolator = LinearInterpolator()
        addUpdateListener { invalidate() }
        doOnEnd { finish() }
    }

    init {
        val outlines = nameOutlines(spot.text, spot.typeface, spot.size, spot.spacing)
        letters = morphs(iconInk(outlines.size), outlines)
        name = RectF(outlines.first { it.isNotEmpty() }[0].bounds)
        outlines.forEach { letter -> letter.forEach { name.union(it.bounds) } }
    }

    fun start() = clock.start()

    fun hurry() {
        if (isHurried || isOver) return
        isHurried = true
        SplashName.isFlying = false
        animate().alpha(0f).setDuration(HURRY_MS).withEndAction { finish() }.start()
    }

    fun finish() {
        if (isOver) return
        isOver = true
        clock.cancel()
        onGone()
    }

    private fun part(from: Float, to: Float, now: Float) = ((now - from) / (to - from)).coerceIn(0f, 1f)

    private fun between(from: Float, to: Float, part: Float) = from + (to - from) * part

    private val padX = spot.size * 0.35f
    private val padY = spot.size * 0.22f

    private fun shareX(x: Float) = (x - IconPaper.left) / IconPaper.width()

    private fun shareY(y: Float) = (y - IconPaper.top) / IconPaper.height()

    private fun nameX(x: Float) = (x - name.left + padX) / (name.width() + 2 * padX)

    private fun nameY(y: Float) = (y - name.top + padY) / (name.height() + 2 * padY)

    override fun onDraw(canvas: Canvas) {
        if (!spot.place.isAttached) {
            hurry()
            return
        }
        draw(canvas, clock.animatedFraction, spot.place.positionInWindow().let { it.x to it.y + spot.baseline })
    }

    internal fun draw(canvas: Canvas, now: Float, origin: Pair<Float, Float>) {
        val (x, y) = origin
        val way = soft.getInterpolation(part(0f, 0.86f, now))
        val home = IconPaper
        box.set(
            between(icon.left + home.left * scale, x + name.left - padX, way),
            between(icon.top + home.top * scale, y + name.top - padY, way),
            between(icon.left + home.right * scale, x + name.right + padX, way),
            between(icon.top + home.bottom * scale, y + name.bottom + padY, way)
        )
        val sheet = 1f - soft.getInterpolation(part(0.5f, HANDOVER, now))
        if (sheet > 0f) {
            val corner = between(6f * scale, box.height() / 2f, way)
            canvas.save()
            canvas.rotate(-3f * (1f - way), box.centerX(), box.centerY())
            paper.alpha = (255 * sheet).toInt()
            canvas.drawRoundRect(box, corner, corner, paper)
            edge.strokeWidth = between(1.4f * scale, 1f, way)
            edge.alpha = (138 * sheet).toInt()
            canvas.drawRoundRect(box, corner, corner, edge)
            canvas.restore()
        }
        val handover = 1f - part(HANDOVER, 1f, now)
        letters.forEachIndexed { index, letter ->
            val late = 0.14f * index / letters.size
            val go = soft.getInterpolation(part(0.1f, 0.5f, now))
            val share = soft.getInterpolation(part(0.34f + late, 0.72f + late, now))
            val thin = between(1f, 0.55f, go)
            val mark = letter.from[0].bounds
            val goal = letter.to.firstOrNull()?.bounds ?: return@forEachIndexed
            val midX = between(shareX(mark.centerX()), nameX(goal.centerX()), go)
            val midY = between(shareY(mark.centerY()), nameY(goal.centerY()), go)
            path.rewind()
            letter.to.forEachIndexed { hole, outline ->
                val start = letter.from[hole]
                outline.points.forEachIndexed { i, end ->
                    val from = start.points[i]
                    val wide = between((shareX(from.x) - shareX(mark.centerX())) * thin, nameX(end.x) - nameX(goal.centerX()), share)
                    val high = between(shareY(from.y) - shareY(mark.centerY()), nameY(end.y) - nameY(goal.centerY()), share)
                    val px = box.left + (midX + wide) * box.width()
                    val py = box.top + (midY + high) * box.height()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
            }
            ink.color = ColorUtils.blendARGB(if (index == 0) TICK else LINES, spot.color, share)
            ink.alpha = (255 * handover).toInt()
            canvas.drawPath(path, ink)
        }
        if (now >= HANDOVER && !isHurried) SplashName.isFlying = false
    }

    private companion object {
        const val TICK = 0xFF2E6F4E.toInt()
        const val LINES = 0xFF25231F.toInt()
    }
}
