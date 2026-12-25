// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import androidx.fragment.app.FragmentActivity
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

internal fun switchAppLock(activity: FragmentActivity?, turnOn: Boolean) {
    if (activity == null) return
    BiometricHelper.authenticate(
        activity = activity,
        title = activity.getString(if (turnOn) R.string.app_lock_on_title else R.string.app_lock_off_title),
        subtitle = activity.getString(if (turnOn) R.string.app_lock_on_reason else R.string.app_lock_off_reason),
        onSuccess = {
            FontStyleStore.setAppLockEnabled(activity, turnOn)
            PaperSonarController.show(
                message = activity.getString(if (turnOn) R.string.app_lock_is_on else R.string.app_lock_is_off),
                tone = if (turnOn) SonarTone.SUCCESS else SonarTone.NEUTRAL,
                morphIcon = if (turnOn) PaperIcons.MorphLockClosed else PaperIcons.MorphLockOpen
            )
        }
    )
}
