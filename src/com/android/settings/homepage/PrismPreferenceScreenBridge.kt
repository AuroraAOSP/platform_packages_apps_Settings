// SPDX-License-Identifier: Apache-2.0
package com.android.settings.homepage

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceScreen
import androidx.preference.SeekBarPreference
import androidx.preference.TwoStatePreference
import org.prismengine.core.CollectionRole
import org.prismengine.core.NodeLabel
import org.prismengine.core.PrismCollection
import org.prismengine.core.PrismNode

/**
 * Reusable Stage-3 XML PreferenceScreen bridge.
 *
 * Converts a live AndroidX [PreferenceScreen] tree (including [PreferenceCategory] groups,
 * [TwoStatePreference] switches/checkboxes, [SeekBarPreference] sliders, and standard action
 * [Preference] entries) into typed [PrismCollection]s and [PrismNode]s so both the homepage
 * and legacy XML settings sub-pages can render inside PrismEngine or Compose surfaces.
 */
object PrismPreferenceScreenBridge {

    data class CapturedPreferenceItem(
        val key: String,
        val title: String,
        val summary: String?,
        val enabled: Boolean,
        val categoryKey: String?,
        val categoryTitle: String?,
        val preference: Preference,
    )

    data class CapturedPreferenceGroup(
        val id: String,
        val title: String?,
        val items: List<CapturedPreferenceItem>,
    )

    @Composable
    fun DrawableIcon(drawable: Drawable, modifier: Modifier = Modifier) {
        Canvas(modifier = modifier.fillMaxSize()) {
            drawIntoCanvas { canvas ->
                drawable.setBounds(
                    0,
                    0,
                    size.width.toInt().coerceAtLeast(1),
                    size.height.toInt().coerceAtLeast(1),
                )
                drawable.draw(canvas.nativeCanvas)
            }
        }
    }

    fun preferenceIconSlot(pref: Preference): (@Composable () -> Unit)? {
        val drawable = pref.icon ?: return null
        val copied = drawable.constantState?.newDrawable()?.mutate() ?: drawable
        return { DrawableIcon(copied) }
    }

    fun snapshotGroups(screen: PreferenceScreen?): List<CapturedPreferenceGroup> {
        if (screen == null) return emptyList()
        val groups = mutableListOf<CapturedPreferenceGroup>()
        val ungrouped = mutableListOf<CapturedPreferenceItem>()

        fun flushUngrouped() {
            if (ungrouped.isNotEmpty()) {
                groups += CapturedPreferenceGroup(
                    id = "group-${groups.size}",
                    title = null,
                    items = ungrouped.toList(),
                )
                ungrouped.clear()
            }
        }

        fun toItem(
            pref: Preference,
            index: Int,
            categoryKey: String?,
            categoryTitle: String?,
        ): CapturedPreferenceItem? {
            val title = pref.title?.toString()?.takeIf { it.isNotBlank() } ?: return null
            val rawSummary = pref.summary?.toString()?.takeIf { it.isNotBlank() }
            val summary = rawSummary?.takeUnless { it.equals(title, ignoreCase = true) }
            val key = pref.key?.takeIf { it.isNotBlank() } ?: "pref-$index-$title"
            return CapturedPreferenceItem(
                key = key,
                title = title,
                summary = summary,
                enabled = pref.isEnabled,
                categoryKey = categoryKey,
                categoryTitle = categoryTitle,
                preference = pref,
            )
        }

        fun collectItems(
            group: PreferenceGroup,
            categoryKey: String?,
            categoryTitle: String?,
            out: MutableList<CapturedPreferenceItem>,
        ) {
            for (i in 0 until group.preferenceCount) {
                val pref = group.getPreference(i)
                if (!pref.isVisible) continue
                if (pref is PreferenceGroup) {
                    collectItems(pref, categoryKey, categoryTitle, out)
                    continue
                }
                toItem(pref, out.size, categoryKey, categoryTitle)?.let { out += it }
            }
        }

        for (i in 0 until screen.preferenceCount) {
            val child = screen.getPreference(i)
            if (!child.isVisible) continue
            if (child is PreferenceCategory) {
                flushUngrouped()
                val catKey = child.key?.takeIf { it.isNotBlank() } ?: "cat-${groups.size}"
                val catTitle = child.title?.toString()?.takeIf { it.isNotBlank() }
                val items = mutableListOf<CapturedPreferenceItem>()
                collectItems(child, catKey, catTitle, items)
                if (items.isNotEmpty()) {
                    groups += CapturedPreferenceGroup(
                        id = catKey,
                        title = catTitle,
                        items = items,
                    )
                }
            } else if (child is PreferenceGroup) {
                collectItems(child, null, null, ungrouped)
            } else {
                toItem(child, ungrouped.size, null, null)?.let { ungrouped += it }
            }
        }
        flushUngrouped()
        return groups
    }

    fun buildCollections(
        fragment: PreferenceFragmentCompat?,
        screen: PreferenceScreen?,
    ): List<PrismCollection> {
        if (fragment == null || screen == null) return emptyList()
        val groups = snapshotGroups(screen)
        return groups.mapNotNull { group ->
            val nodes = group.items.map { item ->
                toPrismNode(fragment, item)
            }
            if (nodes.isEmpty()) {
                null
            } else {
                PrismCollection(
                    id = group.id,
                    title = group.title,
                    nodes = nodes,
                    role = CollectionRole.PrimaryControls,
                )
            }
        }
    }

    private fun toPrismNode(
        fragment: PreferenceFragmentCompat,
        item: CapturedPreferenceItem,
    ): PrismNode {
        val pref = item.preference
        val iconSlot = preferenceIconSlot(pref)
        if (pref is TwoStatePreference) {
            return PrismNode.Toggle(
                label = NodeLabel(
                    id = item.key,
                    title = item.title,
                    subtitle = item.summary,
                ),
                checked = pref.isChecked,
                onChange = { next ->
                    if (pref.callChangeListener(next)) {
                        pref.isChecked = next
                    }
                },
                enabled = item.enabled,
                iconContent = iconSlot,
            )
        }
        if (pref is SeekBarPreference) {
            val minVal = pref.min.toFloat()
            val maxVal = pref.max.coerceAtLeast(pref.min + 1).toFloat()
            return PrismNode.Slider(
                label = NodeLabel(
                    id = item.key,
                    title = item.title,
                    subtitle = item.summary,
                ),
                value = pref.value.toFloat().coerceIn(minVal, maxVal),
                range = minVal..maxVal,
                onChange = { next ->
                    val intVal = next.toInt()
                    if (pref.callChangeListener(intVal)) {
                        pref.value = intVal
                    }
                },
                enabled = item.enabled,
            )
        }
        return PrismNode.Action(
            label = NodeLabel(
                id = item.key,
                title = item.title,
                subtitle = item.summary,
            ),
            invoke = { triggerPreference(fragment, pref) },
            liveTile = null,
            enabled = item.enabled,
            iconContent = iconSlot,
        )
    }

    fun triggerPreference(fragment: PreferenceFragmentCompat, pref: Preference) {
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
}
