package xyz.liecosys.papertabs.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

abstract class PaperSonarControllerCases {
    @Test
    fun spammedSameMessageCoalescesIntoOneToast() {
        PaperSonarController.dismiss()
        repeat(40) { PaperSonarController.show("Saved", tone = SonarTone.SUCCESS, key = "spam") }
        assertEquals(1, PaperSonarController.toasts.value.count { !it.leaving })
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PaperSonarControllerAndroid13Test : PaperSonarControllerCases()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaperSonarControllerTargetTest : PaperSonarControllerCases()
