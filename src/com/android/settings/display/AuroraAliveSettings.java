/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.settings.display;

import android.app.settings.SettingsEnums;

import com.android.settings.R;
import com.android.settings.dashboard.DashboardFragment;

/** Dedicated page for Aurora Alive wallpaper effects and OpenAlive features. */
public class AuroraAliveSettings extends DashboardFragment {
    private static final String TAG = "AuroraAliveSettings";

    @Override
    public int getMetricsCategory() {
        return SettingsEnums.DISPLAY;
    }

    @Override
    protected int getPreferenceScreenResId() {
        return R.xml.aurora_alive_settings;
    }

    @Override
    protected String getLogTag() {
        return TAG;
    }
}
