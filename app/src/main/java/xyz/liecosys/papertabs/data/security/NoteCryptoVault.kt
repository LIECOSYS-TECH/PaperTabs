// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.engines.SerpentEngine
import org.bouncycastle.crypto.modes.GCMBlockCipher
import org.bouncycastle.crypto.modes.XChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter
import xyz.liecosys.papertabs.data.local.PaperTabsDatabase
import xyz.liecosys.papertabs.data.repository.DecryptCache

sealed interface VaultInitState {
    data object Ready : VaultInitState
    data object NotesDamaged : VaultInitState
    data class KeystoreMismatch(val message: String) : VaultInitState
    data class CorruptCanary(val message: String) : VaultInitState
    data class TransientError(val message: String) : VaultInitState
}

sealed interface DecryptResult {
    data class Success(val text: String) : DecryptResult
    data class Failure(val cause: Throwable) : DecryptResult
}

class VaultException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

class VaultMismatchException(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

class VaultCanaryException(message: String) : IllegalStateException(message)

enum class KeyProtection { StrongBox, Hardware, Software }

internal fun vaultStateFor(error: Throwable): VaultInitState {
    val message = error.message ?: error.javaClass.simpleName
    val keyIsWrong = generateSequence(error) { it.cause }.take(10).any {
        it is AEADBadTagException || it is KeyPermanentlyInvalidatedException
    }
    return when {
        error is VaultCanaryException -> VaultInitState.CorruptCanary(message)
        error is VaultMismatchException || keyIsWrong -> VaultInitState.KeystoreMismatch(message)
        else -> VaultInitState.TransientError(message)
    }
}

class NoteCryptoVault private constructor(appContext: Context) {

    private val secureRandom = SecureRandom()
    private val keyXChaCha: ByteArray
    private val keySerpentGcm: ByteArray
    private val keyAesGcm: SecretKey

    init {
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val wrappedMasterV3 = prefs.getString(KEY_WRAPPED_MASTER_KEY, null)
        val canaryCipher = prefs.getString(KEY_CANARY, null)

        val master96: ByteArray = if (wrappedMasterV3 != null) {
            val hwKey = getExistingHardwareRootKey()
                ?: throw VaultMismatchException(
                    "Android Keystore root key is missing while encrypted vault metadata exists."
                )
            val unwrapped = runCatching { unwrapWithHardwareKey(hwKey, wrappedMasterV3) }
                .getOrElse { err ->
                    throw VaultException("Hardware Keystore failed to unwrap vault master key.", err)
                }
            if (unwrapped.size != 96) {
                unwrapped.fill(0)
                throw VaultException("Unwrapped vault master key has invalid length.")
            }
            unwrapped
        } else {
            if (PaperTabsDatabase.getInstance(appContext).holdsEncryptedNotes()) {
                throw VaultMismatchException("The vault key file is missing, but encrypted notes exist.")
            }
            val hwKey = getOrCreateHardwareRootKey()
            val fresh = ByteArray(96).also { secureRandom.nextBytes(it) }
            val wrappedMaster = wrapWithHardwareKey(hwKey, fresh)
            val committed = prefs.edit()
                .putString(KEY_WRAPPED_MASTER_KEY, wrappedMaster)
                .putInt(KEY_FORMAT_VERSION, 3)
                .commit()
            if (!committed) {
                fresh.fill(0)
                throw VaultException("Failed to write vault master key to disk.")
            }
            fresh
        }

        try {
            keyXChaCha = master96.copyOfRange(0, 32)
            keySerpentGcm = master96.copyOfRange(32, 64)
            val aesKeyBytes = master96.copyOfRange(64, 96)
            keyAesGcm = SecretKeySpec(aesKeyBytes, "AES")
            aesKeyBytes.fill(0)
        } finally {
            master96.fill(0)
        }

        if (canaryCipher != null) {
            val check = decryptChecked(canaryCipher, CANARY_AAD)
            if (check !is DecryptResult.Success || check.text != CANARY_PLAINTEXT) {
                throw VaultCanaryException("Vault canary verification failed.")
            }
        } else {
            val saved = prefs.edit().putString(KEY_CANARY, newCanary()).commit()
            if (!saved) {
                throw VaultException("Failed to write vault verification canary.")
            }
        }
    }

    fun encrypt(plaintext: String, aadContext: String): String {
        if (plaintext.isEmpty()) return ""
        val aad = aadContext.toByteArray(StandardCharsets.UTF_8)
        val plainBytes = plaintext.toByteArray(StandardCharsets.UTF_8)
        var out1: ByteArray? = null
        var payload1: ByteArray? = null
        var out2: ByteArray? = null
        var payload2: ByteArray? = null
        try {

            val nonce1 = ByteArray(24).also { secureRandom.nextBytes(it) }
            val chacha = XChaCha20Poly1305()
            chacha.init(true, AEADParameters(KeyParameter(keyXChaCha), 128, nonce1, aad))
            out1 = ByteArray(chacha.getOutputSize(plainBytes.size))
            val len1 = chacha.processBytes(plainBytes, 0, plainBytes.size, out1, 0)
            val finalLen1 = len1 + chacha.doFinal(out1, len1)
            payload1 = ByteArray(nonce1.size + finalLen1)
            System.arraycopy(nonce1, 0, payload1, 0, nonce1.size)
            System.arraycopy(out1, 0, payload1, nonce1.size, finalLen1)

            val nonce2 = ByteArray(12).also { secureRandom.nextBytes(it) }
            val serpent = GCMBlockCipher.newInstance(SerpentEngine())
            serpent.init(true, AEADParameters(KeyParameter(keySerpentGcm), 128, nonce2, aad))
            out2 = ByteArray(serpent.getOutputSize(payload1.size))
            val len2 = serpent.processBytes(payload1, 0, payload1.size, out2, 0)
            val finalLen2 = len2 + serpent.doFinal(out2, len2)
            payload2 = ByteArray(nonce2.size + finalLen2)
            System.arraycopy(nonce2, 0, payload2, 0, nonce2.size)
            System.arraycopy(out2, 0, payload2, nonce2.size, finalLen2)

            val nonce3 = ByteArray(12).also { secureRandom.nextBytes(it) }
            val aesCipher = Cipher.getInstance("AES/GCM/NoPadding")
            aesCipher.init(Cipher.ENCRYPT_MODE, keyAesGcm, GCMParameterSpec(128, nonce3))
            aesCipher.updateAAD(aad)
            val out3 = aesCipher.doFinal(payload2)

            val fullPayload = ByteArray(nonce3.size + out3.size)
            System.arraycopy(nonce3, 0, fullPayload, 0, nonce3.size)
            System.arraycopy(out3, 0, fullPayload, nonce3.size, out3.size)

            return PREFIX_V3 + Base64.encodeToString(fullPayload, Base64.NO_WRAP)
        } finally {
            plainBytes.fill(0)
            out1?.fill(0)
            payload1?.fill(0)
            out2?.fill(0)
            payload2?.fill(0)
        }
    }

    fun decryptChecked(storedValue: String, aadContext: String): DecryptResult {
        if (storedValue.isEmpty()) return DecryptResult.Success("")
        if (!storedValue.startsWith(PREFIX_V3)) {
            return DecryptResult.Failure(IllegalStateException("Stored value is not encrypted."))
        }
        return runCatching {
            val aad = aadContext.toByteArray(StandardCharsets.UTF_8)
            val fullPayload = Base64.decode(storedValue.removePrefix(PREFIX_V3), Base64.NO_WRAP)
            require(fullPayload.size > 12 + 16 + 12 + 16 + 24 + 16)

            var payload2: ByteArray? = null
            var out2: ByteArray? = null
            var payload1: ByteArray? = null
            var plainBuf: ByteArray? = null
            try {

                val nonce3 = fullPayload.copyOfRange(0, 12)
                val ct3 = fullPayload.copyOfRange(12, fullPayload.size)
                val aesCipher = Cipher.getInstance("AES/GCM/NoPadding")
                aesCipher.init(Cipher.DECRYPT_MODE, keyAesGcm, GCMParameterSpec(128, nonce3))
                aesCipher.updateAAD(aad)
                payload2 = aesCipher.doFinal(ct3)

                val nonce2 = payload2.copyOfRange(0, 12)
                val ct2 = payload2.copyOfRange(12, payload2.size)
                val serpent = GCMBlockCipher.newInstance(SerpentEngine())
                serpent.init(false, AEADParameters(KeyParameter(keySerpentGcm), 128, nonce2, aad))
                out2 = ByteArray(serpent.getOutputSize(ct2.size))
                val len2 = serpent.processBytes(ct2, 0, ct2.size, out2, 0)
                val totalLen2 = len2 + serpent.doFinal(out2, len2)
                payload1 = out2.copyOfRange(0, totalLen2)

                val nonce1 = payload1.copyOfRange(0, 24)
                val ct1 = payload1.copyOfRange(24, payload1.size)
                val chacha = XChaCha20Poly1305()
                chacha.init(false, AEADParameters(KeyParameter(keyXChaCha), 128, nonce1, aad))
                plainBuf = ByteArray(chacha.getOutputSize(ct1.size))
                val len1 = chacha.processBytes(ct1, 0, ct1.size, plainBuf, 0)
                val totalLen1 = len1 + chacha.doFinal(plainBuf, len1)

                String(plainBuf, 0, totalLen1, StandardCharsets.UTF_8)
            } finally {
                payload2?.fill(0)
                out2?.fill(0)
                payload1?.fill(0)
                plainBuf?.fill(0)
            }
        }.fold(
            onSuccess = { DecryptResult.Success(it) },
            onFailure = { DecryptResult.Failure(it) }
        )
    }

    fun decrypt(storedValue: String, aadContext: String): String {
        return when (val res = decryptChecked(storedValue, aadContext)) {
            is DecryptResult.Success -> res.text
            is DecryptResult.Failure -> ""
        }
    }

    private fun getExistingHardwareRootKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return (keyStore.getEntry(HW_KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun getOrCreateHardwareRootKey(): SecretKey {
        getExistingHardwareRootKey()?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val builder = KeyGenParameterSpec.Builder(
            HW_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)

        return runCatching {
            builder.setIsStrongBoxBacked(true)
            generator.init(builder.build())
            generator.generateKey()
        }.getOrElse {
            val teeBuilder = KeyGenParameterSpec.Builder(
                HW_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setRandomizedEncryptionRequired(true)
            generator.init(teeBuilder.build())
            generator.generateKey()
        }
    }

    fun newCanary(): String = encrypt(CANARY_PLAINTEXT, CANARY_AAD)

    private fun wrapWithHardwareKey(hwKey: SecretKey, data: ByteArray): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, hwKey)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(data)
        val combined = ByteArray(1 + iv.size + encrypted.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(encrypted, 0, combined, 1 + iv.size, encrypted.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun unwrapWithHardwareKey(hwKey: SecretKey, wrappedB64: String): ByteArray {
        val combined = Base64.decode(wrappedB64, Base64.NO_WRAP)
        val ivLen = combined[0].toInt() and 0xFF
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val encrypted = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, hwKey, GCMParameterSpec(128, iv))
        return cipher.doFinal(encrypted)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val HW_KEY_ALIAS = "papertabs_vault_root"
        const val PREFS_NAME = "papertabs_vault"
        private const val KEY_WRAPPED_MASTER_KEY = "wrapped_master_key_v3"
        private const val KEY_CANARY = "vault_canary_v3"
        private const val KEY_FORMAT_VERSION = "vault_format_version"
        private const val PREFIX_V3 = "PTV3:"
        private const val CANARY_AAD = "vault:canary:v3"
        private const val CANARY_PLAINTEXT = "papertabs-vault-ok-v3"

        @Volatile
        private var INSTANCE: NoteCryptoVault? = null

        @Volatile
        private var initError: VaultInitState? = null

        fun openOne(): NoteCryptoVault? = INSTANCE

        fun getInstance(context: Context): NoteCryptoVault {
            INSTANCE?.let { return it }
            return synchronized(this) {
                INSTANCE?.let { return it }
                NoteCryptoVault(context.applicationContext).also {
                    INSTANCE = it
                    initError = VaultInitState.Ready
                }
            }
        }

        fun keyProtection(): KeyProtection? = runCatching {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val key = keyStore.getKey(HW_KEY_ALIAS, null) as SecretKey
            val info = SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE).getKeySpec(key, KeyInfo::class.java) as KeyInfo
            when (info.securityLevel) {
                KeyProperties.SECURITY_LEVEL_STRONGBOX -> KeyProtection.StrongBox
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT, KeyProperties.SECURITY_LEVEL_UNKNOWN_SECURE -> KeyProtection.Hardware
                KeyProperties.SECURITY_LEVEL_SOFTWARE -> KeyProtection.Software
                else -> null
            }
        }.getOrNull()

        fun checkVaultState(context: Context): VaultInitState {
            if (INSTANCE != null) return VaultInitState.Ready
            return synchronized(this) {
                if (INSTANCE != null) return@synchronized VaultInitState.Ready
                runCatching {
                    INSTANCE = NoteCryptoVault(context.applicationContext)
                    initError = VaultInitState.Ready
                    VaultInitState.Ready
                }.getOrElse { err ->
                    val state = vaultStateFor(err)
                    initError = state
                    state
                }
            }
        }

        fun wipeVault(context: Context) {
            synchronized(this) {
                DecryptCache.clear()
                INSTANCE = null
                initError = null
                context.applicationContext
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .commit()
                runCatching {
                    val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                    if (ks.containsAlias(HW_KEY_ALIAS)) {
                        ks.deleteEntry(HW_KEY_ALIAS)
                    }
                }
            }
        }
    }
}
