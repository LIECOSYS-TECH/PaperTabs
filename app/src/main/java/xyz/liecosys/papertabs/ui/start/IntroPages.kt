// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.MorphIconData
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperChips
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperSwitchRow
import xyz.liecosys.papertabs.ui.components.TapeStrip
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.security.BiometricHelper
import xyz.liecosys.papertabs.ui.security.switchAppLock
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

private const val PAGES = 3

@Composable
internal fun IntroPages(isFirst: Boolean, onRestore: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    val pager = rememberPagerState { PAGES }
    val scope = rememberCoroutineScope()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val hasScreenLock = remember(lifecycle) { BiometricHelper.canAuthenticate(context) }
    val isLockOn by FontStyleStore.appLockEnabled.collectAsStateWithLifecycle()
    var wantsLock by rememberSaveable { mutableStateOf(true) }
    val stored by FirstStart.backupReminder.collectAsStateWithLifecycle()
    var reminder by rememberSaveable { mutableStateOf(if (isFirst) BackupReminder.MONTHLY else stored) }

    fun finish() {
        if (isFirst && wantsLock && hasScreenLock) {
            FontStyleStore.setAppLockEnabled(context, true)
            AppLockSession.unlock()
        }
        FirstStart.finish(context, reminder)
    }

    fun turnTo(page: Int) {
        scope.launch { pager.animateScrollToPage(page) }
    }
    BackHandler(enabled = !isFirst || pager.currentPage > 0) {
        if (pager.currentPage > 0) turnTo(pager.currentPage - 1) else finish()
    }

    Column(
        modifier = Modifier.fillMaxSize().background(PaperPalette.BoardCanvas).pointerInput(Unit) { detectTapGestures { } }.safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.End) {
            PaperButton(onClick = ::finish) { Text(stringResource(if (isFirst) R.string.intro_skip else R.string.close)) }
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { page ->
            when (page) {
                0 -> IntroPage(PaperIcons.MorphPage, PaperPalette.PastelSkyBlue, R.string.intro_what, R.string.intro_what_about) {
                    if (isFirst) PaperButton(onClick = onRestore) { Text(stringResource(R.string.intro_restore)) }
                }
                1 -> IntroPage(PaperIcons.MorphLockClosed, PaperPalette.PastelLavender, R.string.intro_protect, R.string.intro_protect_about) {
                    if (hasScreenLock) {
                        PaperSwitchRow(
                            title = stringResource(R.string.app_lock),
                            checked = if (isFirst) wantsLock else isLockOn
                        ) { if (isFirst) wantsLock = it else switchAppLock(activity, it) }
                    } else {
                        Text(
                            stringResource(R.string.intro_no_screen_lock),
                            style = MaterialTheme.typography.bodyMedium,
                            color = PaperPalette.PrimaryInk,
                            textAlign = TextAlign.Center
                        )
                        PaperButton(onClick = { BiometricHelper.openScreenLockSettings(context) }) { Text(stringResource(R.string.intro_open_settings)) }
                    }
                }
                else -> IntroPage(PaperIcons.MorphBackup, PaperPalette.PastelMintGreen, R.string.intro_keep, R.string.intro_keep_about) {
                    Text(stringResource(R.string.backup_reminder), style = MaterialTheme.typography.titleSmall, color = PaperPalette.PrimaryInk)
                    BackupReminderChips(reminder) { reminder = it }
                    if (isFirst) {
                        Text(stringResource(R.string.intro_nothing_yet), style = MaterialTheme.typography.bodySmall, color = PaperPalette.MutedOliveTaupe)
                    }
                }
            }
        }
        val place = stringResource(R.string.item_of, pager.currentPage + 1, PAGES)
        Row(
            modifier = Modifier.padding(vertical = 12.dp).semantics { contentDescription = place },
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            repeat(PAGES) { page ->
                val isHere = page == pager.currentPage
                val width by animateDpAsState(if (isHere) 22.dp else 8.dp, PaperMotion.move(), label = "introDot")
                val fill by animateColorAsState(if (isHere) PaperPalette.PrimaryInk else PaperPalette.ControlBorder, PaperMotion.fade(), label = "introDotFill")
                Box(Modifier.width(width).height(8.dp).clip(CircleShape).background(fill))
            }
        }
        PaperButton(
            primary = true,
            onClick = { if (pager.currentPage < PAGES - 1) turnTo(pager.currentPage + 1) else finish() },
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 20.dp).widthIn(max = 420.dp).fillMaxWidth()
        ) {
            Text(stringResource(if (pager.currentPage < PAGES - 1) R.string.intro_next else if (isFirst) R.string.intro_start else R.string.close))
        }
    }
}

@Composable
private fun IntroPage(icon: MorphIconData, paper: Color, title: Int, about: Int, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            modifier = Modifier.widthIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(horizontal = 28.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(modifier = Modifier.padding(16.dp).rotate(-3f), contentAlignment = Alignment.TopCenter) {
                val shape = RoundedCornerShape(PaperTokens.CornerLarge)
                Box(
                    modifier = Modifier
                        .size(132.dp)
                        .shadow(6.dp, shape)
                        .background(paper, shape)
                        .paperBorder(1.dp, PaperPalette.CardBorder, shape),
                    contentAlignment = Alignment.Center
                ) {
                    MorphIcon(icon, contentDescription = null, tint = PaperPalette.PrimaryInk, modifier = Modifier.size(48.dp))
                }
                TapeStrip(Modifier.offset(y = (-7).dp))
            }
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleLarge,
                color = PaperPalette.PrimaryInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                stringResource(about),
                style = MaterialTheme.typography.bodyMedium,
                color = PaperPalette.MutedOliveTaupe,
                textAlign = TextAlign.Center
            )
            content()
        }
    }
}

@Composable
internal fun BackupReminderChips(chosen: BackupReminder, onChoose: (BackupReminder) -> Unit) = PaperChips {
    BackupReminder.entries.forEach { choice -> PaperChip(stringResource(choice.label), choice == chosen, { onChoose(choice) }) }
}
