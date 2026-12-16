// SPDX-License-Identifier: Apache-2.0
package com.android.settings.aurora

import android.app.settings.SettingsEnums
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.android.settings.R
import com.android.settings.aurora.keymapper.AuroraKeyFeedbackLabFragment
import com.android.settings.aurora.keymapper.AuroraKeyMapperConfig
import com.android.settings.aurora.keymapper.AuroraKeyMapperSettings
import com.android.settings.core.SubSettingLauncher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import org.prismengine.lockscreen.AuroraLockscreenContract

/**
 * Single source of truth for cross-page synchronized Aurora quick controls.
 *
 * All progressive-disclosure cards across the 6 Settings domains, the Aurora Hub tab, and
 * related sub-pages read and write through this store so toggling a switch or picking a preset
 * in one entry updates every linked entry in real time via [ContentObserver] + [StateFlow].
 */
object AuroraSettingsSyncStore {

    // Prism theme preset
    const val KEY_PRISM_THEME_ENABLED = "aurora_prism_theme_enabled"
    const val KEY_PRISM_THEME_PRESET = "aurora_prism_theme_preset"
    const val ACTION_PRISM_THEME_PRESET_CHANGED = "org.auroraaosp.prism.ACTION_THEME_PRESET_CHANGED"

    // Liquid Glass (Soft / Standard / Clear)
    const val KEY_LIQUID_GLASS_ENABLED = "aurora_liquid_glass_enabled"
    const val KEY_LIQUID_GLASS_PRESET = "aurora_liquid_glass_preset"

    // Dynamic Clock (Lockscreen & Launcher / AOD)
    const val KEY_DYNAMIC_CLOCK_ENABLED = AuroraLockscreenContract.KEY_CLOCK_ENABLED
    const val KEY_DYNAMIC_CLOCK_PRESET = AuroraLockscreenContract.KEY_CLOCK_STYLE

    // Status Bar Style
    const val KEY_STATUSBAR_STYLE_ENABLED = "aurora_statusbar_style_enabled"
    const val KEY_STATUSBAR_STYLE_PRESET = "aurora_statusbar_style_preset"

    // Environment Hide & Spoofing
    const val KEY_ENV_HIDE_ENABLED = "aurora_env_hide_enabled"
    const val KEY_ENV_HIDE_MODE = "aurora_env_hide_mode"

    // External Display
    const val KEY_EXTERNAL_DISPLAY_DESKTOP_ENABLED = "aurora_external_display_desktop_enabled"
    const val KEY_EXTERNAL_DISPLAY_MODE = "aurora_external_display_mode"

    val PRISM_THEME_PRESETS = listOf("md3-expressive", "coloros-liquid-glass", "win10-metro")
    val LIQUID_GLASS_PRESETS = listOf("soft", "standard", "clear")
    val DYNAMIC_CLOCK_PRESETS = listOf("minimal", "dynamic", "bold")
    val STATUSBAR_STYLE_PRESETS = listOf("stock", "smartisan", "win10")
    val KEYMAPPER_STYLE_PRESETS = listOf("bulge", "prism", "lightbar")
    val ENV_HIDE_MODES = listOf("standard", "strict", "allowlist")
    val EXTERNAL_DISPLAY_MODES = listOf("mirror", "extend", "desktop")

    private val OBSERVED_SECURE_KEYS = (
        listOf(
            KEY_PRISM_THEME_ENABLED,
            KEY_PRISM_THEME_PRESET,
            KEY_LIQUID_GLASS_ENABLED,
            KEY_LIQUID_GLASS_PRESET,
            KEY_DYNAMIC_CLOCK_ENABLED,
            KEY_DYNAMIC_CLOCK_PRESET,
            KEY_STATUSBAR_STYLE_ENABLED,
            KEY_STATUSBAR_STYLE_PRESET,
            AuroraKeyMapperConfig.SETTING_KEY,
            KEY_ENV_HIDE_ENABLED,
            KEY_ENV_HIDE_MODE,
            KEY_EXTERNAL_DISPLAY_DESKTOP_ENABLED,
            KEY_EXTERNAL_DISPLAY_MODE,
        ) + AuroraLockscreenContract.ALL_LOCKSCREEN_AND_CLOCK_KEYS
        ).distinct()

    private val lock = Any()
    @Volatile
    private var sharedStateFlow: MutableStateFlow<State>? = null
    private var sharedObserver: ContentObserver? = null

    data class State(
        val prismThemeEnabled: Boolean = true,
        val prismThemePreset: String = "md3-expressive",
        val liquidGlassEnabled: Boolean = true,
        val liquidGlassPreset: String = "standard",
        val dynamicClockEnabled: Boolean = true,
        val dynamicClockPreset: String = "dynamic",
        val statusBarCustomEnabled: Boolean = true,
        val statusBarStylePreset: String = "stock",
        val keyMapperEnabled: Boolean = true,
        val keyMapperVisualStyle: String = "bulge",
        val keyMapperRuleCount: Int = 0,
        val envHideEnabled: Boolean = true,
        val envHideMode: String = "standard",
        val externalDisplayDesktopEnabled: Boolean = false,
        val externalDisplayMode: String = "extend",
        val lockscreen: AuroraLockscreenContract.Config = AuroraLockscreenContract.Config(),
    ) {
        val prismThemePresetIndex: Int
            get() = PRISM_THEME_PRESETS.indexOf(prismThemePreset).let { if (it >= 0) it else 0 }

        val liquidGlassPresetIndex: Int
            get() = LIQUID_GLASS_PRESETS.indexOf(liquidGlassPreset).let { if (it >= 0) it else 1 }

        /**
         * Returns `-1` when an advanced Studio-only clock style (`editorial`, `vertical`) is
         * active so none of the 3 outer quick chips falsely highlights while the badge shows the
         * true active style.
         */
        val dynamicClockPresetIndex: Int
            get() = DYNAMIC_CLOCK_PRESETS.indexOf(dynamicClockPreset)

        val statusBarStyleIndex: Int
            get() = STATUSBAR_STYLE_PRESETS.indexOf(statusBarStylePreset).let { if (it >= 0) it else 0 }

        val keyMapperVisualStyleIndex: Int
            get() = KEYMAPPER_STYLE_PRESETS.indexOf(keyMapperVisualStyle).let { if (it >= 0) it else 0 }

        val envHideModeIndex: Int
            get() = ENV_HIDE_MODES.indexOf(envHideMode).let { if (it >= 0) it else 0 }

        val externalDisplayModeIndex: Int
            get() = EXTERNAL_DISPLAY_MODES.indexOf(externalDisplayMode).let { if (it >= 0) it else 1 }

        val lsLongPressEdit: Boolean get() = lockscreen.longPressEdit
        val lsWidgetsEnabled: Boolean get() = lockscreen.widgetsEnabled
        val lsWidgetsSlots: String get() = AuroraLockscreenContract.serializeSlots(lockscreen.widgetSlots)
        val lsWidgetsStyle: String get() = lockscreen.widgetsStyle
        val lsShortcutLeft: String get() = lockscreen.shortcutLeft
        val lsShortcutRight: String get() = lockscreen.shortcutRight
        val lsEdgeLightEnabled: Boolean get() = lockscreen.edgeLightEnabled
        val lsEdgeLightStyle: String get() = lockscreen.edgeLightStyle
        val lsEdgeLightColorMode: String get() = lockscreen.edgeLightColorMode
        val lsEdgeLightCustomColor: Int get() = lockscreen.edgeLightCustomColor
        val lsSignatureEnabled: Boolean get() = lockscreen.signatureEnabled
        val lsSignatureText: String get() = lockscreen.effectiveSignatureText
        val lsSignatureStyle: String get() = lockscreen.signatureStyle
        val lsSignaturePosition: String get() = lockscreen.signaturePosition
        val lsSignatureShowAod: Boolean get() = lockscreen.signatureShowAod
        val hasVisibleSignature: Boolean get() = lockscreen.hasVisibleSignature
        val activeLockscreenWidgetCount: Int
            get() = if (lockscreen.widgetsEnabled) lockscreen.widgetSlots.count { it != "none" } else 0
    }

    fun read(context: Context): State {
        val cr = context.contentResolver
        val keyConfig = runCatching { AuroraKeyMapperConfig.load(context) }
            .getOrDefault(AuroraKeyMapperConfig.RootConfig())
        val lsConfig = AuroraLockscreenContract.read(cr)
        return State(
            prismThemeEnabled = readBool(cr, KEY_PRISM_THEME_ENABLED, true),
            prismThemePreset = readString(cr, KEY_PRISM_THEME_PRESET, "md3-expressive"),
            liquidGlassEnabled = readBool(cr, KEY_LIQUID_GLASS_ENABLED, true),
            liquidGlassPreset = readString(cr, KEY_LIQUID_GLASS_PRESET, "standard"),
            dynamicClockEnabled = lsConfig.clockEnabled,
            dynamicClockPreset = lsConfig.clockStyle,
            statusBarCustomEnabled = readBool(cr, KEY_STATUSBAR_STYLE_ENABLED, true),
            statusBarStylePreset = readString(cr, KEY_STATUSBAR_STYLE_PRESET, "stock"),
            keyMapperEnabled = keyConfig.enabled,
            keyMapperVisualStyle = keyConfig.visual.style,
            keyMapperRuleCount = keyConfig.rules.count { it.enabled },
            envHideEnabled = readBool(cr, KEY_ENV_HIDE_ENABLED, true),
            envHideMode = readString(cr, KEY_ENV_HIDE_MODE, "standard"),
            externalDisplayDesktopEnabled = readBool(cr, KEY_EXTERNAL_DISPLAY_DESKTOP_ENABLED, false),
            externalDisplayMode = readString(cr, KEY_EXTERNAL_DISPLAY_MODE, "extend"),
            lockscreen = lsConfig,
        )
    }

    /**
     * Process-wide shared [StateFlow] backed by a unified [ContentObserver] over all Aurora
     * Settings and `aurora_ls_*` secure keys.
     */
    fun stateFlow(context: Context): StateFlow<State> {
        sharedStateFlow?.let { return it.asStateFlow() }
        synchronized(lock) {
            sharedStateFlow?.let { return it.asStateFlow() }
            val appContext = context.applicationContext
            val flow = MutableStateFlow(read(appContext))
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    flow.value = read(appContext)
                }
            }
            val cr = appContext.contentResolver
            OBSERVED_SECURE_KEYS.forEach { key ->
                runCatching {
                    cr.registerContentObserver(Settings.Secure.getUriFor(key), false, observer)
                }
            }
            sharedObserver = observer
            sharedStateFlow = flow
            return flow.asStateFlow()
        }
    }

    fun observe(context: Context): Flow<State> = callbackFlow {
        val appContext = context.applicationContext
        trySend(read(appContext))
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                val latest = read(appContext)
                sharedStateFlow?.value = latest
                trySend(latest)
            }
        }
        val cr = appContext.contentResolver
        OBSERVED_SECURE_KEYS.forEach { key ->
            runCatching {
                cr.registerContentObserver(Settings.Secure.getUriFor(key), false, observer)
            }
        }
        awaitClose {
            runCatching { cr.unregisterContentObserver(observer) }
        }
    }

    @Composable
    fun rememberState(): State {
        val context = LocalContext.current
        val flow = remember(context.applicationContext) { stateFlow(context.applicationContext) }
        val state by flow.collectAsState()
        return state
    }

    private fun refreshSharedFlow(context: Context) {
        sharedStateFlow?.value = read(context.applicationContext)
    }

    fun setPrismThemeEnabled(context: Context, enabled: Boolean) {
        writeBool(context, KEY_PRISM_THEME_ENABLED, enabled)
        broadcastPrismThemePreset(context, read(context).prismThemePreset, enabled)
        refreshSharedFlow(context)
    }

    fun setPrismThemePresetIndex(context: Context, index: Int) {
        val preset = PRISM_THEME_PRESETS.getOrElse(index) { PRISM_THEME_PRESETS.first() }
        writeString(context, KEY_PRISM_THEME_PRESET, preset)
        writeBool(context, KEY_PRISM_THEME_ENABLED, true)
        broadcastPrismThemePreset(context, preset, true)
        refreshSharedFlow(context)
    }

    fun setLiquidGlassEnabled(context: Context, enabled: Boolean) {
        writeBool(context, KEY_LIQUID_GLASS_ENABLED, enabled)
        refreshSharedFlow(context)
    }

    fun setLiquidGlassPresetIndex(context: Context, index: Int) {
        val preset = LIQUID_GLASS_PRESETS.getOrElse(index) { "standard" }
        writeString(context, KEY_LIQUID_GLASS_PRESET, preset)
        writeBool(context, KEY_LIQUID_GLASS_ENABLED, true)
        refreshSharedFlow(context)
    }

    fun setDynamicClockEnabled(context: Context, enabled: Boolean) {
        writeBool(context, KEY_DYNAMIC_CLOCK_ENABLED, enabled)
        refreshSharedFlow(context)
    }

    fun setDynamicClockPresetIndex(context: Context, index: Int) {
        val preset = DYNAMIC_CLOCK_PRESETS.getOrElse(index) { "dynamic" }
        writeString(context, KEY_DYNAMIC_CLOCK_PRESET, preset)
        writeBool(context, KEY_DYNAMIC_CLOCK_ENABLED, true)
        refreshSharedFlow(context)
    }

    // ---- Lockscreen Personalization Setters (aurora_ls_*) ----

    fun setLockscreenLongPressEdit(context: Context, enabled: Boolean) {
        AuroraLockscreenContract.writeBool(context, AuroraLockscreenContract.KEY_LONG_PRESS_EDIT, enabled)
        refreshSharedFlow(context)
    }

    fun setLockscreenWidgetsEnabled(context: Context, enabled: Boolean) {
        AuroraLockscreenContract.writeBool(context, AuroraLockscreenContract.KEY_WIDGETS_ENABLED, enabled)
        refreshSharedFlow(context)
    }

    fun setLockscreenWidgetsSlots(context: Context, slots: List<String>) {
        AuroraLockscreenContract.writeString(
            context,
            AuroraLockscreenContract.KEY_WIDGETS_SLOTS,
            AuroraLockscreenContract.serializeSlots(slots),
        )
        refreshSharedFlow(context)
    }

    fun setLockscreenWidgetsStyle(context: Context, style: String) {
        AuroraLockscreenContract.writeString(context, AuroraLockscreenContract.KEY_WIDGETS_STYLE, style)
        refreshSharedFlow(context)
    }

    fun setLockscreenShortcutLeft(context: Context, actionId: String) {
        AuroraLockscreenContract.writeString(context, AuroraLockscreenContract.KEY_SHORTCUT_LEFT, actionId)
        refreshSharedFlow(context)
    }

    fun setLockscreenShortcutRight(context: Context, actionId: String) {
        AuroraLockscreenContract.writeString(context, AuroraLockscreenContract.KEY_SHORTCUT_RIGHT, actionId)
        refreshSharedFlow(context)
    }

    fun setLockscreenEdgeLightEnabled(context: Context, enabled: Boolean) {
        AuroraLockscreenContract.writeBool(context, AuroraLockscreenContract.KEY_EDGE_LIGHT_ENABLED, enabled)
        refreshSharedFlow(context)
    }

    fun setLockscreenEdgeLightStyle(context: Context, style: String) {
        AuroraLockscreenContract.writeString(context, AuroraLockscreenContract.KEY_EDGE_LIGHT_STYLE, style)
        refreshSharedFlow(context)
    }

    fun setLockscreenEdgeLightColorMode(context: Context, mode: String) {
        AuroraLockscreenContract.writeString(context, AuroraLockscreenContract.KEY_EDGE_LIGHT_COLOR_MODE, mode)
        refreshSharedFlow(context)
    }

    fun setLockscreenEdgeLightCustomColor(context: Context, argb: Int) {
        AuroraLockscreenContract.writeInt(context, AuroraLockscreenContract.KEY_EDGE_LIGHT_CUSTOM_COLOR, argb)
        refreshSharedFlow(context)
    }

    fun setLockscreenSignatureEnabled(context: Context, enabled: Boolean) {
        AuroraLockscreenContract.writeBool(context, AuroraLockscreenContract.KEY_SIGNATURE_ENABLED, enabled)
        refreshSharedFlow(context)
    }

    fun setLockscreenSignatureText(context: Context, text: String) {
        val sanitized = AuroraLockscreenContract.sanitizeSignature(text)
        AuroraLockscreenContract.writeString(context, AuroraLockscreenContract.KEY_SIGNATURE_TEXT, sanitized)
        if (sanitized.isNotEmpty()) {
            AuroraLockscreenContract.writeBool(context, AuroraLockscreenContract.KEY_SIGNATURE_ENABLED, true)
        }
        refreshSharedFlow(context)
    }

    fun setLockscreenSignatureStyle(context: Context, style: String) {
        AuroraLockscreenContract.writeString(context, AuroraLockscreenContract.KEY_SIGNATURE_STYLE, style)
        refreshSharedFlow(context)
    }

    fun setLockscreenSignaturePosition(context: Context, position: String) {
        AuroraLockscreenContract.writeString(context, AuroraLockscreenContract.KEY_SIGNATURE_POSITION, position)
        refreshSharedFlow(context)
    }

    fun setLockscreenSignatureShowAod(context: Context, showAod: Boolean) {
        AuroraLockscreenContract.writeBool(context, AuroraLockscreenContract.KEY_SIGNATURE_SHOW_AOD, showAod)
        refreshSharedFlow(context)
    }

    fun setStatusBarCustomEnabled(context: Context, enabled: Boolean) {
        writeBool(context, KEY_STATUSBAR_STYLE_ENABLED, enabled)
        refreshSharedFlow(context)
    }

    fun setStatusBarStyleIndex(context: Context, index: Int) {
        val preset = STATUSBAR_STYLE_PRESETS.getOrElse(index) { "stock" }
        writeString(context, KEY_STATUSBAR_STYLE_PRESET, preset)
        writeBool(context, KEY_STATUSBAR_STYLE_ENABLED, true)
        refreshSharedFlow(context)
    }

    fun setKeyMapperEnabled(context: Context, enabled: Boolean) {
        runCatching {
            val cfg = AuroraKeyMapperConfig.load(context)
            cfg.enabled = enabled
            AuroraKeyMapperConfig.save(context, cfg)
        }
        refreshSharedFlow(context)
    }

    fun setKeyMapperVisualStyleIndex(context: Context, index: Int) {
        val style = KEYMAPPER_STYLE_PRESETS.getOrElse(index) { "bulge" }
        runCatching {
            val cfg = AuroraKeyMapperConfig.load(context)
            cfg.visual.enabled = true
            cfg.visual.style = style
            AuroraKeyMapperConfig.save(context, cfg)
        }
        refreshSharedFlow(context)
    }

    fun setEnvHideEnabled(context: Context, enabled: Boolean) {
        writeBool(context, KEY_ENV_HIDE_ENABLED, enabled)
        refreshSharedFlow(context)
    }

    fun setEnvHideModeIndex(context: Context, index: Int) {
        val mode = ENV_HIDE_MODES.getOrElse(index) { "standard" }
        writeString(context, KEY_ENV_HIDE_MODE, mode)
        writeBool(context, KEY_ENV_HIDE_ENABLED, true)
        refreshSharedFlow(context)
    }

    fun setExternalDisplayDesktopEnabled(context: Context, enabled: Boolean) {
        writeBool(context, KEY_EXTERNAL_DISPLAY_DESKTOP_ENABLED, enabled)
        refreshSharedFlow(context)
    }

    fun setExternalDisplayModeIndex(context: Context, index: Int) {
        val mode = EXTERNAL_DISPLAY_MODES.getOrElse(index) { "extend" }
        writeString(context, KEY_EXTERNAL_DISPLAY_MODE, mode)
        writeBool(context, KEY_EXTERNAL_DISPLAY_DESKTOP_ENABLED, mode == "desktop")
        refreshSharedFlow(context)
    }

    // ---- Advanced Page Launchers ----

    fun openPrismThemeAdvanced(context: Context, fallback: () -> Unit) {
        val studioIntent = Intent("org.auroraaosp.action.PRISM_STUDIO")
        if (tryStartActivity(context, studioIntent)) return
        val pkgLaunch = context.packageManager.getLaunchIntentForPackage("org.prismengine.studio")
        if (pkgLaunch != null && tryStartActivity(context, pkgLaunch)) return
        fallback()
    }

    fun openLiquidGlassAdvanced(context: Context, fallback: () -> Unit) {
        if (tryStartActivity(context, Intent("org.auroraaosp.action.LIQUID_GLASS_SETTINGS"))) return
        fallback()
    }

    /**
     * Routes the Dynamic Clock / Lockscreen Personalization card's advanced entry preferentially
     * to the decoupled [AuroraLockscreenContract.ACTION_LOCKSCREEN_STUDIO] activity, falling back
     * gracefully to `AuroraAliveSettings` or `uwuSettingsExt` when Prism Studio is absent.
     */
    fun openLockscreenStudio(context: Context, fallback: () -> Unit) {
        val studioIntent = AuroraLockscreenContract.createStudioIntent()
        if (tryStartActivity(context, studioIntent)) return
        val aliveLaunched = runCatching {
            SubSettingLauncher(context)
                .setDestination("com.android.settings.display.AuroraAliveSettings")
                .setSourceMetricsCategory(SettingsEnums.SETTINGS_HOMEPAGE)
                .launch()
            true
        }.getOrDefault(false)
        if (aliveLaunched) return
        val uwuFallback = context.packageManager.getLaunchIntentForPackage("org.uwuaosp.settingsext")
        if (uwuFallback != null && tryStartActivity(context, uwuFallback)) return
        fallback()
    }

    fun openDynamicClockAdvanced(context: Context, fallback: () -> Unit) {
        openLockscreenStudio(context, fallback)
    }

    fun openStatusBarAdvanced(context: Context, fallback: () -> Unit) {
        if (tryStartActivity(context, Intent("org.auroraaosp.action.STATUSBAR_SETTINGS"))) return
        fallback()
    }

    fun openKeyMapperAdvanced(context: Context) {
        runCatching {
            SubSettingLauncher(context)
                .setDestination(AuroraKeyMapperSettings::class.java.name)
                .setTitleRes(R.string.aurora_keymapper_title)
                .setSourceMetricsCategory(SettingsEnums.SETTINGS_HOMEPAGE)
                .launch()
        }
    }

    fun openKeyFeedbackLabAdvanced(context: Context) {
        runCatching {
            SubSettingLauncher(context)
                .setDestination(AuroraKeyFeedbackLabFragment::class.java.name)
                .setTitleRes(R.string.aurora_keymapper_lab_title)
                .setSourceMetricsCategory(SettingsEnums.SETTINGS_HOMEPAGE)
                .launch()
        }
    }

    fun openEnvHideAdvanced(context: Context, fallback: () -> Unit) {
        val spoofIntent = Intent("org.auroraaosp.action.ENV_HIDE_SPOOF_HUB").apply {
            component = ComponentName(
                "org.uwuaosp.settingsext",
                "org.uwuaosp.settingsext.attestation.AuroraSpoofHubActivity",
            )
        }
        if (tryStartActivity(context, spoofIntent)) return
        fallback()
    }

    fun openExternalDisplayAdvanced(context: Context, fallback: () -> Unit) {
        if (tryStartActivity(context, Intent("android.settings.EXTERNAL_DISPLAY_SETTINGS"))) return
        fallback()
    }

    private fun tryStartActivity(context: Context, intent: Intent): Boolean =
        runCatching {
            if (intent.resolveActivity(context.packageManager) == null) return false
            context.startActivity(intent)
            true
        }.getOrDefault(false)

    private fun broadcastPrismThemePreset(context: Context, preset: String, enabled: Boolean) {
        runCatching {
            context.sendBroadcast(
                Intent(ACTION_PRISM_THEME_PRESET_CHANGED)
                    .putExtra("preset", preset)
                    .putExtra("enabled", enabled),
            )
        }
    }

    private fun readBool(
        cr: android.content.ContentResolver,
        key: String,
        default: Boolean,
    ): Boolean = runCatching {
        Settings.Secure.getInt(cr, key, if (default) 1 else 0) != 0
    }.getOrDefault(default)

    private fun readString(
        cr: android.content.ContentResolver,
        key: String,
        default: String,
    ): String = runCatching {
        Settings.Secure.getString(cr, key)?.takeIf { it.isNotBlank() } ?: default
    }.getOrDefault(default)

    private fun writeBool(context: Context, key: String, value: Boolean) {
        runCatching {
            Settings.Secure.putInt(context.contentResolver, key, if (value) 1 else 0)
        }
    }

    private fun writeString(context: Context, key: String, value: String) {
        runCatching {
            Settings.Secure.putString(context.contentResolver, key, value)
        }
    }
}
