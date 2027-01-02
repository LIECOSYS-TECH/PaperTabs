// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal class CreditsPart(val text: String, val isHeading: Boolean)

private val LineMark = Regex("^(#+|-) +")
private val Bold = Regex("[*][*]|`")

internal fun creditsOf(markdown: String): List<CreditsPart> = markdown.split(Regex("\n\\s*\n"))
    .map(String::trim)
    .filter { it.isNotEmpty() && it != "---" && !it.startsWith("# ") }
    .map { block ->
        val rows = block.lines().map { row ->
            val isPoint = row.startsWith("- ")
            (if (isPoint) "• " else "") + row.replace(LineMark, "").replace(Bold, "").trim()
        }
        CreditsPart(rows.joinToString("\n"), isHeading = block.startsWith("#"))
    }

private fun readCredits(context: Context) = creditsOf(context.assets.open("CREDITS.md").use { it.readBytes().decodeToString() })

@Composable
internal fun CreditsSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    val parts = remember { readCredits(context) }
    PaperAlertDialog(
        onDismissRequest = onClose,
        containerColor = PaperPalette.BoardCanvas,
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        title = { Text(stringResource(R.string.license_texts), style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                parts.forEach { part ->
                    if (part.isHeading) {
                        Text(part.text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
                    } else {
                        Text(part.text, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            PaperButton(primary = true, onClick = onClose) { Text(stringResource(R.string.close)) }
        }
    )
}
