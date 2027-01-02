// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.ThemeMode

object PaperNoteWidgetPrefs {
    private const val PREFS_NAME = AppStorage.WIDGET_PREFS_NAME
    private const val KEY_PREFIX = "widget_note_id_"
    private const val KEY_ALPHA_PREFIX = "widget_alpha_"
    private const val KEY_FOLDER_PREFIX = "widget_folder_"
    private const val KEY_THEME_PREFIX = "widget_theme_"
    private const val KEY_WITH_APP_LOCK_PREFIX = "widget_with_app_lock_"
    const val MOST_RECENT_NOTE_ID = -1L
    const val MIN_ALPHA = 0.6f

    private val prefsVersion = MutableStateFlow(0L)

    fun getSelectedNoteId(context: Context, appWidgetId: Int): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getLong("$KEY_PREFIX$appWidgetId", MOST_RECENT_NOTE_ID)
    }

    fun observeSelectedNoteId(context: Context, appWidgetId: Int): Flow<Long> {
        val appContext = context.applicationContext
        return prefsVersion
            .map { getSelectedNoteId(appContext, appWidgetId) }
            .distinctUntilChanged()
    }

    fun setSelectedNoteId(context: Context, appWidgetId: Int, noteId: Long) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putLong("$KEY_PREFIX$appWidgetId", noteId).commit()
        prefsVersion.value += 1L
    }

    fun getFolderId(context: Context, appWidgetId: Int): Long? =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getLong("$KEY_FOLDER_PREFIX$appWidgetId", 0L).takeIf { it > 0L }

    fun observeFolderId(context: Context, appWidgetId: Int): Flow<Long?> {
        val appContext = context.applicationContext
        return prefsVersion.map { getFolderId(appContext, appWidgetId) }.distinctUntilChanged()
    }

    fun setFolderId(context: Context, appWidgetId: Int, folderId: Long?) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putLong("$KEY_FOLDER_PREFIX$appWidgetId", folderId ?: 0L).commit()
        prefsVersion.value += 1L
    }

    fun isShownWithAppLock(context: Context, appWidgetId: Int): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean("$KEY_WITH_APP_LOCK_PREFIX$appWidgetId", false)

    fun setShownWithAppLock(context: Context, appWidgetId: Int, shown: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean("$KEY_WITH_APP_LOCK_PREFIX$appWidgetId", shown).commit()
    }

    fun getWidgetAlpha(context: Context, appWidgetId: Int): Float {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getFloat("$KEY_ALPHA_PREFIX$appWidgetId", 1.0f).coerceIn(MIN_ALPHA, 1.0f)
    }

    fun observeWidgetAlpha(context: Context, appWidgetId: Int): Flow<Float> {
        val appContext = context.applicationContext
        return prefsVersion
            .map { getWidgetAlpha(appContext, appWidgetId) }
            .distinctUntilChanged()
    }

    fun setWidgetAlpha(context: Context, appWidgetId: Int, alpha: Float) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putFloat("$KEY_ALPHA_PREFIX$appWidgetId", alpha.coerceIn(MIN_ALPHA, 1.0f)).commit()
        prefsVersion.value += 1L
    }

    fun getWidgetTheme(context: Context, appWidgetId: Int): ThemeMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("$KEY_THEME_PREFIX$appWidgetId", null)
        return if (raw != null) {
            ThemeMode.fromKey(raw)
        } else {
            AppSettings.init(context)
            AppSettings.themeMode.value
        }
    }

    fun observeWidgetTheme(context: Context, appWidgetId: Int): Flow<ThemeMode> {
        val appContext = context.applicationContext
        return prefsVersion
            .map { getWidgetTheme(appContext, appWidgetId) }
            .distinctUntilChanged()
    }

    fun setWidgetTheme(context: Context, appWidgetId: Int, themeMode: ThemeMode) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString("$KEY_THEME_PREFIX$appWidgetId", themeMode.key).commit()
        prefsVersion.value += 1L
    }

    fun clearWidget(context: Context, appWidgetId: Int) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .remove("$KEY_PREFIX$appWidgetId")
            .remove("$KEY_ALPHA_PREFIX$appWidgetId")
            .remove("$KEY_FOLDER_PREFIX$appWidgetId")
            .remove("$KEY_THEME_PREFIX$appWidgetId")
            .remove("$KEY_WITH_APP_LOCK_PREFIX$appWidgetId")
            .apply()
        prefsVersion.value += 1L
    }
}
