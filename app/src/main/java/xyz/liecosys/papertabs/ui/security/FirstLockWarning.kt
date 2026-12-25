// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import android.content.Context
import xyz.liecosys.papertabs.ui.components.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.theme.PaperPalette

object FirstLockWarning {
    private const val KEY_SHOWN = "lock_warning_shown"

    private fun prefs(context: Context) =
        context.getSharedPreferences(AppStorage.PREFS_NAME, Context.MODE_PRIVATE)

    fun isNeeded(context: Context): Boolean = !prefs(context).getBoolean(KEY_SHOWN, false)

    private fun markShown(context: Context) {
        prefs(context).edit().putBoolean(KEY_SHOWN, true).apply()
    }

    @Composable
    fun Sheet(onBackUp: () -> Unit, onLock: () -> Unit, onDismiss: () -> Unit) {
        val context = LocalContext.current
        PaperAlertDialog(
            onDismissRequest = onDismiss,
            containerColor = PaperPalette.BoardCanvas,
            title = { Text(stringResource(R.string.lock_warning_title)) },
            text = { Text(stringResource(R.string.lock_warning_body)) },
            dismissButton = {
                PaperButton(
                    onClick = {
                        markShown(context)
                        onBackUp()
                    }
                ) { Text(stringResource(R.string.back_up_now)) }
            },
            confirmButton = {
                PaperButton(
                    primary = true,
                    onClick = {
                        markShown(context)
                        onLock()
                    }
                ) { Text(stringResource(R.string.lock_note)) }
            }
        )
    }
}
