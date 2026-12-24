package com.example.data.repository

import com.example.data.local.ConfigDao
import com.example.data.local.SubscriptionDao
import com.example.data.model.BuiltInFeeds
import com.example.data.model.PingMode
import com.example.data.model.ProxyConfigEntity
import com.example.data.model.SubscriptionEntity
import com.example.data.network.BatchPingSummary
import com.example.data.network.RealDelayResult
import com.example.data.network.RealDelayTester
import com.example.data.network.SubscriptionFetcher
import com.example.data.network.TcpPingTester
import com.example.data.parser.Base64Codec
import com.example.data.parser.ConfigParser
import kotlinx.coroutines.flow.Flow

data class SyncSummary(
    val updatedSources: Int,
    val failedSources: Int,
    val totalConfigsFound: Int,
    val newConfigsAdded: Int
)

class ConfigRepository(
    private val subscriptionDao: SubscriptionDao,
    private val configDao: ConfigDao,
    private val fetcher: SubscriptionFetcher = SubscriptionFetcher(),
    private val pingTester: TcpPingTester = TcpPingTester(),
    private val realDelayTester: RealDelayTester? = null
) {
    val subscriptionsFlow: Flow<List<SubscriptionEntity>> = subscriptionDao.observeAll()
    val configsFlow: Flow<List<ProxyConfigEntity>> = configDao.observeAll()
    val favoritesFlow: Flow<List<ProxyConfigEntity>> = configDao.observeFavorites()

    suspend fun ensureDefaultFeedsSeeded() {
        if (subscriptionDao.count() == 0) {
            subscriptionDao.insertAllIgnore(BuiltInFeeds.defaults)
        }
    }

    suspend fun addSubscription(name: String, url: String, isBuiltIn: Boolean = false): Result<Long> {
        val cleanUrl = url.trim()
        if (!isValidSubscriptionUrl(cleanUrl)) {
            return Result.failure(IllegalArgumentException("آدرس نامعتبر است"))
        }
        val existing = subscriptionDao.findByUrl(cleanUrl)
        if (existing != null) {
            return Result.failure(IllegalArgumentException("این سابسکریپشن قبلاً اضافه شده است"))
        }
        val cleanName = name.trim().ifBlank { deriveNameFromUrl(cleanUrl) }
        val id = subscriptionDao.insertIgnore(
            SubscriptionEntity(
                name = cleanName,
                url = cleanUrl,
                isEnabled = true,
                isBuiltInFeed = isBuiltIn
            )
        )
        return if (id > 0L) Result.success(id) else Result.failure(IllegalArgumentException("خطا در ذخیره سابسکریپشن"))
    }

    suspend fun updateSubscription(entity: SubscriptionEntity) {
        subscriptionDao.update(entity)
    }

    suspend fun setSubscriptionEnabled(id: Long, enabled: Boolean) {
        subscriptionDao.setEnabled(id, enabled)
    }

    suspend fun deleteSubscription(entity: SubscriptionEntity) {
        configDao.deleteAllBySubscription(entity.id)
        subscriptionDao.delete(entity)
    }

    suspend fun restoreBuiltInFeeds() {
        subscriptionDao.insertAllIgnore(BuiltInFeeds.defaults)
    }

    suspend fun refreshSingleSubscription(
        subscription: SubscriptionEntity,
        maxConfigsPerFeed: Int
    ): Result<Int> {
        val fetchResult = fetcher.fetch(subscription.url)
        val now = System.currentTimeMillis()

        return fetchResult.fold(
            onSuccess = { payload ->
                val parsed = ConfigParser.parseSubscriptionContent(
                    rawBody = payload.body,
                    subscriptionId = subscription.id,
                    sourceName = subscription.name,
                    maxCount = maxConfigsPerFeed
                )
                // Preserve favorite configs belonging to this subscription
                configDao.deleteNonFavoritesBySubscription(subscription.id)
                val insertedIds = if (parsed.isNotEmpty()) {
                    configDao.insertAllIgnore(parsed)
                } else emptyList()
                val newAdded = insertedIds.count { it > 0L }

                val userInfo = payload.userInfo
                subscriptionDao.update(
                    subscription.copy(
                        lastUpdatedAt = now,
                        lastConfigCount = parsed.size,
                        lastStatus = if (parsed.isNotEmpty()) "${parsed.size} کانفیگ دریافت شد" else "کانفیگ معتبری یافت نشد",
                        isError = parsed.isEmpty(),
                        uploadBytes = userInfo?.uploadBytes ?: subscription.uploadBytes,
                        downloadBytes = userInfo?.downloadBytes ?: subscription.downloadBytes,
                        totalBytes = userInfo?.totalBytes ?: subscription.totalBytes,
                        expireTimestampSec = userInfo?.expireTimestampSec ?: subscription.expireTimestampSec
                    )
                )
                Result.success(newAdded)
            },
            onFailure = { err ->
                subscriptionDao.update(
                    subscription.copy(
                        lastUpdatedAt = now,
                        lastStatus = err.message ?: "خطا در بروزرسانی",
                        isError = true
                    )
                )
                Result.failure(err)
            }
        )
    }

    suspend fun refreshAllEnabled(
        maxConfigsPerFeed: Int,
        onProgress: (current: Int, total: Int, subName: String) -> Unit
    ): SyncSummary {
        ensureDefaultFeedsSeeded()
        val enabled = subscriptionDao.getEnabled()
        if (enabled.isEmpty()) {
            return SyncSummary(0, 0, 0, 0)
        }
        var updated = 0
        var failed = 0
        var totalFound = 0
        var totalAdded = 0

        enabled.forEachIndexed { index, sub ->
            onProgress(index + 1, enabled.size, sub.name)
            val result = refreshSingleSubscription(sub, maxConfigsPerFeed)
            if (result.isSuccess) {
                updated++
                totalAdded += result.getOrDefault(0)
                totalFound += configDao.countForSubscription(sub.id)
            } else {
                failed++
            }
        }
        return SyncSummary(updated, failed, totalFound, totalAdded)
    }

    suspend fun importFromText(rawText: String): Int {
        val parsed = ConfigParser.parseSubscriptionContent(
            rawBody = rawText,
            subscriptionId = null,
            sourceName = "استخراج دستی",
            maxCount = 500
        )
        if (parsed.isEmpty()) return 0
        val inserted = configDao.insertAllIgnore(parsed)
        return inserted.count { it > 0L }
    }

    suspend fun toggleFavorite(config: ProxyConfigEntity) {
        configDao.setFavorite(config.id, !config.isFavorite)
    }

    suspend fun deleteConfig(id: Long) {
        configDao.deleteById(id)
    }

    suspend fun clearFailedConfigs(): Int = configDao.deleteFailedNonFavorites()

    suspend fun clearAllCache(): Int = configDao.deleteAllNonFavorites()

    fun getXrayVersion(): String? = realDelayTester?.getXrayVersion()

    suspend fun pingSingle(
        config: ProxyConfigEntity,
        timeoutMs: Int,
        mode: PingMode = PingMode.TCP,
        testUrl: String = RealDelayTester.DEFAULT_TEST_URL
    ): RealDelayResult {
        val effectiveMode = if (mode == PingMode.REAL_DELAY && realDelayTester != null) {
            PingMode.REAL_DELAY
        } else {
            PingMode.TCP
        }
        val result = if (effectiveMode == PingMode.REAL_DELAY) {
            realDelayTester!!.testSingle(config, timeoutMs, testUrl)
        } else {
            val ms = pingTester.pingSingle(config.host, config.port, timeoutMs)
            RealDelayResult(ms, if (ms < 0) "تایم‌اوت TCP" else null)
        }
        configDao.updatePing(config.id, result.delayMs, System.currentTimeMillis(), effectiveMode.storageKey)
        return result
    }

    suspend fun pingAll(
        configs: List<ProxyConfigEntity>,
        timeoutMs: Int,
        mode: PingMode = PingMode.TCP,
        testUrl: String = RealDelayTester.DEFAULT_TEST_URL,
        onProgress: (completed: Int, total: Int) -> Unit
    ): BatchPingSummary {
        val effectiveMode = if (mode == PingMode.REAL_DELAY && realDelayTester != null) {
            PingMode.REAL_DELAY
        } else {
            PingMode.TCP
        }
        return if (effectiveMode == PingMode.REAL_DELAY) {
            realDelayTester!!.testBatch(
                configs = configs,
                timeoutMs = timeoutMs,
                testUrl = testUrl,
                tcpPreFilter = pingTester
            ) { configId, result, completed, total ->
                configDao.updatePing(configId, result.delayMs, System.currentTimeMillis(), effectiveMode.storageKey)
                onProgress(completed, total)
            }
        } else {
            var healthy = 0
            var failed = 0
            val lock = Any()
            pingTester.pingBatch(
                configs = configs,
                timeoutMs = timeoutMs,
                concurrency = 12
            ) { configId, pingMs, completed, total ->
                synchronized(lock) {
                    if (pingMs >= 0) healthy++ else failed++
                }
                configDao.updatePing(configId, pingMs, System.currentTimeMillis(), effectiveMode.storageKey)
                onProgress(completed, total)
            }
            BatchPingSummary(
                testedCount = configs.size,
                healthyCount = healthy,
                failedCount = failed,
                topError = if (healthy == 0 && failed > 0) "تایم‌اوت TCP" else null
            )
        }
    }

    fun buildPlainExport(configs: List<ProxyConfigEntity>): String =
        configs.joinToString("\n") { it.rawUri }

    fun buildBase64Export(configs: List<ProxyConfigEntity>): String =
        Base64Codec.encodeToString(buildPlainExport(configs))

    fun isValidSubscriptionUrl(url: String): Boolean {
        val u = url.trim().lowercase()
        return (u.startsWith("https://") || u.startsWith("http://")) && u.length > 10 && !u.contains(" ")
    }

    private fun deriveNameFromUrl(url: String): String {
        val host = url.substringAfter("://").substringBefore('/').substringBefore('?')
        return host.ifBlank { "سابسکریپشن جدید" }
    }
}
