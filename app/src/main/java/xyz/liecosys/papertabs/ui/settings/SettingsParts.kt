// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PaperSwitchRow
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

private val RowSpace = PaperTokens.Space3

@Composable
internal fun BulletText(text: String, style: TextStyle) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val indent = remember(style, measurer, density) {
        with(density) { (measurer.measure("• A", style).size.width - measurer.measure("A", style).size.width).toSp() }
    }
    Text(text, style = style.copy(textIndent = TextIndent(restLine = indent)))
}

@Composable
internal fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(PaperTokens.CornerMedium)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(color = PaperPalette.PrimaryInk),
            modifier = Modifier.padding(start = 16.dp, top = 8.dp).semantics { heading() }
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(PaperPalette.CanvasWell)
                .paperBorder(1.dp, PaperPalette.CardBorder, shape)
                .padding(horizontal = PaperTokens.Space4, vertical = PaperTokens.Space1),
            content = content
        )
    }
}

@Composable
internal fun Hairline() = Box(Modifier.fillMaxWidth().height(1.dp).background(PaperPalette.CardBorder))

@Composable
internal fun SettingBlock(content: @Composable ColumnScope.() -> Unit) = Column(
    modifier = Modifier.fillMaxWidth().padding(vertical = RowSpace),
    verticalArrangement = Arrangement.spacedBy(PaperTokens.Space2),
    content = content
)

@Composable
internal fun SettingSwitch(title: String, about: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) =
    PaperSwitchRow(title = title, checked = checked, about = about, space = RowSpace, onCheckedChange = onCheckedChange)

@Composable
internal fun SettingLabel(title: String, about: String? = null) {
    Column {
        Text(title, style = MaterialTheme.typography.titleSmall.copy(color = PaperPalette.PrimaryInk))
        if (about != null) Text(about, style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe))
    }
}

@Composable
internal fun SettingsRow(
    title: String,
    about: String,
    icon: MorphIconData,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = PaperPalette.MutedOliveTaupe,
    ink: Color = PaperPalette.PrimaryInk,
    note: String? = null,
    noteInk: Color = PaperPalette.MutedOliveTaupe
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .paperPress(onClick = onClick)
            .heightIn(min = PaperTokens.Touch)
            .padding(vertical = RowSpace),
        horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space3),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(color = ink))
            Text(about, style = MaterialTheme.typography.bodySmall.copy(color = PaperPalette.MutedOliveTaupe))
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall.copy(color = noteInk))
        }
        MorphIcon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(PaperTokens.IconMedium))
    }
}
