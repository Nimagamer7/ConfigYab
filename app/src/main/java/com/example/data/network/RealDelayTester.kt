package com.example.data.network

import android.content.Context
import android.util.Log
import com.example.data.model.ProxyConfigEntity
import com.example.data.parser.Base64Codec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import libXray.LibXray
import okhttp3.Call
import okhttp3.Callback
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlin.coroutines.resume

data class RealDelayResult(
    val delayMs: Int,
    val errorReason: String? = null
) {
    val isSuccess: Boolean get() = delayMs >= 0
}

data class BatchPingSummary(
    val testedCount: Int,
    val healthyCount: Int,
    val failedCount: Int,
    val topError: String? = null
)

/**
 * Performs true end-to-end proxy Real Delay measurements using the embedded Xray-core (libXray).
 *
 * Each config URI is converted into a validated, Xray-v26-sanitized outbound (removing the
 * deprecated "allowInsecure" key that Xray-core v26.6+ rejects fatally), started via
 * [LibXray.runXrayFromJSON] with a local loopback HTTP inbound, and probed via OkHttp using
 * HTTP CONNECT so the target hostname (e.g. www.gstatic.com) is resolved remotely by the proxy
 * instead of locally (bypassing DNS poisoning).
 */
class RealDelayTester(private val context: Context) {

    private val xrayDir: File by lazy {
        File(context.filesDir, "xray").apply { mkdirs() }
    }

    private val baseOkHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build()
    }

    // Xray-core manages a single global instance inside libgojni; serialize lifecycle cleanly.
    private val xrayMutex = Mutex()

    /**
     * Returns the embedded Xray-core version string, or null if the native library is unavailable.
     */
    fun getXrayVersion(): String? = runCatching {
        val rawResponse = LibXray.xrayVersion()
        val json = decodeResponseJson(rawResponse) ?: return null
        if (json.optBoolean("success", false)) {
            json.optString("data").takeIf { it.isNotBlank() }
        } else {
            null
        }
    }.getOrNull()

    /**
     * Measures real HTTPS proxy delay through [config] in milliseconds.
     */
    suspend fun testSingle(
        config: ProxyConfigEntity,
        timeoutMs: Int,
        testUrl: String = DEFAULT_TEST_URL
    ): RealDelayResult = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        xrayMutex.withLock {
            currentCoroutineContext().ensureActive()
            runRealDelayInternal(config, timeoutMs, testUrl)
        }
    }

    /**
     * Runs Real Delay tests across [configs], using a fast parallel TCP pre-filter for
     * TCP-transport protocols before running serialized Xray-core HTTP CONNECT probes on
     * reachable endpoints (and directly on UDP protocols such as Hysteria2).
     */
    suspend fun testBatch(
        configs: List<ProxyConfigEntity>,
        timeoutMs: Int,
        testUrl: String = DEFAULT_TEST_URL,
        tcpPreFilter: TcpPingTester? = null,
        onResult: suspend (configId: Long, result: RealDelayResult, completed: Int, total: Int) -> Unit
    ): BatchPingSummary = withContext(Dispatchers.IO) {
        if (configs.isEmpty()) {
            return@withContext BatchPingSummary(0, 0, 0, null)
        }
        val total = configs.size
        var completed = 0
        var healthyCount = 0
        var failedCount = 0
        val errorCounts = LinkedHashMap<String, Int>()

        fun recordError(reason: String?) {
            val key = reason?.trim()?.takeIf { it.isNotEmpty() } ?: return
            errorCounts[key] = (errorCounts[key] ?: 0) + 1
        }

        val candidatesForXray: List<ProxyConfigEntity>
        if (tcpPreFilter != null) {
            val udpConfigs = ArrayList<ProxyConfigEntity>()
            val tcpConfigs = ArrayList<ProxyConfigEntity>()
            for (cfg in configs) {
                when (cfg.protocol.lowercase(Locale.US)) {
                    "hy2", "hysteria2" -> udpConfigs.add(cfg)
                    "tuic" -> {
                        completed += 1
                        failedCount += 1
                        val res = RealDelayResult(-1, "پروتکل TUIC پشتیبانی نمی‌شود")
                        recordError(res.errorReason)
                        onResult(cfg.id, res, completed, total)
                    }
                    else -> tcpConfigs.add(cfg)
                }
            }

            val aliveTcp = ArrayList<ProxyConfigEntity>()
            val preFilterTimeout = minOf(timeoutMs, 2200).coerceAtLeast(1000)
            val tcpMap = HashMap<Long, Int>(tcpConfigs.size)
            val tcpLock = Any()
            tcpPreFilter.pingBatch(
                configs = tcpConfigs,
                timeoutMs = preFilterTimeout,
                concurrency = 12
            ) { configId, pingMs, _, _ ->
                synchronized(tcpLock) {
                    tcpMap[configId] = pingMs
                }
            }
            for (cfg in tcpConfigs) {
                currentCoroutineContext().ensureActive()
                val tcpMs = tcpMap[cfg.id] ?: -1
                if (tcpMs < 0) {
                    completed += 1
                    failedCount += 1
                    val res = RealDelayResult(-1, "پورت TCP بسته")
                    recordError(res.errorReason)
                    onResult(cfg.id, res, completed, total)
                } else {
                    aliveTcp.add(cfg)
                }
            }
            candidatesForXray = udpConfigs + aliveTcp
        } else {
            candidatesForXray = configs
        }

        for (config in candidatesForXray) {
            currentCoroutineContext().ensureActive()
            val result = xrayMutex.withLock {
                currentCoroutineContext().ensureActive()
                runRealDelayInternal(config, timeoutMs, testUrl)
            }
            completed += 1
            if (result.isSuccess) {
                healthyCount += 1
            } else {
                failedCount += 1
                recordError(result.errorReason)
            }
            onResult(config.id, result, completed, total)
        }

        val topError = errorCounts.maxByOrNull { it.value }?.key
        BatchPingSummary(
            testedCount = completed,
            healthyCount = healthyCount,
            failedCount = failedCount,
            topError = topError
        )
    }

    private suspend fun runRealDelayInternal(
        config: ProxyConfigEntity,
        timeoutMs: Int,
        testUrl: String
    ): RealDelayResult {
        val protocolLower = config.protocol.lowercase(Locale.US)
        if (protocolLower == "tuic") {
            return RealDelayResult(-1, "پروتکل TUIC پشتیبانی نمی‌شود")
        }

        val effectiveUrl = testUrl.trim().ifBlank { DEFAULT_TEST_URL }
        if (!effectiveUrl.startsWith("https://", ignoreCase = true)) {
            return RealDelayResult(-1, "آدرس تست باید HTTPS باشد")
        }

        // 1. Convert URI to outbound (libXray first, pure-Kotlin fallback second) and sanitize for Xray v26.
        val (outbound, convertErr) = convertUriToOutbound(config.rawUri)
        if (outbound == null) {
            Log.w(TAG, "Convert failed for ${config.name}: $convertErr")
            return RealDelayResult(-1, convertErr ?: "تبدیل کانفیگ ناموفق")
        }
        XrayOutboundSanitizer.sanitizeForXray26(outbound)

        // 2. Pre-resolve domain server addresses using Android native DNS to bypass Go's missing /etc/resolv.conf.
        val serverHost = XrayOutboundSanitizer.extractServerAddress(outbound)
        if (!serverHost.isNullOrBlank() && !XrayOutboundSanitizer.isIpLiteral(serverHost)) {
            val resolvedIp = resolveHostNative(serverHost)
            if (resolvedIp != null) {
                XrayOutboundSanitizer.replaceServerAddressPreservingHeaders(outbound, serverHost, resolvedIp)
            }
        }

        // 3. Allocate a free loopback port and build a minimal single-inbound HTTP proxy config.
        val localPort = allocateFreePort() ?: return RealDelayResult(-1, "پورت محلی آزاد نشد")
        val fullConfigJson = buildTestConfigJson(outbound, localPort)

        var xrayStarted = false
        return try {
            stopXrayQuietly()

            val encodedRunRequest = runCatching {
                LibXray.newXrayRunFromJSONRequest(xrayDir.absolutePath, fullConfigJson)
            }.getOrElse {
                val runRequestJson = JSONObject().apply {
                    put("datDir", xrayDir.absolutePath)
                    put("configJSON", fullConfigJson)
                }.toString()
                Base64Codec.encodeToString(runRequestJson)
            }
            val startRaw = LibXray.runXrayFromJSON(encodedRunRequest)
            val startResp = decodeResponseJson(startRaw)
            if (startResp == null || !startResp.optBoolean("success", false)) {
                val err = startResp?.optString("error")?.takeIf { it.isNotBlank() } ?: "خطای اجرای هسته Xray"
                Log.w(TAG, "Xray start failed for ${config.name}: $err")
                return RealDelayResult(-1, shortenError(err))
            }
            xrayStarted = true

            currentCoroutineContext().ensureActive()
            probeViaHttpProxy(localPort, effectiveUrl, timeoutMs.coerceIn(2000, 12000))
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "libXray native library unavailable", e)
            RealDelayResult(-1, "هسته Xray در دسترس نیست")
        } catch (e: Throwable) {
            Log.w(TAG, "Real delay error for ${config.name}: ${e.message}")
            RealDelayResult(-1, shortenError(e.message))
        } finally {
            if (xrayStarted) {
                stopXrayQuietly()
            }
        }
    }

    private suspend fun probeViaHttpProxy(
        localPort: Int,
        testUrl: String,
        timeoutMs: Int
    ): RealDelayResult {
        val client = baseOkHttpClient.newBuilder()
            .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", localPort)))
            .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .callTimeout(timeoutMs.toLong() + 1_000L, TimeUnit.MILLISECONDS)
            .connectionPool(ConnectionPool(0, 1, TimeUnit.MILLISECONDS))
            .build()

        val request = Request.Builder()
            .url(testUrl)
            .get()
            .header("Connection", "close")
            .header("Cache-Control", "no-cache")
            .header("User-Agent", "Mozilla/5.0")
            .build()

        val call = client.newCall(request)
        val startNs = System.nanoTime()
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation {
                runCatching { call.cancel() }
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (!cont.isActive) return
                    val reason = classifyNetworkError(e)
                    cont.resume(RealDelayResult(-1, reason))
                }

                override fun onResponse(call: Call, response: Response) {
                    val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
                    val code = response.code
                    response.close()
                    if (!cont.isActive) return
                    if (code in 200..299 || code == 301 || code == 302) {
                        cont.resume(RealDelayResult(elapsedMs, null))
                    } else {
                        cont.resume(RealDelayResult(-1, "HTTP $code"))
                    }
                }
            })
        }
    }

    private fun stopXrayQuietly() {
        runCatching {
            if (LibXray.getXrayState()) {
                LibXray.stopXray()
            }
        }
    }

    private fun convertUriToOutbound(rawUri: String): Pair<JSONObject?, String?> {
        val cleanUri = rawUri.trim()
        if (cleanUri.isEmpty()) return null to "لینک خالی است"

        // Prefer our canonical pure-Kotlin builder for standard protocols so we avoid Go's
        // non-omitempty round-trip fields (e.g. "allowInsecure": false, nulls) from libXray.
        val canonical = runCatching {
            XrayOutboundSanitizer.buildFallbackOutbound(cleanUri)
        }.getOrNull()
        if (canonical != null) {
            return canonical to null
        }

        var libError: String? = null
        val fromLib = runCatching {
            val encodedLink = Base64Codec.encodeToString(cleanUri)
            val rawResponse = LibXray.convertShareLinksToXrayJson(encodedLink)
            val envelope = decodeResponseJson(rawResponse)
            if (envelope == null) {
                libError = "پاسخ تبدیل نامعتبر"
                null
            } else if (!envelope.optBoolean("success", false)) {
                libError = envelope.optString("error").takeIf { it.isNotBlank() }?.let { shortenError(it) }
                null
            } else {
                val configObj = when {
                    envelope.optJSONObject("data") != null -> envelope.getJSONObject("data")
                    envelope.optString("data").isNotBlank() -> runCatching {
                        JSONObject(envelope.getString("data"))
                    }.getOrNull()
                    else -> null
                }
                val outbounds = configObj?.optJSONArray("outbounds")
                if (outbounds != null && outbounds.length() > 0) {
                    outbounds.optJSONObject(0)
                } else {
                    libError = "outbound یافت نشد"
                    null
                }
            }
        }.onFailure { e ->
            libError = shortenError(e.message)
        }.getOrNull()

        if (fromLib != null) return fromLib to null
        return null to (libError ?: "تبدیل کانفیگ ناموفق")
    }

    private fun resolveHostNative(host: String): String? = runCatching {
        val addresses = InetAddress.getAllByName(host)
        val ipv4 = addresses.firstOrNull { it is Inet4Address }
        (ipv4 ?: addresses.firstOrNull())?.hostAddress
    }.getOrNull()

    private fun buildTestConfigJson(outbound: JSONObject, localPort: Int): String {
        val root = JSONObject().apply {
            put("log", JSONObject().put("loglevel", "none"))
            put(
                "inbounds",
                JSONArray().put(
                    JSONObject().apply {
                        put("tag", "http-in")
                        put("protocol", "http")
                        put("listen", "127.0.0.1")
                        put("port", localPort)
                    }
                )
            )
            put(
                "outbounds",
                JSONArray()
                    .put(outbound)
                    .put(
                        JSONObject().apply {
                            put("tag", "direct")
                            put("protocol", "freedom")
                        }
                    )
            )
            put(
                "routing",
                JSONObject().apply {
                    put("domainStrategy", "AsIs")
                    put(
                        "rules",
                        JSONArray().put(
                            JSONObject().apply {
                                put("type", "field")
                                put("inboundTag", JSONArray().put("http-in"))
                                put("outboundTag", "proxy")
                            }
                        )
                    )
                }
            )
        }
        return root.toString()
    }

    private fun allocateFreePort(): Int? = runCatching {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { socket ->
            socket.reuseAddress = true
            socket.localPort
        }
    }.getOrNull()

    private fun classifyNetworkError(e: IOException): String = when (e) {
        is SocketTimeoutException -> "تایم‌اوت"
        is SSLException -> "خطای TLS/Handshake"
        is ConnectException -> "عدم اتصال به پروکسی"
        is UnknownHostException -> "خطای DNS"
        else -> {
            val msg = e.message.orEmpty()
            when {
                msg.contains("timeout", ignoreCase = true) -> "تایم‌اوت"
                msg.contains("503", ignoreCase = true) || msg.contains("502", ignoreCase = true) -> "خطای سرور پروکسی"
                msg.contains("unexpected end of stream", ignoreCase = true) ||
                    msg.contains("EOF", ignoreCase = true) ||
                    msg.contains("closed", ignoreCase = true) -> "اتصال بسته شد"
                msg.contains("reset", ignoreCase = true) -> "اتصال قطع شد"
                else -> shortenError(msg)
            }
        }
    }

    private fun shortenError(raw: String?): String {
        val clean = raw?.replace('\n', ' ')?.trim().orEmpty()
            .replace("infra/conf/serial: failed to parse json config > ", "")
            .replace("infra/conf/serial: failed to load config: ", "")
            .trim()
        if (clean.isEmpty()) return "ناموفق"
        return when {
            clean.contains("allowInsecure", ignoreCase = true) -> "خطای allowInsecure"
            clean.contains("Flow for Trojan", ignoreCase = true) -> "پارامتر flow نامعتبر"
            clean.contains("address already in use", ignoreCase = true) -> "پورت محلی مشغول"
            else -> if (clean.length > 140) clean.take(137) + "..." else clean
        }
    }

    companion object {
        private const val TAG = "RealDelayTester"
        const val DEFAULT_TEST_URL = "https://www.gstatic.com/generate_204"
        val PRESET_TEST_URLS: List<Pair<String, String>> = listOf(
            "gstatic 204" to "https://www.gstatic.com/generate_204",
            "Cloudflare 204" to "https://cp.cloudflare.com/generate_204",
            "Google 204" to "https://www.google.com/generate_204"
        )

        internal fun decodeResponseJson(rawResponse: String?): JSONObject? {
            if (rawResponse.isNullOrBlank()) return null
            val trimmed = rawResponse.trim()
            val jsonText = if (trimmed.startsWith("{")) {
                trimmed
            } else {
                Base64Codec.decodeToString(trimmed) ?: return null
            }
            return runCatching { JSONObject(jsonText) }.getOrNull()
        }

        internal fun parseDelayResponse(rawResponse: String?): Int {
            val json = decodeResponseJson(rawResponse) ?: return -1
            if (!json.optBoolean("success", false)) return -1
            val delay = json.optLong("data", -1L)
            return if (delay in 1L..9_999L) delay.toInt() else -1
        }
    }
}
