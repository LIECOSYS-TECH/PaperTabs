// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object PaperNoteWidgetUpdater {

    private val widgetInstance = PaperNoteWidget()
    private val boardWidgetInstance = PaperBoardWidget()

    suspend fun updateAll(context: Context) {
        val appContext = context.applicationContext
        withContext(Dispatchers.Main.immediate) {
            runCatching { widgetInstance.updateAll(appContext) }
            runCatching { boardWidgetInstance.updateAll(appContext) }
        }
    }

    suspend fun updateWidget(context: Context, appWidgetId: Int) {
        val appContext = context.applicationContext
        withContext(Dispatchers.Main.immediate) {
            runCatching {
                val manager = GlanceAppWidgetManager(appContext)
                val glanceId = manager.getGlanceIdBy(appWidgetId)
                widgetInstance.update(appContext, glanceId)
            }.onFailure {
                runCatching { widgetInstance.updateAll(appContext) }
            }
        }
    }
}
