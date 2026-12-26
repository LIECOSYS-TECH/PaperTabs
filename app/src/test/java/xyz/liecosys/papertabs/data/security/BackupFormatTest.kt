// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.security

import android.app.Application
import java.security.MessageDigest
import java.util.Random
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import xyz.liecosys.papertabs.data.local.NoteLineEntity

private const val PASSPHRASE = "correct horse battery staple"
private const val SALT_AT = 5
private const val NONCE_1_AT = SALT_AT + 16
private const val NONCE_2_AT = NONCE_1_AT + 24
private const val BODY_AT = NONCE_2_AT + 12

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BackupFormatTest {
    private val golden: ByteArray by lazy { checkNotNull(javaClass.getResourceAsStream("/backup-v3.ptabs")).use { it.readBytes() } }

    private fun open(blob: ByteArray, passphrase: String = PASSPHRASE) = BackupCryptoManager.decryptBackupWithFolders(blob, passphrase)

    private fun refuses(what: String, blob: ByteArray, passphrase: String = PASSPHRASE) {
        val problem = runCatching { open(blob, passphrase) }.exceptionOrNull()
        assertTrue("$what: $problem", problem is IllegalArgumentException)
    }

    private fun ByteArray.flipped(at: Int, bit: Int = 0) = copyOf().also { it[at] = (it[at].toInt() xor (1 shl bit)).toByte() }

    @Test
    fun aBackupOfVersionThreeOpensForever() {
        val backup = open(golden)
        assertEquals(listOf("Home" to null, "Kitchen" to 7L), backup.folders.map { it.name to it.parentId })
        assertEquals(listOf("Groceries", "", "Private"), backup.notes.map { it.title })
        val first = backup.notes[0]
        assertEquals(listOf("Milk", "Eggs \u00e9 \uD83D\uDE00", "\u062F\u0648\u062F\u06BE", "Plain"), first.lines.map { it.text })
        assertEquals(
            listOf(NoteLineEntity.TYPE_CHECKBOX, NoteLineEntity.TYPE_BULLET, NoteLineEntity.TYPE_NUMBER, NoteLineEntity.TYPE_TEXT),
            first.lines.map { it.lineType }
        )
        assertTrue(first.isPinned && first.lines[0].isChecked)
        assertEquals(8L, first.folderId)
        assertEquals(1_900_000_000_000L, first.reminderAt)
        assertEquals("DAILY", first.reminderRepeat)
        assertEquals(1_950_000_000_000L, first.destructAt)
        assertEquals(30, first.destructNotifyMinutes)
        assertEquals(1_700_000_000_000L to 1_700_000_100_000L, first.createdAt to first.updatedAt)
        assertTrue(backup.notes[2].isLocked)
        assertEquals("DARK", backup.settings?.themeMode)
        assertEquals(30, backup.settings?.trashRetentionDays)
    }

    @Test
    fun oneChangedBitAnywhereInTheHeaderIsRefused() {
        val places = (0 until SALT_AT).toList() + listOf(SALT_AT, NONCE_1_AT - 1, NONCE_1_AT, NONCE_2_AT - 1, NONCE_2_AT, BODY_AT - 1)
        places.forEach { refuses("byte $it", golden.flipped(it, it % 8)) }
    }

    @Test
    fun aCutFileIsRefused() {
        listOf(0, 1, 5, BODY_AT, BODY_AT + 16, BODY_AT + 33, golden.size / 2, golden.size - 1).forEach { refuses("$it bytes", golden.copyOf(it)) }
        refuses("one byte more", golden + 0)
    }

    @Test
    fun randomDamageIsRefused() {
        val random = Random(20261226)
        repeat(12) {
            val at = BODY_AT + random.nextInt(golden.size - BODY_AT)
            refuses("byte $at", golden.flipped(at, random.nextInt(8)))
        }
    }

    @Test
    fun aFileThatIsTooLargeIsRefusedBeforeTheSlowPart() {
        refuses("too large", golden.copyOf(BackupCryptoManager.MAX_BACKUP_BYTES + 1))
    }

    @Test
    fun theWrongPassphraseSaysSo() {
        assertThrows(WrongPassphraseException::class.java) { open(golden, "correct horse battery stapler") }
    }

    @Test
    fun bothUnicodeFormsOfAPassphraseOpenTheSameFile() {
        val blob = BackupCryptoManager.encryptBackup(emptyList(), "caf\u00e9 caf\u00e9 caf\u00e9", emptyList(), null)
        open(blob, "cafe\u0301 cafe\u0301 cafe\u0301")
    }

    private fun sealed(content: String): ByteArray {
        val salt = ByteArray(16) { 1 }
        val nonce1 = ByteArray(24) { 2 }
        val nonce2 = ByteArray(12) { 3 }
        val magic = "SNBK1".toByteArray()
        val keys = ByteArray(64)
        Argon2BytesGenerator().apply {
            init(
                Argon2Parameters.Builder(Argon2Parameters.ARGON2_id).withVersion(Argon2Parameters.ARGON2_VERSION_13)
                    .withSalt(salt).withMemoryAsKB(65536).withIterations(3).withParallelism(1).build()
            )
        }.generateBytes(PASSPHRASE.toByteArray(), keys)
        fun call(name: String, vararg parts: ByteArray) = BackupCryptoManager::class.java
            .getDeclaredMethod(name, *Array(parts.size) { ByteArray::class.java }).apply { isAccessible = true }
            .invoke(BackupCryptoManager, *parts) as ByteArray
        val inner = call("xchacha20Poly1305Encrypt", keys.copyOf(32), nonce1, content.toByteArray(), magic)
        return magic + salt + nonce1 + nonce2 + call("aesGcmEncrypt", keys.copyOfRange(32, 64), nonce2, inner, magic + salt + nonce1)
    }

    @Test
    fun brokenOrForeignContentIsRefused() {
        assertEquals(0, open(sealed("""{"format":"papertabs-offline-backup","version":3,"notes":[]}""")).notes.size)
        refuses("not json", sealed("not json at all"))
        refuses("cut json", sealed("""{"version":3,"notes":[{"title":"""))
        refuses("no notes", sealed("""{"version":3}"""))
        refuses("notes is text", sealed("""{"version":3,"notes":"x"}"""))
        refuses("another app", sealed("""{"format":"something-else","version":3,"notes":[]}"""))
        assertThrows(NewerBackupException::class.java) { open(sealed("""{"version":7,"notes":[]}""")) }
    }

    @Test
    fun strangeTimesAndFoldersWithoutANumberAreRepaired() {
        val far = Long.MAX_VALUE
        val backup = open(sealed(
            """{"version":3,"notes":[{"title":"a","colorHex":"#CBE1F5","createdAt":-5,"updatedAt":$far,"destructAt":5,"destructNotifyMinutes":-9,"lines":[]}],""" +
                """"folders":[{"name":"One"},{"name":"Two","createdAt":$far}]}"""
        ))
        val latest = System.currentTimeMillis() + 25 * 60 * 60 * 1000L
        val note = backup.notes.single()
        assertEquals(0L, note.createdAt)
        assertEquals(0, note.destructNotifyMinutes)
        assertTrue(note.updatedAt < latest)
        assertEquals(listOf("One", "Two"), BackupCryptoManager.normalizeFolders(backup.folders).map { it.name })
        assertTrue(backup.folders.all { it.createdAt < latest })
    }

    private val newer: ByteArray by lazy { checkNotNull(javaClass.getResourceAsStream("/backup-v4.ptabs")).use { it.readBytes() } }

    @Test
    fun aBackupOfVersionFourOpensForeverWithItsIds() {
        val backup = open(newer)
        assertEquals(listOf("00000000-0000-4000-8000-000000000007"), backup.folders.map { it.uuid })
        val note = backup.notes.single()
        assertEquals("Groceries", note.title)
        assertEquals("00000000-0000-4000-8000-000000000001", note.uuid)
        assertEquals(listOf("00000000-0000-4000-8000-00000000000b", null), note.lines.map { it.uuid })
        assertEquals(listOf("Milk", "Eggs"), note.lines.map { it.text })
    }

    @Test
    fun theWholeNewHeaderIsProtected() {
        listOf(0, 4, 5, 9, 10, 11, 12, 27, 28, 51, 52, 63).forEach { refuses("byte $it", newer.flipped(it, if (it == 9) 3 else 0)) }
    }

    private fun asking(memoryKib: Int, rounds: Int, lanes: Int, format: Int = 2) = newer.copyOf().also { blob ->
        java.nio.ByteBuffer.wrap(blob, 5, 7).put(format.toByte()).putInt(memoryKib).put(rounds.toByte()).put(lanes.toByte())
    }

    @Test
    fun aHostileFileCannotAskForTooMuch() {
        val started = System.nanoTime()
        refuses("memory", asking(256 * 1024 + 1, 3, 1))
        refuses("negative memory", asking(-1, 3, 1))
        refuses("no memory", asking(0, 3, 1))
        refuses("rounds", asking(65_536, 11, 1))
        refuses("no rounds", asking(65_536, 0, 1))
        refuses("lanes", asking(65_536, 3, 5))
        refuses("no lanes", asking(65_536, 3, 0))
        assertTrue(System.nanoTime() - started < 2_000_000_000L)
        assertThrows(NewerBackupException::class.java) { open(asking(65_536, 3, 1, format = 3)) }
    }

    @Test
    fun theGoldenFilesWereNeverReplaced() {
        fun sumOf(file: ByteArray) = MessageDigest.getInstance("SHA-256").digest(file).joinToString("") { "%02x".format(it) }
        assertEquals("b5b1ff563428acbd2658abfaae50378faa2256766f2174157adcf06bc3cb4972", sumOf(golden))
        assertEquals("955bd37eeba92b26bceec515075a0763cd085f603a34a01f1793ba4ac9dd5908", sumOf(newer))
    }
}
