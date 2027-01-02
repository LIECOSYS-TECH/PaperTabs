// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver

class FirstFrameHold(private val view: View) : ViewTreeObserver.OnPreDrawListener {
    private val startedAt = SystemClock.uptimeMillis()
    private var released = false

    init {
        view.viewTreeObserver.addOnPreDrawListener(this)
    }

    fun release() {
        released = true
        view.invalidate()
    }

    override fun onPreDraw(): Boolean {
        if (!released && SystemClock.uptimeMillis() - startedAt < MAX_HOLD_MS) return false
        view.viewTreeObserver.removeOnPreDrawListener(this)
        return true
    }

    companion object {
        const val MAX_HOLD_MS = 600L
    }
}
