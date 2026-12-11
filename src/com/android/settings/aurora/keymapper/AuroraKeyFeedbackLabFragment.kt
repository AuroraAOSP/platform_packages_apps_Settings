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
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import kotlin.math.roundToInt

/**
 * Real-time Visual & Haptics Tuning Lab for Aurora KeyMapper v2.
 *
 * Every slider/selector persists immediately to `Settings.Secure.aurora_keymap` and dispatches
 * `org.auroraaosp.action.KEY_FEEDBACK_PREVIEW` to SystemUI so the user sees the exact Edge Bulge /
 * Prism Glass / Light Bar deformation and feels the linear-motor waveform live.
 */
class AuroraKeyFeedbackLabFragment : SettingsPreferenceFragment() {

    private lateinit var config: AuroraKeyMapperConfig.RootConfig
    private var selectedKeyCode = KeyEvent.KEYCODE_VOLUME_UP

    override fun getMetricsCategory(): Int = MetricsEvent.SETTINGS_GESTURES

    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)
        config = AuroraKeyMapperConfig.load(requireContext())
        val screen = preferenceManager.createPreferenceScreen(requireContext())
        preferenceScreen = screen

        val visualCat = PreferenceCategory(requireContext()).apply {
            setTitle(R.string.aurora_keymapper_lab_visual_cat)
        }
        screen.addPreference(visualCat)

        visualCat.addPreference(
            SwitchPreferenceCompat(requireContext()).apply {
                setTitle(R.string.aurora_keymapper_visual_enabled)
                isChecked = config.visual.enabled
                setOnPreferenceChangeListener { _, v ->
                    config.visual.enabled = v as Boolean
                    saveAndPreview()
                    true
                }
            }
        )

        visualCat.addPreference(
            ListPreference(requireContext()).apply {
                setTitle(R.string.aurora_keymapper_visual_style)
                entries = arrayOf("Edge Bulge (iOS)", "Prism Liquid Glass", "Light Bar")
                entryValues = arrayOf("bulge", "prism", "lightbar")
                value = config.visual.style
                summary = "%s"
                setOnPreferenceChangeListener { _, v ->
                    config.visual.style = v as String
                    saveAndPreview()
                    true
                }
            }
        )

        visualCat.addPreference(
            ListPreference(requireContext()).apply {
                setTitle(R.string.aurora_keymapper_visual_trigger_mode)
                entries = arrayOf("Mapped keys only", "All physical keys", "Off")
                entryValues = arrayOf("mapped_only", "all", "off")
                value = config.visual.triggerMode
                summary = "%s"
                setOnPreferenceChangeListener { _, v ->
                    config.visual.triggerMode = v as String
                    saveAndPreview()
                    true
                }
            }
        )

        visualCat.addPreference(
            ListPreference(requireContext()).apply {
                setTitle(R.string.aurora_keymapper_calibrate_key)
                entries = arrayOf("Volume Up", "Volume Down", "Power", "Camera")
                entryValues = arrayOf(
                    KeyEvent.KEYCODE_VOLUME_UP.toString(),
                    KeyEvent.KEYCODE_VOLUME_DOWN.toString(),
                    KeyEvent.KEYCODE_POWER.toString(),
                    KeyEvent.KEYCODE_CAMERA.toString(),
                )
                value = selectedKeyCode.toString()
                summary = "%s"
                setOnPreferenceChangeListener { _, v ->
                    selectedKeyCode = (v as String).toInt()
                    saveAndPreview()
                    true
                }
            }
        )

        visualCat.addPreference(
            ListPreference(requireContext()).apply {
                setTitle(R.string.aurora_keymapper_calibrate_side)
                entries = arrayOf("Right edge", "Left edge")
                entryValues = arrayOf("right", "left")
                value = config.visual.positions[selectedKeyCode]?.side ?: "right"
                summary = "%s"
                setOnPreferenceChangeListener { _, v ->
                    val pos = config.visual.positions.getOrPut(selectedKeyCode) {
                        AuroraKeyMapperConfig.KeyPosition()
                    }
                    pos.side = v as String
                    saveAndPreview()
                    true
                }
            }
        )

        visualCat.addPreference(
            SeekBarPreference(requireContext()).apply {
                setTitle(R.string.aurora_keymapper_calibrate_y)
                min = 5
                max = 95
                value = ((config.visual.positions[selectedKeyCode]?.yFraction ?: 0.34f) * 100f).roundToInt()
                showSeekBarValue = true
                setOnPreferenceChangeListener { _, v ->
                    val pos = config.visual.positions.getOrPut(selectedKeyCode) {
                        AuroraKeyMapperConfig.KeyPosition()
                    }
                    pos.yFraction = (v as Int) / 100f
                    saveAndPreview()
                    true
                }
            }
        )

        visualCat.addPreference(
            SeekBarPreference(requireContext()).apply {
                setTitle(R.string.aurora_keymapper_depth_dp)
                min = 4
                max = 36
                value = config.visual.depthDp.roundToInt()
                showSeekBarValue = true
                setOnPreferenceChangeListener { _, v ->
                    config.visual.depthDp = (v as Int).toFloat()
                    saveAndPreview()
                    true
                }
            }
        )

        visualCat.addPreference(
            SeekBarPreference(requireContext()).apply {
                setTitle(R.string.aurora_keymapper_length_dp)
                min = 24
                max = 160
                value = config.visual.lengthDp.roundToInt()
                showSeekBarValue = true
                setOnPreferenceChangeListener { _, v ->
                    config.visual.lengthDp = (v as Int).toFloat()
                    saveAndPreview()
                    true
                }
            }
        )

        visualCat.addPreference(
            SeekBarPreference(requireContext()).apply {
                setTitle(R.string.aurora_keymapper_damping)
                min = 35
                max = 100
                value = (config.visual.dampingRatio * 100f).roundToInt()
                showSeekBarValue = true
                setOnPreferenceChangeListener { _, v ->
                    config.visual.dampingRatio = (v as Int) / 100f
                    saveAndPreview()
                    true
                }
            }
        )

        val hapticsCat = PreferenceCategory(requireContext()).apply {
            setTitle(R.string.aurora_keymapper_lab_haptics_cat)
        }
        screen.addPreference(hapticsCat)

        hapticsCat.addPreference(
            SwitchPreferenceCompat(requireContext()).apply {
                setTitle(R.string.aurora_keymapper_haptics_enabled)
                isChecked = config.haptics.enabled
                setOnPreferenceChangeListener { _, v ->
                    config.haptics.enabled = v as Boolean
                    AuroraKeyMapperConfig.save(requireContext(), config)
                    true
                }
            }
        )

        val waveforms = arrayOf("click", "heavy_click", "double_tick", "soft_damp", "tick", "none")
        val waveformLabels = arrayOf("Mechanical Click", "Heavy Click", "Double Tick", "Soft Damp", "Subtle Tick", "Off")

        fun addStagePrefs(titlePrefix: String, stage: AuroraKeyMapperConfig.HapticStage) {
            hapticsCat.addPreference(
                ListPreference(requireContext()).apply {
                    title = "$titlePrefix — Waveform"
                    entries = waveformLabels
                    entryValues = waveforms
                    value = stage.waveform
                    summary = "%s"
                    setOnPreferenceChangeListener { _, v ->
                        stage.waveform = v as String
                        AuroraKeyMapperConfig.save(requireContext(), config)
                        previewHaptic(stage.waveform, stage.intensity)
                        true
                    }
                }
            )
            hapticsCat.addPreference(
                SeekBarPreference(requireContext()).apply {
                    title = "$titlePrefix — Intensity (%)"
                    min = 5
                    max = 100
                    value = (stage.intensity * 100f).roundToInt()
                    showSeekBarValue = true
                    setOnPreferenceChangeListener { _, v ->
                        stage.intensity = (v as Int) / 100f
                        AuroraKeyMapperConfig.save(requireContext(), config)
                        previewHaptic(stage.waveform, stage.intensity)
                        true
                    }
                }
            )
        }

        addStagePrefs("Press Down", config.haptics.down)
        addStagePrefs("Release Up", config.haptics.up)
        addStagePrefs("Gesture Trigger", config.haptics.trigger)

        hapticsCat.addPreference(
            Preference(requireContext()).apply {
                setTitle(R.string.aurora_keymapper_test_preview)
                setOnPreferenceClickListener {
                    saveAndPreview()
                    true
                }
            }
        )
    }

    private fun saveAndPreview() {
        val ctx = requireContext()
        AuroraKeyMapperConfig.save(ctx, config)
        ctx.sendBroadcast(
            Intent(AuroraKeyMapperConfig.ACTION_FEEDBACK_PREVIEW)
                .setPackage("com.android.systemui")
                .putExtra("keycode", selectedKeyCode)
                .putExtra("config_json", AuroraKeyMapperConfig.toJson(config))
        )
    }

    private fun previewHaptic(waveform: String, intensity: Float) {
        if (waveform == "none") return
        requireContext().sendBroadcast(
            Intent(AuroraKeyMapperConfig.ACTION_FEEDBACK_PREVIEW)
                .setPackage("com.android.systemui")
                .putExtra("test_waveform", waveform)
                .putExtra("test_intensity", intensity)
        )
    }
}
