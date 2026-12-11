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
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Shared Settings.Secure helper, curve math, presets, and observer for Aurora Display Optics. */
final class AuroraDisplayOpticsHelper extends ContentObserver {

    // Pseudo-DC Dimming keys
    static final String KEY_DC_ENABLED = "aurora_display_dc_enabled";
    static final String KEY_DC_MODE = "aurora_display_dc_mode";
    static final String KEY_DC_THRESHOLD = "aurora_display_dc_threshold";
    static final String KEY_DC_MIN_SCALE = "aurora_display_dc_min_scale";
    static final String KEY_DC_GAMMA = "aurora_display_dc_gamma";
    static final String KEY_DC_R = "aurora_display_dc_r";
    static final String KEY_DC_G = "aurora_display_dc_g";
    static final String KEY_DC_B = "aurora_display_dc_b";
    static final String KEY_DC_CCT = "aurora_display_dc_cct";
    static final String KEY_DC_TINT = "aurora_display_dc_tint";
    static final String KEY_DC_SAT = "aurora_display_dc_sat";
    static final String KEY_DC_COLOR_BLEND = "aurora_display_dc_color_blend";

    // Temporary live compare bypass bitmask
    static final String KEY_COMPARE_BYPASS = "aurora_display_compare_bypass";
    static final int BYPASS_DC_COLOR = 1;
    static final int BYPASS_CALIB = 2;
    static final int BYPASS_DC_ALL = 4;

    // Ultra Dim keys
    static final String KEY_EXTRA_DIM_ENABLED = "aurora_display_extra_dim_enabled";
    static final String KEY_EXTRA_DIM_INTENSITY = "aurora_display_extra_dim_intensity";
    static final String KEY_EXTRA_DIM_MIN_FLOOR = "aurora_display_extra_dim_min_floor";
    static final String KEY_EXTRA_DIM_RESET_ON_BOOT = "aurora_display_extra_dim_reset_on_boot";

    // Color Calibration keys
    static final String KEY_CALIB_ENABLED = "aurora_display_calib_enabled";
    static final String KEY_CALIB_HZ_ENABLED = "aurora_display_calib_hz_enabled";
    static final String KEY_CALIB_BRIGHTNESS_ENABLED = "aurora_display_calib_brightness_enabled";
    static final String KEY_CALIB_HZ_PROFILES = "aurora_display_calib_hz_profiles";
    static final String KEY_CALIB_BRIGHTNESS_CURVE = "aurora_display_calib_brightness_curve";
    static final String KEY_CALIB_SAMPLES = "aurora_display_calib_samples";

    // Telemetry key published by system_server
    static final String KEY_OPTICS_STATUS = "aurora_display_optics_status";

    static final int DC_MODE_AUTO = 0;
    static final int DC_MODE_CTM = 1;
    static final int DC_MODE_HARDWARE = 2;

    static final int DEFAULT_DC_THRESHOLD = 75;
    static final int DEFAULT_DC_MIN_SCALE = 4;
    static final int DEFAULT_DC_GAMMA = 200;
    static final int DEFAULT_EXTRA_DIM_INTENSITY = 50;
    static final int DEFAULT_EXTRA_DIM_MIN_FLOOR = 3;

    static final float[] DEFAULT_CURVE_X = new float[] {0.0f, 0.15f, 0.35f, 0.65f, 1.0f};
    static final float[] DEFAULT_CURVE_Y = new float[] {1.0f, 1.0f, 1.0f, 1.0f, 1.0f};
    static final float MIN_GAIN = 0.50f;
    static final float MAX_GAIN = 1.00f;

    static final class Status {
        String backend = "off";
        boolean hwSupported = false;
        float requestedBacklight = 0.5f;
        float panelBacklight = 0.5f;
        float dcScale = 1.0f;
        float extraDimScale = 1.0f;
        float refreshRate = 60.0f;
    }

    static final class RefreshProfile {
        int hz;
        float r;
        float g;
        float b;
        float cctShift;
        float tintShift;
        float saturation;

        RefreshProfile(int hz, float r, float g, float b,
                float cctShift, float tintShift, float saturation) {
            this.hz = hz;
            this.r = clamp(r, MIN_GAIN, MAX_GAIN);
            this.g = clamp(g, MIN_GAIN, MAX_GAIN);
            this.b = clamp(b, MIN_GAIN, MAX_GAIN);
            this.cctShift = clamp(cctShift, -50.0f, 50.0f);
            this.tintShift = clamp(tintShift, -50.0f, 50.0f);
            this.saturation = clamp(saturation, 0.50f, 1.50f);
        }

        static RefreshProfile neutral(int hz) {
            return new RefreshProfile(hz, 1.0f, 1.0f, 1.0f, 0.0f, 0.0f, 1.0f);
        }
    }

    static final class BrightnessCurve {
        final float[] x;
        final float[] r;
        final float[] g;
        final float[] b;

        BrightnessCurve(float[] x, float[] r, float[] g, float[] b) {
            this.x = x;
            this.r = r;
            this.g = g;
            this.b = b;
        }

        static BrightnessCurve neutral() {
            return new BrightnessCurve(
                    Arrays.copyOf(DEFAULT_CURVE_X, DEFAULT_CURVE_X.length),
                    Arrays.copyOf(DEFAULT_CURVE_Y, DEFAULT_CURVE_Y.length),
                    Arrays.copyOf(DEFAULT_CURVE_Y, DEFAULT_CURVE_Y.length),
                    Arrays.copyOf(DEFAULT_CURVE_Y, DEFAULT_CURVE_Y.length));
        }

        static BrightnessCurve antiGreenOled() {
            return new BrightnessCurve(
                    Arrays.copyOf(DEFAULT_CURVE_X, DEFAULT_CURVE_X.length),
                    new float[] {1.00f, 1.00f, 1.00f, 1.00f, 1.00f},
                    new float[] {0.88f, 0.93f, 0.97f, 1.00f, 1.00f},
                    new float[] {0.98f, 0.99f, 1.00f, 1.00f, 1.00f});
        }

        static BrightnessCurve warmNight() {
            return new BrightnessCurve(
                    Arrays.copyOf(DEFAULT_CURVE_X, DEFAULT_CURVE_X.length),
                    new float[] {1.00f, 1.00f, 1.00f, 1.00f, 1.00f},
                    new float[] {0.93f, 0.95f, 0.97f, 0.99f, 1.00f},
                    new float[] {0.80f, 0.85f, 0.90f, 0.95f, 0.98f});
        }
    }

    private final Context mContext;
    private final Runnable mCallback;
    private final String[] mWatchedKeys;
    private boolean mRegistered;

    AuroraDisplayOpticsHelper(
            @NonNull Context context,
            @NonNull Runnable callback,
            @NonNull String... watchedKeys) {
        super(new Handler(Looper.getMainLooper()));
        mContext = context.getApplicationContext();
        mCallback = callback;
        mWatchedKeys = watchedKeys;
    }

    void register() {
        if (mRegistered) return;
        final ContentResolver cr = mContext.getContentResolver();
        for (String key : mWatchedKeys) {
            cr.registerContentObserver(Settings.Secure.getUriFor(key), false, this);
        }
        mRegistered = true;
    }

    void unregister() {
        if (!mRegistered) return;
        mContext.getContentResolver().unregisterContentObserver(this);
        mRegistered = false;
    }

    @Override
    public void onChange(boolean selfChange, @Nullable Uri uri) {
        mCallback.run();
    }

    // --- Pseudo-DC ---
    static boolean isDcEnabled(@NonNull Context ctx) {
        return Settings.Secure.getInt(ctx.getContentResolver(), KEY_DC_ENABLED, 0) != 0;
    }

    static boolean setDcEnabled(@NonNull Context ctx, boolean enabled) {
        return Settings.Secure.putInt(ctx.getContentResolver(), KEY_DC_ENABLED, enabled ? 1 : 0);
    }

    static int getDcMode(@NonNull Context ctx) {
        return Settings.Secure.getInt(ctx.getContentResolver(), KEY_DC_MODE, DC_MODE_AUTO);
    }

    static boolean setDcMode(@NonNull Context ctx, int mode) {
        return Settings.Secure.putInt(ctx.getContentResolver(), KEY_DC_MODE, mode);
    }

    static int getDcThreshold(@NonNull Context ctx) {
        return Math.max(20, Math.min(100,
                Settings.Secure.getInt(ctx.getContentResolver(), KEY_DC_THRESHOLD,
                        DEFAULT_DC_THRESHOLD)));
    }

    static boolean setDcThreshold(@NonNull Context ctx, int pct) {
        return Settings.Secure.putInt(ctx.getContentResolver(), KEY_DC_THRESHOLD,
                Math.max(20, Math.min(100, pct)));
    }

    static int getDcMinScale(@NonNull Context ctx) {
        return Math.max(2, Math.min(25,
                Settings.Secure.getInt(ctx.getContentResolver(), KEY_DC_MIN_SCALE,
                        DEFAULT_DC_MIN_SCALE)));
    }

    static boolean setDcMinScale(@NonNull Context ctx, int pct) {
        return Settings.Secure.putInt(ctx.getContentResolver(), KEY_DC_MIN_SCALE,
                Math.max(2, Math.min(25, pct)));
    }

    static int getDcGamma(@NonNull Context ctx) {
        return Math.max(100, Math.min(280,
                Settings.Secure.getInt(ctx.getContentResolver(), KEY_DC_GAMMA, DEFAULT_DC_GAMMA)));
    }

    static boolean setDcGamma(@NonNull Context ctx, int gammaX100) {
        return Settings.Secure.putInt(ctx.getContentResolver(), KEY_DC_GAMMA,
                Math.max(100, Math.min(280, gammaX100)));
    }

    static int getDcR(@NonNull Context ctx) {
        return Math.max(50, Math.min(100, Settings.Secure.getInt(ctx.getContentResolver(), KEY_DC_R, 100)));
    }

    static void setDcR(@NonNull Context ctx, int pct) {
        Settings.Secure.putInt(ctx.getContentResolver(), KEY_DC_R, Math.max(50, Math.min(100, pct)));
    }

    static int getDcG(@NonNull Context ctx) {
        return Math.max(50, Math.min(100, Settings.Secure.getInt(ctx.getContentResolver(), KEY_DC_G, 100)));
    }

    static void setDcG(@NonNull Context ctx, int pct) {
        Settings.Secure.putInt(ctx.getContentResolver(), KEY_DC_G, Math.max(50, Math.min(100, pct)));
    }

    static int getDcB(@NonNull Context ctx) {
        return Math.max(50, Math.min(100, Settings.Secure.getInt(ctx.getContentResolver(), KEY_DC_B, 100)));
    }

    static void setDcB(@NonNull Context ctx, int pct) {
        Settings.Secure.putInt(ctx.getContentResolver(), KEY_DC_B, Math.max(50, Math.min(100, pct)));
    }

    static int getDcCct(@NonNull Context ctx) {
        return Math.max(-50, Math.min(50, Settings.Secure.getInt(ctx.getContentResolver(), KEY_DC_CCT, 0)));
    }

    static void setDcCct(@NonNull Context ctx, int val) {
        Settings.Secure.putInt(ctx.getContentResolver(), KEY_DC_CCT, Math.max(-50, Math.min(50, val)));
    }

    static int getDcTint(@NonNull Context ctx) {
        return Math.max(-50, Math.min(50, Settings.Secure.getInt(ctx.getContentResolver(), KEY_DC_TINT, 0)));
    }

    static void setDcTint(@NonNull Context ctx, int val) {
        Settings.Secure.putInt(ctx.getContentResolver(), KEY_DC_TINT, Math.max(-50, Math.min(50, val)));
    }

    static int getDcSat(@NonNull Context ctx) {
        return Math.max(50, Math.min(150, Settings.Secure.getInt(ctx.getContentResolver(), KEY_DC_SAT, 100)));
    }

    static void setDcSat(@NonNull Context ctx, int pct) {
        Settings.Secure.putInt(ctx.getContentResolver(), KEY_DC_SAT, Math.max(50, Math.min(150, pct)));
    }

    static boolean isDcColorBlend(@NonNull Context ctx) {
        return Settings.Secure.getInt(ctx.getContentResolver(), KEY_DC_COLOR_BLEND, 1) != 0;
    }

    static void setDcColorBlend(@NonNull Context ctx, boolean blend) {
        Settings.Secure.putInt(ctx.getContentResolver(), KEY_DC_COLOR_BLEND, blend ? 1 : 0);
    }

    static void setCompareBypass(@NonNull Context ctx, int mask) {
        Settings.Secure.putInt(ctx.getContentResolver(), KEY_COMPARE_BYPASS, mask);
    }

    static final class BrightnessSample {
        float brightness;
        float r;
        float g;
        float b;

        BrightnessSample(float brightness, float r, float g, float b) {
            this.brightness = clamp(brightness, 0.0f, 1.0f);
            this.r = clamp(r, MIN_GAIN, MAX_GAIN);
            this.g = clamp(g, MIN_GAIN, MAX_GAIN);
            this.b = clamp(b, MIN_GAIN, MAX_GAIN);
        }
    }

    static List<BrightnessSample> readBrightnessSamples(@NonNull Context ctx) {
        final List<BrightnessSample> out = new ArrayList<>();
        final String raw = Settings.Secure.getString(ctx.getContentResolver(), KEY_CALIB_SAMPLES);
        if (raw == null || raw.trim().isEmpty()) return out;
        for (String entry : raw.trim().split(";")) {
            final String[] p = entry.trim().split(",");
            if (p.length != 4) continue;
            try {
                out.add(new BrightnessSample(
                        Float.parseFloat(p[0]),
                        Float.parseFloat(p[1]),
                        Float.parseFloat(p[2]),
                        Float.parseFloat(p[3])));
            } catch (NumberFormatException ignored) {
            }
        }
        Collections.sort(out, Comparator.comparingDouble(s -> s.brightness));
        return out;
    }

    static void saveBrightnessSamples(
            @NonNull Context ctx, @NonNull List<BrightnessSample> samples) {
        final List<BrightnessSample> sorted = new ArrayList<>(samples);
        Collections.sort(sorted, Comparator.comparingDouble(s -> s.brightness));
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sorted.size(); i++) {
            final BrightnessSample s = sorted.get(i);
            if (i > 0) sb.append(';');
            sb.append(String.format(Locale.US, "%.3f,%.3f,%.3f,%.3f",
                    s.brightness, s.r, s.g, s.b));
        }
        Settings.Secure.putString(ctx.getContentResolver(), KEY_CALIB_SAMPLES, sb.toString());
    }

    private static float toLogPerceptual(float brightness) {
        final float b = clamp(brightness, 0.0f, 1.0f);
        return (float) (Math.log1p(9.0 * b) / Math.log(10.0));
    }

    /** Fits a continuous 5-knot BrightnessCurve in Weber-Fechner log-luminance space. */
    static BrightnessCurve fitScientificBrightnessCurve(List<BrightnessSample> samples) {
        if (samples == null || samples.isEmpty()) return BrightnessCurve.neutral();
        final List<BrightnessSample> sorted = new ArrayList<>(samples);
        Collections.sort(sorted, Comparator.comparingDouble(s -> s.brightness));

        final List<BrightnessSample> merged = new ArrayList<>();
        for (BrightnessSample s : sorted) {
            if (!merged.isEmpty()) {
                final BrightnessSample prev = merged.get(merged.size() - 1);
                if (Math.abs(s.brightness - prev.brightness) < 0.02f) {
                    merged.set(merged.size() - 1, new BrightnessSample(
                            (prev.brightness + s.brightness) * 0.5f,
                            (prev.r + s.r) * 0.5f,
                            (prev.g + s.g) * 0.5f,
                            (prev.b + s.b) * 0.5f));
                    continue;
                }
            }
            merged.add(s);
        }
        if (merged.get(merged.size() - 1).brightness < 0.85f) {
            merged.add(new BrightnessSample(1.0f, 1.0f, 1.0f, 1.0f));
        }

        final int m = merged.size();
        final float[] ux = new float[m];
        final float[] sr = new float[m];
        final float[] sg = new float[m];
        final float[] sb = new float[m];
        for (int i = 0; i < m; i++) {
            final BrightnessSample s = merged.get(i);
            ux[i] = toLogPerceptual(s.brightness);
            sr[i] = s.r;
            sg[i] = s.g;
            sb[i] = s.b;
        }

        final float[] outX = Arrays.copyOf(DEFAULT_CURVE_X, DEFAULT_CURVE_X.length);
        final float[] outR = new float[outX.length];
        final float[] outG = new float[outX.length];
        final float[] outB = new float[outX.length];
        for (int i = 0; i < outX.length; i++) {
            final float u = toLogPerceptual(outX[i]);
            float r = clamp(evaluateMonotoneCubicSpline(ux, sr, u), MIN_GAIN, MAX_GAIN);
            float g = clamp(evaluateMonotoneCubicSpline(ux, sg, u), MIN_GAIN, MAX_GAIN);
            float b = clamp(evaluateMonotoneCubicSpline(ux, sb, u), MIN_GAIN, MAX_GAIN);
            final float peak = Math.max(r, Math.max(g, b));
            if (peak > 0.01f && peak < 1.0f) {
                final float boost = Math.min(1.0f / peak, 1.15f);
                r = clamp(r * boost, MIN_GAIN, MAX_GAIN);
                g = clamp(g * boost, MIN_GAIN, MAX_GAIN);
                b = clamp(b * boost, MIN_GAIN, MAX_GAIN);
            }
            outR[i] = r;
            outG[i] = g;
            outB[i] = b;
        }
        return new BrightnessCurve(outX, outR, outG, outB);
    }

    @Nullable
    static Display.Mode findModeForRefreshRate(@NonNull Context ctx, int targetHz) {
        final DisplayManager dm = ctx.getSystemService(DisplayManager.class);
        if (dm == null) return null;
        final Display display = dm.getDisplay(Display.DEFAULT_DISPLAY);
        if (display == null) return null;
        final Display.Mode current = display.getMode();
        Display.Mode best = null;
        float bestDiff = Float.MAX_VALUE;
        for (Display.Mode m : display.getSupportedModes()) {
            if (current != null && (m.getPhysicalWidth() != current.getPhysicalWidth()
                    || m.getPhysicalHeight() != current.getPhysicalHeight())) {
                continue;
            }
            final float diff = Math.abs(m.getRefreshRate() - targetHz);
            if (diff < bestDiff) {
                bestDiff = diff;
                best = m;
            }
        }
        return best;
    }

    // --- Ultra Dim ---
    static boolean isExtraDimEnabled(@NonNull Context ctx) {
        return Settings.Secure.getInt(ctx.getContentResolver(), KEY_EXTRA_DIM_ENABLED, 0) != 0;
    }

    static boolean setExtraDimEnabled(@NonNull Context ctx, boolean enabled) {
        return Settings.Secure.putInt(
                ctx.getContentResolver(), KEY_EXTRA_DIM_ENABLED, enabled ? 1 : 0);
    }

    static int getExtraDimIntensity(@NonNull Context ctx) {
        return Math.max(0, Math.min(95,
                Settings.Secure.getInt(ctx.getContentResolver(), KEY_EXTRA_DIM_INTENSITY,
                        DEFAULT_EXTRA_DIM_INTENSITY)));
    }

    static boolean setExtraDimIntensity(@NonNull Context ctx, int pct) {
        return Settings.Secure.putInt(ctx.getContentResolver(), KEY_EXTRA_DIM_INTENSITY,
                Math.max(0, Math.min(95, pct)));
    }

    static int getExtraDimMinFloor(@NonNull Context ctx) {
        return Math.max(2, Math.min(20,
                Settings.Secure.getInt(ctx.getContentResolver(), KEY_EXTRA_DIM_MIN_FLOOR,
                        DEFAULT_EXTRA_DIM_MIN_FLOOR)));
    }

    static boolean setExtraDimMinFloor(@NonNull Context ctx, int pct) {
        return Settings.Secure.putInt(ctx.getContentResolver(), KEY_EXTRA_DIM_MIN_FLOOR,
                Math.max(2, Math.min(20, pct)));
    }

    static boolean isExtraDimResetOnBoot(@NonNull Context ctx) {
        return Settings.Secure.getInt(ctx.getContentResolver(), KEY_EXTRA_DIM_RESET_ON_BOOT, 1)
                != 0;
    }

    static boolean setExtraDimResetOnBoot(@NonNull Context ctx, boolean reset) {
        return Settings.Secure.putInt(
                ctx.getContentResolver(), KEY_EXTRA_DIM_RESET_ON_BOOT, reset ? 1 : 0);
    }

    // --- Color Calibration ---
    static boolean isCalibEnabled(@NonNull Context ctx) {
        return Settings.Secure.getInt(ctx.getContentResolver(), KEY_CALIB_ENABLED, 0) != 0;
    }

    static boolean setCalibEnabled(@NonNull Context ctx, boolean enabled) {
        return Settings.Secure.putInt(ctx.getContentResolver(), KEY_CALIB_ENABLED, enabled ? 1 : 0);
    }

    static boolean isCalibHzEnabled(@NonNull Context ctx) {
        return Settings.Secure.getInt(ctx.getContentResolver(), KEY_CALIB_HZ_ENABLED, 1) != 0;
    }

    static boolean setCalibHzEnabled(@NonNull Context ctx, boolean enabled) {
        return Settings.Secure.putInt(
                ctx.getContentResolver(), KEY_CALIB_HZ_ENABLED, enabled ? 1 : 0);
    }

    static boolean isCalibBrightnessEnabled(@NonNull Context ctx) {
        return Settings.Secure.getInt(ctx.getContentResolver(), KEY_CALIB_BRIGHTNESS_ENABLED, 1)
                != 0;
    }

    static boolean setCalibBrightnessEnabled(@NonNull Context ctx, boolean enabled) {
        return Settings.Secure.putInt(
                ctx.getContentResolver(), KEY_CALIB_BRIGHTNESS_ENABLED, enabled ? 1 : 0);
    }

    static BrightnessCurve readBrightnessCurve(@NonNull Context ctx) {
        final String raw = Settings.Secure.getString(
                ctx.getContentResolver(), KEY_CALIB_BRIGHTNESS_CURVE);
        return parseBrightnessCurve(raw);
    }

    static void saveBrightnessCurve(@NonNull Context ctx, @NonNull BrightnessCurve curve) {
        Settings.Secure.putString(ctx.getContentResolver(), KEY_CALIB_BRIGHTNESS_CURVE,
                serializeBrightnessCurve(curve));
    }

    static List<RefreshProfile> readRefreshProfiles(@NonNull Context ctx) {
        final String raw = Settings.Secure.getString(
                ctx.getContentResolver(), KEY_CALIB_HZ_PROFILES);
        return parseRefreshProfiles(raw);
    }

    static void saveRefreshProfiles(
            @NonNull Context ctx, @NonNull List<RefreshProfile> profiles) {
        Settings.Secure.putString(ctx.getContentResolver(), KEY_CALIB_HZ_PROFILES,
                serializeRefreshProfiles(profiles));
    }

    static List<Integer> getSupportedRefreshRates(@NonNull Context ctx) {
        final Set<Integer> rates = new LinkedHashSet<>();
        final DisplayManager dm = ctx.getSystemService(DisplayManager.class);
        if (dm != null) {
            final Display display = dm.getDisplay(Display.DEFAULT_DISPLAY);
            if (display != null) {
                for (Display.Mode mode : display.getSupportedModes()) {
                    final int hz = Math.round(mode.getRefreshRate());
                    if (hz >= 24 && hz <= 480) {
                        rates.add(hz);
                    }
                }
                final int cur = Math.round(display.getRefreshRate());
                if (cur >= 24 && cur <= 480) {
                    rates.add(cur);
                }
            }
        }
        if (rates.isEmpty()) {
            rates.add(60);
        }
        final List<Integer> sorted = new ArrayList<>(rates);
        Collections.sort(sorted);
        return sorted;
    }

    static int getCurrentRefreshRate(@NonNull Context ctx) {
        final DisplayManager dm = ctx.getSystemService(DisplayManager.class);
        if (dm != null) {
            final Display display = dm.getDisplay(Display.DEFAULT_DISPLAY);
            if (display != null && display.getRefreshRate() > 0f) {
                return Math.round(display.getRefreshRate());
            }
        }
        return 60;
    }

    static Status readStatus(@NonNull Context ctx) {
        final Status st = new Status();
        final String raw = Settings.Secure.getString(ctx.getContentResolver(), KEY_OPTICS_STATUS);
        if (raw == null || raw.isEmpty()) {
            st.refreshRate = getCurrentRefreshRate(ctx);
            return st;
        }
        for (String pair : raw.split(";")) {
            final int eq = pair.indexOf('=');
            if (eq <= 0 || eq >= pair.length() - 1) continue;
            final String k = pair.substring(0, eq).trim();
            final String v = pair.substring(eq + 1).trim();
            try {
                switch (k) {
                    case "backend": st.backend = v; break;
                    case "hw": st.hwSupported = "1".equals(v); break;
                    case "req": st.requestedBacklight = Float.parseFloat(v); break;
                    case "panel": st.panelBacklight = Float.parseFloat(v); break;
                    case "dcScale": st.dcScale = Float.parseFloat(v); break;
                    case "edScale": st.extraDimScale = Float.parseFloat(v); break;
                    case "hz": st.refreshRate = Float.parseFloat(v); break;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return st;
    }

    /** Fritsch-Carlson Monotone Cubic Hermite Spline (mirrors AuroraDisplayOpticsMath). */
    static float evaluateMonotoneCubicSpline(float[] xs, float[] ys, float x) {
        if (xs == null || ys == null || xs.length == 0 || xs.length != ys.length) return 1.0f;
        final int n = xs.length;
        if (n == 1 || x <= xs[0]) return ys[0];
        if (x >= xs[n - 1]) return ys[n - 1];
        if (n == 2) {
            final float denom = xs[1] - xs[0];
            return denom <= 1e-6f ? ys[0] : ys[0] + ((x - xs[0]) / denom) * (ys[1] - ys[0]);
        }
        final float[] h = new float[n - 1];
        final float[] d = new float[n - 1];
        for (int i = 0; i < n - 1; i++) {
            h[i] = xs[i + 1] - xs[i];
            d[i] = (h[i] > 1e-6f) ? ((ys[i + 1] - ys[i]) / h[i]) : 0.0f;
        }
        final float[] m = new float[n];
        m[0] = ((2.0f * h[0] + h[1]) * d[0] - h[0] * d[1]) / Math.max(1e-6f, h[0] + h[1]);
        if (Math.signum(m[0]) != Math.signum(d[0])) m[0] = 0.0f;
        else if (Math.signum(d[0]) != Math.signum(d[1]) && Math.abs(m[0]) > 3.0f * Math.abs(d[0])) {
            m[0] = 3.0f * d[0];
        }
        m[n - 1] = ((2.0f * h[n - 2] + h[n - 3]) * d[n - 2] - h[n - 2] * d[n - 3])
                / Math.max(1e-6f, h[n - 2] + h[n - 3]);
        if (Math.signum(m[n - 1]) != Math.signum(d[n - 2])) m[n - 1] = 0.0f;
        else if (Math.signum(d[n - 2]) != Math.signum(d[n - 3])
                && Math.abs(m[n - 1]) > 3.0f * Math.abs(d[n - 2])) {
            m[n - 1] = 3.0f * d[n - 2];
        }
        for (int i = 1; i < n - 1; i++) {
            if (d[i - 1] == 0.0f || d[i] == 0.0f || Math.signum(d[i - 1]) != Math.signum(d[i])) {
                m[i] = 0.0f;
            } else {
                final float w1 = 2.0f * h[i] + h[i - 1];
                final float w2 = h[i] + 2.0f * h[i - 1];
                m[i] = (w1 + w2) / (w1 / d[i - 1] + w2 / d[i]);
            }
        }
        int k = 0;
        for (int i = 0; i < n - 1; i++) {
            if (x >= xs[i] && x <= xs[i + 1]) {
                k = i;
                break;
            }
        }
        final float hk = h[k];
        if (hk <= 1e-6f) return ys[k];
        final float t = (x - xs[k]) / hk;
        final float t2 = t * t;
        final float t3 = t2 * t;
        return (2f * t3 - 3f * t2 + 1f) * ys[k]
                + (t3 - 2f * t2 + t) * hk * m[k]
                + (-2f * t3 + 3f * t2) * ys[k + 1]
                + (t3 - t2) * hk * m[k + 1];
    }

    static String serializeBrightnessCurve(BrightnessCurve curve) {
        return joinFloats(curve.x) + "|" + joinFloats(curve.r)
                + "|" + joinFloats(curve.g) + "|" + joinFloats(curve.b);
    }

    static BrightnessCurve parseBrightnessCurve(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) return BrightnessCurve.neutral();
        final String[] parts = raw.trim().split("\\|");
        if (parts.length != 4) return BrightnessCurve.neutral();
        final float[] x = parseFloatList(parts[0], 0.0f, 1.0f);
        final float[] r = parseFloatList(parts[1], MIN_GAIN, MAX_GAIN);
        final float[] g = parseFloatList(parts[2], MIN_GAIN, MAX_GAIN);
        final float[] b = parseFloatList(parts[3], MIN_GAIN, MAX_GAIN);
        if (x == null || r == null || g == null || b == null
                || x.length < 2 || x.length > 9
                || r.length != x.length || g.length != x.length || b.length != x.length) {
            return BrightnessCurve.neutral();
        }
        return new BrightnessCurve(x, r, g, b);
    }

    static String serializeRefreshProfiles(List<RefreshProfile> profiles) {
        final List<RefreshProfile> sorted = new ArrayList<>(profiles);
        Collections.sort(sorted, Comparator.comparingInt(p -> p.hz));
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sorted.size(); i++) {
            final RefreshProfile p = sorted.get(i);
            if (i > 0) sb.append(';');
            sb.append(String.format(Locale.US, "%d:%.3f,%.3f,%.3f,%.1f,%.1f,%.3f",
                    p.hz, p.r, p.g, p.b, p.cctShift, p.tintShift, p.saturation));
        }
        return sb.toString();
    }

    static List<RefreshProfile> parseRefreshProfiles(@Nullable String raw) {
        final List<RefreshProfile> out = new ArrayList<>();
        if (raw == null || raw.trim().isEmpty()) return out;
        for (String entry : raw.trim().split(";")) {
            final String trimmed = entry.trim();
            final int colon = trimmed.indexOf(':');
            if (colon <= 0 || colon >= trimmed.length() - 1) continue;
            try {
                final int hz = Integer.parseInt(trimmed.substring(0, colon).trim());
                final String[] vals = trimmed.substring(colon + 1).split(",");
                if (vals.length != 6 || hz < 1 || hz > 480) continue;
                out.add(new RefreshProfile(hz,
                        Float.parseFloat(vals[0].trim()),
                        Float.parseFloat(vals[1].trim()),
                        Float.parseFloat(vals[2].trim()),
                        Float.parseFloat(vals[3].trim()),
                        Float.parseFloat(vals[4].trim()),
                        Float.parseFloat(vals[5].trim())));
            } catch (NumberFormatException ignored) {
            }
        }
        Collections.sort(out, Comparator.comparingInt(p -> p.hz));
        return out;
    }

    static float clamp(float value, float min, float max) {
        if (Float.isNaN(value)) return min;
        return Math.max(min, Math.min(max, value));
    }

    private static String joinFloats(float[] arr) {
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < arr.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(String.format(Locale.US, "%.3f", arr[i]));
        }
        return sb.toString();
    }

    private static float[] parseFloatList(String csv, float min, float max) {
        final String[] tokens = csv.split(",");
        final float[] out = new float[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            try {
                final float v = Float.parseFloat(tokens[i].trim());
                if (Float.isNaN(v) || Float.isInfinite(v)) return null;
                out[i] = clamp(v, min, max);
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return out;
    }
}
