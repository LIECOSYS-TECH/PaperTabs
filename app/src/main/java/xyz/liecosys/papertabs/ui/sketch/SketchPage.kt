// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.content.Context
import androidx.activity.BackEventCompat
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.Bounds
import xyz.liecosys.papertabs.data.sketch.Opening
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.ui.components.Feel
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.theme.PaperMotion

private const val STEP_WAIT_MS = 300L
private const val LEAST_SEEN = 0.1
private const val SHRINKS_BY = 0.3f

internal class SketchExits(
    val onSave: ((Boolean) -> Unit) -> Unit,
    val onDiscard: () -> Unit,
    val onDelete: () -> Unit,
    val onShare: (StoredSketch, Bounds?, Boolean) -> Unit,
    val onClosed: () -> Unit
)

@Stable
internal class SketchPage(
    val session: SketchSession,
    private val context: Context,
    private val scope: CoroutineScope,
    private val feel: Feel,
    private val density: Float,
    exits: State<SketchExits>
) {
    private val exits by exits
    private val resources get() = context.resources
    private var stepping: Job? = null
    val progress = Animatable(0f)
    var isClosing by mutableStateOf(false)
        private set
    var isAsking by mutableStateOf(false)
    var showsSpots by mutableStateOf(false)
    var showsMore by mutableStateOf(false)

    val canShrink
        get() = session.dropper == null && session.typing == null && session.chosen.isEmpty() && session.pours.isEmpty() &&
            !session.isChanged && !isClosing

    fun close() {
        if (!isClosing) {
            isClosing = true
            scope.launch {
                progress.animateTo(0f, PaperMotion.back())
                exits.onClosed()
            }
        }
    }

    fun save() {
        session.finishTyping()
        session.pours = emptyList()
        when {
            session.isSaving || isClosing -> Unit
            !session.isChanged -> {
                exits.onDiscard()
                close()
            }
            else -> exits.onSave { worked ->
                if (worked) close() else {
                    feel(HapticFeedbackType.Reject)
                    PaperSonarController.show(resources.getString(R.string.board_save_failed), tone = SonarTone.DESTRUCTIVE)
                }
            }
        }
    }

    fun leave() {
        when {
            session.dropper != null -> session.dropper = null
            session.typing != null -> session.finishTyping()
            session.chosen.isNotEmpty() -> session.letGo()
            session.pours.isNotEmpty() -> session.pours = emptyList()
            session.isChanged -> isAsking = true
            else -> save()
        }
    }

    fun discard() {
        isAsking = false
        exits.onDiscard()
        close()
    }

    fun saveAndClose() {
        isAsking = false
        save()
    }

    fun delete() {
        exits.onDelete()
        close()
    }

    fun shareAll() {
        session.finishTyping()
        exits.onShare(session.shared, session.view?.shown(session.width, session.height), false)
    }

    fun sharePicked() =
        exits.onShare(StoredSketch(session.sketch.with(items = session.picked, spots = emptyList()), false, null), null, true)

    fun say(message: Int) = PaperSonarController.show(resources.getString(message), key = "board")

    fun sayFull() = PaperSonarController.show(resources.getString(R.string.board_full))

    fun step(isRedo: Boolean) {
        val act = { if (isRedo) session.redo() else session.undo() }
        val waiting = stepping
        if (waiting?.isActive == true) {
            waiting.cancel()
            stepping = null
            session.waitingStep?.invoke()
            session.waitingStep = null
            return act()
        }
        val place = session.placeOf(isRedo)
        val now = session.view
        val shown = now?.shown(session.width, session.height)
        if (place == null || now == null || shown == null || shareSeen(place, shown) >= LEAST_SEEN) return act()
        session.waitingStep = act
        stepping = scope.launch {
            session.flyNear(place, density)
            delay(STEP_WAIT_MS)
            session.waitingStep = null
            act()
        }
    }

    fun foundOpen(opening: Opening?, pour: Pour) {
        val isSeen = opening == null || session.view?.shown(session.width, session.height)?.holds(opening.x, opening.y) == true
        PaperSonarController.show(
            resources.getString(if (opening == null) R.string.bucket_nothing else R.string.bucket_open),
            actionLabel = resources.getString(if (isSeen) R.string.bucket_board else R.string.bucket_show),
            onAction = {
                if (isSeen) session.useBoard(pour.color, pour.x to pour.y) else if (opening != null) {
                    session.flyTo(opening.x, opening.y)
                    session.opening = Opening(opening.x, opening.y, opening.wide)
                }
            },
            key = "bucket"
        )
    }

    suspend fun followBack(collect: suspend (suspend (BackEventCompat) -> Unit) -> Unit) {
        try {
            collect { progress.snapTo(1f - it.progress * SHRINKS_BY) }
            leave()
        } catch (problem: CancellationException) {
            scope.launch { progress.animateTo(1f, PaperMotion.open()) }
            throw problem
        }
    }

    fun foundStylus() {
        AppSettings.boardOptions.set(context, AppSettings.boardOptions.value + BoardOption.FingersMove.key)
        PaperSonarController.show(
            resources.getString(R.string.stylus_found), actionLabel = resources.getString(R.string.switch_off),
            onAction = {
                AppSettings.boardOptions.set(context, AppSettings.boardOptions.value - BoardOption.FingersMove.key)
            }, key = "board"
        )
    }
}

@Composable
internal fun rememberSketchPage(session: SketchSession, exits: SketchExits): SketchPage {
    val context = LocalContext.current
    val feel = rememberFeel()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val currentExits = rememberUpdatedState(exits)
    return remember(session, context) { SketchPage(session, context, scope, feel, density, currentExits) }
}

private fun shareSeen(place: Bounds, shown: Bounds): Double {
    val wide = (minOf(place.right, shown.right) - maxOf(place.left, shown.left)).coerceAtLeast(0.0)
    val tall = (minOf(place.bottom, shown.bottom) - maxOf(place.top, shown.top)).coerceAtLeast(0.0)
    if (!place.touches(shown)) return 0.0
    fun share(seen: Double, whole: Double) = if (whole <= 0.0) 1.0 else seen / whole
    return share(wide, place.width) * share(tall, place.height)
}
