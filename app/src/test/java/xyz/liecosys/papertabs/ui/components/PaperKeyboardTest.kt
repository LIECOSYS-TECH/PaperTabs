package xyz.liecosys.papertabs.ui.components

import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaperKeyboardTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    private fun connect(text: String, always: Boolean = false, onBackspaceAtStart: () -> Boolean = { false }) = EditorInfo().let { info ->
        info to privateRequest(
            PlatformTextInputMethodRequest {
                it.imeOptions = EditorInfo.IME_ACTION_NEXT
                BaseInputConnection(View(app), true).apply { commitText(text, 1) }
            },
            always,
            onBackspaceAtStart
        ).createInputConnection(info)
    }

    @Test
    fun theKeyboardIsAskedNotToLearnWhileTheSettingIsOn() {
        val flag = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        assertEquals(flag or EditorInfo.IME_ACTION_NEXT, connect("").first.imeOptions)
        FontStyleStore.setPrivateKeyboard(app, false)
        assertEquals(EditorInfo.IME_ACTION_NEXT, connect("").first.imeOptions)
        assertEquals(flag or EditorInfo.IME_ACTION_NEXT, connect("", always = true).first.imeOptions)
        FontStyleStore.setPrivateKeyboard(app, true)
    }

    @Test
    fun onlyABackspaceAtTheStartIsReported() {
        var reported = 0
        val filled = connect("ab") { reported++; true }.second
        filled.deleteSurroundingText(1, 0)
        assertEquals(0, reported)
        assertEquals("a", filled.getTextBeforeCursor(5, 0).toString())
        connect("") { reported++; true }.second.deleteSurroundingText(1, 0)
        assertEquals(1, reported)
    }
}
