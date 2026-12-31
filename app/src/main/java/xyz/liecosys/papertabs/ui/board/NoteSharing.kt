// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.TextLimits
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.local.NoteWithLines
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureBitmaps
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.sketch.ExportLook
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchFormat
import xyz.liecosys.papertabs.data.sketch.SketchShare
import xyz.liecosys.papertabs.data.sketch.StoredSketch
import xyz.liecosys.papertabs.data.voice.lengthText
import xyz.liecosys.papertabs.ui.components.PaperSonarController
import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import xyz.liecosys.papertabs.ui.security.AppLockSession

internal const val NOTE_PICTURE_WIDTH = 960

object NoteSharing {

    fun cleanupTempFiles(context: Context, olderThanMs: Long = 0L) {
        val before = System.currentTimeMillis() - olderThanMs
        val dir = File(context.cacheDir, "shared_notes")
        if (dir.exists()) {
            dir.listFiles()?.filter { olderThanMs == 0L || it.lastModified() <= before }?.forEach { runCatching { it.delete() } }
        }
    }

    internal suspend fun shareWithPictures(
        context: Context,
        store: PictureStore,
        text: String,
        pictures: List<Picture>,
        format: SketchFormat = SketchFormat.Png
    ) {
        val types = HashSet<String>()
        val files = withContext(Dispatchers.IO) {
            cleanupTempFiles(context)
            val dir = File(context.cacheDir, "shared_notes").apply { mkdirs() }
            pictures.mapIndexed { index, picture ->
                val exported = requireNotNull(exportedOf(store, picture, format))
                types.add(exported.type)
                File(dir, "papertabs_picture_${index + 1}.${exported.extension}").also { it.writeBytes(exported.bytes) }
            }
        }
        val isLong = text.length > TextLimits.MESSAGE_CHARS
        val withText = if (!isLong) files else files + withContext(Dispatchers.IO) {
            types.add("text/plain")
            File(File(context.cacheDir, "shared_notes"), "papertabs_note.txt").also { it.writeText(text) }
        }
        val uris = ArrayList(withText.map { FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", it) })
        val title = context.getString(R.string.app_name)
        val clip = ClipData.newUri(context.contentResolver, title, uris.first())
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE)
            .setType(types.singleOrNull() ?: if (types.all { it.startsWith("image/") }) "image/*" else "*/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.clipData = clip
        if (text.isNotEmpty() && !isLong) intent.putExtra(Intent.EXTRA_TEXT, text)
        startSharing(context, intent)
        if (isLong) PaperSonarController.show(context.getString(R.string.shared_as_file))
    }

    suspend fun shareNoteAsPng(context: Context, noteWithLines: NoteWithLines, store: PictureStore? = null) {
        val colors = PictureColors(noteWithLines.note.colorHex)
        val spoken = noteWithLines.copy(lines = noteWithLines.lines.map { line ->
            val voice = line.picture?.let(Picture::read)?.voice ?: return@map line
            line.copy(
                text = "\u266A " + context.getString(R.string.voice_note) + " " + lengthText(voice.durationMs),
                lineType = NoteLineEntity.TYPE_TEXT,
                picture = null
            )
        })
        val file = withContext(Dispatchers.Default) {
            cleanupTempFiles(context)
            val bitmaps = noteWithLines.lines.mapNotNull { line ->
                val stored = line.picture ?: return@mapNotNull null
                val shown = store?.let { pictures ->
                    Picture.read(stored)?.let { PictureBitmaps.load(pictures, it, NOTE_PICTURE_WIDTH, colors.isDark) }
                }
                    ?: return@mapNotNull null
                stored to shown
            }.toMap()
            val picture = NotePicture(context, spoken, colors, bitmaps).drawn()
            val dir = File(context.cacheDir, "shared_notes").apply { mkdirs() }
            val outFile = File(dir, "papertabs_${noteWithLines.note.id}.png")
            try {
                withContext(Dispatchers.IO) {
                    FileOutputStream(outFile).use { check(picture.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                }
            } finally {
                picture.recycle()
            }
            outFile
        }
        val title = noteWithLines.note.title.trim().takeUnless { it.isEmpty() || noteWithLines.note.isLocked }
        shareFile(context, file, "image/png", title ?: context.getString(R.string.app_name))
    }

    internal suspend fun sharePicture(context: Context, store: PictureStore, picture: Picture) {
        val (file, type) = withContext(Dispatchers.IO) {
            cleanupTempFiles(context)
            val exported = requireNotNull(exportedOf(store, picture))
            val dir = File(context.cacheDir, "shared_notes").apply { mkdirs() }
            File(dir, "papertabs_picture.${exported.extension}").also { it.writeBytes(exported.bytes) } to exported.type
        }
        shareFile(context, file, type, context.getString(R.string.app_name))
    }

    internal suspend fun shareSketch(
        context: Context,
        store: PictureStore,
        sketch: Sketch,
        format: SketchFormat,
        look: ExportLook = ExportLook()
    ) {
        val file = withContext(Dispatchers.Default) {
            cleanupTempFiles(context)
            val dir = File(context.cacheDir, "shared_notes").apply { mkdirs() }
            File(dir, "papertabs_drawing.${format.extension}").also { it.writeBytes(exportedOf(store, sketch, format, look).bytes) }
        }
        shareFile(context, file, format.type, context.getString(R.string.app_name))
    }

    internal suspend fun shareDrawingFile(context: Context, stored: StoredSketch, passphrase: String?) {
        val file = withContext(Dispatchers.Default) {
            cleanupTempFiles(context)
            val dir = File(context.cacheDir, "shared_notes").apply { mkdirs() }
            File(dir, "PaperTabs-drawing.${SketchShare.EXTENSION}").also { it.writeBytes(SketchShare.write(stored, passphrase)) }
        }
        shareFile(context, file, SketchShare.TYPE, file.name)
    }

    fun shareText(context: Context, text: String, fileName: String) {
        if (text.length <= TextLimits.MESSAGE_CHARS) {
            startSharing(context, Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))
            return
        }
        cleanupTempFiles(context)
        val file = File(File(context.cacheDir, "shared_notes").apply { mkdirs() }, "$fileName.txt")
        file.writeText(text)
        shareFile(context, file, "text/plain", file.name)
        PaperSonarController.show(context.getString(R.string.shared_as_file))
    }

    private fun shareFile(context: Context, file: File, type: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        startSharing(
            context,
            Intent(Intent.ACTION_SEND)
                .setType(type)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_TITLE, title)
                .also { it.clipData = ClipData.newUri(context.contentResolver, title, uri) }
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    }

    private fun startSharing(context: Context, intent: Intent) = leaveAppOnce {
        AppLockSession.beginBriefExit()
        context.startActivity(Intent.createChooser(intent, context.getString(R.string.share_note)))
    }
}
