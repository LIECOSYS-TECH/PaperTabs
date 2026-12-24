// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.unit.ColorProvider
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

internal object WidgetLock {
    fun isLocked(context: Context): Boolean {
        FontStyleStore.init(context.applicationContext)
        return FontStyleStore.appLockEnabled.value
    }

    fun isLockedFor(context: Context, appWidgetId: Int): Boolean =
        isLocked(context) && !PaperNoteWidgetPrefs.isShownWithAppLock(context, appWidgetId)
}

@Composable
internal fun WidgetLockedPlaceholder(
    context: Context,
    inkColor: Color,
    mutedInk: Color,
    availableWidthDp: Float,
    modifier: GlanceModifier = GlanceModifier.fillMaxSize()
) {
    Column(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_ic_lock),
            contentDescription = null,
            colorFilter = ColorFilter.tint(ColorProvider(inkColor)),
            modifier = GlanceModifier.size(22.dp)
        )
        Spacer(modifier = GlanceModifier.height(8.dp))
        val titleBmp = WidgetTextRenderer.renderTextBitmap(
            context = context,
            text = "Locked",
            textSizeSp = 14.5f,
            color = inkColor,
            maxWidthDp = availableWidthDp,
            maxLines = 1,
            bold = true
        )
        Image(provider = ImageProvider(titleBmp), contentDescription = "Locked")
        Spacer(modifier = GlanceModifier.height(2.dp))
        val bodyBmp = WidgetTextRenderer.renderTextBitmap(
            context = context,
            text = "App lock is on. Open PaperTabs to see your notes.",
            textSizeSp = 12.5f,
            color = mutedInk,
            maxWidthDp = availableWidthDp,
            maxLines = 3
        )
        Image(provider = ImageProvider(bodyBmp), contentDescription = null)
    }
}
