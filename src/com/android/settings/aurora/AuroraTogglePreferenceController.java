/*
 * Copyright (C) 2026 AuroraAOSP
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.settings.aurora;

import android.app.ActivityManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.UserManager;
import android.provider.Settings;

import com.android.internal.view.RotationPolicy;
import com.android.settings.R;
import com.android.settings.core.TogglePreferenceController;

/** Small settings backed by existing platform stores; no separate preference copy. */
public class AuroraTogglePreferenceController extends TogglePreferenceController {
    static final String ROTATION = "show_rotation_suggestions";
    static final String DOWNGRADE = "pm_downgrade_allowed";
    static final String CLOCK_SECONDS = "clock_seconds";
    static final String HIDE_ACTIVITY = "aurora_hide_network_activity";
    static final String NFC_SOUNDS = "aurora_nfc_sounds_enabled";
    static final String QS_GLASS = "aurora_qs_glass";

    public AuroraTogglePreferenceController(Context context, String key) {
        super(context, key);
        switch (key) {
            case ROTATION:
            case DOWNGRADE:
            case CLOCK_SECONDS:
            case HIDE_ACTIVITY:
            case NFC_SOUNDS:
            case QS_GLASS:
                break;
            default:
                throw new IllegalArgumentException("Unknown Aurora toggle: " + key);
        }
    }

    @Override
    public int getAvailabilityStatus() {
        UserManager users = mContext.getSystemService(UserManager.class);
        // System UI and NFC track the foreground user, not a managed profile's settings.
        if (users != null && users.isManagedProfile()) {
            return DISABLED_FOR_USER;
        }
        switch (getPreferenceKey()) {
            case ROTATION:
                return RotationPolicy.isRotationSupported(mContext)
                        && !ActivityManager.isLowRamDeviceStatic()
                        ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
            case DOWNGRADE:
                return users != null && users.isAdminUser()
                        && !users.hasUserRestriction(UserManager.DISALLOW_INSTALL_APPS)
                        && !users.hasUserRestriction(UserManager.DISALLOW_DEBUGGING_FEATURES)
                        ? AVAILABLE : DISABLED_FOR_USER;
            case NFC_SOUNDS:
                return mContext.getPackageManager().hasSystemFeature(PackageManager.FEATURE_NFC)
                        ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
            case QS_GLASS:
                return android.view.CrossWindowBlurListeners.CROSS_WINDOW_BLUR_SUPPORTED
                        && ActivityManager.isHighEndGfx() ? AVAILABLE : UNSUPPORTED_ON_DEVICE;
            default:
                return AVAILABLE;
        }
    }

    @Override
    public boolean isChecked() {
        if (DOWNGRADE.equals(getPreferenceKey())) {
            return Settings.Global.getInt(mContext.getContentResolver(), DOWNGRADE, 0) != 0;
        }
        return Settings.Secure.getInt(mContext.getContentResolver(), getPreferenceKey(),
                defaultValue()) != 0;
    }

    @Override
    public boolean setChecked(boolean checked) {
        if (getAvailabilityStatus() != AVAILABLE) {
            return false;
        }
        if (DOWNGRADE.equals(getPreferenceKey())) {
            return Settings.Global.putInt(mContext.getContentResolver(), DOWNGRADE, checked ? 1 : 0);
        }
        return Settings.Secure.putInt(mContext.getContentResolver(), getPreferenceKey(),
                checked ? 1 : 0);
    }

    private int defaultValue() {
        return ROTATION.equals(getPreferenceKey()) || NFC_SOUNDS.equals(getPreferenceKey()) ? 1 : 0;
    }

    @Override
    public int getSliceHighlightMenuRes() {
        switch (getPreferenceKey()) {
            case DOWNGRADE:
                return R.string.menu_key_apps;
            case NFC_SOUNDS:
                return R.string.menu_key_connected_devices;
            default:
                return R.string.menu_key_display;
        }
    }
}
