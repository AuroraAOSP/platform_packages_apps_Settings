// SPDX-License-Identifier: Apache-2.0
package com.android.settings.homepage

import android.provider.Settings
import android.text.format.Formatter
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.android.settings.R
import com.android.settingslib.spa.framework.theme.SettingsTheme
import org.prismengine.core.BaselineMd3eArchetype
import org.prismengine.core.CollectionRole
import org.prismengine.core.CollectionTopology
import org.prismengine.core.ControlStyle
import org.prismengine.core.NodeLabel
import org.prismengine.core.PrismArchetype
import org.prismengine.core.PrismCollection
import org.prismengine.core.PrismHost
import org.prismengine.core.PrismNode
import org.prismengine.core.PrismSection
import org.prismengine.core.PrismShell
import org.prismengine.core.ShellTopology
import org.prismengine.runtime.PackSnapshot
import org.prismengine.runtime.PrismThemePublication
import org.prismengine.runtime.archetype

/**
 * Unified Compose & PrismEngine host for the Settings homepage.
 *
 * - When a non-MD3E topology `.prism` theme pack (e.g. Win10 Mobile) or
 *   `Settings.Secure.prism_settings_force_host=1` is active, projects the 4 FreeFlow sections
 *   (Home / All Settings / Aurora / Device) into a multi-section headless [PrismShell] rendered
 *   by [PrismHost].
 * - When the default MD3E baseline is active and `aurora_settings_freeflow_enabled` is enabled
 *   (default `1`), renders the native Jetpack Compose [AuroraFreeFlowHomepage] with its floating
 *   bottom navigation bar, Hero Carousel, editable multi-size card grid, Aurora Hub, and Device
 *   overview wrapped in [SettingsTheme] (inheriting live Prism theme tokens).
 * - When `aurora_settings_freeflow_enabled` is `0` under the default MD3E baseline, this overlay
 *   stays [View.GONE] so the stock XML [TopLevelSettings] homepage renders untouched.
 */
object PrismTopLevelHomepageHost {

    private const val SECURE_FREEFLOW_ENABLED = "aurora_settings_freeflow_enabled"
    private const val SECURE_FORCE_HOST = "prism_settings_force_host"

    @JvmStatic
    fun attach(
        activity: SettingsHomepageActivity,
        container: ViewGroup,
        mainFragmentProvider: () -> TopLevelSettings?,
    ) {
        val composeView = ComposeView(activity).apply {
            visibility = View.GONE
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        }
        container.addView(
            composeView,
            ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        composeView.setContent {
            PrismTopLevelOverlay(
                activity = activity,
                composeView = composeView,
                mainFragmentProvider = mainFragmentProvider,
            )
        }
    }

    internal fun isFreeFlowEnabled(activity: SettingsHomepageActivity): Boolean =
        runCatching {
            Settings.Secure.getInt(activity.contentResolver, SECURE_FREEFLOW_ENABLED, 1) != 0
        }.getOrDefault(true)

    internal fun isForcePrismHostEnabled(activity: SettingsHomepageActivity): Boolean =
        runCatching {
            Settings.Secure.getInt(activity.contentResolver, SECURE_FORCE_HOST, 0) != 0
        }.getOrDefault(false)
}

private fun shouldTakeOverHomepage(
    archetype: PrismArchetype,
    packId: String?,
    forceHost: Boolean,
): Boolean {
    if (forceHost) return true
    if (archetype === BaselineMd3eArchetype) return false
    if (packId != null && packId != BaselineMd3eArchetype.ID) return true
    val recipe = archetype.recipe
    return (recipe.shell != ShellTopology.BottomBar && recipe.shell != ShellTopology.FloatingCapsule) ||
        recipe.collection != CollectionTopology.GroupedCards ||
        recipe.controls != ControlStyle.Expressive
}

@Composable
private fun PrismTopLevelOverlay(
    activity: SettingsHomepageActivity,
    composeView: ComposeView,
    mainFragmentProvider: () -> TopLevelSettings?,
) {
    val updates = remember(activity.applicationContext) {
        PrismThemePublication.observe(activity.applicationContext)
    }
    val snapshot by updates.collectAsState(initial = PackSnapshot())
    val archetype = remember(snapshot, activity.packageName) {
        runCatching { snapshot.archetype(activity.packageName) }.getOrDefault(BaselineMd3eArchetype)
    }

    var refreshTick by remember { mutableIntStateOf(0) }
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME || event == Lifecycle.Event.ON_START) {
                refreshTick++
            }
        }
        val fmCallback = object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentResumed(fm: FragmentManager, f: Fragment) {
                if (f is TopLevelSettings) refreshTick++
            }
        }
        activity.lifecycle.addObserver(observer)
        activity.supportFragmentManager.registerFragmentLifecycleCallbacks(fmCallback, false)
        onDispose {
            activity.lifecycle.removeObserver(observer)
            activity.supportFragmentManager.unregisterFragmentLifecycleCallbacks(fmCallback)
        }
    }

    val forceHost = remember(refreshTick) {
        PrismTopLevelHomepageHost.isForcePrismHostEnabled(activity)
    }
    val freeFlowEnabled = remember(refreshTick) {
        PrismTopLevelHomepageHost.isFreeFlowEnabled(activity)
    }
    val usePrismHost = (snapshot.pack != null || forceHost) &&
        shouldTakeOverHomepage(archetype, snapshot.pack?.manifest?.id, forceHost)

    val fragment = mainFragmentProvider()
    val screen = fragment?.preferenceScreen
    val groups = remember(screen, refreshTick) {
        PrismPreferenceScreenBridge.snapshotGroups(screen)
    }
    val overlayVisible = (usePrismHost || freeFlowEnabled) && groups.isNotEmpty() && fragment != null

    LaunchedEffect(overlayVisible) {
        composeView.visibility = if (overlayVisible) View.VISIBLE else View.GONE
    }
    if (!overlayVisible || fragment == null) return

    val triggerSearch = remember(activity) {
        {
            activity.findViewById<View?>(R.id.search_action_bar)?.performClick()
            Unit
        }
    }

    if (usePrismHost) {
        val sections = remember(fragment, screen, groups, refreshTick) {
            buildMultiSectionPrismHomepage(activity, fragment, screen, groups)
        }
        if (sections.isEmpty()) return

        var selectedSection by remember { mutableStateOf(sections.first().id) }
        val searchAction = remember(activity) {
            PrismNode.Action(
                label = NodeLabel(
                    id = "search",
                    title = activity.getString(R.string.search_settings),
                    icon = "⌕",
                ),
                invoke = triggerSearch,
            )
        }
        val shell = PrismShell(
            title = activity.getString(R.string.settings_label),
            sections = sections,
            selectedSection = selectedSection,
            onSelectSection = { selectedSection = it },
            commands = listOf(searchAction),
        )
        PrismHost(shell = shell, archetype = archetype)
    } else {
        SettingsTheme {
            AuroraFreeFlowHomepage(
                groups = groups,
                onTriggerItem = { item ->
                    PrismPreferenceScreenBridge.triggerPreference(fragment, item.preference)
                },
                onSearchClick = triggerSearch,
                refreshTick = refreshTick,
            )
        }
    }
}

private fun buildMultiSectionPrismHomepage(
    activity: SettingsHomepageActivity,
    fragment: TopLevelSettings,
    screen: androidx.preference.PreferenceScreen?,
    groups: List<PrismPreferenceScreenBridge.CapturedPreferenceGroup>,
): List<PrismSection> {
    val allCollections = PrismPreferenceScreenBridge.buildCollections(fragment, screen)
    if (allCollections.isEmpty()) return emptyList()

    val allItems = groups.flatMap { it.items }
    val itemsByKey = allItems.associateBy { it.key }
    val gridSpecs = FreeFlowGridStore.load(activity)
    val telemetry = readDeviceTelemetry(activity)

    val quickNodes = gridSpecs.mapNotNull { spec ->
        val item = itemsByKey[spec.key] ?: return@mapNotNull null
        PrismNode.Action(
            label = NodeLabel(
                id = "quick-${item.key}",
                title = item.title,
                subtitle = item.summary,
            ),
            invoke = { PrismPreferenceScreenBridge.triggerPreference(fragment, item.preference) },
            enabled = item.enabled,
            iconContent = PrismPreferenceScreenBridge.preferenceIconSlot(item.preference),
        )
    }

    val auroraKeys = listOf(
        "top_level_aurora_settings",
        "top_level_uwu_settings_ext",
        "top_level_wallpaper",
        "top_level_display",
    )
    val auroraNodes = auroraKeys.mapNotNull { key ->
        val item = itemsByKey[key] ?: return@mapNotNull null
        PrismNode.Action(
            label = NodeLabel(
                id = "aurora-${item.key}",
                title = item.title,
                subtitle = item.summary,
            ),
            invoke = { PrismPreferenceScreenBridge.triggerPreference(fragment, item.preference) },
            enabled = item.enabled,
            iconContent = PrismPreferenceScreenBridge.preferenceIconSlot(item.preference),
        )
    }

    val usedStr = Formatter.formatShortFileSize(activity, telemetry.usedBytes)
    val totalStr = Formatter.formatShortFileSize(activity, telemetry.totalBytes)
    val deviceNodes = buildList {
        add(
            PrismNode.Metric(
                label = NodeLabel(
                    id = "device-model",
                    title = telemetry.model,
                ),
                value = activity.getString(
                    R.string.aurora_ff_device_android_version,
                    telemetry.androidVersion,
                    telemetry.apiLevel,
                ),
            ),
        )
        add(
            PrismNode.Metric(
                label = NodeLabel(
                    id = "device-storage",
                    title = activity.getString(R.string.aurora_ff_device_storage_label),
                ),
                value = activity.getString(
                    R.string.aurora_ff_device_storage_summary,
                    usedStr,
                    totalStr,
                    telemetry.usedPercent,
                ),
            ),
        )
        listOf(
            "top_level_about_device",
            "top_level_system",
            "top_level_battery",
            "top_level_storage",
        ).forEach { key ->
            itemsByKey[key]?.let { item ->
                add(
                    PrismNode.Action(
                        label = NodeLabel(
                            id = "dev-${item.key}",
                            title = item.title,
                            subtitle = item.summary,
                        ),
                        invoke = { PrismPreferenceScreenBridge.triggerPreference(fragment, item.preference) },
                        enabled = item.enabled,
                        iconContent = PrismPreferenceScreenBridge.preferenceIconSlot(item.preference),
                    ),
                )
            }
        }
    }

    val sections = mutableListOf<PrismSection>()
    if (quickNodes.isNotEmpty()) {
        sections += PrismSection(
            id = "settings-home",
            title = activity.getString(R.string.aurora_ff_tab_home),
            icon = "",
            collections = listOf(
                PrismCollection(
                    id = "quick-grid",
                    title = activity.getString(R.string.aurora_ff_quick_grid_title),
                    nodes = quickNodes,
                    role = CollectionRole.PrimaryControls,
                ),
            ),
        )
    }
    sections += PrismSection(
        id = "settings-all",
        title = activity.getString(R.string.aurora_ff_tab_all),
        icon = "",
        collections = allCollections,
    )
    if (auroraNodes.isNotEmpty()) {
        sections += PrismSection(
            id = "settings-aurora",
            title = activity.getString(R.string.aurora_ff_tab_aurora),
            icon = "",
            collections = listOf(
                PrismCollection(
                    id = "aurora-hub",
                    title = activity.getString(R.string.aurora_ff_hub_header_title),
                    nodes = auroraNodes,
                    role = CollectionRole.PrimaryControls,
                ),
            ),
        )
    }
    sections += PrismSection(
        id = "settings-device",
        title = activity.getString(R.string.aurora_ff_tab_device),
        icon = "",
        collections = listOf(
            PrismCollection(
                id = "device-overview",
                title = telemetry.model,
                nodes = deviceNodes,
                role = CollectionRole.PrimaryControls,
            ),
        ),
    )
    return sections
}
