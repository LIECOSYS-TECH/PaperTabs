// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.theme

import xyz.liecosys.papertabs.ui.sketch.BoardOption
import xyz.liecosys.papertabs.widget.recordIntent
import xyz.liecosys.papertabs.ui.components.observeReducedMotion
import xyz.liecosys.papertabs.ui.components.LocalReducedMotion
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.annotation.StringRes
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.security.LockAgain
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.data.security.BackupSettingsDto
import xyz.liecosys.papertabs.quickcapture.QuickCaptureActivity
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater

enum class ThemeMode(val key: String, @param:StringRes val label: Int) {
    SYSTEM("system", R.string.theme_system),
    LIGHT("light", R.string.theme_light),
    DARK("dark", R.string.theme_dark);

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: LIGHT
    }
}

enum class AppIconColor(
    val key: String,
    val aliasClass: String,
    val hex: String,
    val mipmapRes: Int,
    @param:StringRes val label: Int
) {
    BLUE("blue", "xyz.liecosys.papertabs.LauncherBlue", "#CBE1F5", R.mipmap.ic_launcher_blue, R.string.color_sky_blue),
    YELLOW("yellow", "xyz.liecosys.papertabs.LauncherYellow", "#F6F2B8", R.mipmap.ic_launcher, R.string.color_yellow),
    PINK("pink", "xyz.liecosys.papertabs.LauncherPink", "#F5C6D6", R.mipmap.ic_launcher_pink, R.string.color_pink),
    MINT("mint", "xyz.liecosys.papertabs.LauncherMint", "#C8E6CE", R.mipmap.ic_launcher_mint, R.string.color_mint),
    PEACH("peach", "xyz.liecosys.papertabs.LauncherPeach", "#F8DEC0", R.mipmap.ic_launcher_peach, R.string.color_peach),
    LAVENDER("lavender", "xyz.liecosys.papertabs.LauncherLavender", "#DFC2E6", R.mipmap.ic_launcher_lavender, R.string.color_lavender);

    companion object {
        fun fromKey(key: String?): AppIconColor =
            entries.firstOrNull { it.key == key } ?: BLUE
    }
}

val VOICE_JUMPS = listOf(5, 10, 15, 30)

object FontStyleStore {
    private const val PREFS_NAME = AppStorage.PREFS_NAME
    private const val KEY_FONT_STYLE = "font_style"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_APP_LOCK = "app_lock_enabled"
    private const val KEY_AUTO_SORT_CHECKED = "auto_sort_checked"
    private const val KEY_ICON_COLOR = "app_icon_color"
    private const val KEY_FULL_PICTURES = "full_pictures"
    private const val SHORTCUTS = "+recordn"
    private const val KEY_HIGH_VOICE = "high_quality_voice"
    private const val KEY_VOICE_JUMP = "voice_jump_seconds"
    private const val KEY_VOICE_ON_CARDS = "voice_on_cards"
    private const val KEY_BOARD_PICTURES = "board_pictures"
    private const val KEY_WIDGET_PICTURES = "widget_pictures"
    private const val KEY_SHORTCUT_ICON = "shortcut_icon_color"
    private const val KEY_FLAG_SECURE = "flag_secure_enabled"
    private const val KEY_HAPTICS = "haptics_enabled"
    private const val KEY_PRIVATE_KEYBOARD = "private_keyboard"
    private const val KEY_HIDE_LOCKED_TITLES = "hide_locked_titles"
    private const val KEY_DEFAULT_NOTE_COLOR = "default_note_color"
    private const val KEY_TRASH_RETENTION_DAYS = "trash_retention_days"
    private const val KEY_BOARD_LIST_VIEW = "board_list_view"
    private const val KEY_BOARD_SORT = "board_sort"
    private const val KEY_BOARD_ORDER = "board_order"
    const val SORT_MANUAL = "MANUAL"
    private val BOARD_SORTS = setOf("NEWEST", "CREATED", "OLDEST", SORT_MANUAL, "TITLE_AZ", "COLOR")
    private const val KEY_TELLS_AFTER_DESTRUCT = "tells_after_destruct"
    private const val KEY_LOCK_AGAIN = "lock_again"
    private const val KEY_BOARD_OPTIONS = "board_options"
    private const val KEY_QUICK_FOLDER = "quick_capture_folder"
    val TRASH_RETENTION_CHOICES = listOf(7, 14, 30, 60, 90)

    private val _currentStyle = MutableStateFlow(PaperFontStyle.COMIC_NEUE)
    val currentStyle: StateFlow<PaperFontStyle> = _currentStyle.asStateFlow()

    private val _themeMode = MutableStateFlow(ThemeMode.LIGHT)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _appLockEnabled = MutableStateFlow(false)
    val appLockEnabled: StateFlow<Boolean> = _appLockEnabled.asStateFlow()

    private val _autoSortChecked = MutableStateFlow(false)
    val autoSortChecked: StateFlow<Boolean> = _autoSortChecked.asStateFlow()

    private val _fullPictures = MutableStateFlow(false)
    val fullPictures: StateFlow<Boolean> = _fullPictures.asStateFlow()

    private val _boardPictures = MutableStateFlow(false)
    val boardPictures: StateFlow<Boolean> = _boardPictures.asStateFlow()

    private val _widgetPictures = MutableStateFlow(false)
    val widgetPictures: StateFlow<Boolean> = _widgetPictures.asStateFlow()

    private val _highQualityVoice = MutableStateFlow(false)
    val highQualityVoice: StateFlow<Boolean> = _highQualityVoice.asStateFlow()

    private val _voiceJumpSeconds = MutableStateFlow(5)
    val voiceJumpSeconds: StateFlow<Int> = _voiceJumpSeconds.asStateFlow()

    private val _voiceOnCards = MutableStateFlow(true)
    val voiceOnCards: StateFlow<Boolean> = _voiceOnCards.asStateFlow()

    private val _boardOptions = MutableStateFlow(BoardOption.AtFirst)
    val boardOptions: StateFlow<Set<String>> = _boardOptions.asStateFlow()

    private val _iconColor = MutableStateFlow(AppIconColor.BLUE)
    val iconColor: StateFlow<AppIconColor> = _iconColor.asStateFlow()

    private val _flagSecureEnabled = MutableStateFlow(true)
    val flagSecureEnabled: StateFlow<Boolean> = _flagSecureEnabled.asStateFlow()

    private val _hapticsEnabled = MutableStateFlow(true)
    val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

    private val _privateKeyboard = MutableStateFlow(true)
    val privateKeyboard: StateFlow<Boolean> = _privateKeyboard.asStateFlow()

    private val _hideLockedTitles = MutableStateFlow(true)
    val hideLockedTitles: StateFlow<Boolean> = _hideLockedTitles.asStateFlow()

    private val _defaultNoteColor = MutableStateFlow(PaperPalette.DefaultColorHex)
    val defaultNoteColor: StateFlow<String> = _defaultNoteColor.asStateFlow()

    private val _trashRetentionDays = MutableStateFlow(30)
    val trashRetentionDays: StateFlow<Int> = _trashRetentionDays.asStateFlow()

    private val _isListView = MutableStateFlow(false)
    val isListView: StateFlow<Boolean> = _isListView.asStateFlow()

    private val _boardSort = MutableStateFlow("")
    val boardSort: StateFlow<String> = _boardSort.asStateFlow()

    private val _tellsAfterDestruct = MutableStateFlow(false)
    val tellsAfterDestruct: StateFlow<Boolean> = _tellsAfterDestruct.asStateFlow()

    private val _lockAgain = MutableStateFlow(LockAgain.NOW)
    val lockAgain: StateFlow<LockAgain> = _lockAgain.asStateFlow()

    private val _quickFolder = MutableStateFlow<Long?>(null)
    val quickFolder: StateFlow<Long?> = _quickFolder.asStateFlow()

    @Volatile
    private var isLoaded = false

    fun init(context: Context) {
        if (!isLoaded) load(context)
    }

    @Synchronized
    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _currentStyle.value = PaperFontStyle.fromKey(prefs.getString(KEY_FONT_STYLE, null))
        _themeMode.value = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, null))
        _appLockEnabled.value = prefs.getBoolean(KEY_APP_LOCK, false)
        _autoSortChecked.value = prefs.getBoolean(KEY_AUTO_SORT_CHECKED, false)
        _fullPictures.value = prefs.getBoolean(KEY_FULL_PICTURES, false)
        _boardPictures.value = prefs.getBoolean(KEY_BOARD_PICTURES, false)
        _widgetPictures.value = prefs.getBoolean(KEY_WIDGET_PICTURES, false)
        _highQualityVoice.value = prefs.getBoolean(KEY_HIGH_VOICE, false)
        _voiceJumpSeconds.value = prefs.getInt(KEY_VOICE_JUMP, 5).takeIf { it in VOICE_JUMPS } ?: 5
        _voiceOnCards.value = prefs.getBoolean(KEY_VOICE_ON_CARDS, true)
        _ownColors.value = prefs.getString(KEY_OWN_COLORS, null).orEmpty().split(',').mapNotNull { it.toIntOrNull() }.take(MOST_OWN_COLORS)
        _boardOptions.value = prefs.getStringSet(KEY_BOARD_OPTIONS, null)?.let(BoardOption::known) ?: BoardOption.AtFirst
        _iconColor.value = AppIconColor.fromKey(prefs.getString(KEY_ICON_COLOR, null))
        _flagSecureEnabled.value = prefs.getBoolean(KEY_FLAG_SECURE, true)
        _hapticsEnabled.value = prefs.getBoolean(KEY_HAPTICS, true)
        _privateKeyboard.value = prefs.getBoolean(KEY_PRIVATE_KEYBOARD, true)
        _hideLockedTitles.value = prefs.getBoolean(KEY_HIDE_LOCKED_TITLES, true)
        _defaultNoteColor.value = prefs.getString(KEY_DEFAULT_NOTE_COLOR, PaperPalette.DefaultColorHex)
            ?: PaperPalette.DefaultColorHex
        _trashRetentionDays.value = prefs.getInt(KEY_TRASH_RETENTION_DAYS, 30).coerceIn(1, 365)
        _isListView.value = prefs.getBoolean(KEY_BOARD_LIST_VIEW, false)
        _boardSort.value = prefs.getString(KEY_BOARD_ORDER, null)
            ?: prefs.getString(KEY_BOARD_SORT, "").orEmpty().takeUnless { it == SORT_MANUAL }.orEmpty()
        _tellsAfterDestruct.value = prefs.getBoolean(KEY_TELLS_AFTER_DESTRUCT, false)
        _lockAgain.value = LockAgain.fromKey(prefs.getString(KEY_LOCK_AGAIN, null))
        _quickFolder.value = prefs.getLong(KEY_QUICK_FOLDER, 0L).takeIf { it > 0L }
        isLoaded = true
    }

    fun getThemeModeSync(context: Context): ThemeMode {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val persisted = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, null))
        if (_themeMode.value != persisted) {
            _themeMode.value = persisted
        }
        return persisted
    }

    fun setStyle(context: Context, style: PaperFontStyle) {
        if (_currentStyle.value == style) return
        _currentStyle.value = style
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_FONT_STYLE, style.key).apply()
        PaperNoteWidgetUpdater.request(context)
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        if (_themeMode.value == mode) return
        _themeMode.value = mode
        ThemeBootstrap.apply(context, mode)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_THEME_MODE, mode.key).apply()
        PaperNoteWidgetUpdater.request(context)
    }

    fun setAppLockEnabled(context: Context, enabled: Boolean) {
        _appLockEnabled.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_APP_LOCK, enabled).commit()
        if (enabled) xyz.liecosys.papertabs.widget.WidgetTextRenderer.forget()
        (context.applicationContext as? xyz.liecosys.papertabs.PaperTabsApp)?.refreshWidgets()
    }

    fun setLockAgain(context: Context, choice: LockAgain) {
        _lockAgain.value = choice
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LOCK_AGAIN, choice.key).apply()
    }

    fun setQuickFolder(context: Context, folderId: Long?) {
        _quickFolder.value = folderId
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putLong(KEY_QUICK_FOLDER, folderId ?: 0L).apply()
    }

    fun setAutoSortChecked(context: Context, enabled: Boolean) {
        _autoSortChecked.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTO_SORT_CHECKED, enabled).apply()
    }

    fun setHighQualityVoice(context: Context, enabled: Boolean) {
        _highQualityVoice.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_HIGH_VOICE, enabled).apply()
    }

    fun setVoiceJumpSeconds(context: Context, seconds: Int) {
        if (seconds !in VOICE_JUMPS) return
        _voiceJumpSeconds.value = seconds
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_VOICE_JUMP, seconds).apply()
    }

    fun setVoiceOnCards(context: Context, enabled: Boolean) {
        _voiceOnCards.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_VOICE_ON_CARDS, enabled).apply()
    }

    const val MOST_OWN_COLORS = 7
    private const val KEY_OWN_COLORS = "own_colors"
    private val _ownColors = MutableStateFlow<List<Int>>(emptyList())
    val ownColors: StateFlow<List<Int>> = _ownColors.asStateFlow()

    fun keepOwnColor(context: Context, color: Int) {
        val next = (listOf(color) + _ownColors.value.filter { it != color }).take(MOST_OWN_COLORS)
        _ownColors.value = next
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_OWN_COLORS, next.joinToString(",")).apply()
    }

    fun setBoardOptions(context: Context, keys: Collection<String>) {
        val known = BoardOption.known(keys)
        _boardOptions.value = known
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putStringSet(KEY_BOARD_OPTIONS, known).apply()
    }

    fun setFullPictures(context: Context, enabled: Boolean) {
        _fullPictures.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_FULL_PICTURES, enabled).apply()
    }

    fun setBoardPictures(context: Context, enabled: Boolean) {
        _boardPictures.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_BOARD_PICTURES, enabled).apply()
    }

    fun setWidgetPictures(context: Context, enabled: Boolean) {
        _widgetPictures.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_WIDGET_PICTURES, enabled).apply()
    }

    fun setHapticsEnabled(context: Context, enabled: Boolean) {
        _hapticsEnabled.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_HAPTICS, enabled).apply()
    }

    fun setFlagSecureEnabled(context: Context, enabled: Boolean) {
        _flagSecureEnabled.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_FLAG_SECURE, enabled).apply()
    }

    fun setPrivateKeyboard(context: Context, enabled: Boolean) {
        _privateKeyboard.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_PRIVATE_KEYBOARD, enabled).apply()
    }

    fun setHideLockedTitles(context: Context, enabled: Boolean) {
        _hideLockedTitles.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_HIDE_LOCKED_TITLES, enabled).apply()
    }

    fun setDefaultNoteColor(context: Context, hex: String) {
        _defaultNoteColor.value = hex
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_DEFAULT_NOTE_COLOR, hex).apply()
    }

    fun setListView(context: Context, listView: Boolean) {
        _isListView.value = listView
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_BOARD_LIST_VIEW, listView).apply()
    }

    fun setBoardSort(context: Context, sort: String) {
        _boardSort.value = sort
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_BOARD_ORDER, sort).apply()
        PaperNoteWidgetUpdater.request(context)
    }

    fun setTellsAfterDestruct(context: Context, enabled: Boolean) {
        _tellsAfterDestruct.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_TELLS_AFTER_DESTRUCT, enabled).apply()
    }

    fun setTrashRetentionDays(context: Context, days: Int) {
        val clamped = days.coerceIn(1, 365)
        _trashRetentionDays.value = clamped
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_TRASH_RETENTION_DAYS, clamped).apply()
    }

    fun setAppIconColor(context: Context, color: AppIconColor) {
        if (_iconColor.value == color) return
        _iconColor.value = color
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_ICON_COLOR, color.key).apply()
    }

    private fun isEnabled(context: Context, color: AppIconColor): Boolean =
        when (val state = context.packageManager.getComponentEnabledSetting(ComponentName(context.packageName, color.aliasClass))) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> color == AppIconColor.BLUE
            else -> state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }

    fun isIconWaiting(context: Context): Boolean = AppIconColor.entries.any { isEnabled(context, it) != (it == _iconColor.value) }

    fun applyIcon(context: Context) {
        val chosen = _iconColor.value
        val changes = AppIconColor.entries.sortedByDescending { it == chosen }.filter { isEnabled(context, it) != (it == chosen) }
        if (changes.isEmpty()) return
        changes.forEach { color ->
            context.packageManager.setComponentEnabledSetting(
                ComponentName(context.packageName, color.aliasClass),
                if (color == chosen) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        syncShortcut(context)
    }

    fun exportSettingsDto(): BackupSettingsDto = BackupSettingsDto(
        fontStyle = _currentStyle.value.key,
        themeMode = _themeMode.value.key,
        appLockEnabled = _appLockEnabled.value,
        autoSortChecked = _autoSortChecked.value,
        appIconColor = _iconColor.value.key,
        flagSecureEnabled = _flagSecureEnabled.value,
        hideLockedTitles = _hideLockedTitles.value,
        defaultNoteColor = _defaultNoteColor.value,
        trashRetentionDays = _trashRetentionDays.value,
        isListView = _isListView.value,
        boardSort = _boardSort.value.ifEmpty { null },
        hapticsEnabled = _hapticsEnabled.value,
        tellsAfterDestruct = _tellsAfterDestruct.value,
        fullPictures = _fullPictures.value,
        boardPictures = _boardPictures.value,
        widgetPictures = _widgetPictures.value,
        highQualityVoice = _highQualityVoice.value,
        voiceJumpSeconds = _voiceJumpSeconds.value,
        voiceOnCards = _voiceOnCards.value,
        boardOptions = _boardOptions.value.sorted()
    )

    fun hasCustomSettings(): Boolean =
        _currentStyle.value != PaperFontStyle.COMIC_NEUE ||
            _themeMode.value != ThemeMode.LIGHT ||
            _appLockEnabled.value ||
            _autoSortChecked.value ||
            _iconColor.value != AppIconColor.BLUE ||
            !_flagSecureEnabled.value ||
            !_hideLockedTitles.value ||
            !_defaultNoteColor.value.equals(PaperPalette.DefaultColorHex, ignoreCase = true) ||
            _trashRetentionDays.value != 30 ||
            _isListView.value ||
            _boardSort.value.isNotEmpty() ||
            !_hapticsEnabled.value ||
            _tellsAfterDestruct.value ||
            _fullPictures.value ||
            _boardPictures.value ||
            _widgetPictures.value ||
            _highQualityVoice.value ||
            _voiceJumpSeconds.value != 5 ||
            !_voiceOnCards.value ||
            _boardOptions.value != BoardOption.AtFirst ||
            _lockAgain.value != LockAgain.NOW

    fun applyBackupSettings(context: Context, settings: BackupSettingsDto) {
        settings.fontStyle?.let { setStyle(context, PaperFontStyle.fromKey(it)) }
        settings.themeMode?.let { setThemeMode(context, ThemeMode.fromKey(it)) }
        settings.autoSortChecked?.let { setAutoSortChecked(context, it) }
        if (settings.hideLockedTitles == true) setHideLockedTitles(context, true)
        settings.defaultNoteColor?.let { hex ->
            if (PaperPalette.PastelSwatches.any { it.storedKey.equals(hex, ignoreCase = true) }) {
                setDefaultNoteColor(context, hex)
            }
        }
        settings.trashRetentionDays?.takeIf { it in TRASH_RETENTION_CHOICES }?.let { setTrashRetentionDays(context, it) }
        settings.isListView?.let { setListView(context, it) }
        settings.boardSort?.takeIf { it in BOARD_SORTS }?.let { setBoardSort(context, it) }
        settings.hapticsEnabled?.let { setHapticsEnabled(context, it) }
        settings.tellsAfterDestruct?.let { setTellsAfterDestruct(context, it) }
        settings.fullPictures?.let { setFullPictures(context, it) }
        settings.boardPictures?.let { setBoardPictures(context, it) }
        settings.widgetPictures?.let { setWidgetPictures(context, it) }
        settings.highQualityVoice?.let { setHighQualityVoice(context, it) }
        settings.voiceJumpSeconds?.let { setVoiceJumpSeconds(context, it) }
        settings.voiceOnCards?.let { setVoiceOnCards(context, it) }
        settings.boardOptions?.let { setBoardOptions(context, it) }
    }

    fun syncShortcutIfIconChanged(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_SHORTCUT_ICON, null) != _iconColor.value.key + SHORTCUTS && !isIconWaiting(context)) syncShortcut(context)
    }

    private fun syncShortcut(context: Context) {
        runCatching {
            val sm = context.getSystemService(ShortcutManager::class.java) ?: return
            val color = _iconColor.value
            val label = context.getString(R.string.shortcut_new_note)
            val intent = Intent(context, QuickCaptureActivity::class.java).apply {
                action = Intent.ACTION_VIEW
                addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
            }
            val shortcut = ShortcutInfo.Builder(context, "new_note_dynamic")
                .setShortLabel(label)
                .setLongLabel(label)
                .setIcon(Icon.createWithResource(context, color.mipmapRes))
                .setActivity(ComponentName(context.packageName, color.aliasClass))
                .setIntent(intent)
                .setStartingTheme(R.style.Theme_PaperTabs_TranslucentOverlay)
                .build()
            val record = context.getString(R.string.voice_record)
            val recording = ShortcutInfo.Builder(context, "record_voice_dynamic")
                .setShortLabel(record)
                .setLongLabel(context.getString(R.string.voice_record_voice))
                .setIcon(Icon.createWithResource(context, color.mipmapRes))
                .setActivity(ComponentName(context.packageName, color.aliasClass))
                .setIntent(recordIntent(context))
                .build()
            sm.setDynamicShortcuts(listOf(shortcut, recording))
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_SHORTCUT_ICON, color.key + SHORTCUTS).apply()
        }
    }
}

internal val LightPaperColorScheme = lightColorScheme(
    primary = Color(0xFF1E1D1A),
    onPrimary = Color(0xFFF5F1E4),
    primaryContainer = Color(0xFFC6DFF7),
    onPrimaryContainer = Color(0xFF1E1D1A),
    inversePrimary = Color(0xFFA1D2FA),
    secondary = Color(0xFF575346),
    onSecondary = Color(0xFFF5F1E4),
    secondaryContainer = Color(0xFFEBE4CE),
    onSecondaryContainer = Color(0xFF1E1D1A),
    tertiary = Color(0xFF1B5E91),
    onTertiary = Color(0xFFF5F1E4),
    tertiaryContainer = Color(0xFFC6DFF7),
    onTertiaryContainer = Color(0xFF1E1D1A),
    background = Color(0xFFF5F1E4),
    onBackground = Color(0xFF1E1D1A),
    surface = Color(0xFFF5F1E4),
    onSurface = Color(0xFF1E1D1A),
    surfaceVariant = Color(0xFFE4DEC8),
    onSurfaceVariant = Color(0xFF575346),
    surfaceTint = Color(0xFF575346),
    inverseSurface = Color(0xFF2A2824),
    inverseOnSurface = Color(0xFFF4F0E6),
    error = Color(0xFFB00000),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF4D6CF),
    onErrorContainer = Color(0xFF6B1F14),
    outline = Color(0xFFBDB6A2),
    outlineVariant = Color(0xFFD6CFBB),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFCF9F0),
    surfaceDim = Color(0xFFE4DEC8),
    surfaceContainer = Color(0xFFEFEAD8),
    surfaceContainerHigh = Color(0xFFEAE4D0),
    surfaceContainerHighest = Color(0xFFE4DEC8),
    surfaceContainerLow = Color(0xFFF5F1E4),
    surfaceContainerLowest = Color(0xFFFAF8F0),
    primaryFixed = Color(0xFFC6DFF7),
    primaryFixedDim = Color(0xFFA1D2FA),
    onPrimaryFixed = Color(0xFF1E1D1A),
    onPrimaryFixedVariant = Color(0xFF154E7A),
    secondaryFixed = Color(0xFFEBE4CE),
    secondaryFixedDim = Color(0xFFD6CFBB),
    onSecondaryFixed = Color(0xFF1E1D1A),
    onSecondaryFixedVariant = Color(0xFF575346),
    tertiaryFixed = Color(0xFFC6DFF7),
    tertiaryFixedDim = Color(0xFFA1D2FA),
    onTertiaryFixed = Color(0xFF1E1D1A),
    onTertiaryFixedVariant = Color(0xFF154E7A)
)

internal val DarkPaperColorScheme = darkColorScheme(
    primary = Color(0xFFF4F0E6),
    onPrimary = Color(0xFF191714),
    primaryContainer = Color(0xFF144366),
    onPrimaryContainer = Color(0xFFF4F0E6),
    inversePrimary = Color(0xFF154E7A),
    secondary = Color(0xFFCDC6B8),
    onSecondary = Color(0xFF191714),
    secondaryContainer = Color(0xFF2D2B27),
    onSecondaryContainer = Color(0xFFF4F0E6),
    tertiary = Color(0xFF6DB8F5),
    onTertiary = Color(0xFF10253A),
    tertiaryContainer = Color(0xFF144366),
    onTertiaryContainer = Color(0xFFF4F0E6),
    background = Color(0xFF191714),
    onBackground = Color(0xFFF4F0E6),
    surface = Color(0xFF191714),
    onSurface = Color(0xFFF4F0E6),
    surfaceVariant = Color(0xFF292724),
    onSurfaceVariant = Color(0xFFCDC6B8),
    surfaceTint = Color(0xFF292724),
    inverseSurface = Color(0xFFF5F1E4),
    inverseOnSurface = Color(0xFF1E1D1A),
    error = Color(0xFFFF453A),
    onError = Color(0xFF191714),
    errorContainer = Color(0xFF5A231C),
    onErrorContainer = Color(0xFFFFCDC6),
    outline = Color(0xFF6E685D),
    outlineVariant = Color(0xFF3A3733),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF32302D),
    surfaceDim = Color(0xFF131210),
    surfaceContainer = Color(0xFF211F1C),
    surfaceContainerHigh = Color(0xFF292724),
    surfaceContainerHighest = Color(0xFF32302D),
    surfaceContainerLow = Color(0xFF1D1B18),
    surfaceContainerLowest = Color(0xFF131210),
    primaryFixed = Color(0xFFC6DFF7),
    primaryFixedDim = Color(0xFFA1D2FA),
    onPrimaryFixed = Color(0xFF1E1D1A),
    onPrimaryFixedVariant = Color(0xFF154E7A),
    secondaryFixed = Color(0xFFEBE4CE),
    secondaryFixedDim = Color(0xFFD6CFBB),
    onSecondaryFixed = Color(0xFF1E1D1A),
    onSecondaryFixedVariant = Color(0xFF575346),
    tertiaryFixed = Color(0xFFC6DFF7),
    tertiaryFixedDim = Color(0xFFA1D2FA),
    onTertiaryFixed = Color(0xFF1E1D1A),
    onTertiaryFixedVariant = Color(0xFF154E7A)
)

private val PaperShapes = Shapes(
    extraSmall = RoundedCornerShape(PaperTokens.CornerSmall),
    small = RoundedCornerShape(PaperTokens.CornerMedium),
    medium = RoundedCornerShape(PaperTokens.CornerMedium),
    large = RoundedCornerShape(PaperTokens.CornerLarge),
    extraLarge = RoundedCornerShape(PaperTokens.CornerLarge)
)

internal val LocalWritingScale = staticCompositionLocalOf { 1f }

@Composable
fun PaperTabsTheme(
    fontStyle: PaperFontStyle = PaperFontStyle.COMIC_NEUE,
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    PaperPalette.isDarkMode = useDark
    SideEffect {
        PaperPalette.isDarkMode = useDark
    }

    val colorScheme = if (useDark) DarkPaperColorScheme else LightPaperColorScheme
    val typography = remember(fontStyle, useDark) { paperTypographyFor(fontStyle) }
    CompositionLocalProvider(LocalWritingScale provides PaperTypefaces.scaleOf(fontStyle), LocalReducedMotion provides observeReducedMotion()) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = PaperShapes,
            content = content
        )
    }
}
