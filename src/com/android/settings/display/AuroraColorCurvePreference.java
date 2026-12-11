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
import android.util.AttributeSet;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;

import java.util.Locale;

/** Custom Preference hosting the interactive RGB brightness calibration curve editor. */
public class AuroraColorCurvePreference extends Preference {

    private AuroraColorCurveView mCurveView;
    private TextView mReadoutView;
    private Button mBtnR;
    private Button mBtnG;
    private Button mBtnB;
    private Button mBtnAll;

    private int mActiveChannel = AuroraColorCurveView.CHANNEL_G;
    private AuroraDisplayOpticsHelper.BrightnessCurve mCurve;
    private float mCurrentBrightness = 0.5f;
    private boolean mInteractive = true;

    public AuroraColorCurvePreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.aurora_color_curve_editor);
        setSelectable(false);
    }

    public void refresh() {
        final Context ctx = getContext();
        mCurve = AuroraDisplayOpticsHelper.readBrightnessCurve(ctx);
        final AuroraDisplayOpticsHelper.Status st = AuroraDisplayOpticsHelper.readStatus(ctx);
        mCurrentBrightness = st.requestedBacklight;
        mInteractive = AuroraDisplayOpticsHelper.isCalibEnabled(ctx)
                && AuroraDisplayOpticsHelper.isCalibBrightnessEnabled(ctx);
        bindState();
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        mCurveView = (AuroraColorCurveView) holder.findViewById(R.id.aurora_color_curve_view);
        mReadoutView = (TextView) holder.findViewById(R.id.aurora_color_curve_readout);
        mBtnR = (Button) holder.findViewById(R.id.aurora_curve_btn_r);
        mBtnG = (Button) holder.findViewById(R.id.aurora_curve_btn_g);
        mBtnB = (Button) holder.findViewById(R.id.aurora_curve_btn_b);
        mBtnAll = (Button) holder.findViewById(R.id.aurora_curve_btn_all);

        if (mCurve == null) {
            mCurve = AuroraDisplayOpticsHelper.readBrightnessCurve(getContext());
        }

        if (mBtnR != null) {
            mBtnR.setOnClickListener(v -> selectChannel(AuroraColorCurveView.CHANNEL_R));
        }
        if (mBtnG != null) {
            mBtnG.setOnClickListener(v -> selectChannel(AuroraColorCurveView.CHANNEL_G));
        }
        if (mBtnB != null) {
            mBtnB.setOnClickListener(v -> selectChannel(AuroraColorCurveView.CHANNEL_B));
        }
        if (mBtnAll != null) {
            mBtnAll.setOnClickListener(v -> selectChannel(AuroraColorCurveView.CHANNEL_ALL));
        }

        if (mCurveView != null) {
            mCurveView.setOnCurveChangedListener((curve, finished) -> {
                mCurve = curve;
                AuroraDisplayOpticsHelper.saveBrightnessCurve(getContext(), curve);
                updateReadout();
            });
        }
        bindState();
    }

    private void selectChannel(int channel) {
        mActiveChannel = channel;
        bindState();
    }

    private void bindState() {
        if (mCurveView != null && mCurve != null) {
            mCurveView.setCurve(mCurve);
            mCurveView.setActiveChannel(mActiveChannel);
            mCurveView.setCurrentBrightness(mCurrentBrightness);
            mCurveView.setInteractive(mInteractive);
        }
        updateButtonSelection(mBtnR, mActiveChannel == AuroraColorCurveView.CHANNEL_R);
        updateButtonSelection(mBtnG, mActiveChannel == AuroraColorCurveView.CHANNEL_G);
        updateButtonSelection(mBtnB, mActiveChannel == AuroraColorCurveView.CHANNEL_B);
        updateButtonSelection(mBtnAll, mActiveChannel == AuroraColorCurveView.CHANNEL_ALL);
        updateReadout();
    }

    private void updateButtonSelection(@Nullable Button btn, boolean selected) {
        if (btn == null) return;
        btn.setAlpha(selected ? 1.0f : 0.48f);
        btn.setEnabled(mInteractive);
    }

    private void updateReadout() {
        if (mReadoutView == null || mCurve == null) return;
        final float r = AuroraDisplayOpticsHelper.evaluateMonotoneCubicSpline(
                mCurve.x, mCurve.r, mCurrentBrightness);
        final float g = AuroraDisplayOpticsHelper.evaluateMonotoneCubicSpline(
                mCurve.x, mCurve.g, mCurrentBrightness);
        final float b = AuroraDisplayOpticsHelper.evaluateMonotoneCubicSpline(
                mCurve.x, mCurve.b, mCurrentBrightness);
        mReadoutView.setText(getContext().getString(
                R.string.aurora_calib_curve_readout,
                Math.round(mCurrentBrightness * 100f),
                Math.round(r * 100f),
                Math.round(g * 100f),
                Math.round(b * 100f)));
    }
}
