// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.ui.components.LocalNewLook
import xyz.liecosys.papertabs.ui.components.NewLook
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperChips
import xyz.liecosys.papertabs.ui.theme.PaperFontStyle

private fun NewLook?.pick(to: Any, now: Any, apply: () -> Unit) {
    if (to == now && this?.isBusy != true) return
    if (this == null) apply() else change(to, true, apply)
}

@Composable
internal fun ThemeChips() {
    val context = LocalContext.current
    val look = LocalNewLook.current
    val current by AppSettings.themeMode.collectAsStateWithLifecycle()
    PaperChips {
        ThemeMode.entries.forEach { mode ->
            PaperChip(stringResource(mode.label), mode == current, { look.pick(mode, current) { AppSettings.setThemeMode(context, mode) } })
        }
    }
}

@Composable
internal fun FontChips() {
    val context = LocalContext.current
    val look = LocalNewLook.current
    val current by AppSettings.currentStyle.collectAsStateWithLifecycle()
    PaperChips {
        PaperFontStyle.entries.forEach { style ->
            PaperChip(
                label = stringResource(style.label),
                isSelected = style == current,
                font = style,
                onClick = { look.pick(style, current) { AppSettings.setStyle(context, style) } }
            )
        }
    }
}
