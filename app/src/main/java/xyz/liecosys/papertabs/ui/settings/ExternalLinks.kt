// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.pm.PackageInfoCompat
import java.security.MessageDigest
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.leaveAppOnce

object ExternalLinks {
    const val SITE_URL = "https://papertabs.liecosys.xyz"
    const val RELEASES_URL = "$SITE_URL/releases/"
    const val LIECOSYS_URL = "https://liecosys.xyz"
    const val GITHUB_URL = "https://github.com/LIECOSYS-TECH"
    const val REPO_URL = "https://github.com/LIECOSYS-TECH/PaperTabs"
    const val SUPPORT_ADDRESS = "support@liecosys.xyz"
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

    fun problemMail(context: Context): Intent {
        val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        val body = listOf(
            "Version: ${info?.versionName.orEmpty()}",
            "Android version: ${Build.VERSION.RELEASE}",
            "Phone model: ${Build.MANUFACTURER} ${Build.MODEL}",
            "What happened:",
            "What you expected:",
            ""
        ).joinToString("\n")
        val query = "subject=${Uri.encode("PaperTabs help")}&body=${Uri.encode(body)}"
        return Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_ADDRESS?$query"))
    }

    fun reportProblem(context: Context) = leaveAppOnce {
        val intent = problemMail(context)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            copy(context, context.getString(R.string.app_name), SUPPORT_ADDRESS)
            Toast.makeText(context, context.getString(R.string.no_mail_app), Toast.LENGTH_LONG).show()
        }
    }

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
