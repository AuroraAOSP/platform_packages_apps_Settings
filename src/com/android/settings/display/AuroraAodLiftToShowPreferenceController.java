/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.settings.display;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.provider.Settings;

import com.android.settings.R;
import com.android.settings.core.TogglePreferenceController;

/** Toggles lift-to-show AOD gesture with smooth brightness ramp and timeout return. */
public class AuroraAodLiftToShowPreferenceController extends TogglePreferenceController {
    public AuroraAodLiftToShowPreferenceController(Context context, String key) {
        super(context, key);
    }

    @Override
    public int getAvailabilityStatus() {
        final SensorManager sm = mContext.getSystemService(SensorManager.class);
        final boolean hasPickup = sm != null
                && sm.getDefaultSensor(Sensor.TYPE_PICK_UP_GESTURE) != null;
        return hasPickup && AuroraAliveSettingsObserver.supportsAodWallpaper(mContext)
                ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
    }

    @Override
    public int getSliceHighlightMenuRes() {
        return R.string.menu_key_display;
    }

    @Override
    public boolean isChecked() {
        return AuroraAliveSettingsObserver.isLiftToShowAodEnabled(mContext);
    }

    @Override
    public boolean setChecked(boolean isChecked) {
        return Settings.Secure.putInt(mContext.getContentResolver(),
                AuroraAliveSettingsObserver.AOD_LIFT_TO_SHOW_KEY, isChecked ? 1 : 0);
    }
}
