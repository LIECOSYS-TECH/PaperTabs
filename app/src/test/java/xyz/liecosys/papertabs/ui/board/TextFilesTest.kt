// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.app.Application
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.InputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.R

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class TextFilesTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()

    private class Endless : InputStream() {
        var given = 0L
        override fun read(): Int = 'a'.code.also { given++ }
        override fun read(into: ByteArray, from: Int, count: Int): Int {
            into.fill('a'.code.toByte(), from, from + count)
            given += count
            return count
        }
    }

    private fun read(name: String, content: InputStream): Result<TextFile> {
        val uri = Uri.parse("content://files/$name")
        shadowOf(app.contentResolver).registerInputStream(uri, content)
        return readTextFile(app, uri)
    }

    private fun read(name: String, content: ByteArray) = read(name, content.inputStream())

    private fun says(message: Int, result: Result<TextFile>) = assertEquals(app.getString(message), result.exceptionOrNull()?.message)

    @Test
    fun plainTextAndMarkdownAreRead() {
        assertEquals(TextFile("list.txt", "milk\neggs"), read("list.txt", "milk\neggs".toByteArray()).getOrThrow())
        assertEquals("# Title", read("list.MD", "# Title".toByteArray()).getOrThrow().text)
    }

    @Test
    fun aFileThatNeverEndsStopsAtTheLimit() {
        val source = Endless()
        says(R.string.file_too_large, read("endless.txt", source))
        assertTrue("${source.given}", source.given < 2 * 1024 * 1024)
    }

    @Test
    fun theLimitIsExact() {
        assertEquals(512 * 1024, read("full.txt", ByteArray(512 * 1024) { 'a'.code.toByte() }).getOrThrow().text.length)
        says(R.string.file_too_large, read("more.txt", ByteArray(512 * 1024 + 1) { 'a'.code.toByte() }))
    }

    @Test
    fun whatIsNotTextIsRefused() {
        says(R.string.file_not_text, read("latin.txt", byteArrayOf(0x63, 0x61, 0x66, 0xE9.toByte())))
        says(R.string.file_not_text, read("zero.txt", byteArrayOf(0x61, 0, 0x62)))
        says(R.string.file_wrong_kind, read("photo.jpg", "text".toByteArray()))
        assertNull(decodeSafePlainText(ByteArray(40) { 1 }))
    }

    @Test
    fun hiddenDirectionSignsDoNotGetIn() {
        val text = read("trick.txt", "abc\u202Etxt.exe\u2066x\u2069".toByteArray()).getOrThrow().text
        assertTrue(text, text.none { it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' })
        assertTrue(text.startsWith("abc"))
    }

    @Test
    fun onlyFilesFromOtherAppsAreRead() {
        says(R.string.file_unreadable, readTextFile(app, Uri.parse("file:///data/secret.txt")))
        says(R.string.file_unreadable, readTextFile(app, Uri.parse("content://${app.packageName}.files/secret.txt")))
    }
}
