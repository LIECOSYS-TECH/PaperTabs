// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import androidx.core.content.ContextCompat
import java.time.LocalTime

internal object PhoneTheme {
    fun isDark(context: Context): Boolean {
        val phone = context.getSystemService(UiModeManager::class.java)
        return when (phone?.nightMode) {
            UiModeManager.MODE_NIGHT_YES -> true
            UiModeManager.MODE_NIGHT_NO -> false
            UiModeManager.MODE_NIGHT_CUSTOM -> isBetween(LocalTime.now(), phone.customNightModeStart, phone.customNightModeEnd)
            else -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        }
    }

    internal fun isBetween(now: LocalTime, start: LocalTime, end: LocalTime): Boolean =
        if (start <= end) now >= start && now < end else now >= start || now < end

    fun watch(context: Context, onChange: () -> Unit) {
        var last = isDark(context)
        fun check() {
            val now = isDark(context)
            if (now == last) return
            last = now
            onChange()
        }
        context.registerComponentCallbacks(object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) = check()

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
        })
        ContextCompat.registerReceiver(
            context,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) = check()
            },
            IntentFilter(Intent.ACTION_CONFIGURATION_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }
}
