/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.settings.display;

import android.content.Context;
import android.provider.Settings;

import com.android.settings.R;
import com.android.settings.core.TogglePreferenceController;

/** Toggles ambient-light-adaptive AOD brightness calculation. */
public class AuroraAodAutoBrightnessPreferenceController extends TogglePreferenceController {
    public AuroraAodAutoBrightnessPreferenceController(Context context, String key) {
        super(context, key);
    }

    @Override
    public int getAvailabilityStatus() {
        return AuroraAliveSettingsObserver.supportsAodWallpaper(mContext)
                ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
    }

    @Override
    public int getSliceHighlightMenuRes() {
        return R.string.menu_key_display;
    }

    @Override
    public boolean isChecked() {
        return AuroraAliveSettingsObserver.isAutoAodBrightnessEnabled(mContext);
    }

    @Override
    public boolean setChecked(boolean isChecked) {
        return Settings.Secure.putInt(mContext.getContentResolver(),
                AuroraAliveSettingsObserver.AOD_AUTO_BRIGHTNESS_KEY, isChecked ? 1 : 0);
    }
}
