// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.activity.BackEventCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import xyz.liecosys.papertabs.ui.theme.PaperMotion

private const val RISE_MS = 160
private const val FLICK_DP_PER_MS = 0.4f
private const val CLOSE_SHARE = 0.25f
private const val HELD_GIVE_DP = 24f
private const val BACK_PULL = 0.1f
private val BackPull = CubicBezierEasing(0f, 0f, 0f, 1f)

internal class SheetMotion(
    private val entry: SheetEntry,
    private val sheets: PaperSheetList,
    private val scope: CoroutineScope,
    private val feel: Feel,
    private val dp: Float,
    private val isReduced: Boolean
) {
    var height by mutableIntStateOf(0)
    var isShown by mutableStateOf(false)
        private set
    var willClose by mutableStateOf(false)
        private set
    val y = Animatable(0f)
    val fade = Animatable(0f)
    val gone = Animatable(0f)
    val rise = Animatable(if (entry.isForTyping) 1f else 0f)
    private var raw = 0f
    private var isHeld = false
    private var isDragging = false
    private var isClosing = false

    private fun progress(): Float {
        if (!isShown || height <= 0) return 0f
        val open = if (entry.growth.isSolid) 1f else entry.growth.share.value.coerceIn(0f, 1f)
        return open * (1f - rise.value) * (1f - y.value.coerceIn(0f, height.toFloat()) / height)
    }

    private fun display(r: Float): Float = when {
        r < 0f -> -(max(0f, 8f * (ln(-r / dp + 1f) - 2f)) * dp)
        isHeld -> HELD_GIVE_DP * dp * (1f - exp(-r / (HELD_GIVE_DP * 3f * dp)))
        else -> r
    }

    private fun applyRaw(r: Float) {
        raw = r
        val closes = !isHeld && r > height * CLOSE_SHARE
        if (closes && !willClose) feel(HapticFeedbackType.GestureThresholdActivate)
        willClose = closes
        scope.launch(start = CoroutineStart.UNDISPATCHED) { y.snapTo(display(r)) }
    }

    private fun beginDrag() {
        isDragging = true
        isHeld = !entry.canDismiss()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { y.stop() }
        raw = max(y.value, 0f)
    }

    private fun springBack() {
        scope.launch { y.animateTo(0f, PaperMotion.sheetIn()) }
    }

    fun requestClose(exit: SheetExit, speed: Float = 0f) {
        if (isClosing || !entry.attached) return
        if (!entry.canDismiss()) {
            feel(HapticFeedbackType.Reject)
            springBack()
            entry.onHeld(exit)
            return
        }
        isClosing = true
        entry.leavesDown = exit == SheetExit.Swipe
        entry.speed = speed
        entry.onDismiss()
        scope.launch {
            delay(64)
            if (entry.attached) {
                isClosing = false
                springBack()
            }
        }
    }

    private fun release(velocityY: Float) {
        isDragging = false
        val r = raw
        raw = 0f
        willClose = false
        val flick = velocityY / 1000f / dp > FLICK_DP_PER_MS
        if (r > 0f && (flick || r > height * CLOSE_SHARE)) {
            requestClose(SheetExit.Swipe, max(velocityY, 0f))
        } else {
            springBack()
        }
    }

    val scrimAlpha get() = (if (isReduced) fade.value else progress()) * (1f - gone.value)
    val panelAlpha get() = if (!isShown) 0f else if (isReduced) fade.value else (1f - gone.value) * (1f - rise.value)

    fun drag(by: Float) {
        if (isClosing) return
        if (!isDragging) beginDrag()
        applyRaw(raw + by)
    }

    fun dragEnded(velocityY: Float) {
        if (isDragging) release(velocityY)
    }

    suspend fun followBack(collect: suspend (suspend (BackEventCompat) -> Unit) -> Unit) {
        val growth = entry.growth
        val end = entry.panel.place?.takeIf { it.isAttached }?.let { entry.panel.home?.boundsIn(it) }
        val canFollow = !isReduced && isShown && entry.canDismiss()
        try {
            collect {
                if (!canFollow) return@collect
                val pulled = BACK_PULL * BackPull.transform(it.progress)
                if (end == null) {
                    y.snapTo(height * pulled)
                } else {
                    growth.from = end
                    growth.share.snapTo(1f - pulled)
                }
            }
            requestClose(SheetExit.Back)
        } catch (e: CancellationException) {
            scope.launch {
                if (y.value != 0f) y.animateTo(0f, PaperMotion.move())
                if (growth.share.value < 1f) growth.finish(PaperMotion.move())
            }
            throw e
        }
    }

    suspend fun showAnyway() {
        delay(450)
        if (!isShown && entry.attached) {
            y.snapTo(0f)
            fade.snapTo(1f)
            entry.growth.isShown = true
            isShown = true
        }
    }

    suspend fun open() {
        val growth = entry.growth
        if (height == 0) return
        if (isReduced) {
            if (!isShown) {
                fade.snapTo(0f)
                growth.isShown = true
                isShown = true
            }
            if (fade.value < 1f && !isClosing) fadeAnyway { fade.animateTo(1f, tween(150)) }
            return
        }
        if (!isShown) appear()
        if (growth.share.value < 1f) growth.finish(PaperMotion.sheetIn())
        if (rise.value > 0f) rise.animateTo(0f, tween(RISE_MS))
        if (y.value != 0f && !isDragging && !isClosing) y.animateTo(0f, PaperMotion.sheetIn())
    }

    private suspend fun appear() {
        val growth = entry.growth
        val source = entry.tap?.let { sheets.sourceOf(it) }
        val from = entry.panel.place?.let { source?.boundsIn(it) }
        entry.panel.home = source
        if (from != null) {
            if (sheets.takesOver(entry.tap)) growth.isSolid = true else source?.panel = growth
            growth.share.snapTo(0f)
            isShown = true
            growth.open(from, PaperMotion.sheetIn())
        } else if (entry.isForTyping) {
            growth.isShown = true
            isShown = true
        } else {
            y.snapTo(height.toFloat())
            growth.isShown = true
            isShown = true
        }
    }

    suspend fun leave() {
        val growth = entry.growth
        val heir = entry.panel.heir?.takeIf { !it.isShown }
        val end = entry.panel.place?.takeIf { it.isAttached }?.let { entry.panel.home?.boundsIn(it) }
        when {
            heir != null -> withTimeoutOrNull(300) { snapshotFlow { heir.isShown }.first { it } }
            !isShown -> Unit
            isReduced -> fadeAnyway { fade.animateTo(0f, tween(150)) }
            entry.fadesOut -> gone.animateTo(1f, tween(90))
            end != null && !entry.leavesDown -> growth.fold(end, PaperMotion.sheetOut())
            else -> y.animateTo(height + 1f, PaperMotion.sheetOut(), initialVelocity = entry.speed)
        }
        letGoOfHome()
        sheets.entries.remove(entry)
        sheets.uncover()
    }

    fun letGoOfHome() {
        entry.panel.home?.let { if (it.panel === entry.growth) it.panel = null }
    }

    val scrolling = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (isClosing || !isDragging) return Offset.Zero
            val dy = available.y
            val r = raw
            if ((dy < 0f && r > 0f) || (dy > 0f && r < 0f)) {
                val used = if (dy < 0f) max(dy, -r) else min(dy, -r)
                applyRaw(r + used)
                return Offset(0f, used)
            }
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (isClosing || source != NestedScrollSource.UserInput) return Offset.Zero
            val dy = available.y
            if (dy == 0f) return Offset.Zero
            if (!isDragging) beginDrag()
            applyRaw(raw + dy)
            return Offset(0f, dy)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (!isDragging) return Velocity.Zero
            if (raw == 0f) {
                isDragging = false
                return Velocity.Zero
            }
            release(available.y)
            return available
        }
    }
}
