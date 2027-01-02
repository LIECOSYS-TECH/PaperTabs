// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.security

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.modes.XChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.crypto.params.KeyParameter
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines

object BackupCipher {
    const val LARGEST_PICTURES = 2L * 1024 * 1024 * 1024

    private val MAGIC_1 = "SNBK1".toByteArray(StandardCharsets.US_ASCII)
    private val MAGIC_2 = "SNBK2".toByteArray(StandardCharsets.US_ASCII)
    private val MAGIC_3 = "SNBK3".toByteArray(StandardCharsets.US_ASCII)
    private const val FORMAT_2: Byte = 2
    private const val SALT_LEN = 16
    private const val XCHACHA_NONCE_LEN = 24
    private const val AES_GCM_NONCE_LEN = 12
    private const val TAG_BITS = 128
    private const val LENGTH_LEN = 4
    private const val HEADER_LEN_3 = 5 + 7 + 16 + 24 + 12
    private val FirstKeySettings = KeySettings(memoryKib = 65_536, rounds = 3, lanes = 1)
    private val OwnKeySettings = KeySettings(memoryKib = 65_536, rounds = 3, lanes = 1)
    private const val MOST_MEMORY_KIB = 256 * 1024
    private const val MOST_ROUNDS = 10
    private const val MOST_LANES = 4
    private const val SETTINGS_LEN = 1 + 4 + 1 + 1

    const val MIN_PASSPHRASE_LENGTH = 12
    const val MAX_BACKUP_BYTES = 64 * 1024 * 1024
    const val MAX_BACKUP_NOTES = 20_000
    const val MAX_FOLDERS = 10_000
    val HEADER_BYTES = MAGIC_1.size

    private class KeySettings(val memoryKib: Int, val rounds: Int, val lanes: Int)

    private class Header(
        val keys: KeySettings,
        val salt: ByteArray,
        val nonce1: ByteArray,
        val nonce2: ByteArray,
        val outerAad: ByteArray,
        val innerAad: ByteArray,
        val size: Int
    )

    private class Seal(val header: ByteArray, val salt: ByteArray, val nonce1: ByteArray, val nonce2: ByteArray)

    private class KeyPair(val first: ByteArray, val second: ByteArray) {
        inline fun <T> use(act: (KeyPair) -> T): T = try {
            act(this)
        } finally {
            first.fill(0)
            second.fill(0)
        }
    }

    fun startsLikeBackup(start: ByteArray): Boolean =
        start.contentEquals(MAGIC_3) || start.contentEquals(MAGIC_2) || start.contentEquals(MAGIC_1)

    fun readHead(from: InputStream): ByteArray? {
        val magic = from.readNBytes(MAGIC_3.size)
        if (!magic.contentEquals(MAGIC_3)) {
            val whole = magic + from.readNBytes(MAX_BACKUP_BYTES + 1 - magic.size)
            return whole.takeIf { it.size <= MAX_BACKUP_BYTES }
        }
        val start = from.readNBytes(HEADER_LEN_3 - magic.size + LENGTH_LEN)
        require(start.size == HEADER_LEN_3 - magic.size + LENGTH_LEN) { "Invalid or corrupted backup file." }
        val length = ByteBuffer.wrap(start, start.size - LENGTH_LEN, LENGTH_LEN).getInt()
        if (length !in 1..MAX_BACKUP_BYTES) return null
        val body = from.readNBytes(length)
        require(body.size == length) { "Invalid or corrupted backup file." }
        return magic + start + body
    }

    private fun validateForExport(
        notes: List<NoteWithLines>,
        folders: List<FolderEntity>
    ) {
        require(notes.size <= MAX_BACKUP_NOTES) {
            "Too many notes to back up in one file (max $MAX_BACKUP_NOTES)."
        }
        require(folders.size <= MAX_FOLDERS) {
            "Too many folders to back up in one file (max $MAX_FOLDERS)."
        }
        folders.firstOrNull { it.name.length > TextLimits.FOLDER }?.let { throw TooLongForBackup(folderId = it.id, name = it.name) }
        notes.firstOrNull { item ->
            item.note.title.length > TextLimits.TITLE ||
                item.lines.size > TextLimits.LINES ||
                item.lines.any { it.text.length > TextLimits.LINE }
        }?.let { throw TooLongForBackup(noteId = it.note.id, name = it.note.title, isLocked = it.note.isLocked) }
    }

    fun normalizePassphrase(passphrase: String): String =
        Normalizer.normalize(passphrase, Normalizer.Form.NFKC)

    fun encrypt(
        notes: List<NoteWithLines>,
        passphrase: String,
        folders: List<FolderEntity> = emptyList(),
        settings: BackupSettings? = null,
        blobs: List<BackupBlob> = emptyList()
    ): ByteArray {
        val normalized = normalizePassphrase(passphrase)
        require(normalized.length >= MIN_PASSPHRASE_LENGTH) { "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters." }
        validateForExport(notes, folders)
        val plaintext = BackupJson.write(notes, folders, settings, blobs)
        val seal = newSeal(if (blobs.isEmpty()) MAGIC_2 else MAGIC_3)
        try {
            return keysFrom(normalized, seal.salt, OwnKeySettings).use { keys ->
                val locked = wrap(plaintext, seal, keys)
                val file = if (blobs.isEmpty()) seal.header + locked else seal.header + ByteBuffer.allocate(LENGTH_LEN).putInt(locked.size)
                    .array() + locked
                check(file.size <= MAX_BACKUP_BYTES) { "This backup would be too large (max ${MAX_BACKUP_BYTES / (1024 * 1024)} MB)." }
                checkItOpens(file.copyOfRange(file.size - locked.size, file.size), plaintext, seal, keys)
                file
            }
        } finally {
            plaintext.fill(0)
        }
    }

    private fun wrap(plaintext: ByteArray, seal: Seal, keys: KeyPair): ByteArray {
        val inner = xchacha20Poly1305Encrypt(keys.first, seal.nonce1, plaintext, seal.header)
        try {
            return aesGcmEncrypt(keys.second, seal.nonce2, inner, seal.header)
        } finally {
            inner.fill(0)
        }
    }

    private fun checkItOpens(stored: ByteArray, plaintext: ByteArray, seal: Seal, keys: KeyPair) {
        val inner = aesGcmDecrypt(keys.second, seal.nonce2, stored, seal.header)
        val readBack = xchacha20Poly1305Decrypt(keys.first, seal.nonce1, inner, seal.header)
        val isSame = readBack.contentEquals(plaintext)
        inner.fill(0)
        readBack.fill(0)
        check(isSame) { "The backup could not be verified." }
    }

    private fun newSeal(head: ByteArray): Seal {
        val rng = SecureRandom()
        val salt = ByteArray(SALT_LEN).also(rng::nextBytes)
        val nonce1 = ByteArray(XCHACHA_NONCE_LEN).also(rng::nextBytes)
        val nonce2 = ByteArray(AES_GCM_NONCE_LEN).also(rng::nextBytes)
        val settings = ByteBuffer.allocate(SETTINGS_LEN)
            .put(FORMAT_2).putInt(OwnKeySettings.memoryKib).put(OwnKeySettings.rounds.toByte()).put(OwnKeySettings.lanes.toByte())
            .array()
        return Seal(head + settings + salt + nonce1 + nonce2, salt, nonce1, nonce2)
    }

    private fun keysFrom(normalized: String, salt: ByteArray, settings: KeySettings): KeyPair {
        val derived = deriveKeys(normalized, salt, settings)
        return KeyPair(derived.copyOfRange(0, 32), derived.copyOfRange(32, 64)).also { derived.fill(0) }
    }

    internal fun lock(head: ByteArray, plain: ByteArray, passphrase: String): ByteArray {
        val normalized = normalizePassphrase(passphrase)
        require(normalized.isNotEmpty())
        val seal = newSeal(head)
        return keysFrom(normalized, seal.salt, OwnKeySettings).use { seal.header + wrap(plain, seal, it) }
    }

    internal fun unlock(file: ByteArray, headSize: Int, passphrase: String): ByteArray {
        val size = headSize + SETTINGS_LEN + SALT_LEN + XCHACHA_NONCE_LEN + AES_GCM_NONCE_LEN
        require(file.size > size + 32) { "Invalid or corrupted file." }
        val keys = readKeySettings(ByteBuffer.wrap(file, headSize, SETTINGS_LEN))
        val whole = file.copyOf(size)
        val salt = whole.copyOfRange(headSize + SETTINGS_LEN, headSize + SETTINGS_LEN + SALT_LEN)
        val nonce1 = whole.copyOfRange(headSize + SETTINGS_LEN + SALT_LEN, size - AES_GCM_NONCE_LEN)
        val nonce2 = whole.copyOfRange(size - AES_GCM_NONCE_LEN, size)
        try {
            return keysFrom(normalizePassphrase(passphrase), salt, keys).use {
                xchacha20Poly1305Decrypt(
                    it.first,
                    nonce1,
                    aesGcmDecrypt(it.second, nonce2, file.copyOfRange(size, file.size), whole),
                    whole
                )
            }
        } catch (e: GeneralSecurityException) {
            throw WrongPassphraseException(e)
        } catch (e: InvalidCipherTextException) {
            throw WrongPassphraseException(e)
        }
    }

    fun decryptTyped(blob: ByteArray, passphrase: String): BackupPayload =
        runCatching { decrypt(blob, passphrase) }.getOrElse { problem ->
            val trimmed = passphrase.trim()
            if (trimmed == passphrase) throw problem
            runCatching { decrypt(blob, trimmed) }.getOrElse { throw problem }
        }

    fun decrypt(blob: ByteArray, passphrase: String): BackupPayload {
        require(blob.size <= MAX_BACKUP_BYTES) { "Backup file is too large (max ${MAX_BACKUP_BYTES / (1024 * 1024)} MB)." }
        val header = readHeader(blob)
        require(blob.size > header.size + 32) { "Invalid or corrupted backup file." }
        val isLong = blob.copyOf(MAGIC_3.size).contentEquals(MAGIC_3)
        val locked = blob.copyOfRange(header.size + if (isLong) LENGTH_LEN else 0, blob.size)
        var inner: ByteArray? = null
        var plaintext: ByteArray? = null
        return keysFrom(normalizePassphrase(passphrase), header.salt, header.keys).use { keys ->
            try {
                inner = aesGcmDecrypt(keys.second, header.nonce2, locked, header.outerAad)
                plaintext = xchacha20Poly1305Decrypt(keys.first, header.nonce1, inner, header.innerAad)
                BackupJson.read(plaintext)
            } catch (e: IllegalArgumentException) {
                throw e
            } catch (e: Exception) {
                throw WrongPassphraseException(e)
            } finally {
                inner?.fill(0)
                plaintext?.fill(0)
            }
        }
    }

    private fun readHeader(blob: ByteArray): Header {
        val magic = blob.copyOf(MAGIC_1.size)
        val isNew = magic.contentEquals(MAGIC_2) || magic.contentEquals(MAGIC_3)
        require(isNew || magic.contentEquals(MAGIC_1)) { "Unrecognized backup format." }
        val saltAt = magic.size + if (isNew) SETTINGS_LEN else 0
        val size = saltAt + SALT_LEN + XCHACHA_NONCE_LEN + AES_GCM_NONCE_LEN
        require(blob.size > size) { "Invalid or corrupted backup file." }
        val keys = if (isNew) readKeySettings(ByteBuffer.wrap(blob, magic.size, SETTINGS_LEN)) else FirstKeySettings
        val nonce1At = saltAt + SALT_LEN
        val nonce2At = nonce1At + XCHACHA_NONCE_LEN
        val whole = blob.copyOf(size)
        return Header(
            keys = keys,
            salt = blob.copyOfRange(saltAt, nonce1At),
            nonce1 = blob.copyOfRange(nonce1At, nonce2At),
            nonce2 = blob.copyOfRange(nonce2At, size),
            outerAad = if (isNew) whole else blob.copyOf(nonce2At),
            innerAad = if (isNew) whole else magic,
            size = size
        )
    }

    private fun readKeySettings(from: ByteBuffer): KeySettings {
        val format = from.get()
        if (format > FORMAT_2) throw NewerBackupException(format.toInt())
        val memory = from.getInt()
        val rounds = from.get().toInt() and 0xFF
        val lanes = from.get().toInt() and 0xFF
        require(format == FORMAT_2 && lanes in 1..MOST_LANES && rounds in 1..MOST_ROUNDS && memory in 8 * lanes..MOST_MEMORY_KIB) {
            "Invalid or corrupted backup file."
        }
        return KeySettings(memory, rounds, lanes)
    }

    private fun deriveKeys(normalizedPassphrase: String, salt: ByteArray, keys: KeySettings): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withSalt(salt)
            .withMemoryAsKB(keys.memoryKib)
            .withIterations(keys.rounds)
            .withParallelism(keys.lanes)
            .build()
        val gen = Argon2BytesGenerator()
        gen.init(params)
        val out = ByteArray(64)
        val passBytes = normalizedPassphrase.toByteArray(StandardCharsets.UTF_8)
        try {
            gen.generateBytes(passBytes, out)
        } catch (e: OutOfMemoryError) {
            throw IllegalArgumentException("This phone has too little memory for this backup.", e)
        } finally {
            passBytes.fill(0)
        }
        return out
    }

    private fun aesGcmEncrypt(key: ByteArray, nonce: ByteArray, data: ByteArray, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return cipher.doFinal(data)
    }

    private fun aesGcmDecrypt(key: ByteArray, nonce: ByteArray, data: ByteArray, aad: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
        cipher.updateAAD(aad)
        return cipher.doFinal(data)
    }

    private fun xchacha20Poly1305Encrypt(
        key: ByteArray,
        nonce24: ByteArray,
        plaintext: ByteArray,
        aad: ByteArray
    ): ByteArray {
        val cipher = XChaCha20Poly1305()
        cipher.init(true, AEADParameters(KeyParameter(key), TAG_BITS, nonce24, aad))
        val out = ByteArray(cipher.getOutputSize(plaintext.size))
        val len = cipher.processBytes(plaintext, 0, plaintext.size, out, 0)
        val finalLen = len + cipher.doFinal(out, len)
        return if (finalLen == out.size) out else out.copyOfRange(0, finalLen).also { out.fill(0) }
    }

    private fun xchacha20Poly1305Decrypt(
        key: ByteArray,
        nonce24: ByteArray,
        ciphertextAndTag: ByteArray,
        aad: ByteArray
    ): ByteArray {
        require(ciphertextAndTag.size >= 16)
        val cipher = XChaCha20Poly1305()
        cipher.init(false, AEADParameters(KeyParameter(key), TAG_BITS, nonce24, aad))
        val out = ByteArray(cipher.getOutputSize(ciphertextAndTag.size))
        val len = cipher.processBytes(ciphertextAndTag, 0, ciphertextAndTag.size, out, 0)
        val finalLen = len + cipher.doFinal(out, len)
        return if (finalLen == out.size) out else out.copyOfRange(0, finalLen).also { out.fill(0) }
    }
}
