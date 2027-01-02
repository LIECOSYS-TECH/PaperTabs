// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.security

import android.app.KeyguardManager
import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import xyz.liecosys.papertabs.data.local.PaperTabsDatabase
import xyz.liecosys.papertabs.data.repository.DecryptCache
import xyz.liecosys.papertabs.widget.WidgetTextRenderer

sealed interface UnsealResult {
    data object Ready : UnsealResult
    data object NoScreenLock : UnsealResult
    data object NotAuthenticated : UnsealResult
    data class KeyLost(val message: String, val isFinal: Boolean = false) : UnsealResult
}

class LockedKeyException(message: String = "Verify with your fingerprint or PIN first.") : IllegalStateException(message)

object LockedNoteVault {

    const val PREFIX = "PTL1:"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "papertabs_locked_root"
    private const val PREFS_NAME = "papertabs_locked_vault"
    private const val KEY_WRAPPED = "wrapped_locked_key_v1"
    private const val AUTH_WINDOW_SECONDS = 15
    private const val NONCE_LEN = 12
    private const val TAG_BITS = 128
    private const val DATA_KEY_LEN = 32
    private const val LOST_KEY_MESSAGE =
        "The key for locked notes is gone. This happens when the phone's screen lock is removed. " +
            "Notes locked before that can't be opened. Delete them to lock notes again."

    private val rng = SecureRandom()

    @Volatile
    private var dataKey: ByteArray? = null
    private var sealTicket = 0L
    private val keyGuard = Any()

    private inline fun <T> withKey(work: (ByteArray) -> T): T? {
        val key = synchronized(keyGuard) { dataKey?.copyOf() } ?: return null
        try {
            return work(key)
        } finally {
            key.fill(0)
        }
    }

    fun isUnsealed(): Boolean = dataKey != null

    fun isWrapped(stored: String): Boolean = stored.startsWith(PREFIX)

    fun hasDataKey(context: Context): Boolean =
        prefs(context).getString(KEY_WRAPPED, null) != null

    @Synchronized
    fun requestSeal(): Long = ++sealTicket

    @Synchronized
    fun sealIfStillRequested(ticket: Long) {
        if (ticket == sealTicket) seal()
    }

    @Synchronized
    fun unseal(context: Context): UnsealResult {
        sealTicket++
        if (dataKey != null) return UnsealResult.Ready
        val appContext = context.applicationContext
        val keyguard = appContext.getSystemService(KeyguardManager::class.java)
        val prefs = prefs(appContext)
        val wrapped = prefs.getString(KEY_WRAPPED, null)
        if (wrapped != null) {
            val opened = openStoredKey(wrapped)
            if (opened !is UnsealResult.KeyLost || !opened.isFinal) return opened
        }
        return runCatching {
            if (PaperTabsDatabase.getInstance(appContext).holdsLockedLines()) {
                return UnsealResult.KeyLost(LOST_KEY_MESSAGE, isFinal = true)
            }
            if (keyguard?.isDeviceSecure != true) return UnsealResult.NoScreenLock
            deleteRootKey()
            val root = createRootKey()
            val fresh = ByteArray(DATA_KEY_LEN).also { rng.nextBytes(it) }
            val sealed = wrapWithRoot(root, fresh)
            val saved = prefs.edit().putString(KEY_WRAPPED, sealed).commit()
            if (!saved) {
                fresh.fill(0)
                error("Could not save the locked-note key.")
            }
            dataKey = fresh
            UnsealResult.Ready
        }.getOrElse { classify(it) }
    }

    @Synchronized
    fun isLostForGood(context: Context): Boolean {
        if (dataKey != null) return false
        val result = unseal(context)
        if (result == UnsealResult.Ready) seal()
        return result is UnsealResult.KeyLost && result.isFinal
    }

    private fun openStoredKey(wrapped: String): UnsealResult = runCatching {
        val root = existingRootKey() ?: return UnsealResult.KeyLost(LOST_KEY_MESSAGE, isFinal = true)
        val key = unwrapWithRoot(root, wrapped)
        if (key.size != DATA_KEY_LEN) {
            key.fill(0)
            error("The locked-note key has the wrong length.")
        }
        dataKey = key
        UnsealResult.Ready
    }.getOrElse { classify(it) }

    @Synchronized
    fun seal() {
        synchronized(keyGuard) {
            dataKey?.fill(0)
            dataKey = null
        }
        DecryptCache.clear()
        WidgetTextRenderer.forget()
    }

    fun wrap(inner: String, aad: String): String? {
        if (inner.isEmpty()) return ""
        return withKey { wrap(inner, aad, it) }
    }

    private fun wrap(inner: String, aad: String, key: ByteArray): String? =
        runCatching {
            val nonce = ByteArray(NONCE_LEN).also { rng.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(aadBytes(aad))
            val ct = cipher.doFinal(inner.toByteArray(StandardCharsets.UTF_8))
            PREFIX + Base64.encodeToString(nonce + ct, Base64.NO_WRAP)
        }.getOrNull()

    fun wrapChecked(inner: String, aad: String): String {
        if (inner.isEmpty()) return ""
        return withKey { key -> wrap(inner, aad, key)?.takeIf { unwrap(it, aad, key) == inner } } ?: throw LockedKeyException()
    }

    fun unwrap(stored: String, aad: String): String? {
        if (!isWrapped(stored)) return stored
        return withKey { unwrap(stored, aad, it) }
    }

    private fun unwrap(stored: String, aad: String, key: ByteArray): String? =
        runCatching {
            val blob = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
            require(blob.size > NONCE_LEN + TAG_BITS / 8)
            val nonce = blob.copyOfRange(0, NONCE_LEN)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(aadBytes(aad))
            val plain = cipher.doFinal(blob, NONCE_LEN, blob.size - NONCE_LEN)
            String(plain, StandardCharsets.UTF_8).also { plain.fill(0) }
        }.getOrNull()

    @Synchronized
    fun wipe(context: Context) {
        seal()
        prefs(context.applicationContext).edit().clear().commit()
        runCatching { deleteRootKey() }
    }

    private fun aadBytes(aad: String): ByteArray = "locked:$aad".toByteArray(StandardCharsets.UTF_8)

    private fun classify(err: Throwable): UnsealResult {
        var cause: Throwable? = err
        while (cause != null) {
            if (cause is UserNotAuthenticatedException) return UnsealResult.NotAuthenticated
            if (cause is KeyPermanentlyInvalidatedException) {
                return UnsealResult.KeyLost(LOST_KEY_MESSAGE, isFinal = true)
            }
            cause = cause.cause
        }
        return UnsealResult.KeyLost(err.message ?: "Could not open the key for locked notes.")
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun existingRootKey(): SecretKey? =
        (keyStore().getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey

    private fun deleteRootKey() {
        val ks = keyStore()
        if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
    }

    private fun spec(strongBox: Boolean): KeyGenParameterSpec {
        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(false)
        builder.setUserAuthenticationParameters(
            AUTH_WINDOW_SECONDS,
            KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL
        )
        if (strongBox) {
            builder.setIsStrongBoxBacked(true)
        }
        return builder.build()
    }

    private fun createRootKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        return runCatching {
            generator.init(spec(strongBox = true))
            generator.generateKey()
        }.getOrElse {
            generator.init(spec(strongBox = false))
            generator.generateKey()
        }
    }

    private fun wrapWithRoot(root: SecretKey, data: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, root)
        val iv = cipher.iv
        val ct = cipher.doFinal(data)
        return Base64.encodeToString(byteArrayOf(iv.size.toByte()) + iv + ct, Base64.NO_WRAP)
    }

    private fun unwrapWithRoot(root: SecretKey, wrapped: String): ByteArray {
        val combined = Base64.decode(wrapped, Base64.NO_WRAP)
        require(combined.isNotEmpty())
        val ivLen = combined[0].toInt() and 0xFF
        require(ivLen == NONCE_LEN && combined.size > 1 + ivLen + TAG_BITS / 8)
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, root, GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(combined, 1 + ivLen, combined.size - 1 - ivLen)
    }
}
