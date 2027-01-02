// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

@Composable
internal fun AboutDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val versionLabel = remember { ExternalLinks.versionName(context) }
    var showCredits by rememberSaveable { mutableStateOf(false) }
    val signingCert = remember { ExternalLinks.signingCertSha256(context) }
    PaperAlertDialog(
        titleContentColor = PaperPalette.PrimaryInk,
        textContentColor = PaperPalette.PrimaryInk,
        onDismissRequest = { onDismiss() },
        containerColor = PaperPalette.BoardCanvas,
        title = {
            Column {
                Text(text = "PaperTabs by LIECOSYS", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = stringResource(R.string.version_label, versionLabel),
                    style = MaterialTheme.typography.bodySmall,
                    color = PaperPalette.MutedOliveTaupe
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(PaperTokens.Space4)) {
                Text(
                    text = stringResource(R.string.about_offline),
                    style = MaterialTheme.typography.bodySmall,
                    color = PaperPalette.PrimaryInk
                )
                signingCert?.let { cert ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .paperPress {
                                ExternalLinks.copy(context, "PaperTabs signing key", cert)
                                Toast.makeText(context, resources.getString(R.string.signing_key_copied), Toast.LENGTH_SHORT).show()
                            }
                            .clip(RoundedCornerShape(PaperTokens.CornerSmall)),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(stringResource(R.string.signing_key), style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = remember(cert) { inFours(cert) },
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                        )
                        Text(stringResource(R.string.signing_key_about), style = MaterialTheme.typography.labelSmall)
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LinkButton(stringResource(R.string.website), ExternalLinks.SITE_URL)
                    LinkButton("LIECOSYS", ExternalLinks.LIECOSYS_URL)
                    LinkButton("GitHub", ExternalLinks.GITHUB_URL)
                    LinkButton(stringResource(R.string.source_code), ExternalLinks.REPO_URL)
                    LinkButton(stringResource(R.string.terms), ExternalLinks.TERMS_URL)
                    LinkButton(stringResource(R.string.privacy), ExternalLinks.PRIVACY_URL)
                    LinkButton(stringResource(R.string.acceptable_use), ExternalLinks.AUP_URL)
                }
                Column(verticalArrangement = Arrangement.spacedBy(PaperTokens.Space1)) {
                    Text(stringResource(R.string.licenses_heading), style = MaterialTheme.typography.labelSmall)
                    BulletText(stringResource(R.string.licenses_list), MaterialTheme.typography.labelSmall)
                }
                PaperButton(onClick = { showCredits = true }) {
                    Text(stringResource(R.string.license_texts))
                }
            }
        },
        confirmButton = {
            PaperButton(primary = true, onClick = { onDismiss() }) {
                Text(stringResource(R.string.close))
            }
        }
    )
    if (showCredits) CreditsSheet(onClose = { showCredits = false })
}

@Composable
private fun LinkButton(text: String, url: String) {
    val context = LocalContext.current
    PaperButton(onClick = { ExternalLinks.open(context, url) }) { Text(text) }
}

internal fun inFours(key: String): String = key.chunked(4).joinToString(" ")
