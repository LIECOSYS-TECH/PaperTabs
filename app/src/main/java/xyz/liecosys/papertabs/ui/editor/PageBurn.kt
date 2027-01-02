// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.repository.waitUntilTime
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.BURN_FADE_MS
import xyz.liecosys.papertabs.ui.components.BURN_PAGE_MS
import xyz.liecosys.papertabs.ui.components.PagePhoto
import xyz.liecosys.papertabs.ui.components.PaperFire
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.deafWhen
import xyz.liecosys.papertabs.ui.components.fadeAnyway
import xyz.liecosys.papertabs.ui.components.rememberFeel
import xyz.liecosys.papertabs.ui.components.rememberReducedMotion
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperPalette

private const val PHOTO_BEFORE_MS = 400L
private const val UNTIL_THE_BOARD_IS_THERE_MS = 350

internal class BurningPage(val paper: Color, val picture: ImageBitmap?, val isLocked: Boolean)

internal val LocalPageBurn = staticCompositionLocalOf<PageBurn?> { null }

internal class PageBurn {
    var page by mutableStateOf<BurningPage?>(null)
        private set

    fun start(paper: Color, picture: ImageBitmap?, isLocked: Boolean) {
        page = BurningPage(paper, picture, isLocked)
    }

    fun stop() {
        page = null
    }
}

internal class PagePicture(private val photo: PagePhoto) {
    private var picture: ImageBitmap? = null

    fun modifier(isBurning: () -> Boolean, burn: PageBurn?) = Modifier.drawWithContent {
        val last = if (isBurning()) picture ?: burn?.page?.picture else null
        if (last == null) drawContent() else drawImage(last)
    }

    suspend fun prepare(destructAt: Long?, isLocked: Boolean) {
        picture = null
        if (destructAt == null || isLocked || AppSettings.appLockEnabled.value) return
        waitUntilTime(destructAt - PHOTO_BEFORE_MS)
        if (System.currentTimeMillis() < destructAt) picture = photo.take()
    }

    fun take(): ImageBitmap? = picture.also { picture = null }
}

@Composable
internal fun rememberPageBurn(): PageBurn {
    val burn = remember { PageBurn() }
    DisposableEffect(burn) {
        val forget = {
            burn.stop()
            false
        }
        AppLockSession.addNoteHolder(forget)
        onDispose {
            AppLockSession.removeNoteHolder(forget)
            burn.stop()
        }
    }
    return burn
}

@Composable
internal fun BurnAbovePages(burn: PageBurn) {
    val page = burn.page ?: return
    val isReduced = rememberReducedMotion()
    val feel = rememberFeel()
    val clock = remember(page) { Animatable(0f) }
    val fire = remember(page) { PaperFire() }
    LaunchedEffect(page) {
        try {
            if (isReduced) {
                fadeAnyway { clock.animateTo(1f, tween(BURN_FADE_MS, delayMillis = UNTIL_THE_BOARD_IS_THERE_MS)) }
            } else {
                feel(HapticFeedbackType.LongPress)
                clock.animateTo(1f, tween(BURN_PAGE_MS, delayMillis = UNTIL_THE_BOARD_IS_THERE_MS, easing = LinearEasing))
                feel(HapticFeedbackType.Confirm)
            }
        } finally {
            if (burn.page === page) burn.stop()
        }
    }
    BackHandler(onBack = burn::stop)
    Box(
        Modifier
            .fillMaxSize()
            .deafWhen(remember { { true } })
            .graphicsLayer {
                val now = clock.value
                if (isReduced) {
                    alpha = 1f - now
                } else if (now > 0f) {
                    renderEffect = fire.at(now, size)
                    alpha = fire.alpha(now, BURN_PAGE_MS)
                    translationY = -4.dp.toPx() * now
                }
            }
            .drawBehind {
                drawRect(page.paper)
                page.picture?.let { drawImage(it) }
            },
        contentAlignment = Alignment.Center
    ) {
        if (page.isLocked) {
            Text(stringResource(R.string.widget_locked), style = MaterialTheme.typography.titleMedium, color = PaperPalette.MutedOliveTaupe)
        }
    }
}
