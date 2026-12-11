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

/** Displays OLED Burn-In Care summary on the Display Settings page. */
public class AuroraOledBurnInCareEntryController extends BasePreferenceController {

    public AuroraOledBurnInCareEntryController(@NonNull Context context, @NonNull String key) {
        super(context, key);
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }

    @Override
    public CharSequence getSummary() {
        if (!AuroraOledBurnInCareHelper.isEnabled(mContext)) {
            return mContext.getText(R.string.aurora_oled_burnin_care_entry_off);
        }
        final int mode = AuroraOledBurnInCareHelper.getMode(mContext);
        return mContext.getText(mode == AuroraOledBurnInCareHelper.MODE_TRANSIENT_REFRESH
                ? R.string.aurora_oled_burnin_care_entry_refresh
                : R.string.aurora_oled_burnin_care_entry_adaptive);
    }
}
