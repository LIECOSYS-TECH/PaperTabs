// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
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
import xyz.liecosys.papertabs.MainActivity
import xyz.liecosys.papertabs.NoMagnifier
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.repository.createNewNote
import xyz.liecosys.papertabs.data.repository.selfDestruct
import xyz.liecosys.papertabs.data.repository.setDestruct
import xyz.liecosys.papertabs.support.FakeAndroidKeyStore
import xyz.liecosys.papertabs.support.forgetDatabase
import xyz.liecosys.papertabs.support.forgetVault
import xyz.liecosys.papertabs.support.introWasSeen
import xyz.liecosys.papertabs.support.offMain
import xyz.liecosys.papertabs.support.waitForVault
import xyz.liecosys.papertabs.ui.security.AppLockSession

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w424dp-h900dp-xhdpi", shadows = [NoMagnifier::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BurnInTheAppTest {
    @get:Rule
    val rule = createEmptyComposeRule()

    private val app get() = ApplicationProvider.getApplicationContext<PaperTabsApp>()

    companion object {
        @JvmStatic
        @BeforeClass
        fun keyStore() = FakeAndroidKeyStore.install()
    }

    @After
    fun forget() {
        forgetVault()
        forgetDatabase()
        FakeAndroidKeyStore.keys.clear()
    }

    private fun picture(name: String = ""): Bitmap = rule.onAllNodes(isRoot())[0].captureToImage().asAndroidBitmap().also { p ->
        System.getenv("BURN_PICTURES")?.takeIf { name.isNotEmpty() }?.let {
            java.io.File(it, "burn-$name.png").outputStream().use { out -> p.compress(Bitmap.CompressFormat.PNG, 90, out) }
        }
    }

    private fun Bitmap.fire(): Int {
        val all = IntArray(width * height).also { getPixels(it, 0, width, 0, 0, width, height) }
        return all.count {
            (it shr 16 and 255) > 200 && (it shr 8 and 255) in 70..170 && (it and 255) < 90 && (it shr 8 and 255) - (it and 255) > 15
        }
    }

    private fun isThere(description: String) = rule.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isNotEmpty()

    private fun inTheApp(name: String, isOpen: Boolean, alarm: Boolean = false, look: (List<Bitmap>) -> Unit) {
        waitForVault(app)
        introWasSeen(app)
        AppLockSession.unlock()
        val ids = offMain {
            List(3) { n ->
                app.repository.createNewNote().also {
                    app.repository.saveNote(it, "Note $n", "#CBE1F5", listOf(NoteLineEntity(noteId = it, text = "text $n")))
                }
            }
        }
        ActivityScenario.launch<Activity>(Intent(Intent.ACTION_MAIN).setClass(app, MainActivity::class.java)).use {
            rule.waitUntil(60_000) { rule.onAllNodesWithText("Note 1").fetchSemanticsNodes().isNotEmpty() }
            rule.waitForIdle()
            rule.onNodeWithText("Note 1").performClick()
            rule.waitUntil(60_000) { isThere("Line type") }
            rule.waitForIdle()
            if (alarm) offMain { app.repository.setDestruct(ids[1], System.currentTimeMillis() + 3_600_000, 1) }
            rule.waitForIdle()
            if (!isOpen) {
                rule.onNodeWithContentDescription("Back").performClick()
                rule.waitUntil(60_000) { isThere("New note") }
                rule.waitForIdle()
            }
            assertEquals(0, picture(name + "0").fire())
            if (alarm) offMain {
                app.repository.selfDestruct(ids[1], System.currentTimeMillis() + 7_200_000)
            } else offMain { app.repository.setDestruct(ids[1], System.currentTimeMillis() + 3_000, 1) }
            rule.mainClock.autoAdvance = false
            var last = System.currentTimeMillis()
            val end = last + 90_000
            fun isWaiting() = if (isOpen) isThere("Line type") else rule.onAllNodesWithText("3 notes").fetchSemanticsNodes().isNotEmpty()
            while (isWaiting()) {
                assertTrue("the note never left", System.currentTimeMillis() < end)
                val passed = System.currentTimeMillis() - last
                last += passed
                var left = passed
                while (left > 0 && isWaiting()) {
                    rule.mainClock.advanceTimeBy(minOf(left, 48L))
                    shadowOf(Looper.getMainLooper()).idle()
                    left -= 48
                }
                if (isOpen) picture()
                Thread.sleep(5)
            }
            look(List(12) { n ->
                rule.waitForIdle()
                picture("$name${'a' + n}").also { rule.mainClock.advanceTimeBy(300) }
            })
            rule.mainClock.autoAdvance = true
        }
    }

    private fun burned(pictures: List<Bitmap>) {
        val fires = pictures.map { it.fire() }
        assertTrue("no fire: $fires", fires.count { it > 300 } >= 3)
        assertEquals("still burning: $fires", 0, fires.last())
    }

    @Test
    fun theCardBurnsOnTheBoard() = inTheApp("board", isOpen = false, look = ::burned)

    @Test
    fun theCardBurnsWhenTheAlarmComesEarly() = inTheApp("alarm", isOpen = false, alarm = true, look = ::burned)

    @Test
    fun theOpenNoteBurnsAwayOverTheBoard() = inTheApp("page", isOpen = true) { pictures ->
        burned(pictures)
        assertTrue(isThere("New note"))
        val paper = pictures.first().getPixel(400, 1200)
        val behind = pictures.last().getPixel(400, 1200)
        assertTrue("the page did not go", paper != behind)
        assertTrue(
            "the board was not behind the fire",
            pictures.any { it.fire() > 300 && it.getPixel(60, 1500) == pictures.last().getPixel(60, 1500) }
        )
    }
}
