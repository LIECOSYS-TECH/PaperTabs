// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.PaperTabsApp
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.local.FolderEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.repository.observeAllFolders
import xyz.liecosys.papertabs.data.searchWords
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.data.settings.ThemeMode
import xyz.liecosys.papertabs.ui.board.folderRows
import xyz.liecosys.papertabs.ui.board.isFoundBy
import xyz.liecosys.papertabs.ui.board.nameAmong
import xyz.liecosys.papertabs.ui.components.MorphIcon
import xyz.liecosys.papertabs.ui.components.PaperButton
import xyz.liecosys.papertabs.ui.components.PaperChip
import xyz.liecosys.papertabs.ui.components.PaperChips
import xyz.liecosys.papertabs.ui.components.PaperFieldShape
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperKeyboard
import xyz.liecosys.papertabs.ui.components.Text
import xyz.liecosys.papertabs.ui.components.brandTyping
import xyz.liecosys.papertabs.ui.components.paperBorder
import xyz.liecosys.papertabs.ui.components.paperPageWidth
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.components.paperSelected
import xyz.liecosys.papertabs.ui.components.paperTextFieldColors
import xyz.liecosys.papertabs.ui.security.OverlayGuard
import xyz.liecosys.papertabs.ui.security.OwnerCheck
import xyz.liecosys.papertabs.ui.theme.PaperMotion
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTabsTheme
import xyz.liecosys.papertabs.ui.theme.PaperTokens
import xyz.liecosys.papertabs.ui.theme.written

private const val SEARCH_FROM = 10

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
        AppSettings.init(this)
        if (AppSettings.flagSecureEnabled.value) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        setRecentsScreenshotEnabled(!AppSettings.appLockEnabled.value)
        setResult(RESULT_CANCELED)

        val appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)?.provider
        if (provider == null || provider.packageName != packageName) {
            finish()
            return
        }
        val isBoard = provider.className == PaperBoardWidgetReceiver::class.java.name

        setContent {
            val fontStyle by AppSettings.currentStyle.collectAsStateWithLifecycle()
            val themeMode by AppSettings.themeMode.collectAsStateWithLifecycle()
            PaperTabsTheme(fontStyle = fontStyle, themeMode = themeMode) {
                val isAppLocked by AppSettings.appLockEnabled.collectAsStateWithLifecycle()
                if (isAppLocked && !session.verified && !isBoard) {
                    WidgetSetupLocked(this, onVerified = { session.verified = true }, onCancel = ::finish)
                } else {
                    val scope = rememberCoroutineScope()
                    WidgetSetup(
                        appWidgetId = appWidgetId,
                        isBoard = isBoard,
                        onSave = { noteId, alpha, theme, folderId ->
                            if (!isBoard) {
                                val isShown = isAppLocked && session.verified && noteId > 0L
                                PaperNoteWidgetPrefs.setShownWithAppLock(this, appWidgetId, isShown)
                                PaperNoteWidgetPrefs.setSelectedNoteId(this, appWidgetId, noteId)
                            }
                            PaperNoteWidgetPrefs.setWidgetAlpha(this, appWidgetId, alpha)
                            PaperNoteWidgetPrefs.setWidgetTheme(this, appWidgetId, theme)
                            if (isBoard) PaperNoteWidgetPrefs.setFolderId(this, appWidgetId, folderId)
                            scope.launch {
                                PaperNoteWidgetUpdater.updateWidget(this@PaperNoteWidgetConfigActivity, appWidgetId, isBoard)
                                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                                finish()
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun WidgetSetupLocked(activity: FragmentActivity, onVerified: () -> Unit, onCancel: () -> Unit) {
    var problem by remember { mutableStateOf<String?>(null) }
    val title = stringResource(R.string.widget_setup_unlock)
    val reason = stringResource(R.string.widget_setup_unlock_about)
    val ask = {
        problem = null
        OwnerCheck.authenticate(
            activity = activity,
            title = title,
            subtitle = reason,
            unlockNotes = false,
            onSuccess = onVerified,
            onError = { problem = it }
        )
    }
    LaunchedEffect(Unit) { ask() }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PaperPalette.BoardCanvas)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
    ) {
        Text(
            text = stringResource(R.string.widget_setup_locked),
            style = MaterialTheme.typography.titleLarge,
            color = PaperPalette.PrimaryInk
        )
        problem?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = PaperPalette.DeleteIconTint)
        }
        PaperButton(primary = true, onClick = ask) { Text(stringResource(R.string.unlock)) }
        PaperButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) }
    }
}

@Composable
internal fun WidgetSetup(
    appWidgetId: Int,
    isBoard: Boolean,
    onSave: (noteId: Long, alpha: Float, theme: ThemeMode, folderId: Long?) -> Unit,
    load: suspend (Context) -> List<BoardRow> = ::loadWidgetChoices,
    folders: Flow<List<FolderEntity>>? = null
) {
    val context = LocalContext.current
    var alpha by rememberSaveable { mutableFloatStateOf(PaperNoteWidgetPrefs.getWidgetAlpha(context, appWidgetId)) }
    var theme by rememberSaveable { mutableStateOf(PaperNoteWidgetPrefs.getWidgetTheme(context, appWidgetId)) }
    val before = remember { PaperNoteWidgetPrefs.getSelectedNoteId(context, appWidgetId) }
    var chosen by rememberSaveable { mutableLongStateOf(before) }
    var folderId by rememberSaveable { mutableStateOf(PaperNoteWidgetPrefs.getFolderId(context, appWidgetId)) }
    val folders by remember {
        folders ?: if (isBoard) (context.applicationContext as PaperTabsApp).repository.observeAllFolders() else flowOf(emptyList())
    }.collectAsStateWithLifecycle(emptyList())
    var query by remember { mutableStateOf("") }
    val notes by produceState<List<BoardRow>?>(if (isBoard) emptyList() else null) {
        if (!isBoard) {
            value = withContext(Dispatchers.Default) {
                runCatching { load(context) }.getOrDefault(emptyList()).sortedByDescending { it.note.id == before }
            }
        }
    }
    val shown by animateFloatAsState(if (notes != null) 1f else 0f, PaperMotion.fade(), label = "loaded")
    val words = searchWords(query)
    val voiceWord = stringResource(R.string.voice_note)
    val found = notes.orEmpty().filter { row ->
        words.isEmpty() || NoteWithLines(row.note, listOfNotNull(row.line) + row.rest).isFoundBy(words, hideLockedTitles = true, voiceWord)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PaperPalette.BoardCanvas)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .paperPageWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 8.dp),
            modifier = Modifier.weight(1f).graphicsLayer { this.alpha = shown }
        ) {
            item {
                Text(
                    text = stringResource(if (isBoard) R.string.widget_setup_board else R.string.widget_setup_note),
                    style = MaterialTheme.typography.headlineLarge.copy(color = PaperPalette.PrimaryInk)
                )
            }
            item { WidgetLookPreview(notes?.firstOrNull { it.note.id == chosen }, isBoard, alpha, theme) }
            if (isBoard && folders.isNotEmpty()) item { FolderBox(folders, folderId) { folderId = it } }
            item { OpacityBox(alpha) { alpha = it } }
            item { ThemeBox(theme) { theme = it } }
            if (!isBoard) {
                if (notes.orEmpty().size > SEARCH_FROM) {
                    item {
                        NoteSearch(query) { query = it }
                    }
                }
                if (query.isBlank()) {
                    item {
                        ChoiceCard(PaperPalette.PastelSkyBlue, chosen <= 0L, { chosen = PaperNoteWidgetPrefs.MOST_RECENT_NOTE_ID }) {
                            CardText(stringResource(R.string.widget_setup_recent), isTitle = true)
                            CardText(stringResource(R.string.widget_setup_recent_about))
                        }
                    }
                }
                items(found, key = { it.note.id }) { row ->
                    NoteChoice(row, chosen == row.note.id) { chosen = row.note.id }
                }
                item { WidgetHint(notes.orEmpty().isNotEmpty(), found.isNotEmpty()) }
            }
        }
        PaperButton(primary = true, onClick = { onSave(chosen, alpha, theme, folderId) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.save))
        }
    }
}

@Composable
private fun WidgetLookPreview(row: BoardRow?, isBoard: Boolean, alpha: Float, theme: ThemeMode) {
    val context = LocalContext.current
    val ink = WidgetInk(context, theme)
    val paper = if (isBoard) ink.board else ink.paper(row?.note?.colorHex ?: PaperPalette.DefaultColorHex)
    val title = row?.note?.title?.trim().orEmpty().ifEmpty { stringResource(R.string.app_name) }
    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(PaperTokens.CornerMedium))) {
        listOf(Color(0xFFE8E2D6), Color(0xFF23303D)).forEach { wallpaper ->
            Box(modifier = Modifier.weight(1f).background(wallpaper).padding(12.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(PaperTokens.CornerMedium))
                        .background(paper.copy(alpha = alpha))
                        .padding(12.dp)
                ) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall.written(),
                        color = ink.text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (row == null) stringResource(R.string.preview_fruit) else row.line?.text.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = ink.quiet,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupBox(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
            .background(PaperPalette.CanvasWell)
            .paperBorder(1.dp, PaperPalette.SwatchBorder, RoundedCornerShape(PaperTokens.CornerMedium))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        content = content
    )
}

@Composable
private fun FolderBox(folders: List<FolderEntity>, chosen: Long?, onChoose: (Long?) -> Unit) = SetupBox {
    val shown = chosen?.takeIf { id -> folders.any { it.id == id } }
    Text(stringResource(R.string.widget_setup_shows), style = MaterialTheme.typography.bodyMedium, color = PaperPalette.PrimaryInk)
    Spacer(modifier = Modifier.height(8.dp))
    PaperChips {
        PaperChip(stringResource(R.string.widget_setup_all), shown == null, { onChoose(null) })
        folderRows(folders).forEach { row -> PaperChip(row.folder.nameAmong(folders), shown == row.folder.id, { onChoose(row.folder.id) }) }
    }
}

@Composable
private fun OpacityBox(alpha: Float, onChange: (Float) -> Unit) = SetupBox {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(R.string.widget_setup_opacity), style = MaterialTheme.typography.bodyMedium, color = PaperPalette.PrimaryInk)
        Text(
            "${(alpha * 100).roundToInt()}%",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Bold,
            color = PaperPalette.PrimaryInk
        )
    }
    Slider(
        value = alpha,
        onValueChange = onChange,
        valueRange = PaperNoteWidgetPrefs.MIN_ALPHA..1f,
        colors = SliderDefaults.colors(
            thumbColor = PaperPalette.AccentTint,
            activeTrackColor = PaperPalette.AccentTint,
            inactiveTrackColor = PaperPalette.MutedOliveTaupe.copy(alpha = 0.6f)
        )
    )
}

@Composable
private fun ThemeBox(theme: ThemeMode, onChange: (ThemeMode) -> Unit) = SetupBox {
    Text(stringResource(R.string.widget_setup_theme), style = MaterialTheme.typography.bodyMedium, color = PaperPalette.PrimaryInk)
    Spacer(modifier = Modifier.height(8.dp))
    PaperChips {
        listOf(
            ThemeMode.SYSTEM to R.string.theme_system,
            ThemeMode.LIGHT to R.string.theme_light,
            ThemeMode.DARK to R.string.theme_dark
        ).forEach { (mode, label) -> PaperChip(stringResource(label), theme == mode, { onChange(mode) }) }
    }
}

@Composable
private fun ChoiceCard(color: Color, isChosen: Boolean, onChoose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .paperPress(role = Role.RadioButton, onClick = onChoose)
            .clip(RoundedCornerShape(PaperTokens.CornerMedium))
            .background(color)
            .paperBorder(
                width = if (isChosen) 2.dp else 1.dp,
                color = if (isChosen) PaperPalette.AccentTint else PaperPalette.CardBorder,
                shape = RoundedCornerShape(PaperTokens.CornerMedium)
            )
            .paperSelected(isChosen)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), content = content)
        if (isChosen) {
            MorphIcon(PaperIcons.MorphCheck, contentDescription = null, tint = PaperPalette.AccentTint, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun CardText(text: String, isTitle: Boolean = false, color: Color = PaperPalette.PrimaryInk) {
    Text(
        text = text,
        style = (if (isTitle) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium).written(),
        color = color,
        maxLines = if (isTitle) 1 else 2,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun NoteSearch(query: String, onQuery: (String) -> Unit) {
    PaperKeyboard {
        OutlinedTextField(
            value = query,
            visualTransformation = brandTyping(),
            onValueChange = onQuery,
            singleLine = true,
            label = { Text(stringResource(R.string.widget_setup_search)) },
            shape = PaperFieldShape,
            colors = paperTextFieldColors(),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun NoteChoice(row: BoardRow, isChosen: Boolean, onChoose: () -> Unit) {
    ChoiceCard(PaperPalette.colorFromHex(row.note.colorHex), isChosen, onChoose) {
        val title = row.note.title.trim()
        val line = row.line?.text.orEmpty()
        if (title.isNotEmpty()) CardText(title, isTitle = true)
        if (line.isNotEmpty()) CardText(line)
        if (title.isEmpty() && line.isEmpty()) CardText(stringResource(R.string.empty_note), color = PaperPalette.EmptyNoteInk)
    }
}

@Composable
private fun WidgetHint(hasNotes: Boolean, hasFound: Boolean) {
    val hint = when {
        !hasNotes -> R.string.widget_setup_none
        !hasFound -> R.string.widget_setup_not_found
        else -> R.string.widget_setup_no_locked
    }
        Text(
            text = stringResource(hint),
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color = PaperPalette.MutedOliveTaupe,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        )
}
