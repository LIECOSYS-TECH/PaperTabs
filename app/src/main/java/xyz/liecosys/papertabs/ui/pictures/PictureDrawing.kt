// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.pictures

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as Outline
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureBitmaps
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.pictures.Stroke
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val MOST_POINTS = 4_000
private const val MOST_KEPT = 50_000

private val PenColors = listOf(
    0xFF1E1D1A.toInt() to R.string.ink_black,
    0xFFFFFFFF.toInt() to R.string.ink_white,
    0xFFD93025.toInt() to R.string.ink_red,
    0xFF0B57D0.toInt() to R.string.ink_blue,
    0xFF188038.toInt() to R.string.ink_green,
    0xFFFBBC04.toInt() to R.string.ink_yellow
)
private const val THINNEST = 0.002f
private const val THICKEST = 0.04f
private const val SMALLEST_RUBBER = 4f
private const val LARGEST_RUBBER = 48f

private object DrawSizes {
    var pen = 0.009f
    var rubber = 16f
}
private const val MARKER_TIMES = 3f
private const val SMOOTHING = 0.5f
private const val WEIGHT_EASING = 0.2f
private const val HEAVIEST = 1.25f
private const val LIGHTEST = 0.6f
private const val SPEED_THINNING = 0.4f

@Stable
internal class PenStrokes(private val picture: Picture, private val bare: Picture, start: Picture?, private val onFull: () -> Unit) {
    var strokes by mutableStateOf((start ?: picture).strokes)
        private set
    private val undone = mutableStateListOf<List<Stroke>>()
    private val done = mutableStateListOf<List<Stroke>>()
    val canUndo get() = done.isNotEmpty()
    val canRedo get() = undone.isNotEmpty()
    val isChanged get() = strokes != picture.strokes
    val result get() = picture.copy(strokes = strokes)

    var color by mutableStateOf(PenColors[2].first)
    var width by mutableFloatStateOf(DrawSizes.pen)
        private set
    var rubber by mutableFloatStateOf(DrawSizes.rubber)
        private set
    var isMarker by mutableStateOf(false)
        private set
    var isErasing by mutableStateOf(false)
        private set
    var rubbing by mutableStateOf<Offset?>(null)
        private set
    var zoom by mutableFloatStateOf(1f)
        private set
    private var pan by mutableStateOf(Offset.Zero)
    var area = Rect.Zero
    val shownWidth get() = if (isMarker) width * MARKER_TIMES else width
    val longest get() = max(area.width / (bare.right - bare.left), area.height / (bare.bottom - bare.top))

    fun view(): Rect {
        val w = area.width * zoom
        val h = area.height * zoom
        return Rect(area.center + pan - Offset(w / 2f, h / 2f), Size(w, h))
    }

    fun undo() {
        if (done.isEmpty()) return
        undone.add(strokes)
        strokes = done.removeAt(done.lastIndex)
    }

    fun redo() {
        if (undone.isEmpty()) return
        done.add(strokes)
        strokes = undone.removeAt(undone.lastIndex)
    }

    fun use(marker: Boolean = false, eraser: Boolean = false) {
        if (!eraser) isMarker = marker
        isErasing = eraser
    }

    var share: Float
        get() = if (isErasing) (rubber - SMALLEST_RUBBER) / (LARGEST_RUBBER - SMALLEST_RUBBER)
        else sqrt((width - THINNEST) / (THICKEST - THINNEST))
        set(value) = if (isErasing) {
            rubber = SMALLEST_RUBBER + value * (LARGEST_RUBBER - SMALLEST_RUBBER)
            DrawSizes.rubber = rubber
        } else {
            width = THINNEST + value * value * (THICKEST - THINNEST)
            DrawSizes.pen = width
        }

    suspend fun PointerInputScope.follow() = awaitEachGesture {
        val down = awaitFirstDown()
        val line = Line(down, density)
        do {
            val event = awaitPointerEvent()
            if (event.changes.count { it.pressed } > 1) {
                line.takeBack()
                pinched(event)
            } else if (!line.isZooming) {
                line.moved(event.changes.firstOrNull { it.id == down.id } ?: break)
            }
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
        rubbing = null
    }

    private fun pinched(event: PointerEvent) {
        rubbing = null
        val next = (zoom * event.calculateZoom()).coerceIn(1f, MOST_ZOOM)
        val middle = event.calculateCentroid(useCurrent = false)
        if (!middle.isSpecified) return
        val moved = (area.center + pan - middle) * (next / zoom) + middle + event.calculatePan() - area.center
        val x = area.width * (next - 1f) / 2f
        val y = area.height * (next - 1f) / 2f
        pan = Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
        zoom = next
    }

    private inner class Line(down: PointerInputChange, private val density: Float) {
        private val before = strokes
        private val undoneBefore = undone.toList()
        private var isKept = false
        var isZooming = false
            private set
        private val points = ArrayList<Float>()
        private val weights = ArrayList<Float>()
        private var smooth = down.position
        private var weight = 1f
        private var last = down.position
        private var time = down.uptimeMillis

        init {
            begin(down.position)
            if (isErasing) rubbing = down.position
        }

        private fun begin(at: Offset) {
            if (isErasing && before.all { it.isEraser }) return
            if (before.sumOf { it.points.size } >= MOST_KEPT) return onFull()
            add(at)
            done.add(strokes)
            undone.clear()
            strokes = before + stroke()
            isKept = true
        }

        private fun add(at: Offset) {
            val shown = view()
            val (x, y) = bare.originalPoint(
                ((at.x - shown.left) / shown.width).coerceIn(0f, 1f),
                ((at.y - shown.top) / shown.height).coerceIn(0f, 1f)
            )
            points.add(x)
            points.add(y)
            if (!isErasing && !isMarker) weights.add(weight)
        }

        private fun stroke(): Stroke {
            val wide = if (isErasing) rubber * density * 2f / longest else if (isMarker) width * MARKER_TIMES else width
            return Stroke(color, wide / zoom, isMarker && !isErasing, points.toList(), isErasing, weights.toList())
        }

        fun takeBack() {
            if (!isZooming && isKept) {
                if (done.isNotEmpty()) strokes = done.removeAt(done.lastIndex)
                undone.addAll(undoneBefore)
                isKept = false
            }
            isZooming = true
        }

        fun moved(change: PointerInputChange) {
            val at = change.position
            smooth = if (isErasing || !change.pressed) at else lerp(smooth, at, SMOOTHING)
            if (isErasing) rubbing = at
            if (isKept && (abs(smooth.x - last.x) > 2f || abs(smooth.y - last.y) > 2f) && points.size < MOST_POINTS) {
                val speed = (smooth - last).getDistance() / density / (change.uptimeMillis - time).coerceAtLeast(1L)
                weight += ((HEAVIEST - speed * SPEED_THINNING).coerceIn(LIGHTEST, HEAVIEST) - weight) * WEIGHT_EASING
                add(smooth)
                last = smooth
                time = change.uptimeMillis
                strokes = before + stroke()
            }
        }
    }
}

@Composable
internal fun DrawPage(
    store: PictureStore, picture: Picture, onCancel: () -> Unit, start: Picture?, onWorking: (Picture?) -> Unit, onDone: (Picture) -> Unit
) {
    val full = stringResource(R.string.drawing_full)
    val bare = remember(picture) { picture.copy(strokes = emptyList()) }
    val loaded = rememberPicture(store, bare, VIEW_SIDE)
    val pen = remember { PenStrokes(picture, bare, start) { PaperSonarController.show(full) } }
    val working = if (pen.isChanged) pen.result else null
    SideEffect { onWorking(working) }
    var isAsking by remember { mutableStateOf(false) }
    val leave = { if (pen.isChanged) isAsking = true else onCancel() }
    BackHandler(onBack = leave)
    if (isAsking) UnsavedDialog({ isAsking = false }, onCancel) { onDone(pen.result) }
    Column(Modifier.fillMaxSize()) {
        ToolHeader(stringResource(R.string.draw), leave) { onDone(pen.result) }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
            val area = fitted(bare.shownWidth, bare.shownHeight, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
            pen.area = area
            Canvas(
                Modifier.fillMaxSize().clipToBounds().pointerInput(
                    area,
                    pen.color,
                    pen.width,
                    pen.rubber,
                    pen.isMarker,
                    pen.isErasing
                ) { with(pen) { follow() } }
            ) { drawStrokes(pen, bare, loaded.bitmap) }
        }
        PenColorRow(pen)
        PenSizeRow(pen)
        PenToolRow(pen)
    }
}

private fun DrawScope.drawStrokes(pen: PenStrokes, bare: Picture, bitmap: Bitmap?) {
    val shown = pen.view()
    if (bitmap != null) {
        drawImage(
            bitmap.asImageBitmap(),
            dstOffset = IntOffset(shown.left.toInt(), shown.top.toInt()),
            dstSize = IntSize(shown.width.toInt(), shown.height.toInt())
        )
    }
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        native.save()
        native.clipRect(shown.left, shown.top, shown.right, shown.bottom)
        PictureBitmaps.draw(native, pen.strokes, shown.width / (bare.right - bare.left), shown.height / (bare.bottom - bare.top)) { x, y ->
            val (u, v) = bare.shownPoint(x, y)
            shown.left + u * shown.width to shown.top + v * shown.height
        }
        native.restore()
    }
    pen.rubbing?.let { drawCircle(Ink, pen.rubber.dp.toPx(), it, style = Outline(1.5.dp.toPx())) }
}

@Composable
private fun PenColorRow(pen: PenStrokes) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        PenColors.forEach { (value, name) ->
            val label = stringResource(name)
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (pen.color == value && !pen.isErasing) Well else Color.Transparent)
                    .pointerInput(value) { detectTapGestures {
                        pen.color = value
                        pen.use(pen.isMarker)
                    } }
                    .semantics {
                        role = Role.RadioButton
                        selected = pen.color == value && !pen.isErasing
                        contentDescription = label
                    }
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(Color(value))
                    .border(1.dp, Ink.copy(alpha = 0.6f), CircleShape)
            )
        }
    }
}

@Composable
private fun PenSizeRow(pen: PenStrokes) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(52.dp)) {
            if (pen.isErasing) {
                drawCircle(Ink, pen.rubber.dp.toPx().coerceAtMost(size.minDimension / 2f), style = Outline(1.5.dp.toPx()))
            } else {
                drawCircle(Color(pen.color), (pen.shownWidth * pen.longest / 2f).coerceIn(1.dp.toPx(), size.minDimension / 2f))
                drawCircle(Ink.copy(alpha = 0.5f), size.minDimension / 2f, style = Outline(1.dp.toPx()))
            }
        }
        SizeSlider(
            share = pen.share,
            label = stringResource(if (pen.isErasing) R.string.eraser_size else R.string.pen_size),
            track = Well,
            knob = Ink,
            modifier = Modifier.weight(1f).padding(start = 8.dp)
        ) { pen.share = it }
    }
}

@Composable
private fun PenToolRow(pen: PenStrokes) {
    val isMarker = pen.isMarker && !pen.isErasing
    val isPen = !pen.isMarker && !pen.isErasing
    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        fun tint(isOn: Boolean) = if (isOn) PaperPalette.LinkInk else Ink
        fun well(isOn: Boolean) = if (isOn) Ink else Well
        PaperRoundButton(PaperIcons.MorphEdit, stringResource(R.string.pen), { pen.use() }, tint = tint(isPen), well = well(isPen))
        PaperRoundButton(
            PaperIcons.MorphHighlighter,
            stringResource(R.string.highlighter),
            { pen.use(marker = true) },
            tint = tint(isMarker),
            well = well(isMarker)
        )
        PaperRoundButton(
            PaperIcons.MorphEraser,
            stringResource(R.string.eraser),
            { pen.use(eraser = true) },
            tint = tint(pen.isErasing),
            well = well(pen.isErasing)
        )
        PaperRoundButton(
            PaperIcons.MorphUndoArrow,
            stringResource(R.string.undo),
            { pen.undo() },
            enabled = pen.canUndo,
            tint = Ink,
            well = Well
        )
        PaperRoundButton(
            PaperIcons.MorphRedoArrow,
            stringResource(R.string.redo),
            { pen.redo() },
            enabled = pen.canRedo,
            tint = Ink,
            well = Well
        )
    }
}
