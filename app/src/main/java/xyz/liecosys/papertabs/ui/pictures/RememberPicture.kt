// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.pictures

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureBitmaps
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.ui.theme.PaperPalette

internal class ShownPicture(val bitmap: Bitmap?, val isMissing: Boolean, val problem: Throwable? = null)

@Composable
internal fun rememberPicture(store: PictureStore, picture: Picture, side: Int): ShownPicture {
    val isDark = picture.isSketch && PaperPalette.isDarkMode
    val last = remember(if (picture.isSketch) "" else picture.blob) {
        mutableStateOf(
            PictureBitmaps.ready(picture, side, isDark) ?: if (picture.isSketch) PictureBitmaps.lookOf(picture, isDark) else null
        )
    }
    val shown by produceState(ShownPicture(PictureBitmaps.ready(picture, side, isDark) ?: last.value, false), picture, side, isDark) {
        val (loaded, problem) = PictureBitmaps.loadInTurn(store, picture, side, isDark)
        last.value = loaded
        value = ShownPicture(loaded, loaded == null, problem)
    }
    return shown
}
