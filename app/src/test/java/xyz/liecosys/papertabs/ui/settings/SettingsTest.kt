package xyz.liecosys.papertabs.ui.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlarmManager
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.security.LockAgain
import xyz.liecosys.papertabs.ui.theme.AppIconColor
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsTest {
    @get:Rule
    val rule = createComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @After
    fun forget() {
        FontStyleStore.setAppLockEnabled(app, false)
        FontStyleStore.setLockAgain(app, LockAgain.NOW)
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun show() {
        waitForVault(app)
        val model = stopAtEnd(MainBoardViewModel(app.repository))
        rule.setContent {
            PaperTabsTheme { PaperSheetProvider { SettingsScreen(model, {}, {}, {}, {}) } }
        }
        rule.waitForIdle()
    }

    @Test
    fun everySectionHoldsTheRowsPeopleLookFor() {
        show()
        listOf("Look and feel", "Notes", "Reminders & timers", "Privacy and security", "Backup and Trash", "About", "Notifications", "Show intro").forEach {
            rule.onNodeWithText(it).performScrollTo().assertIsDisplayed()
        }
        rule.onNodeWithText("Exact reminders").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Report a problem").performScrollTo().performClick()
        rule.waitForIdle()
        val mail = shadowOf(app).nextStartedActivity
        assertEquals(android.content.Intent.ACTION_SENDTO, mail.action)
        assertEquals("mailto:support@liecosys.xyz", mail.data.toString().substringBefore("?"))
        val body = java.net.URLDecoder.decode(mail.dataString!!.substringAfter("&body="), "UTF-8")
        assertEquals("PaperTabs help", java.net.URLDecoder.decode(mail.dataString!!.substringAfter("subject=").substringBefore("&"), "UTF-8"))
        assertTrue(body.startsWith("Version: "))
        assertTrue(body.contains("\nAndroid version: ${android.os.Build.VERSION.RELEASE}\n"))
        assertTrue(body.contains("\nPhone model: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n"))
    }

    @Test
    fun aboutShowsTheWholeLicenseTexts() {
        val inApp = app.assets.open("CREDITS.md").use { it.readBytes().decodeToString() }
        assertEquals(File("../CREDITS.md").readText(), inApp)
        show()
        rule.onNodeWithText("About PaperTabs and licenses").performScrollTo().performClick()
        rule.waitForIdle()
        rule.onNodeWithText("License texts").performScrollTo().performClick()
        rule.waitForIdle()
        listOf("SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007", "Copyright (c) 2013-present Cole Bemis").forEach {
            rule.onNodeWithText(it, substring = true).performScrollTo().assertIsDisplayed()
        }
    }

    @Test
    fun exactRemindersShowOnlyWhenTheyAreOff() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        show()
        rule.onNodeWithText("Exact reminders").assertDoesNotExist()
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
    }

    @Test
    fun lockAgainShowsOnlyWithAppLockAndKeepsTheChoice() {
        show()
        rule.onNodeWithText("Lock again").assertDoesNotExist()
        FontStyleStore.setAppLockEnabled(app, true)
        rule.waitForIdle()
        rule.onNodeWithText("After 5 minutes").performScrollTo().performClick()
        rule.waitForIdle()
        FontStyleStore.load(app)
        assertEquals(LockAgain.FIVE_MINUTES, FontStyleStore.lockAgain.value)
    }

    @Test
    fun aRestoreLeavesTheIconAlone() {
        val other = AppIconColor.entries.first { it != FontStyleStore.iconColor.value }
        val before = FontStyleStore.iconColor.value
        FontStyleStore.applyBackupSettings(app, FontStyleStore.exportSettingsDto().copy(appIconColor = other.key))
        assertEquals(before, FontStyleStore.iconColor.value)
    }
}
