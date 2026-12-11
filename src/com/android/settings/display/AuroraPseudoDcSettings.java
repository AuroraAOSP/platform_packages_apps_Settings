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

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settings.R;
import com.android.settings.dashboard.DashboardFragment;
import com.android.settingslib.widget.SliderPreference;

import java.util.Locale;

/** Settings subpage for Aurora Pseudo-DC Dimming + DC Color Compensation + A/B Compare. */
public class AuroraPseudoDcSettings extends DashboardFragment {
    private static final String TAG = "AuroraPseudoDcSettings";

    private static final String KEY_ENABLED = "aurora_dc_enabled";
    private static final String KEY_MODE = "aurora_dc_mode";
    private static final String KEY_THRESHOLD = "aurora_dc_threshold";
    private static final String KEY_MIN_SCALE = "aurora_dc_min_scale";
    private static final String KEY_GAMMA = "aurora_dc_gamma";
    private static final String KEY_COMPARE_CARD = "aurora_dc_compare_card";
    private static final String KEY_COLOR_BLEND = "aurora_dc_color_blend";
    private static final String KEY_DC_R = "aurora_dc_r";
    private static final String KEY_DC_G = "aurora_dc_g";
    private static final String KEY_DC_B = "aurora_dc_b";
    private static final String KEY_DC_CCT = "aurora_dc_cct";
    private static final String KEY_DC_TINT = "aurora_dc_tint";
    private static final String KEY_DC_SAT = "aurora_dc_sat";
    private static final String KEY_DC_COLOR_RESET = "aurora_dc_color_reset";
    private static final String KEY_STATUS = "aurora_dc_status";
    private static final String KEY_RESET = "aurora_dc_reset";

    private SwitchPreferenceCompat mEnabledPref;
    private ListPreference mModePref;
    private SliderPreference mThresholdPref;
    private SliderPreference mMinScalePref;
    private SliderPreference mGammaPref;
    private AuroraColorComparePreference mComparePref;
    private SwitchPreferenceCompat mColorBlendPref;
    private SliderPreference mDcRPref;
    private SliderPreference mDcGPref;
    private SliderPreference mDcBPref;
    private SliderPreference mDcCctPref;
    private SliderPreference mDcTintPref;
    private SliderPreference mDcSatPref;
    private Preference mDcColorResetPref;
    private Preference mStatusPref;
    private AuroraDisplayOpticsHelper mObserver;
    private boolean mUpdating;

    private interface IntConsumer {
        void accept(int value);
    }

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.DISPLAY;
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.aurora_pseudo_dc_settings;
    }

    @Override
    protected String getLogTag() {
        return TAG;
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        mEnabledPref = findPreference(KEY_ENABLED);
        mModePref = findPreference(KEY_MODE);
        mThresholdPref = findPreference(KEY_THRESHOLD);
        mMinScalePref = findPreference(KEY_MIN_SCALE);
        mGammaPref = findPreference(KEY_GAMMA);
        mComparePref = findPreference(KEY_COMPARE_CARD);
        mColorBlendPref = findPreference(KEY_COLOR_BLEND);
        mDcRPref = findPreference(KEY_DC_R);
        mDcGPref = findPreference(KEY_DC_G);
        mDcBPref = findPreference(KEY_DC_B);
        mDcCctPref = findPreference(KEY_DC_CCT);
        mDcTintPref = findPreference(KEY_DC_TINT);
        mDcSatPref = findPreference(KEY_DC_SAT);
        mDcColorResetPref = findPreference(KEY_DC_COLOR_RESET);
        mStatusPref = findPreference(KEY_STATUS);
        final Preference resetPref = findPreference(KEY_RESET);

        if (mComparePref != null) {
            mComparePref.setBypassMask(AuroraDisplayOpticsHelper.BYPASS_DC_COLOR);
            mComparePref.setHostActivity(getActivity());
        }

        if (mEnabledPref != null) {
            mEnabledPref.setOnPreferenceChangeListener((pref, newVal) -> {
                AuroraDisplayOpticsHelper.setDcEnabled(requireContext(), (Boolean) newVal);
                refreshUi();
                return true;
            });
        }
        if (mModePref != null) {
            mModePref.setOnPreferenceChangeListener((pref, newVal) -> {
                AuroraDisplayOpticsHelper.setDcMode(
                        requireContext(), Integer.parseInt(String.valueOf(newVal)));
                refreshUi();
                return true;
            });
        }

        bindSlider(mThresholdPref, 20, 100,
                v -> AuroraDisplayOpticsHelper.setDcThreshold(requireContext(), v));
        bindSlider(mMinScalePref, 2, 25,
                v -> AuroraDisplayOpticsHelper.setDcMinScale(requireContext(), v));
        bindSlider(mGammaPref, 100, 280,
                v -> AuroraDisplayOpticsHelper.setDcGamma(requireContext(), v));

        if (mColorBlendPref != null) {
            mColorBlendPref.setOnPreferenceChangeListener((pref, newVal) -> {
                AuroraDisplayOpticsHelper.setDcColorBlend(requireContext(), (Boolean) newVal);
                return true;
            });
        }
        bindSlider(mDcRPref, 50, 100,
                v -> AuroraDisplayOpticsHelper.setDcR(requireContext(), v));
        bindSlider(mDcGPref, 50, 100,
                v -> AuroraDisplayOpticsHelper.setDcG(requireContext(), v));
        bindSlider(mDcBPref, 50, 100,
                v -> AuroraDisplayOpticsHelper.setDcB(requireContext(), v));
        bindSlider(mDcCctPref, 0, 100,
                v -> AuroraDisplayOpticsHelper.setDcCct(requireContext(), v - 50));
        bindSlider(mDcTintPref, 0, 100,
                v -> AuroraDisplayOpticsHelper.setDcTint(requireContext(), v - 50));
        bindSlider(mDcSatPref, 50, 150,
                v -> AuroraDisplayOpticsHelper.setDcSat(requireContext(), v));

        if (mDcColorResetPref != null) {
            mDcColorResetPref.setOnPreferenceClickListener(pref -> {
                resetDcColor();
                refreshUi();
                return true;
            });
        }
        if (resetPref != null) {
            resetPref.setOnPreferenceClickListener(pref -> {
                AuroraDisplayOpticsHelper.setDcMode(
                        requireContext(), AuroraDisplayOpticsHelper.DC_MODE_AUTO);
                AuroraDisplayOpticsHelper.setDcThreshold(
                        requireContext(), AuroraDisplayOpticsHelper.DEFAULT_DC_THRESHOLD);
                AuroraDisplayOpticsHelper.setDcMinScale(
                        requireContext(), AuroraDisplayOpticsHelper.DEFAULT_DC_MIN_SCALE);
                AuroraDisplayOpticsHelper.setDcGamma(
                        requireContext(), AuroraDisplayOpticsHelper.DEFAULT_DC_GAMMA);
                resetDcColor();
                refreshUi();
                return true;
            });
        }

        mObserver = new AuroraDisplayOpticsHelper(
                requireContext(),
                this::updateSummaries,
                AuroraDisplayOpticsHelper.KEY_DC_ENABLED,
                AuroraDisplayOpticsHelper.KEY_DC_MODE,
                AuroraDisplayOpticsHelper.KEY_OPTICS_STATUS);
    }

    private void resetDcColor() {
        AuroraDisplayOpticsHelper.setDcR(requireContext(), 100);
        AuroraDisplayOpticsHelper.setDcG(requireContext(), 100);
        AuroraDisplayOpticsHelper.setDcB(requireContext(), 100);
        AuroraDisplayOpticsHelper.setDcCct(requireContext(), 0);
        AuroraDisplayOpticsHelper.setDcTint(requireContext(), 0);
        AuroraDisplayOpticsHelper.setDcSat(requireContext(), 100);
        AuroraDisplayOpticsHelper.setDcColorBlend(requireContext(), true);
    }

    private void bindSlider(SliderPreference pref, int min, int max, IntConsumer onChanged) {
        if (pref == null) return;
        pref.setMin(min);
        pref.setMax(max);
        pref.setUpdatesContinuously(true);
        pref.setOnPreferenceChangeListener((p, newVal) -> {
            if (mUpdating) return true;
            onChanged.accept((Integer) newVal);
            updateSummaries();
            return true;
        });
    }

    @Override
    public void onStart() {
        super.onStart();
        if (mComparePref != null) mComparePref.setHostActivity(getActivity());
        if (mObserver != null) mObserver.register();
        refreshUi();
    }

    @Override
    public void onStop() {
        if (mComparePref != null) mComparePref.stopAll();
        if (mObserver != null) mObserver.unregister();
        super.onStop();
    }

    private void refreshUi() {
        if (!isAdded()) return;
        mUpdating = true;
        try {
            final boolean enabled = AuroraDisplayOpticsHelper.isDcEnabled(requireContext());
            final int mode = AuroraDisplayOpticsHelper.getDcMode(requireContext());
            if (mEnabledPref != null) mEnabledPref.setChecked(enabled);
            if (mModePref != null) {
                mModePref.setEnabled(enabled);
                mModePref.setValue(String.valueOf(mode));
                final CharSequence entry = mModePref.getEntry();
                if (entry != null) mModePref.setSummary(entry);
            }
            setSlider(mThresholdPref, enabled,
                    AuroraDisplayOpticsHelper.getDcThreshold(requireContext()));
            setSlider(mMinScalePref, enabled,
                    AuroraDisplayOpticsHelper.getDcMinScale(requireContext()));
            setSlider(mGammaPref, enabled,
                    AuroraDisplayOpticsHelper.getDcGamma(requireContext()));

            if (mColorBlendPref != null) {
                mColorBlendPref.setEnabled(enabled);
                mColorBlendPref.setChecked(
                        AuroraDisplayOpticsHelper.isDcColorBlend(requireContext()));
            }
            setSlider(mDcRPref, enabled, AuroraDisplayOpticsHelper.getDcR(requireContext()));
            setSlider(mDcGPref, enabled, AuroraDisplayOpticsHelper.getDcG(requireContext()));
            setSlider(mDcBPref, enabled, AuroraDisplayOpticsHelper.getDcB(requireContext()));
            setSlider(mDcCctPref, enabled,
                    AuroraDisplayOpticsHelper.getDcCct(requireContext()) + 50);
            setSlider(mDcTintPref, enabled,
                    AuroraDisplayOpticsHelper.getDcTint(requireContext()) + 50);
            setSlider(mDcSatPref, enabled, AuroraDisplayOpticsHelper.getDcSat(requireContext()));
            if (mDcColorResetPref != null) mDcColorResetPref.setEnabled(enabled);
            updateSummaries();
        } finally {
            mUpdating = false;
        }
    }

    private void setSlider(SliderPreference pref, boolean enabled, int value) {
        if (pref == null) return;
        pref.setEnabled(enabled);
        pref.setValue(value);
    }

    private void updateSummaries() {
        if (!isAdded()) return;
        if (mThresholdPref != null) {
            mThresholdPref.setSummary(getString(
                    R.string.aurora_dc_threshold_summary,
                    AuroraDisplayOpticsHelper.getDcThreshold(requireContext())));
        }
        if (mMinScalePref != null) {
            mMinScalePref.setSummary(getString(
                    R.string.aurora_dc_min_scale_summary,
                    AuroraDisplayOpticsHelper.getDcMinScale(requireContext())));
        }
        if (mGammaPref != null) {
            final float g = AuroraDisplayOpticsHelper.getDcGamma(requireContext()) / 100.0f;
            mGammaPref.setSummary(getString(
                    R.string.aurora_dc_gamma_summary,
                    String.format(Locale.US, "%.2f", g)));
        }
        if (mDcRPref != null) {
            mDcRPref.setSummary(AuroraDisplayOpticsHelper.getDcR(requireContext()) + "%");
        }
        if (mDcGPref != null) {
            mDcGPref.setSummary(AuroraDisplayOpticsHelper.getDcG(requireContext()) + "%");
        }
        if (mDcBPref != null) {
            mDcBPref.setSummary(AuroraDisplayOpticsHelper.getDcB(requireContext()) + "%");
        }
        if (mDcCctPref != null) {
            final int v = AuroraDisplayOpticsHelper.getDcCct(requireContext());
            mDcCctPref.setSummary(v == 0
                    ? getString(R.string.aurora_calib_neutral_value)
                    : String.format(Locale.US, "%+d", v));
        }
        if (mDcTintPref != null) {
            final int v = AuroraDisplayOpticsHelper.getDcTint(requireContext());
            mDcTintPref.setSummary(v == 0
                    ? getString(R.string.aurora_calib_neutral_value)
                    : String.format(Locale.US, "%+d", v));
        }
        if (mDcSatPref != null) {
            mDcSatPref.setSummary(AuroraDisplayOpticsHelper.getDcSat(requireContext()) + "%");
        }
        if (mStatusPref != null) {
            final AuroraDisplayOpticsHelper.Status st =
                    AuroraDisplayOpticsHelper.readStatus(requireContext());
            final String backendLabel;
            if ("hardware".equals(st.backend)) {
                backendLabel = getString(R.string.aurora_dc_backend_hw);
            } else if ("ctm".equals(st.backend) || "ctm_fallback".equals(st.backend)) {
                backendLabel = getString(R.string.aurora_dc_backend_ctm);
            } else {
                backendLabel = getString(R.string.aurora_display_state_off);
            }
            final String hwLabel = getString(st.hwSupported
                    ? R.string.aurora_dc_hw_supported
                    : R.string.aurora_dc_hw_unsupported);
            mStatusPref.setSummary(getString(
                    R.string.aurora_dc_status_summary,
                    backendLabel,
                    hwLabel,
                    Math.round(st.requestedBacklight * 100f),
                    Math.round(st.panelBacklight * 100f),
                    Math.round(st.dcScale * 100f)));
        }
    }
}
