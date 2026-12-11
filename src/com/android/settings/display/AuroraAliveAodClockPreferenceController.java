/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.settings.display;

import android.content.Context;
import android.provider.Settings;

import androidx.preference.Preference;

import com.android.settings.R;
import com.android.settings.core.TogglePreferenceController;

/** Toggles whether OpenAlive's custom AOD clock replaces the system AOD clock. */
public class AuroraAliveAodClockPreferenceController extends TogglePreferenceController {
    public AuroraAliveAodClockPreferenceController(Context context, String key) {
        super(context, key);
    }

    @Override
    public int getAvailabilityStatus() {
        return AuroraAliveSettingsObserver.isWallpaperSupported(mContext)
                ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
    }

    @Override
    public int getSliceHighlightMenuRes() {
        return R.string.menu_key_display;
    }

    @Override
    public boolean isChecked() {
        return Settings.Secure.getInt(mContext.getContentResolver(),
                AuroraAliveSettingsObserver.AOD_CLOCK_KEY, 1) == 1;
    }

    @Override
    public boolean setChecked(boolean isChecked) {
        return Settings.Secure.putInt(mContext.getContentResolver(),
                AuroraAliveSettingsObserver.AOD_CLOCK_KEY, isChecked ? 1 : 0);
    }

    @Override
    public void updateState(Preference preference) {
        super.updateState(preference);
        final boolean aod = Settings.Secure.getInt(mContext.getContentResolver(),
                Settings.Secure.DOZE_ALWAYS_ON, 0) == 1;
        preference.setEnabled(aod);
        preference.setSummary(aod ? R.string.aurora_alive_aod_clock_summary
                : R.string.aurora_alive_aod_wallpaper_needs_aod);
    }
}
