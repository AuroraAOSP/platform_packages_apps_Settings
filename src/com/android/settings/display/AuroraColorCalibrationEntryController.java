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

import com.android.settings.R;
import com.android.settings.core.BasePreferenceController;

/** Display settings entry controller for Aurora Screen Color Calibration. */
public class AuroraColorCalibrationEntryController extends BasePreferenceController {

    public AuroraColorCalibrationEntryController(@NonNull Context context, @NonNull String key) {
        super(context, key);
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }

    @Override
    public CharSequence getSummary() {
        if (!AuroraDisplayOpticsHelper.isCalibEnabled(mContext)) {
            return mContext.getText(R.string.aurora_display_state_off);
        }
        final boolean hz = AuroraDisplayOpticsHelper.isCalibHzEnabled(mContext);
        final boolean br = AuroraDisplayOpticsHelper.isCalibBrightnessEnabled(mContext);
        if (hz && br) {
            return mContext.getText(R.string.aurora_calib_summary_both);
        } else if (hz) {
            return mContext.getText(R.string.aurora_calib_summary_hz_only);
        } else if (br) {
            return mContext.getText(R.string.aurora_calib_summary_brightness_only);
        }
        return mContext.getText(R.string.aurora_display_state_on);
    }
}
