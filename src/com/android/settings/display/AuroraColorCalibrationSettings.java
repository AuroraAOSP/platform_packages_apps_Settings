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
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settings.R;
import com.android.settings.dashboard.DashboardFragment;
import com.android.settingslib.widget.SliderPreference;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Settings subpage for Aurora Screen Color Calibration:
 * <ul>
 *   <li>Live A/B Color Compare Card (hold-to-compare & 0.5s auto-compare)</li>
 *   <li>Scientific Multi-Brightness Calibration Wizard (Weber-Fechner log-luminance PCHIP fit)</li>
 *   <li>Interactive Fritsch-Carlson cubic spline curve editor</li>
 *   <li>Per-refresh-rate calibration with 0.5s Reference Hz ↔ Target Hz live comparator</li>
 * </ul>
 */
public class AuroraColorCalibrationSettings extends DashboardFragment {
    private static final String TAG = "AuroraColorCalibration";

    private static final String KEY_ENABLED = "aurora_calib_enabled";
    private static final String KEY_COMPARE_CARD = "aurora_calib_compare_card";
    private static final String KEY_PRESET = "aurora_calib_preset";
    private static final String KEY_BRIGHTNESS_ENABLED = "aurora_calib_brightness_enabled";
    private static final String KEY_WIZARD = "aurora_calib_wizard";
    private static final String KEY_CURVE_EDITOR = "aurora_calib_curve_editor";
    private static final String KEY_CURVE_RESET = "aurora_calib_curve_reset";
    private static final String KEY_HZ_ENABLED = "aurora_calib_hz_enabled";
    private static final String KEY_HZ_REF_SELECTOR = "aurora_calib_hz_ref_selector";
    private static final String KEY_HZ_SELECTOR = "aurora_calib_hz_selector";
    private static final String KEY_HZ_COMPARE_TOGGLE = "aurora_calib_hz_compare_toggle";
    private static final String KEY_HZ_R = "aurora_calib_hz_r";
    private static final String KEY_HZ_G = "aurora_calib_hz_g";
    private static final String KEY_HZ_B = "aurora_calib_hz_b";
    private static final String KEY_HZ_CCT = "aurora_calib_hz_cct";
    private static final String KEY_HZ_TINT = "aurora_calib_hz_tint";
    private static final String KEY_HZ_SAT = "aurora_calib_hz_sat";
    private static final String KEY_HZ_COPY_ALL = "aurora_calib_hz_copy_all";
    private static final String KEY_HZ_RESET = "aurora_calib_hz_reset";

    private SwitchPreferenceCompat mEnabledPref;
    private AuroraColorComparePreference mComparePref;
    private Preference mPresetPref;
    private SwitchPreferenceCompat mBrightnessEnabledPref;
    private Preference mWizardPref;
    private AuroraColorCurvePreference mCurvePref;
    private Preference mCurveResetPref;

    private SwitchPreferenceCompat mHzEnabledPref;
    private ListPreference mHzRefSelectorPref;
    private ListPreference mHzSelectorPref;
    private SwitchPreferenceCompat mHzCompareTogglePref;
    private SliderPreference mHzRPref;
    private SliderPreference mHzGPref;
    private SliderPreference mHzBPref;
    private SliderPreference mHzCctPref;
    private SliderPreference mHzTintPref;
    private SliderPreference mHzSatPref;
    private Preference mHzCopyAllPref;
    private Preference mHzResetPref;

    private AuroraDisplayOpticsHelper mObserver;
    private List<Integer> mSupportedRates = new ArrayList<>();
    private int mRefHz = 120;
    private int mSelectedHz = 60;
    private boolean mUpdatingControls;

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.DISPLAY;
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.aurora_color_calibration_settings;
    }

    @Override
    protected String getLogTag() {
        return TAG;
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        mEnabledPref = findPreference(KEY_ENABLED);
        mComparePref = findPreference(KEY_COMPARE_CARD);
        mPresetPref = findPreference(KEY_PRESET);
        mBrightnessEnabledPref = findPreference(KEY_BRIGHTNESS_ENABLED);
        mWizardPref = findPreference(KEY_WIZARD);
        mCurvePref = findPreference(KEY_CURVE_EDITOR);
        mCurveResetPref = findPreference(KEY_CURVE_RESET);

        mHzEnabledPref = findPreference(KEY_HZ_ENABLED);
        mHzRefSelectorPref = findPreference(KEY_HZ_REF_SELECTOR);
        mHzSelectorPref = findPreference(KEY_HZ_SELECTOR);
        mHzCompareTogglePref = findPreference(KEY_HZ_COMPARE_TOGGLE);
        mHzRPref = findPreference(KEY_HZ_R);
        mHzGPref = findPreference(KEY_HZ_G);
        mHzBPref = findPreference(KEY_HZ_B);
        mHzCctPref = findPreference(KEY_HZ_CCT);
        mHzTintPref = findPreference(KEY_HZ_TINT);
        mHzSatPref = findPreference(KEY_HZ_SAT);
        mHzCopyAllPref = findPreference(KEY_HZ_COPY_ALL);
        mHzResetPref = findPreference(KEY_HZ_RESET);

        if (mComparePref != null) {
            mComparePref.setBypassMask(AuroraDisplayOpticsHelper.BYPASS_CALIB);
            mComparePref.setHostActivity(getActivity());
        }

        mSupportedRates = AuroraDisplayOpticsHelper.getSupportedRefreshRates(requireContext());
        if (!mSupportedRates.isEmpty()) {
            mRefHz = mSupportedRates.get(mSupportedRates.size() - 1);
            mSelectedHz = mSupportedRates.get(0);
        } else {
            mRefHz = 60;
            mSelectedHz = 60;
        }

        if (mEnabledPref != null) {
            mEnabledPref.setOnPreferenceChangeListener((pref, newVal) -> {
                AuroraDisplayOpticsHelper.setCalibEnabled(requireContext(), (Boolean) newVal);
                refreshUi();
                return true;
            });
        }
        if (mPresetPref != null) {
            mPresetPref.setOnPreferenceClickListener(pref -> {
                showPresetDialog();
                return true;
            });
        }
        if (mBrightnessEnabledPref != null) {
            mBrightnessEnabledPref.setOnPreferenceChangeListener((pref, newVal) -> {
                AuroraDisplayOpticsHelper.setCalibBrightnessEnabled(
                        requireContext(), (Boolean) newVal);
                refreshUi();
                return true;
            });
        }
        if (mWizardPref != null) {
            mWizardPref.setOnPreferenceClickListener(pref -> {
                showBrightnessCalibrationWizard();
                return true;
            });
        }
        if (mCurveResetPref != null) {
            mCurveResetPref.setOnPreferenceClickListener(pref -> {
                AuroraDisplayOpticsHelper.saveBrightnessCurve(
                        requireContext(), AuroraDisplayOpticsHelper.BrightnessCurve.neutral());
                AuroraDisplayOpticsHelper.saveBrightnessSamples(
                        requireContext(), new ArrayList<>());
                refreshUi();
                return true;
            });
        }
        if (mHzEnabledPref != null) {
            mHzEnabledPref.setOnPreferenceChangeListener((pref, newVal) -> {
                AuroraDisplayOpticsHelper.setCalibHzEnabled(requireContext(), (Boolean) newVal);
                refreshUi();
                return true;
            });
        }
        if (mHzRefSelectorPref != null) {
            mHzRefSelectorPref.setOnPreferenceChangeListener((pref, newVal) -> {
                mRefHz = Integer.parseInt(String.valueOf(newVal));
                if (mComparePref != null && mComparePref.isHzComparing()) {
                    mComparePref.startHzCompare(mRefHz, mSelectedHz);
                }
                refreshUi();
                return true;
            });
        }
        if (mHzSelectorPref != null) {
            mHzSelectorPref.setOnPreferenceChangeListener((pref, newVal) -> {
                mSelectedHz = Integer.parseInt(String.valueOf(newVal));
                if (mComparePref != null && mComparePref.isHzComparing()) {
                    mComparePref.startHzCompare(mRefHz, mSelectedHz);
                }
                refreshUi();
                return true;
            });
        }
        if (mHzCompareTogglePref != null) {
            mHzCompareTogglePref.setOnPreferenceChangeListener((pref, newVal) -> {
                final boolean start = (Boolean) newVal;
                if (mComparePref != null) {
                    if (start) {
                        mComparePref.setHostActivity(getActivity());
                        mComparePref.startHzCompare(mRefHz, mSelectedHz);
                    } else {
                        mComparePref.stopHzCompare();
                    }
                }
                return true;
            });
        }

        configureGainSlider(mHzRPref, 50, 100, val -> updateSelectedHzProfile(p -> p.r = val / 100f));
        configureGainSlider(mHzGPref, 50, 100, val -> updateSelectedHzProfile(p -> p.g = val / 100f));
        configureGainSlider(mHzBPref, 50, 100, val -> updateSelectedHzProfile(p -> p.b = val / 100f));
        configureGainSlider(mHzCctPref, 0, 100,
                val -> updateSelectedHzProfile(p -> p.cctShift = val - 50f));
        configureGainSlider(mHzTintPref, 0, 100,
                val -> updateSelectedHzProfile(p -> p.tintShift = val - 50f));
        configureGainSlider(mHzSatPref, 50, 150,
                val -> updateSelectedHzProfile(p -> p.saturation = val / 100f));

        if (mHzCopyAllPref != null) {
            mHzCopyAllPref.setOnPreferenceClickListener(pref -> {
                final AuroraDisplayOpticsHelper.RefreshProfile src =
                        getOrCreateProfile(mSelectedHz);
                final List<AuroraDisplayOpticsHelper.RefreshProfile> all = new ArrayList<>();
                for (int hz : mSupportedRates) {
                    all.add(new AuroraDisplayOpticsHelper.RefreshProfile(
                            hz, src.r, src.g, src.b, src.cctShift, src.tintShift, src.saturation));
                }
                AuroraDisplayOpticsHelper.saveRefreshProfiles(requireContext(), all);
                refreshUi();
                return true;
            });
        }
        if (mHzResetPref != null) {
            mHzResetPref.setOnPreferenceClickListener(pref -> {
                updateSelectedHzProfile(p -> {
                    p.r = 1.0f;
                    p.g = 1.0f;
                    p.b = 1.0f;
                    p.cctShift = 0.0f;
                    p.tintShift = 0.0f;
                    p.saturation = 1.0f;
                });
                refreshUi();
                return true;
            });
        }

        mObserver = new AuroraDisplayOpticsHelper(
                requireContext(),
                this::refreshTelemetryOnly,
                AuroraDisplayOpticsHelper.KEY_OPTICS_STATUS);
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
        if (mHzCompareTogglePref != null) mHzCompareTogglePref.setChecked(false);
        if (mObserver != null) mObserver.unregister();
        super.onStop();
    }

    private interface IntConsumer {
        void accept(int value);
    }

    private interface ProfileMutator {
        void mutate(AuroraDisplayOpticsHelper.RefreshProfile profile);
    }

    private void configureGainSlider(
            SliderPreference pref, int min, int max, IntConsumer onChanged) {
        if (pref == null) return;
        pref.setMin(min);
        pref.setMax(max);
        pref.setUpdatesContinuously(true);
        pref.setOnPreferenceChangeListener((p, newVal) -> {
            if (mUpdatingControls) return true;
            onChanged.accept((Integer) newVal);
            updateHzSummaries();
            return true;
        });
    }

    private AuroraDisplayOpticsHelper.RefreshProfile getOrCreateProfile(int hz) {
        final List<AuroraDisplayOpticsHelper.RefreshProfile> list =
                AuroraDisplayOpticsHelper.readRefreshProfiles(requireContext());
        for (AuroraDisplayOpticsHelper.RefreshProfile p : list) {
            if (p.hz == hz) return p;
        }
        return AuroraDisplayOpticsHelper.RefreshProfile.neutral(hz);
    }

    private void updateSelectedHzProfile(ProfileMutator mutator) {
        final List<AuroraDisplayOpticsHelper.RefreshProfile> list =
                AuroraDisplayOpticsHelper.readRefreshProfiles(requireContext());
        AuroraDisplayOpticsHelper.RefreshProfile target = null;
        for (AuroraDisplayOpticsHelper.RefreshProfile p : list) {
            if (p.hz == mSelectedHz) {
                target = p;
                break;
            }
        }
        if (target == null) {
            target = AuroraDisplayOpticsHelper.RefreshProfile.neutral(mSelectedHz);
            list.add(target);
        }
        mutator.mutate(target);
        AuroraDisplayOpticsHelper.saveRefreshProfiles(requireContext(), list);
    }

    private void refreshTelemetryOnly() {
        if (!isAdded()) return;
        if (mCurvePref != null) mCurvePref.refresh();
        populateHzSelectorEntries();
    }

    private void refreshUi() {
        if (!isAdded()) return;
        mUpdatingControls = true;
        try {
            final boolean enabled = AuroraDisplayOpticsHelper.isCalibEnabled(requireContext());
            final boolean brEnabled =
                    AuroraDisplayOpticsHelper.isCalibBrightnessEnabled(requireContext());
            final boolean hzEnabled =
                    AuroraDisplayOpticsHelper.isCalibHzEnabled(requireContext());

            if (mEnabledPref != null) mEnabledPref.setChecked(enabled);
            if (mPresetPref != null) mPresetPref.setEnabled(enabled);
            if (mBrightnessEnabledPref != null) {
                mBrightnessEnabledPref.setEnabled(enabled);
                mBrightnessEnabledPref.setChecked(brEnabled);
            }
            if (mWizardPref != null) {
                mWizardPref.setEnabled(enabled && brEnabled);
                final List<AuroraDisplayOpticsHelper.BrightnessSample> samples =
                        AuroraDisplayOpticsHelper.readBrightnessSamples(requireContext());
                mWizardPref.setSummary(samples.isEmpty()
                        ? getString(R.string.aurora_calib_wizard_summary)
                        : getString(R.string.aurora_calib_wizard_summary_count, samples.size()));
            }
            if (mCurvePref != null) mCurvePref.refresh();
            if (mCurveResetPref != null) mCurveResetPref.setEnabled(enabled && brEnabled);

            if (mHzEnabledPref != null) {
                mHzEnabledPref.setEnabled(enabled);
                mHzEnabledPref.setChecked(hzEnabled);
            }

            populateHzSelectorEntries();
            final boolean hzControlsActive = enabled && hzEnabled;
            final AuroraDisplayOpticsHelper.RefreshProfile p = getOrCreateProfile(mSelectedHz);

            if (mHzRefSelectorPref != null) {
                mHzRefSelectorPref.setEnabled(hzControlsActive && mSupportedRates.size() > 1);
                mHzRefSelectorPref.setValue(String.valueOf(mRefHz));
            }
            if (mHzSelectorPref != null) {
                mHzSelectorPref.setEnabled(hzControlsActive);
                mHzSelectorPref.setValue(String.valueOf(mSelectedHz));
            }
            if (mHzCompareTogglePref != null) {
                mHzCompareTogglePref.setEnabled(
                        hzControlsActive && mSupportedRates.size() > 1 && mRefHz != mSelectedHz);
                mHzCompareTogglePref.setChecked(
                        mComparePref != null && mComparePref.isHzComparing());
            }
            setSliderState(mHzRPref, hzControlsActive, Math.round(p.r * 100f));
            setSliderState(mHzGPref, hzControlsActive, Math.round(p.g * 100f));
            setSliderState(mHzBPref, hzControlsActive, Math.round(p.b * 100f));
            setSliderState(mHzCctPref, hzControlsActive, Math.round(p.cctShift + 50f));
            setSliderState(mHzTintPref, hzControlsActive, Math.round(p.tintShift + 50f));
            setSliderState(mHzSatPref, hzControlsActive, Math.round(p.saturation * 100f));
            if (mHzCopyAllPref != null) mHzCopyAllPref.setEnabled(hzControlsActive);
            if (mHzResetPref != null) mHzResetPref.setEnabled(hzControlsActive);

            updateHzSummaries();
        } finally {
            mUpdatingControls = false;
        }
    }

    private void setSliderState(SliderPreference pref, boolean enabled, int value) {
        if (pref == null) return;
        pref.setEnabled(enabled);
        pref.setValue(value);
    }

    private void populateHzSelectorEntries() {
        if (!isAdded()) return;
        final int activeHz = AuroraDisplayOpticsHelper.getCurrentRefreshRate(requireContext());
        final CharSequence[] entries = new CharSequence[mSupportedRates.size()];
        final CharSequence[] values = new CharSequence[mSupportedRates.size()];
        for (int i = 0; i < mSupportedRates.size(); i++) {
            final int hz = mSupportedRates.get(i);
            values[i] = String.valueOf(hz);
            entries[i] = (hz == activeHz)
                    ? getString(R.string.aurora_calib_hz_entry_current, hz)
                    : getString(R.string.aurora_calib_hz_entry, hz);
        }
        if (mHzRefSelectorPref != null) {
            mHzRefSelectorPref.setEntries(entries);
            mHzRefSelectorPref.setEntryValues(values);
            mHzRefSelectorPref.setSummary(getString(R.string.aurora_calib_hz_entry, mRefHz));
        }
        if (mHzSelectorPref != null) {
            mHzSelectorPref.setEntries(entries);
            mHzSelectorPref.setEntryValues(values);
            mHzSelectorPref.setSummary(mSelectedHz == activeHz
                    ? getString(R.string.aurora_calib_hz_entry_current, mSelectedHz)
                    : getString(R.string.aurora_calib_hz_entry, mSelectedHz));
        }
    }

    private void updateHzSummaries() {
        if (!isAdded()) return;
        final AuroraDisplayOpticsHelper.RefreshProfile p = getOrCreateProfile(mSelectedHz);
        if (mHzRPref != null) {
            mHzRPref.setSummary(String.format(Locale.US, "%d%%", Math.round(p.r * 100f)));
        }
        if (mHzGPref != null) {
            mHzGPref.setSummary(String.format(Locale.US, "%d%%", Math.round(p.g * 100f)));
        }
        if (mHzBPref != null) {
            mHzBPref.setSummary(String.format(Locale.US, "%d%%", Math.round(p.b * 100f)));
        }
        if (mHzCctPref != null) {
            final int v = Math.round(p.cctShift);
            mHzCctPref.setSummary(v == 0
                    ? getString(R.string.aurora_calib_neutral_value)
                    : String.format(Locale.US, "%+d", v));
        }
        if (mHzTintPref != null) {
            final int v = Math.round(p.tintShift);
            mHzTintPref.setSummary(v == 0
                    ? getString(R.string.aurora_calib_neutral_value)
                    : String.format(Locale.US, "%+d", v));
        }
        if (mHzSatPref != null) {
            mHzSatPref.setSummary(
                    String.format(Locale.US, "%d%%", Math.round(p.saturation * 100f)));
        }
    }

    /**
     * Interactive Multi-Brightness Scientific Calibration Wizard:
     * Steps through logarithmic brightness anchors, previews real screen brightness + neutral
     * gray ramp + 0.5s original compare, records per-brightness RGB samples, and fits the
     * continuous Weber-Fechner log-luminance PCHIP calibration curve.
     */
    private void showBrightnessCalibrationWizard() {
        if (!isAdded()) return;
        if (mComparePref != null) mComparePref.stopAll();

        final float[] anchors = new float[] {0.05f, 0.15f, 0.35f, 0.65f, 1.00f};
        final List<AuroraDisplayOpticsHelper.BrightnessSample> samples =
                new ArrayList<>(AuroraDisplayOpticsHelper.readBrightnessSamples(requireContext()));
        final AuroraDisplayOpticsHelper.BrightnessCurve savedCurveBefore =
                AuroraDisplayOpticsHelper.readBrightnessCurve(requireContext());

        final int[] curAnchorIdx = new int[] {0};
        final float[] curRgb = new float[] {1.0f, 1.0f, 1.0f};
        final boolean[] autoComparing = new boolean[] {false};
        final boolean[] showingOriginal = new boolean[] {false};
        final Handler wizHandler = new Handler(Looper.getMainLooper());

        final float dp = getResources().getDisplayMetrics().density;
        final LinearLayout root = new LinearLayout(requireContext());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding((int) (18 * dp), (int) (12 * dp), (int) (18 * dp), (int) (8 * dp));

        final TextView infoView = new TextView(requireContext());
        infoView.setTextSize(13f);
        root.addView(infoView);

        // Brightness anchor selector row
        final LinearLayout anchorRow = new LinearLayout(requireContext());
        anchorRow.setOrientation(LinearLayout.HORIZONTAL);
        final Button[] anchorBtns = new Button[anchors.length];
        for (int i = 0; i < anchors.length; i++) {
            final int idx = i;
            final Button b = new Button(requireContext(), null,
                    android.R.attr.buttonBarButtonStyle);
            b.setText(Math.round(anchors[i] * 100f) + "%");
            b.setTextSize(11f);
            b.setPadding(0, 0, 0, 0);
            anchorRow.addView(b, new LinearLayout.LayoutParams(
                    0, (int) (36 * dp), 1f));
            anchorBtns[i] = b;
            b.setOnClickListener(v -> curAnchorIdx[0] = idx);
        }
        root.addView(anchorRow);

        // Grayscale reference swatch bar
        final LinearLayout swatch = new LinearLayout(requireContext());
        swatch.setOrientation(LinearLayout.HORIZONTAL);
        final int[] grays = new int[] {0xFF1E1E1E, 0xFF484848, 0xFF808080, 0xFFB8B8B8, 0xFFFFFFFF};
        for (int c : grays) {
            final View v = new View(requireContext());
            v.setBackgroundColor(c);
            swatch.addView(v, new LinearLayout.LayoutParams(0, (int) (32 * dp), 1f));
        }
        final LinearLayout.LayoutParams swatchLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (int) (32 * dp));
        swatchLp.topMargin = (int) (8 * dp);
        swatchLp.bottomMargin = (int) (8 * dp);
        root.addView(swatch, swatchLp);

        final TextView rLabel = new TextView(requireContext());
        final SeekBar rSeek = new SeekBar(requireContext());
        rSeek.setMax(50); // 50..100
        final TextView gLabel = new TextView(requireContext());
        final SeekBar gSeek = new SeekBar(requireContext());
        gSeek.setMax(50);
        final TextView bLabel = new TextView(requireContext());
        final SeekBar bSeek = new SeekBar(requireContext());
        bSeek.setMax(50);

        root.addView(rLabel);
        root.addView(rSeek);
        root.addView(gLabel);
        root.addView(gSeek);
        root.addView(bLabel);
        root.addView(bSeek);

        // Action row inside wizard: Record Point + 0.5s Original Compare
        final LinearLayout actionRow = new LinearLayout(requireContext());
        actionRow.setOrientation(LinearLayout.HORIZONTAL);
        final Button recordBtn = new Button(requireContext(), null,
                android.R.attr.buttonBarButtonStyle);
        recordBtn.setText(R.string.aurora_calib_wizard_record_point);
        final Button compareBtn = new Button(requireContext(), null,
                android.R.attr.buttonBarButtonStyle);
        compareBtn.setText(R.string.aurora_compare_auto_start);
        actionRow.addView(recordBtn, new LinearLayout.LayoutParams(0, (int) (40 * dp), 1f));
        actionRow.addView(compareBtn, new LinearLayout.LayoutParams(0, (int) (40 * dp), 1f));
        root.addView(actionRow);

        final boolean[] applied = { false };
        final AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.aurora_calib_wizard_title)
                .setView(root)
                .setNegativeButton(android.R.string.cancel, (d, w) -> {
                    AuroraDisplayOpticsHelper.saveBrightnessCurve(
                            requireContext(), savedCurveBefore);
                })
                .setPositiveButton(R.string.aurora_calib_wizard_fit_apply, (d, w) -> {
                    applied[0] = true;
                    final AuroraDisplayOpticsHelper.BrightnessCurve fitted =
                            AuroraDisplayOpticsHelper.fitScientificBrightnessCurve(samples);
                    AuroraDisplayOpticsHelper.saveBrightnessSamples(requireContext(), samples);
                    AuroraDisplayOpticsHelper.saveBrightnessCurve(requireContext(), fitted);
                    refreshUi();
                })
                .create();

        final Runnable previewLive = () -> {
            final float r = curRgb[0], g = curRgb[1], b = curRgb[2];
            rLabel.setText(String.format(Locale.US, "R: %d%%", Math.round(r * 100f)));
            gLabel.setText(String.format(Locale.US, "G: %d%%", Math.round(g * 100f)));
            bLabel.setText(String.format(Locale.US, "B: %d%%", Math.round(b * 100f)));
            final AuroraDisplayOpticsHelper.BrightnessCurve previewCurve =
                    new AuroraDisplayOpticsHelper.BrightnessCurve(
                            AuroraDisplayOpticsHelper.DEFAULT_CURVE_X,
                            new float[] {r, r, r, r, r},
                            new float[] {g, g, g, g, g},
                            new float[] {b, b, b, b, b});
            AuroraDisplayOpticsHelper.saveBrightnessCurve(requireContext(), previewCurve);
        };

        final Runnable refreshWizardHeader = () -> {
            final float targetB = anchors[curAnchorIdx[0]];
            for (int i = 0; i < anchorBtns.length; i++) {
                anchorBtns[i].setAlpha(i == curAnchorIdx[0] ? 1.0f : 0.45f);
            }
            // Temporarily set dialog window brightness so user sees that exact physical level
            final Window w = dialog.getWindow();
            if (w != null) {
                final WindowManager.LayoutParams lp = w.getAttributes();
                lp.screenBrightness = Math.max(0.02f, targetB);
                w.setAttributes(lp);
            }
            final StringBuilder recorded = new StringBuilder();
            for (AuroraDisplayOpticsHelper.BrightnessSample s : samples) {
                if (recorded.length() > 0) recorded.append(", ");
                recorded.append(Math.round(s.brightness * 100f)).append('%');
            }
            infoView.setText(getString(R.string.aurora_calib_wizard_status,
                    Math.round(targetB * 100f),
                    recorded.length() == 0 ? "-" : recorded.toString()));
        };

        final Runnable loadAnchorValues = () -> {
            final float targetB = anchors[curAnchorIdx[0]];
            AuroraDisplayOpticsHelper.BrightnessSample found = null;
            for (AuroraDisplayOpticsHelper.BrightnessSample s : samples) {
                if (Math.abs(s.brightness - targetB) < 0.03f) {
                    found = s;
                    break;
                }
            }
            if (found != null) {
                curRgb[0] = found.r;
                curRgb[1] = found.g;
                curRgb[2] = found.b;
            } else {
                curRgb[0] = AuroraDisplayOpticsHelper.evaluateMonotoneCubicSpline(
                        savedCurveBefore.x, savedCurveBefore.r, targetB);
                curRgb[1] = AuroraDisplayOpticsHelper.evaluateMonotoneCubicSpline(
                        savedCurveBefore.x, savedCurveBefore.g, targetB);
                curRgb[2] = AuroraDisplayOpticsHelper.evaluateMonotoneCubicSpline(
                        savedCurveBefore.x, savedCurveBefore.b, targetB);
            }
            rSeek.setProgress(Math.round((curRgb[0] - 0.50f) * 100f));
            gSeek.setProgress(Math.round((curRgb[1] - 0.50f) * 100f));
            bSeek.setProgress(Math.round((curRgb[2] - 0.50f) * 100f));
            refreshWizardHeader.run();
            previewLive.run();
        };

        for (int i = 0; i < anchorBtns.length; i++) {
            final int idx = i;
            anchorBtns[i].setOnClickListener(v -> {
                curAnchorIdx[0] = idx;
                loadAnchorValues.run();
            });
        }

        final SeekBar.OnSeekBarChangeListener seekListener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                curRgb[0] = 0.50f + rSeek.getProgress() / 100.0f;
                curRgb[1] = 0.50f + gSeek.getProgress() / 100.0f;
                curRgb[2] = 0.50f + bSeek.getProgress() / 100.0f;
                previewLive.run();
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        };
        rSeek.setOnSeekBarChangeListener(seekListener);
        gSeek.setOnSeekBarChangeListener(seekListener);
        bSeek.setOnSeekBarChangeListener(seekListener);

        recordBtn.setOnClickListener(v -> {
            final float targetB = anchors[curAnchorIdx[0]];
            samples.removeIf(s -> Math.abs(s.brightness - targetB) < 0.03f);
            samples.add(new AuroraDisplayOpticsHelper.BrightnessSample(
                    targetB, curRgb[0], curRgb[1], curRgb[2]));
            refreshWizardHeader.run();
        });

        final Runnable compareTick = new Runnable() {
            @Override
            public void run() {
                if (!autoComparing[0]) return;
                showingOriginal[0] = !showingOriginal[0];
                AuroraDisplayOpticsHelper.setCompareBypass(requireContext(),
                        showingOriginal[0] ? AuroraDisplayOpticsHelper.BYPASS_CALIB : 0);
                wizHandler.postDelayed(this, 500L);
            }
        };

        compareBtn.setOnClickListener(v -> {
            autoComparing[0] = !autoComparing[0];
            if (autoComparing[0]) {
                compareBtn.setText(R.string.aurora_compare_auto_stop);
                showingOriginal[0] = false;
                wizHandler.post(compareTick);
            } else {
                compareBtn.setText(R.string.aurora_compare_auto_start);
                wizHandler.removeCallbacks(compareTick);
                AuroraDisplayOpticsHelper.setCompareBypass(requireContext(), 0);
            }
        });

        dialog.setOnDismissListener(d -> {
            autoComparing[0] = false;
            wizHandler.removeCallbacks(compareTick);
            AuroraDisplayOpticsHelper.setCompareBypass(requireContext(), 0);
            if (!applied[0] && isAdded()) {
                AuroraDisplayOpticsHelper.saveBrightnessCurve(
                        requireContext(), savedCurveBefore);
            }
        });

        dialog.show();
        loadAnchorValues.run();
    }

    private void showPresetDialog() {
        if (!isAdded()) return;
        final CharSequence[] items = new CharSequence[] {
                getString(R.string.aurora_calib_preset_neutral),
                getString(R.string.aurora_calib_preset_anti_green),
                getString(R.string.aurora_calib_preset_warm_night),
                getString(R.string.aurora_calib_preset_cinema)
        };
        new AlertDialog.Builder(requireContext())
                .setTitle(R.string.aurora_calib_preset_title)
                .setItems(items, (dialog, which) -> applyPreset(which))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void applyPreset(int index) {
        if (index == 0) {
            AuroraDisplayOpticsHelper.saveBrightnessCurve(
                    requireContext(), AuroraDisplayOpticsHelper.BrightnessCurve.neutral());
            AuroraDisplayOpticsHelper.saveBrightnessSamples(requireContext(), new ArrayList<>());
            AuroraDisplayOpticsHelper.saveRefreshProfiles(requireContext(), new ArrayList<>());
        } else if (index == 1) {
            AuroraDisplayOpticsHelper.saveBrightnessCurve(
                    requireContext(), AuroraDisplayOpticsHelper.BrightnessCurve.antiGreenOled());
            final List<AuroraDisplayOpticsHelper.RefreshProfile> list = new ArrayList<>();
            for (int hz : mSupportedRates) {
                final float tint = hz >= 90 ? -6.0f : -2.0f;
                list.add(new AuroraDisplayOpticsHelper.RefreshProfile(
                        hz, 1.0f, 1.0f, 1.0f, 0.0f, tint, 1.0f));
            }
            AuroraDisplayOpticsHelper.saveRefreshProfiles(requireContext(), list);
        } else if (index == 2) {
            AuroraDisplayOpticsHelper.saveBrightnessCurve(
                    requireContext(), AuroraDisplayOpticsHelper.BrightnessCurve.warmNight());
            final List<AuroraDisplayOpticsHelper.RefreshProfile> list = new ArrayList<>();
            for (int hz : mSupportedRates) {
                list.add(new AuroraDisplayOpticsHelper.RefreshProfile(
                        hz, 1.0f, 1.0f, 1.0f, 10.0f, 0.0f, 0.96f));
            }
            AuroraDisplayOpticsHelper.saveRefreshProfiles(requireContext(), list);
        } else if (index == 3) {
            AuroraDisplayOpticsHelper.saveBrightnessCurve(
                    requireContext(), AuroraDisplayOpticsHelper.BrightnessCurve.neutral());
            final List<AuroraDisplayOpticsHelper.RefreshProfile> list = new ArrayList<>();
            for (int hz : mSupportedRates) {
                list.add(new AuroraDisplayOpticsHelper.RefreshProfile(
                        hz, 1.0f, 0.98f, 0.96f, 4.0f, -2.0f, 0.92f));
            }
            AuroraDisplayOpticsHelper.saveRefreshProfiles(requireContext(), list);
        }
        refreshUi();
    }
}
