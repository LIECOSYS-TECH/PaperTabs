// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.AppSettings

enum class BoardOption(val key: String, val title: Int, val about: Int, val isOnAtFirst: Boolean = false) {
    Speed("speed", R.string.board_speed, R.string.board_speed_about),
    Steady("steady", R.string.board_steady, R.string.board_steady_about),
    Snap("snap", R.string.board_snap, R.string.board_snap_about, isOnAtFirst = true),
    TapUndo("tap_undo", R.string.board_tap_undo, R.string.board_tap_undo_about, isOnAtFirst = true),
    Guides("guides", R.string.board_guides, R.string.board_guides_about, isOnAtFirst = true),
    Pressure("pressure", R.string.board_pressure, R.string.board_pressure_about, isOnAtFirst = true),
    FingersMove("fingers_move", R.string.board_fingers_move, R.string.board_fingers_move_about);

    val isOn get() = key in AppSettings.boardOptions.value

    companion object {
        val New = setOf(TapUndo.key, Guides.key, Pressure.key)
        const val WHOLE_LINES = "whole_lines"
        val AtFirst: Set<String> = entries.filter { it.isOnAtFirst }.mapTo(HashSet()) { it.key }

        fun known(keys: Collection<String>): Set<String> = entries.mapNotNullTo(HashSet()) { option -> option.key.takeIf { it in keys } }
    }
}
