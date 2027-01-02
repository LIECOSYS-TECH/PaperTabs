// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import android.animation.ObjectAnimator
import android.app.Activity
import android.content.Context
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowInsets
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.window.SplashScreenView
import androidx.compose.ui.graphics.toArgb
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.AppIconColor
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.ui.components.isReducedMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val FOLD_MS = 420L
private const val PAPER_MS = 260L
private const val ICON_MS = 110L

internal enum class SplashGoes { ToName, ToPadlock, Nowhere }

internal fun splashThemeOf(color: AppIconColor, mode: ThemeMode): Int = when (color) {
    AppIconColor.BLUE -> mode.pick(R.style.Theme_PaperTabs_Blue, R.style.Theme_PaperTabs_Blue_Light, R.style.Theme_PaperTabs_Blue_Dark)
    AppIconColor.YELLOW -> mode.pick(
        R.style.Theme_PaperTabs_Yellow,
        R.style.Theme_PaperTabs_Yellow_Light,
        R.style.Theme_PaperTabs_Yellow_Dark
    )
    AppIconColor.PINK -> mode.pick(R.style.Theme_PaperTabs_Pink, R.style.Theme_PaperTabs_Pink_Light, R.style.Theme_PaperTabs_Pink_Dark)
    AppIconColor.MINT -> mode.pick(R.style.Theme_PaperTabs_Mint, R.style.Theme_PaperTabs_Mint_Light, R.style.Theme_PaperTabs_Mint_Dark)
    AppIconColor.PEACH -> mode.pick(R.style.Theme_PaperTabs_Peach, R.style.Theme_PaperTabs_Peach_Light, R.style.Theme_PaperTabs_Peach_Dark)
    AppIconColor.LAVENDER -> mode.pick(
        R.style.Theme_PaperTabs_Lavender,
        R.style.Theme_PaperTabs_Lavender_Light,
        R.style.Theme_PaperTabs_Lavender_Dark
    )
}

private fun ThemeMode.pick(system: Int, light: Int, dark: Int): Int = when (this) {
    ThemeMode.SYSTEM -> system
    ThemeMode.LIGHT -> light
    ThemeMode.DARK -> dark
}

internal fun Activity.foldSplash(goes: () -> SplashGoes) {
    splashScreen.setOnExitAnimationListener { splash -> fold(this, splash, goes()) }
}

private fun fold(context: Context, splash: SplashScreenView, goes: SplashGoes) {
    val icon = splash.iconView
    if (icon == null || isReducedMotion(context)) {
        splash.remove()
        return
    }
    splash.isClickable = false
    splash.background?.mutate()?.let { paper ->
        splash.background = paper
        ObjectAnimator.ofInt(paper, "alpha", 255, 0).setDuration(PAPER_MS).start()
    }
    val spot = SplashName.spot?.takeIf { goes == SplashGoes.ToName && it.place.isAttached }
    if (spot != null) {
        val color = PaperPalette.colorFromHex(AppSettings.iconColor.value.hex)
        val place = RectF(icon.left.toFloat(), icon.top.toFloat(), icon.right.toFloat(), icon.bottom.toFloat())
        val view = IconToNameView(context, spot, place, color.toArgb(), PaperPalette.edgeOf(color).toArgb()) {
            SplashName.flown(null)
            splash.remove()
        }
        view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        splash.addView(view, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        SplashName.flown(view)
        icon.animate().alpha(0f).setDuration(ICON_MS).start()
        view.start()
        return
    }
    val density = context.resources.displayMetrics.density
    val top = splash.rootWindowInsets?.getInsets(WindowInsets.Type.systemBars())?.top ?: 0
    val (x, y) = when (goes) {
        SplashGoes.ToName -> 112 * density to top + 30 * density
        SplashGoes.ToPadlock -> splash.width / 2f to splash.height / 2f - 60 * density
        SplashGoes.Nowhere -> splash.width / 2f to splash.height / 2f
    }
    icon.setLayerType(View.LAYER_TYPE_HARDWARE, null)
    icon.animate()
        .translationX(x - (icon.left + icon.width / 2f))
        .translationY(y - (icon.top + icon.height / 2f))
        .scaleX(0.2f)
        .scaleY(0.2f)
        .alpha(0f)
        .setInterpolator(PathInterpolator(0.4f, 0f, 0.2f, 1f))
        .setDuration(FOLD_MS)
        .withEndAction { splash.remove() }
        .start()
}
