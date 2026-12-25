// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import xyz.liecosys.papertabs.reminder.NoticeBlock
import xyz.liecosys.papertabs.reminder.ReminderNotices
import xyz.liecosys.papertabs.ui.security.AppLockSession

internal fun openNotificationSettings(context: Context, channel: String) {
    AppLockSession.beginBriefExit()
    runCatching { context.startActivity(ReminderNotices.settingsIntent(context, channel)) }
}

@Composable
internal fun rememberNoticeBlock(channel: String): State<NoticeBlock> {
    val context = LocalContext.current
    val state = remember(channel) { mutableStateOf(ReminderNotices.blockOf(context, channel)) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, channel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) state.value = ReminderNotices.blockOf(context, channel)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return state
}
