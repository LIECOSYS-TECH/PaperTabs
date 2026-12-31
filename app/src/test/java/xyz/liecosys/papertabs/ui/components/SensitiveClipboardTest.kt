package xyz.liecosys.papertabs.ui.components

import android.app.AlarmManager
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.widget.Magnifier
import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class, shadows = [NoMagnifier::class])
class SensitiveClipboardTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun textInALockedNoteCanBeSelectedAndCopied() {
        ShadowAlarmManager.setAutoSchedule(true)
        var text by mutableStateOf("secret words")
        val manager = rule.activity.getSystemService(ClipboardManager::class.java)
        rule.setContent {
            CompositionLocalProvider(
                LocalClipboard provides SensitiveClipboard(LocalClipboard.current, manager) { CopiedTextCleaner.schedule(rule.activity) }
            ) {
                BasicTextField(value = text, onValueChange = { text = it }, modifier = Modifier.testTag("box"))
            }
        }
        rule.onNodeWithTag("box").performTouchInput { longClick() }
        rule.waitForIdle()
        rule.onNodeWithTag("box").performSemanticsAction(SemanticsActions.CopyText)
        rule.waitForIdle()
        val clip = manager.primaryClip!!
        assertTrue(clip.getItemAt(0).text.toString().isNotEmpty())
        assertTrue(clip.description.extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))
        assertEquals("secret words", text)

        val alarms = shadowOf(rule.activity.getSystemService(AlarmManager::class.java)).scheduledAlarms
        val wait = alarms.single().triggerAtMs - SystemClock.elapsedRealtime()
        assertTrue("$wait", wait in 1..COPIED_TEXT_LIFE_MS)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(COPIED_TEXT_LIFE_MS + 1_000))
        assertFalse(manager.hasPrimaryClip())
    }

    @Test
    fun somethingCopiedLaterIsLeftAlone() {
        val manager = rule.activity.getSystemService(ClipboardManager::class.java)
        manager.setPrimaryClip(ClipData.newPlainText("", "from another note"))
        CopiedTextCleaner().onReceive(rule.activity, Intent())
        assertEquals("from another note", manager.primaryClip!!.getItemAt(0).text.toString())
    }
}

@Implements(Magnifier::class)
class NoMagnifier {
    @Implementation
    fun show(sourceCenterX: Float, sourceCenterY: Float) = Unit

    @Implementation
    fun show(sourceCenterX: Float, sourceCenterY: Float, magnifierCenterX: Float, magnifierCenterY: Float) = Unit

    @Implementation
    fun update() = Unit

    @Implementation
    fun dismiss() = Unit
}
