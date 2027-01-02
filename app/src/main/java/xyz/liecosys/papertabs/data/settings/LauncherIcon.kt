// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.settings

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import androidx.annotation.StringRes
import androidx.core.content.edit
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.quickcapture.QuickCaptureActivity
import xyz.liecosys.papertabs.widget.recordIntent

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

object LauncherIcon {
    private const val KEY_SHORTCUT_ICON = "shortcut_icon_color"
    private const val SHORTCUTS = "+recordn"

    private val chosen get() = AppSettings.iconColor.value

    private fun componentOf(context: Context, color: AppIconColor) = ComponentName(context.packageName, color.aliasClass)

    private fun isEnabled(context: Context, color: AppIconColor): Boolean =
        when (val state = context.packageManager.getComponentEnabledSetting(componentOf(context, color))) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> color == AppIconColor.BLUE
            else -> state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }

    private fun isWrong(context: Context, color: AppIconColor) = isEnabled(context, color) != (color == chosen)

    fun isWaiting(context: Context): Boolean = AppIconColor.entries.any { isWrong(context, it) }

    fun apply(context: Context) {
        val changes = AppIconColor.entries.sortedByDescending { it == chosen }.filter { isWrong(context, it) }
        if (changes.isEmpty()) return
        changes.forEach { color ->
            val state =
                if (color == chosen) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            context.packageManager.setComponentEnabledSetting(componentOf(context, color), state, PackageManager.DONT_KILL_APP)
        }
        renewShortcuts(context)
    }

    fun renewShortcutsIfChanged(context: Context) {
        val stored = AppStorage.settings(context).getString(KEY_SHORTCUT_ICON, null)
        if (stored != chosen.key + SHORTCUTS && !isWaiting(context)) renewShortcuts(context)
    }

    private fun renewShortcuts(context: Context) {
        runCatching {
            val manager = context.getSystemService(ShortcutManager::class.java) ?: return
            val color = chosen
            manager.setDynamicShortcuts(listOf(newNote(context, color), recording(context, color)))
            AppStorage.settings(context).edit { putString(KEY_SHORTCUT_ICON, color.key + SHORTCUTS) }
        }
    }

    private fun newNote(context: Context, color: AppIconColor): ShortcutInfo {
        val label = context.getString(R.string.shortcut_new_note)
        val intent = Intent(
            context,
            QuickCaptureActivity::class.java
        ).setAction(Intent.ACTION_VIEW).addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
        return shortcut(context, "new_note_dynamic", color, intent)
            .setShortLabel(label)
            .setLongLabel(label)
            .setStartingTheme(R.style.Theme_PaperTabs_TranslucentOverlay)
            .build()
    }

    private fun recording(context: Context, color: AppIconColor) = shortcut(context, "record_voice_dynamic", color, recordIntent(context))
        .setShortLabel(context.getString(R.string.voice_record))
        .setLongLabel(context.getString(R.string.voice_record_voice))
        .build()

    private fun shortcut(context: Context, id: String, color: AppIconColor, intent: Intent) = ShortcutInfo.Builder(context, id)
        .setIcon(Icon.createWithResource(context, color.mipmapRes))
        .setActivity(componentOf(context, color))
        .setIntent(intent)
}
