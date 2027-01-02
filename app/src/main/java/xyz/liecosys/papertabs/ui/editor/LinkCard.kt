// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.CalendarContract
import android.text.format.DateFormat
import android.view.ViewConfiguration
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.ui.components.PaperAlertDialog
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.brandTyping
import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import xyz.liecosys.papertabs.ui.theme.PaperPalette

@Composable
internal fun rememberSpans(text: String): List<SmartSpan> {
    val locale = LocalConfiguration.current.locales[0]
    val today = LocalDate.now()
    return remember(text, today, locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, "yMd")
        findSpans(text, today, pattern.indexOf('d') < pattern.indexOf('M'))
    }
}

private class Marked(
    private val base: VisualTransformation,
    private val spans: List<SmartSpan>,
    private val marks: List<IntRange>,
    private val current: IntRange?,
    private val tint: Color
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val shown = base.filter(text).text
        return TransformedText(shown.marked(spans, marks, current, tint), OffsetMapping.Identity)
    }

    override fun equals(other: Any?) = other is Marked && other.base == base && other.spans == spans &&
        other.marks == marks && other.current == current && other.tint == tint

    override fun hashCode() = listOf(base, spans, marks, current, tint).hashCode()
}

internal fun AnnotatedString.marked(
    spans: List<SmartSpan>,
    marks: List<IntRange>,
    current: IntRange?,
    tint: Color
): AnnotatedString {
    if (spans.isEmpty() && marks.isEmpty()) return this
    return buildAnnotatedString {
        append(this@marked)
        spans.filter { it.end <= length }.forEach {
            addStyle(SpanStyle(color = PaperPalette.LinkInk, textDecoration = TextDecoration.Underline), it.start, it.end)
        }
        marks.filter { it.last < length }.forEach {
            addStyle(SpanStyle(background = tint.copy(alpha = if (it == current) 0.6f else 0.25f)), it.first, it.last + 1)
        }
    }
}

@Composable
internal fun noteTyping(spans: List<SmartSpan>, matches: List<FindMatch>, current: FindMatch?): VisualTransformation {
    val base = brandTyping()
    val tint = PaperPalette.AccentTint
    val marks = matches.map { it.start until it.end }
    val active = current?.takeIf { it in matches }?.let { it.start until it.end }
    return remember(base, spans, marks, active, tint) { Marked(base, spans, marks, active, tint) }
}

internal fun Modifier.tapOnSpan(
    spans: List<SmartSpan>,
    layout: () -> TextLayoutResult?,
    isWriting: () -> Boolean = { false },
    onTap: (SmartSpan) -> Unit
): Modifier = composed {
    val current by rememberUpdatedState(spans)
    val currentLayout by rememberUpdatedState(layout)
    val tapped by rememberUpdatedState(onTap)
    val writing by rememberUpdatedState(isWriting)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (writing()) return@awaitEachGesture
            val shown = currentLayout() ?: return@awaitEachGesture
            val length = shown.layoutInput.text.length
            val hit = current.firstOrNull { span ->
                span.end <= length && (span.start until span.end).any { shown.getBoundingBox(it).contains(down.position) }
            } ?: return@awaitEachGesture
            val up = withTimeoutOrNull(ViewConfiguration.getLongPressTimeout().toLong()) {
                waitForUpOrCancellation(PointerEventPass.Initial)
            } ?: return@awaitEachGesture
            up.consume()
            tapped(hit)
        }
    }
}

private fun Context.leaveFor(intent: Intent) {
    leaveAppOnce {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            PaperSonarController.show(message = getString(R.string.nothing_opens_this), morphIcon = PaperIcons.MorphExternalLink)
        }
    }
}

private fun openIntent(kind: SpanKind): Intent? = when (kind) {
    is SpanKind.Web -> {
        val address = Uri.parse(kind.url)
        Intent(Intent.ACTION_VIEW, address.buildUpon().scheme(address.scheme?.lowercase()).build()).addCategory(Intent.CATEGORY_BROWSABLE)
    }
    is SpanKind.Phone -> Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", kind.number, null))
    is SpanKind.Email -> Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", kind.address, null))
    is SpanKind.Date -> null
}

internal fun calendarIntent(date: SpanKind.Date, title: String, zone: ZoneId = ZoneId.systemDefault()): Intent {
    val begin = if (date.hasTime) {
        date.at.atZone(zone).toInstant().toEpochMilli()
    } else {
        date.at.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    }
    return Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + if (date.hasTime) 3_600_000L else 86_400_000L)
        .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, !date.hasTime)
        .putExtra(CalendarContract.Events.TITLE, title)
}

@Composable
internal fun LinkCard(
    span: SmartSpan,
    noteTitle: String,
    onCopy: (String) -> Unit,
    onDismiss: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onRemind: ((SpanKind.Date) -> Unit)? = null
) {
    val context = LocalContext.current
    var isLeaving by remember { mutableStateOf(false) }
    val kind = span.kind
    PaperMenuSheet(expanded = !isLeaving, onDismissRequest = onDismiss) {
        Text(
            text = span.text,
            style = MaterialTheme.typography.titleMedium.copy(color = PaperPalette.PrimaryInk),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
        )
        if (kind is SpanKind.Date) {
            if (onRemind != null && kind.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() > System.currentTimeMillis()) {
                PaperMenuRow(stringResource(R.string.set_reminder), PaperIcons.MorphBell, {
                    onDismiss()
                    onRemind(kind)
                })
            }
        } else {
            PaperMenuRow(stringResource(R.string.open), PaperIcons.MorphExternalLink, {
                onDismiss()
                openIntent(kind)?.let { context.leaveFor(it) }
            })
        }
        PaperMenuRow(stringResource(R.string.copy), PaperIcons.MorphDuplicate, {
            onDismiss()
            onCopy(span.text)
        })
        if (kind is SpanKind.Date) {
            PaperMenuRow(stringResource(R.string.add_to_calendar), PaperIcons.MorphExternalLink, { isLeaving = true })
        }
        if (onEdit != null) {
            PaperMenuRow(stringResource(R.string.edit), PaperIcons.MorphEdit, {
                onDismiss()
                onEdit()
            })
        }
    }
    if (isLeaving && kind is SpanKind.Date) {
        PaperAlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.leaving_title), style = MaterialTheme.typography.titleLarge) },
            text = { Text(stringResource(R.string.leaving_calendar)) },
            confirmButton = {
                PaperButton(primary = true, onClick = {
                    onDismiss()
                    context.leaveFor(calendarIntent(kind, noteTitle))
                }) { Text(stringResource(R.string.continue_label)) }
            },
            dismissButton = { PaperButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
        )
    }
}
