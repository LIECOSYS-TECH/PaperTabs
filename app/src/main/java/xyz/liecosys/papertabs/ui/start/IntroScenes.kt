// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.board.restingTilt
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

@Composable
internal fun WelcomeScene(show: Show, drift: () -> Float) = Stage(Modifier.fillMaxSize()) {
    Paper(PaperPalette.PastelSwatches[1].color, 122.dp, 116.dp, Modifier.offset((-98).dp, (-80).dp).lands(show, 0f, 1L, drift, 26f)) {
        Title(R.string.scene_ideas)
        Drawing(show, 0.45f, 0.95f, Modifier.fillMaxWidth().weight(1f))
    }
    Paper(PaperPalette.PastelSwatches[2].color, 120.dp, 100.dp, Modifier.offset(98.dp, (-86).dp).lands(show, 0.1f, 2L, drift, 60f)) {
        Title(R.string.scene_song)
        Voice(show, 0.5f, 0.98f)
    }
    Paper(PaperPalette.PastelSwatches[3].color, 126.dp, 112.dp, Modifier.offset((-94).dp, 82.dp).lands(show, 0.2f, 3L, drift, 70f)) {
        Title(R.string.scene_shopping)
        Task(R.string.scene_milk, show.passed(0.6f))
        Task(R.string.scene_bread, show.passed(0.72f))
        Task(R.string.scene_apples, false)
    }
    Paper(PaperPalette.PastelSwatches[4].color, 120.dp, 108.dp, Modifier.offset(104.dp, 90.dp).lands(show, 0.3f, 0L, drift, 34f)) {
        Title(R.string.scene_garden)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            MorphIcon(PaperIcons.MorphBell, null, tint = PaperPalette.PrimaryInk, modifier = Modifier.size(15.dp))
            Words(stringResource(R.string.scene_time))
        }
    }
    Paper(PaperPalette.SurfaceCard, 132.dp, 136.dp, Modifier.offset((-6).dp, (-6).dp).lands(show, 0.4f, 1L, drift, 100f)) {
        Title(R.string.scene_weekend)
        Landscape(Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
internal fun WriteScene(show: Show, drift: () -> Float) = Stage(Modifier.fillMaxSize()) {
    Paper(
        PaperPalette.PastelSwatches[4].color,
        230.dp,
        250.dp,
        Modifier.offset(22.dp, 6.dp).lands(show, -0.3f, 2L, drift, 30f),
        hasTape = false
    ) { }
    Paper(PaperPalette.PastelSwatches[0].color, 250.dp, 282.dp, Modifier.lands(show, -0.2f, 3L, drift, 80f)) {
        Title(R.string.scene_weekend)
        Task(R.string.scene_train, show.passed(0.2f))
        Task(R.string.scene_tent, show.passed(0.3f))
        Row(Modifier.fillMaxWidth().height(104.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Landscape(Modifier.weight(1.25f).fillMaxSize().graphicsLayer {
                val here = show.at(0.3f, 0.45f)
                alpha = here
                scaleX = mix(0.86f, 1f, here)
                scaleY = scaleX
            })
            Drawing(
                show, 0.42f, 0.72f,
                Modifier.weight(1f).fillMaxSize().background(
                    PaperPalette.NoteWell,
                    RoundedCornerShape(PaperTokens.CornerMedium)
                ).padding(6.dp)
            )
        }
        Voice(
            show, 0.68f, 0.98f,
            Modifier.fillMaxWidth().background(PaperPalette.NoteWell, CircleShape).padding(horizontal = 6.dp, vertical = 5.dp)
        )
    }
}

private val slots = listOf(Offset(-72f, -92f), Offset(72f, -92f), Offset(-72f, 20f), Offset(72f, 20f))

@Composable
internal fun ArrangeScene(show: Show, drift: () -> Float) = Stage(Modifier.fillMaxSize()) {
    val isOver = show.passed(0.76f) && !show.passed(0.9f)
    val bin = RoundedCornerShape(24.dp)
    val fill = if (isOver) PaperPalette.DestroyFill else PaperPalette.AddButtonFill
    val ink = if (isOver) PaperPalette.DestroyInk else PaperPalette.DeleteIconTint
    Row(
        modifier = Modifier
            .offset(y = 122.dp)
            .graphicsLayer {
                val here = show.at(0.5f, 0.6f)
                val swell = show.at(0.74f, 0.8f) - show.at(0.9f, 0.96f)
                alpha = here
                scaleX = mix(0.6f, 1f, here) + 0.06f * swell
                scaleY = mix(0.6f, 1f, here) + 0.18f * swell
            }
            .size(280.dp, 44.dp)
            .shadow(4.dp, bin)
            .background(fill, bin)
            .paperBorder(1.dp, PaperPalette.CardBorder, bin),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        MorphIcon(if (isOver) PaperIcons.MorphTrashOpen else PaperIcons.MorphTrashIdle, null, tint = ink, modifier = Modifier.size(20.dp))
        Text(
            stringResource(if (isOver) R.string.bin_let_go else R.string.bin_drop),
            style = MaterialTheme.typography.labelMedium,
            color = ink
        )
    }

    fun Modifier.walks(card: Long, depth: Float, held: () -> Float = { 0f }, path: () -> Offset): Modifier = graphicsLayer {
        val at = path()
        translationX = at.x.dp.toPx() + drift() * depth.dp.toPx()
        translationY = at.y.dp.toPx()
        rotationZ = restingTilt(card) * (1f - held())
    }

    fun between(a: Offset, b: Offset, share: Float) = a + (b - a) * share
    Paper(
        PaperPalette.PastelSwatches[0].color,
        128.dp,
        96.dp,
        Modifier.walks(0L, 40f) { between(slots[0], slots[1], show.at(0.2f, 0.34f)) },
        hasHandle = true
    ) {
        Title(R.string.scene_shopping)
        Task(R.string.scene_milk, true)
        Task(R.string.scene_bread, false)
    }
    Paper(
        PaperPalette.PastelSwatches[1].color,
        128.dp,
        96.dp,
        Modifier.walks(1L, 60f) { between(slots[1], slots[2], show.at(0.26f, 0.4f)) },
        hasHandle = true
    ) {
        Title(R.string.scene_garden)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            MorphIcon(PaperIcons.MorphFolder, null, tint = PaperPalette.PrimaryInk, modifier = Modifier.size(15.dp))
            Words(stringResource(R.string.scene_home))
        }
    }
    Paper(
        PaperPalette.PastelSwatches[4].color, 128.dp, 96.dp,
        Modifier.walks(2L, 80f, { show.at(0.58f, 0.62f) }) { between(slots[3], Offset(36f, 116f), show.at(0.62f, 0.78f)) }.graphicsLayer {
            val held = show.at(0.58f, 0.62f)
            val gone = show.at(0.88f, 0.94f)
            alpha = 1f - gone
            scaleX = (1f + 0.04f * held) * (1f - 0.9f * gone)
            scaleY = scaleX
        },
        hasHandle = true
    ) {
        Title(R.string.scene_old_list)
        Task(R.string.scene_done, true)
    }
    Paper(
        PaperPalette.PastelSwatches[2].color, 128.dp, 96.dp,
        Modifier.walks(3L, 70f, { show.at(0.08f, 0.14f) - show.at(0.38f, 0.44f) }) {
            between(slots[2], slots[0], show.at(0.14f, 0.38f))
        }.graphicsLayer {
            val held = show.at(0.08f, 0.14f) - show.at(0.38f, 0.44f)
            scaleX = 1f + 0.06f * held
            scaleY = scaleX
        },
        hasHandle = true
    ) {
        Title(R.string.scene_song)
        Voice(show, 2f, 3f)
    }
    val touch = PaperPalette.PrimaryInk
    Canvas(Modifier.fillMaxSize()) {
        fun carry(from: Offset, to: Offset, share: Float, seen: Float) {
            val at = center + Offset(mix(from.x, to.x, share).dp.toPx() + 45.dp.toPx(), mix(from.y, to.y, share).dp.toPx() - 26.dp.toPx())
            finger(at, seen, 1f, touch)
        }
        carry(slots[2], slots[0], show.at(0.14f, 0.38f), show.at(0.04f, 0.1f) - show.at(0.4f, 0.46f))
        carry(slots[3], Offset(36f, 116f), show.at(0.62f, 0.78f), show.at(0.54f, 0.6f) - show.at(0.86f, 0.92f))
    }
}

@Composable
internal fun ReachScene(show: Show, drift: () -> Float) = Stage(Modifier.fillMaxSize()) {
    val phone = RoundedCornerShape(34.dp)
    Box(
        modifier = Modifier
            .graphicsLayer { translationX = drift() * 40.dp.toPx() }
            .size(210.dp, 296.dp)
            .shadow(10.dp, phone)
            .background(PaperPalette.PrimaryInk, phone)
            .padding(5.dp)
            .clip(RoundedCornerShape(29.dp))
            .background(
                Brush.linearGradient(
                    listOf(PaperPalette.PastelSwatches[0].color, PaperPalette.PastelSwatches[5].color, PaperPalette.PastelSwatches[4].color)
                )
            )
    ) {
        Text(
            stringResource(R.string.scene_clock),
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 30.sp),
            color = PaperPalette.PrimaryInk,
            modifier = Modifier.align(Alignment.TopCenter).offset(y = 9.dp).graphicsLayer { alpha = 1f - show.at(0.27f, 0.33f) }
        )
        Row(
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val round = RoundedCornerShape(12.dp)
            repeat(4) { place ->
                if (place == 1) {
                    Box(Modifier.size(36.dp).clip(round)) {
                        Image(
                            painterResource(R.drawable.ic_launcher_background_blue),
                            null,
                            Modifier.requiredSize(54.dp).align(Alignment.Center)
                        )
                        Image(
                            painterResource(R.drawable.ic_launcher_foreground_blue),
                            null,
                            Modifier.requiredSize(54.dp).align(Alignment.Center)
                        )
                    }
                } else {
                    Box(Modifier.size(36.dp).background(PaperPalette.SurfaceCard.copy(alpha = 0.55f), round))
                }
            }
        }
    }
    BoardOnHome(show, Modifier.offset(y = (-50).dp).graphicsLayer {
        translationX = drift() * 40.dp.toPx()
        alpha = show.at(-0.1f, 0.08f)
    })
    Paper(PaperPalette.PastelSwatches[1].color, 150.dp, 84.dp, Modifier.offset(y = 46.dp).lands(show, -0.08f, 0L, drift, 40f)) {
        Title(R.string.scene_shopping)
        Task(R.string.scene_milk, show.passed(0.16f))
        Task(R.string.scene_bread, show.passed(0.24f))
    }
    Box(
        modifier = Modifier
            .graphicsLayer { translationX = drift() * 40.dp.toPx() }
            .size(200.dp, 286.dp)
            .clip(RoundedCornerShape(29.dp)),
        contentAlignment = Alignment.BottomCenter
    ) { QuickNote(show, Modifier.graphicsLayer { translationY = size.height * (1f - show.at(0.54f, 0.66f)) }) }
    val touch = PaperPalette.PrimaryInk
    Canvas(Modifier.fillMaxSize()) {
        val seen = show.at(0.42f, 0.48f) - show.at(0.56f, 0.62f)
        val press = show.at(0.48f, 0.52f) - show.at(0.52f, 0.56f)
        finger(center + Offset(PLUS_X.dp.toPx() + drift() * 40.dp.toPx(), PLUS_Y.dp.toPx()), seen, 1f - 0.25f * press, touch)
    }
    val pill = RoundedCornerShape(22.dp)
    Row(
        modifier = Modifier
            .offset(y = (-120).dp)
            .graphicsLayer {
                val here = show.at(0.28f, 0.4f)
                alpha = (here * 2f).coerceAtMost(1f)
                translationY = -50.dp.toPx() * (1f - here)
                translationX = drift() * 120.dp.toPx()
                scaleX = mix(0.8f, 1f, here)
                scaleY = scaleX
            }
            .width(248.dp)
            .shadow(8.dp, pill)
            .background(PaperPalette.SurfaceCard, pill)
            .paperBorder(1.dp, PaperPalette.CardBorder, pill)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(32.dp).background(PaperPalette.PastelSwatches[0].color, CircleShape), contentAlignment = Alignment.Center) {
            MorphIcon(
                if (show.passed(0.38f)) PaperIcons.MorphBellActive else PaperIcons.MorphBell,
                null,
                tint = PaperPalette.PrimaryInk,
                modifier = Modifier.size(18.dp)
            )
        }
        Column {
            Title(R.string.scene_plants)
            Text(stringResource(R.string.scene_time), style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe)
        }
    }
}

@Composable
internal fun ProtectScene(show: Show, drift: () -> Float) = Stage(Modifier.fillMaxSize()) {
    Paper(
        PaperPalette.PastelSwatches[2].color,
        230.dp,
        200.dp,
        Modifier.offset(20.dp, (-14).dp).lands(show, -0.3f, 1L, drift, 30f),
        hasTape = false
    ) { }
    Paper(PaperPalette.PastelSwatches[1].color, 246.dp, 212.dp, Modifier.offset(y = (-24).dp).lands(show, -0.2f, 2L, drift, 80f)) {
        Title(R.string.scene_diary)
        Secret(show, R.string.scene_secret_1, 0)
        Secret(show, R.string.scene_secret_2, 1)
        Secret(show, R.string.scene_secret_3, 2)
    }
    Box(
        modifier = Modifier
            .offset(y = 96.dp)
            .graphicsLayer {
                val here = show.at(0.12f, 0.3f)
                val press = show.at(0.36f, 0.4f) - show.at(0.4f, 0.48f)
                alpha = (here * 2f).coerceAtMost(1f)
                scaleX = mix(0.5f, 1f, here) - 0.08f * press
                scaleY = scaleX
                translationX = drift() * 120.dp.toPx()
            }
            .size(92.dp)
            .shadow(9.dp, CircleShape)
            .background(PaperPalette.FabBackground, CircleShape)
            .paperBorder(1.dp, PaperPalette.FabBorder, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        MorphIcon(
            if (show.passed(0.38f)) PaperIcons.MorphLockClosed else PaperIcons.MorphLockOpen,
            null,
            tint = PaperPalette.PrimaryInk,
            modifier = Modifier.size(42.dp)
        )
    }
}

@Composable
internal fun LookScene(show: Show, drift: () -> Float) = Stage(Modifier.fillMaxSize()) {
    val order = listOf(5, 2, 4, 3, 0, 1)
    order.forEachIndexed { i, swatch ->
        val side = i - (order.size - 1) / 2f
        Paper(
            PaperPalette.PastelSwatches[swatch].color, 126.dp, 168.dp,
            Modifier.graphicsLayer {
                val out = show.at(0.05f + i * 0.04f, 0.6f + i * 0.05f)
                translationX = (side * 40f * out + drift() * (i + 1) * 14f).dp.toPx()
                translationY = (side * 12f * out).dp.toPx()
                rotationZ = restingTilt(i.toLong())
                alpha = show.at(-0.2f, 0.1f)
            },
            hasTape = false
        ) {
            Text(
                stringResource(R.string.scene_letters),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 34.sp, lineHeight = 40.sp),
                color = PaperPalette.PrimaryInk
            )
        }
    }
}

@Composable
internal fun KeepScene(show: Show, drift: () -> Float = { 0f }, isOpening: Boolean = false) = Stage(Modifier.fillMaxSize()) {
    val inside = listOf(1 to -66f, 3 to 0f, 2 to 66f)
    inside.forEachIndexed { i, (swatch, side) ->
        Paper(
            PaperPalette.PastelSwatches[swatch].color, 92.dp, 96.dp,
            Modifier.graphicsLayer {
                val moved = show.at(0.12f + i * 0.14f, 0.42f + i * 0.14f)
                val packed = if (isOpening) 1f - moved else moved
                translationX = mix(side * 1.35f, side * 0.7f, packed).dp.toPx() + drift() * (40f + i * 26f).dp.toPx()
                translationY = mix(-88f + 8f * abs(i - 1), -16f, packed).dp.toPx()
                rotationZ = restingTilt(i.toLong())
            }
        ) {
            Title(listOf(R.string.scene_ideas, R.string.scene_weekend, R.string.scene_song)[i])
            Task(R.string.scene_done, true)
        }
    }
    val shape = RoundedCornerShape(30.dp)
    val isSafe = show.passed(0.76f)
    Column(
        modifier = Modifier
            .offset(y = 58.dp)
            .graphicsLayer {
                val bump = show.at(0.7f, 0.76f) - show.at(0.76f, 0.86f)
                scaleX = 1f + 0.04f * bump
                scaleY = scaleX
                translationX = drift() * 70.dp.toPx()
            }
            .size(232.dp, 136.dp)
            .shadow(10.dp, shape)
            .background(PaperPalette.SurfaceCard, shape)
            .paperBorder(1.dp, PaperPalette.CardBorder, shape),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        Box(Modifier.size(58.dp).background(PaperPalette.FabBackground, CircleShape), contentAlignment = Alignment.Center) {
            MorphIcon(
                if (isOpening) PaperIcons.MorphRestoreArrow else if (isSafe) PaperIcons.MorphBackupShield else PaperIcons.MorphBackup,
                null,
                tint = PaperPalette.PrimaryInk,
                modifier = Modifier.size(30.dp)
            )
        }
        Title(R.string.scene_backup_file)
    }
}
