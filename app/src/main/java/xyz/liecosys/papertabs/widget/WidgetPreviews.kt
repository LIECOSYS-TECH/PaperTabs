// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.glance.appwidget.GlanceAppWidgetManager
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.local.BoxCount
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal object WidgetPreviews {
    private const val KEY_PUBLISHED = "widget_previews"

    private fun box(id: Long, text: String, isChecked: Boolean = false) = NoteLineEntity(
        id = id, noteId = id, text = text, isChecklist = true, isChecked = isChecked, lineType = NoteLineEntity.TYPE_CHECKBOX
    )

    fun note(context: Context): WidgetView.Shown = WidgetView.Shown(
        NoteWithLines(
            NoteEntity(id = 1L, title = context.getString(R.string.preview_groceries), colorHex = PaperPalette.DefaultColorHex),
            listOf(
                box(1L, context.getString(R.string.preview_coffee), isChecked = true),
                box(2L, context.getString(R.string.preview_fruit)),
                box(3L, context.getString(R.string.preview_bread))
            )
        ),
        hiddenLines = 0
    )

    fun board(context: Context): WidgetBoard = WidgetBoard(
        listOf(
            BoardRow(
                NoteEntity(id = 1L, title = context.getString(R.string.preview_groceries), colorHex = "#CBE1F5"),
                box(1L, context.getString(R.string.preview_fruit)),
                BoxCount(noteId = 1L, total = 3, ticked = 1)
            ),
            BoardRow(
                NoteEntity(id = 2L, title = context.getString(R.string.preview_today), colorHex = "#F5C6D6"),
                NoteLineEntity(id = 2L, noteId = 2L, text = context.getString(R.string.preview_call)),
                null
            )
        ),
        total = 2
    )

    suspend fun publish(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val look = listOf(
            context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode,
            AppSettings.currentStyle.value.key,
            PaperPalette.isDarkThemeActive(context, AppSettings.themeMode.value)
        ).joinToString("|")
        val prefs = context.getSharedPreferences(AppStorage.WIDGET_PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_PUBLISHED, null) == look) return
        val manager = GlanceAppWidgetManager(context)
        val results = listOf(PaperNoteWidgetReceiver::class, PaperBoardWidgetReceiver::class).map { manager.setWidgetPreviews(it) }
        if (results.all { it == GlanceAppWidgetManager.SET_WIDGET_PREVIEWS_RESULT_SUCCESS }) {
            prefs.edit { putString(KEY_PUBLISHED, look) }
        }
    }

    fun showNothing(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        mapOf(
            PaperNoteWidgetReceiver::class.java to R.layout.widget_initial_loading,
            PaperBoardWidgetReceiver::class.java to R.layout.widget_board_loading
        ).forEach { (receiver, layout) ->
            val ids = manager.getAppWidgetIds(ComponentName(context, receiver))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, RemoteViews(context.packageName, layout))
        }
    }
}
