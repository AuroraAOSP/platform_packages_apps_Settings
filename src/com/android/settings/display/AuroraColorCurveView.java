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
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Locale;

/**
 * Interactive Fritsch-Carlson Monotone Cubic Spline curve editor for brightness-linked
 * R / G / B screen color calibration.
 */
public class AuroraColorCurveView extends View {

    public static final int CHANNEL_R = 0;
    public static final int CHANNEL_G = 1;
    public static final int CHANNEL_B = 2;
    public static final int CHANNEL_ALL = 3;

    public interface OnCurveChangedListener {
        void onCurveChanged(@NonNull AuroraDisplayOpticsHelper.BrightnessCurve curve,
                boolean finished);
    }

    private static final int COLOR_BG = 0xFF14171D;
    private static final int COLOR_GRID = 0x33FFFFFF;
    private static final int COLOR_LABEL = 0x99FFFFFF;
    private static final int COLOR_R = 0xFFFF5252;
    private static final int COLOR_G = 0xFF4CAF50;
    private static final int COLOR_B = 0xFF448AFF;
    private static final int COLOR_ALL = 0xFFE0E0E0;
    private static final int COLOR_BRIGHTNESS_LINE = 0x99FFD54F;

    private final Paint mBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mGridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mLabelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mCurvePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHandleFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mHandleStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mBrightnessLinePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mCurvePath = new Path();
    private final RectF mPlotRect = new RectF();
    private final RectF mCardRect = new RectF();

    private AuroraDisplayOpticsHelper.BrightnessCurve mCurve =
            AuroraDisplayOpticsHelper.BrightnessCurve.neutral();
    private int mActiveChannel = CHANNEL_G;
    private float mCurrentBrightness = 0.5f;
    private int mDraggedIndex = -1;
    private boolean mInteractive = true;
    private OnCurveChangedListener mListener;

    public AuroraColorCurveView(Context context) {
        this(context, null);
    }

    public AuroraColorCurveView(Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public AuroraColorCurveView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        final float dp = getResources().getDisplayMetrics().density;

        mBgPaint.setColor(COLOR_BG);
        mBgPaint.setStyle(Paint.Style.FILL);

        mGridPaint.setColor(COLOR_GRID);
        mGridPaint.setStyle(Paint.Style.STROKE);
        mGridPaint.setStrokeWidth(1f * dp);

        mLabelPaint.setColor(COLOR_LABEL);
        mLabelPaint.setTextSize(10f * dp);

        mCurvePaint.setStyle(Paint.Style.STROKE);
        mCurvePaint.setStrokeCap(Paint.Cap.ROUND);
        mCurvePaint.setStrokeJoin(Paint.Join.ROUND);

        mHandleFillPaint.setStyle(Paint.Style.FILL);

        mHandleStrokePaint.setColor(Color.WHITE);
        mHandleStrokePaint.setStyle(Paint.Style.STROKE);
        mHandleStrokePaint.setStrokeWidth(2f * dp);

        mBrightnessLinePaint.setColor(COLOR_BRIGHTNESS_LINE);
        mBrightnessLinePaint.setStyle(Paint.Style.STROKE);
        mBrightnessLinePaint.setStrokeWidth(1.5f * dp);
        mBrightnessLinePaint.setPathEffect(new DashPathEffect(new float[] {6f * dp, 4f * dp}, 0f));
    }

    public void setCurve(@NonNull AuroraDisplayOpticsHelper.BrightnessCurve curve) {
        mCurve = curve;
        invalidate();
    }

    public AuroraDisplayOpticsHelper.BrightnessCurve getCurve() {
        return mCurve;
    }

    public void setActiveChannel(int channel) {
        mActiveChannel = channel;
        invalidate();
    }

    public int getActiveChannel() {
        return mActiveChannel;
    }

    public void setCurrentBrightness(float brightness) {
        final float clamped = AuroraDisplayOpticsHelper.clamp(brightness, 0.0f, 1.0f);
        if (Math.abs(clamped - mCurrentBrightness) >= 0.005f) {
            mCurrentBrightness = clamped;
            invalidate();
        }
    }

    public void setInteractive(boolean interactive) {
        mInteractive = interactive;
        setAlpha(interactive ? 1.0f : 0.45f);
        invalidate();
    }

    public void setOnCurveChangedListener(@Nullable OnCurveChangedListener listener) {
        mListener = listener;
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        final float dp = getResources().getDisplayMetrics().density;
        final float w = getWidth();
        final float h = getHeight();
        if (w <= 0 || h <= 0) return;

        mCardRect.set(0f, 0f, w, h);
        canvas.drawRoundRect(mCardRect, 16f * dp, 16f * dp, mBgPaint);

        final float padLeft = 36f * dp;
        final float padRight = 16f * dp;
        final float padTop = 18f * dp;
        final float padBottom = 26f * dp;
        mPlotRect.set(padLeft, padTop, w - padRight, h - padBottom);
        if (mPlotRect.width() <= 0 || mPlotRect.height() <= 0) return;

        // Horizontal grid lines (50%, 62.5%, 75%, 87.5%, 100%)
        final float[] yTicks = new float[] {1.0f, 0.875f, 0.75f, 0.625f, 0.50f};
        for (float val : yTicks) {
            final float py = valueToY(val);
            canvas.drawLine(mPlotRect.left, py, mPlotRect.right, py, mGridPaint);
            final String label = String.format(Locale.US, "%d%%", Math.round(val * 100f));
            canvas.drawText(label, 6f * dp, py + 3.5f * dp, mLabelPaint);
        }

        // Vertical grid lines matching curve knots
        for (int i = 0; i < mCurve.x.length; i++) {
            final float px = brightnessToX(mCurve.x[i]);
            canvas.drawLine(px, mPlotRect.top, px, mPlotRect.bottom, mGridPaint);
            final String label = String.format(Locale.US, "%d%%", Math.round(mCurve.x[i] * 100f));
            final float tw = mLabelPaint.measureText(label);
            final float tx = Math.max(mPlotRect.left, Math.min(mPlotRect.right - tw, px - tw / 2f));
            canvas.drawText(label, tx, h - 8f * dp, mLabelPaint);
        }

        // Current brightness indicator line
        final float curX = brightnessToX(mCurrentBrightness);
        canvas.drawLine(curX, mPlotRect.top, curX, mPlotRect.bottom, mBrightnessLinePaint);

        // Draw inactive channels first, then active channel on top
        if (mActiveChannel != CHANNEL_R) drawSpline(canvas, mCurve.r, COLOR_R, false, dp);
        if (mActiveChannel != CHANNEL_G) drawSpline(canvas, mCurve.g, COLOR_G, false, dp);
        if (mActiveChannel != CHANNEL_B) drawSpline(canvas, mCurve.b, COLOR_B, false, dp);

        if (mActiveChannel == CHANNEL_R) {
            drawSpline(canvas, mCurve.r, COLOR_R, true, dp);
            drawHandles(canvas, mCurve.r, COLOR_R, dp);
        } else if (mActiveChannel == CHANNEL_G) {
            drawSpline(canvas, mCurve.g, COLOR_G, true, dp);
            drawHandles(canvas, mCurve.g, COLOR_G, dp);
        } else if (mActiveChannel == CHANNEL_B) {
            drawSpline(canvas, mCurve.b, COLOR_B, true, dp);
            drawHandles(canvas, mCurve.b, COLOR_B, dp);
        } else {
            // CHANNEL_ALL: highlight all three curves and draw combined handles on average
            drawSpline(canvas, mCurve.r, COLOR_R, true, dp);
            drawSpline(canvas, mCurve.g, COLOR_G, true, dp);
            drawSpline(canvas, mCurve.b, COLOR_B, true, dp);
            final float[] avg = new float[mCurve.x.length];
            for (int i = 0; i < avg.length; i++) {
                avg[i] = (mCurve.r[i] + mCurve.g[i] + mCurve.b[i]) / 3.0f;
            }
            drawHandles(canvas, avg, COLOR_ALL, dp);
        }
    }

    private void drawSpline(Canvas canvas, float[] ys, int color, boolean active, float dp) {
        mCurvePath.reset();
        final int steps = 64;
        for (int i = 0; i <= steps; i++) {
            final float b = i / (float) steps;
            final float v = AuroraDisplayOpticsHelper.clamp(
                    AuroraDisplayOpticsHelper.evaluateMonotoneCubicSpline(mCurve.x, ys, b),
                    AuroraDisplayOpticsHelper.MIN_GAIN,
                    AuroraDisplayOpticsHelper.MAX_GAIN);
            final float px = brightnessToX(b);
            final float py = valueToY(v);
            if (i == 0) mCurvePath.moveTo(px, py);
            else mCurvePath.lineTo(px, py);
        }
        mCurvePaint.setColor(active ? color : ((color & 0x00FFFFFF) | 0x66000000));
        mCurvePaint.setStrokeWidth((active ? 3.0f : 1.6f) * dp);
        canvas.drawPath(mCurvePath, mCurvePaint);
    }

    private void drawHandles(Canvas canvas, float[] ys, int color, float dp) {
        for (int i = 0; i < mCurve.x.length; i++) {
            final float px = brightnessToX(mCurve.x[i]);
            final float py = valueToY(ys[i]);
            final float radius = (i == mDraggedIndex ? 9f : 6.5f) * dp;
            mHandleFillPaint.setColor(color);
            canvas.drawCircle(px, py, radius, mHandleFillPaint);
            canvas.drawCircle(px, py, radius, mHandleStrokePaint);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!mInteractive) return false;
        final float dp = getResources().getDisplayMetrics().density;
        final float tx = event.getX();
        final float ty = event.getY();

        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                final int nearest = findNearestKnot(tx, ty, 32f * dp);
                if (nearest >= 0) {
                    mDraggedIndex = nearest;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    updateKnotFromY(mDraggedIndex, ty, false);
                    return true;
                }
                return false;
            }
            case MotionEvent.ACTION_MOVE: {
                if (mDraggedIndex >= 0) {
                    updateKnotFromY(mDraggedIndex, ty, false);
                    return true;
                }
                return false;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (mDraggedIndex >= 0) {
                    updateKnotFromY(mDraggedIndex, ty, true);
                    mDraggedIndex = -1;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    invalidate();
                    return true;
                }
                return false;
            }
        }
        return super.onTouchEvent(event);
    }

    private int findNearestKnot(float tx, float ty, float maxDistPx) {
        int best = -1;
        float bestDist = maxDistPx * maxDistPx;
        final float[] ys = getActiveYArray();
        for (int i = 0; i < mCurve.x.length; i++) {
            final float dx = tx - brightnessToX(mCurve.x[i]);
            final float dy = ty - valueToY(ys[i]);
            final float d2 = dx * dx + dy * dy;
            if (d2 <= bestDist) {
                bestDist = d2;
                best = i;
            }
        }
        return best;
    }

    private float[] getActiveYArray() {
        switch (mActiveChannel) {
            case CHANNEL_R: return mCurve.r;
            case CHANNEL_B: return mCurve.b;
            case CHANNEL_ALL: {
                final float[] avg = new float[mCurve.x.length];
                for (int i = 0; i < avg.length; i++) {
                    avg[i] = (mCurve.r[i] + mCurve.g[i] + mCurve.b[i]) / 3.0f;
                }
                return avg;
            }
            case CHANNEL_G:
            default:
                return mCurve.g;
        }
    }

    private void updateKnotFromY(int index, float py, boolean finished) {
        final float newVal = yToValue(py);
        if (mActiveChannel == CHANNEL_R) {
            mCurve.r[index] = newVal;
        } else if (mActiveChannel == CHANNEL_G) {
            mCurve.g[index] = newVal;
        } else if (mActiveChannel == CHANNEL_B) {
            mCurve.b[index] = newVal;
        } else {
            mCurve.r[index] = newVal;
            mCurve.g[index] = newVal;
            mCurve.b[index] = newVal;
        }
        invalidate();
        if (mListener != null) {
            mListener.onCurveChanged(mCurve, finished);
        }
    }

    private float brightnessToX(float brightness) {
        return mPlotRect.left + AuroraDisplayOpticsHelper.clamp(brightness, 0f, 1f)
                * mPlotRect.width();
    }

    private float valueToY(float gain) {
        final float norm = (AuroraDisplayOpticsHelper.clamp(
                gain, AuroraDisplayOpticsHelper.MIN_GAIN, AuroraDisplayOpticsHelper.MAX_GAIN)
                - AuroraDisplayOpticsHelper.MIN_GAIN)
                / (AuroraDisplayOpticsHelper.MAX_GAIN - AuroraDisplayOpticsHelper.MIN_GAIN);
        return mPlotRect.bottom - norm * mPlotRect.height();
    }

    private float yToValue(float py) {
        final float norm = AuroraDisplayOpticsHelper.clamp(
                (mPlotRect.bottom - py) / Math.max(1f, mPlotRect.height()), 0f, 1f);
        final float raw = AuroraDisplayOpticsHelper.MIN_GAIN
                + norm * (AuroraDisplayOpticsHelper.MAX_GAIN - AuroraDisplayOpticsHelper.MIN_GAIN);
        // Snap to 1% increments for crisp tactile editing
        return Math.round(raw * 100f) / 100f;
    }
}
