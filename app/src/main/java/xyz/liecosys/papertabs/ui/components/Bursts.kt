// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

internal const val BURST_MS = 800L

internal class OnceInABurst(private val clock: () -> Long = SystemClock::elapsedRealtime) {
    private var last: Long? = null

    operator fun invoke(work: () -> Unit) {
        val now = clock()
        if (last?.let { now - it in 0 until BURST_MS } == true) return
        last = now
        work()
    }

    fun again() {
        last = null
    }
}

internal val leaveAppOnce = OnceInABurst()

internal fun Modifier.deafWhen(isDeaf: () -> Boolean): Modifier = pointerInput(isDeaf) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (isDeaf()) event.changes.forEach { it.consume() }
        }
    }
}

private const val SAME_BURST_MS = 350L

internal object UnderTheFinger {
    var changes = 0
        private set

    fun changed() {
        changes++
    }
}

@Composable
internal fun NewUnderTheFinger(state: Any?) {
    val seen = remember { arrayOf(state) }
    SideEffect {
        if (seen[0] != state) {
            seen[0] = state
            UnderTheFinger.changed()
        }
    }
}

internal fun Modifier.oneTapPerChange(): Modifier = pointerInput(Unit) {
    var place = Offset.Unspecified
    var last = 0L
    var began = 0L
    var changes = 0
    var isDeaf = false
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val down = event.changes.singleOrNull { it.changedToDownIgnoreConsumed() }
            if (down != null && event.changes.size == 1) {
                val goesOn = place.isSpecified && down.uptimeMillis - last < SAME_BURST_MS &&
                    (down.position - place).getDistance() < 48.dp.toPx()
                if (!goesOn) changes = UnderTheFinger.changes
                isDeaf = goesOn && changes != UnderTheFinger.changes
                place = down.position
                began = down.uptimeMillis
            }
            if (isDeaf) event.changes.forEach { it.consume() }
            last = event.changes.maxOf { it.uptimeMillis }
            if (last - began >= viewConfiguration.longPressTimeoutMillis) place = Offset.Unspecified
        }
    }
}
