// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.quickcapture

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.window.SplashScreen
import xyz.liecosys.papertabs.R

private const val WRITE_ACTION = "xyz.liecosys.papertabs.WRITE"
private const val START_SCREEN_KEY = "android.activity.splashScreenTheme"

internal fun writeNoteIntent(context: Context): Intent = Intent(context, QuickCaptureActivity::class.java)
    .setAction(WRITE_ACTION)
    .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)

internal fun withoutStartScreen(context: Context): Bundle = ActivityOptions.makeBasic()
    .setSplashScreenStyle(SplashScreen.SPLASH_SCREEN_STYLE_SOLID_COLOR)
    .toBundle()
    .apply { putString(START_SCREEN_KEY, context.resources.getResourceName(R.style.Theme_PaperTabs_TranslucentOverlay)) }

internal fun writeNotePending(context: Context, code: Int): PendingIntent = PendingIntent.getActivity(
    context,
    code,
    writeNoteIntent(context),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    withoutStartScreen(context)
)
