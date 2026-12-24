// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import xyz.liecosys.papertabs.R
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.lifecycleScope
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.UnsealResult

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.theme.FontStyleStore

enum class AuthStatus {
    READY,
    NONE_ENROLLED,
    NO_HARDWARE,
    UNAVAILABLE
}

object BiometricHelper {

    private fun allowedAuthenticators(): Int =
        BiometricManager.Authenticators.BIOMETRIC_STRONG or
            BiometricManager.Authenticators.DEVICE_CREDENTIAL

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

    private fun keyProblem(result: UnsealResult): String = when (result) {
        UnsealResult.Ready -> ""
        UnsealResult.NoScreenLock -> unavailableReason(AuthStatus.NONE_ENROLLED)
        UnsealResult.NotAuthenticated -> "Couldn't verify you. Try again."
        is UnsealResult.KeyLost -> result.message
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
        unlockNotes: Boolean = true,
        requireLockedKey: Boolean = false,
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
        if (unlockNotes) AppLockSession.beginBriefExit(AppLockSession.VERIFY_MS)
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    if (!unlockNotes) {
                        onSuccess()
                        return
                    }
                    val appContext = activity.applicationContext
                    activity.lifecycleScope.launch {
                        val opened = withContext(Dispatchers.IO) { LockedNoteVault.unseal(appContext) }
                        AppLockSession.endBriefExit()
                        if (opened == UnsealResult.Ready) (appContext as? PaperTabsApp)?.migrateLockedNotes()
                        if (opened == UnsealResult.Ready || !requireLockedKey) onSuccess() else onError(keyProblem(opened))
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    if (unlockNotes) AppLockSession.endBriefExit()
                    if (unlockNotes && errorCode == BiometricPrompt.ERROR_CANCELED &&
                        FontStyleStore.appLockEnabled.value
                    ) {
                        AppLockSession.hide()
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

    fun withLockedNotesOpen(
        activity: FragmentActivity?,
        needed: Boolean,
        title: String,
        subtitle: String,
        onReady: () -> Unit,
        onDenied: (String) -> Unit
    ) {
        if (!needed || LockedNoteVault.isUnsealed()) {
            onReady()
        } else if (activity == null) {
            onDenied(unavailableReason(AuthStatus.UNAVAILABLE))
        } else {
            authenticate(activity, title, subtitle, onSuccess = onReady, onError = onDenied)
        }
    }

    fun lowerProtection(activity: FragmentActivity?, onAllowed: () -> Unit) {
        val status = activity?.let(::getAuthStatus)
        if (activity == null || status == AuthStatus.NONE_ENROLLED || status == AuthStatus.NO_HARDWARE) {
            onAllowed()
            return
        }
        AppLockSession.beginBriefExit(AppLockSession.VERIFY_MS)
        authenticate(
            activity = activity,
            title = activity.getString(R.string.lower_protection_title),
            subtitle = activity.getString(R.string.lower_protection_reason),
            unlockNotes = false,
            onSuccess = {
                AppLockSession.endBriefExit()
                onAllowed()
            },
            onError = { msg ->
                AppLockSession.endBriefExit()
                PaperSonarController.show(message = msg, tone = SonarTone.WARNING)
            }
        )
    }
}
