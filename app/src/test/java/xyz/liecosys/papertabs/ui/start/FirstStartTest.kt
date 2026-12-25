package xyz.liecosys.papertabs.ui.start

import xyz.liecosys.papertabs.support.waitFor
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.AppStorage
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import android.hardware.biometrics.BiometricManager
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowBiometricManager
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FirstStartTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        private const val WHAT = "Your notes stay with you"

        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() = waitForVault(app)

    @After
    fun forget() {
        FontStyleStore.setAppLockEnabled(app, false)
        prefs().edit().clear().commit()
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun has(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun prefs() = app.getSharedPreferences(AppStorage.PREFS_NAME, Context.MODE_PRIVATE)
    private fun wasAsked() = shadowOf(app).nextStartedActivity
    private fun screenLock(isOn: Boolean) =
        Shadow.extract<ShadowBiometricManager>(app.getSystemService(BiometricManager::class.java)).setCanAuthenticate(isOn)

    private fun start(check: () -> Unit) = ActivityScenario.launch(MainActivity::class.java).use {
        rule.waitFor(20_000) { has(WHAT) || has("No notes yet") || has("Note") }
        rule.waitForIdle()
        check()
    }

    private fun tap(text: String) {
        rule.onNodeWithText(text).performClick()
        rule.waitForIdle()
    }

    @Test
    fun aSkippedIntroNeverComesBackAndAppLockIsOn() {
        prefs().edit().clear().commit()
        screenLock(true)
        start {
            assertTrue(has(WHAT))
            rule.onNodeWithContentDescription("New note").assertDoesNotExist()
            tap("Skip")
            rule.waitFor { !has(WHAT) }
            assertTrue(FontStyleStore.appLockEnabled.value)
            assertTrue(AppLockSession.isUnlocked.value)
        }
        FontStyleStore.setAppLockEnabled(app, false)
        start { assertFalse(has(WHAT)) }
    }

    @Test
    fun threePagesKeepWhatWasChosen() {
        prefs().edit().clear().commit()
        screenLock(true)
        start {
            tap("Next")
            rule.onNodeWithText("App lock").performClick()
            tap("Next")
            tap("Every week")
            tap("Start writing")
            rule.waitFor { !has(WHAT) && !has("Start writing") }
            assertFalse(FontStyleStore.appLockEnabled.value)
            assertEquals(BackupReminder.WEEKLY, FirstStart.backupReminder.value)
        }
    }

    @Test
    fun withoutAScreenLockAppLockStaysOff() {
        prefs().edit().clear().commit()
        screenLock(false)
        start {
            tap("Skip")
            rule.waitFor { !has(WHAT) }
            assertFalse(FontStyleStore.appLockEnabled.value)
        }
    }

    @Test
    fun anInstallWithNotesSeesNoIntroNoQuestionAndNoCard() {
        prefs().edit().clear().commit()
        offMain { app.repository.createNewNote().also { app.repository.saveNote(it, "Note", "#F6F2B8", emptyList()) } }
        start {
            assertFalse(has(WHAT))
            assertFalse(has("Add widget"))
            assertFalse(has("Later"))
            assertNull(wasAsked())
            assertFalse(FirstStart.offersWidget.value)
            assertEquals(BackupReminder.NEVER, FirstStart.backupReminder.value)
        }
    }

    @Test
    fun theIntroGoesOnAfterARestoreInTheMiddle() {
        prefs().edit().clear().commit()
        offMain { FirstStart.decide(app, app.repository) }
        assertEquals(Intro.First, FirstStart.intro.value)
        offMain { app.repository.createNewNote() }
        offMain { FirstStart.decide(app, app.repository) }
        assertEquals(Intro.First, FirstStart.intro.value)
        FirstStart.finish(app, BackupReminder.MONTHLY)
        offMain { FirstStart.decide(app, app.repository) }
        assertEquals(Intro.Hidden, FirstStart.intro.value)
        assertTrue(FirstStart.offersWidget.value)
    }

    @Test
    fun aSavedSettingAloneAlsoMeansNoIntro() {
        prefs().edit().clear().commit()
        FontStyleStore.setListView(app, true)
        start { assertFalse(has(WHAT)) }
        FontStyleStore.setListView(app, false)
    }

    @Test
    fun theBackupQuestionComesAfterFiveNotesOrThreeDaysAndThenInItsRhythm() {
        val day = 86_400_000L
        fun due(notes: Int, now: Long, backup: Long? = null, asked: Long? = null, reminder: BackupReminder = BackupReminder.WEEKLY) =
            FirstStart.isBackupDue(reminder, notes, now, startedAt = 0L, lastBackup = backup, askedAt = asked)
        assertFalse(due(0, 9 * day))
        assertFalse(due(4, day))
        assertTrue(due(5, day))
        assertTrue(due(1, 3 * day))
        assertFalse(due(9, 4 * day, asked = day))
        assertTrue(due(9, 8 * day, asked = day))
        assertFalse(due(9, 8 * day, asked = day, backup = 2 * day))
        assertTrue(due(9, 9 * day, asked = day, backup = 2 * day))
        assertFalse(due(9, 90 * day, reminder = BackupReminder.NEVER))
    }

}
