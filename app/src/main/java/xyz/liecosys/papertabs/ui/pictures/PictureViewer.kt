// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.pictures

import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.calculateCentroid
import kotlin.math.sqrt
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.foundation.border
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke as Outline
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureBitmaps
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.pictures.Stroke
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val VIEW_SIDE = 2560
private const val MOST_ZOOM = 6f
private const val SMALLEST_CUT = 0.1f
private const val MOST_POINTS = 4_000
private const val MOST_KEPT = 50_000

private val Ink = Color(0xFFF4F0E6)
private val Night = Color(0xFF141311)
private val Well = Color(0x33FFFFFF)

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

internal class ViewedPicture(val key: Long, val picture: Picture)

private enum class Tool { Look, Crop, Draw }

@Composable
internal fun PictureViewer(
    store: PictureStore,
    pictures: List<ViewedPicture>,
    first: Long,
    from: (Long) -> Rect?,
    canChange: Boolean,
    onChange: (Long, Picture) -> Unit,
    onShare: (Picture) -> Unit,
    onDelete: (Long) -> Unit,
    onClosed: () -> Unit
) {
    val start = pictures.indexOfFirst { it.key == first }
    if (start < 0) {
        LaunchedEffect(Unit) { onClosed() }
        return
    }
    val pager = rememberPagerState(initialPage = start) { pictures.size }
    val shown = pictures[pager.currentPage.coerceIn(pictures.indices)]
    var tool by remember { mutableStateOf(Tool.Look) }
    var zoomed by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var size by remember { mutableStateOf(Size.Zero) }
    val closed by rememberUpdatedState(onClosed)
    val close = {
        scope.launch {
            progress.animateTo(0f, PaperMotion.back())
            closed()
        }
        Unit
    }
    LaunchedEffect(Unit) { progress.animateTo(1f, PaperMotion.open()) }
    BackHandler { if (tool == Tool.Look) close() else tool = Tool.Look }

    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { } }
            .graphicsLayer {
                size = this.size
                val small = from(shown.key)
                val p = progress.value
                if (small != null && this.size.width > 0f) {
                    val scale = small.width / this.size.width + (1f - small.width / this.size.width) * p
                    scaleX = scale
                    scaleY = scale
                    translationX = (small.center.x - this.size.width / 2f) * (1f - p)
                    translationY = (small.center.y - this.size.height / 2f) * (1f - p)
                }
                alpha = (p * 3f).coerceIn(0f, 1f)
            }
            .background(Night)
            .safeDrawingPadding()
    ) {
        when (tool) {
            Tool.Look -> Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PaperRoundButton(PaperIcons.MorphBackArrow, stringResource(R.string.back), { close() }, tint = Ink, well = Well)
                    Text(
                        text = if (pictures.size > 1) stringResource(R.string.picture_position, pager.currentPage + 1, pictures.size) else "",
                        color = Ink,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
                    )
                }
                HorizontalPager(pager, Modifier.weight(1f), userScrollEnabled = !zoomed, key = { pictures[it].key }) { page ->
                    ZoomablePicture(store, pictures[page].picture, page == pager.currentPage) { zoomed = it }
                }
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    if (canChange) {
                        PaperRoundButton(PaperIcons.MorphCrop, stringResource(R.string.crop_and_rotate), { tool = Tool.Crop }, tint = Ink, well = Well)
                        PaperRoundButton(PaperIcons.MorphEdit, stringResource(R.string.draw), { tool = Tool.Draw }, tint = Ink, well = Well)
                    }
                    PaperRoundButton(PaperIcons.MorphShare, stringResource(R.string.share), { onShare(shown.picture) }, tint = Ink, well = Well)
                    if (canChange) {
                        PaperRoundButton(PaperIcons.MorphTrashIdle, stringResource(R.string.delete_picture), {
                            onDelete(shown.key)
                            close()
                        }, tint = Ink, well = Well)
                    }
                }
            }
            Tool.Crop -> CropPage(store, shown.picture, { tool = Tool.Look }) {
                onChange(shown.key, it)
                tool = Tool.Look
            }
            Tool.Draw -> DrawPage(store, shown.picture, { tool = Tool.Look }) {
                onChange(shown.key, it)
                tool = Tool.Look
            }
        }
    }
}

@Composable
private fun ZoomablePicture(store: PictureStore, picture: Picture, isCurrent: Boolean, onZoom: (Boolean) -> Unit) {
    val loaded = rememberPicture(store, picture, VIEW_SIDE)
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(isCurrent, picture) {
        scale = 1f
        offset = Offset.Zero
        if (isCurrent) onZoom(false)
    }
    val description = stringResource(R.string.picture)
    fun held(next: Offset, width: Int, height: Int) = Offset(
        next.x.coerceIn(-width * (scale - 1f) / 2f, width * (scale - 1f) / 2f),
        next.y.coerceIn(-height * (scale - 1f) / 2f, height * (scale - 1f) / 2f)
    )
    Box(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = description }
            .pointerInput(picture) {
                detectTapGestures(onDoubleTap = {
                    scale = if (scale > 1f) 1f else 2.5f
                    offset = Offset.Zero
                    onZoom(scale > 1f)
                })
            }
            .pointerInput(picture) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size > 1 || scale > 1f) {
                            scale = (scale * event.calculateZoom()).coerceIn(1f, MOST_ZOOM)
                            offset = held(offset + event.calculatePan(), this@pointerInput.size.width, this@pointerInput.size.height)
                            onZoom(scale > 1f)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        val bitmap = loaded.bitmap
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
            )
        } else if (loaded.isMissing) {
            Text(stringResource(R.string.picture_unreadable), color = Ink)
        }
    }
}

private fun fitted(width: Int, height: Int, inWidth: Float, inHeight: Float): Rect {
    val scale = min(inWidth / width, inHeight / height)
    val w = width * scale
    val h = height * scale
    return Rect(Offset((inWidth - w) / 2f, (inHeight - h) / 2f), Size(w, h))
}

private enum class Grip { TopLeft, TopRight, BottomLeft, BottomRight, Inside }

@Composable
private fun CropPage(store: PictureStore, picture: Picture, onCancel: () -> Unit, onDone: (Picture) -> Unit) {
    var working by remember { mutableStateOf(picture) }
    val whole = remember(working.blob, working.strokes) { working.copy(turns = 0, left = 0f, top = 0f, right = 1f, bottom = 1f) }
    val loaded = rememberPicture(store, whole, VIEW_SIDE)
    val gutter = with(LocalDensity.current) { 28.dp.toPx() }
    var isAsking by remember { mutableStateOf(false) }
    val leave = { if (working == picture) onCancel() else isAsking = true }
    BackHandler(onBack = leave)
    if (isAsking) UnsavedDialog({ isAsking = false }, onCancel) { onDone(working) }
    Column(Modifier.fillMaxSize()) {
        ToolHeader(stringResource(R.string.crop_and_rotate), leave) { onDone(working) }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val isSideways = working.turns % 2 != 0
            val area = fitted(
                if (isSideways) whole.height else whole.width,
                if (isSideways) whole.width else whole.height,
                constraints.maxWidth - 2 * gutter,
                constraints.maxHeight - 2 * gutter
            ).translate(gutter, gutter)
            val bitmap = loaded.bitmap
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(area) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            fun corner(x: Float, y: Float) = Offset(area.left + x * area.width, area.top + y * area.height)
                            val corners = listOf(
                                Grip.TopLeft to corner(working.left, working.top),
                                Grip.TopRight to corner(working.right, working.top),
                                Grip.BottomLeft to corner(working.left, working.bottom),
                                Grip.BottomRight to corner(working.right, working.bottom)
                            )
                            val grip = corners.minBy { (it.second - down.position).getDistance() }
                                .takeIf { (it.second - down.position).getDistance() < gutter * 2 }?.first ?: Grip.Inside
                            do {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val by = change.positionChange()
                                val dx = by.x / area.width
                                val dy = by.y / area.height
                                val now = working
                                working = when (grip) {
                                    Grip.Inside -> {
                                        val x = dx.coerceIn(-now.left, 1f - now.right)
                                        val y = dy.coerceIn(-now.top, 1f - now.bottom)
                                        now.copy(left = now.left + x, right = now.right + x, top = now.top + y, bottom = now.bottom + y)
                                    }
                                    else -> {
                                        val isLeft = grip == Grip.TopLeft || grip == Grip.BottomLeft
                                        val isTop = grip == Grip.TopLeft || grip == Grip.TopRight
                                        now.copy(
                                            left = if (isLeft) (now.left + dx).coerceIn(0f, now.right - SMALLEST_CUT) else now.left,
                                            right = if (isLeft) now.right else (now.right + dx).coerceIn(now.left + SMALLEST_CUT, 1f),
                                            top = if (isTop) (now.top + dy).coerceIn(0f, now.bottom - SMALLEST_CUT) else now.top,
                                            bottom = if (isTop) now.bottom else (now.bottom + dy).coerceIn(now.top + SMALLEST_CUT, 1f)
                                        )
                                    }
                                }
                                change.consume()
                            } while (change.pressed)
                        }
                    }
            ) {
                if (bitmap != null) {
                    val width = if (isSideways) area.height else area.width
                    val height = if (isSideways) area.width else area.height
                    rotate(working.turns * 90f, area.center) {
                        drawImage(
                            bitmap.asImageBitmap(),
                            dstOffset = IntOffset((area.center.x - width / 2f).toInt(), (area.center.y - height / 2f).toInt()),
                            dstSize = androidx.compose.ui.unit.IntSize(width.toInt(), height.toInt())
                        )
                    }
                }
                val cut = Rect(
                    area.left + working.left * area.width,
                    area.top + working.top * area.height,
                    area.left + working.right * area.width,
                    area.top + working.bottom * area.height
                )
                val dim = Color(0x99000000)
                drawRect(dim, area.topLeft, Size(area.width, cut.top - area.top))
                drawRect(dim, Offset(area.left, cut.bottom), Size(area.width, area.bottom - cut.bottom))
                drawRect(dim, Offset(area.left, cut.top), Size(cut.left - area.left, cut.height))
                drawRect(dim, Offset(cut.right, cut.top), Size(area.right - cut.right, cut.height))
                drawRect(Ink, cut.topLeft, cut.size, style = Outline(2.dp.toPx()))
                listOf(cut.topLeft, cut.topRight, cut.bottomLeft, cut.bottomRight).forEach { drawCircle(Ink, 8.dp.toPx(), it) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            PaperRoundButton(PaperIcons.MorphRestoreArrow, stringResource(R.string.rotate), { working = working.turned() }, tint = Ink, well = Well)
            PaperRoundButton(PaperIcons.MorphUndoArrow, stringResource(R.string.undo_crop), {
                working = working.copy(left = 0f, top = 0f, right = 1f, bottom = 1f)
            }, tint = Ink, well = Well)
        }
    }
}

@Composable
private fun DrawPage(store: PictureStore, picture: Picture, onCancel: () -> Unit, onDone: (Picture) -> Unit) {
    val full = stringResource(R.string.drawing_full)
    val bare = remember(picture) { picture.copy(strokes = emptyList()) }
    val loaded = rememberPicture(store, bare, VIEW_SIDE)
    var strokes by remember { mutableStateOf(picture.strokes) }
    val undo = remember { mutableStateListOf<List<Stroke>>() }
    val redo = remember { mutableStateListOf<List<Stroke>>() }
    var color by remember { mutableStateOf(PenColors[2].first) }
    var width by remember { mutableFloatStateOf(DrawSizes.pen) }
    var rubber by remember { mutableFloatStateOf(DrawSizes.rubber) }
    var rubbing by remember { mutableStateOf<Offset?>(null) }
    var isMarker by remember { mutableStateOf(false) }
    var isErasing by remember { mutableStateOf(false) }
    val keep: (List<Stroke>) -> Unit = { next ->
        undo.add(strokes)
        redo.clear()
        strokes = next
    }
    var picturePixels by remember { mutableFloatStateOf(0f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    var isAsking by remember { mutableStateOf(false) }
    val leave = { if (strokes == picture.strokes) onCancel() else isAsking = true }
    BackHandler(onBack = leave)
    if (isAsking) UnsavedDialog({ isAsking = false }, onCancel) { onDone(picture.copy(strokes = strokes)) }
    Column(Modifier.fillMaxSize()) {
        ToolHeader(stringResource(R.string.draw), leave) { onDone(picture.copy(strokes = strokes)) }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
            val area = fitted(bare.shownWidth, bare.shownHeight, constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
            val fullWidth = area.width / (bare.right - bare.left)
            val fullHeight = area.height / (bare.bottom - bare.top)
            val longest = max(fullWidth, fullHeight)
            SideEffect { picturePixels = longest }
            fun view(): Rect {
                val w = area.width * zoom
                val h = area.height * zoom
                return Rect(area.center + pan - Offset(w / 2f, h / 2f), Size(w, h))
            }
            val bitmap = loaded.bitmap
            Canvas(
                Modifier.fillMaxSize().clipToBounds().pointerInput(area, color, width, rubber, isMarker, isErasing) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val before = strokes
                        val redone = redo.toList()
                        var isKept = false
                        var isZooming = false
                        val points = ArrayList<Float>()
                        val weights = ArrayList<Float>()
                        val isFree = !isErasing && !isMarker
                        var smooth = down.position
                        var weight = 1f
                        var last = down.position
                        var time = down.uptimeMillis
                        fun add(at: Offset) {
                            val shown = view()
                            val (x, y) = bare.originalPoint(
                                ((at.x - shown.left) / shown.width).coerceIn(0f, 1f),
                                ((at.y - shown.top) / shown.height).coerceIn(0f, 1f)
                            )
                            points.add(x)
                            points.add(y)
                            if (isFree) weights.add(weight)
                        }
                        fun stroke(): Stroke {
                            val wide = if (isErasing) rubber.dp.toPx() * 2f / longest else if (isMarker) width * MARKER_TIMES else width
                            return Stroke(color, wide / zoom, isMarker && !isErasing, points.toList(), isErasing, weights.toList())
                        }
                        fun begin() {
                            if (isErasing && before.all { it.isEraser }) return
                            if (before.sumOf { it.points.size } >= MOST_KEPT) {
                                PaperSonarController.show(full)
                                return
                            }
                            add(down.position)
                            keep(before + stroke())
                            isKept = true
                        }
                        begin()
                        if (isErasing) rubbing = down.position
                        do {
                            val event = awaitPointerEvent()
                            if (event.changes.count { it.pressed } > 1) {
                                if (!isZooming && isKept) {
                                    strokes = undo.removeAt(undo.lastIndex)
                                    redo.addAll(redone)
                                    isKept = false
                                }
                                isZooming = true
                                rubbing = null
                                val next = (zoom * event.calculateZoom()).coerceIn(1f, MOST_ZOOM)
                                val middle = event.calculateCentroid(useCurrent = false)
                                if (middle.isSpecified) {
                                    val moved = (area.center + pan - middle) * (next / zoom) + middle + event.calculatePan() - area.center
                                    val x = area.width * (next - 1f) / 2f
                                    val y = area.height * (next - 1f) / 2f
                                    pan = Offset(moved.x.coerceIn(-x, x), moved.y.coerceIn(-y, y))
                                    zoom = next
                                }
                            } else if (!isZooming) {
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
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
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                        rubbing = null
                    }
                }
            ) {
                val shown = view()
                if (bitmap != null) {
                    drawImage(
                        bitmap.asImageBitmap(),
                        dstOffset = IntOffset(shown.left.toInt(), shown.top.toInt()),
                        dstSize = androidx.compose.ui.unit.IntSize(shown.width.toInt(), shown.height.toInt())
                    )
                }
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    native.save()
                    native.clipRect(shown.left, shown.top, shown.right, shown.bottom)
                    PictureBitmaps.draw(native, strokes, fullWidth * zoom, fullHeight * zoom) { x, y ->
                        val (u, v) = bare.shownPoint(x, y)
                        shown.left + u * shown.width to shown.top + v * shown.height
                    }
                    native.restore()
                }
                rubbing?.let { drawCircle(Ink, rubber.dp.toPx(), it, style = Outline(1.5.dp.toPx())) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            PenColors.forEach { (value, name) ->
                val label = stringResource(name)
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (color == value && !isErasing) Well else Color.Transparent)
                        .pointerInput(value) { detectTapGestures {
                            color = value
                            isErasing = false
                        } }
                        .semantics {
                            role = Role.RadioButton
                            selected = color == value && !isErasing
                            contentDescription = label
                        }
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color(value))
                        .border(1.dp, Ink.copy(alpha = 0.6f), CircleShape)
                )
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val shownRubber = rubber
            val shownWidth = if (isMarker) width * MARKER_TIMES else width
            Canvas(Modifier.size(52.dp)) {
                if (isErasing) {
                    drawCircle(Ink, shownRubber.dp.toPx().coerceAtMost(size.minDimension / 2f), style = Outline(1.5.dp.toPx()))
                } else {
                    drawCircle(Color(color), (shownWidth * picturePixels / 2f).coerceIn(1.dp.toPx(), size.minDimension / 2f))
                    drawCircle(Ink.copy(alpha = 0.5f), size.minDimension / 2f, style = Outline(1.dp.toPx()))
                }
            }
            SizeSlider(
                share = if (isErasing) {
                    (rubber - SMALLEST_RUBBER) / (LARGEST_RUBBER - SMALLEST_RUBBER)
                } else {
                    sqrt((width - THINNEST) / (THICKEST - THINNEST))
                },
                label = stringResource(if (isErasing) R.string.eraser_size else R.string.pen_size),
                track = Well,
                knob = Ink,
                modifier = Modifier.weight(1f).padding(start = 8.dp)
            ) { share ->
                if (isErasing) {
                    rubber = SMALLEST_RUBBER + share * (LARGEST_RUBBER - SMALLEST_RUBBER)
                    DrawSizes.rubber = rubber
                } else {
                    width = THINNEST + share * share * (THICKEST - THINNEST)
                    DrawSizes.pen = width
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            fun tint(isOn: Boolean) = if (isOn) PaperPalette.LinkInk else Ink
            fun well(isOn: Boolean) = if (isOn) Ink else Well
            PaperRoundButton(PaperIcons.MorphEdit, stringResource(R.string.pen), {
                isMarker = false
                isErasing = false
            }, tint = tint(!isMarker && !isErasing), well = well(!isMarker && !isErasing))
            PaperRoundButton(PaperIcons.MorphHighlighter, stringResource(R.string.highlighter), {
                isMarker = true
                isErasing = false
            }, tint = tint(isMarker && !isErasing), well = well(isMarker && !isErasing))
            PaperRoundButton(PaperIcons.MorphEraser, stringResource(R.string.eraser), { isErasing = true }, tint = tint(isErasing), well = well(isErasing))
            PaperRoundButton(PaperIcons.MorphUndoArrow, stringResource(R.string.undo), {
                if (undo.isNotEmpty()) {
                    redo.add(strokes)
                    strokes = undo.removeAt(undo.lastIndex)
                }
            }, enabled = undo.isNotEmpty(), tint = Ink, well = Well)
            PaperRoundButton(PaperIcons.MorphRedoArrow, stringResource(R.string.redo), {
                if (redo.isNotEmpty()) {
                    undo.add(strokes)
                    strokes = redo.removeAt(redo.lastIndex)
                }
            }, enabled = redo.isNotEmpty(), tint = Ink, well = Well)
        }
    }
}

@Composable
internal fun UnsavedDialog(onKeep: () -> Unit, onDiscard: () -> Unit, onSave: () -> Unit) {
    PaperAlertDialog(
        onDismissRequest = onKeep,
        title = { Text(stringResource(R.string.save_picture_title)) },
        dismissButton = {
            PaperButton(onClick = onKeep) { Text(stringResource(R.string.keep_editing)) }
            PaperButton(destructive = true, onClick = onDiscard) { Text(stringResource(R.string.discard)) }
        },
        confirmButton = { PaperButton(primary = true, onClick = onSave) { Text(stringResource(R.string.save)) } }
    )
}

@Composable
private fun ToolHeader(title: String, onCancel: () -> Unit, onDone: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        PaperRoundButton(PaperIcons.MorphCloseX, stringResource(R.string.cancel), onCancel, tint = Ink, well = Well)
        Text(text = title, color = Ink, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
        PaperRoundButton(PaperIcons.MorphCheck, stringResource(R.string.done), onDone, tint = Ink, well = Well)
    }
}
