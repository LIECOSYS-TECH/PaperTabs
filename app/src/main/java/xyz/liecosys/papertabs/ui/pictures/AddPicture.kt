// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.io.File
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.settings.AppSettings
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import xyz.liecosys.papertabs.ui.security.AppLockSession

internal const val MOST_AT_ONCE = 20
private const val CAMERA_FOLDER = "camera"
private const val OWN_FILES = ".fileprovider"

internal fun cameraFolder(context: Context) = File(context.cacheDir, CAMERA_FOLDER)

internal fun fromOthers(context: Context, uris: List<Uri?>): List<Uri> = uris.filterNotNull()
    .filter {
        it.scheme == "content" && it.authority?.substringAfterLast('@')?.equals(context.packageName + OWN_FILES, ignoreCase = true) == false
    }
    .take(MOST_AT_ONCE)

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
    val asksSize by AppSettings.fullPictures.collectAsStateWithLifecycle()
    var chosen by rememberSaveable(stateSaver = Chosen) { mutableStateOf<Pair<List<Uri>, File?>?>(null) }
    val take: (List<Uri>, File?) -> Unit = { uris, file ->
        if (asksSize) chosen = uris to file else onImport(uris, false, file)
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MOST_AT_ONCE)) { uris ->
        if (uris.isNotEmpty()) take(uris, null)
    }
    val audio = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) onAudio(uris.take(MOST_AT_ONCE))
    }
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val file = shot?.let { name -> File(cameraFolder(context), name) }
        shot = null
        if (file != null && file.length() > 0L) take(listOf(Uri.fromFile(file)), file) else file?.delete()
    }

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
            val file = File(cameraFolder(context).apply { mkdirs() }, "${System.nanoTime()}.jpg")
            val intent = cameraIntent(context, file)
            leaveAppOnce {
                shot = file.name
                AppLockSession.beginBriefExit()
                runCatching { camera.launch(intent) }.onFailure { shot = null }
            }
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
