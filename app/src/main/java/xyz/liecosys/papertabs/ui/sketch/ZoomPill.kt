// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.sketch

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.math.MathContext
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBarSurface
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal fun zoomText(zoom: Double, locale: Locale = Locale.getDefault()): String {
    val format = NumberFormat.getNumberInstance(locale).apply { maximumFractionDigits = 6 }
    fun short(value: Double, digits: Int) = format.format(value.toBigDecimal().round(MathContext(digits, RoundingMode.HALF_UP)))
    val percent = zoom * 100
    return when {
        zoom >= 9.995 -> short(zoom, if (zoom < 99.95) 2 else 3) + "\u00D7"
        percent >= 9.95 -> format.format(Math.round(percent)) + "%"
        else -> short(percent, 2) + "%"
    }
}

@Composable
internal fun ZoomPill(session: SketchSession, modifier: Modifier = Modifier) {
    val density = LocalDensity.current.density
    val text by remember(session, density) { derivedStateOf { zoomText((session.view?.scale ?: density.toDouble()) / density) } }
    val label = stringResource(R.string.zoom_now, text)
    Box(
        modifier
            .semantics { contentDescription = label }
            .paperPress(onClickLabel = stringResource(R.string.zoom_normal)) { session.showNormal(density) }
            .paperBarSurface(RoundedCornerShape(50))
            .height(40.dp)
            .widthIn(min = 64.dp)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = PaperPalette.PrimaryInk,
            modifier = Modifier.clearAndSetSemantics { }
        )
    }
}
