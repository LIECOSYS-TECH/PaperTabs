// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.cleanLine
import xyz.liecosys.papertabs.data.cleanText
import xyz.liecosys.papertabs.ui.components.PlainProblem

private const val MAX_FILE_BYTES = 512 * 1024

internal data class TextFile(val name: String, val text: String)

internal fun readTextFile(context: Context, uri: Uri): Result<TextFile> {
    fun fail(message: Int) = Result.failure<TextFile>(PlainProblem(context.getString(message)))
    if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority.orEmpty().startsWith(context.packageName)) {
        return fail(R.string.file_unreadable)
    }
    return runCatching {
        val name = resolveBoardImportName(context, uri)
        val ending = name.substringAfterLast('.', "").lowercase()
        val isText = ending == "txt" || ending == "md" ||
            (ending.isEmpty() && context.contentResolver.getType(uri).orEmpty().startsWith("text/"))
        if (!isText) return fail(R.string.file_wrong_kind)
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_FILE_BYTES + 1) }
            ?: return fail(R.string.file_unreadable)
        if (bytes.size > MAX_FILE_BYTES) return fail(R.string.file_too_large)
        TextFile(name, decodeSafePlainText(bytes) ?: return fail(R.string.file_not_text))
    }.recoverCatching { throw PlainProblem(context.getString(R.string.file_unreadable), it) }
}

private const val MOST_NAME = 200

internal fun resolveBoardImportName(context: Context, uri: Uri): String {
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return cleanLine(name, MOST_NAME)
                }
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast('/') ?: ""
}

internal fun decodeSafePlainText(bytes: ByteArray): String? {
    if (bytes.any { it == 0.toByte() }) return null
    val decoded = runCatching {
        StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    }.getOrNull() ?: return null
    var controlCount = 0
    for (ch in decoded) {
        val code = ch.code
        if (code < 0x20 && ch != '\n' && ch != '\r' && ch != '\t') {
            controlCount++
        }
    }
    if (controlCount > 0 && controlCount * 20 > decoded.length) return null
    return cleanText(decoded)
}
