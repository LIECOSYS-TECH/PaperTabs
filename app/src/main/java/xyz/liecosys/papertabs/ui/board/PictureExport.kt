// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureBitmaps
import xyz.liecosys.papertabs.data.pictures.PictureImport
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.data.sketch.ExportLook
import xyz.liecosys.papertabs.data.sketch.Sketch
import xyz.liecosys.papertabs.data.sketch.SketchExport
import xyz.liecosys.papertabs.data.sketch.SketchFormat
import xyz.liecosys.papertabs.data.voice.VoiceExport
import xyz.liecosys.papertabs.ui.editor.MarkedLine
import xyz.liecosys.papertabs.ui.editor.NoteText
import xyz.liecosys.papertabs.ui.editor.writeNote

private const val EXPORT_QUALITY = 92

internal class ExportedPicture(val extension: String, val type: String, val writeTo: (OutputStream) -> Unit) {
    constructor(bytes: ByteArray, extension: String, type: String) : this(extension, type, { it.write(bytes) })

    fun writeTo(file: File) = file.outputStream().use(writeTo)
}

internal fun exportedOf(store: PictureStore, picture: Picture, format: SketchFormat = SketchFormat.Png): ExportedPicture? {
    if (picture.isVoice) {
        if (!VoiceExport.isWhole(store, picture)) return null
        return ExportedPicture("aac", "audio/aac") { VoiceExport.write(store, picture, it) }
    }
    if (picture.isSketch) return exportedOf(store, store.sketch(picture).sketch, format)
    val stored = store.read(picture) ?: return null
    val isPng = stored.size > 1 && stored[0] == 0x89.toByte() && stored[1] == 'P'.code.toByte()
    fun made(bytes: ByteArray) = if (isPng) ExportedPicture(bytes, "png", "image/png") else ExportedPicture(bytes, "jpg", "image/jpeg")
    if (!picture.isEdited) return made(stored)
    val bitmap = listOf(1, 2, 4).firstNotNullOfOrNull {
        PictureBitmaps.load(store, picture, PictureImport.LARGEST_SIDE / it)
    } ?: return null
    val shape = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
    return made(ByteArrayOutputStream().also { check(bitmap.compress(shape, EXPORT_QUALITY, it)) }.toByteArray())
}

internal fun exportedOf(store: PictureStore, sketch: Sketch, format: SketchFormat, look: ExportLook = ExportLook()) =
    ExportedPicture(SketchExport.write(store.context, sketch, format, look), format.extension, format.type)

internal fun writeNoteWithPictures(
    zip: ZipOutputStream, store: PictureStore, base: String, title: String, lines: List<NoteLineEntity>,
    format: SketchFormat = SketchFormat.Png
): Int {
    var number = 0
    var missing = 0
    val marked = lines.mapNotNull { line ->
        if (line.lineType != NoteLineEntity.TYPE_PICTURE) return@mapNotNull MarkedLine(line.lineType, line.text, line.isChecked, line.isIndented)
        val picture = line.picture?.let(Picture::read) ?: return@mapNotNull null
        val exported = runCatching { exportedOf(store, picture, format) }.getOrNull()
        if (exported == null) {
            missing++
            return@mapNotNull MarkedLine(
                NoteLineEntity.TYPE_TEXT,
                if (picture.isVoice) "[Voice note: can't be read]" else "[Picture: can't be read]"
            )
        }
        val name = "$base-${++number}.${exported.extension}"
        zip.putNextEntry(ZipEntry(name))
        exported.writeTo(zip)
        zip.closeEntry()
        if (picture.isVoice) {
            MarkedLine(NoteLineEntity.TYPE_TEXT, "[Voice note](<${name.substringAfterLast('/')}>)")
        } else {
            MarkedLine(NoteLineEntity.TYPE_PICTURE, name.substringAfterLast('/'))
        }
    }
    zip.putNextEntry(ZipEntry("$base.md"))
    zip.write(writeNote(title, marked, NoteText.Markdown).toByteArray())
    zip.closeEntry()
    return missing
}
