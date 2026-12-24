package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.PingMode
import com.example.data.model.ProxyConfigEntity
import com.example.data.model.ProxyProtocol
import com.example.data.model.SortOption
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.ProxyConfigCard
import com.example.ui.components.protocolColors
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.LocalSignalColors
import com.example.ui.theme.MonoStatStyle
import com.example.ui.theme.NeonEmerald
import com.example.ui.theme.ObsidianVoid
import com.example.ui.viewmodel.DiscoverStats
import com.example.ui.viewmodel.PingProgress
import com.example.ui.viewmodel.SyncProgress

@Composable
fun DiscoverScreen(
    configs: List<ProxyConfigEntity>,
    allConfigsCount: Int,
    stats: DiscoverStats,
    searchQuery: String,
    selectedProtocol: ProxyProtocol?,
    sortOption: SortOption,
    pingMode: PingMode,
    syncProgress: SyncProgress,
    pingProgress: PingProgress,
    pingingConfigIds: Set<Long>,
    onSearchChange: (String) -> Unit,
    onSelectProtocol: (ProxyProtocol?) -> Unit,
    onSelectSort: (SortOption) -> Unit,
    onSelectPingMode: (PingMode) -> Unit,
    onFetchAll: () -> Unit,
    onCancelSync: () -> Unit,
    onPingAll: () -> Unit,
    onCancelPing: () -> Unit,
    onExportWorking: () -> Unit,
    onConfigClick: (ProxyConfigEntity) -> Unit,
    onPingSingle: (ProxyConfigEntity) -> Unit,
    onToggleFavorite: (ProxyConfigEntity) -> Unit,
    onCopyConfig: (ProxyConfigEntity) -> Unit,
    onShowQr: (ProxyConfigEntity) -> Unit,
    onShareConfig: (ProxyConfigEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val sig = LocalSignalColors.current
    var showSortMenu by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero telemetry banner card
        item(key = "hero") {
            DiscoverHeroCard(
                stats = stats,
                pingMode = pingMode,
                syncProgress = syncProgress,
                pingProgress = pingProgress,
                onSelectPingMode = onSelectPingMode,
                onFetchAll = onFetchAll,
                onCancelSync = onCancelSync,
                onPingAll = onPingAll,
                onCancelPing = onCancelPing,
                onExportWorking = onExportWorking
            )
        }

        // Animated progress status bar for sync or ping
        item(key = "progress_banner") {
            AnimatedVisibility(
                visible = syncProgress.isRunning || pingProgress.isRunning,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                val label = if (syncProgress.isRunning) {
                                    if (syncProgress.total > 0) {
                                        "دریافت (${syncProgress.current}/${syncProgress.total}): ${syncProgress.currentSourceName}"
                                    } else {
                                        "در حال اتصال به منابع..."
                                    }
                                } else if (pingProgress.mode == PingMode.REAL_DELAY) {
                                    "تست واقعی Xray (${pingProgress.completed}/${pingProgress.total})"
                                } else {
                                    "تست پینگ TCP (${pingProgress.completed}/${pingProgress.total})"
                                }
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TextButton(
                                onClick = if (syncProgress.isRunning) onCancelSync else onCancelPing,
                                modifier = Modifier.testTag("cancel_operation_button")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(stringResource(R.string.action_stop))
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        val progressValue = when {
                            syncProgress.isRunning && syncProgress.total > 0 ->
                                syncProgress.current.toFloat() / syncProgress.total.toFloat()
                            pingProgress.isRunning && pingProgress.total > 0 ->
                                pingProgress.completed.toFloat() / pingProgress.total.toFloat()
                            else -> -1f
                        }
                        if (progressValue >= 0f) {
                            LinearProgressIndicator(
                                progress = { progressValue.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }
                }
            }
        }

        // Search + Sort bar
        item(key = "search_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_configs_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(20.dp))
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.cd_clear_search),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = sig.borderSubtle
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("search_configs_input")
                )

                Box {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, sig.borderSubtle)
                    ) {
                        IconButton(
                            onClick = { showSortMenu = true },
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("sort_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = stringResource(R.string.cd_sort),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        SortOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(option.labelResId),
                                        fontWeight = if (option == sortOption) FontWeight.Bold else FontWeight.Normal,
                                        color = if (option == sortOption) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    onSelectSort(option)
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }
            }
        }

        // Protocol filter chips
        item(key = "protocol_filters") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedProtocol == null,
                    onClick = { onSelectProtocol(null) },
                    label = { Text(stringResource(R.string.filter_all)) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.testTag("filter_all")
                )
                ProxyProtocol.entries.forEach { protocol ->
                    val (accent, accentBg) = protocolColors(protocol)
                    val isSelected = selectedProtocol == protocol
                    FilterChip(
                        selected = isSelected,
                        onClick = { onSelectProtocol(protocol) },
                        label = {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(protocol.label, fontWeight = FontWeight.SemiBold)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accentBg,
                            selectedLabelColor = accent
                        ),
                        modifier = Modifier.testTag("filter_${protocol.scheme}")
                    )
                }
            }
        }

        // Results count header
        if (configs.isNotEmpty()) {
            item(key = "results_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "نمایش ${configs.size} کانفیگ",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "مرتب‌سازی: ${stringResource(sortOption.labelResId)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Empty states or config cards
        if (configs.isEmpty()) {
            item(key = "empty") {
                if (allConfigsCount == 0) {
                    EmptyStatePanel(
                        title = stringResource(R.string.empty_discover_title),
                        description = stringResource(R.string.empty_discover_desc),
                        actionLabel = stringResource(R.string.action_fetch_configs),
                        onAction = onFetchAll
                    )
                } else {
                    EmptyStatePanel(
                        title = stringResource(R.string.empty_filter_title),
                        description = stringResource(R.string.empty_filter_desc),
                        showIllustration = false
                    )
                }
            }
        } else {
            items(
                items = configs,
                key = { it.id }
            ) { config ->
                ProxyConfigCard(
                    config = config,
                    isPinging = config.id in pingingConfigIds,
                    onCardClick = { onConfigClick(config) },
                    onPingClick = { onPingSingle(config) },
                    onFavoriteClick = { onToggleFavorite(config) },
                    onCopyClick = { onCopyConfig(config) },
                    onQrClick = { onShowQr(config) },
                    onShareClick = { onShareConfig(config) }
                )
            }
        }
    }
}

@Composable
private fun DiscoverHeroCard(
    stats: DiscoverStats,
    pingMode: PingMode,
    syncProgress: SyncProgress,
    pingProgress: PingProgress,
    onSelectPingMode: (PingMode) -> Unit,
    onFetchAll: () -> Unit,
    onCancelSync: () -> Unit,
    onPingAll: () -> Unit,
    onCancelPing: () -> Unit,
    onExportWorking: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = ObsidianVoid,
        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Image(
                painter = painterResource(id = R.drawable.img_network_hero),
                contentDescription = stringResource(R.string.cd_hero_bg),
                contentScale = ContentScale.Crop,
                alpha = 0.55f,
                modifier = Modifier
                    .fillMaxWidth()
                    .matchParentSize()
            )
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ObsidianVoid.copy(alpha = 0.45f),
                                ObsidianVoid.copy(alpha = 0.88f)
                            )
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                // App title row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(ElectricCyan.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Radar,
                                contentDescription = null,
                                tint = ElectricCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.discover_title),
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White
                            )
                            Text(
                                text = "${stats.enabledSourcesCount} منبع فعال",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFB8CCE0)
                            )
                        }
                    }

                    // Export icon button (full 48dp touch target)
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.1f))
                            .clickable(onClick = onExportWorking)
                            .testTag("hero_export_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FileDownload,
                            contentDescription = stringResource(R.string.action_export_working),
                            tint = ElectricCyan,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // 3-column live telemetry stats
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HeroStatTile(
                        label = stringResource(R.string.stat_total_configs),
                        value = stats.totalConfigs.toString(),
                        accent = Color.White,
                        modifier = Modifier.weight(1f)
                    )
                    HeroStatTile(
                        label = stringResource(R.string.stat_healthy_configs),
                        value = stats.healthyCount.toString(),
                        accent = NeonEmerald,
                        modifier = Modifier.weight(1f)
                    )
                    HeroStatTile(
                        label = stringResource(R.string.stat_best_ping),
                        value = stats.bestPingMs?.let { "${it}ms" } ?: "--",
                        accent = ElectricCyan,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Quick mode toggle: Real Delay (Xray) vs fast TCP Ping
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val isReal = pingMode == PingMode.REAL_DELAY
                    FilterChip(
                        selected = isReal,
                        onClick = { onSelectPingMode(PingMode.REAL_DELAY) },
                        label = {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Text(
                                    text = stringResource(R.string.ping_mode_real),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = NeonEmerald.copy(alpha = 0.22f),
                            selectedLabelColor = NeonEmerald,
                            containerColor = Color.White.copy(alpha = 0.06f),
                            labelColor = Color(0xFFB8CCE0)
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isReal,
                            borderColor = Color.White.copy(alpha = 0.14f),
                            selectedBorderColor = NeonEmerald.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("mode_real_delay_chip")
                    )
                    FilterChip(
                        selected = !isReal,
                        onClick = { onSelectPingMode(PingMode.TCP) },
                        label = {
                            Text(
                                text = stringResource(R.string.ping_mode_tcp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricCyan.copy(alpha = 0.22f),
                            selectedLabelColor = ElectricCyan,
                            containerColor = Color.White.copy(alpha = 0.06f),
                            labelColor = Color(0xFFB8CCE0)
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = !isReal,
                            borderColor = Color.White.copy(alpha = 0.14f),
                            selectedBorderColor = ElectricCyan.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .weight(0.8f)
                            .testTag("mode_tcp_ping_chip")
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Action buttons row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = if (syncProgress.isRunning) onCancelSync else onFetchAll,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (syncProgress.isRunning) Color(0xFFFB7185) else ElectricCyan,
                            contentColor = ObsidianVoid
                        ),
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                            .testTag("fetch_configs_button")
                    ) {
                        Icon(
                            imageVector = if (syncProgress.isRunning) Icons.Filled.Stop else Icons.Filled.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (syncProgress.isRunning) stringResource(R.string.action_stop)
                            else stringResource(R.string.action_fetch_configs),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }

                    Button(
                        onClick = if (pingProgress.isRunning) onCancelPing else onPingAll,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (pingProgress.isRunning) Color(0xFFFB7185)
                            else if (pingMode == PingMode.REAL_DELAY) NeonEmerald.copy(alpha = 0.9f)
                            else Color.White.copy(alpha = 0.14f),
                            contentColor = if (pingProgress.isRunning || pingMode == PingMode.REAL_DELAY) ObsidianVoid
                            else Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("ping_all_button")
                    ) {
                        Icon(
                            imageVector = if (pingProgress.isRunning) Icons.Filled.Stop else Icons.Filled.Speed,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                pingProgress.isRunning -> stringResource(R.string.action_stop)
                                pingMode == PingMode.REAL_DELAY -> stringResource(R.string.action_ping_all)
                                else -> stringResource(R.string.action_ping_tcp)
                            },
                            fontWeight = FontWeight.Bold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Text(
                text = value,
                style = MonoStatStyle,
                color = accent,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFB8CCE0),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
