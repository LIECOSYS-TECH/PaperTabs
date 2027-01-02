// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.start

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperChips
import xyz.liecosys.papertabs.ui.components.PaperSwitchRow
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.security.OwnerCheck
import xyz.liecosys.papertabs.ui.security.switchAppLock
import xyz.liecosys.papertabs.ui.settings.FontChips
import xyz.liecosys.papertabs.ui.settings.ThemeChips
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.fadingColor

private const val PICTURE_SHARE = 0.55f

private enum class IntroPage(val swatch: Int, @param:StringRes val title: Int, @param:StringRes val about: Int, val millis: Int) {
    WHAT(0, R.string.intro_what, R.string.intro_what_about, 2_100),
    WRITE(1, R.string.intro_write, R.string.intro_write_about, 3_700),
    ARRANGE(3, R.string.intro_arrange, R.string.intro_arrange_about, 4_500),
    REACH(4, R.string.intro_reach, R.string.intro_reach_about, 3_500),
    PROTECT(5, R.string.intro_protect, R.string.intro_protect_about, 2_900),
    LOOK(2, R.string.intro_look, R.string.intro_look_about, 1_300),
    KEEP(0, R.string.intro_keep, R.string.intro_keep_about, 2_100)
}

@Composable
internal fun IntroPages(isFirst: Boolean, onRestore: () -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current as? FragmentActivity
    val pages = IntroPage.entries
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val hasScreenLock = remember(lifecycle) { OwnerCheck.canAuthenticate(context) }
    val isLockOn by AppSettings.appLockEnabled.collectAsStateWithLifecycle()
    val stored by FirstStart.backupReminder.collectAsStateWithLifecycle()
    var reminder by rememberSaveable { mutableStateOf(if (isFirst) BackupReminder.MONTHLY else stored) }

    fun finish(isSkipped: Boolean = false) = FirstStart.finish(context, reminder, isSkipped)

    fun turnTo(page: Int) {
        scope.launch { pager.animateScrollToPage(page) }
    }
    BackHandler(enabled = !isFirst || pager.currentPage > 0) {
        if (pager.currentPage > 0) turnTo(pager.currentPage - 1) else finish()
    }

    val papers = pages.map { PaperPalette.PastelSwatches[it.swatch].color }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val at = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, papers.lastIndex.toFloat())
                val left = at.toInt()
                drawRect(lerp(papers[left], papers[(left + 1).coerceAtMost(papers.lastIndex)], at - left))
            }
            .pointerInput(Unit) { detectTapGestures { } }
            .safeDrawingPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.End) {
            PaperButton(onClick = { finish(isSkipped = isFirst) }) { Text(stringResource(if (isFirst) R.string.intro_skip else R.string.close)) }
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f)) { number ->
            val page = pages[number]
            val show = rememberShow(number == pager.currentPage, page.millis)
            val drift = { number - pager.currentPage - pager.currentPageOffsetFraction }
            PageOfIntro(page, picture = {
                SceneOf(page, show, drift)
            }) {
                when (page) {
                    IntroPage.WHAT -> if (isFirst) PaperButton(onClick = onRestore) { Text(stringResource(R.string.intro_restore)) }
                    IntroPage.REACH -> QuickTileOffer()
                    IntroPage.PROTECT -> if (hasScreenLock) {
                        PaperSwitchRow(title = stringResource(R.string.app_lock), checked = isLockOn) { switchAppLock(activity, it) }
                    } else {
                        Text(
                            stringResource(R.string.intro_no_screen_lock),
                            style = MaterialTheme.typography.bodyMedium,
                            color = PaperPalette.PrimaryInk,
                            textAlign = TextAlign.Center
                        )
                        PaperButton(onClick = { OwnerCheck.openScreenLockSettings(context) }) {
                            Text(stringResource(R.string.intro_open_settings))
                        }
                    }
                    IntroPage.LOOK -> {
                        ThemeChips()
                        FontChips()
                    }
                    IntroPage.KEEP -> {
                        Text(
                            stringResource(R.string.backup_reminder),
                            style = MaterialTheme.typography.titleSmall,
                            color = PaperPalette.PrimaryInk
                        )
                        BackupReminderChips(reminder) { reminder = it }
                    }
                    else -> Unit
                }
            }
        }
        IntroDots(pager.currentPage, pages.size)
        val isLast = pager.currentPage == pages.lastIndex
        PaperButton(
            primary = true,
            onClick = { if (isLast) finish() else turnTo(pager.currentPage + 1) },
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 20.dp).widthIn(max = 420.dp).fillMaxWidth()
        ) {
            Text(stringResource(if (!isLast) R.string.intro_next else if (isFirst) R.string.intro_start else R.string.close))
        }
    }
}

@Composable
private fun PageOfIntro(page: IntroPage, picture: @Composable () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val room = maxHeight
        if (maxWidth > room) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).fillMaxHeight().padding(8.dp)) { picture() }
                WordsOfIntro(page, Modifier.weight(1f).verticalScroll(rememberScrollState()), content)
            }
        } else {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(room * PICTURE_SHARE).padding(horizontal = 8.dp)) { picture() }
                WordsOfIntro(page, Modifier.heightIn(min = room * (1f - PICTURE_SHARE)), content)
            }
        }
    }
}

@Composable
private fun WordsOfIntro(page: IntroPage, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier = modifier.widthIn(max = 460.dp).padding(horizontal = 28.dp, vertical = 16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp)
) {
    Text(
        stringResource(page.title),
        style = MaterialTheme.typography.titleLarge.copy(fontSize = 30.sp, lineHeight = 36.sp),
        color = PaperPalette.PrimaryInk,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() }
    )
    Text(
        stringResource(page.about),
        style = MaterialTheme.typography.bodyLarge,
        color = PaperPalette.MutedOliveTaupe,
        textAlign = TextAlign.Center
    )
    content()
}

@Composable
internal fun BackupReminderChips(chosen: BackupReminder, onChoose: (BackupReminder) -> Unit) = PaperChips {
    BackupReminder.entries.forEach { choice -> PaperChip(stringResource(choice.label), choice == chosen, { onChoose(choice) }) }
}

@Composable
private fun IntroDots(current: Int, count: Int) {
    val place = stringResource(R.string.item_of, current + 1, count)
    Row(
        modifier = Modifier.padding(vertical = 12.dp).semantics { contentDescription = place },
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        repeat(count) { page ->
            val isHere = page == current
            val width by animateDpAsState(if (isHere) 22.dp else 8.dp, PaperMotion.move(), label = "introDot")
            val fill by fadingColor(
                if (isHere) PaperPalette.PrimaryInk else PaperPalette.ControlBorder,
                PaperMotion.fade(),
                label = "introDotFill"
            )
            Box(Modifier.width(width).height(8.dp).clip(CircleShape).background(fill))
        }
    }
}

@Composable
private fun SceneOf(page: IntroPage, show: Show, drift: () -> Float) {
    when (page) {
        IntroPage.WHAT -> WelcomeScene(show, drift)
        IntroPage.WRITE -> WriteScene(show, drift)
        IntroPage.ARRANGE -> ArrangeScene(show, drift)
        IntroPage.REACH -> ReachScene(show, drift)
        IntroPage.PROTECT -> ProtectScene(show, drift)
        IntroPage.LOOK -> LookScene(show, drift)
        IntroPage.KEEP -> KeepScene(show, drift)
    }
}
