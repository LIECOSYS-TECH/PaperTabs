// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.components

import android.content.res.Resources
import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.StringRes
import java.io.FileNotFoundException
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.security.NewerBackupException
import xyz.liecosys.papertabs.data.security.WrongPassphraseException

class PlainProblem(message: String, cause: Throwable? = null) : IllegalStateException(message, cause)

fun plainError(resources: Resources, problem: Throwable): String = plainError(resources::getString, problem)

fun plainError(text: (Int) -> String, problem: Throwable, @StringRes otherwise: Int = R.string.error_other): String {
    val causes = generateSequence(problem) { it.cause }.take(6).toList()
    return when {
        causes.any(::isOutOfSpace) -> text(R.string.error_no_space)
        problem is PlainProblem -> problem.message.orEmpty()
        causes.any { it is WrongPassphraseException } -> text(R.string.error_wrong_passphrase)
        causes.any { it is NewerBackupException } -> text(R.string.error_newer_backup)
        causes.any {
            it is FileNotFoundException || it is SecurityException || it is IllegalArgumentException
        } -> text(R.string.error_cant_open_file)
        else -> text(otherwise)
    }
}

private fun isOutOfSpace(problem: Throwable): Boolean =
    (problem as? ErrnoException)?.errno == OsConstants.ENOSPC || problem.message.orEmpty().contains("ENOSPC")
