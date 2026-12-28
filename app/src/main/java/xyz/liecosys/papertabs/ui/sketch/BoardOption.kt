// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

enum class BoardOption(val key: String, val title: Int, val about: Int, val isOnAtFirst: Boolean = false) {
    Speed("speed", R.string.board_speed, R.string.board_speed_about),
    Steady("steady", R.string.board_steady, R.string.board_steady_about),
    Snap("snap", R.string.board_snap, R.string.board_snap_about, isOnAtFirst = true),
    WholeLines("whole_lines", R.string.board_whole_lines, R.string.board_whole_lines_about),
    TapUndo("tap_undo", R.string.board_tap_undo, R.string.board_tap_undo_about);

    val isOn get() = key in FontStyleStore.boardOptions.value

    companion object {
        val AtFirst: Set<String> = entries.filter { it.isOnAtFirst }.mapTo(HashSet()) { it.key }

        fun known(keys: Collection<String>): Set<String> = entries.mapNotNullTo(HashSet()) { option -> option.key.takeIf { it in keys } }
    }
}
