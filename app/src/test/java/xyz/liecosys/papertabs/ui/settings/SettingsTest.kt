package xyz.liecosys.papertabs.ui.settings

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlin.math.abs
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
import xyz.liecosys.papertabs.data.settings.AppIconColor
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.VOICE_JUMPS
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.stopAtEnd
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.ui.board.MainBoardViewModel
import xyz.liecosys.papertabs.ui.components.PaperSheetProvider
import xyz.liecosys.papertabs.ui.security.LockAgain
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
        AppSettings.setAppLockEnabled(app, false)
        AppSettings.lockAgain.set(app, LockAgain.NOW)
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
        listOf(
            "Look and feel",
            "Notes",
            "Reminders & timers",
            "Privacy and security",
            "Backup and Trash",
            "About",
            "Notifications",
            "Show intro"
        ).forEach {
            rule.onNodeWithText(it).performScrollTo().assertIsDisplayed()
        }
        rule.onNodeWithText("Exact reminders").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Report a problem").performScrollTo().performClick()
        rule.waitForIdle()
        val mail = shadowOf(app).nextStartedActivity
        assertEquals(android.content.Intent.ACTION_SENDTO, mail.action)
        assertEquals("mailto:support@liecosys.xyz", mail.data.toString().substringBefore("?"))
        val body = java.net.URLDecoder.decode(mail.dataString!!.substringAfter("&body="), "UTF-8")
        assertEquals(
            "PaperTabs help",
            java.net.URLDecoder.decode(mail.dataString!!.substringAfter("subject=").substringBefore("&"), "UTF-8")
        )
        assertTrue(body.startsWith("Version: "))
        assertTrue(body.contains("\nAndroid version: ${android.os.Build.VERSION.RELEASE}\n"))
        assertTrue(body.contains("\nPhone model: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n"))
    }

    private fun box(text: String) = generateSequence(rule.onNodeWithText(text).performScrollTo().fetchSemanticsNode()) { it.parent }
        .first { it.config.contains(SemanticsActions.OnClick) || it.config.contains(SemanticsProperties.ToggleableState) }

    private fun look(name: String) {
        val folder = System.getProperty("looks") ?: System.getenv("LOOKS") ?: return
        rule.waitForIdle()
        val picture = rule.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap()
        File(folder, "settings-$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun chipsThatWrapKeepTheSameGapInBothDirections() {
        show()
        val chips = VOICE_JUMPS.map { box("$it seconds") }.map { it.positionInRoot to it.size }
        val eight = with(rule.density) { 8.dp.toPx() }
        val lines = chips.groupBy { it.first.y }.toSortedMap().values.toList()
        assertTrue("$chips", lines.size > 1)
        lines.zipWithNext { above, below -> assertEquals(eight, below[0].first.y - above[0].first.y - above[0].second.height, 1f) }
        lines.forEach { line -> line.zipWithNext { a, b -> assertEquals(eight, b.first.x - a.first.x - a.second.width, 1f) } }
    }

    @Test
    fun everyRowHasTheSameRoomAboveAndBelow() {
        show()
        val room = listOf("Play on the board", "Notifications", "App lock", "Show intro", "Clear all data").associateWith { title ->
            val row = box(title)
            val text = rule.onNodeWithText(title, useUnmergedTree = true).fetchSemanticsNode()
            text.positionInRoot.y - row.positionInRoot.y
        }
        assertTrue("$room", room.values.all { abs(it - room.values.first()) <= 1f })
    }

    @Test
    fun theSettingsAndAboutPagesLookEven() {
        show()
        listOf("Theme", "High quality", "App lock", "Trash", "Report a problem").forEach { title ->
            rule.onAllNodesWithText(title, substring = true).onFirst().performScrollTo()
            look(title.replace(" ", "-"))
        }
        rule.onNodeWithText("About PaperTabs and licenses").performScrollTo().performClick()
        rule.waitForIdle()
        look("about")
        val links = listOf("Website", "LIECOSYS", "GitHub", "Source code", "Terms", "Privacy", "Acceptable use")
            .map { box(it) }.map { it.positionInRoot to it.size }
        val eight = with(rule.density) { 8.dp.toPx() }
        val lines = links.groupBy { it.first.y }.toSortedMap().values.toList()
        assertTrue("$links", lines.size > 1)
        lines.zipWithNext { above, below -> assertEquals(eight, below[0].first.y - above[0].first.y - above[0].second.height, 1f) }
        rule.onNodeWithText("License texts").performScrollTo()
        look("about-end")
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
        AppSettings.setAppLockEnabled(app, true)
        rule.waitForIdle()
        rule.onNodeWithText("After 5 minutes").performScrollTo().performClick()
        rule.waitForIdle()
        AppSettings.load(app)
        assertEquals(LockAgain.FIVE_MINUTES, AppSettings.lockAgain.value)
    }

    @Test
    fun aRestoreLeavesTheIconAlone() {
        val other = AppIconColor.entries.first { it != AppSettings.iconColor.value }
        val before = AppSettings.iconColor.value
        AppSettings.takeFromBackup(app, AppSettings.forBackup().copy(appIconColor = other.key))
        assertEquals(before, AppSettings.iconColor.value)
    }
}
