package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.RssFeed
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.components.ConfigDetailBottomSheet
import com.example.ui.components.ExportSubscriptionDialog
import com.example.ui.components.QrCodeDialog
import com.example.ui.components.copyToClipboard
import com.example.ui.components.shareText
import com.example.ui.screens.DiscoverScreen
import com.example.ui.screens.SavedScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SubscriptionsScreen
import com.example.ui.theme.ConfigYabTheme
import com.example.ui.viewmodel.MainViewModel

enum class AppTab(
    val routeId: String,
    val labelResId: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    DISCOVER("discover", R.string.nav_discover, Icons.Filled.Radar, Icons.Outlined.Radar),
    SUBSCRIPTIONS("subscriptions", R.string.nav_subscriptions, Icons.Filled.RssFeed, Icons.Outlined.RssFeed),
    SAVED("saved", R.string.nav_saved, Icons.Filled.Bookmark, Icons.Outlined.BookmarkBorder),
    SETTINGS("settings", R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ConfigYabApp()
        }
    }
}

@Composable
private fun ConfigYabApp(
    viewModel: MainViewModel = viewModel()
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val allConfigs by viewModel.allConfigs.collectAsStateWithLifecycle()
    val filteredConfigs by viewModel.filteredConfigs.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val selectedProtocol by viewModel.selectedProtocol.collectAsStateWithLifecycle()
    val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
    val syncProgress by viewModel.syncProgress.collectAsStateWithLifecycle()
    val pingProgress by viewModel.pingProgress.collectAsStateWithLifecycle()
    val pingingConfigIds by viewModel.pingingConfigIds.collectAsStateWithLifecycle()
    val refreshingSubIds by viewModel.refreshingSubIds.collectAsStateWithLifecycle()
    val selectedForDetail by viewModel.selectedConfigForDetail.collectAsStateWithLifecycle()
    val selectedForQr by viewModel.selectedConfigForQr.collectAsStateWithLifecycle()
    val exportPayload by viewModel.exportPayload.collectAsStateWithLifecycle()
    val xrayVersion by viewModel.xrayVersion.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(AppTab.DISCOVER) }
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingFileContent by remember { mutableStateOf<String?>(null) }

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        val content = pendingFileContent
        pendingFileContent = null
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { stream ->
                    stream.write(content.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                viewModel.notifyMessage(context.getString(R.string.msg_saved_file))
            }.onFailure {
                viewModel.notifyMessage("خطا در ذخیره فایل")
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(currentTab) {
        if (currentTab == AppTab.SETTINGS) {
            viewModel.loadXrayVersionIfNeeded()
        }
    }

    if (currentTab != AppTab.DISCOVER) {
        BackHandler {
            currentTab = AppTab.DISCOVER
        }
    }

    ConfigYabTheme(themeMode = settings.themeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            val openExportWorking = {
                val working = allConfigs.filter { it.isReachable }
                val list = working.ifEmpty { filteredConfigs }
                viewModel.showExportDialog(
                    title = if (working.isNotEmpty()) "خروجی کانفیگ‌های سالم" else "خروجی کانفیگ‌های فعلی",
                    configs = list
                )
            }

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                contentWindowInsets = WindowInsets.safeDrawing,
                bottomBar = {
                    if (!useRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelResId)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelResId)) },
                                    modifier = Modifier.testTag("nav_${tab.routeId}")
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxHeight()
                                .windowInsetsPadding(WindowInsets.statusBars)
                        ) {
                            AppTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelResId)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelResId)) },
                                    modifier = Modifier.testTag("rail_${tab.routeId}")
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        val contentModifier = Modifier
                            .fillMaxHeight()
                            .widthIn(max = 840.dp)

                        when (currentTab) {
                            AppTab.DISCOVER -> DiscoverScreen(
                                configs = filteredConfigs,
                                allConfigsCount = allConfigs.size,
                                stats = stats,
                                searchQuery = searchQuery,
                                selectedProtocol = selectedProtocol,
                                sortOption = sortOption,
                                pingMode = settings.pingMode,
                                syncProgress = syncProgress,
                                pingProgress = pingProgress,
                                pingingConfigIds = pingingConfigIds,
                                onSearchChange = viewModel::setSearchQuery,
                                onSelectProtocol = viewModel::selectProtocol,
                                onSelectSort = viewModel::setSortOption,
                                onSelectPingMode = viewModel::setPingMode,
                                onFetchAll = viewModel::refreshAllEnabledSubscriptions,
                                onCancelSync = viewModel::cancelSync,
                                onPingAll = { viewModel.pingVisibleConfigs(filteredConfigs) },
                                onCancelPing = viewModel::cancelPing,
                                onExportWorking = openExportWorking,
                                onConfigClick = viewModel::showConfigDetail,
                                onPingSingle = viewModel::pingSingleConfig,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onCopyConfig = {
                                    copyToClipboard(context, "config", it.rawUri)
                                    viewModel.notifyMessage(context.getString(R.string.msg_copied))
                                },
                                onShowQr = viewModel::showConfigQr,
                                onShareConfig = { shareText(context, it.rawUri, it.name) },
                                modifier = contentModifier
                            )

                            AppTab.SUBSCRIPTIONS -> SubscriptionsScreen(
                                subscriptions = subscriptions,
                                syncProgress = syncProgress,
                                refreshingSubIds = refreshingSubIds,
                                onUpdateAll = viewModel::refreshAllEnabledSubscriptions,
                                onRefreshSingle = viewModel::refreshSingleSubscription,
                                onToggleEnabled = viewModel::setSubscriptionEnabled,
                                onAddSubscription = viewModel::addSubscription,
                                onEditSubscription = viewModel::updateSubscription,
                                onDeleteSubscription = viewModel::deleteSubscription,
                                onRestoreBuiltIn = viewModel::restoreBuiltInFeeds,
                                onNotify = viewModel::notifyMessage,
                                modifier = contentModifier
                            )

                            AppTab.SAVED -> SavedScreen(
                                favorites = favorites,
                                pingingConfigIds = pingingConfigIds,
                                onExtractFromText = { text, onDone ->
                                    viewModel.importFromText(text) { added ->
                                        if (added > 0) onDone()
                                    }
                                },
                                onCopyAllFavorites = {
                                    val text = viewModel.buildPlainExport(favorites)
                                    copyToClipboard(context, "favorites", text)
                                    viewModel.notifyMessage(context.getString(R.string.msg_copied))
                                },
                                onExportFavorites = {
                                    viewModel.showExportDialog("خروجی نشان‌شده‌ها", favorites)
                                },
                                onConfigClick = viewModel::showConfigDetail,
                                onPingSingle = viewModel::pingSingleConfig,
                                onToggleFavorite = viewModel::toggleFavorite,
                                onCopyConfig = {
                                    copyToClipboard(context, "config", it.rawUri)
                                    viewModel.notifyMessage(context.getString(R.string.msg_copied))
                                },
                                onShowQr = viewModel::showConfigQr,
                                onShareConfig = { shareText(context, it.rawUri, it.name) },
                                onNotify = viewModel::notifyMessage,
                                modifier = contentModifier
                            )

                            AppTab.SETTINGS -> SettingsScreen(
                                settings = settings,
                                xrayVersion = xrayVersion,
                                onAutoUpdateChange = viewModel::setAutoUpdateOnStart,
                                onHideFailedChange = viewModel::setHideFailedConfigs,
                                onPingModeChange = viewModel::setPingMode,
                                onTestUrlChange = viewModel::setRealDelayTestUrl,
                                onPingTimeoutChange = viewModel::setPingTimeout,
                                onMaxPerFeedChange = viewModel::setMaxConfigsPerFeed,
                                onThemeModeChange = viewModel::setThemeMode,
                                onExportWorking = openExportWorking,
                                onClearDead = viewModel::clearDeadConfigs,
                                onClearCache = viewModel::clearAllCache,
                                modifier = contentModifier
                            )
                        }
                    }
                }
            }

            // Detail Bottom Sheet
            selectedForDetail?.let { config ->
                ConfigDetailBottomSheet(
                    config = config,
                    isPinging = config.id in pingingConfigIds,
                    onDismiss = { viewModel.showConfigDetail(null) },
                    onPing = { viewModel.pingSingleConfig(config) },
                    onToggleFavorite = { viewModel.toggleFavorite(config) },
                    onCopy = {
                        copyToClipboard(context, "config", config.rawUri)
                        viewModel.notifyMessage(context.getString(R.string.msg_copied))
                    },
                    onShowQr = { viewModel.showConfigQr(config) },
                    onShare = { shareText(context, config.rawUri, config.name) },
                    onDelete = { viewModel.deleteConfig(config) }
                )
            }

            // QR Code Dialog
            selectedForQr?.let { config ->
                QrCodeDialog(
                    config = config,
                    onDismiss = { viewModel.showConfigQr(null) },
                    onCopy = {
                        copyToClipboard(context, "config", config.rawUri)
                        viewModel.notifyMessage(context.getString(R.string.msg_copied))
                    },
                    onShare = { shareText(context, config.rawUri, config.name) }
                )
            }

            // Export Subscription Dialog
            exportPayload?.let { payload ->
                ExportSubscriptionDialog(
                    title = payload.title,
                    count = payload.configs.size,
                    onDismiss = viewModel::dismissExportDialog,
                    onCopyBase64 = {
                        val b64 = viewModel.buildBase64Export(payload.configs)
                        copyToClipboard(context, "subscription_base64", b64)
                        viewModel.notifyMessage("سابسکریپشن Base64 کپی شد")
                    },
                    onCopyPlain = {
                        val plain = viewModel.buildPlainExport(payload.configs)
                        copyToClipboard(context, "subscription_plain", plain)
                        viewModel.notifyMessage(context.getString(R.string.msg_copied))
                    },
                    onSharePlain = {
                        val plain = viewModel.buildPlainExport(payload.configs)
                        shareText(context, plain, payload.title)
                    },
                    onSaveFile = {
                        pendingFileContent = viewModel.buildBase64Export(payload.configs)
                        saveDocumentLauncher.launch("configyab_sub.txt")
                    }
                )
            }
        }
    }
}
