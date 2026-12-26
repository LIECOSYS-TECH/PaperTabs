// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.pictures

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
internal fun PictureChoice(onDismiss: () -> Unit, onChoose: (Boolean) -> Unit) {
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.include_pictures_question)) },
        text = { Text(stringResource(R.string.include_pictures_about)) },
        dismissButton = { PaperButton(onClick = { onChoose(false) }) { Text(stringResource(R.string.text_only)) } },
        confirmButton = { PaperButton(primary = true, onClick = { onChoose(true) }) { Text(stringResource(R.string.with_pictures)) } }
    )
}
