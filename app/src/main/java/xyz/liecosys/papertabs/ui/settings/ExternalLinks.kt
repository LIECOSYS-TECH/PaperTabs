// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.settings

import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import android.content.pm.PackageManager
import androidx.core.content.pm.PackageInfoCompat
import xyz.liecosys.papertabs.R
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.security.MessageDigest

object ExternalLinks {
    const val SITE_URL = "https://papertabs.liecosys.xyz"
    const val RELEASES_URL = "$SITE_URL/releases/"
    const val LIECOSYS_URL = "https://liecosys.xyz"
    const val GITHUB_URL = "https://github.com/LIECOSYS-TECH"
    const val REPO_URL = "https://github.com/LIECOSYS-TECH/PaperTabs"
    const val PROBLEM_URL = "$REPO_URL/issues"
    const val TERMS_URL = "$SITE_URL/legal/#terms"
    const val PRIVACY_URL = "$SITE_URL/legal/#privacy"
    const val AUP_URL = "$SITE_URL/legal/#aup"

    fun versionName(context: Context): String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty()

    fun releasesUrl(context: Context): String {
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        val name = info?.versionName.orEmpty()
        val code = info?.let { PackageInfoCompat.getLongVersionCode(it) } ?: 0L
        return "$RELEASES_URL?v=${Uri.encode(name)}&vc=$code"
    }

    fun open(context: Context, url: String) = leaveAppOnce { openNow(context, url) }

    private fun openNow(context: Context, url: String) {
        if (!url.startsWith("https://")) {
            Toast.makeText(context, context.getString(R.string.link_missing), Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            copy(context, context.getString(R.string.app_name), url)
            Toast.makeText(context, context.getString(R.string.no_browser), Toast.LENGTH_LONG).show()
        }
    }

    fun copy(context: Context, label: String, text: String) {
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    fun signingCertSha256(context: Context): String? = runCatching {
        context.packageManager
            .getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
            .signingInfo?.apkContentsSigners?.firstOrNull()
            ?.let { sig ->
                MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
                    .joinToString("") { "%02x".format(it) }
            }
    }.getOrNull()
}
