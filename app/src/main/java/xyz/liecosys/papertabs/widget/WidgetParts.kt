// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.view.View
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.size
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.unit.ColorProvider
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.OwnIntents
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.quickcapture.QuickCaptureActivity
import xyz.liecosys.papertabs.quickcapture.withoutStartScreen
import xyz.liecosys.papertabs.quickcapture.writeNoteIntent
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal class WidgetInk(context: Context, mode: ThemeMode) {
    val isDark = if (mode == ThemeMode.SYSTEM) PhoneTheme.isDark(context) else mode == ThemeMode.DARK
    val text = if (isDark) Color(0xFFF4F0E6) else Color(0xFF1E1D1A)
    val quiet = if (isDark) Color(0xFFCDC6B8) else Color(0xFF57534A)
    val box = if (isDark) Color(0xBFF4F0E6) else Color(0xBF1E1D1A)
    val tick = if (isDark) Color(0xFF62D39D) else Color(0xFF2E6F4E)
    val board = if (isDark) Color(0xFF191714) else Color(0xFFF5F1E4)
    val boardAdd = if (isDark) Color(0xFF144366) else Color(0xFFC6DFF7)
    val chip = if (isDark) Color(0x33FFFFFF) else Color(0x60FFFFFF)

    fun paper(hex: String): Color = PaperPalette.colorFromHex(hex, isDark)

    fun edge(hex: String): Color = PaperPalette.edgeOf(paper(hex), isDark)
}

private const val NEW_SCREEN = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP

internal fun openAppIntent(context: Context, noteId: Long? = null): Intent {
    val intent = Intent(context, MainActivity::class.java).setFlags(NEW_SCREEN)
    return if (noteId == null) intent else OwnIntents.mark(context, intent).putExtra(MainActivity.EXTRA_NOTE_ID, noteId)
}

internal fun recordIntent(context: Context): Intent =
    OwnIntents.mark(context, Intent(context, MainActivity::class.java).setAction(RECORD_ACTION).setFlags(NEW_SCREEN))
        .putExtra(MainActivity.EXTRA_RECORD, true)

private const val RECORD_ACTION = "xyz.liecosys.papertabs.RECORD"

internal fun chooseNoteIntent(context: Context, appWidgetId: Int): Intent =
    Intent(context, PaperNoteWidgetConfigActivity::class.java)
        .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

internal fun GlanceModifier.widgetPaper(color: Color, alpha: Float): GlanceModifier = this
    .fillMaxSize()
    .appWidgetBackground()
    .background(ColorProvider(color.copy(alpha = alpha)))
    .cornerRadius(android.R.dimen.system_app_widget_background_radius)

internal fun TextPicture.isOtherWay(context: Context): Boolean =
    isFromRight != (context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL)

internal fun TextPicture.side(context: Context): Alignment.Horizontal = if (isOtherWay(context)) Alignment.End else Alignment.Start

@Composable
internal fun Picture(picture: TextPicture, modifier: GlanceModifier = GlanceModifier, spoken: String? = picture.shown) {
    Image(
        provider = ImageProvider(picture.bitmap),
        contentDescription = spoken,
        modifier = modifier,
        colorFilter = picture.tint
    )
}

@OptIn(ExperimentalGlanceApi::class)
private fun startWriting(context: Context): Action =
    actionStartActivity(writeNoteIntent(context), activityOptions = withoutStartScreen(context))

@Composable
internal fun WriteButton(ink: WidgetInk, fill: Color) {
    val context = LocalContext.current
    Box(
        modifier = GlanceModifier
            .size(32.dp)
            .cornerRadius(16.dp)
            .background(ColorProvider(fill))
            .clickable(startWriting(context))
            .semantics { contentDescription = context.getString(R.string.new_note) },
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_ic_add),
            contentDescription = null,
            colorFilter = ColorFilter.tint(ColorProvider(ink.text)),
            modifier = GlanceModifier.size(16.dp)
        )
    }
}

@Composable
internal fun RecordButton(ink: WidgetInk, fill: Color) {
    val context = LocalContext.current
    Box(
        modifier = GlanceModifier
            .size(32.dp)
            .cornerRadius(16.dp)
            .background(ColorProvider(fill))
            .clickable(actionStartActivity(recordIntent(context)))
            .semantics { contentDescription = context.getString(R.string.voice_record_voice) },
        contentAlignment = Alignment.Center
    ) {
        Image(
            provider = ImageProvider(R.drawable.widget_ic_mic),
            contentDescription = null,
            colorFilter = ColorFilter.tint(ColorProvider(ink.text)),
            modifier = GlanceModifier.size(16.dp)
        )
    }
}

@Composable
internal fun WidgetMessage(
    ink: WidgetInk,
    title: String,
    about: String?,
    widthDp: Float,
    onTap: Intent,
    @DrawableRes icon: Int? = null,
    smallHeight: Dp = 110.dp
) {
    val context = LocalContext.current
    val aboutShown = about?.takeIf { LocalSize.current.height >= smallHeight }
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .clickable(
                if (onTap.component?.className == QuickCaptureActivity::class.java.name) startWriting(context)
                else actionStartActivity(onTap)
            )
            .semantics { contentDescription = listOfNotNull(title, aboutShown).joinToString(". ") },
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (icon != null) {
            Image(
                provider = ImageProvider(icon),
                contentDescription = null,
                colorFilter = ColorFilter.tint(ColorProvider(ink.text)),
                modifier = GlanceModifier.size(20.dp)
            )
            Spacer(modifier = GlanceModifier.height(if (aboutShown == null) 2.dp else 8.dp))
        }
        Picture(
            WidgetTextRenderer.draw(
                context, title, TextLook(14.5f, ink.text, widthDp, maxLines = 2, isBold = true, isCentered = true)
            ),
            spoken = null
        )
        if (aboutShown != null) {
            Spacer(modifier = GlanceModifier.height(2.dp))
            Picture(
                WidgetTextRenderer.draw(context, aboutShown, TextLook(12.5f, ink.quiet, widthDp, maxLines = 3, isCentered = true)),
                spoken = null
            )
        }
    }
}
