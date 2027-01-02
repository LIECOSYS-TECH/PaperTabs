// Copyright (c) 2026-present LIECOSYS. All rights reserved. See LICENSE.md.
package xyz.liecosys.papertabs.quickcapture

import android.annotation.SuppressLint
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import xyz.liecosys.papertabs.R

class QuickCaptureTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_INACTIVE
            label = getString(R.string.tile_new_papertab)
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun { launchQuickCapture() }
        } else {
            launchQuickCapture()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchQuickCapture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(writeNotePending(this, 1001))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(writeNoteIntent(this))
        }
    }
}
