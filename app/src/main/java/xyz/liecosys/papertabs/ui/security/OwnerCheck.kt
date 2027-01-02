// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.security

import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.security.LockedNoteVault
import xyz.liecosys.papertabs.data.security.UnsealResult
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.OnceInABurst
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone

enum class AuthStatus {
    READY,
    NONE_ENROLLED,
    NO_HARDWARE,
    UNAVAILABLE
}

object OwnerCheck {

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

    fun unavailableReason(context: Context, status: AuthStatus = getAuthStatus(context)): String = context.getString(
        when (status) {
            AuthStatus.NONE_ENROLLED -> R.string.no_screen_lock
            AuthStatus.NO_HARDWARE -> R.string.screen_lock_unusable
            AuthStatus.UNAVAILABLE -> R.string.screen_lock_busy
            AuthStatus.READY -> R.string.not_verified
        }
    )

    private fun keyProblem(context: Context, result: UnsealResult): String = when (result) {
        UnsealResult.NoScreenLock -> unavailableReason(context, AuthStatus.NONE_ENROLLED)
        is UnsealResult.KeyLost -> context.getString(if (result.isFinal) R.string.locked_key_gone else R.string.locked_key_failed)
        UnsealResult.Ready, UnsealResult.NotAuthenticated -> context.getString(R.string.not_verified)
    }

    internal fun errorMessage(context: Context, code: Int, fallback: CharSequence): String? = when (code) {
        BiometricPrompt.ERROR_USER_CANCELED,
        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> null
        BiometricPrompt.ERROR_CANCELED -> context.getString(R.string.verify_interrupted)
        BiometricPrompt.ERROR_TIMEOUT -> context.getString(R.string.verify_timeout)
        BiometricPrompt.ERROR_LOCKOUT -> context.getString(R.string.verify_lockout)
        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> context.getString(R.string.verify_lockout_long)
        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL,
        BiometricPrompt.ERROR_NO_BIOMETRICS -> unavailableReason(context, AuthStatus.NONE_ENROLLED)
        else -> fallback.toString().ifBlank { context.getString(R.string.not_verified) }
    }

    private fun say(message: String) =
        PaperSonarController.show(message = message, tone = SonarTone.WARNING, morphIcon = PaperIcons.MorphLockClosed)

    fun sayUnavailable(context: Context, status: AuthStatus = getAuthStatus(context)) {
        val canSetUp = status == AuthStatus.NONE_ENROLLED
        PaperSonarController.show(
            message = unavailableReason(context, status),
            tone = SonarTone.WARNING,
            morphIcon = PaperIcons.MorphLockClosed,
            actionLabel = context.getString(R.string.open_settings).takeIf { canSetUp },
            onAction = { openScreenLockSettings(context) }.takeIf { canSetUp }
        )
    }

    fun openScreenLockSettings(context: Context) {
        val setUp = Intent(Settings.ACTION_BIOMETRIC_ENROLL)
            .putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, allowedAuthenticators())
        AppLockSession.beginBriefExit()
        runCatching { context.startActivity(setUp) }
            .recoverCatching { context.startActivity(Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD)) }
            .recoverCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
    }

    fun authenticate(
        activity: FragmentActivity?,
        title: String,
        subtitle: String,
        unlockNotes: Boolean = true,
        requireLockedKey: Boolean = false,
        onSuccess: () -> Unit,
        onError: ((String?) -> Unit)? = null
    ) {
        if (activity == null) return
        val status = getAuthStatus(activity)
        if (status != AuthStatus.READY) {
            if (onError == null) sayUnavailable(activity, status) else onError(unavailableReason(activity, status))
            return
        }
        askOnce { ask(activity, title, subtitle, unlockNotes, requireLockedKey, onSuccess, onError ?: { if (it != null) say(it) }) }
    }

    private val askOnce = OnceInABurst()

    private fun ask(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        unlockNotes: Boolean,
        requireLockedKey: Boolean,
        onSuccess: () -> Unit,
        refuse: (String?) -> Unit
    ) {
        if (unlockNotes) AppLockSession.beginBriefExit(AppLockSession.VERIFY_MS)
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    askOnce.again()
                    if (!unlockNotes) {
                        onSuccess()
                        return
                    }
                    val appContext = activity.applicationContext
                    val closings = AppLockSession.closings
                    activity.lifecycleScope.launch {
                        val opened = withContext(Dispatchers.IO) { LockedNoteVault.unseal(appContext) }
                        AppLockSession.endBriefExit()
                        if (AppLockSession.closings != closings) {
                            AppLockSession.sealer()
                            refuse(activity.getString(R.string.verify_interrupted))
                            return@launch
                        }
                        if (opened == UnsealResult.Ready) (appContext as? PaperTabsApp)?.migrateLockedNotes()
                        if (opened == UnsealResult.Ready || !requireLockedKey) onSuccess() else refuse(keyProblem(activity, opened))
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    askOnce.again()
                    if (unlockNotes) AppLockSession.endBriefExit()
                    if (unlockNotes && errorCode == BiometricPrompt.ERROR_CANCELED &&
                        AppSettings.appLockEnabled.value
                    ) {
                        AppLockSession.hide()
                    }
                    refuse(errorMessage(activity, errorCode, errString))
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
        onDenied: (String?) -> Unit
    ) {
        if (!needed || LockedNoteVault.isUnsealed()) {
            onReady()
        } else if (activity == null) {
            onDenied(null)
        } else {
            authenticate(activity, title, subtitle, onSuccess = onReady, onError = onDenied)
        }
    }

    fun lowerProtection(activity: FragmentActivity?, @StringRes reason: Int = R.string.lower_protection_reason, onAllowed: () -> Unit) {
        val status = activity?.let(::getAuthStatus)
        if (activity == null || status == AuthStatus.NONE_ENROLLED || status == AuthStatus.NO_HARDWARE) {
            onAllowed()
            return
        }
        AppLockSession.beginBriefExit(AppLockSession.VERIFY_MS)
        authenticate(
            activity = activity,
            title = activity.getString(R.string.lower_protection_title),
            subtitle = activity.getString(reason),
            unlockNotes = false,
            onSuccess = {
                AppLockSession.endBriefExit()
                onAllowed()
            },
            onError = { msg ->
                AppLockSession.endBriefExit()
                msg?.let(::say)
            }
        )
    }
}
