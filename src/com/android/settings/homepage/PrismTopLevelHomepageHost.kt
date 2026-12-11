// SPDX-License-Identifier: Apache-2.0
package com.android.settings.homepage

import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceScreen
import com.android.settings.R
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
 * Projects the live [TopLevelSettings] preference tree into a headless [PrismShell] whenever a
 * non-default topology `.prism` theme pack (e.g. Win10 Mobile) is active. When the default MD3E
 * baseline is active, this overlay stays [View.GONE] so the stock Settings homepage remains
 * untouched with zero overhead and full native icon fidelity.
 */
object PrismTopLevelHomepageHost {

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
}

private fun shouldTakeOverHomepage(archetype: PrismArchetype, packId: String?): Boolean {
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
    val active = snapshot.pack != null && shouldTakeOverHomepage(archetype, snapshot.pack?.manifest?.id)

    LaunchedEffect(active) {
        composeView.visibility = if (active) View.VISIBLE else View.GONE
    }
    if (!active) return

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

    val fragment = mainFragmentProvider()
    val screen = fragment?.preferenceScreen
    val collections = remember(screen, refreshTick) {
        buildHomepageCollections(fragment, screen)
    }
    if (collections.isEmpty()) return

    var selectedSection by remember { mutableStateOf("settings-home") }
    val searchAction = remember(activity) {
        PrismNode.Action(
            label = NodeLabel(
                id = "search",
                title = activity.getString(R.string.search_settings),
                icon = "⌕",
            ),
            invoke = {
                activity.findViewById<View?>(R.id.search_action_bar)?.performClick()
            },
        )
    }
    val section = PrismSection(
        id = "settings-home",
        title = activity.getString(R.string.settings_label),
        icon = "",
        collections = collections,
    )
    val shell = PrismShell(
        title = activity.getString(R.string.settings_label),
        sections = listOf(section),
        selectedSection = selectedSection,
        onSelectSection = { selectedSection = it },
        commands = listOf(searchAction),
    )
    PrismHost(shell = shell, archetype = archetype)
}

@Composable
private fun DrawableIcon(drawable: Drawable) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawIntoCanvas { canvas ->
            drawable.setBounds(0, 0, size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1))
            drawable.draw(canvas.nativeCanvas)
        }
    }
}

private fun preferenceIconSlot(pref: Preference): (@Composable () -> Unit)? {
    val drawable = pref.icon ?: return null
    val copied = drawable.constantState?.newDrawable()?.mutate() ?: drawable
    return { DrawableIcon(copied) }
}

private fun buildHomepageCollections(
    fragment: TopLevelSettings?,
    screen: PreferenceScreen?,
): List<PrismCollection> {
    if (fragment == null || screen == null) return emptyList()
    val collections = mutableListOf<PrismCollection>()
    val ungrouped = mutableListOf<PrismNode>()

    fun flushUngrouped() {
        if (ungrouped.isNotEmpty()) {
            collections += PrismCollection(
                id = "group-${collections.size}",
                title = null,
                nodes = ungrouped.toList(),
                role = CollectionRole.PrimaryControls,
            )
            ungrouped.clear()
        }
    }

    fun toNode(pref: Preference, index: Int): PrismNode? {
        val title = pref.title?.toString()?.takeIf { it.isNotBlank() } ?: return null
        val rawSummary = pref.summary?.toString()?.takeIf { it.isNotBlank() }
        val summary = rawSummary?.takeUnless { it.equals(title, ignoreCase = true) }
        val key = pref.key?.takeIf { it.isNotBlank() } ?: "pref-$index-$title"
        return PrismNode.Action(
            label = NodeLabel(
                id = key,
                title = title,
                subtitle = summary,
            ),
            invoke = { triggerPreference(fragment, pref) },
            liveTile = null,
            enabled = pref.isEnabled,
            iconContent = preferenceIconSlot(pref),
        )
    }

    fun collectNodes(group: PreferenceGroup, out: MutableList<PrismNode>) {
        for (i in 0 until group.preferenceCount) {
            val pref = group.getPreference(i)
            if (!pref.isVisible) continue
            if (pref is PreferenceGroup) {
                collectNodes(pref, out)
                continue
            }
            toNode(pref, out.size)?.let { out += it }
        }
    }

    for (i in 0 until screen.preferenceCount) {
        val child = screen.getPreference(i)
        if (!child.isVisible) continue
        if (child is PreferenceCategory) {
            flushUngrouped()
            val nodes = mutableListOf<PrismNode>()
            collectNodes(child, nodes)
            if (nodes.isNotEmpty()) {
                collections += PrismCollection(
                    id = child.key?.takeIf { it.isNotBlank() } ?: "cat-${collections.size}",
                    title = child.title?.toString()?.takeIf { it.isNotBlank() },
                    nodes = nodes,
                    role = CollectionRole.PrimaryControls,
                )
            }
        } else if (child is PreferenceGroup) {
            collectNodes(child, ungrouped)
        } else {
            toNode(child, ungrouped.size)?.let { ungrouped += it }
        }
    }
    flushUngrouped()
    return collections
}

private fun triggerPreference(fragment: TopLevelSettings, pref: Preference) {
    val clickListener = pref.onPreferenceClickListener
    if (clickListener != null && clickListener.onPreferenceClick(pref)) {
        return
    }
    if (fragment.onPreferenceTreeClick(pref)) {
        return
    }
    pref.intent?.let { intent ->
        runCatching { fragment.requireContext().startActivity(intent) }
    }
}
