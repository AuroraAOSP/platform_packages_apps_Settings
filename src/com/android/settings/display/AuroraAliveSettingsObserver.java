/*
 * SPDX-License-Identifier: Apache-2.0
 */
package com.android.settings.display;

import android.app.WallpaperManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.database.ContentObserver;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import java.util.List;

/** Shared Secure-settings helper and observer for Aurora Alive & AOD controls. */
final class AuroraAliveSettingsObserver extends ContentObserver {
    static final String AOD_AUTO_BRIGHTNESS_KEY = "aurora_aod_auto_brightness";
    static final String AOD_DIM_PERCENT_KEY = "aurora_aod_dim_percent";
    static final String AOD_ACTIVE_TIMEOUT_KEY = "aurora_aod_active_timeout_sec";
    static final String AOD_LIFT_TO_SHOW_KEY = "aurora_aod_lift_to_show";
    static final String AOD_CLOCK_KEY = "aurora_alive_aod_clock_enabled";

    static final int DEFAULT_AOD_DIM_PERCENT = 33;
    static final int MIN_AOD_DIM_PERCENT = 10;
    static final int MAX_AOD_DIM_PERCENT = 80;

    static final int DEFAULT_AOD_TIMEOUT_SEC = 10;
    static final int MIN_AOD_TIMEOUT_SEC = 3;
    static final int MAX_AOD_TIMEOUT_SEC = 60;

    private final ContentResolver mResolver;
    private final Runnable mCallback;

    AuroraAliveSettingsObserver(Context context, Runnable callback) {
        super(new Handler(Looper.getMainLooper()));
        mResolver = context.getContentResolver();
        mCallback = callback;
    }

    void register() {
        for (String key : List.of(
                AOD_AUTO_BRIGHTNESS_KEY,
                AOD_DIM_PERCENT_KEY,
                AOD_ACTIVE_TIMEOUT_KEY,
                AOD_LIFT_TO_SHOW_KEY,
                AOD_CLOCK_KEY,
                Settings.Secure.DOZE_ALWAYS_ON,
                Settings.Secure.DOZE_ALWAYS_ON_WALLPAPER_ENABLED)) {
            mResolver.registerContentObserver(Settings.Secure.getUriFor(key), false, this);
        }
    }

    void unregister() {
        mResolver.unregisterContentObserver(this);
    }

    @Override
    public void onChange(boolean selfChange) {
        mCallback.run();
    }

    static boolean isWallpaperSupported(Context context) {
        final WallpaperManager manager = context.getSystemService(WallpaperManager.class);
        return manager != null && manager.isWallpaperSupported();
    }

    static boolean isAutoAodBrightnessEnabled(Context context) {
        return Settings.Secure.getInt(context.getContentResolver(), AOD_AUTO_BRIGHTNESS_KEY, 1) == 1;
    }

    static int getAodDimPercent(Context context) {
        final int raw = Settings.Secure.getInt(
                context.getContentResolver(), AOD_DIM_PERCENT_KEY, DEFAULT_AOD_DIM_PERCENT);
        return Math.max(MIN_AOD_DIM_PERCENT, Math.min(MAX_AOD_DIM_PERCENT, raw));
    }

    static boolean setAodDimPercent(Context context, int percent) {
        final int clamped = Math.max(MIN_AOD_DIM_PERCENT, Math.min(MAX_AOD_DIM_PERCENT, percent));
        return Settings.Secure.putInt(context.getContentResolver(), AOD_DIM_PERCENT_KEY, clamped);
    }

    static int getAodActiveTimeoutSec(Context context) {
        final int raw = Settings.Secure.getInt(
                context.getContentResolver(), AOD_ACTIVE_TIMEOUT_KEY, DEFAULT_AOD_TIMEOUT_SEC);
        return Math.max(MIN_AOD_TIMEOUT_SEC, Math.min(MAX_AOD_TIMEOUT_SEC, raw));
    }

    static boolean setAodActiveTimeoutSec(Context context, int seconds) {
        final int clamped = Math.max(MIN_AOD_TIMEOUT_SEC, Math.min(MAX_AOD_TIMEOUT_SEC, seconds));
        return Settings.Secure.putInt(context.getContentResolver(), AOD_ACTIVE_TIMEOUT_KEY, clamped);
    }

    static boolean isLiftToShowAodEnabled(Context context) {
        return Settings.Secure.getInt(context.getContentResolver(), AOD_LIFT_TO_SHOW_KEY, 1) == 1;
    }

    static boolean supportsAodWallpaper(Context context) {
        if (!isWallpaperSupported(context)) return false;
        try {
            final Resources sysui = context.getPackageManager()
                    .getResourcesForApplication("com.android.systemui");
            final int id = sysui.getIdentifier("config_dozeSupportsAodWallpaperOverride",
                    "integer", "com.android.systemui");
            if (id != 0) {
                final int override = sysui.getInteger(id);
                if (override == 0 || override == 1) return override == 1;
            }
        } catch (PackageManager.NameNotFoundException | Resources.NotFoundException ignored) {
        }
        return context.getResources().getBoolean(
                com.android.internal.R.bool.config_dozeSupportsAodWallpaper);
    }
}
