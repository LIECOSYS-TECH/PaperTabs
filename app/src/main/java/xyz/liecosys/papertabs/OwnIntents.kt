// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs

import android.content.Context
import android.content.Intent
import androidx.core.content.edit
import java.security.MessageDigest
import java.security.SecureRandom
import xyz.liecosys.papertabs.data.AppStorage

object OwnIntents {
    private const val EXTRA_TOKEN = "extra_token"
    private const val KEY_TOKEN = "intent_token"
    private const val TOKEN_BYTES = 32

    fun mark(context: Context, intent: Intent): Intent = intent.putExtra(EXTRA_TOKEN, token(context))

    fun isOurs(context: Context, intent: Intent): Boolean {
        val given = runCatching { intent.getStringExtra(EXTRA_TOKEN) }.getOrNull() ?: return false
        return MessageDigest.isEqual(given.toByteArray(), token(context).toByteArray())
    }

    @Synchronized
    private fun token(context: Context): String {
        val prefs = context.getSharedPreferences(AppStorage.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getString(KEY_TOKEN, null)?.let { return it }
        val made = ByteArray(TOKEN_BYTES).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        prefs.edit(commit = true) { putString(KEY_TOKEN, made) }
        return made
    }
}
