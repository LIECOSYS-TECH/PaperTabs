// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.updateAll
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object PaperNoteWidgetUpdater {
    private const val JOIN_MS = 300L

    private val widgetInstance = PaperNoteWidget()
    private val boardWidgetInstance = PaperBoardWidget()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val isWaiting = AtomicBoolean(false)

    fun request(context: Context) {
        if (!isWaiting.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        scope.launch {
            delay(JOIN_MS)
            isWaiting.set(false)
            updateAll(appContext)
        }
    }

    suspend fun updateAll(context: Context) {
        val appContext = context.applicationContext
        withContext(Dispatchers.Default) {
            attempt { widgetInstance.updateAll(appContext) }
            attempt { boardWidgetInstance.updateAll(appContext) }
        }
    }

    suspend fun updateWidget(context: Context, appWidgetId: Int, isBoard: Boolean) {
        val appContext = context.applicationContext
        withContext(Dispatchers.Default) {
            attempt {
                val glanceId = GlanceAppWidgetManager(appContext).getGlanceIdBy(appWidgetId)
                (if (isBoard) boardWidgetInstance else widgetInstance).update(appContext, glanceId)
            }
        }
    }

    internal suspend fun attempt(work: suspend () -> Unit) {
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }
}
