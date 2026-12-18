// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.UnsealResult

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

object AppLockSession {
    private val _isUnlocked = MutableStateFlow(false)
    val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    @Volatile
    var suppressNextBackgroundLock: Boolean = false

    fun unlock() {
        _isUnlocked.value = true
    }

    fun lock() {
        _isUnlocked.value = false
        LockedNoteVault.seal()
    }

    fun syncWithPreference(appLockEnabled: Boolean) {
        if (!appLockEnabled) {
            _isUnlocked.value = true
        }
    }
}

enum class AuthStatus {
    READY,
    NONE_ENROLLED,
    NO_HARDWARE,
    UNAVAILABLE
}

object BiometricHelper {

    private fun allowedAuthenticators(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            @Suppress("DEPRECATION")
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        }
    }

    fun getAuthStatus(context: Context): AuthStatus {
        val manager = BiometricManager.from(context)
        return when (manager.canAuthenticate(allowedAuthenticators())) {
            BiometricManager.BIOMETRIC_SUCCESS -> AuthStatus.READY
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> AuthStatus.NONE_ENROLLED
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> AuthStatus.NO_HARDWARE
            else -> AuthStatus.UNAVAILABLE
        }
    }

    fun canAuthenticate(context: Context): Boolean =
        getAuthStatus(context) == AuthStatus.READY

    fun unavailableReason(status: AuthStatus): String = when (status) {
        AuthStatus.READY -> ""
        AuthStatus.NONE_ENROLLED ->
            "No screen lock or biometrics set up. Set a device PIN, pattern, or biometric in system Settings."
        AuthStatus.NO_HARDWARE ->
            "This device does not have biometric or credential lock hardware."
        AuthStatus.UNAVAILABLE ->
            "Biometric / device lock is currently unavailable. Check your system security settings."
    }

    private fun errorMessage(code: Int, fallback: CharSequence): String = when (code) {
        BiometricPrompt.ERROR_USER_CANCELED,
        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> "Unlock cancelled. Tap Unlock to try again."
        BiometricPrompt.ERROR_CANCELED -> "Unlock was interrupted. Try again."
        BiometricPrompt.ERROR_TIMEOUT -> "Unlock timed out. Try again."
        BiometricPrompt.ERROR_LOCKOUT -> "Too many attempts. Wait 30 seconds, or use your device PIN."
        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> "Biometrics are locked. Unlock your phone with its PIN, then try again."
        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
        BiometricPrompt.ERROR_NO_BIOMETRICS -> unavailableReason(AuthStatus.NONE_ENROLLED)
        else -> fallback.toString().ifBlank { "Couldn't verify you. Try again." }
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit = { msg ->
            PaperSonarController.show(
                message = msg,
                tone = SonarTone.WARNING,
                morphIcon = PaperIcons.MorphLockClosed
            )
        }
    ) {
        val status = getAuthStatus(activity)
        if (status != AuthStatus.READY) {
            onError(unavailableReason(status))
            return
        }
        AppLockSession.suppressNextBackgroundLock = true
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    AppLockSession.suppressNextBackgroundLock = false
                    val appContext = activity.applicationContext
                    if (LockedNoteVault.unseal(appContext) == UnsealResult.Ready) {
                        (appContext as? PaperTabsApp)?.migrateLockedNotes()
                    }
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    AppLockSession.suppressNextBackgroundLock = false
                    if (errorCode == BiometricPrompt.ERROR_CANCELED &&
                        FontStyleStore.appLockEnabled.value
                    ) {
                        AppLockSession.lock()
                    }
                    onError(errorMessage(errorCode, errString))
                }
            }
        )
        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(allowedAuthenticators())
            .build()
        prompt.authenticate(promptInfo)
    }
}
