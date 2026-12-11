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

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.Bundle
import android.os.Process
import android.service.quicksettings.TileService
import android.text.InputType
import android.view.KeyEvent
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.SwitchPreferenceCompat
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment
import com.android.settings.core.SubSettingLauncher

/**
 * Unified Settings hub for Aurora KeyMapper v2:
 * - Master enable switch
 * - Rule list with live one-click physical key recorder wizard
 * - Full rule editor: gesture & timing thresholds, repeat-on-hold, precision constraints
 *   (screen, media, in-call, foreground app whitelist/blacklist), multi-step macro sequence
 *   editor with full action library, per-rule haptic override, and live "Test Run"
 * - Entry to Visual & Haptics real-time tuning lab
 * - Full JSON config export / import via Storage Access Framework
 */
class AuroraKeyMapperSettings : SettingsPreferenceFragment() {

    private lateinit var config: AuroraKeyMapperConfig.RootConfig
    private var rulesCategory: PreferenceCategory? = null
    private var recordingDialog: AlertDialog? = null
    private var recordingKeys = mutableListOf<Int>()
    private var recordingLabelView: TextView? = null

    private val recordReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AuroraKeyMapperConfig.ACTION_KEY_RECORDED) return
            val keyCode = intent.getIntExtra("keycode", KeyEvent.KEYCODE_UNKNOWN)
            if (keyCode == KeyEvent.KEYCODE_UNKNOWN) return
            if (!recordingKeys.contains(keyCode) && recordingKeys.size < 3) {
                recordingKeys.add(keyCode)
            }
            recordingLabelView?.text = AuroraKeyMapperConfig.formatKeys(recordingKeys, "chord")
        }
    }

    override fun getMetricsCategory(): Int = MetricsEvent.SETTINGS_GESTURES

    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)
        addPreferencesFromResource(R.xml.aurora_keymapper_settings)
        config = AuroraKeyMapperConfig.load(requireContext())
        rulesCategory = findPreference("aurora_keymapper_rules_category")

        findPreference<SwitchPreferenceCompat>("aurora_keymapper_enabled")?.apply {
            isChecked = config.enabled
            setOnPreferenceChangeListener { _, newValue ->
                config.enabled = newValue as Boolean
                AuroraKeyMapperConfig.save(requireContext(), config)
                true
            }
        }

        findPreference<Preference>("aurora_keymapper_add_rule")?.setOnPreferenceClickListener {
            startKeyRecorderWizard(existingRule = null)
            true
        }

        findPreference<Preference>("aurora_keymapper_feedback_lab")?.setOnPreferenceClickListener {
            SubSettingLauncher(requireContext())
                .setDestination(AuroraKeyFeedbackLabFragment::class.java.name)
                .setTitleRes(R.string.aurora_keymapper_lab_title)
                .setSourceMetricsCategory(metricsCategory)
                .launch()
            true
        }

        findPreference<Preference>("aurora_keymapper_export_json")?.setOnPreferenceClickListener {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/json"
                putExtra(Intent.EXTRA_TITLE, "aurora_keymap_backup.json")
            }
            startActivityForResult(intent, REQ_EXPORT_JSON)
            true
        }

        findPreference<Preference>("aurora_keymapper_import_json")?.setOnPreferenceClickListener {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(intent, REQ_IMPORT_JSON)
            true
        }

        rebuildRuleList()
    }

    override fun onResume() {
        super.onResume()
        config = AuroraKeyMapperConfig.load(requireContext())
        rebuildRuleList()
    }

    override fun onPause() {
        super.onPause()
        stopRecording()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != Activity.RESULT_OK) return
        val cr = requireContext().contentResolver
        when (requestCode) {
            REQ_EXPORT_JSON -> runCatching {
                cr.openOutputStream(uri)?.use { out ->
                    out.write(AuroraKeyMapperConfig.toJson(config).toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(requireContext(), R.string.aurora_keymapper_export_ok, Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(requireContext(), it.message ?: "Export failed", Toast.LENGTH_SHORT).show()
            }
            REQ_IMPORT_JSON -> runCatching {
                val raw = cr.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: return
                val parsed = AuroraKeyMapperConfig.fromJson(raw)
                if (parsed != null) {
                    config = parsed
                    AuroraKeyMapperConfig.save(requireContext(), config)
                    findPreference<SwitchPreferenceCompat>("aurora_keymapper_enabled")?.isChecked =
                        config.enabled
                    rebuildRuleList()
                    Toast.makeText(requireContext(), R.string.aurora_keymapper_import_ok, Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(requireContext(), R.string.aurora_keymapper_import_invalid, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun saveAndRefresh() {
        AuroraKeyMapperConfig.save(requireContext(), config)
        rebuildRuleList()
    }

    private fun rebuildRuleList() {
        val cat = rulesCategory ?: return
        cat.removeAll()
        if (config.rules.isEmpty()) {
            cat.addPreference(
                Preference(requireContext()).apply {
                    setTitle(R.string.aurora_keymapper_empty_rules)
                    isSelectable = false
                }
            )
            return
        }
        config.rules.forEachIndexed { idx, rule ->
            val pref = Preference(requireContext()).apply {
                val statusPrefix = if (rule.enabled) "" else "[OFF] "
                title = statusPrefix + rule.label.ifEmpty {
                    "${AuroraKeyMapperConfig.formatKeys(rule.keys, rule.gesture)} (${rule.gesture})"
                }
                val actionDesc = rule.actions.joinToString(" -> ") {
                    val delayTag = if (it.delayMs > 0) "+${it.delayMs}ms " else ""
                    delayTag + if (it.arg.isEmpty()) it.type else "${it.type}:${it.arg}"
                }
                val condDesc = buildString {
                    if (rule.screenMode != "any") append("screen=${rule.screenMode} ")
                    if (rule.mediaMode != "any") append("media=${rule.mediaMode} ")
                    if (rule.callMode != "any") append("call=${rule.callMode} ")
                    if (rule.pkgMode != "any" && rule.packages.isNotEmpty()) {
                        append("${rule.pkgMode}(${rule.packages.size}) ")
                    }
                    if (rule.repeatOnHold) append("repeat ")
                    if (!rule.consume) append("passthrough ")
                    if (rule.customHapticWaveform.isNotEmpty()) append("haptic=${rule.customHapticWaveform} ")
                }.trim()
                summary = if (condDesc.isEmpty()) actionDesc else "$actionDesc  [$condDesc]"
                setOnPreferenceClickListener {
                    showRuleOptionsDialog(idx, rule)
                    true
                }
            }
            cat.addPreference(pref)
        }
    }

    private fun startKeyRecorderWizard(existingRule: AuroraKeyMapperConfig.Rule?) {
        recordingKeys.clear()
        val ctx = requireContext()
        val tv = TextView(ctx).apply {
            text = getString(R.string.aurora_keymapper_record_prompt)
            textSize = 18f
            setPadding(48, 36, 48, 24)
        }
        recordingLabelView = tv
        ctx.registerReceiver(
            recordReceiver,
            IntentFilter(AuroraKeyMapperConfig.ACTION_KEY_RECORDED),
            Context.RECEIVER_EXPORTED,
        )
        AuroraKeyMapperConfig.setRecording(ctx, true)

        recordingDialog = AlertDialog.Builder(ctx)
            .setTitle(R.string.aurora_keymapper_record_title)
            .setView(tv)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                stopRecording()
                if (recordingKeys.isEmpty()) return@setPositiveButton
                if (existingRule != null) {
                    existingRule.keys = recordingKeys.toMutableList()
                    if (recordingKeys.size > 1 && existingRule.gesture !in listOf("chord", "sequence")) {
                        existingRule.gesture = "chord"
                    } else if (recordingKeys.size == 1 && existingRule.gesture in listOf("chord", "sequence")) {
                        existingRule.gesture = "long"
                    }
                    saveAndRefresh()
                } else {
                    val draft = AuroraKeyMapperConfig.Rule(
                        keys = recordingKeys.toMutableList(),
                        gesture = if (recordingKeys.size > 1) "chord" else "long",
                        actions = mutableListOf(),
                    )
                    showGesturePicker(draft, isNew = true)
                }
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> stopRecording() }
            .setOnCancelListener { stopRecording() }
            .show()
    }

    private fun stopRecording() {
        val ctx = context ?: return
        AuroraKeyMapperConfig.setRecording(ctx, false)
        runCatching { ctx.unregisterReceiver(recordReceiver) }
        recordingDialog?.dismiss()
        recordingDialog = null
        recordingLabelView = null
    }

    private fun showGesturePicker(rule: AuroraKeyMapperConfig.Rule, isNew: Boolean) {
        val gestures = if (rule.keys.size > 1) {
            arrayOf("chord", "sequence")
        } else {
            arrayOf("short", "long", "double", "triple")
        }
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.aurora_keymapper_pick_gesture)
            .setItems(gestures) { _, which ->
                rule.gesture = gestures[which]
                if (isNew) {
                    showActionCategoryPicker { step ->
                        rule.actions.add(step)
                        config.rules.add(rule)
                        saveAndRefresh()
                    }
                } else {
                    saveAndRefresh()
                }
            }
            .show()
    }

    private fun showRuleOptionsDialog(index: Int, rule: AuroraKeyMapperConfig.Rule) {
        val items = arrayOf(
            "Test run now",
            if (rule.enabled) "Disable rule" else "Enable rule",
            "Re-record physical key(s)",
            "Change gesture (${rule.gesture})",
            "Timing & repeat thresholds",
            "Conditions & App filter",
            "Edit macro actions (${rule.actions.size} step(s))",
            "Key interception (now: ${if (rule.consume) "Swallow original" else "Pass-through"})",
            "Per-rule haptic override (${rule.customHapticWaveform.ifEmpty { "Global" }})",
            "Delete rule",
        )
        AlertDialog.Builder(requireContext())
            .setTitle(AuroraKeyMapperConfig.formatKeys(rule.keys, rule.gesture))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> testRunRule(rule)
                    1 -> {
                        rule.enabled = !rule.enabled
                        saveAndRefresh()
                    }
                    2 -> startKeyRecorderWizard(rule)
                    3 -> showGesturePicker(rule, isNew = false)
                    4 -> showTimingDialog(rule)
                    5 -> showConditionsMenu(rule)
                    6 -> showMacroEditorDialog(rule)
                    7 -> {
                        rule.consume = !rule.consume
                        saveAndRefresh()
                    }
                    8 -> showRuleHapticDialog(rule)
                    9 -> {
                        config.rules.removeAt(index)
                        saveAndRefresh()
                    }
                }
            }
            .show()
    }

    private fun testRunRule(rule: AuroraKeyMapperConfig.Rule) {
        AuroraKeyMapperConfig.save(requireContext(), config)
        requireContext().sendBroadcast(
            Intent(AuroraKeyMapperConfig.ACTION_TEST_RULE)
                .putExtra("rule_id", rule.id)
        )
        Toast.makeText(requireContext(), R.string.aurora_keymapper_test_fired, Toast.LENGTH_SHORT).show()
    }

    private fun showTimingDialog(rule: AuroraKeyMapperConfig.Rule) {
        val ctx = requireContext()
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        fun addNumberField(label: String, current: Long): EditText {
            container.addView(TextView(ctx).apply { text = label })
            val et = EditText(ctx).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(current.toString())
            }
            container.addView(et)
            return et
        }
        val etLong = addNumberField("Long-press threshold (ms, 150-3000)", rule.longPressMs)
        val etDouble = addNumberField("Double/Triple tap window (ms, 120-1000)", rule.doubleTapMs)
        val etCombo = addNumberField("Chord combo window (ms, 50-1000)", rule.comboWindowMs)
        val etSeq = addNumberField("Sequence window (ms, 150-2000)", rule.sequenceWindowMs)
        val cbRepeat = CheckBox(ctx).apply {
            text = "Repeat action while holding (long-press)"
            isChecked = rule.repeatOnHold
        }
        container.addView(cbRepeat)
        val etRepeat = addNumberField("Repeat interval (ms, 50-2000)", rule.repeatIntervalMs)

        AlertDialog.Builder(ctx)
            .setTitle("Timing & Repeat")
            .setView(ScrollView(ctx).apply { addView(container) })
            .setPositiveButton(android.R.string.ok) { _, _ ->
                rule.longPressMs = (etLong.text.toString().toLongOrNull() ?: rule.longPressMs).coerceIn(150L, 3000L)
                rule.doubleTapMs = (etDouble.text.toString().toLongOrNull() ?: rule.doubleTapMs).coerceIn(120L, 1000L)
                rule.comboWindowMs = (etCombo.text.toString().toLongOrNull() ?: rule.comboWindowMs).coerceIn(50L, 1000L)
                rule.sequenceWindowMs = (etSeq.text.toString().toLongOrNull() ?: rule.sequenceWindowMs).coerceIn(150L, 2000L)
                rule.repeatOnHold = cbRepeat.isChecked
                rule.repeatIntervalMs = (etRepeat.text.toString().toLongOrNull() ?: rule.repeatIntervalMs).coerceIn(50L, 2000L)
                saveAndRefresh()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showConditionsMenu(rule: AuroraKeyMapperConfig.Rule) {
        val items = arrayOf(
            "Screen state: ${rule.screenMode}",
            "Media playback: ${rule.mediaMode}",
            "In-call state: ${rule.callMode}",
            "Foreground App filter: ${rule.pkgMode} (${rule.packages.size} apps)",
        )
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.aurora_keymapper_pick_condition)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> pickOption("Screen state", arrayOf("any", "on", "off")) {
                        rule.screenMode = it; saveAndRefresh()
                    }
                    1 -> pickOption("Media playback", arrayOf("any", "playing", "not_playing")) {
                        rule.mediaMode = it; saveAndRefresh()
                    }
                    2 -> pickOption("In-call state", arrayOf("any", "allow", "block")) {
                        rule.callMode = it; saveAndRefresh()
                    }
                    3 -> pickOption("App filter mode", arrayOf("any", "include", "exclude")) { mode ->
                        rule.pkgMode = mode
                        if (mode == "any") {
                            rule.packages.clear()
                            saveAndRefresh()
                        } else {
                            showAppMultiPicker(rule)
                        }
                    }
                }
            }
            .show()
    }

    private fun pickOption(title: String, options: Array<String>, onPicked: (String) -> Unit) {
        AlertDialog.Builder(requireContext())
            .setTitle(title)
            .setItems(options) { _, which -> onPicked(options[which]) }
            .show()
    }

    private fun showAppMultiPicker(rule: AuroraKeyMapperConfig.Rule) {
        val pm = requireContext().packageManager
        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            0,
        ).sortedBy { it.loadLabel(pm).toString().lowercase() }
        val labels = apps.map { "${it.loadLabel(pm)} (${it.activityInfo.packageName})" }.toTypedArray()
        val pkgs = apps.map { it.activityInfo.packageName }
        val checked = BooleanArray(pkgs.size) { rule.packages.contains(pkgs[it]) }

        AlertDialog.Builder(requireContext())
            .setTitle("Select apps (${rule.pkgMode})")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                rule.packages.clear()
                pkgs.forEachIndexed { i, pkg -> if (checked[i]) rule.packages.add(pkg) }
                saveAndRefresh()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showMacroEditorDialog(rule: AuroraKeyMapperConfig.Rule) {
        val entries = mutableListOf<String>()
        rule.actions.forEachIndexed { i, step ->
            val d = if (step.delayMs > 0) " (+${step.delayMs}ms)" else ""
            entries.add("${i + 1}. ${step.type}${if (step.arg.isNotEmpty()) ": ${step.arg}" else ""}$d")
        }
        entries.add("+ Add next macro step")

        AlertDialog.Builder(requireContext())
            .setTitle("Macro Sequence")
            .setItems(entries.toTypedArray()) { _, which ->
                if (which == rule.actions.size) {
                    showActionCategoryPicker { step ->
                        rule.actions.add(step)
                        saveAndRefresh()
                        showMacroEditorDialog(rule)
                    }
                } else {
                    showMacroStepOptions(rule, which)
                }
            }
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun showMacroStepOptions(rule: AuroraKeyMapperConfig.Rule, stepIndex: Int) {
        val step = rule.actions[stepIndex]
        val opts = arrayOf(
            "Replace action",
            "Set delay before step (now: ${step.delayMs}ms)",
            "Move up",
            "Move down",
            "Remove step",
        )
        AlertDialog.Builder(requireContext())
            .setTitle("Step ${stepIndex + 1}: ${step.type}")
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> showActionCategoryPicker { newStep ->
                        newStep.delayMs = step.delayMs
                        rule.actions[stepIndex] = newStep
                        saveAndRefresh()
                    }
                    1 -> promptText("Delay before step (ms)", step.delayMs.toString(), numeric = true) { txt ->
                        step.delayMs = (txt.toLongOrNull() ?: 0L).coerceIn(0L, 10_000L)
                        saveAndRefresh()
                    }
                    2 -> if (stepIndex > 0) {
                        rule.actions.removeAt(stepIndex)
                        rule.actions.add(stepIndex - 1, step)
                        saveAndRefresh()
                    }
                    3 -> if (stepIndex < rule.actions.lastIndex) {
                        rule.actions.removeAt(stepIndex)
                        rule.actions.add(stepIndex + 1, step)
                        saveAndRefresh()
                    }
                    4 -> if (rule.actions.size > 1) {
                        rule.actions.removeAt(stepIndex)
                        saveAndRefresh()
                    }
                }
            }
            .show()
    }

    private fun showRuleHapticDialog(rule: AuroraKeyMapperConfig.Rule) {
        val labels = arrayOf("Inherit Global", "Mechanical Click", "Heavy Click", "Double Tick", "Soft Damp", "Subtle Tick", "Off")
        val values = arrayOf("", "click", "heavy_click", "double_tick", "soft_damp", "tick", "none")
        AlertDialog.Builder(requireContext())
            .setTitle("Per-rule trigger haptic")
            .setItems(labels) { _, which ->
                rule.customHapticWaveform = values[which]
                saveAndRefresh()
            }
            .show()
    }

    private fun showActionCategoryPicker(onSelected: (AuroraKeyMapperConfig.ActionStep) -> Unit) {
        val categories = arrayOf(
            "Quick Settings Tile (System / 3rd-party)",
            "App & App Shortcuts / Deep Link",
            "AI & Voice Assistant",
            "Media, Volume, Brightness & Alert Slider",
            "System Interactions & Navigation",
            "Geek & Automation (Key / Broadcast / Intent / Shell)",
        )
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.aurora_keymapper_pick_action)
            .setItems(categories) { _, which ->
                when (which) {
                    0 -> showQsTilePicker(onSelected)
                    1 -> showAppShortcutOrDeepLinkPicker(onSelected)
                    2 -> showAssistantPicker(onSelected)
                    3 -> showMediaControlPicker(onSelected)
                    4 -> showSystemInteractionPicker(onSelected)
                    5 -> showGeekAutomationPicker(onSelected)
                }
            }
            .show()
    }

    private fun showQsTilePicker(onSelected: (AuroraKeyMapperConfig.ActionStep) -> Unit) {
        val specs = mutableListOf(
            "flashlight" to "Flashlight",
            "wifi" to "Wi-Fi",
            "bt" to "Bluetooth",
            "cell" to "Mobile Data",
            "hotspot" to "Hotspot",
            "night" to "Night Light",
            "dark" to "Dark Theme",
            "rotation" to "Auto-Rotate",
            "nfc" to "NFC",
            "airplane" to "Airplane Mode",
            "dnd" to "Do Not Disturb",
        )
        val pm = requireContext().packageManager
        val thirdParty = pm.queryIntentServices(Intent(TileService.ACTION_QS_TILE), 0)
        thirdParty.forEach { ri ->
            val si = ri.serviceInfo ?: return@forEach
            val spec = "custom(${si.packageName}/${si.name})"
            val label = "${ri.loadLabel(pm)} (${si.packageName})"
            specs.add(spec to label)
        }
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.aurora_keymapper_pick_qs_tile)
            .setItems(specs.map { it.second }.toTypedArray()) { _, which ->
                onSelected(AuroraKeyMapperConfig.ActionStep("qs_tile", specs[which].first, 0L))
            }
            .show()
    }

    private fun showAppShortcutOrDeepLinkPicker(onSelected: (AuroraKeyMapperConfig.ActionStep) -> Unit) {
        val ctx = requireContext()
        val pm = ctx.packageManager
        val launcherApps = ctx.getSystemService(LauncherApps::class.java)
        val items = mutableListOf<Triple<String, String, String>>()
        items.add(Triple("Custom Deep Link URI (e.g. alipays://...)", "deep_link", ""))

        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            0,
        ).sortedBy { it.loadLabel(pm).toString().lowercase() }

        apps.forEach { ri ->
            val pkg = ri.activityInfo.packageName
            val appLabel = ri.loadLabel(pm).toString()
            items.add(Triple(appLabel, "launch", pkg))
            if (launcherApps != null) {
                val query = LauncherApps.ShortcutQuery().apply {
                    setPackage(pkg)
                    setQueryFlags(
                        LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or
                            LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST
                    )
                }
                val shortcuts: List<ShortcutInfo> = runCatching {
                    launcherApps.getShortcuts(query, Process.myUserHandle()) ?: emptyList()
                }.getOrDefault(emptyList())
                shortcuts.forEach { sc ->
                    val scLabel = sc.shortLabel ?: sc.longLabel ?: sc.id
                    items.add(Triple("  ↳ $appLabel: $scLabel", "shortcut", "$pkg|${sc.id}"))
                }
            }
        }
        AlertDialog.Builder(ctx)
            .setTitle(R.string.aurora_keymapper_pick_app)
            .setItems(items.map { it.first }.toTypedArray()) { _, which ->
                val chosen = items[which]
                if (chosen.second == "deep_link") {
                    promptText("Deep Link URI", "https://", numeric = false) { uri ->
                        onSelected(AuroraKeyMapperConfig.ActionStep("deep_link", uri, 0L))
                    }
                } else {
                    onSelected(AuroraKeyMapperConfig.ActionStep(chosen.second, chosen.third, 0L))
                }
            }
            .show()
    }

    private fun showAssistantPicker(onSelected: (AuroraKeyMapperConfig.ActionStep) -> Unit) {
        val choices = listOf(
            "System Default Voice Assistant" to "",
            "Google Gemini" to "com.google.android.apps.bard",
            "ChatGPT" to "com.openai.chatgpt",
            "Doubao (豆包)" to "com.larus.nova",
            "Custom AI Assistant package…" to "__custom__",
        )
        AlertDialog.Builder(requireContext())
            .setTitle("AI & Voice Assistant")
            .setItems(choices.map { it.first }.toTypedArray()) { _, which ->
                val pkg = choices[which].second
                if (pkg == "__custom__") {
                    promptText("Assistant package name", "", numeric = false) { p ->
                        onSelected(AuroraKeyMapperConfig.ActionStep("assistant", p.trim(), 0L))
                    }
                } else {
                    onSelected(AuroraKeyMapperConfig.ActionStep("assistant", pkg, 0L))
                }
            }
            .show()
    }

    private fun showMediaControlPicker(onSelected: (AuroraKeyMapperConfig.ActionStep) -> Unit) {
        val choices = listOf(
            "3-State Alert Slider (Ring / Vibrate / Silent)" to "ringer_cycle",
            "Set Ring Mode" to "ringer_normal",
            "Set Vibrate Mode" to "ringer_vibrate",
            "Set Silent Mode" to "ringer_silent",
            "Media: Play / Pause" to "media_play",
            "Media: Next Track" to "media_next",
            "Media: Previous Track" to "media_prev",
            "Media: Toggle Mute" to "media_mute",
            "Volume Up" to "volume_up",
            "Volume Down" to "volume_down",
            "Brightness Up (+8%)" to "brightness_up",
            "Brightness Down (-8%)" to "brightness_down",
        )
        AlertDialog.Builder(requireContext())
            .setTitle("Media & Controls")
            .setItems(choices.map { it.first }.toTypedArray()) { _, which ->
                onSelected(AuroraKeyMapperConfig.ActionStep(choices[which].second, "", 0L))
            }
            .show()
    }

    private fun showSystemInteractionPicker(onSelected: (AuroraKeyMapperConfig.ActionStep) -> Unit) {
        val choices = listOf(
            "Screenshot (Full)" to "screenshot",
            "Screenshot (Partial / Region)" to "screenshot_partial",
            "Lock Screen" to "lock_screen",
            "Power Menu" to "power_menu",
            "Back" to "back",
            "Home" to "home",
            "Recents / Overview" to "recents",
            "Switch to Last App" to "last_app",
            "Expand Notifications" to "expand_notifications",
            "Expand Quick Settings" to "expand_qs",
            "Toggle Split Screen" to "split_screen",
            "Open Top App in Freeform Window" to "freeform",
        )
        AlertDialog.Builder(requireContext())
            .setTitle("System Interactions")
            .setItems(choices.map { it.first }.toTypedArray()) { _, which ->
                onSelected(AuroraKeyMapperConfig.ActionStep(choices[which].second, "", 0L))
            }
            .show()
    }

    private fun showGeekAutomationPicker(onSelected: (AuroraKeyMapperConfig.ActionStep) -> Unit) {
        val choices = arrayOf(
            "Simulate KeyCode (e.g. 24, 66)",
            "Send Broadcast Action",
            "Launch Intent URI",
            "Run Shell Command",
        )
        AlertDialog.Builder(requireContext())
            .setTitle("Geek & Automation")
            .setItems(choices) { _, which ->
                when (which) {
                    0 -> promptText("Android KeyCode integer", "66", numeric = true) { v ->
                        onSelected(AuroraKeyMapperConfig.ActionStep("key", v.trim(), 0L))
                    }
                    1 -> promptText("Broadcast Action", "org.example.ACTION", numeric = false) { v ->
                        onSelected(AuroraKeyMapperConfig.ActionStep("broadcast", v.trim(), 0L))
                    }
                    2 -> promptText("Intent URI", "intent:#Intent;end", numeric = false) { v ->
                        onSelected(AuroraKeyMapperConfig.ActionStep("intent", v.trim(), 0L))
                    }
                    3 -> promptText("Shell Command", "", numeric = false) { v ->
                        onSelected(AuroraKeyMapperConfig.ActionStep("shell", v, 0L))
                    }
                }
            }
            .show()
    }

    private fun promptText(
        title: String,
        initial: String,
        numeric: Boolean,
        onConfirm: (String) -> Unit,
    ) {
        val ctx = requireContext()
        val input = EditText(ctx).apply {
            setText(initial)
            if (numeric) inputType = InputType.TYPE_CLASS_NUMBER
        }
        val box = LinearLayout(ctx).apply {
            setPadding(48, 24, 48, 8)
            addView(input, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
        }
        AlertDialog.Builder(ctx)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ -> onConfirm(input.text.toString()) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        private const val REQ_EXPORT_JSON = 7101
        private const val REQ_IMPORT_JSON = 7102
    }
}
