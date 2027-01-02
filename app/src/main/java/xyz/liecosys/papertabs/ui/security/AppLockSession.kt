// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import xyz.liecosys.papertabs.data.repository.DecryptCache
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.voice.VoicePlayer
import xyz.liecosys.papertabs.data.voice.VoiceWaves

object AppLockSession {
    const val BRIEF_EXIT_MS = 10_000L
    const val VERIFY_MS = 60_000L
    private const val SLEEP_MS = 1_000L

    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    private val _isLockedNoteOpen = MutableStateFlow(false)
    val isLockedNoteOpen: StateFlow<Boolean> = _isLockedNoteOpen.asStateFlow()
    private var openLockedNotes = 0
    internal var closings = 0L
        private set

    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val delayedHide = Runnable { hideWhatIsDue() }
    private val noteHolders = CopyOnWriteArraySet<() -> Boolean>()
    private val covers = CopyOnWriteArraySet<() -> Unit>()
    private val waitingForUnlock = ArrayDeque<() -> Unit>()

    private var briefExitUntil = 0L
    private var lockDueAt = 0L
    private var notesDueAt = 0L
    private var sleptBefore = 0L

    @Volatile
    var sealer: () -> Unit = { LockedNoteVault.seal() }

    fun beginBriefExit(lengthMs: Long = BRIEF_EXIT_MS) {
        briefExitUntil = SystemClock.elapsedRealtime() + lengthMs
    }

    val isBriefExit: Boolean
        get() = SystemClock.elapsedRealtime() < briefExitUntil

    val hidesFromRecents: Boolean
        get() = AppSettings.appLockEnabled.value || _isLockedNoteOpen.value

    fun lockedNoteOpened() {
        openLockedNotes++
        _isLockedNoteOpen.value = true
    }

    fun lockedNoteClosed() {
        openLockedNotes--
        _isLockedNoteOpen.value = openLockedNotes > 0
    }

    fun endBriefExit() {
        briefExitUntil = 0L
    }

    fun addNoteHolder(dropPlaintext: () -> Boolean) {
        noteHolders.add(dropPlaintext)
    }

    fun removeNoteHolder(dropPlaintext: () -> Boolean) {
        noteHolders.remove(dropPlaintext)
    }

    fun addCover(cover: () -> Unit) {
        covers.add(cover)
    }

    fun removeCover(cover: () -> Unit) {
        covers.remove(cover)
    }

    fun unlock() {
        _isUnlocked.value = true
        while (_isUnlocked.value) {
            val action = waitingForUnlock.removeFirstOrNull() ?: break
            action()
        }
    }

    fun whenUnlocked(action: () -> Unit) {
        if (!AppSettings.appLockEnabled.value || _isUnlocked.value) action() else waitingForUnlock.addLast(action)
    }

    fun hide() {
        cancelDelayedHide()
        VoicePlayer.forgetIfLocked()
        VoiceWaves.forget()
        val appLock = AppSettings.appLockEnabled.value
        if (appLock) _isUnlocked.value = false
        if (closeNotes() || appLock) covers.forEach { it() }
    }

    private fun closeNotes(): Boolean {
        closings++
        var hidNote = false
        noteHolders.forEach { if (it()) hidNote = true }
        sealer()
        return hidNote
    }

    fun onBackground() {
        DecryptCache.clear()
        cancelDelayedHide()
        val now = SystemClock.elapsedRealtime()
        val brief = (briefExitUntil - now).coerceAtLeast(0L)
        val grace = if (AppSettings.appLockEnabled.value) AppSettings.lockAgain.value.graceMs else 0L
        val wait = maxOf(brief, grace)
        if (wait == 0L) {
            hide()
            return
        }
        sleptBefore = sleptSoFar()
        lockDueAt = if (wait == Long.MAX_VALUE) wait else now + wait
        notesDueAt = now + brief
        hideWhatIsDue()
    }

    private fun hideWhatIsDue() {
        val now = SystemClock.elapsedRealtime()
        if (now >= lockDueAt || sleptSoFar() - sleptBefore > SLEEP_MS) {
            hide()
            return
        }
        if (now >= notesDueAt) {
            notesDueAt = Long.MAX_VALUE
            if (closeNotes()) covers.forEach { it() }
        }
        val next = minOf(notesDueAt, lockDueAt)
        if (next != Long.MAX_VALUE) handler.postDelayed(delayedHide, next - now)
    }

    private fun sleptSoFar() = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()

    fun onForeground() {
        if (lockDueAt != 0L) {
            handler.removeCallbacks(delayedHide)
            hideWhatIsDue()
        }
        cancelDelayedHide()
        endBriefExit()
    }

    fun syncWithPreference(appLockEnabled: Boolean) {
        if (!appLockEnabled) _isUnlocked.value = true
    }

    private fun cancelDelayedHide() {
        lockDueAt = 0L
        notesDueAt = 0L
        handler.removeCallbacks(delayedHide)
    }
}
