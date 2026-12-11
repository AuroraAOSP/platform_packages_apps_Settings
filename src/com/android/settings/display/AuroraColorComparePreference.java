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

import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.Display;
import android.view.MotionEvent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;

/**
 * Interactive reference swatch strip + live A/B comparator supporting:
 * <ul>
 *   <li>Hold-to-compare (Original vs Calibrated)</li>
 *   <li>0.5s automatic alternating A/B color comparison</li>
 *   <li>0.5s automatic refresh-rate alternating comparison (Ref Hz ↔ Target Hz)</li>
 * </ul>
 */
public class AuroraColorComparePreference extends Preference {

    private static final long COMPARE_INTERVAL_MS = 500L;

    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private TextView mStatusView;
    private Button mHoldBtn;
    private Button mAutoBtn;

    private int mBypassMask = AuroraDisplayOpticsHelper.BYPASS_CALIB;
    private boolean mAutoColorComparing;
    private boolean mShowingOriginal;
    private boolean mHoldingOriginal;

    // Refresh-rate 0.5s comparator state
    private Activity mHostActivity;
    private boolean mHzComparing;
    private boolean mHzShowingTarget;
    private int mRefHz = 120;
    private int mTargetHz = 60;

    private final Runnable mAutoColorTick = new Runnable() {
        @Override
        public void run() {
            if (!mAutoColorComparing) return;
            mShowingOriginal = !mShowingOriginal;
            AuroraDisplayOpticsHelper.setCompareBypass(
                    getContext(), mShowingOriginal ? mBypassMask : 0);
            updateLabels();
            mHandler.postDelayed(this, COMPARE_INTERVAL_MS);
        }
    };

    private final Runnable mHzTick = new Runnable() {
        @Override
        public void run() {
            if (!mHzComparing) return;
            mHzShowingTarget = !mHzShowingTarget;
            applyWindowRefreshRate(mHzShowingTarget ? mTargetHz : mRefHz);
            updateLabels();
            mHandler.postDelayed(this, COMPARE_INTERVAL_MS);
        }
    };

    public AuroraColorComparePreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.aurora_color_compare_card);
        setSelectable(false);
    }

    public void setBypassMask(int bypassMask) {
        mBypassMask = bypassMask;
    }

    public void setHostActivity(@Nullable Activity activity) {
        mHostActivity = activity;
    }

    public boolean isHzComparing() {
        return mHzComparing;
    }

    public void startHzCompare(int refHz, int targetHz) {
        stopAutoColorCompare();
        mRefHz = refHz;
        mTargetHz = targetHz;
        mHzComparing = true;
        mHzShowingTarget = false;
        mHandler.removeCallbacks(mHzTick);
        applyWindowRefreshRate(mRefHz);
        updateLabels();
        mHandler.postDelayed(mHzTick, COMPARE_INTERVAL_MS);
    }

    public void stopHzCompare() {
        if (!mHzComparing) return;
        mHzComparing = false;
        mHandler.removeCallbacks(mHzTick);
        restoreWindowRefreshRate();
        updateLabels();
    }

    public void stopAll() {
        stopAutoColorCompare();
        stopHzCompare();
        if (mHoldingOriginal) {
            mHoldingOriginal = false;
            AuroraDisplayOpticsHelper.setCompareBypass(getContext(), 0);
        }
        updateLabels();
    }

    private void stopAutoColorCompare() {
        if (!mAutoColorComparing) return;
        mAutoColorComparing = false;
        mShowingOriginal = false;
        mHandler.removeCallbacks(mAutoColorTick);
        AuroraDisplayOpticsHelper.setCompareBypass(getContext(), 0);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        mStatusView = (TextView) holder.findViewById(R.id.aurora_compare_status);
        mHoldBtn = (Button) holder.findViewById(R.id.aurora_compare_btn_hold);
        mAutoBtn = (Button) holder.findViewById(R.id.aurora_compare_btn_auto);

        if (mHoldBtn != null) {
            mHoldBtn.setOnTouchListener((v, event) -> {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        stopAutoColorCompare();
                        stopHzCompare();
                        mHoldingOriginal = true;
                        AuroraDisplayOpticsHelper.setCompareBypass(getContext(), mBypassMask);
                        updateLabels();
                        v.setPressed(true);
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        mHoldingOriginal = false;
                        AuroraDisplayOpticsHelper.setCompareBypass(getContext(), 0);
                        updateLabels();
                        v.setPressed(false);
                        return true;
                }
                return false;
            });
        }

        if (mAutoBtn != null) {
            mAutoBtn.setOnClickListener(v -> {
                if (mAutoColorComparing) {
                    stopAutoColorCompare();
                } else {
                    stopHzCompare();
                    mAutoColorComparing = true;
                    mShowingOriginal = false;
                    mHandler.removeCallbacks(mAutoColorTick);
                    mHandler.post(mAutoColorTick);
                }
                updateLabels();
            });
        }
        updateLabels();
    }

    private void applyWindowRefreshRate(int hz) {
        if (mHostActivity == null || mHostActivity.isFinishing()) return;
        final Window window = mHostActivity.getWindow();
        if (window == null) return;
        final WindowManager.LayoutParams lp = window.getAttributes();
        final Display.Mode mode =
                AuroraDisplayOpticsHelper.findModeForRefreshRate(getContext(), hz);
        if (mode != null) {
            lp.preferredDisplayModeId = mode.getModeId();
            lp.preferredRefreshRate = mode.getRefreshRate();
        } else {
            lp.preferredDisplayModeId = 0;
            lp.preferredRefreshRate = hz;
        }
        window.setAttributes(lp);
    }

    private void restoreWindowRefreshRate() {
        if (mHostActivity == null || mHostActivity.isFinishing()) return;
        final Window window = mHostActivity.getWindow();
        if (window == null) return;
        final WindowManager.LayoutParams lp = window.getAttributes();
        lp.preferredDisplayModeId = 0;
        lp.preferredRefreshRate = 0.0f;
        window.setAttributes(lp);
    }

    private void updateLabels() {
        final Context ctx = getContext();
        if (mStatusView != null) {
            if (mHzComparing) {
                mStatusView.setText(mHzShowingTarget
                        ? ctx.getString(R.string.aurora_compare_status_hz_target, mTargetHz)
                        : ctx.getString(R.string.aurora_compare_status_hz_ref, mRefHz));
            } else if (mHoldingOriginal || (mAutoColorComparing && mShowingOriginal)) {
                mStatusView.setText(R.string.aurora_compare_status_original);
            } else {
                mStatusView.setText(R.string.aurora_compare_status_calibrated);
            }
        }
        if (mAutoBtn != null) {
            mAutoBtn.setText(mAutoColorComparing
                    ? R.string.aurora_compare_auto_stop
                    : R.string.aurora_compare_auto_start);
        }
    }
}
