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

import android.app.settings.SettingsEnums;
import android.os.Bundle;

import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settings.R;
import com.android.settings.dashboard.DashboardFragment;
import com.android.settingslib.widget.SliderPreference;

/** Settings subpage for Aurora Ultra Dim (极暗模式). */
public class AuroraExtraDimSettings extends DashboardFragment {
    private static final String TAG = "AuroraExtraDimSettings";

    private static final String KEY_ENABLED = "aurora_extra_dim_enabled";
    private static final String KEY_INTENSITY = "aurora_extra_dim_intensity";
    private static final String KEY_MIN_FLOOR = "aurora_extra_dim_min_floor";
    private static final String KEY_RESET_ON_BOOT = "aurora_extra_dim_reset_on_boot";
    private static final String KEY_STATUS = "aurora_extra_dim_status";
    private static final String KEY_RESET = "aurora_extra_dim_reset";

    private SwitchPreferenceCompat mEnabledPref;
    private SliderPreference mIntensityPref;
    private SliderPreference mMinFloorPref;
    private SwitchPreferenceCompat mResetOnBootPref;
    private Preference mStatusPref;
    private AuroraDisplayOpticsHelper mObserver;

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.DISPLAY;
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.aurora_extra_dim_settings;
    }

    @Override
    protected String getLogTag() {
        return TAG;
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        mEnabledPref = findPreference(KEY_ENABLED);
        mIntensityPref = findPreference(KEY_INTENSITY);
        mMinFloorPref = findPreference(KEY_MIN_FLOOR);
        mResetOnBootPref = findPreference(KEY_RESET_ON_BOOT);
        mStatusPref = findPreference(KEY_STATUS);
        final Preference resetPref = findPreference(KEY_RESET);

        if (mEnabledPref != null) {
            mEnabledPref.setOnPreferenceChangeListener((pref, newVal) -> {
                AuroraDisplayOpticsHelper.setExtraDimEnabled(requireContext(), (Boolean) newVal);
                refreshUi();
                return true;
            });
        }
        if (mIntensityPref != null) {
            mIntensityPref.setMin(0);
            mIntensityPref.setMax(95);
            mIntensityPref.setUpdatesContinuously(true);
            mIntensityPref.setOnPreferenceChangeListener((pref, newVal) -> {
                AuroraDisplayOpticsHelper.setExtraDimIntensity(requireContext(), (Integer) newVal);
                updateSummaries();
                return true;
            });
        }
        if (mMinFloorPref != null) {
            mMinFloorPref.setMin(2);
            mMinFloorPref.setMax(20);
            mMinFloorPref.setUpdatesContinuously(true);
            mMinFloorPref.setOnPreferenceChangeListener((pref, newVal) -> {
                AuroraDisplayOpticsHelper.setExtraDimMinFloor(requireContext(), (Integer) newVal);
                updateSummaries();
                return true;
            });
        }
        if (mResetOnBootPref != null) {
            mResetOnBootPref.setOnPreferenceChangeListener((pref, newVal) -> {
                AuroraDisplayOpticsHelper.setExtraDimResetOnBoot(
                        requireContext(), (Boolean) newVal);
                return true;
            });
        }
        if (resetPref != null) {
            resetPref.setOnPreferenceClickListener(pref -> {
                AuroraDisplayOpticsHelper.setExtraDimIntensity(
                        requireContext(), AuroraDisplayOpticsHelper.DEFAULT_EXTRA_DIM_INTENSITY);
                AuroraDisplayOpticsHelper.setExtraDimMinFloor(
                        requireContext(), AuroraDisplayOpticsHelper.DEFAULT_EXTRA_DIM_MIN_FLOOR);
                AuroraDisplayOpticsHelper.setExtraDimResetOnBoot(requireContext(), true);
                refreshUi();
                return true;
            });
        }

        mObserver = new AuroraDisplayOpticsHelper(
                requireContext(),
                this::refreshUi,
                AuroraDisplayOpticsHelper.KEY_EXTRA_DIM_ENABLED,
                AuroraDisplayOpticsHelper.KEY_OPTICS_STATUS);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (mObserver != null) mObserver.register();
        refreshUi();
    }

    @Override
    public void onStop() {
        if (mObserver != null) mObserver.unregister();
        super.onStop();
    }

    private void refreshUi() {
        if (!isAdded()) return;
        final boolean enabled = AuroraDisplayOpticsHelper.isExtraDimEnabled(requireContext());
        if (mEnabledPref != null) mEnabledPref.setChecked(enabled);
        if (mIntensityPref != null) {
            mIntensityPref.setEnabled(enabled);
            mIntensityPref.setValue(
                    AuroraDisplayOpticsHelper.getExtraDimIntensity(requireContext()));
        }
        if (mMinFloorPref != null) {
            mMinFloorPref.setEnabled(enabled);
            mMinFloorPref.setValue(
                    AuroraDisplayOpticsHelper.getExtraDimMinFloor(requireContext()));
        }
        if (mResetOnBootPref != null) {
            mResetOnBootPref.setChecked(
                    AuroraDisplayOpticsHelper.isExtraDimResetOnBoot(requireContext()));
        }
        updateSummaries();
    }

    private void updateSummaries() {
        if (!isAdded()) return;
        if (mIntensityPref != null) {
            mIntensityPref.setSummary(getString(
                    R.string.aurora_extra_dim_intensity_summary,
                    AuroraDisplayOpticsHelper.getExtraDimIntensity(requireContext())));
        }
        if (mMinFloorPref != null) {
            mMinFloorPref.setSummary(getString(
                    R.string.aurora_extra_dim_min_floor_summary,
                    AuroraDisplayOpticsHelper.getExtraDimMinFloor(requireContext())));
        }
        if (mStatusPref != null) {
            final AuroraDisplayOpticsHelper.Status st =
                    AuroraDisplayOpticsHelper.readStatus(requireContext());
            mStatusPref.setSummary(getString(
                    R.string.aurora_extra_dim_status_summary,
                    Math.round(st.extraDimScale * 100f)));
        }
    }
}
