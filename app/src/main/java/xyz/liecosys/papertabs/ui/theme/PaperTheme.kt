// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.theme

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import xyz.liecosys.papertabs.quickcapture.QuickCaptureActivity
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.security.BackupSettingsDto
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.widget.PaperNoteWidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import xyz.liecosys.papertabs.data.AppStorage

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class AppIconColor(
    val key: String,
    val aliasClass: String,
    val hex: String,
    val mipmapRes: Int
) {
    BLUE("blue", "xyz.liecosys.papertabs.LauncherBlue", "#CBE1F5", R.mipmap.ic_launcher_blue),
    YELLOW("yellow", "xyz.liecosys.papertabs.LauncherYellow", "#F6F2B8", R.mipmap.ic_launcher),
    PINK("pink", "xyz.liecosys.papertabs.LauncherPink", "#F5C6D6", R.mipmap.ic_launcher_pink),
    MINT("mint", "xyz.liecosys.papertabs.LauncherMint", "#C8E6CE", R.mipmap.ic_launcher_mint),
    PEACH("peach", "xyz.liecosys.papertabs.LauncherPeach", "#F8DEC0", R.mipmap.ic_launcher_peach),
    LAVENDER("lavender", "xyz.liecosys.papertabs.LauncherLavender", "#DFC2E6", R.mipmap.ic_launcher_lavender);

    companion object {
        fun fromKey(key: String?): AppIconColor =
            entries.firstOrNull { it.key == key } ?: BLUE
    }
}

object FontStyleStore {
    private const val PREFS_NAME = AppStorage.PREFS_NAME
    private const val KEY_FONT_STYLE = "font_style"
    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_APP_LOCK = "app_lock_enabled"
    private const val KEY_AUTO_SORT_CHECKED = "auto_sort_checked"
    private const val KEY_ICON_COLOR = "app_icon_color"
    private const val KEY_SHORTCUT_ICON = "shortcut_icon_color"
    private const val KEY_FLAG_SECURE = "flag_secure_enabled"
    private const val KEY_HAPTICS = "haptics_enabled"
    private const val KEY_PRIVATE_KEYBOARD = "private_keyboard"
    private const val KEY_HIDE_LOCKED_TITLES = "hide_locked_titles"
    private const val KEY_DEFAULT_NOTE_COLOR = "default_note_color"
    private const val KEY_TRASH_RETENTION_DAYS = "trash_retention_days"
    private const val KEY_BOARD_LIST_VIEW = "board_list_view"
    val TRASH_RETENTION_CHOICES = listOf(7, 14, 30, 60, 90)

    private val _currentStyle = MutableStateFlow(PaperFontStyle.COMIC_NEUE)
    val currentStyle: StateFlow<PaperFontStyle> = _currentStyle.asStateFlow()

    private val _themeMode = MutableStateFlow(ThemeMode.SYSTEM)
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private val _appLockEnabled = MutableStateFlow(false)
    val appLockEnabled: StateFlow<Boolean> = _appLockEnabled.asStateFlow()

    private val _autoSortChecked = MutableStateFlow(false)
    val autoSortChecked: StateFlow<Boolean> = _autoSortChecked.asStateFlow()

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

    fun init(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _currentStyle.value = PaperFontStyle.fromKey(prefs.getString(KEY_FONT_STYLE, null))
        _themeMode.value = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, null))
        _appLockEnabled.value = prefs.getBoolean(KEY_APP_LOCK, false)
        _autoSortChecked.value = prefs.getBoolean(KEY_AUTO_SORT_CHECKED, false)
        _iconColor.value = AppIconColor.fromKey(prefs.getString(KEY_ICON_COLOR, null))
        _flagSecureEnabled.value = prefs.getBoolean(KEY_FLAG_SECURE, true)
        _hapticsEnabled.value = prefs.getBoolean(KEY_HAPTICS, true)
        _privateKeyboard.value = prefs.getBoolean(KEY_PRIVATE_KEYBOARD, true)
        _hideLockedTitles.value = prefs.getBoolean(KEY_HIDE_LOCKED_TITLES, true)
        _defaultNoteColor.value = prefs.getString(KEY_DEFAULT_NOTE_COLOR, PaperPalette.DefaultColorHex)
            ?: PaperPalette.DefaultColorHex
        _trashRetentionDays.value = prefs.getInt(KEY_TRASH_RETENTION_DAYS, 30).coerceIn(1, 365)
        _isListView.value = prefs.getBoolean(KEY_BOARD_LIST_VIEW, false)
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
        _currentStyle.value = style
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_FONT_STYLE, style.key).apply()
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { PaperNoteWidgetUpdater.updateAll(appCtx) }
        }
    }

    fun setThemeMode(context: Context, mode: ThemeMode) {
        _themeMode.value = mode
        ThemeBootstrap.apply(context, mode)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_THEME_MODE, mode.key).apply()
        val appCtx = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { PaperNoteWidgetUpdater.updateAll(appCtx) }
        }
    }

    fun setAppLockEnabled(context: Context, enabled: Boolean) {
        _appLockEnabled.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_APP_LOCK, enabled).commit()
        (context.applicationContext as? xyz.liecosys.papertabs.PaperTabsApp)?.refreshWidgets()
    }

    fun setAutoSortChecked(context: Context, enabled: Boolean) {
        _autoSortChecked.value = enabled
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTO_SORT_CHECKED, enabled).apply()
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
        val pm = context.packageManager

        pm.setComponentEnabledSetting(
            ComponentName(context.packageName, color.aliasClass),
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP
        )
        AppIconColor.entries.filter { it != color }.forEach { entry ->
            pm.setComponentEnabledSetting(
                ComponentName(context.packageName, entry.aliasClass),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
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
        isListView = _isListView.value
    )

    fun hasCustomSettings(): Boolean =
        _currentStyle.value != PaperFontStyle.COMIC_NEUE ||
            _themeMode.value != ThemeMode.SYSTEM ||
            _appLockEnabled.value ||
            _autoSortChecked.value ||
            _iconColor.value != AppIconColor.BLUE ||
            !_flagSecureEnabled.value ||
            !_hideLockedTitles.value ||
            !_defaultNoteColor.value.equals(PaperPalette.DefaultColorHex, ignoreCase = true) ||
            _trashRetentionDays.value != 30 ||
            _isListView.value

    fun applyBackupSettings(context: Context, settings: BackupSettingsDto) {
        settings.fontStyle?.let { setStyle(context, PaperFontStyle.fromKey(it)) }
        settings.themeMode?.let { setThemeMode(context, ThemeMode.fromKey(it)) }
        settings.autoSortChecked?.let { setAutoSortChecked(context, it) }
        settings.appIconColor?.let { setAppIconColor(context, AppIconColor.fromKey(it)) }
        if (settings.hideLockedTitles == true) setHideLockedTitles(context, true)
        settings.defaultNoteColor?.let { hex ->
            if (PaperPalette.PastelSwatches.any { it.hex.equals(hex, ignoreCase = true) }) {
                setDefaultNoteColor(context, hex)
            }
        }
        settings.trashRetentionDays?.takeIf { it in TRASH_RETENTION_CHOICES }?.let { setTrashRetentionDays(context, it) }
        settings.isListView?.let { setListView(context, it) }
    }

    fun syncShortcutIfIconChanged(context: Context) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getString(KEY_SHORTCUT_ICON, null) != _iconColor.value.key) syncShortcut(context)
    }

    private fun syncShortcut(context: Context) {
        runCatching {
            val sm = context.getSystemService(ShortcutManager::class.java) ?: return
            val color = _iconColor.value
            val label = context.getString(R.string.shortcut_new_note)
            val intent = Intent(context, QuickCaptureActivity::class.java).apply {
                action = Intent.ACTION_VIEW
            }
            val shortcut = ShortcutInfo.Builder(context, "new_note_dynamic")
                .setShortLabel(label)
                .setLongLabel(label)
                .setIcon(Icon.createWithResource(context, color.mipmapRes))
                .setActivity(ComponentName(context.packageName, color.aliasClass))
                .setIntent(intent)
                .build()
            sm.setDynamicShortcuts(listOf(shortcut))
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_SHORTCUT_ICON, color.key).apply()
        }
    }
}

private val LightPaperColorScheme = lightColorScheme(
    primary = Color(0xFF1E1D1A),
    onPrimary = Color(0xFFF5F1E4),
    primaryContainer = Color(0xFFC6DFF7),
    onPrimaryContainer = Color(0xFF1E1D1A),
    secondary = Color(0xFF575346),
    onSecondary = Color(0xFFF5F1E4),
    secondaryContainer = Color(0xFFEBE4CE),
    onSecondaryContainer = Color(0xFF1E1D1A),
    background = Color(0xFFF5F1E4),
    onBackground = Color(0xFF1E1D1A),
    surface = Color(0xFFF5F1E4),
    onSurface = Color(0xFF1E1D1A),
    surfaceVariant = Color(0xFFC6DFF7),
    onSurfaceVariant = Color(0xFF575346),
    surfaceContainerLowest = Color(0xFFFAF8F0),
    surfaceContainerLow = Color(0xFFF5F1E4),
    surfaceContainer = Color(0xFFEFEAD8),
    surfaceContainerHigh = Color(0xFFEAE4D0),
    surfaceContainerHighest = Color(0xFFE4DEC8),
    outline = Color(0xFF8A8473),
    error = Color(0xFFB84A39),
    onError = Color(0xFFFFFFFF)
)

private val DarkPaperColorScheme = darkColorScheme(
    primary = Color(0xFFF4F0E6),
    onPrimary = Color(0xFF191714),
    primaryContainer = Color(0xFF144366),
    onPrimaryContainer = Color(0xFFF4F0E6),
    secondary = Color(0xFFCDC6B8),
    onSecondary = Color(0xFF191714),
    secondaryContainer = Color(0xFF2D2B27),
    onSecondaryContainer = Color(0xFFF4F0E6),
    tertiary = Color(0xFF6DB8F5),
    onTertiary = Color(0xFF10253A),
    background = Color(0xFF191714),
    onBackground = Color(0xFFF4F0E6),
    surface = Color(0xFF191714),
    onSurface = Color(0xFFF4F0E6),
    surfaceVariant = Color(0xFF292724),
    onSurfaceVariant = Color(0xFFCDC6B8),
    surfaceTint = Color(0xFF292724),
    surfaceContainerLowest = Color(0xFF131210),
    surfaceContainerLow = Color(0xFF1D1B18),
    surfaceContainer = Color(0xFF211F1C),
    surfaceContainerHigh = Color(0xFF292724),
    surfaceContainerHighest = Color(0xFF32302D),
    outline = Color(0xFF8B8475),
    outlineVariant = Color(0xFF3A3733),
    error = Color(0xFFFF7A70),
    onError = Color(0xFF191714)
)

private val PaperShapes = Shapes(
    extraSmall = RoundedCornerShape(16.dp),
    small = RoundedCornerShape(18.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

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
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = PaperShapes,
        content = content
    )
}
