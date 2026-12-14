/*
 * Copyright (C) 2026 The AuroraAOSP Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.settings.aurora.keymapper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.android.settings.R

/**
 * Software 3-state Alert Slider Quick Settings tile: cycles Ring -> Vibrate -> Silent seamlessly.
 */
class AuroraAlertSliderTileService : TileService() {

    private val ringerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refreshTile()
        }
    }

    override fun onStartListening() {
        super.onStartListening()
        registerReceiver(
            ringerReceiver,
            IntentFilter(AudioManager.RINGER_MODE_CHANGED_ACTION),
            Context.RECEIVER_NOT_EXPORTED,
        )
        refreshTile()
    }

    override fun onStopListening() {
        runCatching { unregisterReceiver(ringerReceiver) }
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val am = getSystemService(AudioManager::class.java) ?: return
        val next = when (am.ringerModeInternal) {
            AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
            AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
            else -> AudioManager.RINGER_MODE_NORMAL
        }
        am.ringerModeInternal = next
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val am = getSystemService(AudioManager::class.java) ?: return
        when (am.ringerModeInternal) {
            AudioManager.RINGER_MODE_SILENT -> {
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(R.string.aurora_alert_slider_silent)
            }
            AudioManager.RINGER_MODE_VIBRATE -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = getString(R.string.aurora_alert_slider_vibrate)
            }
            else -> {
                tile.state = Tile.STATE_ACTIVE
                tile.subtitle = getString(R.string.aurora_alert_slider_ring)
            }
        }
        tile.label = getString(R.string.aurora_alert_slider_tile_label)
        tile.updateTile()
    }
}
