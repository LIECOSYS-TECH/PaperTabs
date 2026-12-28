// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.security

import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteEntity
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import android.app.Application

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class BackupCryptoManagerTest {

    private val passphrase = "correct horse battery staple"

    private fun sampleNotes(): List<NoteWithLines> {
        val note = NoteEntity(
            id = 1L,
            title = "Groceries",
            colorHex = PaperPalette.DefaultColorHex,
            isPinned = true,
            isLocked = true,
            folderId = 7L,
            reminderAt = 1_900_000_000_000L,
            reminderRepeat = "DAILY",
            destructAt = 1_950_000_000_000L,
            destructNotifyMinutes = 30,
            createdAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_100_000L
        )
        val lines = listOf(
            NoteLineEntity(id = 1, noteId = 1, text = "Milk", lineType = NoteLineEntity.TYPE_CHECKBOX, isChecklist = true, isChecked = true, lineOrder = 0),
            NoteLineEntity(id = 2, noteId = 1, text = "Eggs \u00e9\u00e8 \uD83D\uDE00", lineType = NoteLineEntity.TYPE_BULLET, lineOrder = 1),
            NoteLineEntity(id = 3, noteId = 1, text = "Plain", lineType = NoteLineEntity.TYPE_TEXT, lineOrder = 2)
        )
        return listOf(NoteWithLines(note, lines))
    }

    private val folders = listOf(
        FolderEntity(id = 7L, name = "Home", parentId = null, sortOrder = 0, createdAt = 1_700_000_000_000L),
        FolderEntity(id = 8L, name = "Kitchen", parentId = 7L, sortOrder = 1, createdAt = 1_700_000_000_001L)
    )

    private val settings = BackupSettingsDto(
        boardOptions = listOf("speed", "whole_lines"),
        fontStyle = "CAVEAT",
        themeMode = "DARK",
        appLockEnabled = true,
        trashRetentionDays = 30,
        isListView = true
    )

    private fun encrypt(pass: String = passphrase): ByteArray =
        BackupCryptoManager.encryptBackup(sampleNotes(), pass, folders, settings)

    @Test
    fun roundTrip_preservesNotesFoldersAndSettings() {
        val payload = BackupCryptoManager.decryptBackupWithFolders(encrypt(), passphrase)

        assertEquals(1, payload.notes.size)
        val note = payload.notes.single()
        assertEquals("Groceries", note.title)
        assertEquals(PaperPalette.DefaultColorHex, note.colorHex)
        assertTrue(note.isPinned)
        assertTrue(note.isLocked)
        assertEquals(7L, note.folderId)
        assertEquals(1_900_000_000_000L, note.reminderAt)
        assertEquals("DAILY", note.reminderRepeat)
        assertEquals(1_950_000_000_000L, note.destructAt)
        assertEquals(30, note.destructNotifyMinutes)
        assertEquals(listOf("Milk", "Eggs \u00e9\u00e8 \uD83D\uDE00", "Plain"), note.lines.map { it.text })
        assertEquals(
            listOf(NoteLineEntity.TYPE_CHECKBOX, NoteLineEntity.TYPE_BULLET, NoteLineEntity.TYPE_TEXT),
            note.lines.map { it.lineType }
        )
        assertTrue(note.lines[0].isChecked)

        assertEquals(listOf("Home", "Kitchen"), payload.folders.map { it.name })
        assertEquals(7L, payload.folders[1].parentId)

        val restored = payload.settings
        assertNotNull(restored)
        assertEquals("CAVEAT", restored!!.fontStyle)
        assertEquals("DARK", restored.themeMode)
        assertEquals(true, restored.appLockEnabled)
        assertEquals(30, restored.trashRetentionDays)
        assertEquals(true, restored.isListView)
        assertEquals(listOf("speed", "whole_lines"), restored.boardOptions)
    }

    @Test
    fun output_startsWithMagicHeader() {
        val blob = encrypt()
        assertEquals("SNBK2", String(blob.copyOfRange(0, 5), Charsets.US_ASCII))
    }

    @Test
    fun sameInput_producesDifferentCiphertexts() {
        val a = encrypt()
        val b = encrypt()
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun plaintextIsNotVisibleInOutput() {
        val blob = encrypt()
        val asText = String(blob, Charsets.ISO_8859_1)
        assertFalse(asText.contains("Groceries"))
        assertFalse(asText.contains("Milk"))
    }

    @Test
    fun wrongPassphrase_isRejected() {
        val blob = encrypt()
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoManager.decryptBackupWithFolders(blob, "a completely different passphrase")
        }
    }

    @Test
    fun tamperedCiphertext_isRejected() {
        val blob = encrypt()
        val tampered = blob.copyOf()
        tampered[tampered.size - 1] = (tampered[tampered.size - 1].toInt() xor 0x01).toByte()
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoManager.decryptBackupWithFolders(tampered, passphrase)
        }

        val tamperedMiddle = blob.copyOf()
        val mid = tamperedMiddle.size / 2
        tamperedMiddle[mid] = (tamperedMiddle[mid].toInt() xor 0x80).toByte()
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoManager.decryptBackupWithFolders(tamperedMiddle, passphrase)
        }
    }

    @Test
    fun tamperedHeader_isRejected() {
        val blob = encrypt()
        val tampered = blob.copyOf()
        val firstOfNonce = "SNBK2".length + 7 + 16
        tampered[firstOfNonce] = (tampered[firstOfNonce].toInt() xor 0x01).toByte()
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoManager.decryptBackupWithFolders(tampered, passphrase)
        }
    }

    @Test
    fun garbageInput_isRejected() {
        val garbage = ByteArray(256) { it.toByte() }
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoManager.decryptBackupWithFolders(garbage, passphrase)
        }
    }

    @Test
    fun truncatedInput_isRejected() {
        val blob = encrypt()
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoManager.decryptBackupWithFolders(blob.copyOf(20), passphrase)
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoManager.decryptBackupWithFolders(blob.copyOf(blob.size - 10), passphrase)
        }
    }

    @Test
    fun emptyInput_isRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupCryptoManager.decryptBackupWithFolders(ByteArray(0), passphrase)
        }
    }

    @Test
    fun shortPassphrase_isRejectedOnExport() {
        val eleven = "a".repeat(11)
        assertThrows(IllegalArgumentException::class.java) { encrypt(eleven) }
    }

    @Test
    fun twelveCharacterPassphrase_isAccepted() {
        val twelve = "abcdefghijkl"
        val payload = BackupCryptoManager.decryptBackupWithFolders(encrypt(twelve), twelve)
        assertEquals(1, payload.notes.size)
    }

    @Test
    fun minimumPassphraseLength_isTwelve() {
        assertEquals(12, BackupCryptoManager.MIN_PASSPHRASE_LENGTH)
    }

    @Test
    fun passphrase_isNfkcNormalized() {
        val fullWidth = "\uFF50\uFF41\uFF53\uFF53\uFF57\uFF4F\uFF52\uFF44\uFF11\uFF12\uFF13\uFF14"
        val ascii = "password1234"
        assertEquals(ascii, BackupCryptoManager.normalizePassphrase(fullWidth))
        val payload = BackupCryptoManager.decryptBackupWithFolders(encrypt(fullWidth), ascii)
        assertEquals("Groceries", payload.notes.single().title)
    }

    @Test
    fun unknownColorAndLineType_fallBackToSafeDefaults() {
        val notes = listOf(
            NoteWithLines(
                NoteEntity(id = 2L, title = "Odd", colorHex = "#123456"),
                listOf(NoteLineEntity(id = 9, noteId = 2, text = "x", lineType = "NOT_A_TYPE"))
            )
        )
        val blob = BackupCryptoManager.encryptBackup(notes, passphrase, emptyList(), null)
        val note = BackupCryptoManager.decryptBackupWithFolders(blob, passphrase).notes.single()
        assertEquals(PaperPalette.DefaultColorHex, note.colorHex)
        assertEquals(NoteLineEntity.TYPE_TEXT, note.lines.single().lineType)
    }

    @Test
    fun aSpaceAtTheEndIsForgivenOnRestoreButStillCounts() {
        assertEquals(1, BackupCryptoManager.decryptTypedPassphrase(encrypt(), "$passphrase ").notes.size)
        val withSpace = encrypt("$passphrase ")
        assertEquals(1, BackupCryptoManager.decryptTypedPassphrase(withSpace, "$passphrase ").notes.size)
        assertThrows(Exception::class.java) { BackupCryptoManager.decryptTypedPassphrase(withSpace, passphrase) }
    }

    @Test
    fun emptyBackup_roundTrips() {
        val blob = BackupCryptoManager.encryptBackup(emptyList(), passphrase, emptyList(), null)
        val payload = BackupCryptoManager.decryptBackupWithFolders(blob, passphrase)
        assertTrue(payload.notes.isEmpty())
        assertTrue(payload.folders.isEmpty())
        assertArrayEquals(emptyArray<Any>(), payload.notes.toTypedArray())
    }

    @Test
    fun normalizeFolders_putsParentsFirst_andFlattensDeepNesting() {
        val input = listOf(
            BackupFolderDto(id = 3, name = "Grandchild", parentId = 2),
            BackupFolderDto(id = 2, name = "Child", parentId = 1),
            BackupFolderDto(id = 1, name = "Root", parentId = null)
        )
        val result = BackupCryptoManager.normalizeFolders(input)
        assertEquals(1L, result.first().id)
        assertEquals(null, result.first().parentId)
        val byId = result.associateBy { it.id }
        assertEquals(setOf(1L, 2L, 3L), byId.keys)
        assertEquals(1L, byId.getValue(2L).parentId)
        assertEquals(1L, byId.getValue(3L).parentId)
    }

    @Test
    fun normalizeFolders_handlesMissingParentsCyclesAndDuplicates() {
        val input = listOf(
            BackupFolderDto(id = 10, name = "Orphan", parentId = 999),
            BackupFolderDto(id = 20, name = "A", parentId = 21),
            BackupFolderDto(id = 21, name = "B", parentId = 20),
            BackupFolderDto(id = 30, name = "Self", parentId = 30),
            BackupFolderDto(id = 10, name = "Duplicate", parentId = null)
        )
        val result = BackupCryptoManager.normalizeFolders(input)
        assertEquals(listOf(10L, 20L, 21L, 30L), result.map { it.id })
        assertTrue(result.all { it.parentId == null })
        assertEquals("Orphan", result.first { it.id == 10L }.name)
    }

    @Test
    fun export_rejectsOversizedTitleLineAndFolderName() {
        val longTitle = NoteWithLines(
            NoteEntity(id = 1L, title = "t".repeat(TextLimits.TITLE + 1), colorHex = PaperPalette.DefaultColorHex),
            emptyList()
        )
        assertThrows(TooLongForBackup::class.java) {
            BackupCryptoManager.encryptBackup(listOf(longTitle), passphrase, emptyList(), null)
        }

        val longLine = NoteWithLines(
            NoteEntity(id = 2L, title = "ok", colorHex = PaperPalette.DefaultColorHex),
            listOf(NoteLineEntity(id = 1, noteId = 2, text = "x".repeat(TextLimits.LINE + 1)))
        )
        assertThrows(TooLongForBackup::class.java) {
            BackupCryptoManager.encryptBackup(listOf(longLine), passphrase, emptyList(), null)
        }

        val longFolder = listOf(
            FolderEntity(id = 1L, name = "f".repeat(TextLimits.FOLDER + 1), parentId = null, sortOrder = 0, createdAt = 0L)
        )
        assertThrows(TooLongForBackup::class.java) {
            BackupCryptoManager.encryptBackup(emptyList(), passphrase, longFolder, null)
        }
    }

    @Test
    fun export_writesFoldersParentsFirst() {
        val outOfOrder = listOf(
            FolderEntity(id = 2L, name = "Child", parentId = 1L, sortOrder = 1, createdAt = 0L),
            FolderEntity(id = 1L, name = "Root", parentId = null, sortOrder = 0, createdAt = 0L)
        )
        val blob = BackupCryptoManager.encryptBackup(emptyList(), passphrase, outOfOrder, null)
        val payload = BackupCryptoManager.decryptBackupWithFolders(blob, passphrase)
        assertEquals(listOf("Root", "Child"), payload.folders.map { it.name })
        assertEquals(1L, payload.folders[1].parentId)
    }
}
