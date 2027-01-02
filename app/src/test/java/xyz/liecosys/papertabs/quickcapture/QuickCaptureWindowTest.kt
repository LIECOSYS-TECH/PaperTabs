// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.quickcapture

import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.support.waitUntil

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class QuickCaptureWindowTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() = waitForVault(app)

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    @Test
    fun itsEmptyWindowNeverMovesAndLeavesNothingInRecents() {
        val info = app.packageManager.getActivityInfo(ComponentName(app, QuickCaptureActivity::class.java), 0)
        assertTrue(info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        assertTrue(info.flags and ActivityInfo.FLAG_AUTO_REMOVE_FROM_RECENTS != 0)
        assertTrue(writeNoteIntent(app).flags and Intent.FLAG_ACTIVITY_NO_ANIMATION != 0)
        val theme = app.resources.newTheme().apply { applyStyle(info.theme, true) }
        val style = theme.obtainStyledAttributes(intArrayOf(android.R.attr.windowAnimationStyle)).run {
            getResourceId(0, 0).also { recycle() }
        }
        val moves = theme.obtainStyledAttributes(
            style,
            intArrayOf(android.R.attr.taskOpenEnterAnimation, android.R.attr.taskCloseExitAnimation)
        )
        assertEquals(0, moves.getResourceId(0, 0))
        assertEquals(0, moves.getResourceId(1, 0))
        moves.recycle()
    }

    @Test
    fun noStartScreenWithTheIconComesFirst() {
        val options = withoutStartScreen(app)
        assertEquals(
            R.style.Theme_PaperTabs_TranslucentOverlay,
            app.resources.getIdentifier(options.getString("android.activity.splashScreenTheme"), null, null)
        )
        val sent = shadowOf(writeNotePending(app, 1001))
        assertEquals(QuickCaptureActivity::class.java.name, sent.savedIntent.component?.className)
        assertEquals(options.getString("android.activity.splashScreenTheme"), sent.options?.getString("android.activity.splashScreenTheme"))
        val theme = app.resources.newTheme().apply { applyStyle(R.style.Theme_PaperTabs_TranslucentOverlay, true) }
        val icon = theme.obtainStyledAttributes(
            intArrayOf(android.R.attr.windowSplashScreenAnimatedIcon)
        ).run { getResourceId(0, 0).also { recycle() } }
        assertEquals(R.drawable.no_icon, icon)
    }

    @Test
    fun goingHomeClosesItAndKeepsTheDraftButTheScreenTurningOffDoesNot() {
        val window = Robolectric.buildActivity(QuickCaptureActivity::class.java, writeNoteIntent(app)).setup()
        val model = ViewModelProvider(window.get())[QuickCaptureViewModel::class.java]
        model.updateTitle("Half a thought")
        window.pause().stop()
        assertFalse(window.get().isFinishing)
        window.restart().start().resume()
        window.userLeaving().pause().stop()
        assertTrue(window.get().isFinishing)
        waitUntil("the draft is kept") { offMain { app.repository.drafts.latest(null) }?.draft?.title == "Half a thought" }
        window.destroy()
    }

    @Test
    fun textPickedInAnotherAppBecomesANewNote() {
        val intent = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").setPackage(app.packageName)
        assertEquals(
            listOf(QuickCaptureActivity::class.java.name),
            app.packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.name }
        )
        intent.setClass(app, QuickCaptureActivity::class.java).putExtra(Intent.EXTRA_PROCESS_TEXT, "call the bank")
        val window = Robolectric.buildActivity(QuickCaptureActivity::class.java, intent).setup()
        val model = ViewModelProvider(window.get())[QuickCaptureViewModel::class.java]
        waitUntil("the text is there") { model.state.value.lines.map { it.text } == listOf("call the bank") }
        window.destroy()
    }
}
