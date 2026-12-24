package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.UserPreferences
import com.example.data.local.UserSettings
import com.example.data.model.PingMode
import com.example.data.model.ProxyConfigEntity
import com.example.data.model.ProxyProtocol
import com.example.data.model.SortOption
import com.example.data.model.SubscriptionEntity
import com.example.data.network.RealDelayTester
import com.example.data.repository.ConfigRepository
import com.example.ui.theme.AppThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SyncProgress(
    val isRunning: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val currentSourceName: String = ""
)

data class PingProgress(
    val isRunning: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0,
    val mode: PingMode = PingMode.REAL_DELAY
)

data class DiscoverStats(
    val totalConfigs: Int = 0,
    val healthyCount: Int = 0,
    val failedCount: Int = 0,
    val bestPingMs: Int? = null,
    val enabledSourcesCount: Int = 0
)

data class ExportPayload(
    val title: String,
    val configs: List<ProxyConfigEntity>
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val database = AppDatabase.getInstance(application)
    private val preferences = UserPreferences(application)
    private val realDelayTester = RealDelayTester(application)
    private val repository = ConfigRepository(
        subscriptionDao = database.subscriptionDao(),
        configDao = database.configDao(),
        realDelayTester = realDelayTester
    )

    private val _xrayVersion = MutableStateFlow<String?>(null)
    val xrayVersion: StateFlow<String?> = _xrayVersion.asStateFlow()
    private var xrayVersionRequested = false

    fun loadXrayVersionIfNeeded() {
        if (xrayVersionRequested) return
        xrayVersionRequested = true
        viewModelScope.launch(Dispatchers.IO) {
            _xrayVersion.value = repository.getXrayVersion()
        }
    }

    val settings: StateFlow<UserSettings> = preferences.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = UserSettings()
    )

    val subscriptions: StateFlow<List<SubscriptionEntity>> = repository.subscriptionsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val allConfigs: StateFlow<List<ProxyConfigEntity>> = repository.configsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val favorites: StateFlow<List<ProxyConfigEntity>> = repository.favoritesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedProtocol = MutableStateFlow<ProxyProtocol?>(null)
    val selectedProtocol: StateFlow<ProxyProtocol?> = _selectedProtocol.asStateFlow()

    private val _sortOption = MutableStateFlow(SortOption.PING)
    val sortOption: StateFlow<SortOption> = _sortOption.asStateFlow()

    private val _syncProgress = MutableStateFlow(SyncProgress())
    val syncProgress: StateFlow<SyncProgress> = _syncProgress.asStateFlow()

    private val _pingProgress = MutableStateFlow(PingProgress())
    val pingProgress: StateFlow<PingProgress> = _pingProgress.asStateFlow()

    private val _pingingConfigIds = MutableStateFlow<Set<Long>>(emptySet())
    val pingingConfigIds: StateFlow<Set<Long>> = _pingingConfigIds.asStateFlow()

    private val _refreshingSubIds = MutableStateFlow<Set<Long>>(emptySet())
    val refreshingSubIds: StateFlow<Set<Long>> = _refreshingSubIds.asStateFlow()

    private val _selectedConfigForDetail = MutableStateFlow<ProxyConfigEntity?>(null)
    val selectedConfigForDetail: StateFlow<ProxyConfigEntity?> = _selectedConfigForDetail.asStateFlow()

    private val _selectedConfigForQr = MutableStateFlow<ProxyConfigEntity?>(null)
    val selectedConfigForQr: StateFlow<ProxyConfigEntity?> = _selectedConfigForQr.asStateFlow()

    private val _exportPayload = MutableStateFlow<ExportPayload?>(null)
    val exportPayload: StateFlow<ExportPayload?> = _exportPayload.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var syncJob: Job? = null
    private var pingJob: Job? = null

    val filteredConfigs: StateFlow<List<ProxyConfigEntity>> = combine(
        allConfigs,
        searchQuery,
        selectedProtocol,
        sortOption,
        settings
    ) { configs, query, protocol, sort, userSettings ->
        val q = query.trim().lowercase()
        val filtered = configs.filter { cfg ->
            if (userSettings.hideFailedConfigs && cfg.isFailed) return@filter false
            if (protocol != null && cfg.protocolEnum != protocol) return@filter false
            if (q.isNotEmpty()) {
                cfg.name.lowercase().contains(q) ||
                    cfg.host.lowercase().contains(q) ||
                    cfg.countryLabel.lowercase().contains(q) ||
                    cfg.protocol.lowercase().contains(q) ||
                    cfg.sourceName.lowercase().contains(q)
            } else true
        }
        when (sort) {
            SortOption.PING -> filtered.sortedWith(
                compareBy<ProxyConfigEntity>(
                    {
                        when {
                            it.isReachable -> 0
                            it.isFailed -> 1
                            else -> 2
                        }
                    },
                    { it.pingMs?.takeIf { ms -> ms >= 0 } ?: Int.MAX_VALUE },
                    { -it.addedAt }
                )
            )
            SortOption.NEWEST -> filtered.sortedByDescending { it.addedAt }
            SortOption.NAME -> filtered.sortedBy { it.name.lowercase() }
            SortOption.PROTOCOL -> filtered.sortedWith(compareBy({ it.protocol }, { it.name.lowercase() }))
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val stats: StateFlow<DiscoverStats> = combine(allConfigs, subscriptions) { configs, subs ->
        val healthy = configs.filter { it.isReachable }
        DiscoverStats(
            totalConfigs = configs.size,
            healthyCount = healthy.size,
            failedCount = configs.count { it.isFailed },
            bestPingMs = healthy.minOfOrNull { it.pingMs ?: Int.MAX_VALUE },
            enabledSourcesCount = subs.count { it.isEnabled }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DiscoverStats()
    )

    init {
        viewModelScope.launch {
            repository.ensureDefaultFeedsSeeded()
            val currentSettings = preferences.settings.first()
            if (currentSettings.autoUpdateOnStart) {
                refreshAllEnabledSubscriptions()
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectProtocol(protocol: ProxyProtocol?) {
        _selectedProtocol.value = if (_selectedProtocol.value == protocol) null else protocol
    }

    fun setSortOption(option: SortOption) {
        _sortOption.value = option
    }

    fun showConfigDetail(config: ProxyConfigEntity?) {
        _selectedConfigForDetail.value = config
    }

    fun showConfigQr(config: ProxyConfigEntity?) {
        _selectedConfigForQr.value = config
    }

    fun showExportDialog(title: String, configs: List<ProxyConfigEntity>) {
        if (configs.isEmpty()) {
            emitMessage("کانفیگی برای خروجی گرفتن وجود ندارد")
            return
        }
        _exportPayload.value = ExportPayload(title, configs)
    }

    fun dismissExportDialog() {
        _exportPayload.value = null
    }

    fun refreshAllEnabledSubscriptions() {
        if (_syncProgress.value.isRunning) return
        syncJob = viewModelScope.launch {
            try {
                val maxPerFeed = settings.value.maxConfigsPerFeed
                _syncProgress.value = SyncProgress(isRunning = true, current = 0, total = 0)
                val summary = repository.refreshAllEnabled(maxPerFeed) { current, total, name ->
                    _syncProgress.value = SyncProgress(
                        isRunning = true,
                        current = current,
                        total = total,
                        currentSourceName = name
                    )
                }
                if (summary.updatedSources == 0 && summary.failedSources == 0) {
                    emitMessage("هیچ سابسکریپشن فعالی وجود ندارد")
                } else {
                    val base = "${summary.updatedSources} منبع بروزرسانی شد (${summary.totalConfigsFound} کانفیگ)"
                    val suffix = if (summary.failedSources > 0) " • ${summary.failedSources} خطا" else ""
                    emitMessage(base + suffix)
                }
            } catch (_: CancellationException) {
                emitMessage("دریافت کانفیگ‌ها متوقف شد")
            } finally {
                _syncProgress.value = SyncProgress(isRunning = false)
            }
        }
    }

    fun cancelSync() {
        syncJob?.cancel()
    }

    fun refreshSingleSubscription(subscription: SubscriptionEntity) {
        if (subscription.id in _refreshingSubIds.value) return
        viewModelScope.launch {
            _refreshingSubIds.value = _refreshingSubIds.value + subscription.id
            try {
                val result = repository.refreshSingleSubscription(
                    subscription,
                    settings.value.maxConfigsPerFeed
                )
                result.fold(
                    onSuccess = { added -> emitMessage("«${subscription.name}» بروز شد ($added جدید)") },
                    onFailure = { err -> emitMessage(err.message ?: "خطا در بروزرسانی منبع") }
                )
            } finally {
                _refreshingSubIds.value = _refreshingSubIds.value - subscription.id
            }
        }
    }

    fun addSubscription(name: String, url: String, onDone: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.addSubscription(name, url)
            result.fold(
                onSuccess = { id ->
                    emitMessage("سابسکریپشن اضافه شد")
                    onDone(true)
                    val added = subscriptions.value.find { it.id == id }
                    if (added != null) {
                        refreshSingleSubscription(added)
                    } else {
                        // Fallback refresh shortly after DB emission
                        val found = repository.subscriptionsFlow.first().find { it.id == id }
                        if (found != null) refreshSingleSubscription(found)
                    }
                },
                onFailure = { err ->
                    emitMessage(err.message ?: "آدرس نامعتبر است")
                    onDone(false)
                }
            )
        }
    }

    fun updateSubscription(entity: SubscriptionEntity, newName: String, newUrl: String, onDone: (Boolean) -> Unit = {}) {
        if (!repository.isValidSubscriptionUrl(newUrl)) {
            emitMessage("لطفاً یک آدرس معتبر HTTPS یا HTTP وارد کنید")
            onDone(false)
            return
        }
        viewModelScope.launch {
            repository.updateSubscription(
                entity.copy(
                    name = newName.trim().ifBlank { entity.name },
                    url = newUrl.trim()
                )
            )
            emitMessage("تغییرات ذخیره شد")
            onDone(true)
        }
    }

    fun setSubscriptionEnabled(subscription: SubscriptionEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.setSubscriptionEnabled(subscription.id, enabled)
        }
    }

    fun deleteSubscription(subscription: SubscriptionEntity) {
        viewModelScope.launch {
            repository.deleteSubscription(subscription)
            emitMessage("سابسکریپشن حذف شد")
        }
    }

    fun restoreBuiltInFeeds() {
        viewModelScope.launch {
            repository.restoreBuiltInFeeds()
            emitMessage("منابع عمومی پیش‌فرض بازیابی شدند")
        }
    }

    fun importFromText(rawText: String, onImported: (Int) -> Unit = {}) {
        viewModelScope.launch {
            val added = repository.importFromText(rawText)
            if (added > 0) {
                emitMessage("$added کانفیگ جدید استخراج و اضافه شد")
            } else {
                emitMessage("کانفیگ جدید یا معتبری در متن یافت نشد")
            }
            onImported(added)
        }
    }

    fun toggleFavorite(config: ProxyConfigEntity) {
        viewModelScope.launch {
            repository.toggleFavorite(config)
            _selectedConfigForDetail.value?.let { current ->
                if (current.id == config.id) {
                    _selectedConfigForDetail.value = current.copy(isFavorite = !current.isFavorite)
                }
            }
        }
    }

    fun deleteConfig(config: ProxyConfigEntity) {
        viewModelScope.launch {
            repository.deleteConfig(config.id)
            if (_selectedConfigForDetail.value?.id == config.id) {
                _selectedConfigForDetail.value = null
            }
            emitMessage("کانفیگ حذف شد")
        }
    }

    fun pingSingleConfig(config: ProxyConfigEntity) {
        if (config.id in _pingingConfigIds.value) return
        viewModelScope.launch {
            _pingingConfigIds.value = _pingingConfigIds.value + config.id
            val mode = settings.value.pingMode
            val testUrl = settings.value.realDelayTestUrl
            try {
                val result = repository.pingSingle(
                    config = config,
                    timeoutMs = settings.value.pingTimeoutMs,
                    mode = mode,
                    testUrl = testUrl
                )
                _selectedConfigForDetail.value?.let { current ->
                    if (current.id == config.id) {
                        _selectedConfigForDetail.value = current.copy(
                            pingMs = result.delayMs,
                            pingTestedAt = System.currentTimeMillis(),
                            pingType = mode.storageKey
                        )
                    }
                }
                if (!result.isSuccess && mode == PingMode.REAL_DELAY && !result.errorReason.isNullOrBlank()) {
                    emitMessage("تست واقعی ناموفق: ${result.errorReason}")
                }
            } finally {
                _pingingConfigIds.value = _pingingConfigIds.value - config.id
            }
        }
    }

    fun pingVisibleConfigs(targets: List<ProxyConfigEntity> = filteredConfigs.value) {
        if (_pingProgress.value.isRunning) return
        if (targets.isEmpty()) {
            emitMessage("کانفیگی برای تست پینگ وجود ندارد")
            return
        }
        val mode = settings.value.pingMode
        val testUrl = settings.value.realDelayTestUrl
        val batchLimit = if (mode == PingMode.REAL_DELAY) 100 else 180
        val untested = targets.filter { it.pingMs == null }
        val batch = if (untested.isNotEmpty()) {
            (untested + targets.filter { it.pingMs != null }).take(batchLimit)
        } else {
            targets.take(batchLimit)
        }
        pingJob = viewModelScope.launch {
            try {
                _pingProgress.value = PingProgress(
                    isRunning = true,
                    completed = 0,
                    total = batch.size,
                    mode = mode
                )
                val summary = repository.pingAll(
                    configs = batch,
                    timeoutMs = settings.value.pingTimeoutMs,
                    mode = mode,
                    testUrl = testUrl
                ) { done, total ->
                    _pingProgress.value = PingProgress(
                        isRunning = true,
                        completed = done,
                        total = total,
                        mode = mode
                    )
                }
                val label = if (mode == PingMode.REAL_DELAY) "تست واقعی" else "تست TCP"
                if (summary.healthyCount > 0) {
                    emitMessage("$label: ${summary.healthyCount} سالم از ${summary.testedCount} کانفیگ")
                } else {
                    val reason = summary.topError?.let { " • علت: $it" }.orEmpty()
                    emitMessage("$label: ۰ سالم از ${summary.testedCount} کانفیگ$reason")
                }
            } catch (_: CancellationException) {
                emitMessage("تست پینگ متوقف شد")
            } finally {
                _pingProgress.value = PingProgress(isRunning = false, mode = mode)
            }
        }
    }

    fun cancelPing() {
        pingJob?.cancel()
    }

    fun buildPlainExport(configs: List<ProxyConfigEntity>): String = repository.buildPlainExport(configs)
    fun buildBase64Export(configs: List<ProxyConfigEntity>): String = repository.buildBase64Export(configs)

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { preferences.setThemeMode(mode) }
    }

    fun setPingTimeout(timeoutMs: Int) {
        viewModelScope.launch { preferences.setPingTimeoutMs(timeoutMs) }
    }

    fun setPingMode(mode: PingMode) {
        viewModelScope.launch { preferences.setPingMode(mode) }
    }

    fun setRealDelayTestUrl(url: String) {
        viewModelScope.launch { preferences.setRealDelayTestUrl(url) }
    }

    fun setAutoUpdateOnStart(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoUpdateOnStart(enabled) }
    }

    fun setHideFailedConfigs(hide: Boolean) {
        viewModelScope.launch { preferences.setHideFailedConfigs(hide) }
    }

    fun setMaxConfigsPerFeed(max: Int) {
        viewModelScope.launch { preferences.setMaxConfigsPerFeed(max) }
    }

    fun clearDeadConfigs() {
        viewModelScope.launch {
            val count = repository.clearFailedConfigs()
            emitMessage(if (count > 0) "$count کانفیگ تایم‌اوت حذف شد" else "کانفیگ تایم‌اوت یافت نشد")
        }
    }

    fun clearAllCache() {
        viewModelScope.launch {
            val count = repository.clearAllCache()
            emitMessage(if (count > 0) "$count کانفیگ از کش پاک شد" else "کش از قبل خالی بود")
        }
    }

    fun notifyMessage(text: String) = emitMessage(text)

    private fun emitMessage(text: String) {
        _messages.tryEmit(text)
    }
}
