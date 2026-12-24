// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.glance.appwidget.GlanceAppWidgetManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.PaperTabsApp
import java.util.concurrent.ConcurrentHashMap

object EditorWidgetRefresh {
    const val INTERVAL_MS = 2_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val waiting = mutableSetOf<Long>()
    private val following: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private var running = false
    private var lastRunAt = -INTERVAL_MS

    @Volatile
    private var lastSaveAt = -INTERVAL_MS

    @Synchronized
    fun noteSaved(context: Context, noteId: Long) {
        lastSaveAt = SystemClock.elapsedRealtime()
        waiting += noteId
        if (running) return
        running = true
        val appContext = context.applicationContext
        scope.launch {
            while (true) {
                delay((lastRunAt + INTERVAL_MS - SystemClock.elapsedRealtime()).coerceAtLeast(0L))
                val noteIds = takeWaiting() ?: return@launch
                runCatching { refresh(appContext, noteIds) }
            }
        }
    }

    @Synchronized
    private fun takeWaiting(): Set<Long>? {
        if (waiting.isEmpty()) {
            running = false
            return null
        }
        lastRunAt = SystemClock.elapsedRealtime()
        return waiting.toSet().also { waiting.clear() }
    }

    fun showsAny(noteIds: Set<Long>, selectedNoteId: Long, selectedIsReadable: Boolean): Boolean =
        selectedNoteId <= 0L || selectedNoteId in noteIds || !selectedIsReadable

    private suspend fun refresh(context: Context, noteIds: Set<Long>) {
        val manager = GlanceAppWidgetManager(context)
        val dao = (context as? PaperTabsApp ?: return).database.noteDao()
        val noteWidget = PaperNoteWidget()
        val boardWidget = PaperBoardWidget()
        manager.getGlanceIds(PaperNoteWidget::class.java).forEach { id ->
            val widgetId = manager.getAppWidgetId(id)
            if (widgetId in following) return@forEach
            val selected = PaperNoteWidgetPrefs.getSelectedNoteId(context, widgetId)
            val readable = selected <= 0L || dao.isNoteOpenlyReadable(selected)
            if (showsAny(noteIds, selected, readable)) {
                withContext(Dispatchers.Main) { runCatching { noteWidget.update(context, id) } }
            }
        }
        manager.getGlanceIds(PaperBoardWidget::class.java).forEach { id ->
            if (manager.getAppWidgetId(id) in following) return@forEach
            withContext(Dispatchers.Main) { runCatching { boardWidget.update(context, id) } }
        }
    }

    @Composable
    fun Following(appWidgetId: Int) {
        DisposableEffect(appWidgetId) {
            following += appWidgetId
            onDispose { following -= appWidgetId }
        }
    }

    fun <T> calmWhileEditing(source: Flow<T>): Flow<T> = source.conflate().transform { value ->
        emit(value)
        if (SystemClock.elapsedRealtime() - lastSaveAt < INTERVAL_MS) delay(INTERVAL_MS)
    }
}
