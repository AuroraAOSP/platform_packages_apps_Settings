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
import com.android.settings.R
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared Settings persistence model, JSON import/export codec, and localized label helpers
 * for `Settings.Secure.aurora_keymap`.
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

    fun formatKeyName(context: Context, keyCode: Int): String = when (keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP -> context.getString(R.string.aurora_keymapper_key_vol_up)
        KeyEvent.KEYCODE_VOLUME_DOWN -> context.getString(R.string.aurora_keymapper_key_vol_down)
        KeyEvent.KEYCODE_POWER -> context.getString(R.string.aurora_keymapper_key_power)
        KeyEvent.KEYCODE_CAMERA -> context.getString(R.string.aurora_keymapper_key_camera)
        else -> KeyEvent.keyCodeToString(keyCode).removePrefix("KEYCODE_")
    }

    fun formatKeysLocalized(context: Context, keys: List<Int>, gesture: String): String {
        if (keys.isEmpty()) return context.getString(R.string.aurora_keymapper_record_empty)
        val sep = if (gesture == "sequence") " → " else " + "
        return keys.joinToString(sep) { formatKeyName(context, it) }
    }

    fun formatGesture(context: Context, gesture: String): String = when (gesture) {
        "short" -> context.getString(R.string.aurora_keymapper_gesture_short)
        "long" -> context.getString(R.string.aurora_keymapper_gesture_long)
        "double" -> context.getString(R.string.aurora_keymapper_gesture_double)
        "triple" -> context.getString(R.string.aurora_keymapper_gesture_triple)
        "chord" -> context.getString(R.string.aurora_keymapper_gesture_chord)
        "sequence" -> context.getString(R.string.aurora_keymapper_gesture_sequence)
        else -> gesture
    }

    fun formatScreenMode(context: Context, mode: String): String = when (mode) {
        "on" -> context.getString(R.string.aurora_keymapper_screen_on)
        "off" -> context.getString(R.string.aurora_keymapper_screen_off)
        else -> context.getString(R.string.aurora_keymapper_screen_any)
    }

    fun formatMediaMode(context: Context, mode: String): String = when (mode) {
        "playing" -> context.getString(R.string.aurora_keymapper_media_playing)
        "not_playing" -> context.getString(R.string.aurora_keymapper_media_not_playing)
        else -> context.getString(R.string.aurora_keymapper_media_any)
    }

    fun formatCallMode(context: Context, mode: String): String = when (mode) {
        "allow" -> context.getString(R.string.aurora_keymapper_call_allow)
        "block" -> context.getString(R.string.aurora_keymapper_call_block)
        else -> context.getString(R.string.aurora_keymapper_call_any)
    }

    fun formatPkgMode(context: Context, mode: String): String = when (mode) {
        "include" -> context.getString(R.string.aurora_keymapper_pkg_include)
        "exclude" -> context.getString(R.string.aurora_keymapper_pkg_exclude)
        else -> context.getString(R.string.aurora_keymapper_pkg_any)
    }

    fun formatWaveform(context: Context, waveform: String): String = when (waveform) {
        "" -> context.getString(R.string.aurora_keymapper_wave_inherit)
        "click" -> context.getString(R.string.aurora_keymapper_wave_click)
        "heavy_click" -> context.getString(R.string.aurora_keymapper_wave_heavy_click)
        "double_tick" -> context.getString(R.string.aurora_keymapper_wave_double_tick)
        "soft_damp" -> context.getString(R.string.aurora_keymapper_wave_soft_damp)
        "tick" -> context.getString(R.string.aurora_keymapper_wave_tick)
        "none" -> context.getString(R.string.aurora_keymapper_wave_none)
        else -> waveform
    }

    fun formatActionStep(context: Context, step: ActionStep): String = when (step.type) {
        "qs_tile" -> when (step.arg) {
            "flashlight" -> context.getString(R.string.aurora_keymapper_qs_flashlight)
            "wifi" -> context.getString(R.string.aurora_keymapper_qs_wifi)
            "bt" -> context.getString(R.string.aurora_keymapper_qs_bt)
            "cell" -> context.getString(R.string.aurora_keymapper_qs_cell)
            "hotspot" -> context.getString(R.string.aurora_keymapper_qs_hotspot)
            "night" -> context.getString(R.string.aurora_keymapper_qs_night)
            "dark" -> context.getString(R.string.aurora_keymapper_qs_dark)
            "rotation" -> context.getString(R.string.aurora_keymapper_qs_rotation)
            "nfc" -> context.getString(R.string.aurora_keymapper_qs_nfc)
            "airplane" -> context.getString(R.string.aurora_keymapper_qs_airplane)
            "dnd" -> context.getString(R.string.aurora_keymapper_qs_dnd)
            else -> step.arg
        }
        "ringer_cycle" -> context.getString(R.string.aurora_keymapper_media_ringer_cycle)
        "ringer_normal" -> context.getString(R.string.aurora_keymapper_media_ringer_normal)
        "ringer_vibrate" -> context.getString(R.string.aurora_keymapper_media_ringer_vibrate)
        "ringer_silent" -> context.getString(R.string.aurora_keymapper_media_ringer_silent)
        "media_play" -> context.getString(R.string.aurora_keymapper_media_play)
        "media_next" -> context.getString(R.string.aurora_keymapper_media_next)
        "media_prev" -> context.getString(R.string.aurora_keymapper_media_prev)
        "media_mute" -> context.getString(R.string.aurora_keymapper_media_mute)
        "volume_up" -> context.getString(R.string.aurora_keymapper_media_vol_up)
        "volume_down" -> context.getString(R.string.aurora_keymapper_media_vol_down)
        "brightness_up" -> context.getString(R.string.aurora_keymapper_media_bright_up)
        "brightness_down" -> context.getString(R.string.aurora_keymapper_media_bright_down)
        "screenshot" -> context.getString(R.string.aurora_keymapper_sys_screenshot)
        "screenshot_partial" -> context.getString(R.string.aurora_keymapper_sys_screenshot_partial)
        "lock_screen" -> context.getString(R.string.aurora_keymapper_sys_lock)
        "power_menu" -> context.getString(R.string.aurora_keymapper_sys_power_menu)
        "back" -> context.getString(R.string.aurora_keymapper_sys_back)
        "home" -> context.getString(R.string.aurora_keymapper_sys_home)
        "recents" -> context.getString(R.string.aurora_keymapper_sys_recents)
        "last_app" -> context.getString(R.string.aurora_keymapper_sys_last_app)
        "expand_notifications" -> context.getString(R.string.aurora_keymapper_sys_notif)
        "expand_qs" -> context.getString(R.string.aurora_keymapper_sys_qs)
        "split_screen" -> context.getString(R.string.aurora_keymapper_sys_split)
        "freeform" -> context.getString(R.string.aurora_keymapper_sys_freeform)
        "assistant" -> when (step.arg) {
            "" -> context.getString(R.string.aurora_keymapper_assist_default)
            "com.google.android.apps.bard" -> context.getString(R.string.aurora_keymapper_assist_gemini)
            "com.openai.chatgpt" -> context.getString(R.string.aurora_keymapper_assist_chatgpt)
            "com.larus.nova" -> context.getString(R.string.aurora_keymapper_assist_doubao)
            else -> step.arg
        }
        "launch" -> resolveAppLabel(context, step.arg)
        "shortcut" -> {
            val parts = step.arg.split("|", limit = 2)
            if (parts.size == 2) "${resolveAppLabel(context, parts[0])}: ${parts[1]}" else step.arg
        }
        "deep_link", "key", "broadcast", "intent", "shell" -> "${step.type}: ${step.arg}"
        else -> if (step.arg.isEmpty()) step.type else "${step.type}: ${step.arg}"
    }

    fun formatRuleAutoTitle(context: Context, rule: Rule): String {
        val keysLabel = formatKeysLocalized(context, rule.keys, rule.gesture)
        val gestureLabel = formatGesture(context, rule.gesture)
        return "$keysLabel（$gestureLabel）"
    }

    fun formatRuleConditions(context: Context, rule: Rule): String {
        val tags = mutableListOf<String>()
        if (rule.screenMode != "any") tags.add(formatScreenMode(context, rule.screenMode))
        if (rule.mediaMode != "any") tags.add(formatMediaMode(context, rule.mediaMode))
        if (rule.callMode != "any") tags.add(formatCallMode(context, rule.callMode))
        if (rule.pkgMode != "any" && rule.packages.isNotEmpty()) {
            tags.add("${formatPkgMode(context, rule.pkgMode)}(${rule.packages.size})")
        }
        if (rule.repeatOnHold) tags.add(context.getString(R.string.aurora_keymapper_tag_repeat))
        if (!rule.consume) tags.add(context.getString(R.string.aurora_keymapper_tag_passthrough))
        if (rule.customHapticWaveform.isNotEmpty()) {
            tags.add(
                context.getString(
                    R.string.aurora_keymapper_tag_haptic,
                    formatWaveform(context, rule.customHapticWaveform),
                )
            )
        }
        return tags.joinToString(" · ")
    }

    private fun resolveAppLabel(context: Context, pkg: String): String {
        if (pkg.isEmpty()) return pkg
        return runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }
}
