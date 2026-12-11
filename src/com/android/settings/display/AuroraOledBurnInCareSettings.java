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

import android.app.AlertDialog;
import android.app.settings.SettingsEnums;
import android.os.Bundle;

import androidx.preference.Preference;

import com.android.settings.R;
import com.android.settings.dashboard.DashboardFragment;

/** Settings subpage for OLED Burn-In Care controls, safety guardrails, and heatmap preview. */
public class AuroraOledBurnInCareSettings extends DashboardFragment {
    private static final String TAG = "AuroraOledBurnInCareSettings";
    private static final String KEY_HEATMAP = "aurora_oled_burnin_care_heatmap";
    private static final String KEY_RESET = "aurora_oled_burnin_care_reset";

    private AuroraOledBurnInCareHelper mObserver;
    private AuroraOledHeatmapPreference mHeatmapPref;

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.DISPLAY;
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.aurora_oled_burnin_care_settings;
    }

    @Override
    protected String getLogTag() {
        return TAG;
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        mHeatmapPref = findPreference(KEY_HEATMAP);
        final Preference resetPref = findPreference(KEY_RESET);
        if (resetPref != null) {
            resetPref.setOnPreferenceClickListener(pref -> {
                showResetConfirmationDialog();
                return true;
            });
        }
        mObserver = new AuroraOledBurnInCareHelper(requireContext(), this::refreshHeatmap);
    }

    @Override
    public void onStart() {
        super.onStart();
        if (mObserver != null) {
            mObserver.register();
        }
        refreshHeatmap();
    }

    @Override
    public void onStop() {
        if (mObserver != null) {
            mObserver.unregister();
        }
        super.onStop();
    }

    private void refreshHeatmap() {
        if (mHeatmapPref != null && isAdded()) {
            mHeatmapPref.refresh();
        }
    }

    private void showResetConfirmationDialog() {
        if (!isAdded()) return;
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.aurora_oled_burnin_care_reset_dialog_title)
                .setMessage(R.string.aurora_oled_burnin_care_reset_dialog_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.aurora_oled_burnin_care_reset_confirm, (d, w) -> {
                    AuroraOledBurnInCareHelper.requestReset(requireContext());
                    refreshHeatmap();
                })
                .show();
    }
}
