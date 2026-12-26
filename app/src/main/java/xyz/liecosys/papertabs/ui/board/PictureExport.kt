// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.board

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import xyz.liecosys.papertabs.data.local.NoteLineEntity
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.data.pictures.PictureBitmaps
import xyz.liecosys.papertabs.data.pictures.PictureImport
import xyz.liecosys.papertabs.data.pictures.PictureStore
import xyz.liecosys.papertabs.ui.editor.MarkedLine
import xyz.liecosys.papertabs.ui.editor.NoteText
import xyz.liecosys.papertabs.ui.editor.writeNote

private const val EXPORT_QUALITY = 92

internal class ExportedPicture(val bytes: ByteArray, val isPng: Boolean) {
    val extension get() = if (isPng) "png" else "jpg"
    val type get() = if (isPng) "image/png" else "image/jpeg"
}

internal fun exportedOf(store: PictureStore, picture: Picture): ExportedPicture? {
    val stored = store.read(picture) ?: return null
    val isPng = stored.size > 1 && stored[0] == 0x89.toByte() && stored[1] == 'P'.code.toByte()
    if (!picture.isEdited) return ExportedPicture(stored, isPng)
    val bitmap = PictureBitmaps.load(store, picture, PictureImport.LARGEST_SIDE) ?: return null
    val format = if (isPng) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
    return ExportedPicture(ByteArrayOutputStream().also { check(bitmap.compress(format, EXPORT_QUALITY, it)) }.toByteArray(), isPng)
}

internal fun writeNoteWithPictures(zip: ZipOutputStream, store: PictureStore, base: String, title: String, lines: List<NoteLineEntity>) {
    var number = 0
    val marked = lines.mapNotNull { line ->
        if (line.lineType != NoteLineEntity.TYPE_PICTURE) return@mapNotNull MarkedLine(line.lineType, line.text, line.isChecked)
        val picture = line.picture?.let(Picture::read) ?: return@mapNotNull null
        val exported = checkNotNull(exportedOf(store, picture)) { "A picture could not be read." }
        val name = "$base-${++number}.${exported.extension}"
        zip.putNextEntry(ZipEntry(name))
        zip.write(exported.bytes)
        zip.closeEntry()
        MarkedLine(NoteLineEntity.TYPE_PICTURE, name.substringAfterLast('/'))
    }
    zip.putNextEntry(ZipEntry("$base.md"))
    zip.write(writeNote(title, marked, NoteText.Markdown).toByteArray())
    zip.closeEntry()
}
