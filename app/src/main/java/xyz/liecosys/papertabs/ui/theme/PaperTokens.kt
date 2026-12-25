// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.theme

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object PaperTokens {
    val CornerSmall = 14.dp
    val CornerMedium = 22.dp
    val CornerLarge = 30.dp

    val TextTitle = 26.sp
    val TextHeading = 20.sp
    val TextBody = 17.sp
    val TextList = 15.sp
    val TextSmall = 12.5.sp

    val IconSmall = 16.dp
    val IconMedium = 20.dp
    val IconLarge = 24.dp

    val Space1 = 4.dp
    val Space2 = 8.dp
    val Space3 = 12.dp
    val Space4 = 16.dp
    val Space6 = 24.dp

    val Touch = 48.dp
}

object PaperMotion {
    fun <T> press(): SpringSpec<T> = spring(0.9f, 1400f)
    fun <T> move(): SpringSpec<T> = spring(0.9f, 700f)
    fun <T> list(): SpringSpec<T> = spring(0.9f, 500f)
    fun <T> open(): SpringSpec<T> = spring(0.9f, 200f)
    fun <T> back(): SpringSpec<T> = spring(0.9f, 300f)
    fun <T> sheetIn(): SpringSpec<T> = spring(1f, 400f)
    fun <T> sheetOut(): SpringSpec<T> = spring(1f, 700f)
    fun <T> menu(): SpringSpec<T> = spring(0.9f, 420f)
    fun <T> menuBack(): SpringSpec<T> = spring(1f, 700f)
    fun <T> icon(): SpringSpec<T> = spring(1f, 700f)
    fun <T> tick(): SpringSpec<T> = spring(0.85f, 900f)
    fun <T> fade(): SpringSpec<T> = spring(1f, 1600f)
}
