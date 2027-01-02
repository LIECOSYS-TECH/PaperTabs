// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.withContext

private val Scales = listOf(Settings.Global.ANIMATOR_DURATION_SCALE, Settings.Global.TRANSITION_ANIMATION_SCALE)

internal val LocalReducedMotion = compositionLocalOf<Boolean?> { null }

fun isReducedMotion(context: Context): Boolean =
    Scales.any { Settings.Global.getFloat(context.contentResolver, it, 1f) == 0f }

@Composable
internal fun observeReducedMotion(): Boolean {
    val context = LocalContext.current
    var isReduced by remember(context) { mutableStateOf(isReducedMotion(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                isReduced = isReducedMotion(context)
            }
        }
        Scales.forEach { context.contentResolver.registerContentObserver(Settings.Global.getUriFor(it), false, observer) }
        isReduced = isReducedMotion(context)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return isReduced
}

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return LocalReducedMotion.current ?: remember(context) { isReducedMotion(context) }
}

private object FullSpeed : MotionDurationScale {
    override val scaleFactor = 1f
}

internal suspend fun fadeAnyway(fade: suspend () -> Unit) = withContext(FullSpeed) { fade() }
