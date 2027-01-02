// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.components.BURN_CARD_MS
import xyz.liecosys.papertabs.ui.components.BURN_CLOSES_AT
import xyz.liecosys.papertabs.ui.components.BURN_FADE_MS
import xyz.liecosys.papertabs.ui.components.PaperFire
import xyz.liecosys.papertabs.ui.components.deafWhen
import xyz.liecosys.papertabs.ui.components.fadeAnyway
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperMotion

private const val EARLY_MS = 1_500L
private val AroundCard = 12.dp

internal class BurningNote(
    val item: NoteWithLines,
    val at: Long,
    val section: String,
    val folder: FolderEntity?,
    val place: Int,
    val index: Int
) {
    val id get() = item.note.id
}

internal class BoardBurns {
    private var due = emptyList<BurningNote>()
    private var burning by mutableStateOf(emptyList<BurningNote>())
    var version by mutableIntStateOf(0)
        private set
    val count get() = burning.size

    private fun change(to: List<BurningNote>) {
        burning = to
        version++
    }

    fun of(id: Long): BurningNote? = burning.firstOrNull { it.id == id }

    fun follow(
        sections: List<BoardSection>,
        now: Long = System.currentTimeMillis(),
        isBurned: (Long) -> Boolean = { false },
        isInView: (Long) -> Boolean = { true }
    ): List<BoardSection> {
        val there = sections.flatMapTo(HashSet()) { section -> section.notes.map { it.note.id } }
        val caught = due.filter { it.id !in there && of(it.id) == null && (it.at <= now + EARLY_MS || isBurned(it.id)) && isInView(it.id) }
        if (caught.isNotEmpty()) change(burning + caught)
        due = sections.flatMapIndexed { place, section ->
            section.notes.mapIndexedNotNull { index, item ->
                item.note.destructAt?.let { BurningNote(item, it, section.key, section.folder, place, index) }
            }
        }
        val left = burning.filter { it.id !in there }
        if (left.isEmpty()) return sections
        val all = left.fold(sections, ::with)
        return if (all.size < 2) all else all.map { BoardSection(it.key, it.folder, it.notes, hasLabel = true, it.folderName) }
    }

    private fun with(sections: List<BoardSection>, note: BurningNote): List<BoardSection> {
        if (sections.none { it.key == note.section }) {
            return sections.toMutableList().apply {
                add(note.place.coerceAtMost(size), BoardSection(note.section, note.folder, listOf(note.item), hasLabel = false))
            }
        }
        return sections.map { section ->
            if (section.key != note.section) return@map section
            val notes = section.notes.toMutableList().apply { add(note.index.coerceAtMost(size), note.item) }
            BoardSection(section.key, section.folder, notes, section.hasLabel, section.folderName)
        }
    }

    fun end(note: BurningNote) {
        change(burning - note)
    }

    fun clear() {
        change(emptyList())
        due = emptyList()
    }
}

@Composable
internal fun rememberBoardBurns(): BoardBurns {
    val burns = remember { BoardBurns() }
    DisposableEffect(burns) {
        val forget = {
            burns.clear()
            false
        }
        AppLockSession.addNoteHolder(forget)
        onDispose {
            AppLockSession.removeNoteHolder(forget)
            burns.clear()
        }
    }
    return burns
}

@Composable
internal fun Modifier.burning(id: Long, burns: BoardBurns): Modifier {
    val note = burns.of(id) ?: return this
    val isReduced = rememberReducedMotion()
    val feel = rememberFeel()
    val clock = remember(note) { Animatable(0f) }
    val fire = remember(note) { PaperFire(5f + (id % 23) * 7.3f) }
    LaunchedEffect(note) {
        try {
            if (isReduced) {
                fadeAnyway { clock.animateTo(1f, tween(BURN_FADE_MS)) }
            } else {
                feel(HapticFeedbackType.LongPress)
                clock.animateTo(1f, tween(BURN_CARD_MS, easing = LinearEasing))
                feel(HapticFeedbackType.Confirm)
            }
        } finally {
            burns.end(note)
        }
    }
    val always = remember { { true } }
    return clearAndSetSemantics { }
        .deafWhen(always)
        .layout { measurable, constraints ->
            val around = AroundCard.roundToPx()
            val width = constraints.maxWidth
            val card = measurable.measure(Constraints(minWidth = width + 2 * around, maxWidth = width + 2 * around))
            val closing = ((clock.value - BURN_CLOSES_AT) / (1f - BURN_CLOSES_AT)).coerceIn(0f, 1f)
            val height = ((card.height - 2 * around) * (1f - PaperMotion.soft(closing))).roundToInt().coerceAtLeast(0)
            layout(width, height) { card.place(-around, -around) }
        }
        .graphicsLayer {
            val now = clock.value
            if (isReduced) {
                alpha = 1f - now
            } else {
                renderEffect = fire.at(now, size)
                alpha = fire.alpha(now, BURN_CARD_MS)
                translationY = -4.dp.toPx() * now
            }
        }
        .padding(AroundCard)
}
