// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.ui.board.NoteSharing
import xyz.liecosys.papertabs.ui.components.LocalAlwaysPrivateKeyboard
import xyz.liecosys.papertabs.ui.components.PaperIcons
import xyz.liecosys.papertabs.ui.components.PaperMenuRow
import xyz.liecosys.papertabs.ui.components.PaperMenuSheet
import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import xyz.liecosys.papertabs.ui.pictures.BoardCrop
import xyz.liecosys.papertabs.ui.pictures.NotePictures
import xyz.liecosys.papertabs.ui.pictures.PictureViewer
import xyz.liecosys.papertabs.ui.pictures.ViewedPicture
import xyz.liecosys.papertabs.ui.pictures.rememberCamera
import xyz.liecosys.papertabs.ui.security.AppLockSession
import xyz.liecosys.papertabs.ui.sketch.SketchScreen
import xyz.liecosys.papertabs.ui.sketch.replacePhoto

@Composable
internal fun NotePage.OpenPicture() {
    val viewing = linesController.viewing
    if (viewing != null && canUse) {
        val pictures by remember(fullState) {
            derivedStateOf {
                fullState.value.lines.mapNotNull { line ->
                    line.picture?.let(Picture::read)?.takeUnless { it.isSketch || it.isVoice }?.let { ViewedPicture(line.clientKey, it) }
                }
            }
        }
        key(viewing) {
            PictureViewer(
                retouch = viewModel.retouch,
                onRetouch = viewModel::retouching,
                store = viewModel.pictures,
                pictures = pictures,
                first = viewing,
                from = linesController.pictureBounds::get,
                canChange = uiState.isLoaded,
                onChange = { key, changed -> viewModel.changePicture(key, changed.write()) },
                onShare = { shared ->
                    guardLockedExport {
                        scope.launch {
                            runCatching { NoteSharing.sharePicture(context, viewModel.pictures, shared) }
                                .onFailure { if (it !is CancellationException) didNotWork(R.string.share_failed) }
                        }
                    }
                },
                onDelete = { key ->
                    linesController.deleteDropped(key)
                },
                onClosed = { linesController.viewing = null }
            )
        }
    }
}

@Composable
internal fun NotePage.OpenBoard(clipboard: Clipboard) {
    val sketchPhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) viewModel.importSketchPhoto(context, uri)
    }
    val sketching = viewModel.sketching
    var asksPhoto by rememberSaveable { mutableStateOf(false) }
    var showsNotePictures by rememberSaveable { mutableStateOf(false) }
    val takePhoto = rememberCamera { uri, file -> viewModel.importSketchPhoto(context, uri, file) }
    if (sketching != null && canUse) {
        key(sketching) {
            CompositionLocalProvider(LocalAlwaysPrivateKeyboard provides uiState.isLocked) {
                SketchScreen(
                    session = sketching,
                    from = { sketching.key?.let { linesController.pictureBounds[it] } },
                    clipboard = clipboard,
                    onSave = { done -> viewModel.saveSketch(sketching, done) },
                    onDiscard = { viewModel.discardSketch(sketching) },
                    onDelete = {
                        val lineKey = sketching.key
                        if (lineKey != null) linesController.deleteDropped(lineKey)
                    },
                    onShare = { stored, window, isPicked -> guardLockedExport { sharedSketch = SharedSketch(stored, window, isPicked) } },
                    onCrop = { croppedPhoto = it },
                    onAddPhoto = {
                        asksPhoto = true
                    },
                    onClosed = viewModel::closeSketch
                )
                val inNote = viewModel.shownPictures().filter { !it.isSketch && !it.isVoice }
                PaperMenuSheet(expanded = asksPhoto, onDismissRequest = { asksPhoto = false }) {
                    PaperMenuRow(stringResource(R.string.from_gallery), PaperIcons.MorphPicture, onClick = {
                        asksPhoto = false
                        leaveAppOnce {
                            AppLockSession.beginBriefExit()
                            sketchPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    })
                    PaperMenuRow(stringResource(R.string.take_photo), PaperIcons.MorphCamera, onClick = {
                        asksPhoto = false
                        takePhoto()
                    })
                    if (inNote.isNotEmpty()) PaperMenuRow(stringResource(R.string.from_this_note), PaperIcons.MorphPage, onClick = {
                        asksPhoto = false
                        showsNotePictures = true
                    })
                }
                PaperMenuSheet(
                    expanded = showsNotePictures,
                    onDismissRequest = { showsNotePictures = false },
                    title = stringResource(R.string.from_this_note)
                ) {
                    NotePictures(viewModel.pictures, inNote) { picture ->
                        showsNotePictures = false
                        viewModel.putOnBoard(picture)
                    }
                }
                croppedPhoto?.let { photo ->
                    BoardCrop(viewModel.pictures, photo.image, { croppedPhoto = null }, {
                        croppedPhoto = null
                        didNotWork(R.string.picture_add_failed)
                    }) { image ->
                        croppedPhoto = null
                        sketching.replacePhoto(photo, image)
                    }
                }
            }
        }
    }
}
