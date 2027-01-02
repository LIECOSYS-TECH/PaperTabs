// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import androidx.annotation.StringRes
import xyz.liecosys.papertabs.R

enum class LockAgain(val key: String, @StringRes val label: Int, val graceMs: Long) {
    NOW("now", R.string.lock_again_now, 0L),
    ONE_MINUTE("1m", R.string.lock_again_minute, 60_000L),
    FIVE_MINUTES("5m", R.string.lock_again_five, 300_000L),
    SCREEN_OFF("screen", R.string.lock_again_screen_off, Long.MAX_VALUE);

    companion object {
        fun fromKey(key: String?): LockAgain = entries.firstOrNull { it.key == key } ?: NOW
    }
}
