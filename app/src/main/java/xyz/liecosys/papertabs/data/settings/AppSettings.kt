// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.security.BackupSettings
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.ui.editor.load
import xyz.liecosys.papertabs.ui.security.LockAgain
import xyz.liecosys.papertabs.ui.sketch.BoardOption
import xyz.liecosys.papertabs.ui.sketch.SketchTools
import xyz.liecosys.papertabs.ui.theme.PaperFontStyle
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.ThemeBootstrap
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater
import xyz.liecosys.papertabs.widget.WidgetTextRenderer

val VOICE_JUMPS = listOf(5, 10, 15, 30)

object AppSettings {
    const val SORT_MANUAL = "MANUAL"
    const val MOST_OWN_COLORS = 7
    val TRASH_RETENTION_CHOICES = listOf(7, 14, 30, 60, 90)

    private val BOARD_SORTS = setOf("NEWEST", "CREATED", "OLDEST", SORT_MANUAL, "TITLE_AZ", "COLOR")
    private const val KEY_OLD_BOARD_SORT = "board_sort"
    private const val KEY_BOARD_ORDER = "board_order"
    private const val KEY_BOARD_OPTIONS = "board_options"
    private const val KEY_BOARD_OPTIONS_NEW = "board_options_new"
    private const val KEY_THEME = "theme_mode"
    private const val KEY_BOARD_TOOLS = "board_tools"

    val currentStyle = Setting.choice("font_style", PaperFontStyle.COMIC_NEUE, { it.key }, PaperFontStyle::fromKey)
    val themeMode = Setting.choice(KEY_THEME, ThemeMode.SYSTEM, { it.key }) { it?.let(ThemeMode::fromKey) ?: ThemeMode.SYSTEM }
    val iconColor = Setting.choice("app_icon_color", AppIconColor.BLUE, { it.key }, AppIconColor::fromKey)
    val defaultNoteColor = Setting.text("default_note_color", PaperPalette.DefaultColorHex)
    val hapticsEnabled = Setting.flag("haptics_enabled", true)

    val appLockEnabled = Setting.flag("app_lock_enabled", false)
    val lockAgain = Setting.choice("lock_again", LockAgain.NOW, { it.key }, LockAgain::fromKey)
    val flagSecureEnabled = Setting.flag("flag_secure_enabled", true)
    val hideLockedTitles = Setting.flag("hide_locked_titles", true)
    val privateKeyboard = Setting.flag("private_keyboard", true)

    val autoSortChecked = Setting.flag("auto_sort_checked", false)
    val ticksOnBoard = Setting.flag("ticks_on_board", true)
    val trashRetentionDays = Setting.number("trash_retention_days", 30) { it.coerceIn(1, 365) }
    val tellsAfterDestruct = Setting.flag("tells_after_destruct", false)
    val quickFolder = Setting<Long?>(
        "quick_capture_folder",
        null,
        { name -> getLong(name, 0L).takeIf { it > 0L } },
        { name, id -> putLong(name, id ?: 0L) }
    )
    val isListView = Setting.flag("board_list_view", false)
    val boardSort = Setting.text(KEY_BOARD_ORDER, "")

    val fullPictures = Setting.flag("full_pictures", false)
    val boardPictures = Setting.flag("board_pictures", false)
    val widgetPictures = Setting.flag("widget_pictures", false)
    val highQualityVoice = Setting.flag("high_quality_voice", false)
    val voiceJumpSeconds = Setting.number("voice_jump_seconds", 5, isAllowed = { it in VOICE_JUMPS })
    val voiceOnCards = Setting.flag("voice_on_cards", true)

    val boardOptions = Setting(
        KEY_BOARD_OPTIONS,
        BoardOption.AtFirst,
        { getStringSet(it, null) },
        SharedPreferences.Editor::putStringSet,
        fit = BoardOption::known
    )
    val ownColors = Setting(
        "own_colors",
        emptyList(),
        { name -> getString(name, null)?.split(',')?.mapNotNull { it.toIntOrNull() } },
        { name, colors -> putString(name, colors.joinToString(",")) },
        fit = { it.take(MOST_OWN_COLORS) }
    )

    private val inBackups = listOf(
        currentStyle, themeMode, iconColor, defaultNoteColor, hapticsEnabled, appLockEnabled, lockAgain,
        flagSecureEnabled, hideLockedTitles,
        ticksOnBoard, autoSortChecked,
        trashRetentionDays, tellsAfterDestruct, isListView, boardSort, fullPictures, boardPictures, widgetPictures,
        highQualityVoice, voiceJumpSeconds, voiceOnCards, boardOptions
    )

    val isCustom: Boolean get() = inBackups.any { it.isChanged }

    @Volatile
    private var isLoaded = false

    fun init(context: Context) {
        if (!isLoaded) load(context)
    }

    @Synchronized
    fun load(context: Context) {
        val stored = AppStorage.settings(context)
        carryOver(context, stored)
        inBackups.forEach { it.load(stored) }
        listOf(privateKeyboard, quickFolder, ownColors).forEach { it.load(stored) }
        SketchTools.restore(context)
        isLoaded = true
    }

    private fun carryOver(context: Context, stored: SharedPreferences) {
        if (!stored.contains(KEY_THEME)) stored.edit {
            putString(KEY_THEME, (if (stored.all.isNotEmpty() && wasUpdated(context)) ThemeMode.LIGHT else ThemeMode.SYSTEM).key)
        }
        val oldSort = stored.getString(KEY_OLD_BOARD_SORT, null)
        if (oldSort != null && oldSort != SORT_MANUAL && !stored.contains(KEY_BOARD_ORDER)) stored.edit {
            putString(KEY_BOARD_ORDER, oldSort)
        }
        if (stored.getBoolean(KEY_BOARD_OPTIONS_NEW, false)) return
        val options = stored.getStringSet(KEY_BOARD_OPTIONS, null)
        stored.edit {
            putBoolean(KEY_BOARD_OPTIONS_NEW, true)
            if (options == null) return@edit
            putStringSet(KEY_BOARD_OPTIONS, BoardOption.known(options) + BoardOption.New)
            if (BoardOption.WHOLE_LINES in options && !stored.contains(KEY_BOARD_TOOLS)) {
                putString(KEY_BOARD_TOOLS, "{\"rubWay\":\"Whole\"}")
            }
        }
    }

    fun wasUpdated(context: Context): Boolean =
        context.packageManager.getPackageInfo(context.packageName, 0).run { lastUpdateTime > firstInstallTime }

    fun readThemeMode(context: Context): ThemeMode {
        themeMode.load(AppStorage.settings(context))
        return themeMode.value
    }

    fun setStyle(context: Context, style: PaperFontStyle) {
        if (currentStyle.value == style) return
        currentStyle.set(context, style)
        PaperNoteWidgetUpdater.request(context)
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        if (themeMode.value == mode) return
        themeMode.set(context, mode)
        ThemeBootstrap.apply(context, mode)
        PaperNoteWidgetUpdater.request(context)
    }

    fun setAppLockEnabled(context: Context, enabled: Boolean) {
        appLockEnabled.set(context, enabled, isUrgent = true)
        if (enabled) WidgetTextRenderer.forget()
        if (enabled) ReminderNotices.hideText(context)
        (context.applicationContext as? PaperTabsApp)?.refreshWidgets()
    }

    fun setBoardSort(context: Context, sort: String) {
        boardSort.set(context, sort)
        PaperNoteWidgetUpdater.request(context)
    }

    fun keepOwnColor(context: Context, color: Int) = ownColors.set(context, listOf(color) + ownColors.value.filter { it != color })

    internal fun boardTools(context: Context): String? = AppStorage.settings(context).getString(KEY_BOARD_TOOLS, null)

    internal fun keepBoardTools(context: Context, written: String) =
        AppStorage.settings(context).edit { putString(KEY_BOARD_TOOLS, written) }

    fun forBackup(): BackupSettings = BackupSettings(
        fontStyle = currentStyle.value.key,
        themeMode = themeMode.value.key,
        appLockEnabled = appLockEnabled.value,
        autoSortChecked = autoSortChecked.value,
        ticksOnBoard = ticksOnBoard.value,
        appIconColor = iconColor.value.key,
        flagSecureEnabled = flagSecureEnabled.value,
        hideLockedTitles = hideLockedTitles.value,
        defaultNoteColor = defaultNoteColor.value,
        trashRetentionDays = trashRetentionDays.value,
        isListView = isListView.value,
        boardSort = boardSort.value.ifEmpty { null },
        hapticsEnabled = hapticsEnabled.value,
        tellsAfterDestruct = tellsAfterDestruct.value,
        fullPictures = fullPictures.value,
        boardPictures = boardPictures.value,
        widgetPictures = widgetPictures.value,
        highQualityVoice = highQualityVoice.value,
        voiceJumpSeconds = voiceJumpSeconds.value,
        voiceOnCards = voiceOnCards.value,
        boardOptions = boardOptions.value.sorted()
    )

    fun takeFromBackup(context: Context, settings: BackupSettings) {
        settings.fontStyle?.let { setStyle(context, PaperFontStyle.fromKey(it)) }
        settings.themeMode?.let { setThemeMode(context, ThemeMode.fromKey(it)) }
        settings.autoSortChecked?.let { autoSortChecked.set(context, it) }
        settings.ticksOnBoard?.let { ticksOnBoard.set(context, it) }
        if (settings.hideLockedTitles == true) hideLockedTitles.set(context, true)
        settings.defaultNoteColor?.let { hex ->
            if (PaperPalette.PastelSwatches.any { it.storedKey.equals(hex, ignoreCase = true) }) {
                defaultNoteColor.set(context, hex)
            }
        }
        settings.trashRetentionDays?.takeIf { it in TRASH_RETENTION_CHOICES }?.let { trashRetentionDays.set(context, it) }
        settings.isListView?.let { isListView.set(context, it) }
        settings.boardSort?.takeIf { it in BOARD_SORTS }?.let { setBoardSort(context, it) }
        settings.hapticsEnabled?.let { hapticsEnabled.set(context, it) }
        settings.tellsAfterDestruct?.let { tellsAfterDestruct.set(context, it) }
        settings.fullPictures?.let { fullPictures.set(context, it) }
        settings.boardPictures?.let { boardPictures.set(context, it) }
        settings.widgetPictures?.let { widgetPictures.set(context, it) }
        settings.highQualityVoice?.let { highQualityVoice.set(context, it) }
        settings.voiceJumpSeconds?.let { voiceJumpSeconds.set(context, it) }
        settings.voiceOnCards?.let { voiceOnCards.set(context, it) }
        settings.boardOptions?.let { boardOptions.set(context, it.toSet()) }
    }
}
