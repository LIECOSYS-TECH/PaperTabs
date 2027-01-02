// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.pictures

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.SonarTone
import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import xyz.liecosys.papertabs.ui.components.paperPress
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.theme.PaperPalette
import xyz.liecosys.papertabs.ui.theme.PaperTokens

internal const val MOST_AT_ONCE = 20
private const val CAMERA_FOLDER = "camera"
private const val OWN_FILES = ".fileprovider"

internal fun cameraFolder(context: Context) = File(context.cacheDir, CAMERA_FOLDER)

internal fun fromOthers(context: Context, uris: List<Uri?>): List<Uri> = uris.filterNotNull()
    .filter {
        it.scheme == "content" && it.authority?.substringAfterLast('@')?.equals(context.packageName + OWN_FILES, ignoreCase = true) == false
    }
    .take(MOST_AT_ONCE + 1)

internal fun sayIfTooMany(context: Context, uris: List<Uri>) {
    if (uris.size > MOST_AT_ONCE) PaperSonarController.show(context.getString(R.string.only_first_added), tone = SonarTone.WARNING)
}

internal fun imagesIn(context: Context, clip: ClipData?): List<Uri> {
    if (clip == null) return emptyList()
    val isImage = (0 until clip.description.mimeTypeCount).any { clip.description.getMimeType(it).startsWith("image/") }
    if (!isImage) return emptyList()
    return fromOthers(context, (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri })
}

private val Chosen = listSaver<Pair<List<Uri>, File?>?, String>(
    save = { chosen -> if (chosen == null) emptyList() else listOf(chosen.second?.path.orEmpty()) + chosen.first.map { it.toString() } },
    restore = { kept -> kept.drop(1).map(Uri::parse) to kept.first().takeIf { it.isNotEmpty() }?.let(::File) }
)

@Composable
internal fun AddPicture(
    isOpen: Boolean,
    onClose: () -> Unit,
    dropped: List<Uri>?,
    onDroppedTaken: () -> Unit,
    onSketch: () -> Unit,
    onVoice: () -> Unit,
    onAudio: (List<Uri>) -> Unit,
    onImport: (List<Uri>, Boolean, File?) -> Unit
) {
    val context = LocalContext.current
    val addFailed = stringResource(R.string.picture_add_failed)
    val asksSize by AppSettings.fullPictures.collectAsStateWithLifecycle()
    var chosen by rememberSaveable(stateSaver = Chosen) { mutableStateOf<Pair<List<Uri>, File?>?>(null) }
    val take: (List<Uri>, File?) -> Unit = { uris, file ->
        if (asksSize) chosen = uris to file else onImport(uris, false, file)
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MOST_AT_ONCE)) { uris ->
        if (uris.isNotEmpty()) take(uris, null)
    }
    val audio = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) onAudio(uris.take(MOST_AT_ONCE + 1))
    }
    val takePhoto = rememberCamera { uri, file -> take(listOf(uri), file) }

    LaunchedEffect(dropped) {
        if (dropped != null) {
            take(dropped, null)
            onDroppedTaken()
        }
    }

    PaperMenuSheet(expanded = isOpen, onDismissRequest = onClose) {
        PaperMenuRow(stringResource(R.string.voice_note), PaperIcons.MorphMic, onClick = {
            onClose()
            onVoice()
        })
        PaperMenuRow(stringResource(R.string.voice_audio_file), PaperIcons.MorphAudioFile, onClick = {
            onClose()
            leaveAppOnce {
                AppLockSession.beginBriefExit()
                audio.launch(arrayOf("audio/*"))
            }
        })
        PaperMenuRow(stringResource(R.string.drawing_board), PaperIcons.MorphSketch, onClick = {
            onClose()
            onSketch()
        })
        PaperMenuRow(stringResource(R.string.from_gallery), PaperIcons.MorphPicture, onClick = {
            onClose()
            leaveAppOnce {
                AppLockSession.beginBriefExit()
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        })
        PaperMenuRow(stringResource(R.string.take_photo), PaperIcons.MorphCamera, onClick = {
            onClose()
            takePhoto()
        })
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val canPaste = remember(isOpen) {
            clipboard.primaryClipDescription?.let { about ->
                (0 until about.mimeTypeCount).any { about.getMimeType(it).startsWith("image/") }
            } == true
        }
        PaperMenuRow(stringResource(R.string.paste_picture), PaperIcons.MorphDuplicate, enabled = canPaste, onClick = {
            onClose()
            val uris = imagesIn(context, clipboard.primaryClip)
            if (uris.isNotEmpty()) take(uris, null)
            else PaperSonarController.show(addFailed, tone = SonarTone.DESTRUCTIVE)
        })
    }

    SizeQuestion(
        isOpen = chosen != null,
        onCancel = {
            chosen?.second?.delete()
            chosen = null
        }
    ) { isFull ->
        chosen?.let { (uris, file) -> onImport(uris, isFull, file) }
        chosen = null
    }
}

@Composable
internal fun rememberCamera(onPhoto: (Uri, File) -> Unit): () -> Unit {
    val context = LocalContext.current
    val noCamera = stringResource(R.string.no_camera)
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val file = shot?.let { name -> File(cameraFolder(context), name) }
        shot = null
        if (file != null && file.length() > 0L) onPhoto(Uri.fromFile(file), file) else file?.delete()
    }
    return {
        val file = File(cameraFolder(context).apply { mkdirs() }, "${System.nanoTime()}.jpg")
        val intent = cameraIntent(context, file)
        leaveAppOnce {
            shot = file.name
            AppLockSession.beginBriefExit()
            runCatching { camera.launch(intent) }.onFailure {
                shot = null
                AppLockSession.endBriefExit()
                PaperSonarController.show(noCamera, tone = SonarTone.WARNING)
            }
        }
    }
}

@Composable
internal fun NotePictures(store: PictureStore, pictures: List<Picture>, onChoose: (Picture) -> Unit) = FlowRow(
    modifier = Modifier.fillMaxWidth().padding(horizontal = PaperTokens.Space4, vertical = PaperTokens.Space2),
    horizontalArrangement = Arrangement.spacedBy(PaperTokens.Space2),
    verticalArrangement = Arrangement.spacedBy(PaperTokens.Space2)
) {
    pictures.forEach { picture ->
        val loaded = rememberPicture(store, picture, NOTE_PICTURE_SIDE)
        val label = stringResource(R.string.picture)
        Box(
            Modifier
                .size(96.dp)
                .paperPress { onChoose(picture) }
                .clip(RoundedCornerShape(PaperTokens.CornerMedium))
                .background(PaperPalette.CanvasWell)
                .semantics { contentDescription = label }
        ) {
            loaded.bitmap?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
        }
    }
}

private const val NOTE_PICTURE_SIDE = 400

@Composable
private fun SizeQuestion(isOpen: Boolean, onCancel: () -> Unit, onAdd: (Boolean) -> Unit) {
    PaperMenuSheet(expanded = isOpen, onDismissRequest = onCancel) {
        PaperMenuRow(stringResource(R.string.add_smaller), PaperIcons.MorphPicture, onClick = { onAdd(false) })
        PaperMenuRow(stringResource(R.string.add_full_quality), PaperIcons.MorphStorage, onClick = { onAdd(true) })
    }
}

private fun cameraIntent(context: Context, file: File): Intent {
    val target = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
        .putExtra(MediaStore.EXTRA_OUTPUT, target)
        .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    intent.clipData = ClipData.newRawUri(null, target)
    return intent
}
