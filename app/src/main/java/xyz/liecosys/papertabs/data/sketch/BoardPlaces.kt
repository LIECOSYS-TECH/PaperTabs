// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import android.content.Context
import androidx.core.content.edit

object BoardPlaces {
    private const val NAME = "papertabs_board_places"

    private fun prefs(context: Context) = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun of(context: Context, blob: String): SketchView? = runCatching {
        val (x, y, scale) = prefs(context).getString(blob, null)?.split(' ')?.map { it.toDouble() } ?: return null
        SketchView(x, y, scale).takeIf { x.isFinite() && y.isFinite() && scale in SketchView.FARTHEST..SketchView.CLOSEST }
    }.getOrNull()

    fun keep(context: Context, blob: String, view: SketchView) = prefs(context).edit {
        putString(blob, "${view.x} ${view.y} ${view.scale}")
    }

    fun forget(context: Context, gone: (String) -> Boolean) {
        val prefs = prefs(context)
        val old = prefs.all.keys.filter(gone)
        if (old.isNotEmpty()) prefs.edit { old.forEach(::remove) }
    }
}
