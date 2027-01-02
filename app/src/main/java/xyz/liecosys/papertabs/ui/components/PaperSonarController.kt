// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.content.Context
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.text
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class SonarTone {
    NEUTRAL,
    SUCCESS,
    WARNING,
    DESTRUCTIVE,
    LOADING
}

data class SonarToast(
    val uid: Long,
    val source: String?,
    val message: String,
    val tone: SonarTone,
    val morphIcon: MorphIconData?,
    val actionLabel: String?,
    val onAction: (() -> Unit)?,
    val durationMs: Long,
    val version: Int = 0,
    val leaving: Boolean = false
) {
    val text: String get() = message
}

internal const val ARRIVE_MS = 480
internal const val LEAVE_MS = 370
private const val WITH_BUTTON_MS = 8000L

internal fun timeToTap(context: Context, usualMs: Long): Long =
    context.getSystemService(AccessibilityManager::class.java)
        .getRecommendedTimeoutMillis(usualMs.toInt(), AccessibilityManager.FLAG_CONTENT_CONTROLS).toLong()

object PaperSonarController {
    private const val MAX_LIVE = 3
    private const val TOUCH_WINDOW_MS = 6000L

    private val uids = AtomicLong(0)
    private val sources = AtomicLong(0)
    private val _toasts = MutableStateFlow<List<SonarToast>>(emptyList())
    val toasts: StateFlow<List<SonarToast>> = _toasts.asStateFlow()

    @Volatile private var touchSource: String? = null
    @Volatile private var touchAt: Long = 0L

    fun newSource(): String = "ctl#${sources.incrementAndGet()}"

    fun noteTouch(source: String) {
        touchSource = source
        touchAt = SystemClock.elapsedRealtime()
    }

    private fun recentTouch(): String? {
        val src = touchSource ?: return null
        return if (SystemClock.elapsedRealtime() - touchAt <= TOUCH_WINDOW_MS) src else null
    }

    fun show(
        message: String,
        tone: SonarTone = SonarTone.NEUTRAL,
        icon: ImageVector? = null,
        morphIcon: MorphIconData? = null,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMs: Long? = null,
        key: String? = null
    ) {
        val resolvedMorph = morphIcon ?: mapIcon(icon) ?: when (tone) {
            SonarTone.SUCCESS -> PaperIcons.MorphCircleCheck
            SonarTone.WARNING -> PaperIcons.MorphCircleAlert
            SonarTone.DESTRUCTIVE -> PaperIcons.MorphCircleX
            SonarTone.LOADING -> PaperIcons.MorphLoader
            SonarTone.NEUTRAL -> null
        }
        val duration = durationMs ?: if (onAction != null) WITH_BUTTON_MS else when (tone) {
            SonarTone.NEUTRAL, SonarTone.SUCCESS -> 4000L
            SonarTone.WARNING, SonarTone.DESTRUCTIVE -> 6000L
            SonarTone.LOADING -> 0L
        }
        val source = key ?: recentTouch()
        _toasts.update { list ->
            val match = list.firstOrNull {
                (source != null && it.source == source) || it.message == message
            }
            if (match != null) {
                val updated = match.copy(
                    source = source ?: match.source,
                    message = message,
                    tone = tone,
                    morphIcon = resolvedMorph,
                    actionLabel = actionLabel,
                    onAction = onAction,
                    durationMs = duration,
                    version = match.version + 1,
                    leaving = false
                )
                listOf(updated) + list.filter { it.uid != match.uid }
            } else {
                val fresh = SonarToast(
                    uid = uids.incrementAndGet(),
                    source = source,
                    message = message,
                    tone = tone,
                    morphIcon = resolvedMorph,
                    actionLabel = actionLabel,
                    onAction = onAction,
                    durationMs = duration
                )
                var live = 0
                (listOf(fresh) + list).map {
                    if (it.leaving) it else {
                        live++
                        if (live > MAX_LIVE) it.copy(leaving = true) else it
                    }
                }
            }
        }
    }

    fun dismiss() {
        _toasts.update { list -> list.map { if (it.leaving) it else it.copy(leaving = true) } }
    }

    fun take(uid: Long): Boolean {
        val isLive = _toasts.value.any { it.uid == uid && !it.leaving }
        dismiss(uid)
        return isLive
    }

    fun dismiss(uid: Long) {
        _toasts.update { list -> list.map { if (it.uid == uid && !it.leaving) it.copy(leaving = true) else it } }
    }

    fun dismiss(key: String) {
        _toasts.update { list -> list.map { if (it.source == key && !it.leaving) it.copy(leaving = true) else it } }
    }

    internal fun remove(uid: Long) {
        _toasts.update { list -> list.filter { it.uid != uid } }
    }

    private fun mapIcon(icon: ImageVector?): MorphIconData? = when (icon) {
        null -> null
        PaperIcons.Bell -> PaperIcons.MorphBellActive
        PaperIcons.LockClosed -> PaperIcons.MorphLockClosed
        PaperIcons.ExportFile -> PaperIcons.MorphExportFile
        PaperIcons.Duplicate -> PaperIcons.MorphDuplicate
        PaperIcons.RestoreArrow -> PaperIcons.MorphRestoreArrow
        PaperIcons.TrashOutline -> PaperIcons.MorphTrashOpen
        else -> null
    }
}

internal class SonarColors(isDark: Boolean) {
    private val isCream = !isDark
    val paper = if (isCream) Color(0xFFFFFDF7) else Color(0xFF393835)
    val ink = if (isCream) Color(0xFF1E1D1A) else Color(0xFFF4F0E6)
    val quiet = if (isCream) Color(0xFF575346) else Color(0xFFCDC6B8)
    val border = ink.copy(alpha = 0.12f)
    val success = if (isCream) Color(0xFF047857) else Color(0xFF62D39D)
    val error = if (isCream) Color(0xFFB00000) else Color(0xFFFF453A)
    val warning = if (isCream) Color(0xFF8A5A00) else Color(0xFFE0B050)
    val action = if (isCream) Color(0xFF154E7A) else Color(0xFFB5DCFC)

    fun tone(tone: SonarTone): Color = when (tone) {
        SonarTone.SUCCESS -> success
        SonarTone.DESTRUCTIVE -> error
        SonarTone.WARNING -> warning
        SonarTone.NEUTRAL, SonarTone.LOADING -> quiet
    }
}
