/*
 * Copyright (C) 2026 The AuroraAOSP Project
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

package com.android.settings.spa.about

import android.animation.ValueAnimator
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

private const val VIEWPORT_W = 1080f
private const val VIEWPORT_H = 240f
private const val BRAND_TEXT = "AuroraAOSP"

private val AURORA_EMERALD = 0xFF47FF8C.toInt()
private val AURORA_CYAN = 0xFF3DFFBD.toInt()
private val AURORA_SKY = 0xFF6BE5FF.toInt()
private val AURORA_VIOLET = 0xFF8C4DF2.toInt()

private const val SWEEP_MS = 5200L
private const val SPARKLE_MS = 3200L
private val SPARKLES = arrayOf(
    floatArrayOf(138f, 64f, 10f, 0.00f, 0.20f, 0.40f),
    floatArrayOf(942f, 58f, 11f, 0.28f, 0.48f, 0.68f),
    floatArrayOf(828f, 186f, 8f, 0.55f, 0.72f, 0.90f),
)

/**
 * AuroraAOSP animated aurora-glow wordmark for the About Phone header card.
 */
@Composable
fun AboutPhoneAuroraLogo(
    modifier: Modifier = Modifier,
    contentDescription: String? = BRAND_TEXT,
) {
    val renderer = remember { AboutAuroraWordmarkRenderer() }
    val ink = MaterialTheme.colorScheme.onSurface.toArgb() or 0xFF000000.toInt()

    val animate = remember { ValueAnimator.areAnimatorsEnabled() }
    var time by remember { mutableLongStateOf(0L) }
    if (animate) {
        LaunchedEffect(Unit) {
            val start = withFrameMillis { it }
            while (true) {
                withFrameMillis { time = it - start }
            }
        }
    }

    Canvas(
        modifier = modifier
            .aspectRatio(VIEWPORT_W / VIEWPORT_H)
            .semantics { contentDescription?.let { this.contentDescription = it } },
    ) {
        val t = time
        drawIntoCanvas { canvas ->
            renderer.draw(canvas.nativeCanvas, size.width, size.height, t, ink)
        }
    }
}

private class AboutAuroraWordmarkRenderer {
    private val textPath = Path()
    private val arcPath = Path()
    private val sparklePath = Path()
    private val gradMatrix = Matrix()

    private val sweepShader = LinearGradient(
        90f, 30f, 990f, 210f,
        intArrayOf(AURORA_EMERALD, AURORA_CYAN, AURORA_SKY, AURORA_VIOLET, AURORA_EMERALD),
        floatArrayOf(0f, 0.24f, 0.52f, 0.78f, 1f),
        Shader.TileMode.REPEAT,
    )

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 11f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        shader = sweepShader
        alpha = 135
        maskFilter = BlurMaskFilter(10f, BlurMaskFilter.Blur.NORMAL)
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = sweepShader
        alpha = 242
    }

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        shader = sweepShader
        alpha = 255
    }

    private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 4f
        strokeCap = Paint.Cap.ROUND
        shader = sweepShader
        alpha = 145
        maskFilter = BlurMaskFilter(5f, BlurMaskFilter.Blur.NORMAL)
    }

    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    init {
        val measurePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            textSize = 144f
            letterSpacing = 0.03f
        }
        val textWidth = measurePaint.measureText(BRAND_TEXT)
        val fm = measurePaint.fontMetrics
        val baseline = (VIEWPORT_H - (fm.ascent + fm.descent)) * 0.5f + 4f
        val startX = (VIEWPORT_W - textWidth) * 0.5f
        measurePaint.getTextPath(BRAND_TEXT, 0, BRAND_TEXT.length, startX, baseline, textPath)

        // Subtle aurora horizon ribbon above the wordmark
        arcPath.moveTo(220f, 44f)
        arcPath.cubicTo(420f, 12f, 660f, 12f, 860f, 44f)
    }

    fun draw(canvas: Canvas, width: Float, height: Float, timeMs: Long, ink: Int) {
        if (width <= 0f || height <= 0f) return
        val scale = minOf(width / VIEWPORT_W, height / VIEWPORT_H)
        val dx = (width - VIEWPORT_W * scale) * 0.5f
        val dy = (height - VIEWPORT_H * scale) * 0.5f

        val phase = (timeMs % SWEEP_MS).toFloat() / SWEEP_MS.toFloat()
        gradMatrix.setTranslate(phase * 900f, 0f)
        sweepShader.setLocalMatrix(gradMatrix)

        canvas.save()
        canvas.translate(dx, dy)
        canvas.scale(scale, scale)

        canvas.drawPath(arcPath, arcPaint)
        canvas.drawPath(textPath, glowPaint)
        canvas.drawPath(textPath, fillPaint)
        canvas.drawPath(textPath, strokePaint)

        val spPhase = (timeMs % SPARKLE_MS).toFloat() / SPARKLE_MS.toFloat()
        for (sp in SPARKLES) {
            val a = twinkleAlpha(spPhase, sp[3], sp[4], sp[5])
            if (a > 0.01f) {
                drawSparkle(canvas, sp[0], sp[1], sp[2], ink, (a * 215f).toInt())
            }
        }
        canvas.restore()
    }

    private fun twinkleAlpha(t: Float, start: Float, peak: Float, end: Float): Float {
        if (t < start || t > end) return 0f
        return if (t <= peak) {
            (t - start) / (peak - start)
        } else {
            (end - t) / (end - peak)
        }.coerceIn(0f, 1f)
    }

    private fun drawSparkle(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        ink: Int,
        alpha: Int,
    ) {
        val inner = r * 0.24f
        sparklePath.reset()
        sparklePath.moveTo(cx, cy - r)
        sparklePath.lineTo(cx + inner, cy - inner)
        sparklePath.lineTo(cx + r, cy)
        sparklePath.lineTo(cx + inner, cy + inner)
        sparklePath.lineTo(cx, cy + r)
        sparklePath.lineTo(cx - inner, cy + inner)
        sparklePath.lineTo(cx - r, cy)
        sparklePath.lineTo(cx - inner, cy - inner)
        sparklePath.close()
        sparklePaint.color = ink
        sparklePaint.alpha = alpha
        canvas.drawPath(sparklePath, sparklePaint)
    }
}
