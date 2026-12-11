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

import android.content.Context
import android.provider.Settings
import android.view.KeyEvent
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared Settings persistence model and JSON import/export codec for `Settings.Secure.aurora_keymap`.
 */
object AuroraKeyMapperConfig {
    const val SETTING_KEY = "aurora_keymap"
    const val SETTING_RECORDING = "aurora_keymap_recording"
    const val ACTION_KEY_RECORDED = "org.auroraaosp.action.KEY_RECORDED"
    const val ACTION_FEEDBACK_PREVIEW = "org.auroraaosp.action.KEY_FEEDBACK_PREVIEW"
    const val ACTION_TEST_RULE = "org.auroraaosp.action.KEY_TEST_RULE"

    data class ActionStep(
        var type: String = "qs_tile",
        var arg: String = "flashlight",
        var delayMs: Long = 0L,
    )

    data class HapticStage(
        var enabled: Boolean = true,
        var waveform: String = "click",
        var intensity: Float = 0.70f,
    )

    data class KeyPosition(
        var side: String = "right",
        var yFraction: Float = 0.34f,
    )

    data class Rule(
        var id: String = UUID.randomUUID().toString().substring(0, 8),
        var label: String = "",
        var enabled: Boolean = true,
        var keys: MutableList<Int> = mutableListOf(KeyEvent.KEYCODE_VOLUME_UP),
        var gesture: String = "long", // short | long | double | triple | chord | sequence
        var longPressMs: Long = 500L,
        var doubleTapMs: Long = 300L,
        var repeatOnHold: Boolean = false,
        var repeatIntervalMs: Long = 180L,
        var comboWindowMs: Long = 140L,
        var sequenceWindowMs: Long = 500L,
        var consume: Boolean = true,
        var screenMode: String = "any", // any | on | off
        var mediaMode: String = "any", // any | playing | not_playing
        var callMode: String = "any", // any | allow | block
        var pkgMode: String = "any", // any | include | exclude
        var packages: MutableList<String> = mutableListOf(),
        var actions: MutableList<ActionStep> = mutableListOf(ActionStep()),
        var customHapticWaveform: String = "", // empty = inherit global
        var customHapticIntensity: Float = 0.85f,
    )

    data class VisualConfig(
        var enabled: Boolean = true,
        var style: String = "bulge", // bulge | prism | lightbar
        var triggerMode: String = "mapped_only", // all | mapped_only | off
        var depthDp: Float = 14f,
        var lengthDp: Float = 68f,
        var cornerRadiusDp: Float = 16f,
        var colorHex: String = "#CC0D0F14",
        var alpha: Float = 0.88f,
        var stiffness: Float = 480f,
        var dampingRatio: Float = 0.68f,
        var prismRefraction: Float = 0.65f,
        var positions: MutableMap<Int, KeyPosition> = mutableMapOf(
            KeyEvent.KEYCODE_VOLUME_UP to KeyPosition("right", 0.28f),
            KeyEvent.KEYCODE_VOLUME_DOWN to KeyPosition("right", 0.37f),
            KeyEvent.KEYCODE_POWER to KeyPosition("right", 0.47f),
            KeyEvent.KEYCODE_CAMERA to KeyPosition("right", 0.72f),
        ),
    )

    data class HapticsConfig(
        var enabled: Boolean = true,
        var down: HapticStage = HapticStage(true, "click", 0.65f),
        var up: HapticStage = HapticStage(true, "tick", 0.35f),
        var trigger: HapticStage = HapticStage(true, "double_tick", 0.90f),
    )

    data class RootConfig(
        var version: Int = 2,
        var enabled: Boolean = true,
        var visual: VisualConfig = VisualConfig(),
        var haptics: HapticsConfig = HapticsConfig(),
        var rules: MutableList<Rule> = mutableListOf(),
    )

    fun load(context: Context): RootConfig {
        val raw = Settings.Secure.getString(context.contentResolver, SETTING_KEY)
        if (raw.isNullOrEmpty()) return RootConfig()
        return fromJson(raw) ?: RootConfig()
    }

    fun save(context: Context, config: RootConfig) {
        Settings.Secure.putString(context.contentResolver, SETTING_KEY, toJson(config))
    }

    fun setRecording(context: Context, recording: Boolean) {
        Settings.Secure.putInt(context.contentResolver, SETTING_RECORDING, if (recording) 1 else 0)
    }

    fun toJson(config: RootConfig): String {
        val root = JSONObject()
        root.put("version", 2)
        root.put("enabled", config.enabled)

        val vObj = JSONObject().apply {
            put("enabled", config.visual.enabled)
            put("style", config.visual.style)
            put("triggerMode", config.visual.triggerMode)
            put("depthDp", config.visual.depthDp.toDouble())
            put("lengthDp", config.visual.lengthDp.toDouble())
            put("cornerRadiusDp", config.visual.cornerRadiusDp.toDouble())
            put("color", config.visual.colorHex)
            put("alpha", config.visual.alpha.toDouble())
            put("stiffness", config.visual.stiffness.toDouble())
            put("dampingRatio", config.visual.dampingRatio.toDouble())
            put("prismRefraction", config.visual.prismRefraction.toDouble())
            val posObj = JSONObject()
            config.visual.positions.forEach { (code, pos) ->
                posObj.put(code.toString(), JSONObject().apply {
                    put("side", pos.side)
                    put("yFraction", pos.yFraction.toDouble())
                })
            }
            put("positions", posObj)
        }
        root.put("visual", vObj)

        val hObj = JSONObject().apply {
            put("enabled", config.haptics.enabled)
            put("down", stageToJson(config.haptics.down))
            put("up", stageToJson(config.haptics.up))
            put("trigger", stageToJson(config.haptics.trigger))
        }
        root.put("haptics", hObj)

        val rulesArr = JSONArray()
        config.rules.forEach { r ->
            val rObj = JSONObject().apply {
                put("id", r.id)
                put("label", r.label)
                put("enabled", r.enabled)
                put("key", r.keys.firstOrNull() ?: KeyEvent.KEYCODE_UNKNOWN)
                put("keys", JSONArray().apply { r.keys.forEach { put(it) } })
                put("gesture", r.gesture)
                put("longPressMs", r.longPressMs)
                put("doubleTapMs", r.doubleTapMs)
                put("repeatOnHold", r.repeatOnHold)
                put("repeatIntervalMs", r.repeatIntervalMs)
                put("comboWindowMs", r.comboWindowMs)
                put("sequenceWindowMs", r.sequenceWindowMs)
                put("consume", r.consume)
                put("conditions", JSONObject().apply {
                    put("screen", r.screenMode)
                    put("media", r.mediaMode)
                    put("inCall", r.callMode)
                    put("pkgMode", r.pkgMode)
                    put("packages", JSONArray().apply { r.packages.forEach { put(it) } })
                })
                put("actions", JSONArray().apply {
                    r.actions.forEach { a ->
                        put(JSONObject().apply {
                            put("type", a.type)
                            put("arg", a.arg)
                            put("delayMs", a.delayMs)
                        })
                    }
                })
                if (r.customHapticWaveform.isNotEmpty()) {
                    put("hapticOverride", JSONObject().apply {
                        put("enabled", true)
                        put("waveform", r.customHapticWaveform)
                        put("intensity", r.customHapticIntensity.toDouble())
                    })
                }
            }
            rulesArr.put(rObj)
        }
        root.put("rules", rulesArr)
        return root.toString(2)
    }

    fun fromJson(raw: String): RootConfig? {
        return runCatching {
            val root = JSONObject(raw)
            val cfg = RootConfig(
                version = root.optInt("version", 2),
                enabled = root.optBoolean("enabled", true),
            )
            root.optJSONObject("visual")?.let { v ->
                cfg.visual.enabled = v.optBoolean("enabled", true)
                cfg.visual.style = v.optString("style", "bulge")
                cfg.visual.triggerMode = v.optString("triggerMode", "mapped_only")
                cfg.visual.depthDp = v.optDouble("depthDp", 14.0).toFloat()
                cfg.visual.lengthDp = v.optDouble("lengthDp", 68.0).toFloat()
                cfg.visual.cornerRadiusDp = v.optDouble("cornerRadiusDp", 16.0).toFloat()
                cfg.visual.colorHex = v.optString("color", "#CC0D0F14")
                cfg.visual.alpha = v.optDouble("alpha", 0.88).toFloat()
                cfg.visual.stiffness = v.optDouble("stiffness", 480.0).toFloat()
                cfg.visual.dampingRatio = v.optDouble("dampingRatio", 0.68).toFloat()
                cfg.visual.prismRefraction = v.optDouble("prismRefraction", 0.65).toFloat()
                v.optJSONObject("positions")?.let { posObj ->
                    val it = posObj.keys()
                    while (it.hasNext()) {
                        val key = it.next()
                        val code = key.toIntOrNull() ?: continue
                        val item = posObj.optJSONObject(key) ?: continue
                        cfg.visual.positions[code] = KeyPosition(
                            side = item.optString("side", "right"),
                            yFraction = item.optDouble("yFraction", 0.34).toFloat(),
                        )
                    }
                }
            }
            root.optJSONObject("haptics")?.let { h ->
                cfg.haptics.enabled = h.optBoolean("enabled", true)
                cfg.haptics.down = stageFromJson(h.optJSONObject("down"), cfg.haptics.down)
                cfg.haptics.up = stageFromJson(h.optJSONObject("up"), cfg.haptics.up)
                cfg.haptics.trigger = stageFromJson(h.optJSONObject("trigger"), cfg.haptics.trigger)
            }
            val rulesArr = root.optJSONArray("rules")
            if (rulesArr != null) {
                for (i in 0 until rulesArr.length()) {
                    val o = rulesArr.optJSONObject(i) ?: continue
                    val keys = mutableListOf<Int>()
                    val kArr = o.optJSONArray("keys")
                    if (kArr != null && kArr.length() > 0) {
                        for (j in 0 until kArr.length()) {
                            val code = kArr.optInt(j, KeyEvent.KEYCODE_UNKNOWN)
                            if (code != KeyEvent.KEYCODE_UNKNOWN) keys.add(code)
                        }
                    } else {
                        val single = o.optInt("key", KeyEvent.KEYCODE_UNKNOWN)
                        if (single != KeyEvent.KEYCODE_UNKNOWN) keys.add(single)
                    }
                    if (keys.isEmpty()) continue
                    val actions = mutableListOf<ActionStep>()
                    val aArr = o.optJSONArray("actions")
                    if (aArr != null && aArr.length() > 0) {
                        for (j in 0 until aArr.length()) {
                            val ao = aArr.optJSONObject(j) ?: continue
                            actions.add(
                                ActionStep(
                                    type = ao.optString("type", "none"),
                                    arg = ao.optString("arg", ""),
                                    delayMs = ao.optLong("delayMs", 0L),
                                )
                            )
                        }
                    } else {
                        actions.add(
                            ActionStep(
                                type = o.optString("action", "none"),
                                arg = o.optString("arg", ""),
                                delayMs = 0L,
                            )
                        )
                    }
                    val cond = o.optJSONObject("conditions")
                    val pkgs = mutableListOf<String>()
                    cond?.optJSONArray("packages")?.let { pArr ->
                        for (j in 0 until pArr.length()) {
                            val p = pArr.optString(j, "").trim()
                            if (p.isNotEmpty()) pkgs.add(p)
                        }
                    }
                    val hapticOv = o.optJSONObject("hapticOverride")
                    cfg.rules.add(
                        Rule(
                            id = o.optString("id", UUID.randomUUID().toString().substring(0, 8)),
                            label = o.optString("label", ""),
                            enabled = o.optBoolean("enabled", true),
                            keys = keys,
                            gesture = o.optString("gesture", "short"),
                            longPressMs = o.optLong("longPressMs", 500L),
                            doubleTapMs = o.optLong("doubleTapMs", 300L),
                            repeatOnHold = o.optBoolean("repeatOnHold", false),
                            repeatIntervalMs = o.optLong("repeatIntervalMs", 180L),
                            comboWindowMs = o.optLong("comboWindowMs", 140L),
                            sequenceWindowMs = o.optLong("sequenceWindowMs", 500L),
                            consume = o.optBoolean("consume", true),
                            screenMode = cond?.optString("screen", "any") ?: "any",
                            mediaMode = cond?.optString("media", "any") ?: "any",
                            callMode = cond?.optString("inCall", "any") ?: "any",
                            pkgMode = cond?.optString("pkgMode", "any") ?: "any",
                            packages = pkgs,
                            actions = actions,
                            customHapticWaveform = hapticOv?.optString("waveform", "") ?: "",
                            customHapticIntensity = hapticOv?.optDouble("intensity", 0.85)?.toFloat() ?: 0.85f,
                        )
                    )
                }
            }
            cfg
        }.getOrNull()
    }

    private fun stageToJson(s: HapticStage) = JSONObject().apply {
        put("enabled", s.enabled)
        put("waveform", s.waveform)
        put("intensity", s.intensity.toDouble())
    }

    private fun stageFromJson(o: JSONObject?, fallback: HapticStage): HapticStage {
        if (o == null) return fallback
        return HapticStage(
            enabled = o.optBoolean("enabled", fallback.enabled),
            waveform = o.optString("waveform", fallback.waveform),
            intensity = o.optDouble("intensity", fallback.intensity.toDouble()).toFloat(),
        )
    }

    fun formatKeys(keys: List<Int>, gesture: String): String {
        val sep = if (gesture == "sequence") " -> " else " + "
        return keys.joinToString(sep) {
            KeyEvent.keyCodeToString(it).removePrefix("KEYCODE_")
        }
    }
}
