// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

@Composable
fun PaperSwitchRow(
    title: String,
    checked: Boolean,
    modifier: Modifier = Modifier,
    about: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    val view = LocalView.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = PaperTokens.Touch)
            .toggleable(value = checked, role = Role.Switch) {
                onCheckedChange(it)
                if (FontStyleStore.hapticsEnabled.value) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            },
        horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space3),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = PaperTokens.TextList, fontWeight = FontWeight.Medium, color = PaperPalette.PrimaryInk)
            if (about != null) Text(about, fontSize = PaperTokens.TextSmall, color = PaperPalette.MutedOliveTaupe)
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = PaperPalette.BoardCanvas,
                checkedTrackColor = PaperPalette.ChecklistActiveTint,
                uncheckedThumbColor = PaperPalette.MutedOliveTaupe,
                uncheckedTrackColor = Color.Transparent,
                uncheckedBorderColor = PaperPalette.MutedOliveTaupe
            )
        )
    }
}
