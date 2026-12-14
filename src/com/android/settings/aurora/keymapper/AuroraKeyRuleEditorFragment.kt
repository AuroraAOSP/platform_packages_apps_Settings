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
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.SwitchPreferenceCompat
import com.android.internal.logging.nano.MetricsProto.MetricsEvent
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment

/**
 * Dedicated full-screen editor for creating or editing a single Aurora KeyMapper rule.
 *
 * Replaces the cramped popup menu & multi-step modal wizard with a structured Settings page:
 * - Basic (enable, custom label, live test run)
 * - Key & Trigger (live key recorder, dynamic gesture picker, intercept/repeat, timing thresholds)
 * - Conditions & Scope (screen, media, call, foreground app whitelist/blacklist)
 * - Macro Actions (inline ordered step list with replace/delay/reorder/remove + localized action picker)
 * - Haptics & Management (per-rule haptic override, save/discard in create mode, delete in edit mode)
 */
class AuroraKeyRuleEditorFragment : SettingsPreferenceFragment() {

    private lateinit var config: AuroraKeyMapperConfig.RootConfig
    private lateinit var rule: AuroraKeyMapperConfig.Rule
    private var isNewRule: Boolean = true

    private var recordingDialog: AlertDialog? = null
    private var recordingKeys = mutableListOf<Int>()
    private var recordingLabelView: TextView? = null
    private var receiverRegistered = false

    private val recordReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AuroraKeyMapperConfig.ACTION_KEY_RECORDED) return
            val keyCode = intent.getIntExtra("keycode", KeyEvent.KEYCODE_UNKNOWN)
            if (keyCode == KeyEvent.KEYCODE_UNKNOWN) return
            if (!recordingKeys.contains(keyCode) && recordingKeys.size < 3) {
                recordingKeys.add(keyCode)
            }
            val ctx = context ?: return
            recordingLabelView?.text = AuroraKeyMapperConfig.formatKeysLocalized(ctx, recordingKeys, "chord")
        }
    }

    override fun getMetricsCategory(): Int = MetricsEvent.SETTINGS_GESTURES

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        val prefCtx = preferenceManager.context
        config = AuroraKeyMapperConfig.load(prefCtx)
        val ruleId = arguments?.getString(ARG_RULE_ID)
        val existing = if (!ruleId.isNullOrEmpty()) {
            config.rules.firstOrNull { it.id == ruleId }
        } else {
            null
        }
        if (existing != null) {
            isNewRule = false
            rule = existing
        } else {
            isNewRule = true
            rule = AuroraKeyMapperConfig.Rule(
                keys = mutableListOf(),
                gesture = "long",
                actions = mutableListOf(),
            )
        }
        rebuildPreferences()
    }

    override fun onResume() {
        super.onResume()
        activity?.setTitle(
            if (isNewRule) R.string.aurora_keymapper_rule_editor_title_new
            else R.string.aurora_keymapper_rule_editor_title_edit
        )
    }

    override fun onPause() {
        super.onPause()
        stopRecording()
    }

    override fun onDestroyView() {
        stopRecording()
        super.onDestroyView()
    }

    private fun persistIfEditing() {
        if (!isNewRule) {
            val ctx = context ?: return
            AuroraKeyMapperConfig.save(ctx, config)
        }
    }

    private fun rebuildPreferences() {
        val prefCtx = preferenceManager.context
        val screen = preferenceManager.createPreferenceScreen(prefCtx)
        preferenceScreen = screen

        // 1. Basic
        val basicCat = PreferenceCategory(prefCtx).apply {
            key = "aurora_km_rule_cat_basic"
            isPersistent = false
            setTitle(R.string.aurora_keymapper_cat_basic)
        }
        screen.addPreference(basicCat)

        basicCat.addPreference(
            SwitchPreferenceCompat(prefCtx).apply {
                key = "aurora_km_rule_enabled"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_rule_enabled_title)
                setSummary(R.string.aurora_keymapper_rule_enabled_summary)
                isChecked = rule.enabled
                setOnPreferenceChangeListener { _, v ->
                    rule.enabled = v as Boolean
                    persistIfEditing()
                    true
                }
            }
        )

        basicCat.addPreference(
            Preference(prefCtx).apply {
                key = "aurora_km_rule_label"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_rule_label_title)
                summary = rule.label.ifEmpty {
                    getString(
                        R.string.aurora_keymapper_rule_label_auto,
                        AuroraKeyMapperConfig.formatRuleAutoTitle(prefCtx, rule),
                    )
                }
                setOnPreferenceClickListener {
                    promptText(
                        title = getString(R.string.aurora_keymapper_rule_label_title),
                        initial = rule.label,
                        hint = getString(R.string.aurora_keymapper_rule_label_hint),
                        numeric = false,
                    ) { txt ->
                        rule.label = txt.trim()
                        persistIfEditing()
                        rebuildPreferences()
                    }
                    true
                }
            }
        )

        if (!isNewRule) {
            basicCat.addPreference(
                Preference(prefCtx).apply {
                    key = "aurora_km_rule_test"
                    isPersistent = false
                    setTitle(R.string.aurora_keymapper_rule_test_title)
                    setSummary(R.string.aurora_keymapper_rule_test_summary)
                    setOnPreferenceClickListener {
                        testRunRule()
                        true
                    }
                }
            )
        }

        // 2. Key & Trigger
        val triggerCat = PreferenceCategory(prefCtx).apply {
            key = "aurora_km_rule_cat_trigger"
            isPersistent = false
            setTitle(R.string.aurora_keymapper_cat_trigger)
        }
        screen.addPreference(triggerCat)

        triggerCat.addPreference(
            Preference(prefCtx).apply {
                key = "aurora_km_rule_keys"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_rule_keys_title)
                summary = if (rule.keys.isEmpty()) {
                    getString(R.string.aurora_keymapper_rule_keys_summary_hint)
                } else {
                    AuroraKeyMapperConfig.formatKeysLocalized(prefCtx, rule.keys, rule.gesture)
                }
                setOnPreferenceClickListener {
                    startKeyRecorderDialog()
                    true
                }
            }
        )

        val isMultiKey = rule.keys.size > 1
        val gestureValues = if (isMultiKey) {
            arrayOf("chord", "sequence")
        } else {
            arrayOf("short", "long", "double", "triple")
        }
        val gestureEntries = gestureValues.map {
            AuroraKeyMapperConfig.formatGesture(prefCtx, it)
        }.toTypedArray()
        if (rule.gesture !in gestureValues) {
            rule.gesture = gestureValues[0]
        }

        triggerCat.addPreference(
            ListPreference(prefCtx).apply {
                key = "aurora_km_rule_gesture"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_rule_gesture_title)
                entries = gestureEntries
                entryValues = gestureValues
                value = rule.gesture
                summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                setOnPreferenceChangeListener { _, v ->
                    rule.gesture = v as String
                    persistIfEditing()
                    rebuildPreferences()
                    true
                }
            }
        )

        triggerCat.addPreference(
            SwitchPreferenceCompat(prefCtx).apply {
                key = "aurora_km_rule_consume"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_rule_consume_title)
                setSummaryOn(R.string.aurora_keymapper_rule_consume_summary_on)
                setSummaryOff(R.string.aurora_keymapper_rule_consume_summary_off)
                isChecked = rule.consume
                setOnPreferenceChangeListener { _, v ->
                    rule.consume = v as Boolean
                    persistIfEditing()
                    true
                }
            }
        )

        triggerCat.addPreference(
            SwitchPreferenceCompat(prefCtx).apply {
                key = "aurora_km_rule_repeat"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_rule_repeat_title)
                setSummary(R.string.aurora_keymapper_rule_repeat_summary)
                isChecked = rule.repeatOnHold
                setOnPreferenceChangeListener { _, v ->
                    rule.repeatOnHold = v as Boolean
                    persistIfEditing()
                    true
                }
            }
        )

        triggerCat.addPreference(
            Preference(prefCtx).apply {
                key = "aurora_km_rule_timing"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_rule_timing_title)
                summary = getString(
                    R.string.aurora_keymapper_rule_timing_summary,
                    rule.longPressMs,
                    rule.doubleTapMs,
                    rule.repeatIntervalMs,
                )
                setOnPreferenceClickListener {
                    showTimingDialog()
                    true
                }
            }
        )

        // 3. Conditions & Scope
        val condCat = PreferenceCategory(prefCtx).apply {
            key = "aurora_km_rule_cat_conditions"
            isPersistent = false
            setTitle(R.string.aurora_keymapper_cat_conditions)
        }
        screen.addPreference(condCat)

        val screenValues = arrayOf("any", "on", "off")
        condCat.addPreference(
            ListPreference(prefCtx).apply {
                key = "aurora_km_rule_cond_screen"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_cond_screen_title)
                entries = screenValues.map {
                    AuroraKeyMapperConfig.formatScreenMode(prefCtx, it)
                }.toTypedArray()
                entryValues = screenValues
                value = rule.screenMode.takeIf { it in screenValues } ?: "any"
                summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                setOnPreferenceChangeListener { _, v ->
                    rule.screenMode = v as String
                    persistIfEditing()
                    true
                }
            }
        )

        val mediaValues = arrayOf("any", "playing", "not_playing")
        condCat.addPreference(
            ListPreference(prefCtx).apply {
                key = "aurora_km_rule_cond_media"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_cond_media_title)
                entries = mediaValues.map {
                    AuroraKeyMapperConfig.formatMediaMode(prefCtx, it)
                }.toTypedArray()
                entryValues = mediaValues
                value = rule.mediaMode.takeIf { it in mediaValues } ?: "any"
                summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                setOnPreferenceChangeListener { _, v ->
                    rule.mediaMode = v as String
                    persistIfEditing()
                    true
                }
            }
        )

        val callValues = arrayOf("any", "allow", "block")
        condCat.addPreference(
            ListPreference(prefCtx).apply {
                key = "aurora_km_rule_cond_call"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_cond_call_title)
                entries = callValues.map {
                    AuroraKeyMapperConfig.formatCallMode(prefCtx, it)
                }.toTypedArray()
                entryValues = callValues
                value = rule.callMode.takeIf { it in callValues } ?: "any"
                summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                setOnPreferenceChangeListener { _, v ->
                    rule.callMode = v as String
                    persistIfEditing()
                    true
                }
            }
        )

        val pkgModeValues = arrayOf("any", "include", "exclude")
        condCat.addPreference(
            ListPreference(prefCtx).apply {
                key = "aurora_km_rule_cond_pkg_mode"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_cond_pkg_mode_title)
                entries = pkgModeValues.map {
                    AuroraKeyMapperConfig.formatPkgMode(prefCtx, it)
                }.toTypedArray()
                entryValues = pkgModeValues
                value = rule.pkgMode.takeIf { it in pkgModeValues } ?: "any"
                summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                setOnPreferenceChangeListener { _, v ->
                    val mode = v as String
                    rule.pkgMode = mode
                    if (mode == "any") {
                        rule.packages.clear()
                    }
                    persistIfEditing()
                    rebuildPreferences()
                    true
                }
            }
        )

        if (rule.pkgMode != "any") {
            condCat.addPreference(
                Preference(prefCtx).apply {
                    key = "aurora_km_rule_cond_pkg_list"
                    isPersistent = false
                    setTitle(R.string.aurora_keymapper_cond_pkg_list_title)
                    summary = if (rule.packages.isEmpty()) {
                        getString(R.string.aurora_keymapper_cond_pkg_list_empty)
                    } else {
                        getString(R.string.aurora_keymapper_cond_pkg_list_count, rule.packages.size)
                    }
                    setOnPreferenceClickListener {
                        showAppMultiPicker()
                        true
                    }
                }
            )
        }

        // 4. Macro Actions
        val actionsCat = PreferenceCategory(prefCtx).apply {
            key = "aurora_km_rule_cat_actions"
            isPersistent = false
            setTitle(R.string.aurora_keymapper_cat_actions)
        }
        screen.addPreference(actionsCat)

        rule.actions.forEachIndexed { idx, step ->
            val stepLabel = AuroraKeyMapperConfig.formatActionStep(prefCtx, step)
            actionsCat.addPreference(
                Preference(prefCtx).apply {
                    key = "aurora_km_rule_action_step_$idx"
                    isPersistent = false
                    title = getString(R.string.aurora_keymapper_action_step_title, idx + 1, stepLabel)
                    summary = if (step.delayMs > 0L) {
                        getString(R.string.aurora_keymapper_action_step_delay, step.delayMs)
                    } else {
                        getString(R.string.aurora_keymapper_action_step_no_delay)
                    }
                    setOnPreferenceClickListener {
                        showMacroStepOptions(idx)
                        true
                    }
                }
            )
        }

        actionsCat.addPreference(
            Preference(prefCtx).apply {
                key = "aurora_km_rule_action_add"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_action_add_title)
                setSummary(R.string.aurora_keymapper_action_add_summary)
                setOnPreferenceClickListener {
                    showActionCategoryPicker { step ->
                        rule.actions.add(step)
                        persistIfEditing()
                        rebuildPreferences()
                    }
                    true
                }
            }
        )

        // 5. Haptics & Management
        val manageCat = PreferenceCategory(prefCtx).apply {
            key = "aurora_km_rule_cat_manage"
            isPersistent = false
            setTitle(R.string.aurora_keymapper_cat_haptics_manage)
        }
        screen.addPreference(manageCat)

        val hapticValues = arrayOf("", "click", "heavy_click", "double_tick", "soft_damp", "tick", "none")
        manageCat.addPreference(
            ListPreference(prefCtx).apply {
                key = "aurora_km_rule_haptic"
                isPersistent = false
                setTitle(R.string.aurora_keymapper_rule_haptic_title)
                entries = hapticValues.map {
                    AuroraKeyMapperConfig.formatWaveform(prefCtx, it)
                }.toTypedArray()
                entryValues = hapticValues
                value = rule.customHapticWaveform.takeIf { it in hapticValues } ?: ""
                summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
                setOnPreferenceChangeListener { _, v ->
                    rule.customHapticWaveform = v as String
                    persistIfEditing()
                    true
                }
            }
        )

        if (isNewRule) {
            manageCat.addPreference(
                Preference(prefCtx).apply {
                    key = "aurora_km_rule_save"
                    isPersistent = false
                    setTitle(R.string.aurora_keymapper_rule_save_title)
                    setSummary(R.string.aurora_keymapper_rule_save_summary)
                    setOnPreferenceClickListener {
                        saveNewRuleAndFinish()
                        true
                    }
                }
            )
            manageCat.addPreference(
                Preference(prefCtx).apply {
                    key = "aurora_km_rule_discard"
                    isPersistent = false
                    setTitle(R.string.aurora_keymapper_rule_discard_title)
                    setOnPreferenceClickListener {
                        finish()
                        true
                    }
                }
            )
        } else {
            manageCat.addPreference(
                Preference(prefCtx).apply {
                    key = "aurora_km_rule_delete"
                    isPersistent = false
                    setTitle(R.string.aurora_keymapper_rule_delete_title)
                    setSummary(R.string.aurora_keymapper_rule_delete_summary)
                    setOnPreferenceClickListener {
                        confirmDeleteRule()
                        true
                    }
                }
            )
        }
    }

    private fun saveNewRuleAndFinish() {
        val ctx = requireContext()
        if (rule.keys.isEmpty()) {
            Toast.makeText(ctx, R.string.aurora_keymapper_rule_need_key_toast, Toast.LENGTH_SHORT).show()
            return
        }
        if (rule.actions.isEmpty()) {
            Toast.makeText(ctx, R.string.aurora_keymapper_rule_need_action_toast, Toast.LENGTH_SHORT).show()
            return
        }
        config.rules.add(rule)
        AuroraKeyMapperConfig.save(ctx, config)
        Toast.makeText(ctx, R.string.aurora_keymapper_rule_saved_toast, Toast.LENGTH_SHORT).show()
        finish()
    }

    private fun confirmDeleteRule() {
        val ctx = requireContext()
        val displayTitle = rule.label.ifEmpty {
            AuroraKeyMapperConfig.formatRuleAutoTitle(ctx, rule)
        }
        AlertDialog.Builder(ctx)
            .setTitle(R.string.aurora_keymapper_rule_delete_confirm_title)
            .setMessage(getString(R.string.aurora_keymapper_rule_delete_confirm_msg, displayTitle))
            .setPositiveButton(android.R.string.ok) { _, _ ->
                config.rules.removeAll { it.id == rule.id }
                AuroraKeyMapperConfig.save(ctx, config)
                Toast.makeText(ctx, R.string.aurora_keymapper_rule_deleted_toast, Toast.LENGTH_SHORT).show()
                finish()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun testRunRule() {
        val ctx = requireContext()
        AuroraKeyMapperConfig.save(ctx, config)
        runCatching {
            ctx.sendBroadcast(
                Intent(AuroraKeyMapperConfig.ACTION_TEST_RULE)
                    .putExtra("rule_id", rule.id)
            )
        }
        Toast.makeText(ctx, R.string.aurora_keymapper_test_fired, Toast.LENGTH_SHORT).show()
    }

    private fun startKeyRecorderDialog() {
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
        receiverRegistered = true
        AuroraKeyMapperConfig.setRecording(ctx, true)

        recordingDialog = AlertDialog.Builder(ctx)
            .setTitle(R.string.aurora_keymapper_record_title)
            .setView(tv)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                stopRecording()
                if (recordingKeys.isEmpty()) return@setPositiveButton
                rule.keys = recordingKeys.toMutableList()
                if (rule.keys.size > 1 && rule.gesture !in listOf("chord", "sequence")) {
                    rule.gesture = "chord"
                } else if (rule.keys.size == 1 && rule.gesture in listOf("chord", "sequence")) {
                    rule.gesture = "long"
                }
                persistIfEditing()
                rebuildPreferences()
            }
            .setNegativeButton(android.R.string.cancel) { _, _ -> stopRecording() }
            .setOnCancelListener { stopRecording() }
            .show()
    }

    private fun stopRecording() {
        val ctx = context ?: return
        AuroraKeyMapperConfig.setRecording(ctx, false)
        if (receiverRegistered) {
            runCatching { ctx.unregisterReceiver(recordReceiver) }
            receiverRegistered = false
        }
        recordingDialog?.dismiss()
        recordingDialog = null
        recordingLabelView = null
    }

    private fun showTimingDialog() {
        val ctx = requireContext()
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 8)
        }
        fun addNumberField(labelRes: Int, current: Long): EditText {
            container.addView(TextView(ctx).apply { setText(labelRes) })
            val et = EditText(ctx).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(current.toString())
            }
            container.addView(et)
            return et
        }
        val etLong = addNumberField(R.string.aurora_keymapper_timing_long_ms, rule.longPressMs)
        val etDouble = addNumberField(R.string.aurora_keymapper_timing_double_ms, rule.doubleTapMs)
        val etCombo = addNumberField(R.string.aurora_keymapper_timing_combo_ms, rule.comboWindowMs)
        val etSeq = addNumberField(R.string.aurora_keymapper_timing_seq_ms, rule.sequenceWindowMs)
        val etRepeat = addNumberField(R.string.aurora_keymapper_timing_repeat_ms, rule.repeatIntervalMs)

        AlertDialog.Builder(ctx)
            .setTitle(R.string.aurora_keymapper_rule_timing_title)
            .setView(ScrollView(ctx).apply { addView(container) })
            .setPositiveButton(android.R.string.ok) { _, _ ->
                rule.longPressMs = (etLong.text.toString().toLongOrNull() ?: rule.longPressMs).coerceIn(150L, 3000L)
                rule.doubleTapMs = (etDouble.text.toString().toLongOrNull() ?: rule.doubleTapMs).coerceIn(120L, 1000L)
                rule.comboWindowMs = (etCombo.text.toString().toLongOrNull() ?: rule.comboWindowMs).coerceIn(50L, 1000L)
                rule.sequenceWindowMs = (etSeq.text.toString().toLongOrNull() ?: rule.sequenceWindowMs).coerceIn(150L, 2000L)
                rule.repeatIntervalMs = (etRepeat.text.toString().toLongOrNull() ?: rule.repeatIntervalMs).coerceIn(50L, 2000L)
                persistIfEditing()
                rebuildPreferences()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showAppMultiPicker() {
        val ctx = requireContext()
        val pm = ctx.packageManager
        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            0,
        ).sortedBy { it.loadLabel(pm).toString().lowercase() }
        val labels = apps.map { "${it.loadLabel(pm)} (${it.activityInfo.packageName})" }.toTypedArray()
        val pkgs = apps.map { it.activityInfo.packageName }
        val checked = BooleanArray(pkgs.size) { rule.packages.contains(pkgs[it]) }

        AlertDialog.Builder(ctx)
            .setTitle(
                getString(
                    R.string.aurora_keymapper_select_apps_title,
                    AuroraKeyMapperConfig.formatPkgMode(ctx, rule.pkgMode),
                )
            )
            .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                checked[which] = isChecked
            }
            .setPositiveButton(android.R.string.ok) { _, _ ->
                rule.packages.clear()
                pkgs.forEachIndexed { i, pkg -> if (checked[i]) rule.packages.add(pkg) }
                persistIfEditing()
                rebuildPreferences()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showMacroStepOptions(stepIndex: Int) {
        val ctx = requireContext()
        val step = rule.actions.getOrNull(stepIndex) ?: return
        val stepLabel = AuroraKeyMapperConfig.formatActionStep(ctx, step)
        val opts = arrayOf(
            getString(R.string.aurora_keymapper_action_replace),
            getString(R.string.aurora_keymapper_action_set_delay, step.delayMs),
            getString(R.string.aurora_keymapper_action_move_up),
            getString(R.string.aurora_keymapper_action_move_down),
            getString(R.string.aurora_keymapper_action_remove),
        )
        AlertDialog.Builder(ctx)
            .setTitle(getString(R.string.aurora_keymapper_action_step_dialog_title, stepIndex + 1, stepLabel))
            .setItems(opts) { _, which ->
                when (which) {
                    0 -> showActionCategoryPicker { newStep ->
                        newStep.delayMs = step.delayMs
                        rule.actions[stepIndex] = newStep
                        persistIfEditing()
                        rebuildPreferences()
                    }
                    1 -> promptText(
                        title = getString(R.string.aurora_keymapper_action_delay_prompt),
                        initial = step.delayMs.toString(),
                        hint = "",
                        numeric = true,
                    ) { txt ->
                        step.delayMs = (txt.toLongOrNull() ?: 0L).coerceIn(0L, 10_000L)
                        persistIfEditing()
                        rebuildPreferences()
                    }
                    2 -> if (stepIndex > 0) {
                        rule.actions.removeAt(stepIndex)
                        rule.actions.add(stepIndex - 1, step)
                        persistIfEditing()
                        rebuildPreferences()
                    }
                    3 -> if (stepIndex < rule.actions.lastIndex) {
                        rule.actions.removeAt(stepIndex)
                        rule.actions.add(stepIndex + 1, step)
                        persistIfEditing()
                        rebuildPreferences()
                    }
                    4 -> {
                        if (!isNewRule && rule.actions.size <= 1) {
                            Toast.makeText(ctx, R.string.aurora_keymapper_action_min_one, Toast.LENGTH_SHORT).show()
                        } else {
                            rule.actions.removeAt(stepIndex)
                            persistIfEditing()
                            rebuildPreferences()
                        }
                    }
                }
            }
            .show()
    }

    private fun showActionCategoryPicker(onSelected: (AuroraKeyMapperConfig.ActionStep) -> Unit) {
        val categories = arrayOf(
            getString(R.string.aurora_keymapper_act_cat_qs),
            getString(R.string.aurora_keymapper_act_cat_app),
            getString(R.string.aurora_keymapper_act_cat_assistant),
            getString(R.string.aurora_keymapper_act_cat_media),
            getString(R.string.aurora_keymapper_act_cat_system),
            getString(R.string.aurora_keymapper_act_cat_geek),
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
            "flashlight" to getString(R.string.aurora_keymapper_qs_flashlight),
            "wifi" to getString(R.string.aurora_keymapper_qs_wifi),
            "bt" to getString(R.string.aurora_keymapper_qs_bt),
            "cell" to getString(R.string.aurora_keymapper_qs_cell),
            "hotspot" to getString(R.string.aurora_keymapper_qs_hotspot),
            "night" to getString(R.string.aurora_keymapper_qs_night),
            "dark" to getString(R.string.aurora_keymapper_qs_dark),
            "rotation" to getString(R.string.aurora_keymapper_qs_rotation),
            "nfc" to getString(R.string.aurora_keymapper_qs_nfc),
            "airplane" to getString(R.string.aurora_keymapper_qs_airplane),
            "dnd" to getString(R.string.aurora_keymapper_qs_dnd),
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
        items.add(Triple(getString(R.string.aurora_keymapper_app_deep_link_item), "deep_link", ""))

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
                    promptText(
                        title = getString(R.string.aurora_keymapper_app_deep_link_prompt),
                        initial = "https://",
                        hint = "",
                        numeric = false,
                    ) { uri ->
                        onSelected(AuroraKeyMapperConfig.ActionStep("deep_link", uri.trim(), 0L))
                    }
                } else {
                    onSelected(AuroraKeyMapperConfig.ActionStep(chosen.second, chosen.third, 0L))
                }
            }
            .show()
    }

    private fun showAssistantPicker(onSelected: (AuroraKeyMapperConfig.ActionStep) -> Unit) {
        val choices = listOf(
            getString(R.string.aurora_keymapper_assist_default) to "",
            getString(R.string.aurora_keymapper_assist_gemini) to "com.google.android.apps.bard",
            getString(R.string.aurora_keymapper_assist_chatgpt) to "com.openai.chatgpt",
            getString(R.string.aurora_keymapper_assist_doubao) to "com.larus.nova",
            getString(R.string.aurora_keymapper_assist_custom) to "__custom__",
        )
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.aurora_keymapper_act_cat_assistant)
            .setItems(choices.map { it.first }.toTypedArray()) { _, which ->
                val pkg = choices[which].second
                if (pkg == "__custom__") {
                    promptText(
                        title = getString(R.string.aurora_keymapper_assist_custom_prompt),
                        initial = "",
                        hint = "",
                        numeric = false,
                    ) { p ->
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
            getString(R.string.aurora_keymapper_media_ringer_cycle) to "ringer_cycle",
            getString(R.string.aurora_keymapper_media_ringer_normal) to "ringer_normal",
            getString(R.string.aurora_keymapper_media_ringer_vibrate) to "ringer_vibrate",
            getString(R.string.aurora_keymapper_media_ringer_silent) to "ringer_silent",
            getString(R.string.aurora_keymapper_media_play) to "media_play",
            getString(R.string.aurora_keymapper_media_next) to "media_next",
            getString(R.string.aurora_keymapper_media_prev) to "media_prev",
            getString(R.string.aurora_keymapper_media_mute) to "media_mute",
            getString(R.string.aurora_keymapper_media_vol_up) to "volume_up",
            getString(R.string.aurora_keymapper_media_vol_down) to "volume_down",
            getString(R.string.aurora_keymapper_media_bright_up) to "brightness_up",
            getString(R.string.aurora_keymapper_media_bright_down) to "brightness_down",
        )
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.aurora_keymapper_act_cat_media)
            .setItems(choices.map { it.first }.toTypedArray()) { _, which ->
                onSelected(AuroraKeyMapperConfig.ActionStep(choices[which].second, "", 0L))
            }
            .show()
    }

    private fun showSystemInteractionPicker(onSelected: (AuroraKeyMapperConfig.ActionStep) -> Unit) {
        val choices = listOf(
            getString(R.string.aurora_keymapper_sys_screenshot) to "screenshot",
            getString(R.string.aurora_keymapper_sys_screenshot_partial) to "screenshot_partial",
            getString(R.string.aurora_keymapper_sys_lock) to "lock_screen",
            getString(R.string.aurora_keymapper_sys_power_menu) to "power_menu",
            getString(R.string.aurora_keymapper_sys_back) to "back",
            getString(R.string.aurora_keymapper_sys_home) to "home",
            getString(R.string.aurora_keymapper_sys_recents) to "recents",
            getString(R.string.aurora_keymapper_sys_last_app) to "last_app",
            getString(R.string.aurora_keymapper_sys_notif) to "expand_notifications",
            getString(R.string.aurora_keymapper_sys_qs) to "expand_qs",
            getString(R.string.aurora_keymapper_sys_split) to "split_screen",
            getString(R.string.aurora_keymapper_sys_freeform) to "freeform",
        )
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.aurora_keymapper_act_cat_system)
            .setItems(choices.map { it.first }.toTypedArray()) { _, which ->
                onSelected(AuroraKeyMapperConfig.ActionStep(choices[which].second, "", 0L))
            }
            .show()
    }

    private fun showGeekAutomationPicker(onSelected: (AuroraKeyMapperConfig.ActionStep) -> Unit) {
        val choices = arrayOf(
            getString(R.string.aurora_keymapper_geek_key),
            getString(R.string.aurora_keymapper_geek_broadcast),
            getString(R.string.aurora_keymapper_geek_intent),
            getString(R.string.aurora_keymapper_geek_shell),
        )
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.aurora_keymapper_act_cat_geek)
            .setItems(choices) { _, which ->
                when (which) {
                    0 -> promptText(
                        getString(R.string.aurora_keymapper_geek_key_prompt),
                        "66",
                        "",
                        numeric = true,
                    ) { v ->
                        onSelected(AuroraKeyMapperConfig.ActionStep("key", v.trim(), 0L))
                    }
                    1 -> promptText(
                        getString(R.string.aurora_keymapper_geek_broadcast_prompt),
                        "org.example.ACTION",
                        "",
                        numeric = false,
                    ) { v ->
                        onSelected(AuroraKeyMapperConfig.ActionStep("broadcast", v.trim(), 0L))
                    }
                    2 -> promptText(
                        getString(R.string.aurora_keymapper_geek_intent_prompt),
                        "intent:#Intent;end",
                        "",
                        numeric = false,
                    ) { v ->
                        onSelected(AuroraKeyMapperConfig.ActionStep("intent", v.trim(), 0L))
                    }
                    3 -> promptText(
                        getString(R.string.aurora_keymapper_geek_shell_prompt),
                        "",
                        "",
                        numeric = false,
                    ) { v ->
                        onSelected(AuroraKeyMapperConfig.ActionStep("shell", v, 0L))
                    }
                }
            }
            .show()
    }

    private fun promptText(
        title: String,
        initial: String,
        hint: String,
        numeric: Boolean,
        onConfirm: (String) -> Unit,
    ) {
        val ctx = requireContext()
        val input = EditText(ctx).apply {
            setText(initial)
            if (hint.isNotEmpty()) this.hint = hint
            if (numeric) inputType = InputType.TYPE_CLASS_NUMBER
        }
        val box = LinearLayout(ctx).apply {
            setPadding(48, 24, 48, 8)
            addView(
                input,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        AlertDialog.Builder(ctx)
            .setTitle(title)
            .setView(box)
            .setPositiveButton(android.R.string.ok) { _, _ -> onConfirm(input.text.toString()) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        const val ARG_RULE_ID = "aurora_keymapper_rule_id"
    }
}
