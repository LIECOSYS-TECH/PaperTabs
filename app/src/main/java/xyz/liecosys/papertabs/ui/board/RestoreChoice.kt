// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.res.Resources
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.repository.NoteRepository

data class RestoreChoice(
    val onlyMissing: Boolean = true,
    val withSettings: Boolean = false,
    val skipLocked: Boolean = false
)

internal fun restoreMessage(resources: Resources, result: NoteRepository.ImportResult): String {
    fun count(plural: Int, number: Int) = resources.getQuantityString(plural, number, number).takeIf { number > 0 }
    val added = count(R.plurals.restored_notes, result.imported)
    val parts = listOfNotNull(
        added,
        count(R.plurals.restored_folders, result.folders).takeIf { added == null },
        resources.getString(R.string.restored_settings).takeIf { result.settings },
        count(R.plurals.already_here, result.alreadyHere),
        count(R.plurals.expired_left_out, result.expired),
        count(R.plurals.locked_left_out, result.lockedLeftOut)
    )
    return if (parts.isEmpty()) resources.getString(R.string.restored_nothing) else parts.joinToString(". ")
}
