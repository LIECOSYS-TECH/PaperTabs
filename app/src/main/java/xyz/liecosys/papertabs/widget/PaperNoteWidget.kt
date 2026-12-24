// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import kotlinx.coroutines.launch
import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.itemsIndexed
import androidx.glance.appwidget.provideContent
import androidx.glance.background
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
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.unit.ColorProvider
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.quickcapture.QuickCaptureActivity
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.local.PaperTabsDatabase
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val KEY_NOTE_ID = ActionParameters.Key<Long>("noteId")
private val KEY_LINE_ID = ActionParameters.Key<Long>("lineId")
private val KEY_CHECKED = ActionParameters.Key<Boolean>("checked")
private const val MORE_LINES_ITEM_ID = 0L

private fun isOpenlyReadable(item: NoteWithLines): Boolean =
    item.note.deletedAt == null && !item.note.isLocked && !item.note.hasExpired()

class ToggleWidgetLineAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val appWidgetId = runCatching {
            GlanceAppWidgetManager(context.applicationContext).getAppWidgetId(glanceId)
        }.getOrDefault(-1)
        if (WidgetLock.isLockedFor(context, appWidgetId)) {
            runCatching { PaperNoteWidget().update(context.applicationContext, glanceId) }
            return
        }
        val noteId = parameters[KEY_NOTE_ID] ?: return
        val lineId = parameters[KEY_LINE_ID] ?: return
        val currentlyChecked = WidgetOptimistic.lines.value[lineId]?.checked ?: (parameters[KEY_CHECKED] ?: false)
        val app = context.applicationContext as? PaperTabsApp ?: return
        WidgetOptimistic.set(lineId, OptimisticLine(checked = !currentlyChecked, morphing = true))
        val work = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching { app.repository.toggleWidgetLine(noteId, lineId) }
        }
        kotlinx.coroutines.delay(90)
        WidgetOptimistic.set(lineId, OptimisticLine(checked = !currentlyChecked, morphing = false))
        work.join()
        kotlinx.coroutines.delay(400)
        WidgetOptimistic.clearIfSettled(lineId, !currentlyChecked)
    }
}

class PaperNoteWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    @OptIn(ExperimentalCoroutinesApi::class)
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appContext = context.applicationContext
        (appContext as? PaperTabsApp)?.removeExpiredNotes()
        val appWidgetId = runCatching {
            GlanceAppWidgetManager(appContext).getAppWidgetId(id)
        }.getOrDefault(-1)

        awaitVault(appContext)
        val initialLocked = WidgetLock.isLockedFor(appContext, appWidgetId)
        val initialNote: WidgetNote? = if (initialLocked) null else withContext(Dispatchers.IO) {
            runCatching {
                val selectedNoteId = if (appWidgetId != -1) {
                    PaperNoteWidgetPrefs.getSelectedNoteId(appContext, appWidgetId)
                } else {
                    PaperNoteWidgetPrefs.MOST_RECENT_NOTE_ID
                }
                val dao = PaperTabsDatabase.getInstance(appContext).noteDao()
                val picked = if (selectedNoteId > 0L) dao.getNoteWithLines(selectedNoteId) else null
                val raw = picked?.takeIf(::isOpenlyReadable)
                    ?: if (WidgetLock.isLocked(appContext)) null else dao.getMostRecentNoteWithLines()
                raw?.let { readForWidget(appContext, it, WIDGET_MAX_LINES) }
            }.getOrNull()
        }

        val initialAlpha = if (appWidgetId != -1) {
            PaperNoteWidgetPrefs.getWidgetAlpha(appContext, appWidgetId)
        } else {
            1.0f
        }

        provideContent {
            val liveNoteFlow = remember(appWidgetId) {
                val dao = PaperTabsDatabase.getInstance(appContext).noteDao()
                val selectionFlow = if (appWidgetId != -1) {
                    PaperNoteWidgetPrefs.observeSelectedNoteId(appContext, appWidgetId)
                } else {
                    flowOf(PaperNoteWidgetPrefs.MOST_RECENT_NOTE_ID)
                }
                val unlockedNoteFlow = selectionFlow
                    .flatMapLatest { selectedId ->
                        if (selectedId > 0L) {
                            dao.observeNoteWithLines(selectedId).flatMapLatest { pinned ->
                                if (pinned != null && isOpenlyReadable(pinned)) {
                                    flowOf(pinned)
                                } else {
                                    dao.observeMostRecentNoteWithLines()
                                }
                            }
                        } else {
                            dao.observeMostRecentNoteWithLines()
                        }
                    }
                    .map { raw ->
                        raw?.let {
                            withContext(Dispatchers.IO) {
                                readForWidget(appContext, it, WIDGET_MAX_LINES)
                            }
                        }
                    }
                FontStyleStore.appLockEnabled.flatMapLatest { locked ->
                    val shown = if (!locked) {
                        unlockedNoteFlow
                    } else {
                        selectionFlow.flatMapLatest { selectedId ->
                            if (WidgetLock.isLockedFor(appContext, appWidgetId)) {
                                flowOf(null)
                            } else {
                                dao.observeNoteWithLines(selectedId).map { stored ->
                                    withContext(Dispatchers.IO) {
                                        stored?.takeIf(::isOpenlyReadable)
                                            ?.let { readForWidget(appContext, it, WIDGET_MAX_LINES) }
                                    }
                                }
                            }
                        }
                    }
                    EditorWidgetRefresh.calmWhileEditing(shown)
                }
            }
            val locked by FontStyleStore.appLockEnabled.collectAsState()

            val alphaFlow = remember(appWidgetId) {
                if (appWidgetId != -1) {
                    PaperNoteWidgetPrefs.observeWidgetAlpha(appContext, appWidgetId)
                } else {
                    flowOf(1.0f)
                }
            }

            val themeFlow = remember(appWidgetId) {
                if (appWidgetId != -1) {
                    PaperNoteWidgetPrefs.observeWidgetTheme(appContext, appWidgetId)
                } else {
                    FontStyleStore.themeMode
                }
            }
            val initialTheme = remember(appWidgetId) {
                if (appWidgetId != -1) {
                    PaperNoteWidgetPrefs.getWidgetTheme(appContext, appWidgetId)
                } else {
                    FontStyleStore.themeMode.value
                }
            }

            EditorWidgetRefresh.Following(appWidgetId)
            val widgetNote by liveNoteFlow.collectAsState(initial = initialNote)
            val widgetAlpha by alphaFlow.collectAsState(initial = initialAlpha)
            val themeMode by themeFlow.collectAsState(initial = initialTheme)
            val fontStyle by FontStyleStore.currentStyle.collectAsState()

            PaperNoteWidgetContent(
                context = appContext,
                appWidgetId = appWidgetId,
                noteWithLines = widgetNote?.item,
                hiddenLines = widgetNote?.hiddenLines ?: 0,
                widgetAlpha = widgetAlpha,
                themeMode = themeMode,
                fontStyleKey = fontStyle.key,
                locked = locked && widgetNote == null
            )
        }
    }
}

@DrawableRes
private fun widgetBackgroundRes(colorHex: String?): Int {
    return when (colorHex?.uppercase()) {
        "#F6F2B8" -> R.drawable.widget_bg_yellow
        "#F5C6D6" -> R.drawable.widget_bg_pink
        "#C8E6CE" -> R.drawable.widget_bg_mint
        "#F8DEC0" -> R.drawable.widget_bg_peach
        "#DFC2E6" -> R.drawable.widget_bg_lavender
        else -> R.drawable.widget_bg_blue
    }
}

@Composable
private fun PaperNoteWidgetContent(
    context: Context,
    appWidgetId: Int,
    noteWithLines: NoteWithLines?,
    hiddenLines: Int,
    widgetAlpha: Float,
    themeMode: ThemeMode,
    fontStyleKey: String,
    locked: Boolean
) {
    val note = if (locked) null else noteWithLines?.note
    val widgetSize = LocalSize.current
    val isCompactHeight = widgetSize.height < 95.dp
    val availableWidthDp = (widgetSize.width.value - 36f).coerceAtLeast(100f)
    val titleMaxWidthDp = (availableWidthDp - 42f).coerceAtLeast(60f)

    val isDark = PaperPalette.isDarkThemeActive(context, themeMode)
    val inkColor = if (isDark) Color(0xFFF4F0E6) else Color(0xFF1E1D1A)
    val mutedInk = if (isDark) Color(0xFFCDC6B8) else Color(0xFF6B675A)
    val chipFill = if (isDark) Color(0x33FFFFFF) else Color(0x60FFFFFF)
    val colorHex = note?.colorHex ?: PaperPalette.DefaultColorHex

    val launchIntent = Intent(context, MainActivity::class.java).apply {
        if (note != null) {
            putExtra(MainActivity.EXTRA_NOTE_ID, note.id)
        }
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
    }

    val createNewIntent = Intent(context, QuickCaptureActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    val useCustomBgBitmap = isDark || widgetAlpha < 0.99f
    val bgBitmap = if (useCustomBgBitmap) {
        val fill = if (isDark) {
            PaperPalette.darkColorFromHex(colorHex)
        } else {
            PaperPalette.lightColorFromHex(colorHex)
        }
        val border = if (isDark) Color(0x45FFFFFF) else Color(0x281E1D1A)
        WidgetTextRenderer.renderCardBackgroundBitmap(
            context = context,
            fillColor = fill,
            borderColor = border,
            alpha = widgetAlpha,
            widthDp = widgetSize.width.value.coerceAtLeast(110f),
            heightDp = (widgetSize.height.value - 10f).coerceAtLeast(40f)
        )
    } else {
        null
    }

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(top = if (isCompactHeight) 4.dp else 6.dp)
            .clickable(actionStartActivity(launchIntent)),
        contentAlignment = Alignment.TopCenter
    ) {
        if (bgBitmap != null) {
            Image(
                provider = ImageProvider(bgBitmap),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(top = 4.dp)
            )
        } else {
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(top = 4.dp)
                    .background(ImageProvider(widgetBackgroundRes(colorHex)))
            ) {}
        }

        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(
                    start = if (isCompactHeight) 12.dp else 16.dp,
                    end = if (isCompactHeight) 12.dp else 14.dp,
                    top = if (isCompactHeight) 14.dp else 22.dp,
                    bottom = if (isCompactHeight) 8.dp else 12.dp
                )
        ) {
            if (locked) {
                WidgetLockedPlaceholder(
                    context = context,
                    inkColor = inkColor,
                    mutedInk = mutedInk,
                    availableWidthDp = availableWidthDp
                )
            } else if (noteWithLines == null) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val titleBmp = WidgetTextRenderer.renderTextBitmap(
                        context = context,
                        text = "PaperTabs",
                        textSizeSp = 15.5f,
                        color = inkColor,
                        maxWidthDp = titleMaxWidthDp,
                        maxLines = 1,
                        bold = true
                    )
                    Box(
                        modifier = GlanceModifier.defaultWeight(),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Image(
                            provider = ImageProvider(titleBmp),
                            contentDescription = "PaperTabs"
                        )
                    }
                    WidgetQuickAddButton(createNewIntent, inkColor, chipFill)
                }
                Spacer(modifier = GlanceModifier.height(4.dp))
                val emptyBmp = WidgetTextRenderer.renderTextBitmap(
                    context = context,
                    text = "Tap to create a local note",
                    textSizeSp = 13f,
                    color = mutedInk,
                    maxWidthDp = availableWidthDp,
                    maxLines = 2,
                    italic = true
                )
                Image(
                    provider = ImageProvider(emptyBmp),
                    contentDescription = null
                )
            } else {
                val title = noteWithLines.note.title.trim()
                val visibleLines = noteWithLines.sortedLines().filter { it.text.isNotBlank() }

                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    if (title.isNotEmpty()) {
                        val titleBmp = WidgetTextRenderer.renderTextBitmap(
                            context = context,
                            text = title,
                            textSizeSp = if (isCompactHeight) 14.5f else 16f,
                            color = inkColor,
                            maxWidthDp = titleMaxWidthDp,
                            maxLines = if (isCompactHeight) 1 else 2,
                            bold = true
                        )
                        Box(
                            modifier = GlanceModifier.defaultWeight(),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Image(
                                provider = ImageProvider(titleBmp),
                                contentDescription = title
                            )
                        }
                    } else {
                        Spacer(modifier = GlanceModifier.defaultWeight())
                    }
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    WidgetQuickAddButton(createNewIntent, inkColor, chipFill)
                }

                if (title.isNotEmpty() && visibleLines.isNotEmpty()) {
                    Spacer(modifier = GlanceModifier.height(if (isCompactHeight) 2.dp else 5.dp))
                }

                if (title.isEmpty() && visibleLines.isEmpty()) {
                    val emptyBmp = WidgetTextRenderer.renderTextBitmap(
                        context = context,
                        text = "Empty note",
                        textSizeSp = 13.5f,
                        color = mutedInk,
                        maxWidthDp = availableWidthDp,
                        maxLines = 1,
                        italic = true
                    )
                    Image(
                        provider = ImageProvider(emptyBmp),
                        contentDescription = null
                    )
                } else {
                    val numberedIndices = remember(visibleLines) {
                        var counter = 0
                        visibleLines.map { line ->
                            val t = if (line.isChecklist && line.lineType == NoteLineEntity.TYPE_TEXT) {
                                NoteLineEntity.TYPE_CHECKBOX
                            } else {
                                line.lineType
                            }
                            if (t == NoteLineEntity.TYPE_NUMBER) {
                                counter += 1
                                counter
                            } else {
                                counter = 0
                                0
                            }
                        }
                    }

                    val optimistic by WidgetOptimistic.lines.collectAsState()
                    LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                        itemsIndexed(visibleLines, itemId = { _, line -> line.id }) { idx, line ->
                            val opt = optimistic[line.id]
                            val lineChecked = opt?.checked ?: line.isChecked
                            val lineMorphing = opt?.morphing == true
                            val effectiveType = if (line.isChecklist && line.lineType == NoteLineEntity.TYPE_TEXT) {
                                NoteLineEntity.TYPE_CHECKBOX
                            } else {
                                line.lineType
                            }
                            if (effectiveType == NoteLineEntity.TYPE_CHECKBOX) {
                                Row(
                                    modifier = GlanceModifier
                                        .fillMaxWidth()
                                        .cornerRadius(8.dp)
                                        .clickable(
                                            actionRunCallback<ToggleWidgetLineAction>(
                                                actionParametersOf(
                                                    KEY_NOTE_ID to noteWithLines.note.id,
                                                    KEY_LINE_ID to line.id,
                                                    KEY_CHECKED to lineChecked
                                                )
                                            )
                                        )
                                        .padding(vertical = 6.dp, horizontal = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Image(
                                        provider = ImageProvider(
                                            when {
                                                lineMorphing -> R.drawable.widget_checkbox_mid
                                                lineChecked -> R.drawable.widget_checkbox_checked
                                                else -> R.drawable.widget_checkbox_unchecked
                                            }
                                        ),
                                        contentDescription = if (lineChecked) "Checked" else "Unchecked",
                                        modifier = GlanceModifier.size(20.dp)
                                    )
                                    Spacer(modifier = GlanceModifier.width(8.dp))
                                    val lineBmp = WidgetTextRenderer.renderTextBitmap(
                                        context = context,
                                        text = line.text,
                                        textSizeSp = 13.5f,
                                        color = if (lineChecked) mutedInk else inkColor,
                                        maxWidthDp = (availableWidthDp - 24f).coerceAtLeast(80f),
                                        maxLines = 8,
                                        strikeThrough = lineChecked
                                    )
                                    Image(
                                        provider = ImageProvider(lineBmp),
                                        contentDescription = line.text
                                    )
                                }
                            } else {
                                val displayText = when (effectiveType) {
                                    NoteLineEntity.TYPE_BULLET -> "• ${line.text}"
                                    NoteLineEntity.TYPE_NUMBER -> "${numberedIndices[idx]}. ${line.text}"
                                    else -> line.text
                                }
                                val lineBmp = WidgetTextRenderer.renderTextBitmap(
                                    context = context,
                                    text = displayText,
                                    textSizeSp = 13.5f,
                                    color = inkColor,
                                    maxWidthDp = availableWidthDp,
                                    maxLines = 12
                                )
                                Box(modifier = GlanceModifier.padding(vertical = 1.5.dp)) {
                                    Image(
                                        provider = ImageProvider(lineBmp),
                                        contentDescription = displayText
                                    )
                                }
                            }
                        }
                        if (hiddenLines > 0) {
                            item(itemId = MORE_LINES_ITEM_ID) {
                                val moreText = context.getString(R.string.widget_more_lines, hiddenLines)
                                val moreBmp = WidgetTextRenderer.renderTextBitmap(
                                    context = context,
                                    text = moreText,
                                    textSizeSp = 13f,
                                    color = mutedInk,
                                    maxWidthDp = availableWidthDp,
                                    maxLines = 1
                                )
                                Box(modifier = GlanceModifier.padding(vertical = 4.dp)) {
                                    Image(
                                        provider = ImageProvider(moreBmp),
                                        contentDescription = moreText
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Box(
            modifier = GlanceModifier
                .width(if (isCompactHeight) 40.dp else 48.dp)
                .height(if (isCompactHeight) 12.dp else 15.dp)
                .background(ImageProvider(R.drawable.widget_tape_bg))
        ) {}
    }
}

@Composable
private fun WidgetQuickAddButton(
    createNewIntent: Intent,
    inkColor: Color,
    chipFill: Color
) {
    Box(
        modifier = GlanceModifier
            .size(32.dp)
            .cornerRadius(9.dp)
            .background(ColorProvider(chipFill))
            .clickable(actionStartActivity(createNewIntent)),
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_ic_add),
            contentDescription = "New note",
            colorFilter = ColorFilter.tint(ColorProvider(inkColor)),
            modifier = GlanceModifier.size(16.dp)
        )
    }
}
