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
import android.util.AttributeSet;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.preference.Preference;
import androidx.preference.PreferenceViewHolder;

import com.android.settings.R;

/** Custom preference showing the live cumulative OLED wear heatmap and runtime telemetry. */
public class AuroraOledHeatmapPreference extends Preference {
    private AuroraOledHeatmapView mHeatmapView;
    private TextView mTelemetryView;
    private TextView mSensorWarningView;

    public AuroraOledHeatmapPreference(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        setLayoutResource(R.layout.aurora_oled_heatmap_preview);
    }

    @Override
    public void onBindViewHolder(@NonNull PreferenceViewHolder holder) {
        super.onBindViewHolder(holder);
        mHeatmapView = (AuroraOledHeatmapView) holder.findViewById(R.id.oled_heatmap_canvas);
        mTelemetryView = (TextView) holder.findViewById(R.id.oled_heatmap_telemetry);
        mSensorWarningView = (TextView) holder.findViewById(R.id.oled_heatmap_sensor_warning);
        refresh();
    }

    public void refresh() {
        if (mHeatmapView == null || mTelemetryView == null) return;
        final Context ctx = getContext();
        final AuroraOledBurnInCareHelper.Status status =
                AuroraOledBurnInCareHelper.readStatus(ctx);
        final byte[] preview = AuroraOledBurnInCareHelper.readPreviewBytes(ctx);
        mHeatmapView.setPreviewBytes(status.samples > 0 ? preview : null);

        if (status.samples == 0 && status.todaySec == 0) {
            mTelemetryView.setText(R.string.aurora_oled_burnin_care_heatmap_empty);
        } else {
            final int mins = status.todaySec / 60;
            final int secs = status.todaySec % 60;
            final int spreadPct = (int) Math.round(status.spread * 100.0);
            mTelemetryView.setText(ctx.getString(
                    R.string.aurora_oled_burnin_care_telemetry_format,
                    status.state,
                    mins,
                    secs,
                    status.samples,
                    spreadPct,
                    status.lastStop));
        }

        if (mSensorWarningView != null) {
            mSensorWarningView.setVisibility(status.sensorOk ? View.GONE : View.VISIBLE);
        }
    }
}
