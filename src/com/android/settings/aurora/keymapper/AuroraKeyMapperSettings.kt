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
import android.view.KeyEvent
import android.widget.EditText
import android.widget.LinearLayout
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
 * - Rule list with one-click live physical key recorder wizard
 * - Condition & macro action builder (including QS tiles & App Shortcuts pickers)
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
                title = rule.label.ifEmpty {
                    "${AuroraKeyMapperConfig.formatKeys(rule.keys, rule.gesture)} (${rule.gesture})"
                }
                val actionDesc = rule.actions.joinToString(" -> ") {
                    if (it.arg.isEmpty()) it.type else "${it.type}:${it.arg}"
                }
                val condDesc = buildString {
                    if (rule.screenMode != "any") append("screen=${rule.screenMode} ")
                    if (rule.mediaMode != "any") append("media=${rule.mediaMode} ")
                    if (!rule.consume) append("passthrough ")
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
                val draft = existingRule?.copy(keys = recordingKeys.toMutableList())
                    ?: AuroraKeyMapperConfig.Rule(
                        keys = recordingKeys.toMutableList(),
                        gesture = if (recordingKeys.size > 1) "chord" else "long",
                    )
                showGesturePicker(draft, isNew = existingRule == null)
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
                showConditionPicker(rule, isNew)
            }
            .show()
    }

    private fun showConditionPicker(rule: AuroraKeyMapperConfig.Rule, isNew: Boolean) {
        val options = arrayOf(
            "Any screen (always)",
            "Screen ON only",
            "Screen OFF only",
            "Media playing only",
            "Pass-through (keep original key)",
        )
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.aurora_keymapper_pick_condition)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> { rule.screenMode = "any"; rule.mediaMode = "any"; rule.consume = true }
                    1 -> { rule.screenMode = "on"; rule.mediaMode = "any"; rule.consume = true }
                    2 -> { rule.screenMode = "off"; rule.mediaMode = "any"; rule.consume = true }
                    3 -> { rule.screenMode = "any"; rule.mediaMode = "playing"; rule.consume = true }
                    4 -> { rule.consume = false }
                }
                showActionPicker(rule, isNew)
            }
            .show()
    }

    private fun showActionPicker(rule: AuroraKeyMapperConfig.Rule, isNew: Boolean) {
        val labels = arrayOf(
            "Toggle QS Tile (System / 3rd-party)",
            "Launch App / App Shortcut",
            "3-State Alert Slider (Ring / Vibrate / Silent)",
            "AI Voice Assistant",
            "Media: Play / Pause",
            "Media: Next Track",
            "Media: Previous Track",
            "Screenshot",
            "Expand Quick Settings",
            "Lock Screen",
            "Custom Shell Command",
        )
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.aurora_keymapper_pick_action)
            .setItems(labels) { _, which ->
                when (which) {
                    0 -> showQsTilePicker(rule, isNew)
                    1 -> showAppOrShortcutPicker(rule, isNew)
                    2 -> finishRule(rule, "ringer_cycle", "", isNew)
                    3 -> finishRule(rule, "assistant", "", isNew)
                    4 -> finishRule(rule, "media_play", "", isNew)
                    5 -> finishRule(rule, "media_next", "", isNew)
                    6 -> finishRule(rule, "media_prev", "", isNew)
                    7 -> finishRule(rule, "screenshot", "", isNew)
                    8 -> finishRule(rule, "expand_qs", "", isNew)
                    9 -> finishRule(rule, "lock_screen", "", isNew)
                    10 -> promptTextArg(rule, "shell", "Shell command", isNew)
                }
            }
            .show()
    }

    private fun showQsTilePicker(rule: AuroraKeyMapperConfig.Rule, isNew: Boolean) {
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
        val names = specs.map { it.second }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.aurora_keymapper_pick_qs_tile)
            .setItems(names) { _, which ->
                finishRule(rule, "qs_tile", specs[which].first, isNew)
            }
            .show()
    }

    private fun showAppOrShortcutPicker(rule: AuroraKeyMapperConfig.Rule, isNew: Boolean) {
        val ctx = requireContext()
        val pm = ctx.packageManager
        val launcherApps = ctx.getSystemService(LauncherApps::class.java)
        val items = mutableListOf<Triple<String, String, String>>() // (label, type, arg)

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
        val names = items.map { it.first }.toTypedArray()
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.aurora_keymapper_pick_app)
            .setItems(names) { _, which ->
                val chosen = items[which]
                finishRule(rule, chosen.second, chosen.third, isNew)
            }
            .show()
    }

    private fun promptTextArg(
        rule: AuroraKeyMapperConfig.Rule,
        type: String,
        hint: String,
        isNew: Boolean,
    ) {
        val input = EditText(requireContext()).apply { this.hint = hint }
        val box = LinearLayout(requireContext()).apply {
            setPadding(48, 24, 48, 8)
            addView(input, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
        }
        AlertDialog.Builder(requireContext())
            .setTitle(hint)
            .setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                finishRule(rule, type, input.text.toString(), isNew)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun finishRule(
        rule: AuroraKeyMapperConfig.Rule,
        actionType: String,
        actionArg: String,
        isNew: Boolean,
    ) {
        rule.actions = mutableListOf(AuroraKeyMapperConfig.ActionStep(actionType, actionArg, 0L))
        if (isNew) {
            config.rules.add(rule)
        }
        AuroraKeyMapperConfig.save(requireContext(), config)
        rebuildRuleList()
    }

    private fun showRuleOptionsDialog(index: Int, rule: AuroraKeyMapperConfig.Rule) {
        val items = arrayOf(
            "Re-record key",
            "Change action",
            "Toggle consume / pass-through (now: ${if (rule.consume) "consume" else "pass-through"})",
            "Delete rule",
        )
        AlertDialog.Builder(requireContext())
            .setTitle(AuroraKeyMapperConfig.formatKeys(rule.keys, rule.gesture))
            .setItems(items) { _, which ->
                when (which) {
                    0 -> startKeyRecorderWizard(rule)
                    1 -> showActionPicker(rule, isNew = false)
                    2 -> {
                        rule.consume = !rule.consume
                        AuroraKeyMapperConfig.save(requireContext(), config)
                        rebuildRuleList()
                    }
                    3 -> {
                        config.rules.removeAt(index)
                        AuroraKeyMapperConfig.save(requireContext(), config)
                        rebuildRuleList()
                    }
                }
            }
            .show()
    }

    companion object {
        private const val REQ_EXPORT_JSON = 7101
        private const val REQ_IMPORT_JSON = 7102
    }
}
