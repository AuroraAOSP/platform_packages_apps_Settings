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
import android.content.Intent
import android.os.Bundle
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
 * - Entry to dedicated full-screen rule editor ([AuroraKeyRuleEditorFragment]) for creating or
 *   editing rules
 * - Entry to Visual & Haptics real-time tuning lab ([AuroraKeyFeedbackLabFragment])
 * - Full JSON config export / import via Storage Access Framework
 */
class AuroraKeyMapperSettings : SettingsPreferenceFragment() {

    private lateinit var config: AuroraKeyMapperConfig.RootConfig
    private var rulesCategory: PreferenceCategory? = null

    override fun getMetricsCategory(): Int = MetricsEvent.SETTINGS_GESTURES

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        addPreferencesFromResource(R.xml.aurora_keymapper_settings)
        config = AuroraKeyMapperConfig.load(requireContext())
        rulesCategory = findPreference("aurora_keymapper_rules_category")

        findPreference<SwitchPreferenceCompat>("aurora_keymapper_enabled")?.apply {
            isPersistent = false
            isChecked = config.enabled
            setOnPreferenceChangeListener { _, newValue ->
                config.enabled = newValue as Boolean
                AuroraKeyMapperConfig.save(requireContext(), config)
                true
            }
        }

        findPreference<Preference>("aurora_keymapper_add_rule")?.setOnPreferenceClickListener {
            openRuleEditor(ruleId = null)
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
        findPreference<SwitchPreferenceCompat>("aurora_keymapper_enabled")?.isChecked = config.enabled
        rebuildRuleList()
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
                Toast.makeText(
                    requireContext(),
                    it.message ?: getString(R.string.aurora_keymapper_export_failed),
                    Toast.LENGTH_SHORT,
                ).show()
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

    private fun openRuleEditor(ruleId: String?) {
        val args = Bundle().apply {
            if (!ruleId.isNullOrEmpty()) {
                putString(AuroraKeyRuleEditorFragment.ARG_RULE_ID, ruleId)
            }
        }
        SubSettingLauncher(requireContext())
            .setDestination(AuroraKeyRuleEditorFragment::class.java.name)
            .setArguments(args)
            .setTitleRes(
                if (ruleId.isNullOrEmpty()) R.string.aurora_keymapper_rule_editor_title_new
                else R.string.aurora_keymapper_rule_editor_title_edit
            )
            .setSourceMetricsCategory(metricsCategory)
            .launch()
    }

    private fun rebuildRuleList() {
        val cat = rulesCategory ?: return
        val prefCtx = preferenceManager.context
        cat.removeAll()
        if (config.rules.isEmpty()) {
            cat.addPreference(
                Preference(prefCtx).apply {
                    key = "aurora_km_empty_rules"
                    isPersistent = false
                    setTitle(R.string.aurora_keymapper_empty_rules)
                    isSelectable = false
                }
            )
            return
        }
        config.rules.forEachIndexed { idx, rule ->
            val pref = Preference(prefCtx).apply {
                key = "aurora_km_rule_item_${rule.id}_$idx"
                isPersistent = false
                val statusPrefix = if (rule.enabled) {
                    ""
                } else {
                    getString(R.string.aurora_keymapper_rule_disabled_prefix)
                }
                title = statusPrefix + rule.label.ifEmpty {
                    AuroraKeyMapperConfig.formatRuleAutoTitle(prefCtx, rule)
                }
                val actionDesc = rule.actions.joinToString(" → ") { step ->
                    val delayTag = if (step.delayMs > 0L) "+${step.delayMs}ms " else ""
                    delayTag + AuroraKeyMapperConfig.formatActionStep(prefCtx, step)
                }
                val condDesc = AuroraKeyMapperConfig.formatRuleConditions(prefCtx, rule)
                summary = if (condDesc.isEmpty()) actionDesc else "$actionDesc  [$condDesc]"
                setOnPreferenceClickListener {
                    openRuleEditor(rule.id)
                    true
                }
            }
            cat.addPreference(pref)
        }
    }

    companion object {
        private const val REQ_EXPORT_JSON = 7101
        private const val REQ_IMPORT_JSON = 7102
    }
}
