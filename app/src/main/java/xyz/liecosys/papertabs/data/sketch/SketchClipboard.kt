// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.data.sketch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal object SketchClipboard {
    var items by mutableStateOf<List<SketchItem>>(emptyList())

    fun clear() {
        items = emptyList()
    }
}
