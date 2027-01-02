// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import java.time.Duration
import org.junit.After
import org.junit.Assert.assertEquals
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
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.settings.AppIconColor
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.LauncherIcon
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.introWasSeen
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.ui.security.AppLockSession

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h900dp-xhdpi")
class IconSwapTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @Before
    fun start() {
        waitForVault(app)
        introWasSeen(app)
        AppLockSession.unlock()
    }

    @After
    fun forget() {
        AppLockSession.endBriefExit()
        AppSettings.iconColor.set(app, AppIconColor.BLUE)
        LauncherIcon.apply(app)
        IconSwap.isBack()
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun enabled(): List<AppIconColor> = AppIconColor.entries.filter {
        when (app.packageManager.getComponentEnabledSetting(ComponentName(app.packageName, it.aliasClass))) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> it == AppIconColor.BLUE
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> false
        }
    }

    private fun later() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(IconSwap.AFTER_LEAVING_MS + 500))
    private fun has(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun open() = ActivityScenario.launch<Activity>(Intent(Intent.ACTION_MAIN).setClass(app, MainActivity::class.java))

    private fun openSettings() {
        rule.waitUntil(20_000) { has("No notes yet") }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("More options").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Settings").performClick()
        rule.waitUntil(20_000) { has("App icon color") }
        rule.waitForIdle()
    }

    @Test
    fun aBurstOfColorsChangesNothingUntilTheAppIsLeft() {
        open().use { scenario ->
            openSettings()
            AppIconColor.entries.forEach { AppSettings.iconColor.set(app, it) }
            AppSettings.iconColor.set(app, AppIconColor.PINK)
            later()
            assertEquals(listOf(AppIconColor.BLUE), enabled())
            scenario.moveToState(Lifecycle.State.CREATED)
            later()
            assertEquals(listOf(AppIconColor.PINK), enabled())
        }
        open().use {
            rule.waitUntil(20_000) { has("App icon color") }
        }
    }

    @Test
    fun theSamePageOpensEvenWhenThePhoneEndedTheApp() {
        open().use { scenario ->
            openSettings()
            AppSettings.iconColor.set(app, AppIconColor.MINT)
            scenario.moveToState(Lifecycle.State.CREATED)
            later()
        }
        IconSwap.takeState()
        open().use { rule.waitUntil(20_000) { has("App icon color") } }
        IconSwap.isBack()
        open().use {
            rule.waitUntil(20_000) { has("No notes yet") }
            assertFalse(has("App icon color"))
        }
    }

    @Test
    fun comingBackSoonOrPickingAFileKeepsTheIcon() {
        open().use { scenario ->
            openSettings()
            AppSettings.iconColor.set(app, AppIconColor.PEACH)
            scenario.moveToState(Lifecycle.State.CREATED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            later()
            AppLockSession.beginBriefExit()
            scenario.moveToState(Lifecycle.State.CREATED)
            later()
            assertEquals(listOf(AppIconColor.BLUE), enabled())
            assertTrue(LauncherIcon.isWaiting(app))
        }
    }
}
