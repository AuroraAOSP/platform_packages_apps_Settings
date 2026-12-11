/*
 * Copyright (C) 2026 AuroraAOSP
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

package com.android.settings.display;

import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

import com.android.settings.R;

/** Quick Settings tile for one-tap Aurora Ultra Dim (极暗模式) toggle. */
public class AuroraExtraDimTileService extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        updateTile();
    }

    @Override
    public void onClick() {
        super.onClick();
        final boolean next = !AuroraDisplayOpticsHelper.isExtraDimEnabled(this);
        AuroraDisplayOpticsHelper.setExtraDimEnabled(this, next);
        updateTile();
    }

    private void updateTile() {
        final Tile tile = getQsTile();
        if (tile == null) return;
        final boolean enabled = AuroraDisplayOpticsHelper.isExtraDimEnabled(this);
        tile.setState(enabled ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(getString(R.string.aurora_extra_dim_title));
        tile.setSubtitle(enabled
                ? getString(R.string.aurora_extra_dim_summary_active,
                        AuroraDisplayOpticsHelper.getExtraDimIntensity(this))
                : getString(R.string.aurora_display_state_off));
        tile.updateTile();
    }
}
