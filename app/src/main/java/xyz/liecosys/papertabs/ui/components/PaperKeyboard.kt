// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import xyz.liecosys.papertabs.data.settings.AppSettings

val LocalAlwaysPrivateKeyboard = staticCompositionLocalOf { false }

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PaperKeyboard(
    onBackspaceAtStart: () -> Boolean = { false },
    content: @Composable () -> Unit
) {
    val latest by rememberUpdatedState(onBackspaceAtStart)
    val always = LocalAlwaysPrivateKeyboard.current
    val interceptor = remember(always) {
        PlatformTextInputInterceptor { request, next ->
            next.startInputMethod(privateRequest(request, always) { latest() })
        }
    }
    InterceptPlatformTextInput(interceptor, content)
}

internal fun privateRequest(
    request: PlatformTextInputMethodRequest,
    always: Boolean = false,
    onBackspaceAtStart: () -> Boolean
) = object : PlatformTextInputMethodRequest {
    override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
        val inner = request.createInputConnection(outAttributes)
        if (always || AppSettings.privateKeyboard.value) {
            outAttributes.imeOptions = outAttributes.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        return object : InputConnectionWrapper(inner, false) {
            private fun isAtStart() =
                getSelectedText(0).isNullOrEmpty() && getTextBeforeCursor(1, 0).isNullOrEmpty()

            private fun handled(before: Int, after: Int) =
                before > 0 && after == 0 && isAtStart() && onBackspaceAtStart()

            override fun deleteSurroundingText(before: Int, after: Int): Boolean =
                handled(before, after) || super.deleteSurroundingText(before, after)

            override fun deleteSurroundingTextInCodePoints(before: Int, after: Int): Boolean =
                handled(before, after) || super.deleteSurroundingTextInCodePoints(before, after)
        }
    }
}
