// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

internal fun stripUnsafeTextChars(text: String): String {
    val out = StringBuilder(text.length)
    for (ch in text) {
        val code = ch.code
        val isBidiControl = code in 0x202A..0x202E || code in 0x2066..0x2069
        val isControl = (code < 0x20 && ch != '\n' && ch != '\r' && ch != '\t') ||
            code in 0x7F..0x9F
        if (!isBidiControl && !isControl) out.append(ch)
    }
    return out.toString()
}
