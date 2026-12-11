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

import android.app.settings.SettingsEnums;
import android.content.ContentResolver;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import androidx.annotation.Nullable;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.SwitchPreferenceCompat;

import com.android.settings.R;
import com.android.settings.dashboard.DashboardFragment;
import com.android.settings.search.BaseSearchIndexProvider;
import com.android.settingslib.search.SearchIndexable;
import com.android.settingslib.widget.MainSwitchPreference;

/** Settings subpage for configuring Aurora Thermal Runaway Guard. */
@SearchIndexable(forTarget = SearchIndexable.ALL & ~SearchIndexable.ARC)
public class AuroraThermalGuardSettings extends DashboardFragment {
    private static final String TAG = "AuroraThermalGuardSettings";
    private static final String KEY_ENABLED = "aurora_thermal_guard_enabled";
    private static final String KEY_SNOOZE_MINUTES = "aurora_thermal_guard_snooze_minutes";
    private static final String KEY_CHARGING_ENABLED = "aurora_thermal_guard_charging_enabled";
    private static final String KEY_SNOOZE_STATUS = "aurora_thermal_guard_snooze_status";
    private static final int DEFAULT_SNOOZE_MINUTES = 30;

    private MainSwitchPreference mEnabledPref;
    private ListPreference mSnoozeMinutesPref;
    private SwitchPreferenceCompat mChargingPref;
    private Preference mStatusPref;

    private final ContentObserver mObserver =
            new ContentObserver(new Handler(Looper.getMainLooper())) {
                @Override
                public void onChange(boolean selfChange, @Nullable Uri uri) {
                    syncPreferencesFromSettings();
                }
            };

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.FUELGAUGE_POWER_USAGE_SUMMARY_V2;
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.aurora_thermal_guard_settings;
    }

    @Override
    protected String getLogTag() {
        return TAG;
    }

    @Override
    public void onCreate(Bundle icicle) {
        super.onCreate(icicle);
        mEnabledPref = findPreference(KEY_ENABLED);
        mSnoozeMinutesPref = findPreference(KEY_SNOOZE_MINUTES);
        mChargingPref = findPreference(KEY_CHARGING_ENABLED);
        mStatusPref = findPreference(KEY_SNOOZE_STATUS);

        if (mEnabledPref != null) {
            mEnabledPref.setOnPreferenceChangeListener((pref, newValue) -> {
                final boolean on = (boolean) newValue;
                Settings.Secure.putInt(getContentResolver(),
                        Settings.Secure.AURORA_THERMAL_GUARD_ENABLED, on ? 1 : 0);
                syncPreferencesFromSettings();
                return true;
            });
        }
        if (mSnoozeMinutesPref != null) {
            mSnoozeMinutesPref.setOnPreferenceChangeListener((pref, newValue) -> {
                final int mins = Integer.parseInt((String) newValue);
                Settings.Secure.putInt(getContentResolver(),
                        Settings.Secure.AURORA_THERMAL_GUARD_SNOOZE_MINUTES, mins);
                syncPreferencesFromSettings();
                return true;
            });
        }
        if (mChargingPref != null) {
            mChargingPref.setOnPreferenceChangeListener((pref, newValue) -> {
                final boolean on = (boolean) newValue;
                Settings.Secure.putInt(getContentResolver(),
                        Settings.Secure.AURORA_THERMAL_GUARD_CHARGING_ENABLED, on ? 1 : 0);
                return true;
            });
        }
        if (mStatusPref != null) {
            mStatusPref.setOnPreferenceClickListener(pref -> {
                Settings.Secure.putLong(getContentResolver(),
                        Settings.Secure.AURORA_THERMAL_GUARD_SNOOZE_UNTIL, 0L);
                syncPreferencesFromSettings();
                return true;
            });
        }
        syncPreferencesFromSettings();
    }

    @Override
    public void onStart() {
        super.onStart();
        final ContentResolver cr = getContentResolver();
        cr.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.AURORA_THERMAL_GUARD_ENABLED),
                false, mObserver);
        cr.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.AURORA_THERMAL_GUARD_SNOOZE_MINUTES),
                false, mObserver);
        cr.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.AURORA_THERMAL_GUARD_CHARGING_ENABLED),
                false, mObserver);
        cr.registerContentObserver(
                Settings.Secure.getUriFor(Settings.Secure.AURORA_THERMAL_GUARD_SNOOZE_UNTIL),
                false, mObserver);
        syncPreferencesFromSettings();
    }

    @Override
    public void onStop() {
        super.onStop();
        getContentResolver().unregisterContentObserver(mObserver);
    }

    private void syncPreferencesFromSettings() {
        if (getContext() == null) {
            return;
        }
        final ContentResolver cr = getContentResolver();
        final boolean enabled = Settings.Secure.getInt(
                cr, Settings.Secure.AURORA_THERMAL_GUARD_ENABLED, 1) != 0;
        final boolean chargingEnabled = Settings.Secure.getInt(
                cr, Settings.Secure.AURORA_THERMAL_GUARD_CHARGING_ENABLED, 1) != 0;
        final int snoozeMinutes = Settings.Secure.getInt(
                cr, Settings.Secure.AURORA_THERMAL_GUARD_SNOOZE_MINUTES, DEFAULT_SNOOZE_MINUTES);
        final long snoozeUntil = Settings.Secure.getLong(
                cr, Settings.Secure.AURORA_THERMAL_GUARD_SNOOZE_UNTIL, 0L);

        if (mEnabledPref != null) {
            mEnabledPref.setChecked(enabled);
        }
        if (mSnoozeMinutesPref != null) {
            mSnoozeMinutesPref.setEnabled(enabled);
            mSnoozeMinutesPref.setValue(String.valueOf(snoozeMinutes));
            final CharSequence entry = mSnoozeMinutesPref.getEntry();
            if (entry != null) {
                mSnoozeMinutesPref.setSummary(entry);
            }
        }
        if (mChargingPref != null) {
            mChargingPref.setEnabled(enabled);
            mChargingPref.setChecked(chargingEnabled);
        }
        if (mStatusPref != null) {
            if (!enabled) {
                mStatusPref.setEnabled(false);
                mStatusPref.setSummary(R.string.aurora_thermal_guard_status_disabled);
            } else {
                final long now = System.currentTimeMillis();
                if (snoozeUntil > now) {
                    final int minsLeft = (int) Math.max(1L,
                            (snoozeUntil - now + 59_999L) / 60_000L);
                    mStatusPref.setEnabled(true);
                    mStatusPref.setSummary(getString(
                            R.string.aurora_thermal_guard_status_snoozed, minsLeft));
                } else {
                    mStatusPref.setEnabled(false);
                    mStatusPref.setSummary(R.string.aurora_thermal_guard_status_monitoring);
                }
            }
        }
    }

    /** For Search. */
    public static final BaseSearchIndexProvider SEARCH_INDEX_DATA_PROVIDER =
            new BaseSearchIndexProvider(R.xml.aurora_thermal_guard_settings);
}
