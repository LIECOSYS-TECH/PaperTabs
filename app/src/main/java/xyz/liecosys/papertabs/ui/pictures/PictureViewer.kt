// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.pictures

import android.graphics.Bitmap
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke as Outline
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureBitmaps
import xyz.liecosys.papertabs.data.pictures.PictureImport
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.repository.Retouch
import xyz.liecosys.papertabs.data.sketch.SketchImage
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperRoundButton
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.theme.PaperMotion

internal const val VIEW_SIDE = 2560
internal const val MOST_ZOOM = 6f
private const val SMALLEST_CUT = 0.1f

internal val Ink = Color(0xFFF4F0E6)
private val Night = Color(0xFF141311)
internal val Well = Color(0x33FFFFFF)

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
    onClosed: () -> Unit,
    retouch: Retouch? = null,
    onRetouch: (Retouch?) -> Unit = {}
) {
    val start = pictures.indexOfFirst { it.key == first }
    if (start < 0) {
        LaunchedEffect(Unit) { onClosed() }
        return
    }
    val pager = rememberPagerState(initialPage = start) { pictures.size }
    val shown = pictures[pager.currentPage.coerceIn(pictures.indices)]
    val waiting = remember { retouch?.takeIf { it.picture.blob == shown.picture.blob && canChange } }
    var tool by remember { mutableStateOf(if (waiting == null) Tool.Look else if (waiting.isCrop) Tool.Crop else Tool.Draw) }
    var isFirst by remember { mutableStateOf(waiting != null) }
    LaunchedEffect(tool) {
        if (tool != Tool.Look) return@LaunchedEffect
        isFirst = false
        onRetouch(null)
    }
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
                        text = if (pictures.size > 1) stringResource(
                            R.string.picture_position,
                            pager.currentPage + 1,
                            pictures.size
                        ) else "",
                        color = Ink,
                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
                    )
                }
                HorizontalPager(pager, Modifier.weight(1f), userScrollEnabled = !zoomed, key = { pictures[it].key }) { page ->
                    ZoomablePicture(store, pictures[page].picture, page == pager.currentPage) { zoomed = it }
                }
                PictureActions(canChange, { tool = it }, { onShare(shown.picture) }) {
                    onDelete(shown.key)
                    close()
                }
            }
            Tool.Crop -> CropPage(
                store,
                shown.picture,
                { tool = Tool.Look },
                waiting?.picture?.takeIf { isFirst },
                { onRetouch(it?.let { now -> Retouch(now, isCrop = true) }) }
            ) {
                onChange(shown.key, it)
                tool = Tool.Look
            }
            Tool.Draw -> DrawPage(
                store,
                shown.picture,
                { tool = Tool.Look },
                waiting?.picture?.takeIf { isFirst },
                { onRetouch(it?.let { now -> Retouch(now, isCrop = false) }) }
            ) {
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

internal fun fitted(width: Int, height: Int, inWidth: Float, inHeight: Float): Rect {
    val scale = min(inWidth / width, inHeight / height)
    val w = width * scale
    val h = height * scale
    return Rect(Offset((inWidth - w) / 2f, (inHeight - h) / 2f), Size(w, h))
}

private enum class Grip { TopLeft, TopRight, BottomLeft, BottomRight, Inside }

@Composable
internal fun BoardCrop(store: PictureStore, image: SketchImage, onCancel: () -> Unit, onFailed: () -> Unit, onDone: (SketchImage) -> Unit) {
    val scope = rememberCoroutineScope()
    val picture by produceState<Picture?>(null, image) {
        value = withContext(Dispatchers.IO) { runCatching { store.add(image.bytes, image.width, image.height) }.getOrNull() }
        if (value == null) onFailed()
    }
    DisposableEffect(image) { onDispose { picture?.let { runCatching { store.delete(listOf(it.blob)) } } } }
    Box(Modifier.fillMaxSize().background(Color(0xFF141311)).pointerInput(Unit) { detectTapGestures { } }) {
        picture?.let { now ->
            CropPage(store, now, onCancel) { cut ->
                scope.launch {
                    val made = withContext(Dispatchers.Default) { runCatching { cutOut(store, image, cut) }.getOrNull() }
                    if (made == null) onFailed() else onDone(made)
                }
            }
        }
    }
}

private fun cutOut(store: PictureStore, image: SketchImage, cut: Picture): SketchImage? {
    val bitmap = listOf(1, 2, 4).firstNotNullOfOrNull { PictureBitmaps.load(store, cut, PictureImport.LARGEST_SIDE / it) } ?: return null
    val isPng = image.bytes.size > 1 && image.bytes[1] == 'P'.code.toByte()
    val out = ByteArrayOutputStream()
    check(bitmap.compress(if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 92, out))
    return SketchImage(out.toByteArray(), bitmap.width, bitmap.height)
}

@Composable
private fun CropPage(
    store: PictureStore, picture: Picture, onCancel: () -> Unit, start: Picture? = null,
    onWorking: (Picture?) -> Unit = {}, onDone: (Picture) -> Unit
) {
    var working by remember { mutableStateOf(start ?: picture) }
    SideEffect { onWorking(working.takeIf { it != picture }) }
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
                            val grip = gripAt(down.position, area, working, gutter)
                            do {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                val by = change.positionChange()
                                val dx = by.x / area.width
                                val dy = by.y / area.height
                                working = moved(working, grip, dx, dy)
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
                            dstSize = IntSize(width.toInt(), height.toInt())
                        )
                    }
                }
                drawCut(area, working)
            }
        }
        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            PaperRoundButton(
                PaperIcons.MorphRestoreArrow,
                stringResource(R.string.rotate),
                { working = working.turned() },
                tint = Ink,
                well = Well
            )
            PaperRoundButton(PaperIcons.MorphUndoArrow, stringResource(R.string.undo_crop), {
                working = working.copy(left = 0f, top = 0f, right = 1f, bottom = 1f)
            }, enabled = working.left != 0f || working.top != 0f || working.right != 1f || working.bottom != 1f, tint = Ink, well = Well)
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
internal fun ToolHeader(title: String, onCancel: () -> Unit, onDone: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        PaperRoundButton(PaperIcons.MorphCloseX, stringResource(R.string.cancel), onCancel, tint = Ink, well = Well)
        Text(text = title, color = Ink, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
        PaperRoundButton(PaperIcons.MorphCheck, stringResource(R.string.done), onDone, tint = Ink, well = Well)
    }
}

private fun moved(now: Picture, grip: Grip, dx: Float, dy: Float): Picture {
    return when (grip) {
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
}

private fun DrawScope.drawCut(area: Rect, working: Picture) {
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

private fun gripAt(at: Offset, area: Rect, working: Picture, gutter: Float): Grip {
    fun corner(x: Float, y: Float) = Offset(area.left + x * area.width, area.top + y * area.height)
    val corners = listOf(
        Grip.TopLeft to corner(working.left, working.top),
        Grip.TopRight to corner(working.right, working.top),
        Grip.BottomLeft to corner(working.left, working.bottom),
        Grip.BottomRight to corner(working.right, working.bottom)
    )
    return corners.minBy { (it.second - at).getDistance() }
        .takeIf { (it.second - at).getDistance() < gutter * 2 }?.first ?: Grip.Inside
}

@Composable
private fun PictureActions(canChange: Boolean, onTool: (Tool) -> Unit, onShare: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
        if (canChange) {
            PaperRoundButton(PaperIcons.MorphCrop, stringResource(R.string.crop_and_rotate), { onTool(Tool.Crop) }, tint = Ink, well = Well)
            PaperRoundButton(PaperIcons.MorphEdit, stringResource(R.string.draw), { onTool(Tool.Draw) }, tint = Ink, well = Well)
        }
        PaperRoundButton(PaperIcons.MorphShare, stringResource(R.string.share), onShare, tint = Ink, well = Well)
        if (canChange) {
            PaperRoundButton(PaperIcons.MorphTrashIdle, stringResource(R.string.delete_picture), onDelete, tint = Ink, well = Well)
        }
    }
}
