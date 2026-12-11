/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.settings.display;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.settings.R;
import com.android.settings.core.SliderPreferenceController;
import com.android.settingslib.core.lifecycle.LifecycleObserver;
import com.android.settingslib.core.lifecycle.events.OnStart;
import com.android.settingslib.core.lifecycle.events.OnStop;
import com.android.settingslib.widget.SliderPreference;

/** Configures how long active AOD stays bright before dimming to resting AOD or turning off. */
public class AuroraAodActiveTimeoutPreferenceController extends SliderPreferenceController
        implements LifecycleObserver, OnStart, OnStop {
    private SliderPreference mPreference;
    private final AuroraAliveSettingsObserver mObserver;

    public AuroraAodActiveTimeoutPreferenceController(
            @NonNull Context context, @NonNull String key) {
        super(context, key);
        mObserver = new AuroraAliveSettingsObserver(context, () -> {
            if (mPreference != null) updateState(mPreference);
        });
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
    public void displayPreference(PreferenceScreen screen) {
        super.displayPreference(screen);
        mPreference = screen.findPreference(getPreferenceKey());
        if (mPreference != null) {
            mPreference.setMin(getMin());
            mPreference.setMax(getMax());
            mPreference.setSliderIncrement(1);
            mPreference.setHapticFeedbackMode(SliderPreference.HAPTIC_FEEDBACK_MODE_ON_ENDS);
        }
    }

    @Override
    public void onStart() {
        mObserver.register();
    }

    @Override
    public void onStop() {
        mObserver.unregister();
    }

    @Override
    public void updateState(Preference preference) {
        super.updateState(preference);
        final int seconds = AuroraAliveSettingsObserver.getAodActiveTimeoutSec(mContext);
        final String label = mContext.getString(R.string.aurora_aod_active_timeout_value, seconds);
        preference.setSummary(label);
        if (preference instanceof SliderPreference slider) {
            slider.setSliderStateDescription(label);
        }
    }

    @Override
    public int getSliderPosition() {
        return AuroraAliveSettingsObserver.getAodActiveTimeoutSec(mContext);
    }

    @Override
    public boolean setSliderPosition(int position) {
        final boolean saved = AuroraAliveSettingsObserver.setAodActiveTimeoutSec(
                mContext, position);
        if (saved && mPreference != null) {
            updateState(mPreference);
        }
        return saved;
    }

    @Override
    public int getMin() {
        return AuroraAliveSettingsObserver.MIN_AOD_TIMEOUT_SEC;
    }

    @Override
    public int getMax() {
        return AuroraAliveSettingsObserver.MAX_AOD_TIMEOUT_SEC;
    }
}
