package xyz.liecosys.papertabs.ui

import android.content.Context
import android.system.ErrnoException
import android.system.OsConstants
import androidx.biometric.BiometricPrompt
import androidx.test.core.app.ApplicationProvider
import java.io.FileNotFoundException
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.security.WrongPassphraseException
import xyz.liecosys.papertabs.ui.components.PlainProblem
import xyz.liecosys.papertabs.ui.components.plainError
import xyz.liecosys.papertabs.ui.editor.NoteCount
import xyz.liecosys.papertabs.ui.security.OwnerCheck

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en")
class WordsTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun say(problem: Throwable) = plainError(context.resources, problem)

    @Test
    fun everyErrorBecomesAPlainSentence() {
        val full = IOException("write failed", ErrnoException("write", OsConstants.ENOSPC))
        assertEquals("Your phone is full. Free up some space and try again.", say(full))
        assertEquals("Your phone is full. Free up some space and try again.", say(PlainProblem("Not saved", full)))
        assertEquals(
            "That passphrase doesn't open this backup. Check it and try again.",
            say(WrongPassphraseException(IOException("mac check failed")))
        )
        assertEquals("Couldn't open that file. Choose another one.", say(FileNotFoundException("/data/x: open failed: ENOENT")))
        assertEquals("Couldn't open that file. Choose another one.", say(SecurityException("Permission Denial")))
        assertEquals("Something went wrong. Try again.", say(NullPointerException("null cannot be cast")))
        assertEquals("Our own words", say(PlainProblem("Our own words")))
    }

    @Test
    fun oldWordsAreGone() {
        val old = Regex(
            "Recently Deleted|[Pp]urge|[Vv]ault|\\bPIN or\\b|[Bb]iometric|PaperTab\\b|[Cc]ould not|[Uu]nable to|[Ff]ailed to|\\.\\.\\.|cannot"
        )
        val texts = R.string::class.java.fields
            .filter { it.name.none(Char::isUpperCase) }
            .map { it.name to context.getString(it.getInt(null)) }
            .filter { (name, _) ->
                context.resources.getResourceName(R.string::class.java.getField(name).getInt(null)).startsWith("xyz.liecosys")
            }
        assertTrue(texts.size > 300)
        val ours = texts.filter { (name, text) ->
            old.containsMatchIn(text) && !name.startsWith("abc_") && !name.startsWith("m3") && !name.startsWith("mc")
        }
        assertEquals(emptyList<Pair<String, String>>(), ours)
    }

    @Test
    fun oneNoteIsNotOneNotes() {
        fun said(id: Int, count: Int) = context.resources.getQuantityString(id, count, count)
        assertEquals("Moved 1 note to Trash", said(R.plurals.moved_to_trash_count, 1))
        assertEquals("Moved 2 notes to Trash", said(R.plurals.moved_to_trash_count, 2))
        assertEquals("Pinned 1 note", said(R.plurals.pinned_notes, 1))
    }

    @Test
    fun leavingThePromptSaysNothing() {
        fun said(code: Int) = OwnerCheck.errorMessage(context, code, "")
        assertNull(said(BiometricPrompt.ERROR_USER_CANCELED))
        assertNull(said(BiometricPrompt.ERROR_NEGATIVE_BUTTON))
        assertNotNull(said(BiometricPrompt.ERROR_LOCKOUT))
    }

    @Test
    fun charactersAndWordsAreCountedTheWayPeopleDo() {
        assertEquals(1, NoteCount.characters("", listOf("\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67")))
        assertEquals(0, NoteCount.words("", listOf("\uD83D\uDE00 - \u2026")))
        assertEquals(2, NoteCount.characters("\u06A9\u0650\u062A\u064E", emptyList()))
        assertEquals(1, NoteCount.words("\u06A9\u0650\u062A\u064E\u0627\u0628", emptyList()))
        assertTrue(NoteCount.words("\u6211\u4EEC\u660E\u5929\u53BB\u5317\u4EAC", emptyList()) in 3..6)
        assertEquals(4, NoteCount.words("Don't forget", listOf("the milk", "")))
    }
}
