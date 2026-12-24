// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import android.content.Intent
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
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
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
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.unit.ColorProvider
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.local.PaperTabsDatabase
import xyz.liecosys.papertabs.quickcapture.QuickCaptureActivity
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class PaperBoardWidget : GlanceAppWidget() {

    override val sizeMode: SizeMode = SizeMode.Exact

    @OptIn(ExperimentalCoroutinesApi::class)
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appContext = context.applicationContext
        (appContext as? PaperTabsApp)?.removeExpiredNotes()
        FontStyleStore.init(appContext)
        awaitVault(appContext)
        val initialLocked = WidgetLock.isLocked(appContext)
        val initialNotes = if (initialLocked) emptyList() else withContext(Dispatchers.IO) {
            runCatching {
                PaperTabsDatabase.getInstance(appContext).noteDao()
                    .getUnlockedNotesWithLinesOnce()
                    .let { read(appContext, it) }
            }.getOrDefault(emptyList())
        }

        val appWidgetId = runCatching { GlanceAppWidgetManager(appContext).getAppWidgetId(id) }.getOrDefault(-1)

        provideContent {
            EditorWidgetRefresh.Following(appWidgetId)
            val notesFlow = remember {
                val unlockedNotesFlow = PaperTabsDatabase.getInstance(appContext).noteDao()
                    .observeUnlockedNotesWithLines()
                    .map { list ->
                        withContext(Dispatchers.IO) {
                            read(appContext, list)
                        }
                    }
                FontStyleStore.appLockEnabled.flatMapLatest { locked ->
                    if (locked) flowOf(emptyList()) else EditorWidgetRefresh.calmWhileEditing(unlockedNotesFlow)
                }
            }
            val locked by FontStyleStore.appLockEnabled.collectAsState()
            val notes by notesFlow.collectAsState(initial = initialNotes)
            val themeMode by FontStyleStore.themeMode.collectAsState()
            val fontStyle by FontStyleStore.currentStyle.collectAsState()
            PaperBoardWidgetContent(context = appContext, notes = notes, themeMode = themeMode, fontStyleKey = fontStyle.key, locked = locked)
        }
    }

    private fun read(context: Context, stored: List<NoteWithLines>): List<NoteWithLines> =
        stored.filterNot { it.note.hasExpired() }.take(MAX_NOTES).mapNotNull { readForWidget(context, it, maxLines = 1)?.item }
}

private const val MAX_NOTES = 40

@Composable
private fun PaperBoardWidgetContent(
    context: Context,
    notes: List<NoteWithLines>,
    themeMode: ThemeMode,
    fontStyleKey: String,
    locked: Boolean
) {
    val widgetSize = LocalSize.current
    val availableWidthDp = (widgetSize.width.value - 48f).coerceAtLeast(90f)

    val isDark = PaperPalette.isDarkThemeActive(context, themeMode)
    val boardBg = if (isDark) Color(0xFF191714) else Color(0xFFF5F1E4)
    val inkColor = if (isDark) Color(0xFFF4F0E6) else Color(0xFF1E1D1A)
    val mutedInk = if (isDark) Color(0xFFCDC6B8) else Color(0xFF6B675A)
    val addBtnBg = if (isDark) Color(0xFF144366) else Color(0xFFC6DFF7)

    val quickCaptureIntent = Intent(context, QuickCaptureActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(18.dp)
            .background(ColorProvider(boardBg))
            .padding(12.dp)
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val headerBmp = WidgetTextRenderer.renderTextBitmap(
                context = context,
                text = "PaperTabs Board",
                textSizeSp = 15.5f,
                color = inkColor,
                maxWidthDp = (availableWidthDp - 32f).coerceAtLeast(70f),
                maxLines = 1,
                bold = true
            )
            Image(
                provider = ImageProvider(headerBmp),
                contentDescription = "PaperTabs Board",
                modifier = GlanceModifier.defaultWeight()
            )
            if (!locked) {
                Box(
                    modifier = GlanceModifier
                        .size(32.dp)
                        .cornerRadius(9.dp)
                        .background(ColorProvider(addBtnBg))
                        .clickable(actionStartActivity(quickCaptureIntent)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        provider = ImageProvider(xyz.liecosys.papertabs.R.drawable.widget_ic_add),
                        contentDescription = "New note",
                        colorFilter = ColorFilter.tint(ColorProvider(inkColor)),
                        modifier = GlanceModifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = GlanceModifier.height(8.dp))

        if (locked) {
            WidgetLockedPlaceholder(
                context = context,
                inkColor = inkColor,
                mutedInk = mutedInk,
                availableWidthDp = availableWidthDp,
                modifier = GlanceModifier
                    .fillMaxSize()
                    .clickable(actionStartActivity(Intent(context, MainActivity::class.java)))
            )
        } else if (notes.isEmpty()) {
            Box(
                modifier = GlanceModifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                val emptyBmp = WidgetTextRenderer.renderTextBitmap(
                    context = context,
                    text = "No unlocked notes yet",
                    textSizeSp = 13f,
                    color = mutedInk,
                    maxWidthDp = availableWidthDp,
                    maxLines = 1,
                    italic = true
                )
                Image(
                    provider = ImageProvider(emptyBmp),
                    contentDescription = null
                )
            }
        } else {
            LazyColumn(modifier = GlanceModifier.fillMaxSize()) {
                items(notes, itemId = { it.note.id }) { item ->
                    val note = item.note
                    val title = note.title.trim()
                    val firstLine = item.sortedLines().firstOrNull { it.text.isNotBlank() }
                    val preview = when (firstLine?.lineType) {
                        NoteLineEntity.TYPE_BULLET -> "• ${firstLine.text}"
                        NoteLineEntity.TYPE_NUMBER -> "1. ${firstLine.text}"
                        else -> firstLine?.text.orEmpty()
                    }
                    val cardColor = if (isDark) {
                        PaperPalette.darkColorFromHex(note.colorHex)
                    } else {
                        PaperPalette.lightColorFromHex(note.colorHex)
                    }
                    val openNoteIntent = Intent(context, MainActivity::class.java).apply {
                        putExtra(MainActivity.EXTRA_NOTE_ID, note.id)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }

                    Column(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .padding(bottom = 6.dp)
                    ) {
                        Column(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .cornerRadius(12.dp)
                                .background(ColorProvider(cardColor))
                                .clickable(actionStartActivity(openNoteIntent))
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            if (title.isNotEmpty()) {
                                val titleBmp = WidgetTextRenderer.renderTextBitmap(
                                    context = context,
                                    text = title,
                                    textSizeSp = 14f,
                                    color = inkColor,
                                    maxWidthDp = availableWidthDp,
                                    maxLines = 1,
                                    bold = true
                                )
                                Image(
                                    provider = ImageProvider(titleBmp),
                                    contentDescription = title
                                )
                            }
                            if (preview.isNotEmpty()) {
                                val previewBmp = WidgetTextRenderer.renderTextBitmap(
                                    context = context,
                                    text = preview,
                                    textSizeSp = 12.5f,
                                    color = if (title.isNotEmpty()) mutedInk else inkColor,
                                    maxWidthDp = availableWidthDp,
                                    maxLines = 3
                                )
                                Box(modifier = GlanceModifier.padding(top = if (title.isNotEmpty()) 2.dp else 0.dp)) {
                                    Image(
                                        provider = ImageProvider(previewBmp),
                                        contentDescription = preview
                                    )
                                }
                            } else if (title.isEmpty()) {
                                val emptyBmp = WidgetTextRenderer.renderTextBitmap(
                                    context = context,
                                    text = "Empty note",
                                    textSizeSp = 12f,
                                    color = mutedInk,
                                    maxWidthDp = availableWidthDp,
                                    maxLines = 1,
                                    italic = true
                                )
                                Image(
                                    provider = ImageProvider(emptyBmp),
                                    contentDescription = null
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
