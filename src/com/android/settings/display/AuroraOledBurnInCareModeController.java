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
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceScreen;

import com.android.settings.R;
import com.android.settings.core.BasePreferenceController;
import com.android.settingslib.core.lifecycle.LifecycleObserver;
import com.android.settingslib.core.lifecycle.events.OnStart;
import com.android.settingslib.core.lifecycle.events.OnStop;

/** Selects between Adaptive Inverse Heatmap and Transient Retention Refresh modes. */
public class AuroraOledBurnInCareModeController extends BasePreferenceController
        implements Preference.OnPreferenceChangeListener, LifecycleObserver, OnStart, OnStop {

    private ListPreference mPreference;
    private final AuroraOledBurnInCareHelper mObserver;

    public AuroraOledBurnInCareModeController(@NonNull Context context, @NonNull String key) {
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
    public void displayPreference(PreferenceScreen screen) {
        super.displayPreference(screen);
        mPreference = screen.findPreference(getPreferenceKey());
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
        final boolean enabled = AuroraOledBurnInCareHelper.isEnabled(mContext);
        preference.setEnabled(enabled);
        final int mode = AuroraOledBurnInCareHelper.getMode(mContext);
        if (preference instanceof ListPreference listPref) {
            listPref.setValue(String.valueOf(mode));
            final CharSequence[] entries = mContext.getResources()
                    .getTextArray(R.array.aurora_oled_burnin_care_mode_entries);
            if (mode >= 0 && mode < entries.length) {
                listPref.setSummary(entries[mode]);
            }
        }
    }

    @Override
    public boolean onPreferenceChange(Preference preference, Object newValue) {
        try {
            final int mode = Integer.parseInt(String.valueOf(newValue));
            final boolean saved = AuroraOledBurnInCareHelper.setMode(mContext, mode);
            if (saved && mPreference != null) {
                updateState(mPreference);
            }
            return saved;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }
}
