// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.observeAllFolders
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.data.voice.lengthText
import xyz.liecosys.papertabs.quickcapture.writeNoteIntent

private const val MORE_NOTES_ITEM_ID = 0L

class PaperBoardWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact
    override val previewSizeMode: PreviewSizeMode = SizeMode.Responsive(setOf(DpSize(320.dp, 180.dp)))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appContext = context.applicationContext
        (appContext as? PaperTabsApp)?.removeExpiredNotes()
        AppSettings.init(appContext)
        val appWidgetId = GlanceAppWidgetManager(appContext).getAppWidgetId(id)
        awaitVault(appContext)
        val folders = (appContext as? PaperTabsApp)?.repository?.observeAllFolders() ?: flowOf(emptyList())
        val folder = combine(PaperNoteWidgetPrefs.observeFolderId(appContext, appWidgetId), folders) { chosen, all ->
            all.firstOrNull { it.id == chosen }
        }.distinctUntilChanged()
        val board = widgetBoardFlow(appContext, folder = folder)
        val first = board.first()
        provideContent {
            EditorWidgetRefresh.Following(appWidgetId)
            val isLocked by AppSettings.appLockEnabled.collectAsState()
            val shown by remember { EditorWidgetRefresh.calmWhileEditing(board) }.collectAsState(first)
            val alpha by remember { PaperNoteWidgetPrefs.observeWidgetAlpha(appContext, appWidgetId) }
                .collectAsState(PaperNoteWidgetPrefs.getWidgetAlpha(appContext, appWidgetId))
            val theme by remember { PaperNoteWidgetPrefs.observeWidgetTheme(appContext, appWidgetId) }
                .collectAsState(PaperNoteWidgetPrefs.getWidgetTheme(appContext, appWidgetId))
            val font by AppSettings.currentStyle.collectAsState()
            BoardWidgetContent(shown, isLocked, alpha, theme, font.key)
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val theme = AppSettings.themeMode.value
        val font = AppSettings.currentStyle.value.key
        provideContent { BoardWidgetContent(WidgetPreviews.board(context), false, 1f, theme, font) }
    }
}

@Composable
internal fun BoardWidgetContent(board: WidgetBoard, isLocked: Boolean, alpha: Float, theme: ThemeMode, fontKey: String) {
    val context = LocalContext.current
    val widthDp = (LocalSize.current.width.value - 24f).coerceAtLeast(64f)
    val ink = WidgetInk(context, theme)

    Column(modifier = GlanceModifier.widgetPaper(ink.board, alpha).padding(12.dp)) {
        if (isLocked) {
            WidgetMessage(
                ink = ink,
                title = context.getString(R.string.widget_locked),
                about = context.getString(R.string.widget_locked_about),
                widthDp = widthDp,
                onTap = openAppIntent(context),
                icon = R.drawable.widget_ic_lock
            )
            return@Column
        }
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = GlanceModifier.defaultWeight().clickable(actionStartActivity(openAppIntent(context))),
                contentAlignment = Alignment.CenterStart
            ) {
                Picture(
                    WidgetTextRenderer.draw(
                        context,
                        board.folder ?: context.getString(R.string.app_name),
                        TextLook(15.5f, ink.text, (widthDp - 80f).coerceAtLeast(40f), isBold = true)
                    )
                )
            }
            RecordButton(ink, ink.boardAdd)
            Spacer(modifier = GlanceModifier.width(8.dp))
            WriteButton(ink, ink.boardAdd)
        }
        Spacer(modifier = GlanceModifier.height(8.dp))
        if (board.rows.isEmpty()) {
            WidgetMessage(
                ink = ink,
                title = context.getString(R.string.widget_write),
                about = null,
                widthDp = widthDp,
                onTap = writeNoteIntent(context)
            )
            return@Column
        }
        val cards = remember(board, ink, widthDp, fontKey, context.resources.configuration.fontScale) {
            boardCards(context, board.rows, ink, widthDp - 24f)
        }
        val more = board.total - cards.size
        LazyColumn {
            items(cards, itemId = { it.row.note.id }) { card -> BoardCard(card, ink) }
            if (more > 0) {
                item(itemId = MORE_NOTES_ITEM_ID) {
                    Box(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                            .clickable(actionStartActivity(openAppIntent(context))),
                        contentAlignment = Alignment.Center
                    ) {
                        Picture(
                            WidgetTextRenderer.draw(
                                context,
                                context.getString(R.string.widget_more_notes, more),
                                TextLook(12.5f, ink.quiet, widthDp)
                            )
                        )
                    }
                }
            }
        }
    }
}

private class BoardPictures(
    val row: BoardRow,
    val title: TextPicture?,
    val line: TextPicture?,
    val box: TextPicture?,
    val count: TextPicture?
) {
    val all get() = listOfNotNull(title, line, box, count)
}

private fun boardCards(context: Context, rows: List<BoardRow>, ink: WidgetInk, widthDp: Float): List<BoardPictures> {
    val budget = PictureBudget()
    return buildList {
        for (row in rows) {
            val card = boardPictures(context, row, ink, widthDp)
            if (card.all.any { !budget.takes(it) }) break
            add(card)
        }
    }
}

private fun boardPictures(context: Context, row: BoardRow, ink: WidgetInk, widthDp: Float): BoardPictures {
    val title = row.note.title.trim()
    val line = row.line
    val count = row.boxes?.let {
        WidgetTextRenderer.draw(context, "${it.ticked}/${it.total}", TextLook(12f, ink.quiet, 60f))
    }
    val isBox = line != null && (line.isChecklist || line.lineType == NoteLineEntity.TYPE_CHECKBOX)
    val textWidth = (widthDp - if (count == null) 0f else 44f).coerceAtLeast(40f)
    val text = when {
        line == null -> null
        line.lineType == NoteLineEntity.TYPE_PICTURE -> line.picture?.let(xyz.liecosys.papertabs.data.pictures.Picture::read)?.voice?.let {
            "\u266A " + context.getString(R.string.voice_note) + " " + lengthText(it.durationMs)
        } ?: ("\u25A3 " + context.getString(R.string.picture))
        isBox -> line.text
        line.lineType == NoteLineEntity.TYPE_BULLET -> "\u2022 ${line.text}"
        line.lineType == NoteLineEntity.TYPE_NUMBER -> "1. ${line.text}"
        else -> line.text
    }
    return BoardPictures(
        row = row,
        title = title.takeIf { it.isNotEmpty() }?.let {
            WidgetTextRenderer.draw(context, it, TextLook(14f, ink.text, textWidth, isBold = true))
        },
        line = when {
            text != null -> WidgetTextRenderer.draw(
                context,
                text,
                TextLook(
                    sizeSp = 12.5f,
                    color = if (title.isEmpty() && line?.isChecked != true) ink.text else ink.quiet,
                    widthDp = (textWidth - if (isBox) 20f else 0f).coerceAtLeast(40f),
                    maxLines = if (isBox) 1 else 3,
                    isStruck = isBox && line?.isChecked == true
                )
            )
            title.isEmpty() -> WidgetTextRenderer.draw(
                context, context.getString(R.string.empty_note), TextLook(12f, ink.quiet, textWidth)
            )
            else -> null
        },
        box = if (isBox) {
            WidgetTextRenderer.drawBox(context, line?.isChecked == true, if (line?.isChecked == true) ink.tick else ink.box, 14f)
        } else {
            null
        },
        count = count
    )
}

@Composable
private fun BoardCard(card: BoardPictures, ink: WidgetInk) {
    val context = LocalContext.current
    val note = card.row.note
    val spoken = listOfNotNull(
        card.title?.shown,
        card.line?.shown,
        card.row.boxes?.let { context.getString(R.string.widget_done_count, it.ticked, it.total) }
    ).joinToString(". ")
    Box(modifier = GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
        Row(
            modifier = GlanceModifier
                .fillMaxWidth()
                .cornerRadius(18.dp)
                .background(ColorProvider(ink.paper(note.colorHex)))
                .clickable(actionStartActivity(openAppIntent(context, note.id)))
                .semantics { contentDescription = spoken }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = GlanceModifier.defaultWeight()) {
                card.title?.let {
                    Box(modifier = GlanceModifier.fillMaxWidth(), contentAlignment = Alignment(it.side(context), Alignment.Top)) {
                        Picture(it, spoken = null)
                    }
                }
                card.line?.let { line ->
                    Row(
                        modifier = GlanceModifier.fillMaxWidth().padding(top = if (card.title != null) 2.dp else 0.dp),
                        horizontalAlignment = line.side(context),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isOtherWay = line.isOtherWay(context)
                        if (isOtherWay) Picture(line, spoken = null)
                        card.box?.let {
                            if (isOtherWay) Spacer(modifier = GlanceModifier.width(6.dp))
                            Picture(it, spoken = null)
                            if (!isOtherWay) Spacer(modifier = GlanceModifier.width(6.dp))
                        }
                        if (!isOtherWay) Picture(line, spoken = null)
                    }
                }
            }
            card.count?.let {
                Spacer(modifier = GlanceModifier.width(8.dp))
                Picture(it, spoken = null)
            }
        }
    }
}
