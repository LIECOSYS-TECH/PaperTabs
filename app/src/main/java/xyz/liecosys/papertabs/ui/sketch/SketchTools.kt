// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.sketch.BLACK_INK
import xyz.liecosys.papertabs.data.sketch.Dash

internal enum class SketchTool { Pen, Highlighter, Bucket, Rubber, Pick, Type }

internal enum class RubWay { Part, Whole, Highlighter }

internal object SketchTools {
    const val THINNEST = 1f
    const val THICKEST = 40f
    const val SMALLEST_RUBBER = 4f
    const val LARGEST_RUBBER = 60f
    const val SMALLEST_TEXT = 10f
    const val LARGEST_TEXT = 90f
    private val FirstPens = listOf(2f, 3.5f, 8f, 16f)
    private val FirstMarkers = listOf(10f, 16f, 24f, 34f)
    private const val YELLOW = 0xFFFBBC04.toInt()
    private const val RED = 0xFFD93025.toInt()

    var color by mutableIntStateOf(BLACK_INK)
    var markerColor by mutableIntStateOf(YELLOW)
    var bucket by mutableIntStateOf(RED)
    var textColor by mutableIntStateOf(BLACK_INK)
    var pens by mutableStateOf(FirstPens)
    var penAt by mutableIntStateOf(1)
    var markers by mutableStateOf(FirstMarkers)
    var markerAt by mutableIntStateOf(1)
    var rubber by mutableFloatStateOf(14f)
    var text by mutableFloatStateOf(20f)
    var dash by mutableStateOf(Dash.Solid)
    var rubWay by mutableStateOf(RubWay.Part)
    var isBold by mutableStateOf(false)
    var last by mutableStateOf(SketchTool.Pen)
    var knowsStylus by mutableStateOf(false)

    var pen: Float
        get() = pens[penAt]
        set(value) {
            pens = pens.mapIndexed { i, size -> if (i == penAt) value else size }
        }

    var marker: Float
        get() = markers[markerAt]
        set(value) {
            markers = markers.mapIndexed { i, size -> if (i == markerAt) value else size }
        }

    fun written(): String = JSONObject()
        .put("color", color).put("marker", markerColor).put("bucket", bucket).put("textColor", textColor)
        .put("pens", JSONArray(pens.map(Float::toDouble))).put("penAt", penAt)
        .put("markers", JSONArray(markers.map(Float::toDouble))).put("markerAt", markerAt)
        .put("rubber", rubber.toDouble()).put("text", text.toDouble()).put("dash", dash.number).put("rubWay", rubWay.name)
        .put("bold", isBold).put("last", last.name).put("stylus", knowsStylus).toString()

    fun restore(context: Context) = read(AppSettings.boardTools(context))

    fun keep(context: Context) = AppSettings.keepBoardTools(context, written())

    internal fun read(written: String?) {
        val known = written?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject()
        fun size(name: String, least: Float, most: Float, first: Float) =
            known.optDouble(name, first.toDouble()).toFloat().takeIf { it.isFinite() }?.coerceIn(least, most) ?: first
        fun sizes(name: String, first: List<Float>) = known.optJSONArray(name)?.takeIf { it.length() == first.size }?.let { all ->
            List(all.length()) { i -> all.optDouble(i, first[i].toDouble()).toFloat().coerceIn(THINNEST, THICKEST) }
        } ?: first
        color = known.optInt("color", BLACK_INK)
        markerColor = known.optInt("marker", YELLOW)
        bucket = known.optInt("bucket", RED)
        textColor = known.optInt("textColor", BLACK_INK)
        pens = sizes("pens", FirstPens)
        penAt = known.optInt("penAt", 1).coerceIn(FirstPens.indices)
        markers = sizes("markers", FirstMarkers)
        markerAt = known.optInt("markerAt", 1).coerceIn(FirstMarkers.indices)
        rubber = size("rubber", SMALLEST_RUBBER, LARGEST_RUBBER, 14f)
        text = size("text", SMALLEST_TEXT, LARGEST_TEXT, 20f)
        dash = Dash.entries.firstOrNull { it.number == known.optInt("dash", 0) } ?: Dash.Solid
        rubWay = RubWay.entries.firstOrNull { it.name == known.optString("rubWay") } ?: RubWay.Part
        isBold = known.optBoolean("bold", false)
        last = if (known.optString("last") == SketchTool.Highlighter.name) SketchTool.Highlighter else SketchTool.Pen
        knowsStylus = known.optBoolean("stylus", false)
    }
}
