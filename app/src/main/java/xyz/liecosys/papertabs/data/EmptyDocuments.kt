// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

fun deleteDocumentIfEmpty(context: Context, uri: Uri) {
    runCatching {
        val size = context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize }
        if (size == 0L) DocumentsContract.deleteDocument(context.contentResolver, uri)
    }
}
