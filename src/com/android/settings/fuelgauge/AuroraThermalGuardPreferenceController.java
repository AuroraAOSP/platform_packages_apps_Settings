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

package com.android.settings.fuelgauge;

import android.content.ContentResolver;
import android.content.Context;
import android.provider.Settings;

import com.android.settings.R;
import com.android.settings.core.BasePreferenceController;

/** Summary controller for the Battery page entry of Thermal Runaway Guard. */
public class AuroraThermalGuardPreferenceController extends BasePreferenceController {
    private static final int DEFAULT_SNOOZE_MINUTES = 30;

    public AuroraThermalGuardPreferenceController(Context context, String preferenceKey) {
        super(context, preferenceKey);
    }

    @Override
    public int getAvailabilityStatus() {
        return AVAILABLE;
    }

    @Override
    public CharSequence getSummary() {
        final ContentResolver cr = mContext.getContentResolver();
        final boolean enabled = Settings.Secure.getInt(
                cr, Settings.Secure.AURORA_THERMAL_GUARD_ENABLED, 1) != 0;
        if (!enabled) {
            return mContext.getString(R.string.aurora_thermal_guard_summary_disabled);
        }
        final long snoozeUntil = Settings.Secure.getLong(
                cr, Settings.Secure.AURORA_THERMAL_GUARD_SNOOZE_UNTIL, 0L);
        final long now = System.currentTimeMillis();
        if (snoozeUntil > now) {
            final int minsLeft = (int) Math.max(1L, (snoozeUntil - now + 59_999L) / 60_000L);
            return mContext.getString(R.string.aurora_thermal_guard_summary_snoozed, minsLeft);
        }
        final int snoozeMins = Settings.Secure.getInt(
                cr, Settings.Secure.AURORA_THERMAL_GUARD_SNOOZE_MINUTES, DEFAULT_SNOOZE_MINUTES);
        return mContext.getString(R.string.aurora_thermal_guard_summary_enabled, snoozeMins);
    }
}
