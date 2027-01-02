// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

private const val TAKE_MS = 300L

internal class PagePhoto(private val layer: GraphicsLayer) {
    private var isTaking by mutableStateOf(false)
    private var onDrawn: CompletableDeferred<Unit>? = null

    val modifier = Modifier.drawWithContent {
        if (!isTaking) {
            drawContent()
            return@drawWithContent
        }
        layer.record { this@drawWithContent.drawContent() }
        drawLayer(layer)
        onDrawn?.complete(Unit)
    }

    suspend fun take(): ImageBitmap? = try {
        withTimeoutOrNull(TAKE_MS) {
            val drawn = CompletableDeferred<Unit>()
            onDrawn = drawn
            isTaking = true
            drawn.await()
            try {
                layer.toImageBitmap()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    } finally {
        isTaking = false
        onDrawn = null
    }
}

@Composable
internal fun rememberPagePhoto(): PagePhoto {
    val layer = rememberGraphicsLayer()
    return remember(layer) { PagePhoto(layer) }
}
