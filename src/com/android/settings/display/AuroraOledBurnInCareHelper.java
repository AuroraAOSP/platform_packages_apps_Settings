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

import android.content.ContentResolver;
import android.content.Context;
import android.database.ContentObserver;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Base64;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONObject;

import java.util.List;

/** Shared Settings.Secure helper, telemetry parser, and observer for OLED Burn-In Care. */
final class AuroraOledBurnInCareHelper extends ContentObserver {
    static final String KEY_ENABLED = "aurora_oled_burnin_care_enabled";
    static final String KEY_MODE = "aurora_oled_burnin_care_mode";
    static final String KEY_REQUIRE_CHARGING = "aurora_oled_burnin_care_require_charging";
    static final String KEY_MIN_BATTERY = "aurora_oled_burnin_care_min_battery";
    static final String KEY_MAX_DAILY_MIN = "aurora_oled_burnin_care_max_daily_min";
    static final String KEY_MAX_BRIGHTNESS = "aurora_oled_burnin_care_max_brightness";
    static final String KEY_RESET_NONCE = "aurora_oled_burnin_care_reset_nonce";
    static final String KEY_STATUS_JSON = "aurora_oled_burnin_care_status";
    static final String KEY_PREVIEW_B64 = "aurora_oled_burnin_care_preview";

    static final int MODE_ADAPTIVE_INVERSE = 0;
    static final int MODE_TRANSIENT_REFRESH = 1;

    static final int MIN_BATTERY_FLOOR = 30;
    static final int MIN_BATTERY_CEIL = 95;
    static final int DEFAULT_MIN_BATTERY = 60;

    static final int MIN_DAILY_MINUTES = 5;
    static final int MAX_DAILY_MINUTES = 60;
    static final int DEFAULT_DAILY_MINUTES = 20;

    static final int MIN_BRIGHTNESS_PERCENT = 20;
    static final int MAX_BRIGHTNESS_PERCENT = 60;
    static final int DEFAULT_BRIGHTNESS_PERCENT = 40;

    static final int PREVIEW_W = 18;
    static final int PREVIEW_H = 40;
    static final int PREVIEW_BYTES = PREVIEW_W * PREVIEW_H * 3;

    static final class Status {
        final String state;
        final int todaySec;
        final long samples;
        final String lastStop;
        final double spread;
        final boolean sensorOk;

        Status(String state, int todaySec, long samples, String lastStop,
                double spread, boolean sensorOk) {
            this.state = state;
            this.todaySec = todaySec;
            this.samples = samples;
            this.lastStop = lastStop;
            this.spread = spread;
            this.sensorOk = sensorOk;
        }
    }

    private final ContentResolver mResolver;
    private final Runnable mCallback;

    AuroraOledBurnInCareHelper(@NonNull Context context, @NonNull Runnable callback) {
        super(new Handler(Looper.getMainLooper()));
        mResolver = context.getContentResolver();
        mCallback = callback;
    }

    void register() {
        for (String key : List.of(
                KEY_ENABLED,
                KEY_MODE,
                KEY_REQUIRE_CHARGING,
                KEY_MIN_BATTERY,
                KEY_MAX_DAILY_MIN,
                KEY_MAX_BRIGHTNESS,
                KEY_STATUS_JSON,
                KEY_PREVIEW_B64)) {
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

    static boolean isEnabled(@NonNull Context context) {
        return Settings.Secure.getInt(context.getContentResolver(), KEY_ENABLED, 0) == 1;
    }

    static boolean setEnabled(@NonNull Context context, boolean enabled) {
        return Settings.Secure.putInt(context.getContentResolver(), KEY_ENABLED, enabled ? 1 : 0);
    }

    static int getMode(@NonNull Context context) {
        final int raw = Settings.Secure.getInt(
                context.getContentResolver(), KEY_MODE, MODE_ADAPTIVE_INVERSE);
        return raw == MODE_TRANSIENT_REFRESH ? MODE_TRANSIENT_REFRESH : MODE_ADAPTIVE_INVERSE;
    }

    static boolean setMode(@NonNull Context context, int mode) {
        final int clamped = mode == MODE_TRANSIENT_REFRESH
                ? MODE_TRANSIENT_REFRESH : MODE_ADAPTIVE_INVERSE;
        return Settings.Secure.putInt(context.getContentResolver(), KEY_MODE, clamped);
    }

    static boolean isRequireCharging(@NonNull Context context) {
        return Settings.Secure.getInt(context.getContentResolver(), KEY_REQUIRE_CHARGING, 1) == 1;
    }

    static boolean setRequireCharging(@NonNull Context context, boolean requireCharging) {
        return Settings.Secure.putInt(
                context.getContentResolver(), KEY_REQUIRE_CHARGING, requireCharging ? 1 : 0);
    }

    static int getMinBattery(@NonNull Context context) {
        final int raw = Settings.Secure.getInt(
                context.getContentResolver(), KEY_MIN_BATTERY, DEFAULT_MIN_BATTERY);
        return clamp(raw, MIN_BATTERY_FLOOR, MIN_BATTERY_CEIL);
    }

    static boolean setMinBattery(@NonNull Context context, int value) {
        return Settings.Secure.putInt(
                context.getContentResolver(),
                KEY_MIN_BATTERY,
                clamp(value, MIN_BATTERY_FLOOR, MIN_BATTERY_CEIL));
    }

    static int getMaxDailyMinutes(@NonNull Context context) {
        final int raw = Settings.Secure.getInt(
                context.getContentResolver(), KEY_MAX_DAILY_MIN, DEFAULT_DAILY_MINUTES);
        return clamp(raw, MIN_DAILY_MINUTES, MAX_DAILY_MINUTES);
    }

    static boolean setMaxDailyMinutes(@NonNull Context context, int value) {
        return Settings.Secure.putInt(
                context.getContentResolver(),
                KEY_MAX_DAILY_MIN,
                clamp(value, MIN_DAILY_MINUTES, MAX_DAILY_MINUTES));
    }

    static int getMaxBrightnessPercent(@NonNull Context context) {
        final int raw = Settings.Secure.getInt(
                context.getContentResolver(), KEY_MAX_BRIGHTNESS, DEFAULT_BRIGHTNESS_PERCENT);
        return clamp(raw, MIN_BRIGHTNESS_PERCENT, MAX_BRIGHTNESS_PERCENT);
    }

    static boolean setMaxBrightnessPercent(@NonNull Context context, int value) {
        return Settings.Secure.putInt(
                context.getContentResolver(),
                KEY_MAX_BRIGHTNESS,
                clamp(value, MIN_BRIGHTNESS_PERCENT, MAX_BRIGHTNESS_PERCENT));
    }

    static void requestReset(@NonNull Context context) {
        Settings.Secure.putLong(
                context.getContentResolver(), KEY_RESET_NONCE, System.currentTimeMillis());
    }

    static boolean hasRequiredSensors(@NonNull Context context) {
        final SensorManager sm = context.getSystemService(SensorManager.class);
        if (sm == null) return false;
        return sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) != null
                && sm.getDefaultSensor(Sensor.TYPE_PROXIMITY) != null;
    }

    @NonNull
    static Status readStatus(@NonNull Context context) {
        final boolean sensorOk = hasRequiredSensors(context);
        final String raw = Settings.Secure.getString(
                context.getContentResolver(), KEY_STATUS_JSON);
        if (raw == null || raw.isEmpty()) {
            return new Status("IDLE", 0, 0L, "none", 0.0, sensorOk);
        }
        try {
            final JSONObject obj = new JSONObject(raw);
            return new Status(
                    obj.optString("state", "IDLE"),
                    Math.max(0, obj.optInt("todaySec", 0)),
                    Math.max(0L, obj.optLong("samples", 0L)),
                    obj.optString("lastStop", "none"),
                    Math.max(0.0, obj.optDouble("spread", 0.0)),
                    obj.optBoolean("sensorOk", sensorOk));
        } catch (Throwable ignored) {
            return new Status("IDLE", 0, 0L, "none", 0.0, sensorOk);
        }
    }

    @Nullable
    static byte[] readPreviewBytes(@NonNull Context context) {
        final String b64 = Settings.Secure.getString(
                context.getContentResolver(), KEY_PREVIEW_B64);
        if (b64 == null || b64.isEmpty()) return null;
        try {
            final byte[] decoded = Base64.decode(b64, Base64.DEFAULT);
            return decoded.length == PREVIEW_BYTES ? decoded : null;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
