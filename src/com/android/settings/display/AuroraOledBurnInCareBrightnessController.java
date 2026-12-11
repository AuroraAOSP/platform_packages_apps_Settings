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

/** Configures maximum display brightness cap (20% - 60%) during maintenance runs. */
public class AuroraOledBurnInCareBrightnessController extends SliderPreferenceController
        implements LifecycleObserver, OnStart, OnStop {

    private SliderPreference mPreference;
    private final AuroraOledBurnInCareHelper mObserver;

    public AuroraOledBurnInCareBrightnessController(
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
        preference.setEnabled(AuroraOledBurnInCareHelper.isEnabled(mContext));
        final int percent = AuroraOledBurnInCareHelper.getMaxBrightnessPercent(mContext);
        preference.setSummary(
                mContext.getString(R.string.aurora_oled_burnin_care_brightness_summary, percent));
        if (preference instanceof SliderPreference slider) {
            slider.setSliderStateDescription(percent + "%");
        }
    }

    @Override
    public int getSliderPosition() {
        return AuroraOledBurnInCareHelper.getMaxBrightnessPercent(mContext);
    }

    @Override
    public boolean setSliderPosition(int position) {
        final boolean saved = AuroraOledBurnInCareHelper.setMaxBrightnessPercent(
                mContext, position);
        if (saved && mPreference != null) {
            updateState(mPreference);
        }
        return saved;
    }

    @Override
    public int getMin() {
        return AuroraOledBurnInCareHelper.MIN_BRIGHTNESS_PERCENT;
    }

    @Override
    public int getMax() {
        return AuroraOledBurnInCareHelper.MAX_BRIGHTNESS_PERCENT;
    }
}
