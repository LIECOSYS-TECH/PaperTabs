// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.CheckBox
import androidx.glance.appwidget.CheckboxDefaults
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.ToggleableStateKey
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.selectableGroup
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlin.math.sin
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.numberLines
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureBitmaps
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.data.voice.lengthText
import xyz.liecosys.papertabs.quickcapture.writeNoteIntent
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private val KEY_NOTE_ID = ActionParameters.Key<Long>("noteId")
private val KEY_LINE_ID = ActionParameters.Key<Long>("lineId")
private const val MORE_LINES_ITEM_ID = 0L
private const val BOX_DP = 32f

class ToggleWidgetLineAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val app = context.applicationContext as? PaperTabsApp ?: return
        val noteId = parameters[KEY_NOTE_ID] ?: return
        val lineId = parameters[KEY_LINE_ID] ?: return
        val isChecked = parameters[ToggleableStateKey] ?: return
        WidgetOptimistic.set(lineId, isChecked)
        val isSaved = app.appScope.async {
            runCatching {
                val appWidgetId = GlanceAppWidgetManager(app).getAppWidgetId(glanceId)
                !WidgetLock.isLockedFor(app, appWidgetId) && app.repository.setLineChecked(noteId, lineId, isChecked)
            }.getOrDefault(false)
        }.await()
        if (isSaved) {
            WidgetOptimistic.awaitShown(lineId, isChecked)
        } else {
            WidgetOptimistic.clear(lineId)
            PaperNoteWidget().update(app, glanceId)
        }
    }
}

class PaperNoteWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact
    override val previewSizeMode: PreviewSizeMode = SizeMode.Responsive(setOf(DpSize(160.dp, 170.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appContext = context.applicationContext
        (appContext as? PaperTabsApp)?.removeExpiredNotes()
        val appWidgetId = GlanceAppWidgetManager(appContext).getAppWidgetId(id)
        awaitVault(appContext)
        val view = widgetNoteFlow(appContext, appWidgetId)
        val first = view.first()
        provideContent {
            EditorWidgetRefresh.Following(appWidgetId)
            val shown by remember { EditorWidgetRefresh.calmWhileEditing(view) }.collectAsState(first)
            val alpha by remember { PaperNoteWidgetPrefs.observeWidgetAlpha(appContext, appWidgetId) }
                .collectAsState(PaperNoteWidgetPrefs.getWidgetAlpha(appContext, appWidgetId))
            val theme by remember { PaperNoteWidgetPrefs.observeWidgetTheme(appContext, appWidgetId) }
                .collectAsState(PaperNoteWidgetPrefs.getWidgetTheme(appContext, appWidgetId))
            val font by AppSettings.currentStyle.collectAsState()
            NoteWidgetContent(shown, appWidgetId, alpha, theme, font.key)
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val theme = AppSettings.themeMode.value
        val font = AppSettings.currentStyle.value.key
        provideContent { NoteWidgetContent(WidgetPreviews.note(context), 0, 1f, theme, font) }
    }
}

private fun tiltGap(across: Dp): Dp = ((across.value / 2 - 20f) * sin(Math.toRadians(1.4)).toFloat() + 1f).coerceAtLeast(1f).dp

@Composable
private fun TiltedPaper(content: @Composable () -> Unit) =
    Row(modifier = GlanceModifier.fillMaxSize().selectableGroup(), verticalAlignment = Alignment.Top) {
        Box(modifier = GlanceModifier.fillMaxSize(), content = content)
    }

@Composable
internal fun NoteWidgetContent(view: WidgetView, appWidgetId: Int, alpha: Float, theme: ThemeMode, fontKey: String) {
    val context = LocalContext.current
    val size = LocalSize.current
    val isLow = size.height < 95.dp
    val side = if (isLow) 12 else 15
    val gapSide = tiltGap(size.height)
    val gapEnd = tiltGap(size.width)
    val widthDp = (size.width.value - gapSide.value * 2 - side * 2 - 2).coerceAtLeast(64f)
    val ink = WidgetInk(context, theme)
    val colorHex = (view as? WidgetView.Shown)?.item?.note?.colorHex ?: PaperPalette.DefaultColorHex

    val aboveEdge = if (isLow) 7.dp else 9.dp
    TiltedPaper {
        Box(modifier = GlanceModifier.fillMaxSize().padding(start = gapSide, end = gapSide, top = aboveEdge + gapEnd, bottom = gapEnd)) {
            Box(modifier = GlanceModifier.widgetPaper(ink.paper(colorHex), alpha), contentAlignment = Alignment.TopCenter) {
                Image(
                    provider = ImageProvider(R.drawable.widget_edge),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    colorFilter = ColorFilter.tint(ColorProvider(ink.edge(colorHex))),
                    modifier = GlanceModifier.fillMaxSize()
                )
                Column(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .padding(start = side.dp, end = side.dp, top = if (isLow) 8.dp else 14.dp, bottom = if (isLow) 6.dp else 12.dp)
                ) {
                    when (view) {
                        is WidgetView.Shown -> NoteText(view, ink, widthDp, isLow, fontKey)
                        WidgetView.AppLocked -> WidgetMessage(
                            ink = ink,
                            title = context.getString(R.string.widget_locked),
                            about = context.getString(R.string.widget_locked_about),
                            widthDp = widthDp,
                            onTap = openAppIntent(context),
                            icon = R.drawable.widget_ic_lock
                        )
                        WidgetView.NoNotes -> WidgetMessage(
                            ink = ink,
                            title = context.getString(R.string.app_name),
                            about = context.getString(R.string.widget_write),
                            widthDp = widthDp,
                            onTap = writeNoteIntent(context),
                            icon = R.drawable.widget_ic_add,
                            smallHeight = 80.dp
                        )
                        else -> WidgetMessage(
                            ink = ink,
                            title = context.getString(
                                when (view) {
                                    WidgetView.NoteLocked -> R.string.widget_note_locked
                                    WidgetView.InTrash -> R.string.widget_note_in_trash
                                    WidgetView.Unreadable -> R.string.widget_note_unreadable
                                    else -> R.string.widget_note_gone
                                }
                            ),
                            about = context.getString(R.string.widget_choose_another),
                            widthDp = widthDp,
                            onTap = chooseNoteIntent(context, appWidgetId),
                            smallHeight = 80.dp
                        )
                    }
                }
            }
        }
        Box(modifier = GlanceModifier.fillMaxSize().padding(top = gapEnd), contentAlignment = Alignment.TopCenter) {
            Image(
                provider = ImageProvider(R.drawable.widget_tape_bg),
                contentDescription = null,
                modifier = GlanceModifier.width(if (isLow) 40.dp else 50.dp).height(if (isLow) 14.dp else 18.dp)
            )
        }
    }
}

private class LinePicture(
    val line: NoteLineEntity,
    val isBox: Boolean,
    val isChecked: Boolean,
    val picture: TextPicture,
    val image: Bitmap? = null
)

private const val INDENT_DP = 18f
private const val PICTURES_SHOWN = 2
private const val PICTURE_SIDE = 360
private val PICTURE_HEIGHT = 120.dp

private fun linePictures(
    context: Context,
    lines: List<NoteLineEntity>,
    ticks: Map<Long, Boolean>,
    ink: WidgetInk,
    widthDp: Float
): List<LinePicture> {
    val budget = PictureBudget()
    val numbers = numberLines(lines)
    val showsPictures = AppSettings.widgetPictures.value
    var images = 0
    return buildList {
        for ((index, line) in lines.withIndex()) {
            if (line.picture != null) {
                val shown = Picture.read(line.picture)
                val image = if (showsPictures && images < PICTURES_SHOWN) {
                    shown?.let { PictureBitmaps.load(PictureStore(context), it, PICTURE_SIDE) }
                } else {
                    null
                }
                if (image != null) images++
                val mark = WidgetTextRenderer.draw(
                    context,
                    shown?.voice?.let { "\u266A " + context.getString(R.string.voice_note) + " " + lengthText(it.durationMs) }
                        ?: ("\u25A3 " + context.getString(if (shown?.isSketch == true) R.string.drawing_board else R.string.picture)),
                    TextLook(13.5f, ink.quiet, widthDp, maxLines = 1)
                )
                add(LinePicture(line, isBox = false, isChecked = false, picture = mark, image = image))
                continue
            }
            val isBox = line.isChecklist || line.lineType == NoteLineEntity.TYPE_CHECKBOX
            val room = if (line.isIndented) widthDp - INDENT_DP else widthDp
            val isChecked = ticks[line.id] ?: line.isChecked
            val picture = if (isBox) {
                WidgetTextRenderer.draw(
                    context,
                    line.text,
                    TextLook(
                        sizeSp = 13.5f,
                        color = if (isChecked) ink.quiet else ink.text,
                        widthDp = (room - BOX_DP).coerceAtLeast(40f),
                        maxLines = 8,
                        isStruck = isChecked
                    )
                )
            } else {
                val text = when {
                    numbers[index] > 0 -> "${numbers[index]}. ${line.text}"
                    line.lineType == NoteLineEntity.TYPE_BULLET -> "\u2022 ${line.text}"
                    else -> line.text
                }
                WidgetTextRenderer.draw(context, text, TextLook(13.5f, ink.text, room, maxLines = 12, isBold = line.lineType == NoteLineEntity.TYPE_HEADING))
            }
            if (!budget.takes(picture)) break
            add(LinePicture(line, isBox, isChecked, picture))
        }
    }
}

@Composable
private fun NoteText(view: WidgetView.Shown, ink: WidgetInk, widthDp: Float, isLow: Boolean, fontKey: String) {
    val context = LocalContext.current
    val note = view.item.note
    val title = note.title.trim()
    val lines = view.item.lines
    val ticks by WidgetOptimistic.ticks.collectAsState()
    LaunchedEffect(lines) { WidgetOptimistic.shown(lines) }
    val openNote = actionStartActivity(openAppIntent(context, note.id))

    Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        val name = title.takeIf { it.isNotEmpty() }?.let {
            WidgetTextRenderer.draw(
                context,
                it,
                TextLook(
                    sizeSp = if (isLow) 14.5f else 16f,
                    color = ink.text,
                    widthDp = (widthDp - 38f).coerceAtLeast(40f),
                    maxLines = if (isLow) 1 else 2,
                    isBold = true
                )
            )
        }
        Box(
            modifier = GlanceModifier.defaultWeight().clickable(openNote),
            contentAlignment = Alignment(name?.side(context) ?: Alignment.Start, Alignment.CenterVertically)
        ) {
            if (name != null) Picture(name)
        }
        Spacer(modifier = GlanceModifier.width(6.dp))
        WriteButton(ink, ink.chip)
    }
    if (title.isEmpty() && lines.isEmpty()) {
        Box(modifier = GlanceModifier.fillMaxSize().clickable(openNote)) {
            Picture(
                WidgetTextRenderer.draw(
                    context,
                    context.getString(R.string.empty_note),
                    TextLook(13.5f, ink.quiet, widthDp)
                )
            )
        }
        return
    }
    if (title.isNotEmpty()) Spacer(modifier = GlanceModifier.height(if (isLow) 0.dp else 3.dp))
    val rows = remember(lines, ticks, ink, widthDp, fontKey, context.resources.configuration.fontScale) {
        linePictures(context, lines, ticks, ink, widthDp)
    }
    val hidden = view.hiddenLines + lines.size - rows.size
    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
        items(rows, itemId = { it.line.id }) { row ->
            if (row.isBox) {
                TickRow(row, note.id, ink)
            } else {
                Box(
                    modifier = GlanceModifier.fillMaxWidth().padding(vertical = 1.5.dp).clickable(openNote).indented(row, context),
                    contentAlignment = Alignment(row.picture.side(context), Alignment.Top)
                ) {
                    if (row.image == null) {
                        Picture(row.picture)
                    } else {
                        Image(
                            provider = ImageProvider(row.image),
                            contentDescription = context.getString(R.string.picture),
                            contentScale = ContentScale.Fit,
                            modifier = GlanceModifier.fillMaxWidth().height(PICTURE_HEIGHT)
                        )
                    }
                }
            }
        }
        if (hidden > 0) {
            item(itemId = MORE_LINES_ITEM_ID) {
                Box(modifier = GlanceModifier.fillMaxWidth().padding(vertical = 4.dp).clickable(openNote)) {
                    Picture(
                        WidgetTextRenderer.draw(
                            context,
                            context.getString(R.string.widget_more_lines, hidden),
                            TextLook(13f, ink.quiet, widthDp)
                        )
                    )
                }
            }
        }
    }
}

private fun GlanceModifier.indented(row: LinePicture, context: Context): GlanceModifier = when {
    !row.line.isIndented -> this
    row.picture.isOtherWay(context) -> padding(end = INDENT_DP.dp)
    else -> padding(start = INDENT_DP.dp)
}

@Composable
private fun TickRow(row: LinePicture, noteId: Long, ink: WidgetInk) {
    val isOtherWay = row.picture.isOtherWay(LocalContext.current)
    val height = (row.picture.heightDp + 6f).coerceAtLeast(34f).dp
    val toggle = actionRunCallback<ToggleWidgetLineAction>(actionParametersOf(KEY_NOTE_ID to noteId, KEY_LINE_ID to row.line.id))
    val toggleByText = actionRunCallback<ToggleWidgetLineAction>(
        actionParametersOf(KEY_NOTE_ID to noteId, KEY_LINE_ID to row.line.id, ToggleableStateKey to !row.isChecked)
    )
    Box(
        modifier = GlanceModifier.fillMaxWidth().indented(row, LocalContext.current),
        contentAlignment = if (isOtherWay) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Picture(
            row.picture,
            modifier = if (isOtherWay) GlanceModifier.padding(end = BOX_DP.dp) else GlanceModifier.padding(start = BOX_DP.dp),
            spoken = null
        )
        if (isOtherWay) Box(modifier = GlanceModifier.fillMaxWidth().height(height).clickable(toggleByText)) {}
        CheckBox(
            checked = row.isChecked,
            onCheckedChange = toggle,
            modifier = (if (isOtherWay) GlanceModifier.width(BOX_DP.dp) else GlanceModifier.fillMaxWidth()).height(height),
            text = row.picture.shown,
            style = TextStyle(color = ColorProvider(Color.Transparent), fontSize = 1.sp),
            colors = CheckboxDefaults.colors(
                checkedColor = ColorProvider(ink.tick),
                uncheckedColor = ColorProvider(ink.box)
            ),
            maxLines = 1
        )
    }
}
