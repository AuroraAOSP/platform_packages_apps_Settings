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
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

/** Renders the abstract 18x40x3 cumulative OLED wear heatmap inside a rounded phone silhouette. */
public class AuroraOledHeatmapView extends View {
    private final Paint mBitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBorderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF mBounds = new RectF();
    private final Path mClipPath = new Path();

    private Bitmap mHeatmapBitmap;

    public AuroraOledHeatmapView(Context context) {
        this(context, null);
    }

    public AuroraOledHeatmapView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public AuroraOledHeatmapView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        mBgPaint.setColor(Color.rgb(24, 28, 36));
        mBorderPaint.setStyle(Paint.Style.STROKE);
        mBorderPaint.setStrokeWidth(3f);
        mBorderPaint.setColor(Color.argb(90, 180, 195, 220));
    }

    public void setPreviewBytes(@Nullable byte[] rgbGrid) {
        if (mHeatmapBitmap != null) {
            mHeatmapBitmap.recycle();
            mHeatmapBitmap = null;
        }
        if (rgbGrid != null && rgbGrid.length == AuroraOledBurnInCareHelper.PREVIEW_BYTES) {
            final int w = AuroraOledBurnInCareHelper.PREVIEW_W;
            final int h = AuroraOledBurnInCareHelper.PREVIEW_H;
            final int[] pixels = new int[w * h];
            boolean hasNonZero = false;
            for (int i = 0; i < w * h; i++) {
                final int r = rgbGrid[i * 3] & 0xFF;
                final int g = rgbGrid[i * 3 + 1] & 0xFF;
                final int b = rgbGrid[i * 3 + 2] & 0xFF;
                final int intensity = Math.max(r, Math.max(g, b));
                if (intensity > 0) hasNonZero = true;
                pixels[i] = mapThermalColor(intensity / 255f);
            }
            if (hasNonZero) {
                mHeatmapBitmap = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888);
            }
        }
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (mHeatmapBitmap != null) {
            mHeatmapBitmap.recycle();
            mHeatmapBitmap = null;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        final float pad = 2f;
        mBounds.set(pad, pad, getWidth() - pad, getHeight() - pad);
        final float radius = Math.min(mBounds.width(), mBounds.height()) * 0.14f;

        mClipPath.reset();
        mClipPath.addRoundRect(mBounds, radius, radius, Path.Direction.CW);

        final int save = canvas.save();
        canvas.clipPath(mClipPath);
        canvas.drawRect(mBounds, mBgPaint);
        if (mHeatmapBitmap != null && !mHeatmapBitmap.isRecycled()) {
            canvas.drawBitmap(mHeatmapBitmap, null, mBounds, mBitmapPaint);
        }
        canvas.restoreToCount(save);
        canvas.drawRoundRect(mBounds, radius, radius, mBorderPaint);
    }

    private static int mapThermalColor(float t) {
        final float v = Math.max(0f, Math.min(1f, t));
        final int r;
        final int g;
        final int b;
        if (v < 0.33f) {
            final float f = v / 0.33f;
            r = lerp(22, 32, f);
            g = lerp(34, 130, f);
            b = lerp(68, 195, f);
        } else if (v < 0.66f) {
            final float f = (v - 0.33f) / 0.33f;
            r = lerp(32, 235, f);
            g = lerp(130, 190, f);
            b = lerp(195, 48, f);
        } else {
            final float f = (v - 0.66f) / 0.34f;
            r = lerp(235, 245, f);
            g = lerp(190, 62, f);
            b = lerp(48, 42, f);
        }
        return Color.rgb(r, g, b);
    }

    private static int lerp(int a, int b, float f) {
        return Math.round(a + (b - a) * f);
    }
}
