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

package com.android.settings.aurora.keymapper

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.SwitchPreferenceCompat
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.widget.SeekBarPreference
import kotlin.math.roundToInt

/**
 * Real-time Visual & Haptics Tuning Lab for Aurora KeyMapper v2.
 *
 * Uses Settings' native [com.android.settings.widget.SeekBarPreference] (matching
 * `@style/SettingsSeekBarPreference` / `@*android:id/seekbar`) and builds preferences inside
 * [onCreatePreferences] with explicit non-persistent keys to prevent PreferenceDialog /
 * ViewHolder crashes on open or tap.
 */
class AuroraKeyFeedbackLabFragment : SettingsPreferenceFragment() {

    private lateinit var config: AuroraKeyMapperConfig.RootConfig
    private var selectedKeyCode = KeyEvent.KEYCODE_VOLUME_UP
    private var sidePref: ListPreference? = null
    private var yPosPref: SeekBarPreference? = null

    override fun getMetricsCategory(): Int = MetricsEvent.SETTINGS_GESTURES

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val prefCtx = preferenceManager.context
        config = AuroraKeyMapperConfig.load(prefCtx)
        val screen = preferenceManager.createPreferenceScreen(prefCtx)
        preferenceScreen = screen

        val visualCat = PreferenceCategory(prefCtx).apply {
            key = "aurora_km_lab_visual_cat"
            isPersistent = false
            setTitle(R.string.aurora_keymapper_lab_visual_cat)
        }
        screen.addPreference(visualCat)

        visualCat.addPreference(
            SwitchPreferenceCompat(prefCtx).apply {
                key = "aurora_km_visual_enabled"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_visual_enabled)
                isChecked = config.visual.enabled
                setOnPreferenceChangeListener { _, v ->
                    config.visual.enabled = v as Boolean
                    saveAndPreview()
                    true
                }
            }
        )

        val styleValues = arrayOf("bulge", "prism", "lightbar")
        visualCat.addPreference(
            ListPreference(prefCtx).apply {
                key = "aurora_km_visual_style"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_visual_style)
                entries = arrayOf(
                    getString(R.string.aurora_keymapper_style_bulge),
                    getString(R.string.aurora_keymapper_style_prism),
                    getString(R.string.aurora_keymapper_style_lightbar),
                )
                entryValues = styleValues
                value = config.visual.style.takeIf { it in styleValues } ?: "bulge"
                summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                setOnPreferenceChangeListener { _, v ->
                    config.visual.style = v as String
                    saveAndPreview()
                    true
                }
            }
        )

        val triggerValues = arrayOf("mapped_only", "all", "off")
        visualCat.addPreference(
            ListPreference(prefCtx).apply {
                key = "aurora_km_visual_trigger_mode"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_visual_trigger_mode)
                entries = arrayOf(
                    getString(R.string.aurora_keymapper_trigger_mapped_only),
                    getString(R.string.aurora_keymapper_trigger_all),
                    getString(R.string.aurora_keymapper_trigger_off),
                )
                entryValues = triggerValues
                value = config.visual.triggerMode.takeIf { it in triggerValues } ?: "mapped_only"
                summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                setOnPreferenceChangeListener { _, v ->
                    config.visual.triggerMode = v as String
                    saveAndPreview()
                    true
                }
            }
        )

        visualCat.addPreference(
            ListPreference(prefCtx).apply {
                key = "aurora_km_calibrate_key"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_calibrate_key)
                entries = arrayOf(
                    getString(R.string.aurora_keymapper_key_vol_up),
                    getString(R.string.aurora_keymapper_key_vol_down),
                    getString(R.string.aurora_keymapper_key_power),
                    getString(R.string.aurora_keymapper_key_camera),
                )
                entryValues = arrayOf(
                    KeyEvent.KEYCODE_VOLUME_UP.toString(),
                    KeyEvent.KEYCODE_VOLUME_DOWN.toString(),
                    KeyEvent.KEYCODE_POWER.toString(),
                    KeyEvent.KEYCODE_CAMERA.toString(),
                )
                value = selectedKeyCode.toString()
                summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                setOnPreferenceChangeListener { _, v ->
                    selectedKeyCode = (v as String).toIntOrNull() ?: KeyEvent.KEYCODE_VOLUME_UP
                    syncCalibrationControls()
                    saveAndPreview()
                    true
                }
            }
        )

        val sideValues = arrayOf("right", "left")
        sidePref = ListPreference(prefCtx).apply {
            key = "aurora_km_calibrate_side"
            isPersistent = false
            setTitle(R.string.aurora_keymapper_calibrate_side)
            entries = arrayOf(
                getString(R.string.aurora_keymapper_side_right),
                getString(R.string.aurora_keymapper_side_left),
            )
            entryValues = sideValues
            summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
            setOnPreferenceChangeListener { _, v ->
                val pos = config.visual.positions.getOrPut(selectedKeyCode) {
                    AuroraKeyMapperConfig.KeyPosition()
                }
                pos.side = v as String
                saveAndPreview()
                true
            }
        }
        visualCat.addPreference(sidePref!!)

        yPosPref = SeekBarPreference(prefCtx).apply {
            key = "aurora_km_calibrate_y"
            isPersistent = false
            setContinuousUpdates(true)
            max = 95
            min = 5
            setOnPreferenceChangeListener { pref, v ->
                val pct = (v as Int).coerceIn(5, 95)
                val pos = config.visual.positions.getOrPut(selectedKeyCode) {
                    AuroraKeyMapperConfig.KeyPosition()
                }
                pos.yFraction = pct / 100f
                pref.title = getString(R.string.aurora_keymapper_calibrate_y_val, pct)
                saveAndPreview()
                true
            }
        }
        visualCat.addPreference(yPosPref!!)
        syncCalibrationControls()

        visualCat.addPreference(
            makeSlider(
                prefCtx = prefCtx,
                prefKey = "aurora_km_depth_dp",
                titleRes = R.string.aurora_keymapper_depth_dp_val,
                minVal = 4,
                maxVal = 36,
                initialVal = config.visual.depthDp.roundToInt(),
            ) { v ->
                config.visual.depthDp = v.toFloat()
                saveAndPreview()
            }
        )

        visualCat.addPreference(
            makeSlider(
                prefCtx = prefCtx,
                prefKey = "aurora_km_length_dp",
                titleRes = R.string.aurora_keymapper_length_dp_val,
                minVal = 24,
                maxVal = 160,
                initialVal = config.visual.lengthDp.roundToInt(),
            ) { v ->
                config.visual.lengthDp = v.toFloat()
                saveAndPreview()
            }
        )

        visualCat.addPreference(
            makeSlider(
                prefCtx = prefCtx,
                prefKey = "aurora_km_corner_dp",
                titleRes = R.string.aurora_keymapper_corner_dp_val,
                minVal = 4,
                maxVal = 48,
                initialVal = config.visual.cornerRadiusDp.roundToInt(),
            ) { v ->
                config.visual.cornerRadiusDp = v.toFloat()
                saveAndPreview()
            }
        )

        val colorValues = arrayOf(
            "#CC0D0F14",
            "#D9F5F7FA",
            "#CC4DA6FF",
            "#CC9E7BFF",
            "#CC3DDC84",
            "#CCFFB74D",
        )
        visualCat.addPreference(
            ListPreference(prefCtx).apply {
                key = "aurora_km_color_preset"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_color_preset)
                entries = arrayOf(
                    getString(R.string.aurora_keymapper_color_obsidian),
                    getString(R.string.aurora_keymapper_color_frost),
                    getString(R.string.aurora_keymapper_color_aurora),
                    getString(R.string.aurora_keymapper_color_violet),
                    getString(R.string.aurora_keymapper_color_emerald),
                    getString(R.string.aurora_keymapper_color_amber),
                )
                entryValues = colorValues
                value = config.visual.colorHex.takeIf { it in colorValues } ?: colorValues[0]
                summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                setOnPreferenceChangeListener { _, v ->
                    config.visual.colorHex = v as String
                    saveAndPreview()
                    true
                }
            }
        )

        visualCat.addPreference(
            makeSlider(
                prefCtx = prefCtx,
                prefKey = "aurora_km_alpha",
                titleRes = R.string.aurora_keymapper_alpha_val,
                minVal = 10,
                maxVal = 100,
                initialVal = (config.visual.alpha * 100f).roundToInt(),
            ) { v ->
                config.visual.alpha = v / 100f
                saveAndPreview()
            }
        )

        visualCat.addPreference(
            makeSlider(
                prefCtx = prefCtx,
                prefKey = "aurora_km_stiffness",
                titleRes = R.string.aurora_keymapper_stiffness_val,
                minVal = 120,
                maxVal = 1400,
                initialVal = config.visual.stiffness.roundToInt(),
            ) { v ->
                config.visual.stiffness = v.toFloat()
                saveAndPreview()
            }
        )

        visualCat.addPreference(
            makeSlider(
                prefCtx = prefCtx,
                prefKey = "aurora_km_damping",
                titleRes = R.string.aurora_keymapper_damping_val,
                minVal = 35,
                maxVal = 100,
                initialVal = (config.visual.dampingRatio * 100f).roundToInt(),
            ) { v ->
                config.visual.dampingRatio = v / 100f
                saveAndPreview()
            }
        )

        visualCat.addPreference(
            makeSlider(
                prefCtx = prefCtx,
                prefKey = "aurora_km_prism_refraction",
                titleRes = R.string.aurora_keymapper_prism_refraction_val,
                minVal = 0,
                maxVal = 100,
                initialVal = (config.visual.prismRefraction * 100f).roundToInt(),
            ) { v ->
                config.visual.prismRefraction = v / 100f
                saveAndPreview()
            }
        )

        val hapticsCat = PreferenceCategory(prefCtx).apply {
            key = "aurora_km_lab_haptics_cat"
            isPersistent = false
            setTitle(R.string.aurora_keymapper_lab_haptics_cat)
        }
        screen.addPreference(hapticsCat)

        hapticsCat.addPreference(
            SwitchPreferenceCompat(prefCtx).apply {
                key = "aurora_km_haptics_enabled"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_haptics_enabled)
                isChecked = config.haptics.enabled
                setOnPreferenceChangeListener { _, v ->
                    config.haptics.enabled = v as Boolean
                    AuroraKeyMapperConfig.save(prefCtx, config)
                    true
                }
            }
        )

        val waveforms = arrayOf("click", "heavy_click", "double_tick", "soft_damp", "tick", "none")
        val waveformLabels = arrayOf(
            getString(R.string.aurora_keymapper_wave_click),
            getString(R.string.aurora_keymapper_wave_heavy_click),
            getString(R.string.aurora_keymapper_wave_double_tick),
            getString(R.string.aurora_keymapper_wave_soft_damp),
            getString(R.string.aurora_keymapper_wave_tick),
            getString(R.string.aurora_keymapper_wave_none),
        )

        fun addStagePrefs(
            keyPrefix: String,
            stageNameRes: Int,
            stage: AuroraKeyMapperConfig.HapticStage,
        ) {
            val stageName = getString(stageNameRes)
            hapticsCat.addPreference(
                ListPreference(prefCtx).apply {
                    key = "aurora_km_haptic_${keyPrefix}_waveform"
                    isPersistent = false
                    title = getString(R.string.aurora_keymapper_stage_waveform_title, stageName)
                    entries = waveformLabels
                    entryValues = waveforms
                    value = stage.waveform.takeIf { it in waveforms } ?: "click"
                    summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                    setOnPreferenceChangeListener { _, v ->
                        stage.waveform = v as String
                        AuroraKeyMapperConfig.save(prefCtx, config)
                        previewHaptic(stage.waveform, stage.intensity)
                        true
                    }
                }
            )
            val initPct = (stage.intensity * 100f).roundToInt().coerceIn(5, 100)
            hapticsCat.addPreference(
                SeekBarPreference(prefCtx).apply {
                    key = "aurora_km_haptic_${keyPrefix}_intensity"
                    isPersistent = false
                    setContinuousUpdates(true)
                    title = getString(
                        R.string.aurora_keymapper_stage_intensity_title,
                        stageName,
                        initPct,
                    )
                    max = 100
                    min = 5
                    progress = initPct
                    setOnPreferenceChangeListener { pref, v ->
                        val pct = (v as Int).coerceIn(5, 100)
                        stage.intensity = pct / 100f
                        pref.title = getString(
                            R.string.aurora_keymapper_stage_intensity_title,
                            stageName,
                            pct,
                        )
                        AuroraKeyMapperConfig.save(prefCtx, config)
                        previewHaptic(stage.waveform, stage.intensity)
                        true
                    }
                }
            )
        }

        addStagePrefs("down", R.string.aurora_keymapper_stage_down, config.haptics.down)
        addStagePrefs("up", R.string.aurora_keymapper_stage_up, config.haptics.up)
        addStagePrefs("trigger", R.string.aurora_keymapper_stage_trigger, config.haptics.trigger)

        hapticsCat.addPreference(
            Preference(prefCtx).apply {
                key = "aurora_km_test_preview"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_test_preview)
                setOnPreferenceClickListener {
                    saveAndPreview()
                    true
                }
            }
        )
    }

    private fun makeSlider(
        prefCtx: android.content.Context,
        prefKey: String,
        titleRes: Int,
        minVal: Int,
        maxVal: Int,
        initialVal: Int,
        onChanged: (Int) -> Unit,
    ): SeekBarPreference {
        val clamped = initialVal.coerceIn(minVal, maxVal)
        return SeekBarPreference(prefCtx).apply {
            key = prefKey
            isPersistent = false
            setContinuousUpdates(true)
            title = getString(titleRes, clamped)
            max = maxVal
            min = minVal
            progress = clamped
            setOnPreferenceChangeListener { pref, v ->
                val value = (v as Int).coerceIn(minVal, maxVal)
                pref.title = getString(titleRes, value)
                onChanged(value)
                true
            }
        }
    }

    private fun syncCalibrationControls() {
        val pos = config.visual.positions[selectedKeyCode] ?: AuroraKeyMapperConfig.KeyPosition()
        val side = if (pos.side == "left") "left" else "right"
        val pct = (pos.yFraction * 100f).roundToInt().coerceIn(5, 95)
        sidePref?.value = side
        yPosPref?.apply {
            progress = pct
            title = getString(R.string.aurora_keymapper_calibrate_y_val, pct)
        }
    }

    private fun saveAndPreview() {
        val ctx = context ?: return
        AuroraKeyMapperConfig.save(ctx, config)
        runCatching {
            ctx.sendBroadcast(
                Intent(AuroraKeyMapperConfig.ACTION_FEEDBACK_PREVIEW)
                    .setPackage("com.android.systemui")
                    .putExtra("keycode", selectedKeyCode)
                    .putExtra("config_json", AuroraKeyMapperConfig.toJson(config))
            )
        }
    }

    private fun previewHaptic(waveform: String, intensity: Float) {
        if (waveform == "none") return
        val ctx = context ?: return
        runCatching {
            ctx.sendBroadcast(
                Intent(AuroraKeyMapperConfig.ACTION_FEEDBACK_PREVIEW)
                    .setPackage("com.android.systemui")
                    .putExtra("test_waveform", waveform)
                    .putExtra("test_intensity", intensity)
            )
        }
    }
}
