package com.example.data.network

import android.content.Context
import android.util.Log
import com.example.data.model.ProxyConfigEntity
import com.example.data.parser.Base64Codec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import libXray.LibXray
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.ServerSocket

/**
 * Performs true end-to-end proxy Real Delay measurements using the embedded Xray-core (libXray).
 *
 * Each config URI is converted into a validated Xray outbound, paired with a temporary local
 * SOCKS5 inbound on an ephemeral loopback port, and measured with Xray's HTTP delay prober
 * against [testUrl] (e.g. https://www.gstatic.com/generate_204).
 */
class RealDelayTester(private val context: Context) {

    private val xrayDir: File by lazy {
        File(context.filesDir, "xray").apply { mkdirs() }
    }

    private val tempConfigDir: File by lazy {
        File(context.cacheDir, "xray_test").apply { mkdirs() }
    }

    // Xray-core manages global runtime state inside libgojni; serialize ping invocations cleanly.
    private val pingMutex = Mutex()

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
     * Measures real HTTP proxy delay through [config] in milliseconds.
     * Returns positive ms on success, or -1 on conversion error, timeout, or unreachable node.
     */
    suspend fun testSingle(
        config: ProxyConfigEntity,
        timeoutMs: Int,
        testUrl: String = DEFAULT_TEST_URL
    ): Int = withContext(Dispatchers.IO) {
        currentCoroutineContext().ensureActive()
        pingMutex.withLock {
            currentCoroutineContext().ensureActive()
            runRealDelayInternal(config, timeoutMs, testUrl)
        }
    }

    /**
     * Runs sequential Real Delay tests across [configs] using a single serialized Xray lock
     * so temporary core instances never collide.
     *
     * Note: [tcpPreFilter] optionally checks raw TCP reachability before invoking Xray for
     * TCP-based configs, speeding up sweeps of large public subscription lists.
     */
    suspend fun testBatch(
        configs: List<ProxyConfigEntity>,
        timeoutMs: Int,
        testUrl: String = DEFAULT_TEST_URL,
        tcpPreFilter: TcpPingTester? = null,
        onResult: suspend (configId: Long, pingMs: Int, completed: Int, total: Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        if (configs.isEmpty()) return@withContext
        val total = configs.size
        var completed = 0

        for (config in configs) {
            currentCoroutineContext().ensureActive()

            // For TCP-transport protocols, skip dead ports immediately if a pre-filter is provided.
            val isUdpProtocol = config.protocol.equals("hy2", ignoreCase = true) ||
                config.protocol.equals("hysteria2", ignoreCase = true) ||
                config.protocol.equals("tuic", ignoreCase = true)

            val delayMs = if (!isUdpProtocol && tcpPreFilter != null) {
                val tcpCheckTimeout = minOf(timeoutMs, 2200).coerceAtLeast(1000)
                val tcpMs = tcpPreFilter.pingSingle(config.host, config.port, tcpCheckTimeout)
                if (tcpMs < 0) {
                    -1
                } else {
                    currentCoroutineContext().ensureActive()
                    pingMutex.withLock {
                        currentCoroutineContext().ensureActive()
                        runRealDelayInternal(config, timeoutMs, testUrl)
                    }
                }
            } else {
                pingMutex.withLock {
                    currentCoroutineContext().ensureActive()
                    runRealDelayInternal(config, timeoutMs, testUrl)
                }
            }

            completed += 1
            onResult(config.id, delayMs, completed, total)
        }
    }

    private fun runRealDelayInternal(
        config: ProxyConfigEntity,
        timeoutMs: Int,
        testUrl: String
    ): Int {
        var configFile: File? = null
        return try {
            val outbound = convertUriToOutbound(config.rawUri) ?: return -1
            val localPort = allocateFreePort() ?: return -1
            val fullConfigJson = buildTestConfigJson(outbound, localPort)

            configFile = File(tempConfigDir, "real_delay_${config.id}_${System.nanoTime()}.json")
            configFile.writeText(fullConfigJson, Charsets.UTF_8)

            val timeoutSec = (timeoutMs / 1000).coerceIn(2, 12)
            val pingRequestJson = JSONObject().apply {
                put("datDir", xrayDir.absolutePath)
                put("configPath", configFile.absolutePath)
                put("timeout", timeoutSec)
                put("url", testUrl.ifBlank { DEFAULT_TEST_URL })
                put("proxy", "socks5://127.0.0.1:$localPort")
            }.toString()

            val encodedRequest = Base64Codec.encodeToString(pingRequestJson)
            val rawResponse = LibXray.ping(encodedRequest)
            parseDelayResponse(rawResponse)
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnsatisfiedLinkError) {
            Log.e(TAG, "libXray native library unavailable", e)
            -1
        } catch (e: Throwable) {
            Log.w(TAG, "Real delay test failed for ${config.name}: ${e.message}")
            -1
        } finally {
            runCatching { configFile?.delete() }
        }
    }

    private fun convertUriToOutbound(rawUri: String): JSONObject? {
        val cleanUri = rawUri.trim()
        if (cleanUri.isEmpty()) return null
        val encodedLink = Base64Codec.encodeToString(cleanUri)
        val rawResponse = LibXray.convertShareLinksToXrayJson(encodedLink)
        val envelope = decodeResponseJson(rawResponse) ?: return null
        if (!envelope.optBoolean("success", false)) {
            return null
        }

        val configObj = when {
            envelope.optJSONObject("data") != null -> envelope.getJSONObject("data")
            envelope.optString("data").isNotBlank() -> runCatching {
                JSONObject(envelope.getString("data"))
            }.getOrNull()
            else -> null
        } ?: return null

        val outbounds = configObj.optJSONArray("outbounds") ?: return null
        if (outbounds.length() == 0) return null

        val outbound = outbounds.optJSONObject(0) ?: return null
        outbound.put("tag", "proxy")
        return outbound
    }

    private fun buildTestConfigJson(outbound: JSONObject, localPort: Int): String {
        val root = JSONObject().apply {
            put("log", JSONObject().put("loglevel", "none"))
            put(
                "inbounds",
                JSONArray().put(
                    JSONObject().apply {
                        put("tag", "socks-in")
                        put("protocol", "socks")
                        put("listen", "127.0.0.1")
                        put("port", localPort)
                        put(
                            "settings",
                            JSONObject().apply {
                                put("auth", "noauth")
                                put("udp", true)
                            }
                        )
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
                                put("inboundTag", JSONArray().put("socks-in"))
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
        ServerSocket(0).use { socket ->
            socket.reuseAddress = true
            socket.localPort
        }
    }.getOrNull()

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
