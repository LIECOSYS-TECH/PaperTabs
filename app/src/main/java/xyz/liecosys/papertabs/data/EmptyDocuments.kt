// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

fun isEmptyDocument(context: Context, uri: Uri): Boolean =
    runCatching { context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } }.getOrNull() == 0L

fun deleteDocumentIfEmpty(context: Context, uri: Uri) {
    if (isEmptyDocument(context, uri)) runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
}
