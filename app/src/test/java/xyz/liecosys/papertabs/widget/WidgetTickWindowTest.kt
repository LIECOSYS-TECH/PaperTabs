package xyz.liecosys.papertabs.widget

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.widget.RemoteViews
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.waitForVault

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WidgetTickWindowTest {
    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()
    private val name = "androidx.glance.appwidget.action.InvisibleActionTrampolineActivity"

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
    fun `a tick on a widget shows no window and leaves nothing in recents`() {
        val info = app.packageManager.getActivityInfo(ComponentName(app, name), 0)
        assertEquals(android.R.style.Theme_NoDisplay, info.theme)
        assertTrue(info.flags and ActivityInfo.FLAG_EXCLUDE_FROM_RECENTS != 0)
        assertTrue(info.flags and ActivityInfo.FLAG_AUTO_REMOVE_FROM_RECENTS != 0)
        assertTrue(info.flags and ActivityInfo.FLAG_NO_HISTORY != 0)
        assertNotEquals(app.packageName, info.taskAffinity)
    }

    @Test
    fun `the window without display is gone before it would have to show and the tick still arrives`() {
        val tick = Intent("tick").setPackage(app.packageName)
        val intent = Intent()
            .setComponent(ComponentName(app, name))
            .putExtra("ACTION_TYPE", "CALLBACK")
            .putExtra("ACTION_INTENT", tick)
            .putExtra(RemoteViews.EXTRA_CHECKED, true)
        val window = Robolectric.buildActivity(Class.forName(name).asSubclass(Activity::class.java), intent).create().get()
        assertTrue(window.isFinishing)
        val sent = shadowOf(app).broadcastIntents.single { it.action == "tick" }
        assertTrue(sent.getBooleanExtra(RemoteViews.EXTRA_CHECKED, false))
    }
}
