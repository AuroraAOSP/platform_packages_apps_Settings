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

/** Configures minimum battery threshold when running without a charger. */
public class AuroraOledBurnInCareMinBatteryController extends SliderPreferenceController
        implements LifecycleObserver, OnStart, OnStop {

    private SliderPreference mPreference;
    private final AuroraOledBurnInCareHelper mObserver;

    public AuroraOledBurnInCareMinBatteryController(
            @NonNull Context context, @NonNull String key) {
        super(context, key);
        mObserver = new AuroraOledBurnInCareHelper(context, () -> {
            if (mPreference != null) updateState(mPreference);
        });
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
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
            mPreference.setSliderIncrement(5);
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
        final boolean enabled = AuroraOledBurnInCareHelper.isEnabled(mContext)
                && !AuroraOledBurnInCareHelper.isRequireCharging(mContext);
        preference.setEnabled(enabled);
        final int value = AuroraOledBurnInCareHelper.getMinBattery(mContext);
        preference.setSummary(enabled
                ? mContext.getString(R.string.aurora_oled_burnin_care_min_battery_summary, value)
                : mContext.getText(R.string.aurora_oled_burnin_care_min_battery_disabled));
        if (preference instanceof SliderPreference slider) {
            slider.setSliderStateDescription(value + "%");
        }
    }

    @Override
    public int getSliderPosition() {
        return AuroraOledBurnInCareHelper.getMinBattery(mContext);
    }

    @Override
    public boolean setSliderPosition(int position) {
        final boolean saved = AuroraOledBurnInCareHelper.setMinBattery(mContext, position);
        if (saved && mPreference != null) {
            updateState(mPreference);
        }
        return saved;
    }

    @Override
    public int getMin() {
        return AuroraOledBurnInCareHelper.MIN_BATTERY_FLOOR;
    }

    @Override
    public int getMax() {
        return AuroraOledBurnInCareHelper.MIN_BATTERY_CEIL;
    }
}
