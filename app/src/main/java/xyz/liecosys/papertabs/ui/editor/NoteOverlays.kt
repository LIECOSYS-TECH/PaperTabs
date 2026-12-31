// Copyright (c) 2026 LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.ui.editor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.Clipboard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import xyz.liecosys.papertabs.R
import xyz.liecosys.papertabs.data.pictures.Picture
import xyz.liecosys.papertabs.ui.board.NoteSharing
import xyz.liecosys.papertabs.ui.components.LocalAlwaysPrivateKeyboard
import xyz.liecosys.papertabs.ui.components.leaveAppOnce
import xyz.liecosys.papertabs.ui.pictures.BoardCrop
import xyz.liecosys.papertabs.ui.pictures.PictureViewer
import xyz.liecosys.papertabs.ui.pictures.ViewedPicture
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
                        leaveAppOnce {
                            AppLockSession.beginBriefExit()
                            sketchPhotoLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        }
                    },
                    onClosed = viewModel::closeSketch
                )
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
