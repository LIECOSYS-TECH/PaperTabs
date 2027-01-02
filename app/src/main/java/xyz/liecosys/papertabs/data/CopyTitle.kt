// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

fun nextCopyTitle(title: String, taken: Set<String>, word: String): String {
    val ending = Regex(" \\(" + Regex.escape(word) + "( \\d{1,6})?\\)$")
    val base = title.trim().replace(ending, "")
    return generateSequence(1) { it + 1 }
        .map { if (it == 1) " ($word)" else " ($word $it)" }
        .map { base.take(TextLimits.TITLE - it.length) + it }
        .first { it !in taken }
}
