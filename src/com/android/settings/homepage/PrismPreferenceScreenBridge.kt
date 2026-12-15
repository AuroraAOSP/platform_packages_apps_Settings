// SPDX-License-Identifier: Apache-2.0
package com.android.settings.homepage

import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.view.View
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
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

    /**
     * Returns true when [drawable] already carries its own circular/adaptive backdrop
     * (e.g. Android 17 Expressive `<layer-list>` homepage icons with `AdaptiveIconShapeDrawable`
     * + inset foreground, or `AdaptiveIconDrawable` / `AdaptiveIcon`).
     */
    fun isSelfBadgedDrawable(drawable: Drawable): Boolean {
        if (drawable is AdaptiveIconDrawable) return true
        if (drawable is LayerDrawable && drawable.numberOfLayers >= 2) return true
        return false
    }

    /**
     * Draws an Android [Drawable] centered and aspect-fit inside the Canvas bounds.
     *
     * Crucial for [LayerDrawable] icons (such as Expressive `ic_homepage_*.xml`) whose foreground
     * layer declares fixed pixel `android:start` / `android:top` insets relative to the drawable's
     * intrinsic size: laying out at `(0, 0, intrinsicWidth, intrinsicHeight)` and scaling via the
     * Canvas matrix scales the internal insets proportionally, preventing foreground misalignment.
     */
    @Composable
    fun DrawableIcon(drawable: Drawable, modifier: Modifier = Modifier) {
        val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
        Canvas(modifier = modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 0f || h <= 0f) return@Canvas
            drawIntoCanvas { canvas ->
                val native = canvas.nativeCanvas
                drawable.layoutDirection = if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
                val iw = drawable.intrinsicWidth
                val ih = drawable.intrinsicHeight
                if (iw > 0 && ih > 0) {
                    val scale = minOf(w / iw.toFloat(), h / ih.toFloat())
                    val dx = (w - iw * scale) * 0.5f
                    val dy = (h - ih * scale) * 0.5f
                    drawable.setBounds(0, 0, iw, ih)
                    native.save()
                    native.translate(dx, dy)
                    native.scale(scale, scale)
                    drawable.draw(native)
                    native.restore()
                } else {
                    drawable.setBounds(
                        0,
                        0,
                        w.toInt().coerceAtLeast(1),
                        h.toInt().coerceAtLeast(1),
                    )
                    drawable.draw(native)
                }
            }
        }
    }

    /**
     * Renders a Settings preference icon at full Expressive size ([sizeDp], default `40dp`).
     *
     * - Self-badged icons (`LayerDrawable` / `AdaptiveIconDrawable`) draw full-bleed at [sizeDp]
     *   with no redundant outer circle or extra padding, matching stock Expressive Settings.
     * - Plain monochrome/vector icons receive a themed circular badge of [sizeDp] with the glyph
     *   centered cleanly inside.
     */
    @Composable
    fun PreferenceBadgeIcon(
        drawable: Drawable?,
        sizeDp: Int = 40,
        modifier: Modifier = Modifier,
    ) {
        if (drawable != null && isSelfBadgedDrawable(drawable)) {
            Box(
                modifier = modifier.size(sizeDp.dp),
                contentAlignment = Alignment.Center,
            ) {
                DrawableIcon(drawable, Modifier.fillMaxSize())
            }
            return
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = modifier.size(sizeDp.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (drawable != null) {
                    DrawableIcon(
                        drawable = drawable,
                        modifier = Modifier.size((sizeDp * 0.56f).dp),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size((sizeDp * 0.52f).dp),
                    )
                }
            }
        }
    }

    fun clonePreferenceDrawable(pref: Preference): Drawable? {
        val drawable = pref.icon ?: return null
        val cs = drawable.constantState
        return if (cs != null) {
            runCatching {
                cs.newDrawable(pref.context.resources, pref.context.theme).mutate()
            }.getOrElse {
                cs.newDrawable().mutate()
            }
        } else {
            drawable
        }
    }

    fun preferenceIconSlot(pref: Preference, sizeDp: Int = 40): (@Composable () -> Unit)? {
        val copied = clonePreferenceDrawable(pref) ?: return null
        return { PreferenceBadgeIcon(drawable = copied, sizeDp = sizeDp) }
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
