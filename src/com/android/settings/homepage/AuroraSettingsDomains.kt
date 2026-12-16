// SPDX-License-Identifier: Apache-2.0
package com.android.settings.homepage

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceFragmentCompat
import com.android.settings.R
import com.android.settings.aurora.AuroraSettingsSyncStore
import com.android.settings.homepage.PrismPreferenceScreenBridge.CapturedPreferenceItem
import org.prismengine.core.CollectionRole
import org.prismengine.core.LocalPrismAppearance
import org.prismengine.core.NodeLabel
import org.prismengine.core.PrismCollection
import org.prismengine.core.PrismNode
import org.prismengine.core.PrismProgressiveCard

/**
 * 6-domain Settings Information Architecture & cross-page progressive-disclosure cards:
 *
 * 1. Connectivity & Devices (连接与设备)
 * 2. Appearance & Prism Personalization (外观与 Prism 个性化)
 * 3. Display & Interaction (显示与交互)
 * 4. Apps & Notifications (应用与通知)
 * 5. Privacy, Security & Environment (隐私安全与环境)
 * 6. System & Device (系统与设备)
 */
internal object AuroraSettingsDomains {

    enum class Domain(val id: String, val titleRes: Int) {
        CONNECTIVITY("domain-connectivity", R.string.aurora_domain_connectivity),
        APPEARANCE("domain-appearance", R.string.aurora_domain_appearance),
        DISPLAY_INTERACTION("domain-display-interaction", R.string.aurora_domain_display_interaction),
        APPS_NOTIFICATIONS("domain-apps-notifications", R.string.aurora_domain_apps_notifications),
        PRIVACY_ENVIRONMENT("domain-privacy-environment", R.string.aurora_domain_privacy_env),
        SYSTEM_DEVICE("domain-system-device", R.string.aurora_domain_system_device),
    }

    private val exactDomainMap: Map<String, Domain> = mapOf(
        // 1. Connectivity & Devices
        "top_level_network" to Domain.CONNECTIVITY,
        "top_level_connected_devices" to Domain.CONNECTIVITY,
        "top_level_bluetooth" to Domain.CONNECTIVITY,
        "top_level_external_display" to Domain.CONNECTIVITY,
        // 2. Appearance & Prism Personalization
        "top_level_aurora_settings" to Domain.APPEARANCE,
        "top_level_wallpaper" to Domain.APPEARANCE,
        "top_level_uwu_settings_ext" to Domain.APPEARANCE,
        // 3. Display & Interaction
        "top_level_display" to Domain.DISPLAY_INTERACTION,
        "top_level_sound" to Domain.DISPLAY_INTERACTION,
        "top_level_accessibility" to Domain.DISPLAY_INTERACTION,
        "top_level_communal" to Domain.DISPLAY_INTERACTION,
        // 4. Apps & Notifications
        "top_level_apps" to Domain.APPS_NOTIFICATIONS,
        "top_level_notifications" to Domain.APPS_NOTIFICATIONS,
        "top_level_priority_modes" to Domain.APPS_NOTIFICATIONS,
        // 5. Privacy, Security & Environment
        "top_level_security" to Domain.PRIVACY_ENVIRONMENT,
        "top_level_privacy" to Domain.PRIVACY_ENVIRONMENT,
        "top_level_safety_center" to Domain.PRIVACY_ENVIRONMENT,
        "top_level_location" to Domain.PRIVACY_ENVIRONMENT,
        "top_level_emergency" to Domain.PRIVACY_ENVIRONMENT,
        "top_level_accounts" to Domain.PRIVACY_ENVIRONMENT,
        "top_level_accounts_and_backup" to Domain.PRIVACY_ENVIRONMENT,
        "top_level_supervision" to Domain.PRIVACY_ENVIRONMENT,
        "top_level_wellbeing" to Domain.PRIVACY_ENVIRONMENT,
        // 6. System & Device
        "top_level_battery" to Domain.SYSTEM_DEVICE,
        "top_level_storage" to Domain.SYSTEM_DEVICE,
        "top_level_system" to Domain.SYSTEM_DEVICE,
        "top_level_about_device" to Domain.SYSTEM_DEVICE,
        "top_level_support" to Domain.SYSTEM_DEVICE,
        "top_level_google" to Domain.SYSTEM_DEVICE,
    )

    fun classify(item: CapturedPreferenceItem): Domain {
        exactDomainMap[item.key]?.let { return it }
        val k = item.key.lowercase()
        return when {
            k.contains("network") || k.contains("wifi") || k.contains("bluetooth") ||
                k.contains("connected") || k.contains("nfc") -> Domain.CONNECTIVITY
            k.contains("prism") || k.contains("wallpaper") || k.contains("theme") ||
                k.contains("aurora") || k.contains("uwu") -> Domain.APPEARANCE
            k.contains("display") || k.contains("sound") || k.contains("haptic") ||
                k.contains("gesture") || k.contains("keymapper") ||
                k.contains("accessibility") -> Domain.DISPLAY_INTERACTION
            k.contains("app") || k.contains("notif") || k.contains("mode") ||
                k.contains("zen") -> Domain.APPS_NOTIFICATIONS
            k.contains("security") || k.contains("privacy") || k.contains("safety") ||
                k.contains("location") || k.contains("account") || k.contains("spoof") ||
                k.contains("env_hide") -> Domain.PRIVACY_ENVIRONMENT
            else -> Domain.SYSTEM_DEVICE
        }
    }

    /**
     * Organizes all top-level preferences into the 6 Aurora Settings domains, embedding
     * cross-page synchronized progressive-disclosure cards in their corresponding domains.
     */
    fun buildSixDomainCollections(
        context: Context,
        fragment: PreferenceFragmentCompat,
        allItems: List<CapturedPreferenceItem>,
        itemsByKey: Map<String, CapturedPreferenceItem>,
        syncState: AuroraSettingsSyncStore.State,
        isTileGrid: Boolean,
    ): List<PrismCollection> {
        val grouped = Domain.entries.associateWith { mutableListOf<CapturedPreferenceItem>() }
        allItems.forEach { item ->
            grouped.getValue(classify(item)).add(item)
        }
        val triggerItem: (CapturedPreferenceItem) -> Unit = { item ->
            PrismPreferenceScreenBridge.triggerPreference(fragment, item.preference)
        }
        val triggerKey: (String) -> Unit = { key ->
            itemsByKey[key]?.let(triggerItem)
        }

        val collections = mutableListOf<PrismCollection>()
        Domain.entries.forEach { domain ->
            val domainItems = grouped.getValue(domain)
            val nodes = mutableListOf<PrismNode>()

            // Inject outer simple progressive-disclosure cards synced via AuroraSettingsSyncStore
            if (!isTileGrid) {
                val deckNode = buildDomainQuickDeckNode(
                    context = context,
                    domain = domain,
                    syncState = syncState,
                    triggerKey = triggerKey,
                )
                if (deckNode != null) {
                    nodes += deckNode
                }
            }

            domainItems.forEach { item ->
                nodes += PrismPreferenceScreenBridge.toPrismNode(
                    fragment = fragment,
                    item = item,
                    iconSizeDp = if (isTileGrid) 34 else 40,
                )
            }

            if (nodes.isNotEmpty()) {
                collections += PrismCollection(
                    id = domain.id,
                    title = context.getString(domain.titleRes),
                    nodes = nodes,
                    role = CollectionRole.PrimaryControls,
                )
            }
        }
        return collections
    }

    /**
     * Builds the unified 6-card progressive-disclosure control deck for the Aurora Hub tab
     * (Prism Theme, Liquid Glass, Dynamic Clock & Lockscreen Studio, Status Bar Style, KeyMapper,
     * Environment Hide), all bound to [AuroraSettingsSyncStore] so changes reflect instantaneously
     * across domains.
     */
    fun buildAuroraHubProgressiveCollection(
        context: Context,
        itemsByKey: Map<String, CapturedPreferenceItem>,
        fragment: PreferenceFragmentCompat,
        syncState: AuroraSettingsSyncStore.State,
    ): PrismCollection {
        val triggerKey: (String) -> Unit = { key ->
            itemsByKey[key]?.let { PrismPreferenceScreenBridge.triggerPreference(fragment, it.preference) }
        }
        return PrismCollection(
            id = "aurora-progressive-controls",
            title = context.getString(R.string.aurora_pc_deck_title),
            nodes = listOf(
                PrismNode.Custom(
                    label = NodeLabel(
                        id = "aurora-hub-progressive-deck",
                        title = context.getString(R.string.aurora_pc_deck_title),
                    ),
                ) {
                    AuroraProgressiveControlDeck(
                        context = context,
                        syncState = syncState,
                        cards = listOf(
                            ControlCardKind.PRISM_THEME,
                            ControlCardKind.LIQUID_GLASS,
                            ControlCardKind.DYNAMIC_CLOCK,
                            ControlCardKind.STATUSBAR_STYLE,
                            ControlCardKind.KEYMAPPER,
                            ControlCardKind.ENV_HIDE,
                        ),
                        triggerKey = triggerKey,
                    )
                },
            ),
            role = CollectionRole.PrimaryControls,
        )
    }

    private enum class ControlCardKind {
        PRISM_THEME,
        LIQUID_GLASS,
        DYNAMIC_CLOCK,
        STATUSBAR_STYLE,
        KEYMAPPER,
        ENV_HIDE,
        EXTERNAL_DISPLAY,
    }

    private fun buildDomainQuickDeckNode(
        context: Context,
        domain: Domain,
        syncState: AuroraSettingsSyncStore.State,
        triggerKey: (String) -> Unit,
    ): PrismNode.Custom? {
        // Cross-page multi-entry synchronized linkage:
        // - Connectivity: External Display
        // - Appearance: Prism Theme, Liquid Glass, Dynamic Clock / Lockscreen Studio, Status Bar Style
        // - Display & Interaction: Liquid Glass, Dynamic Clock / Lockscreen Studio, Status Bar Style, KeyMapper & Haptics, External Display
        // - Privacy & Environment: Environment Hide
        // - System & Device: KeyMapper, Environment Hide
        val kinds = when (domain) {
            Domain.CONNECTIVITY -> listOf(ControlCardKind.EXTERNAL_DISPLAY)
            Domain.APPEARANCE -> listOf(
                ControlCardKind.PRISM_THEME,
                ControlCardKind.LIQUID_GLASS,
                ControlCardKind.DYNAMIC_CLOCK,
                ControlCardKind.STATUSBAR_STYLE,
            )
            Domain.DISPLAY_INTERACTION -> listOf(
                ControlCardKind.LIQUID_GLASS,
                ControlCardKind.DYNAMIC_CLOCK,
                ControlCardKind.STATUSBAR_STYLE,
                ControlCardKind.KEYMAPPER,
                ControlCardKind.EXTERNAL_DISPLAY,
            )
            Domain.APPS_NOTIFICATIONS -> emptyList()
            Domain.PRIVACY_ENVIRONMENT -> listOf(ControlCardKind.ENV_HIDE)
            Domain.SYSTEM_DEVICE -> listOf(ControlCardKind.KEYMAPPER, ControlCardKind.ENV_HIDE)
        }
        if (kinds.isEmpty()) return null
        return PrismNode.Custom(
            label = NodeLabel(
                id = "${domain.id}-quick-controls",
                title = context.getString(domain.titleRes),
            ),
        ) {
            AuroraProgressiveControlDeck(
                context = context,
                syncState = syncState,
                cards = kinds,
                triggerKey = triggerKey,
            )
        }
    }

    @Composable
    private fun AuroraProgressiveControlDeck(
        context: Context,
        syncState: AuroraSettingsSyncStore.State,
        cards: List<ControlCardKind>,
        triggerKey: (String) -> Unit,
    ) {
        val gap = LocalPrismAppearance.current.gap.coerceAtLeast(10f).dp
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            cards.forEach { kind ->
                when (kind) {
                    ControlCardKind.PRISM_THEME -> {
                        val presets = listOf(
                            stringResource(R.string.aurora_pc_prism_preset_md3e),
                            stringResource(R.string.aurora_pc_prism_preset_glass),
                            stringResource(R.string.aurora_pc_prism_preset_metro),
                        )
                        PrismProgressiveCard(
                            title = stringResource(R.string.aurora_pc_prism_title),
                            subtitle = stringResource(R.string.aurora_pc_prism_subtitle),
                            summaryBadge = presets.getOrNull(syncState.prismThemePresetIndex),
                            iconToken = "✦",
                            checked = syncState.prismThemeEnabled,
                            onCheckedChange = { AuroraSettingsSyncStore.setPrismThemeEnabled(context, it) },
                            presets = presets,
                            selectedPresetIndex = syncState.prismThemePresetIndex,
                            onSelectPreset = { AuroraSettingsSyncStore.setPrismThemePresetIndex(context, it) },
                            onOpenAdvanced = {
                                AuroraSettingsSyncStore.openPrismThemeAdvanced(context) {
                                    triggerKey("top_level_aurora_settings")
                                }
                            },
                        )
                    }

                    ControlCardKind.LIQUID_GLASS -> {
                        val presets = listOf(
                            stringResource(R.string.aurora_pc_glass_preset_soft),
                            stringResource(R.string.aurora_pc_glass_preset_standard),
                            stringResource(R.string.aurora_pc_glass_preset_clear),
                        )
                        PrismProgressiveCard(
                            title = stringResource(R.string.aurora_pc_glass_title),
                            subtitle = stringResource(R.string.aurora_pc_glass_subtitle),
                            summaryBadge = if (syncState.liquidGlassEnabled) {
                                presets.getOrNull(syncState.liquidGlassPresetIndex)
                            } else {
                                stringResource(R.string.aurora_pc_state_off)
                            },
                            iconToken = "◫",
                            checked = syncState.liquidGlassEnabled,
                            onCheckedChange = { AuroraSettingsSyncStore.setLiquidGlassEnabled(context, it) },
                            presets = presets,
                            selectedPresetIndex = syncState.liquidGlassPresetIndex,
                            onSelectPreset = { AuroraSettingsSyncStore.setLiquidGlassPresetIndex(context, it) },
                            onOpenAdvanced = {
                                AuroraSettingsSyncStore.openLiquidGlassAdvanced(context) {
                                    triggerKey("top_level_aurora_settings")
                                }
                            },
                        )
                    }

                    ControlCardKind.DYNAMIC_CLOCK -> {
                        val presets = listOf(
                            stringResource(R.string.aurora_pc_clock_preset_minimal),
                            stringResource(R.string.aurora_pc_clock_preset_dynamic),
                            stringResource(R.string.aurora_pc_clock_preset_bold),
                        )
                        val activeClockBadge = if (!syncState.dynamicClockEnabled) {
                            stringResource(R.string.aurora_pc_state_off)
                        } else {
                            when (syncState.dynamicClockPreset) {
                                "minimal" -> stringResource(R.string.aurora_pc_clock_preset_minimal)
                                "bold" -> stringResource(R.string.aurora_pc_clock_preset_bold)
                                "editorial" -> stringResource(R.string.aurora_pc_clock_preset_editorial)
                                "vertical" -> stringResource(R.string.aurora_pc_clock_preset_vertical)
                                else -> stringResource(R.string.aurora_pc_clock_preset_dynamic)
                            }
                        }
                        val baseSubtitle = stringResource(R.string.aurora_pc_clock_subtitle)
                        val widgetsText = if (syncState.activeLockscreenWidgetCount > 0) {
                            stringResource(
                                R.string.aurora_pc_ls_widgets_badge,
                                syncState.activeLockscreenWidgetCount,
                            )
                        } else null
                        val edgeLightText = if (syncState.lsEdgeLightEnabled) {
                            stringResource(R.string.aurora_pc_ls_edge_light_badge)
                        } else null
                        val signatureText = if (syncState.hasVisibleSignature) {
                            val snippet = syncState.lsSignatureText.replace('\n', ' ').let { s ->
                                if (s.length > 14) "${s.take(14)}…" else s
                            }
                            stringResource(R.string.aurora_pc_ls_signature_badge, snippet)
                        } else null
                        val liveDetail = listOfNotNull(widgetsText, edgeLightText, signatureText)
                            .joinToString(" · ")
                        val effectiveSubtitle = if (liveDetail.isNotEmpty()) {
                            "$baseSubtitle · $liveDetail"
                        } else {
                            baseSubtitle
                        }
                        PrismProgressiveCard(
                            title = stringResource(R.string.aurora_pc_clock_title),
                            subtitle = effectiveSubtitle,
                            summaryBadge = activeClockBadge,
                            iconToken = "ⓘ",
                            checked = syncState.dynamicClockEnabled,
                            onCheckedChange = { AuroraSettingsSyncStore.setDynamicClockEnabled(context, it) },
                            presets = presets,
                            selectedPresetIndex = syncState.dynamicClockPresetIndex,
                            onSelectPreset = { AuroraSettingsSyncStore.setDynamicClockPresetIndex(context, it) },
                            onOpenAdvanced = {
                                AuroraSettingsSyncStore.openLockscreenStudio(context) {
                                    triggerKey("top_level_wallpaper")
                                }
                            },
                        )
                    }

                    ControlCardKind.STATUSBAR_STYLE -> {
                        val presets = listOf(
                            stringResource(R.string.aurora_pc_statusbar_preset_stock),
                            stringResource(R.string.aurora_pc_statusbar_preset_smartisan),
                            stringResource(R.string.aurora_pc_statusbar_preset_win10),
                        )
                        PrismProgressiveCard(
                            title = stringResource(R.string.aurora_pc_statusbar_title),
                            subtitle = stringResource(R.string.aurora_pc_statusbar_subtitle),
                            summaryBadge = if (syncState.statusBarCustomEnabled) {
                                presets.getOrNull(syncState.statusBarStyleIndex)
                            } else {
                                stringResource(R.string.aurora_pc_state_off)
                            },
                            iconToken = "≡",
                            checked = syncState.statusBarCustomEnabled,
                            onCheckedChange = { AuroraSettingsSyncStore.setStatusBarCustomEnabled(context, it) },
                            presets = presets,
                            selectedPresetIndex = syncState.statusBarStyleIndex,
                            onSelectPreset = { AuroraSettingsSyncStore.setStatusBarStyleIndex(context, it) },
                            onOpenAdvanced = {
                                AuroraSettingsSyncStore.openStatusBarAdvanced(context) {
                                    triggerKey("top_level_display")
                                }
                            },
                        )
                    }

                    ControlCardKind.KEYMAPPER -> {
                        val presets = listOf(
                            stringResource(R.string.aurora_pc_keymapper_preset_bulge),
                            stringResource(R.string.aurora_pc_keymapper_preset_prism),
                            stringResource(R.string.aurora_pc_keymapper_preset_lightbar),
                        )
                        PrismProgressiveCard(
                            title = stringResource(R.string.aurora_pc_keymapper_title),
                            subtitle = stringResource(
                                R.string.aurora_pc_keymapper_subtitle,
                                syncState.keyMapperRuleCount,
                            ),
                            summaryBadge = if (syncState.keyMapperEnabled) {
                                presets.getOrNull(syncState.keyMapperVisualStyleIndex)
                            } else {
                                stringResource(R.string.aurora_pc_state_off)
                            },
                            iconToken = "✦",
                            checked = syncState.keyMapperEnabled,
                            onCheckedChange = { AuroraSettingsSyncStore.setKeyMapperEnabled(context, it) },
                            presets = presets,
                            selectedPresetIndex = syncState.keyMapperVisualStyleIndex,
                            onSelectPreset = { AuroraSettingsSyncStore.setKeyMapperVisualStyleIndex(context, it) },
                            onOpenAdvanced = {
                                AuroraSettingsSyncStore.openKeyMapperAdvanced(context)
                            },
                        )
                    }

                    ControlCardKind.ENV_HIDE -> {
                        val presets = listOf(
                            stringResource(R.string.aurora_pc_envhide_preset_standard),
                            stringResource(R.string.aurora_pc_envhide_preset_strict),
                            stringResource(R.string.aurora_pc_envhide_preset_allowlist),
                        )
                        PrismProgressiveCard(
                            title = stringResource(R.string.aurora_pc_envhide_title),
                            subtitle = stringResource(R.string.aurora_pc_envhide_subtitle),
                            summaryBadge = if (syncState.envHideEnabled) {
                                presets.getOrNull(syncState.envHideModeIndex)
                            } else {
                                stringResource(R.string.aurora_pc_state_off)
                            },
                            iconToken = "ⓘ",
                            checked = syncState.envHideEnabled,
                            onCheckedChange = { AuroraSettingsSyncStore.setEnvHideEnabled(context, it) },
                            presets = presets,
                            selectedPresetIndex = syncState.envHideModeIndex,
                            onSelectPreset = { AuroraSettingsSyncStore.setEnvHideModeIndex(context, it) },
                            onOpenAdvanced = {
                                AuroraSettingsSyncStore.openEnvHideAdvanced(context) {
                                    triggerKey("top_level_security")
                                }
                            },
                        )
                    }

                    ControlCardKind.EXTERNAL_DISPLAY -> {
                        val presets = listOf(
                            stringResource(R.string.aurora_pc_extdisp_preset_mirror),
                            stringResource(R.string.aurora_pc_extdisp_preset_extend),
                            stringResource(R.string.aurora_pc_extdisp_preset_desktop),
                        )
                        PrismProgressiveCard(
                            title = stringResource(R.string.aurora_pc_extdisp_title),
                            subtitle = stringResource(R.string.aurora_pc_extdisp_subtitle),
                            summaryBadge = presets.getOrNull(syncState.externalDisplayModeIndex),
                            iconToken = "◫",
                            checked = syncState.externalDisplayDesktopEnabled,
                            onCheckedChange = {
                                AuroraSettingsSyncStore.setExternalDisplayDesktopEnabled(context, it)
                            },
                            presets = presets,
                            selectedPresetIndex = syncState.externalDisplayModeIndex,
                            onSelectPreset = { AuroraSettingsSyncStore.setExternalDisplayModeIndex(context, it) },
                            onOpenAdvanced = {
                                AuroraSettingsSyncStore.openExternalDisplayAdvanced(context) {
                                    triggerKey("top_level_connected_devices")
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
