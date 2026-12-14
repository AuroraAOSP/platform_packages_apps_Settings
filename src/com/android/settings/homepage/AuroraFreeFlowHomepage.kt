// SPDX-License-Identifier: Apache-2.0
package com.android.settings.homepage

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.settings.R
import com.android.settings.homepage.PrismPreferenceScreenBridge.CapturedPreferenceGroup
import com.android.settings.homepage.PrismPreferenceScreenBridge.CapturedPreferenceItem

internal enum class AuroraFreeFlowTab {
    HOME,
    ALL_SETTINGS,
    AURORA_HUB,
    DEVICE,
}

internal enum class FreeFlowCardSize {
    SMALL,
    WIDE,
    TALL,
    ;

    fun next(): FreeFlowCardSize = when (this) {
        SMALL -> WIDE
        WIDE -> TALL
        TALL -> SMALL
    }
}

internal data class FreeFlowCardSpec(
    val key: String,
    val size: FreeFlowCardSize,
)

internal data class DeviceTelemetry(
    val model: String,
    val androidVersion: String,
    val apiLevel: Int,
    val buildDisplay: String,
    val batteryLevel: Int,
    val isCharging: Boolean,
    val batteryTempC: Float,
    val usedBytes: Long,
    val totalBytes: Long,
    val freeBytes: Long,
) {
    val usedRatio: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f

    val usedPercent: Int
        get() = (usedRatio * 100f).toInt().coerceIn(0, 100)
}

internal object FreeFlowGridStore {
    private const val PREFS_NAME = "aurora_freeflow_settings_prefs"
    private const val KEY_GRID_SPEC = "grid_spec_v1"

    val defaultSpecs: List<FreeFlowCardSpec> = listOf(
        FreeFlowCardSpec("top_level_network", FreeFlowCardSize.WIDE),
        FreeFlowCardSpec("top_level_bluetooth", FreeFlowCardSize.SMALL),
        FreeFlowCardSpec("top_level_display", FreeFlowCardSize.SMALL),
        FreeFlowCardSpec("top_level_battery", FreeFlowCardSize.SMALL),
        FreeFlowCardSpec("top_level_sound", FreeFlowCardSize.SMALL),
        FreeFlowCardSpec("top_level_apps", FreeFlowCardSize.WIDE),
        FreeFlowCardSpec("top_level_storage", FreeFlowCardSize.SMALL),
        FreeFlowCardSpec("top_level_system", FreeFlowCardSize.SMALL),
    )

    fun load(context: Context): List<FreeFlowCardSpec> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_GRID_SPEC, null)
            ?.takeIf { it.isNotBlank() }
            ?: return defaultSpecs

        val parsed = raw.split(';').mapNotNull { entry ->
            val parts = entry.split(':')
            if (parts.size != 2 || parts[0].isBlank()) return@mapNotNull null
            val size = runCatching { FreeFlowCardSize.valueOf(parts[1]) }
                .getOrDefault(FreeFlowCardSize.SMALL)
            FreeFlowCardSpec(parts[0], size)
        }
        return if (parsed.isNotEmpty()) parsed else defaultSpecs
    }

    fun save(context: Context, specs: List<FreeFlowCardSpec>) {
        val encoded = specs.joinToString(";") { "${it.key}:${it.size.name}" }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_GRID_SPEC, encoded)
            .apply()
    }

    fun reset(context: Context): List<FreeFlowCardSpec> {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_GRID_SPEC)
            .apply()
        return defaultSpecs
    }
}

internal fun readDeviceTelemetry(context: Context): DeviceTelemetry {
    val batteryIntent = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()
    val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val pct = if (level >= 0 && scale > 0) ((level * 100f) / scale).toInt().coerceIn(0, 100) else 0
    val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
    val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL
    val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
    val tempC = tempTenths / 10f

    val (totalBytes, freeBytes) = runCatching {
        val stat = StatFs(Environment.getDataDirectory().path)
        val total = stat.totalBytes
        val avail = stat.availableBytes
        total to avail
    }.getOrDefault(0L to 0L)
    val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)

    return DeviceTelemetry(
        model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Aurora Device",
        androidVersion = Build.VERSION.RELEASE ?: "",
        apiLevel = Build.VERSION.SDK_INT,
        buildDisplay = Build.DISPLAY ?: "",
        batteryLevel = pct,
        isCharging = charging,
        batteryTempC = tempC,
        usedBytes = usedBytes,
        totalBytes = totalBytes,
        freeBytes = freeBytes,
    )
}

@Composable
internal fun AuroraFreeFlowHomepage(
    groups: List<CapturedPreferenceGroup>,
    onTriggerItem: (CapturedPreferenceItem) -> Unit,
    onSearchClick: () -> Unit,
    refreshTick: Int,
) {
    val context = LocalContext.current
    val allItems = remember(groups) { groups.flatMap { it.items } }
    val itemsByKey = remember(allItems) { allItems.associateBy { it.key } }
    val telemetry = remember(refreshTick) { readDeviceTelemetry(context) }

    var selectedTab by rememberSaveable { mutableStateOf(AuroraFreeFlowTab.HOME) }
    var isEditMode by rememberSaveable { mutableStateOf(false) }
    var showAddDialog by remember { mutableStateOf(false) }
    var gridSpecs by remember { mutableStateOf(FreeFlowGridStore.load(context)) }

    fun updateGrid(next: List<FreeFlowCardSpec>) {
        gridSpecs = next
        FreeFlowGridStore.save(context, next)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest),
    ) {
        when (selectedTab) {
            AuroraFreeFlowTab.HOME -> {
                FreeFlowHomeTab(
                    allItems = allItems,
                    itemsByKey = itemsByKey,
                    gridSpecs = gridSpecs,
                    telemetry = telemetry,
                    isEditMode = isEditMode,
                    onToggleEditMode = { isEditMode = !isEditMode },
                    onResetGrid = { gridSpecs = FreeFlowGridStore.reset(context) },
                    onOpenAddDialog = { showAddDialog = true },
                    onResizeCard = { key ->
                        updateGrid(
                            gridSpecs.map { spec ->
                                if (spec.key == key) spec.copy(size = spec.size.next()) else spec
                            },
                        )
                    },
                    onMoveCard = { index, delta ->
                        val target = index + delta
                        if (target in gridSpecs.indices) {
                            val mutable = gridSpecs.toMutableList()
                            val moved = mutable.removeAt(index)
                            mutable.add(target, moved)
                            updateGrid(mutable)
                        }
                    },
                    onRemoveCard = { key ->
                        updateGrid(gridSpecs.filterNot { it.key == key })
                    },
                    onTriggerItem = onTriggerItem,
                    onSearchClick = onSearchClick,
                    onSelectTab = { tab ->
                        isEditMode = false
                        selectedTab = tab
                    },
                )
            }

            AuroraFreeFlowTab.ALL_SETTINGS -> {
                AllSettingsTab(
                    groups = groups,
                    onTriggerItem = onTriggerItem,
                    onSearchClick = onSearchClick,
                )
            }

            AuroraFreeFlowTab.AURORA_HUB -> {
                AuroraHubTab(
                    itemsByKey = itemsByKey,
                    allItems = allItems,
                    onTriggerItem = onTriggerItem,
                    onSearchClick = onSearchClick,
                )
            }

            AuroraFreeFlowTab.DEVICE -> {
                DeviceOverviewTab(
                    telemetry = telemetry,
                    itemsByKey = itemsByKey,
                    onTriggerItem = onTriggerItem,
                )
            }
        }

        AuroraFloatingBottomBar(
            selectedTab = selectedTab,
            onSelectTab = { tab ->
                if (tab != AuroraFreeFlowTab.HOME) isEditMode = false
                selectedTab = tab
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        )
    }

    if (showAddDialog) {
        val activeKeys = gridSpecs.map { it.key }.toSet()
        val candidates = allItems.filter { it.key !in activeKeys }
        AddFreeFlowCardDialog(
            candidates = candidates,
            onAdd = { item ->
                updateGrid(gridSpecs + FreeFlowCardSpec(item.key, FreeFlowCardSize.SMALL))
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false },
        )
    }
}

@Composable
private fun FreeFlowHomeTab(
    allItems: List<CapturedPreferenceItem>,
    itemsByKey: Map<String, CapturedPreferenceItem>,
    gridSpecs: List<FreeFlowCardSpec>,
    telemetry: DeviceTelemetry,
    isEditMode: Boolean,
    onToggleEditMode: () -> Unit,
    onResetGrid: () -> Unit,
    onOpenAddDialog: () -> Unit,
    onResizeCard: (String) -> Unit,
    onMoveCard: (Int, Int) -> Unit,
    onRemoveCard: (String) -> Unit,
    onTriggerItem: (CapturedPreferenceItem) -> Unit,
    onSearchClick: () -> Unit,
    onSelectTab: (AuroraFreeFlowTab) -> Unit,
) {
    val context = LocalContext.current
    val resolvedCards = remember(gridSpecs, itemsByKey, allItems) {
        val matched = gridSpecs.mapNotNull { spec ->
            itemsByKey[spec.key]?.let { item -> spec to item }
        }
        if (matched.isNotEmpty()) {
            matched
        } else {
            allItems.take(6).mapIndexed { index, item ->
                val size = if (index == 0) FreeFlowCardSize.WIDE else FreeFlowCardSize.SMALL
                FreeFlowCardSpec(item.key, size) to item
            }
        }
    }
    val packedRows = remember(resolvedCards) { packCardsIntoRows(resolvedCards) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "home-top-bar") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SearchPillBar(
                    onClick = onSearchClick,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    onClick = onToggleEditMode,
                    shape = CircleShape,
                    color = if (isEditMode) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isEditMode) Icons.Outlined.Check else Icons.Outlined.Edit,
                            contentDescription = stringResource(
                                if (isEditMode) R.string.aurora_ff_edit_done else R.string.aurora_ff_edit_grid,
                            ),
                            tint = if (isEditMode) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                }
            }
        }

        item(key = "home-hero-carousel") {
            HeroCarouselSection(
                telemetry = telemetry,
                onAuroraClick = {
                    val auroraPref = itemsByKey["top_level_aurora_settings"]
                    if (auroraPref != null) {
                        onTriggerItem(auroraPref)
                    } else {
                        onSelectTab(AuroraFreeFlowTab.AURORA_HUB)
                    }
                },
                onDeviceClick = {
                    onSelectTab(AuroraFreeFlowTab.DEVICE)
                },
                onStorageClick = {
                    val storagePref = itemsByKey["top_level_storage"]
                    if (storagePref != null) {
                        onTriggerItem(storagePref)
                    } else {
                        onSelectTab(AuroraFreeFlowTab.DEVICE)
                    }
                },
                formatSize = { bytes -> Formatter.formatShortFileSize(context, bytes) },
            )
        }

        item(key = "home-grid-header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.aurora_ff_quick_grid_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (isEditMode) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = onOpenAddDialog) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.aurora_ff_add_card))
                            }
                            TextButton(onClick = onResetGrid) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(stringResource(R.string.aurora_ff_reset_grid))
                            }
                        }
                    }
                }
                AnimatedVisibility(visible = isEditMode) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(R.string.aurora_ff_edit_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        items(
            items = packedRows,
            key = { row -> row.joinToString("|") { it.first.key } },
        ) { row ->
            if (row.size == 1 && row[0].first.size == FreeFlowCardSize.WIDE) {
                val (spec, item) = row[0]
                val flatIndex = gridSpecs.indexOfFirst { it.key == spec.key }
                FreeFlowGridCard(
                    spec = spec,
                    item = item,
                    isEditMode = isEditMode,
                    canMoveUp = flatIndex > 0,
                    canMoveDown = flatIndex in 0 until gridSpecs.lastIndex,
                    onClick = { onTriggerItem(item) },
                    onResize = { onResizeCard(spec.key) },
                    onMoveUp = { if (flatIndex > 0) onMoveCard(flatIndex, -1) },
                    onMoveDown = { if (flatIndex >= 0) onMoveCard(flatIndex, 1) },
                    onRemove = { onRemoveCard(spec.key) },
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    row.forEach { (spec, item) ->
                        val flatIndex = gridSpecs.indexOfFirst { it.key == spec.key }
                        FreeFlowGridCard(
                            spec = spec,
                            item = item,
                            isEditMode = isEditMode,
                            canMoveUp = flatIndex > 0,
                            canMoveDown = flatIndex in 0 until gridSpecs.lastIndex,
                            onClick = { onTriggerItem(item) },
                            onResize = { onResizeCard(spec.key) },
                            onMoveUp = { if (flatIndex > 0) onMoveCard(flatIndex, -1) },
                            onMoveDown = { if (flatIndex >= 0) onMoveCard(flatIndex, 1) },
                            onRemove = { onRemoveCard(spec.key) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        item(key = "home-browse-all") {
            FilledTonalButton(
                onClick = { onSelectTab(AuroraFreeFlowTab.ALL_SETTINGS) },
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Tune,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.aurora_ff_view_all_settings),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

private fun packCardsIntoRows(
    cards: List<Pair<FreeFlowCardSpec, CapturedPreferenceItem>>,
): List<List<Pair<FreeFlowCardSpec, CapturedPreferenceItem>>> {
    val rows = mutableListOf<List<Pair<FreeFlowCardSpec, CapturedPreferenceItem>>>()
    val pendingHalf = mutableListOf<Pair<FreeFlowCardSpec, CapturedPreferenceItem>>()
    for (entry in cards) {
        if (entry.first.size == FreeFlowCardSize.WIDE) {
            if (pendingHalf.isNotEmpty()) {
                rows += pendingHalf.toList()
                pendingHalf.clear()
            }
            rows += listOf(entry)
        } else {
            pendingHalf += entry
            if (pendingHalf.size == 2) {
                rows += pendingHalf.toList()
                pendingHalf.clear()
            }
        }
    }
    if (pendingHalf.isNotEmpty()) {
        rows += pendingHalf.toList()
    }
    return rows
}

@Composable
private fun HeroCarouselSection(
    telemetry: DeviceTelemetry,
    onAuroraClick: () -> Unit,
    onDeviceClick: () -> Unit,
    onStorageClick: () -> Unit,
    formatSize: (Long) -> String,
) {
    val freeText = formatSize(telemetry.freeBytes)
    val usedText = formatSize(telemetry.usedBytes)
    val totalText = formatSize(telemetry.totalBytes)

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        item(key = "hero-aurora") {
            HeroCard(
                badge = stringResource(R.string.aurora_ff_hero_aurora_badge),
                title = stringResource(R.string.aurora_ff_hero_aurora_title),
                subtitle = stringResource(R.string.aurora_ff_hero_aurora_subtitle),
                icon = Icons.Outlined.AutoAwesome,
                brush = Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.tertiaryContainer,
                    ),
                ),
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = onAuroraClick,
            )
        }
        item(key = "hero-device") {
            HeroCard(
                badge = stringResource(R.string.aurora_ff_hero_device_badge),
                title = telemetry.model,
                subtitle = stringResource(
                    R.string.aurora_ff_hero_device_subtitle,
                    telemetry.androidVersion,
                    telemetry.batteryLevel,
                    freeText,
                ),
                icon = Icons.Outlined.PhoneAndroid,
                brush = Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.secondaryContainer,
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                    ),
                ),
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                onClick = onDeviceClick,
            )
        }
        item(key = "hero-storage") {
            HeroCard(
                badge = stringResource(R.string.aurora_ff_hero_storage_badge),
                title = stringResource(R.string.aurora_ff_hero_storage_title),
                subtitle = stringResource(
                    R.string.aurora_ff_hero_storage_subtitle,
                    usedText,
                    totalText,
                    telemetry.batteryLevel,
                ),
                icon = Icons.Outlined.Storage,
                brush = Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.tertiaryContainer,
                        MaterialTheme.colorScheme.secondaryContainer,
                    ),
                ),
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                onClick = onStorageClick,
            )
        }
    }
}

@Composable
private fun HeroCard(
    badge: String,
    title: String,
    subtitle: String,
    icon: ImageVector,
    brush: Brush,
    contentColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        color = Color.Transparent,
        modifier = Modifier
            .width(292.dp)
            .height(148.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(brush)
                .padding(20.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = contentColor.copy(alpha = 0.14f),
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(24.dp),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.85f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun FreeFlowGridCard(
    spec: FreeFlowCardSpec,
    item: CapturedPreferenceItem,
    isEditMode: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onResize: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cardHeight = when (spec.size) {
        FreeFlowCardSize.SMALL -> 118.dp
        FreeFlowCardSize.WIDE -> 96.dp
        FreeFlowCardSize.TALL -> 164.dp
    }
    val sizeLabel = stringResource(
        when (spec.size) {
            FreeFlowCardSize.SMALL -> R.string.aurora_ff_size_small
            FreeFlowCardSize.WIDE -> R.string.aurora_ff_size_wide
            FreeFlowCardSize.TALL -> R.string.aurora_ff_size_tall
        },
    )
    val iconSlot = remember(item.preference) {
        PrismPreferenceScreenBridge.preferenceIconSlot(item.preference)
    }

    Card(
        onClick = { if (!isEditMode) onClick() },
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        border = if (isEditMode) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
        } else {
            null
        },
        modifier = modifier.height(if (isEditMode) cardHeight + 36.dp else cardHeight),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (spec.size == FreeFlowCardSize.WIDE) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    PreferenceIconBadge(iconSlot = iconSlot)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        item.summary?.let { summary ->
                            Text(
                                text = summary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (!isEditMode) {
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    PreferenceIconBadge(iconSlot = iconSlot)
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    item.summary?.let { summary ->
                        Text(
                            text = summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = if (spec.size == FreeFlowCardSize.TALL) 3 else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (isEditMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = onResize,
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AspectRatio,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = sizeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onMoveUp,
                            enabled = canMoveUp,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ArrowUpward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        IconButton(
                            onClick = onMoveDown,
                            enabled = canMoveDown,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ArrowDownward,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        IconButton(
                            onClick = onRemove,
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AllSettingsTab(
    groups: List<CapturedPreferenceGroup>,
    onTriggerItem: (CapturedPreferenceItem) -> Unit,
    onSearchClick: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "all-search") {
            SearchPillBar(
                onClick = onSearchClick,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        items(
            items = groups,
            key = { it.id },
        ) { group ->
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                group.title?.let { title ->
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        group.items.forEachIndexed { idx, item ->
                            val iconSlot = remember(item.preference) {
                                PrismPreferenceScreenBridge.preferenceIconSlot(item.preference)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = item.enabled) { onTriggerItem(item) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                PreferenceIconBadge(iconSlot = iconSlot)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    item.summary?.let { summary ->
                                        Text(
                                            text = summary,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            if (idx < group.items.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AuroraHubTab(
    itemsByKey: Map<String, CapturedPreferenceItem>,
    allItems: List<CapturedPreferenceItem>,
    onTriggerItem: (CapturedPreferenceItem) -> Unit,
    onSearchClick: () -> Unit,
) {
    val featuredEntries = remember(itemsByKey, allItems) {
        val preferredKeys = listOf(
            "top_level_aurora_settings",
            "top_level_uwu_settings_ext",
            "top_level_wallpaper",
            "top_level_display",
        )
        val matched = preferredKeys.mapNotNull { itemsByKey[it] }
        val extraAurora = allItems.filter { item ->
            item.key !in preferredKeys &&
                (
                    item.key.contains("aurora", ignoreCase = true) ||
                        item.key.contains("uwu", ignoreCase = true) ||
                        item.key.contains("prism", ignoreCase = true)
                    )
        }
        matched + extraAurora
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "hub-search") {
            SearchPillBar(
                onClick = onSearchClick,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        item(key = "hub-banner") {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.tertiaryContainer,
                                ),
                            ),
                        )
                        .padding(22.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = stringResource(R.string.aurora_ff_hub_header_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        Text(
                            text = stringResource(R.string.aurora_ff_hub_header_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }

        items(
            items = featuredEntries,
            key = { it.key },
        ) { item ->
            val iconSlot = remember(item.preference) {
                PrismPreferenceScreenBridge.preferenceIconSlot(item.preference)
            }
            val fallbackSubtitle = when (item.key) {
                "top_level_aurora_settings" -> stringResource(R.string.aurora_ff_hub_aurora_settings_desc)
                "top_level_uwu_settings_ext" -> stringResource(R.string.aurora_ff_hub_uwu_ext_desc)
                "top_level_wallpaper" -> stringResource(R.string.aurora_ff_hub_wallpaper_desc)
                "top_level_display" -> stringResource(R.string.aurora_ff_hub_display_desc)
                else -> item.summary
            }
            Card(
                onClick = { onTriggerItem(item) },
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    PreferenceIconBadge(iconSlot = iconSlot, sizeDp = 46)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        (item.summary ?: fallbackSubtitle)?.let { desc ->
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DeviceOverviewTab(
    telemetry: DeviceTelemetry,
    itemsByKey: Map<String, CapturedPreferenceItem>,
    onTriggerItem: (CapturedPreferenceItem) -> Unit,
) {
    val context = LocalContext.current
    val usedText = remember(telemetry.usedBytes) {
        Formatter.formatShortFileSize(context, telemetry.usedBytes)
    }
    val totalText = remember(telemetry.totalBytes) {
        Formatter.formatShortFileSize(context, telemetry.totalBytes)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "device-hero") {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhoneAndroid,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(28.dp),
                        )
                        Text(
                            text = telemetry.model,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.aurora_ff_device_android_version,
                            telemetry.androidVersion,
                            telemetry.apiLevel,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f),
                    )
                    if (telemetry.buildDisplay.isNotBlank()) {
                        Text(
                            text = "${stringResource(R.string.aurora_ff_device_build_label)}: ${telemetry.buildDisplay}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        item(key = "device-metrics") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Card(
                    onClick = { itemsByKey["top_level_battery"]?.let(onTriggerItem) },
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.BatteryChargingFull,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = stringResource(R.string.aurora_ff_device_battery_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = if (telemetry.isCharging) {
                                stringResource(
                                    R.string.aurora_ff_device_battery_charging,
                                    telemetry.batteryLevel,
                                )
                            } else {
                                stringResource(
                                    R.string.aurora_ff_device_battery_discharging,
                                    telemetry.batteryLevel,
                                    telemetry.batteryTempC,
                                )
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }

                Card(
                    onClick = { itemsByKey["top_level_system"]?.let(onTriggerItem) },
                    shape = RoundedCornerShape(24.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Memory,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary,
                        )
                        Text(
                            text = stringResource(R.string.aurora_ff_device_os_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "AuroraAOSP",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        item(key = "device-storage") {
            Card(
                onClick = { itemsByKey["top_level_storage"]?.let(onTriggerItem) },
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Storage,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(R.string.aurora_ff_device_storage_label),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            text = "${telemetry.usedPercent}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { telemetry.usedRatio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(50)),
                    )
                    Text(
                        text = stringResource(
                            R.string.aurora_ff_device_storage_summary,
                            usedText,
                            totalText,
                            telemetry.usedPercent,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        val quickLinks = listOf(
            Triple("top_level_about_device", R.string.aurora_ff_device_open_about, Icons.Outlined.Info),
            Triple("top_level_system", R.string.aurora_ff_device_open_system, Icons.Outlined.Settings),
            Triple("top_level_battery", R.string.aurora_ff_device_open_battery, Icons.Outlined.BatteryChargingFull),
            Triple("top_level_storage", R.string.aurora_ff_device_open_storage, Icons.Outlined.Storage),
        ).mapNotNull { (key, labelRes, icon) ->
            itemsByKey[key]?.let { item -> Triple(item, labelRes, icon) }
        }

        if (quickLinks.isNotEmpty()) {
            item(key = "device-shortcuts") {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        quickLinks.forEachIndexed { idx, (item, labelRes, icon) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onTriggerItem(item) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = item.title.ifBlank { stringResource(labelRes) },
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = Icons.Outlined.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (idx < quickLinks.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPillBar(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.height(50.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.aurora_ff_search_hint),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PreferenceIconBadge(
    iconSlot: (@Composable () -> Unit)?,
    sizeDp: Int = 40,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
        modifier = Modifier.size(sizeDp.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding((sizeDp / 5).dp),
        ) {
            if (iconSlot != null) {
                iconSlot()
            } else {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun AuroraFloatingBottomBar(
    selectedTab: AuroraFreeFlowTab,
    onSelectTab: (AuroraFreeFlowTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = listOf(
        Triple(AuroraFreeFlowTab.HOME, R.string.aurora_ff_tab_home, Icons.Outlined.Home),
        Triple(AuroraFreeFlowTab.ALL_SETTINGS, R.string.aurora_ff_tab_all, Icons.Outlined.Tune),
        Triple(AuroraFreeFlowTab.AURORA_HUB, R.string.aurora_ff_tab_aurora, Icons.Outlined.AutoAwesome),
        Triple(AuroraFreeFlowTab.DEVICE, R.string.aurora_ff_tab_device, Icons.Outlined.PhoneAndroid),
    )
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            entries.forEach { (tab, labelRes, icon) ->
                val selected = tab == selectedTab
                val containerColor = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    Color.Transparent
                }
                val contentColor = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
                Surface(
                    onClick = { onSelectTab(tab) },
                    shape = RoundedCornerShape(24.dp),
                    color = containerColor,
                    modifier = Modifier.weight(1f),
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = stringResource(labelRes),
                            tint = contentColor,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AddFreeFlowCardDialog(
    candidates: List<CapturedPreferenceItem>,
    onAdd: (CapturedPreferenceItem) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.aurora_ff_add_card_title)) },
        text = {
            if (candidates.isEmpty()) {
                Text(stringResource(R.string.aurora_ff_all_cards_added))
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.height(280.dp),
                ) {
                    items(candidates, key = { it.key }) { item ->
                        Surface(
                            onClick = { onAdd(item) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.aurora_ff_edit_done))
            }
        },
    )
}
