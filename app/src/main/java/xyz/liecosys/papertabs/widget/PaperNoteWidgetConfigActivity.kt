// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import xyz.liecosys.papertabs.ui.security.OverlayGuard
import xyz.liecosys.papertabs.ui.components.paperBorder
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.theme.FontStyleStore
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.ThemeMode
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.fragment.app.FragmentActivity
import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.security.BiometricHelper

class WidgetSetupSession : ViewModel() {
    var verified by mutableStateOf(false)
}

class PaperNoteWidgetConfigActivity : FragmentActivity() {

    private val session: WidgetSetupSession by viewModels()

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) session.verified = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        OverlayGuard.hideOverlays(window)
        FontStyleStore.init(this)
        if (FontStyleStore.flagSecureEnabled.value) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        setResult(RESULT_CANCELED)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val repository = (application as PaperTabsApp).repository

        setContent {
            val fontStyle by FontStyleStore.currentStyle.collectAsStateWithLifecycle()
            val themeMode by FontStyleStore.themeMode.collectAsStateWithLifecycle()

            PaperTabsTheme(fontStyle = fontStyle, themeMode = themeMode) {
                val appLockEnabled by FontStyleStore.appLockEnabled.collectAsStateWithLifecycle()
                if (appLockEnabled && !session.verified) {
                    val promptUnlock = {
                        if (BiometricHelper.canAuthenticate(this@PaperNoteWidgetConfigActivity)) {
                            BiometricHelper.authenticate(
                                activity = this@PaperNoteWidgetConfigActivity,
                                title = "Unlock PaperTabs",
                                subtitle = "Verify your identity to pick a note for this widget",
                                unlockNotes = false,
                                onSuccess = { session.verified = true },
                                onError = { finish() }
                            )
                        } else {
                            finish()
                        }
                    }
                    LaunchedEffect(Unit) { promptUnlock() }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(PaperPalette.BoardCanvas)
                            .windowInsetsPadding(WindowInsets.safeDrawing)
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "PaperTabs is locked",
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PaperPalette.PrimaryInk
                                )
                            )
                            PaperButton(primary = true, onClick = { promptUnlock() }) {
                                Text("Unlock")
                            }
                            PaperButton(onClick = { finish() }) {
                                Text("Cancel")
                            }
                        }
                    }
                    return@PaperTabsTheme
                }
                var notes by remember { mutableStateOf<List<NoteWithLines>>(emptyList()) }
                var widgetAlpha by remember {
                    mutableFloatStateOf(PaperNoteWidgetPrefs.getWidgetAlpha(this, appWidgetId))
                }
                var widgetTheme by remember {
                    mutableStateOf(PaperNoteWidgetPrefs.getWidgetTheme(this, appWidgetId))
                }
                val scope = rememberCoroutineScope()

                LaunchedEffect(Unit) {
                    notes = repository.getUnlockedNotesOnce()
                }

                val selectAndFinish: (Long) -> Unit = { noteId ->
                    PaperNoteWidgetPrefs.setShownWithAppLock(
                        this,
                        appWidgetId,
                        appLockEnabled && session.verified && noteId > 0L
                    )
                    PaperNoteWidgetPrefs.setSelectedNoteId(this, appWidgetId, noteId)
                    PaperNoteWidgetPrefs.setWidgetAlpha(this, appWidgetId, widgetAlpha)
                    PaperNoteWidgetPrefs.setWidgetTheme(this, appWidgetId, widgetTheme)
                    scope.launch {
                        PaperNoteWidgetUpdater.updateWidget(
                            this@PaperNoteWidgetConfigActivity,
                            appWidgetId
                        )
                        val resultValue = Intent().putExtra(
                            AppWidgetManager.EXTRA_APPWIDGET_ID,
                            appWidgetId
                        )
                        setResult(RESULT_OK, resultValue)
                        finish()
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(PaperPalette.BoardCanvas)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = "Choose a PaperTab",
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 24.sp,
                            color = PaperPalette.PrimaryInk
                        )
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Locked notes are excluded from home-screen widgets",
                        style = MaterialTheme.typography.labelSmall.copy(
                            color = PaperPalette.MutedOliveTaupe
                        )
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(PaperPalette.PastelSkyBlue.copy(alpha = widgetAlpha))
                            .paperBorder(1.dp, PaperPalette.SwatchBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Widget Opacity",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PaperPalette.PrimaryInk
                                )
                            )
                            Text(
                                text = "${(widgetAlpha * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PaperPalette.PrimaryInk
                                )
                            )
                        }
                        Slider(
                            value = widgetAlpha,
                            onValueChange = { widgetAlpha = it },
                            valueRange = 0.25f..1.0f
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(PaperPalette.LineBoxFill)
                            .paperBorder(1.dp, PaperPalette.SwatchBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "Widget Theme",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                color = PaperPalette.PrimaryInk
                            )
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                ThemeMode.SYSTEM to "System",
                                ThemeMode.LIGHT to "Light",
                                ThemeMode.DARK to "Dark"
                            ).forEach { (mode, label) ->
                                val selected = widgetTheme == mode
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) PaperPalette.PastelSkyBlue else PaperPalette.BoardCanvas
                                        )
                                        .paperBorder(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) PaperPalette.PrimaryInk else PaperPalette.CardBorder,
                                            shape = RoundedCornerShape(10.dp)
                                        )
                                        .paperPress(pressScale = 0.96f) { widgetTheme = mode }
                                        .padding(vertical = 8.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 13.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = PaperPalette.PrimaryInk
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 24.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(PaperPalette.PastelSkyBlue.copy(alpha = widgetAlpha))
                                    .paperBorder(
                                        width = 1.dp,
                                        color = PaperPalette.SwatchBorder,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .paperPress(pressScale = 0.97f) {
                                        selectAndFinish(PaperNoteWidgetPrefs.MOST_RECENT_NOTE_ID)
                                    }
                                    .padding(14.dp)
                            ) {
                                Text(
                                    text = "Most recently updated note",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PaperPalette.PrimaryInk
                                    )
                                )
                                Text(
                                    text = "Automatically follows your latest edited note",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        color = PaperPalette.MutedOliveTaupe
                                    )
                                )
                            }
                        }

                        items(notes, key = { it.note.id }) { item ->
                            val title = item.note.title.trim()
                            val firstLine = item.sortedLines()
                                .firstOrNull { it.text.isNotBlank() }?.text.orEmpty()
                            val cardColor = PaperPalette.colorFromHex(item.note.colorHex).copy(alpha = widgetAlpha)

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(cardColor)
                                    .paperBorder(1.dp, PaperPalette.CardBorder, RoundedCornerShape(14.dp))
                                    .paperPress(pressScale = 0.97f) { selectAndFinish(item.note.id) }
                                    .padding(14.dp)
                            ) {
                                if (title.isNotEmpty()) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = PaperPalette.PrimaryInk
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (firstLine.isNotEmpty()) {
                                    Text(
                                        text = firstLine,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 14.sp,
                                            color = PaperPalette.PrimaryInk
                                        ),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else if (title.isEmpty()) {
                                    Text(
                                        text = "Empty note",
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontSize = 14.sp,
                                            fontStyle = FontStyle.Italic,
                                            color = PaperPalette.EmptyNoteInk
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
