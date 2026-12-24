package com.example.data.network

import com.example.data.parser.Base64Codec
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.Locale

/**
 * Builds and sanitizes Xray-core v26+ outbound JSON objects.
 *
 * Why a pure-Kotlin builder is preferred over libXray's convertShareLinksToXrayJson:
 * Go's json.Marshal on *conf.Config emits non-omitempty fields (including "allowInsecure": false,
 * nulls, and unused transport structs) that fail Xray-core v26.6+ infra/conf/serial re-parsing.
 */
object XrayOutboundSanitizer {

    private val REMOVED_KEYS = setOf("allowInsecure", "ipsBlocked", "sendThrough", "targetStrategy")
    private val IPV4_REGEX = Regex("""^(\d{1,3}\.){3}\d{1,3}$""")
    private val VALID_VMESS_CIPHERS = setOf("auto", "aes-128-gcm", "chacha20-poly1305", "none", "zero")
    private val ALL_TRANSPORT_SETTINGS = setOf(
        "rawSettings", "tcpSettings", "kcpSettings", "wsSettings",
        "httpSettings", "quicSettings", "grpcSettings", "httpupgradeSettings",
        "xhttpSettings", "splithttpSettings", "dsSettings"
    )

    /**
     * Mutates and returns [outbound] ready for Xray-core v26.6+.
     * Removes deprecated keys, nulls, and mismatched transport/security blocks.
     */
    fun sanitizeForXray26(outbound: JSONObject): JSONObject {
        cleanNodeRecursively(outbound, REMOVED_KEYS)
        outbound.put("tag", "proxy")

        outbound.optJSONObject("streamSettings")?.let { stream ->
            val rawNet = stream.optString("network", "tcp").trim().lowercase(Locale.US)
            val normalizedNet = when (rawNet) {
                "raw" -> "tcp"
                "websocket" -> "ws"
                "splithttp" -> "xhttp"
                "h2" -> "http"
                "" -> "tcp"
                else -> rawNet
            }
            stream.put("network", normalizedNet)

            // Keep only the transport settings block that matches the active network.
            val keepTransport = when (normalizedNet) {
                "tcp" -> setOf("tcpSettings", "rawSettings")
                "ws" -> setOf("wsSettings")
                "grpc" -> setOf("grpcSettings")
                "httpupgrade" -> setOf("httpupgradeSettings")
                "xhttp" -> setOf("xhttpSettings", "splithttpSettings")
                "http" -> setOf("httpSettings")
                "kcp" -> setOf("kcpSettings")
                "quic" -> setOf("quicSettings")
                else -> emptySet()
            }
            for (key in ALL_TRANSPORT_SETTINGS) {
                if (key !in keepTransport) {
                    stream.remove(key)
                }
            }

            val security = stream.optString("security", "none").trim().lowercase(Locale.US)
            when (security) {
                "reality" -> {
                    stream.optJSONObject("realitySettings")?.let { reality ->
                        if (reality.optString("fingerprint").isBlank()) {
                            reality.put("fingerprint", "chrome")
                        }
                    }
                    stream.remove("tlsSettings")
                }
                "tls" -> {
                    stream.optJSONObject("tlsSettings")?.let { tls ->
                        val alpn = tls.optJSONArray("alpn")
                        if (alpn != null && alpn.length() == 0) {
                            tls.remove("alpn")
                        }
                    }
                    stream.remove("realitySettings")
                }
                else -> {
                    stream.remove("tlsSettings")
                    stream.remove("realitySettings")
                }
            }
        }
        return outbound
    }

    private fun cleanNodeRecursively(node: Any?, keysToRemove: Set<String>) {
        when (node) {
            is JSONObject -> {
                val keys = ArrayList<String>()
                val it = node.keys()
                while (it.hasNext()) {
                    keys.add(it.next())
                }
                for (key in keys) {
                    val value = node.opt(key)
                    if (key in keysToRemove || value == null || value === JSONObject.NULL) {
                        node.remove(key)
                    } else {
                        cleanNodeRecursively(value, keysToRemove)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    cleanNodeRecursively(node.opt(i), keysToRemove)
                }
            }
        }
    }

    fun isIpLiteral(host: String): Boolean {
        val cleaned = host.trim().removeSurrounding("[", "]")
        if (cleaned.isEmpty()) return false
        if (IPV4_REGEX.matches(cleaned)) {
            return cleaned.split('.').all { part ->
                val v = part.toIntOrNull()
                v != null && v in 0..255
            }
        }
        return cleaned.contains(':') && cleaned.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
    }

    fun extractServerAddress(outbound: JSONObject): String? {
        val settings = outbound.optJSONObject("settings") ?: return null
        val vnext = settings.optJSONArray("vnext")
        if (vnext != null && vnext.length() > 0) {
            return vnext.optJSONObject(0)?.optString("address")?.takeIf { it.isNotBlank() }
        }
        val servers = settings.optJSONArray("servers")
        if (servers != null && servers.length() > 0) {
            return servers.optJSONObject(0)?.optString("address")?.takeIf { it.isNotBlank() }
        }
        return settings.optString("address").takeIf { it.isNotBlank() }
    }

    /**
     * Replaces the outbound's server address with [resolvedIp] while preserving [originalHost]
     * in TLS/REALITY SNI and transport Host/authority headers whenever they are not already set.
     */
    fun replaceServerAddressPreservingHeaders(
        outbound: JSONObject,
        originalHost: String,
        resolvedIp: String
    ) {
        if (originalHost.isBlank() || resolvedIp.isBlank()) return

        outbound.optJSONObject("streamSettings")?.let { stream ->
            when (stream.optString("security", "").lowercase(Locale.US)) {
                "tls" -> stream.optJSONObject("tlsSettings")?.let { tls ->
                    if (tls.optString("serverName").isBlank()) {
                        tls.put("serverName", originalHost)
                    }
                }
                "reality" -> stream.optJSONObject("realitySettings")?.let { reality ->
                    if (reality.optString("serverName").isBlank()) {
                        reality.put("serverName", originalHost)
                    }
                }
            }
            stream.optJSONObject("wsSettings")?.let { ws ->
                val headers = ws.optJSONObject("headers")
                val existingHeaderHost = headers?.optString("Host").orEmpty()
                    .ifBlank { headers?.optString("host").orEmpty() }
                if (existingHeaderHost.isBlank() && ws.optString("host").isBlank()) {
                    val targetHeaders = headers ?: JSONObject().also { ws.put("headers", it) }
                    targetHeaders.put("Host", originalHost)
                }
            }
            stream.optJSONObject("httpupgradeSettings")?.let { hu ->
                if (hu.optString("host").isBlank()) {
                    hu.put("host", originalHost)
                }
            }
            stream.optJSONObject("xhttpSettings")?.let { xhttp ->
                if (xhttp.optString("host").isBlank()) {
                    xhttp.put("host", originalHost)
                }
            }
            stream.optJSONObject("grpcSettings")?.let { grpc ->
                if (grpc.optString("authority").isBlank()) {
                    grpc.put("authority", originalHost)
                }
            }
        }

        val settings = outbound.optJSONObject("settings") ?: return
        val vnext = settings.optJSONArray("vnext")
        if (vnext != null && vnext.length() > 0) {
            vnext.optJSONObject(0)?.put("address", resolvedIp)
            return
        }
        val servers = settings.optJSONArray("servers")
        if (servers != null && servers.length() > 0) {
            servers.optJSONObject(0)?.put("address", resolvedIp)
            return
        }
        if (settings.has("address")) {
            settings.put("address", resolvedIp)
        }
    }

    /**
     * Pure-Kotlin canonical Xray outbound builder for vless://, vmess://, trojan://, and ss://.
     */
    fun buildFallbackOutbound(rawUri: String): JSONObject? {
        val uri = rawUri.trim()
        val scheme = uri.substringBefore("://", "").lowercase(Locale.US)
        val outbound = when (scheme) {
            "vless" -> buildVlessOutbound(uri)
            "vmess" -> buildVmessOutbound(uri)
            "trojan" -> buildTrojanOutbound(uri)
            "ss" -> buildShadowsocksOutbound(uri)
            else -> null
        } ?: return null
        return sanitizeForXray26(outbound)
    }

    private fun buildVlessOutbound(uri: String): JSONObject? {
        val parsed = parseStandardUri(uri) ?: return null
        val stream = buildStreamSettings(parsed.params, defaultSecurity = "none")
        val net = stream.optString("network", "tcp")
        val sec = stream.optString("security", "none")

        val user = JSONObject().apply {
            put("id", parsed.userInfo)
            put("encryption", parsed.params["encryption"]?.ifBlank { "none" } ?: "none")
            val flow = parsed.params["flow"].orEmpty().trim()
            if (flow.isNotEmpty() && net == "tcp" && (sec == "tls" || sec == "reality")) {
                put("flow", flow)
            }
        }
        val vnext = JSONObject().apply {
            put("address", parsed.host)
            put("port", parsed.port)
            put("users", JSONArray().put(user))
        }
        return JSONObject().apply {
            put("tag", "proxy")
            put("protocol", "vless")
            put("settings", JSONObject().put("vnext", JSONArray().put(vnext)))
            put("streamSettings", stream)
        }
    }

    private fun buildTrojanOutbound(uri: String): JSONObject? {
        val parsed = parseStandardUri(uri) ?: return null
        val server = JSONObject().apply {
            put("address", parsed.host)
            put("port", parsed.port)
            put("password", parsed.userInfo)
        }
        return JSONObject().apply {
            put("tag", "proxy")
            put("protocol", "trojan")
            put("settings", JSONObject().put("servers", JSONArray().put(server)))
            put("streamSettings", buildStreamSettings(parsed.params, defaultSecurity = "tls"))
        }
    }

    private fun buildVmessOutbound(uri: String): JSONObject? {
        val payload = uri.substringAfter("://").substringBefore('#').trim()
        val jsonText = Base64Codec.decodeToString(payload) ?: return null
        val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        val host = obj.optString("add").trim()
        val port = obj.optString("port").trim().toIntOrNull() ?: obj.optInt("port", -1)
        val id = obj.optString("id").trim()
        if (host.isEmpty() || port !in 1..65535 || id.isEmpty()) return null

        val alterId = obj.optString("aid").trim().toIntOrNull() ?: obj.optInt("aid", 0)
        val rawCipher = obj.optString("scy").trim().lowercase(Locale.US)
        val cipher = if (rawCipher in VALID_VMESS_CIPHERS) rawCipher else "auto"
        val user = JSONObject().apply {
            put("id", id)
            put("alterId", alterId.coerceAtLeast(0))
            put("security", cipher)
        }
        val vnext = JSONObject().apply {
            put("address", host)
            put("port", port)
            put("users", JSONArray().put(user))
        }
        val params = LinkedHashMap<String, String>()
        params["type"] = obj.optString("net").ifBlank { "tcp" }
        params["security"] = if (obj.optString("tls").equals("tls", true)) "tls" else "none"
        params["sni"] = obj.optString("sni").ifBlank { obj.optString("host") }
        params["host"] = obj.optString("host")
        params["path"] = obj.optString("path")
        params["fp"] = obj.optString("fp")
        params["alpn"] = obj.optString("alpn")
        params["headertype"] = obj.optString("type")
        params["servicename"] = obj.optString("path")

        return JSONObject().apply {
            put("tag", "proxy")
            put("protocol", "vmess")
            put("settings", JSONObject().put("vnext", JSONArray().put(vnext)))
            put("streamSettings", buildStreamSettings(params, defaultSecurity = "none"))
        }
    }

    private fun buildShadowsocksOutbound(uri: String): JSONObject? {
        val body = uri.substringAfter("://").substringBefore('#').substringBefore('?')
        val (credentials, hostPort) = if ('@' in body) {
            val left = body.substringBeforeLast('@')
            val right = body.substringAfterLast('@')
            val decodedLeft = if (':' in left) {
                safeUrlDecode(left)
            } else {
                Base64Codec.decodeToString(left) ?: safeUrlDecode(left)
            }
            decodedLeft to right
        } else {
            val decoded = Base64Codec.decodeToString(body) ?: return null
            if ('@' !in decoded) return null
            decoded.substringBeforeLast('@') to decoded.substringAfterLast('@')
        }
        val sepIdx = credentials.indexOf(':')
        if (sepIdx <= 0) return null
        val method = credentials.substring(0, sepIdx).trim()
        val password = credentials.substring(sepIdx + 1)
        val (host, port) = parseHostPort(hostPort) ?: return null
        if (host.isEmpty() || port !in 1..65535 || method.isEmpty()) return null

        val server = JSONObject().apply {
            put("address", host)
            put("port", port)
            put("method", method)
            put("password", password)
        }
        return JSONObject().apply {
            put("tag", "proxy")
            put("protocol", "shadowsocks")
            put("settings", JSONObject().put("servers", JSONArray().put(server)))
        }
    }

    private fun buildStreamSettings(params: Map<String, String>, defaultSecurity: String): JSONObject {
        val rawNet = params["type"]?.lowercase(Locale.US)?.ifBlank { "tcp" } ?: "tcp"
        val network = when (rawNet) {
            "raw", "tcp" -> "tcp"
            "ws", "websocket" -> "ws"
            "grpc" -> "grpc"
            "httpupgrade" -> "httpupgrade"
            "xhttp", "splithttp" -> "xhttp"
            "h2", "http" -> "http"
            else -> "tcp"
        }
        val security = params["security"]?.lowercase(Locale.US)?.ifBlank { defaultSecurity } ?: defaultSecurity

        return JSONObject().apply {
            put("network", network)
            put("security", security)
            val sni = params["sni"]?.takeIf { it.isNotBlank() }
                ?: params["peer"]?.takeIf { it.isNotBlank() }
                ?: ""
            val fp = params["fp"]?.takeIf { it.isNotBlank() } ?: ""

            when (security) {
                "tls" -> {
                    val tls = JSONObject().apply {
                        if (sni.isNotEmpty()) put("serverName", sni)
                        if (fp.isNotEmpty()) put("fingerprint", fp)
                        val alpnRaw = params["alpn"].orEmpty()
                        if (alpnRaw.isNotBlank()) {
                            val arr = JSONArray()
                            alpnRaw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { arr.put(it) }
                            if (arr.length() > 0) put("alpn", arr)
                        }
                    }
                    put("tlsSettings", tls)
                }
                "reality" -> {
                    val reality = JSONObject().apply {
                        if (sni.isNotEmpty()) put("serverName", sni)
                        put("fingerprint", fp.ifBlank { "chrome" })
                        params["pbk"]?.takeIf { it.isNotBlank() }?.let { put("publicKey", it) }
                        params["sid"]?.let { put("shortId", it) }
                        params["spx"]?.takeIf { it.isNotBlank() }?.let { put("spiderX", it) }
                    }
                    put("realitySettings", reality)
                }
            }

            val hostHeader = params["host"].orEmpty()
            val path = params["path"].orEmpty()
            when (network) {
                "ws" -> {
                    val ws = JSONObject().apply {
                        if (path.isNotBlank()) put("path", path)
                        if (hostHeader.isNotBlank()) {
                            put("headers", JSONObject().put("Host", hostHeader))
                        }
                    }
                    put("wsSettings", ws)
                }
                "grpc" -> {
                    val serviceName = params["servicename"].orEmpty().ifBlank { path }
                    val grpc = JSONObject().apply {
                        if (serviceName.isNotBlank()) put("serviceName", serviceName)
                        if (params["mode"].equals("multi", true)) put("multiMode", true)
                        params["authority"]?.takeIf { it.isNotBlank() }?.let { put("authority", it) }
                    }
                    put("grpcSettings", grpc)
                }
                "httpupgrade" -> {
                    val hu = JSONObject().apply {
                        if (path.isNotBlank()) put("path", path)
                        if (hostHeader.isNotBlank()) put("host", hostHeader)
                    }
                    put("httpupgradeSettings", hu)
                }
                "xhttp" -> {
                    val xhttp = JSONObject().apply {
                        if (path.isNotBlank()) put("path", path)
                        if (hostHeader.isNotBlank()) put("host", hostHeader)
                        params["mode"]?.takeIf { it.isNotBlank() }?.let { put("mode", it) }
                    }
                    put("xhttpSettings", xhttp)
                }
                "http" -> {
                    val h2 = JSONObject().apply {
                        if (path.isNotBlank()) put("path", path)
                        if (hostHeader.isNotBlank()) {
                            val hosts = JSONArray()
                            hostHeader.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { hosts.put(it) }
                            if (hosts.length() > 0) put("host", hosts)
                        }
                    }
                    put("httpSettings", h2)
                }
            }
        }
    }

    private data class ParsedUri(
        val userInfo: String,
        val host: String,
        val port: Int,
        val params: Map<String, String>
    )

    private fun parseStandardUri(uri: String): ParsedUri? {
        val withoutScheme = uri.substringAfter("://")
        val beforeFragment = withoutScheme.substringBefore('#')
        val queryRaw = if ('?' in beforeFragment) beforeFragment.substringAfter('?') else ""
        val beforeQuery = beforeFragment.substringBefore('?')
        val authority = beforeQuery.substringBefore('/')
        if ('@' !in authority) return null
        val userInfo = safeUrlDecode(authority.substringBeforeLast('@'))
        val hostPort = authority.substringAfterLast('@')
        val (host, port) = parseHostPort(hostPort) ?: return null
        if (userInfo.isBlank() || host.isBlank() || port !in 1..65535) return null
        return ParsedUri(userInfo, host, port, parseQueryParams(queryRaw))
    }

    private fun parseHostPort(raw: String): Pair<String, Int>? {
        val cleaned = raw.trim().trimEnd('/')
        if (cleaned.startsWith('[')) {
            val closeIdx = cleaned.indexOf(']')
            if (closeIdx <= 1) return null
            val host = cleaned.substring(1, closeIdx)
            val port = cleaned.substring(closeIdx + 1).removePrefix(":").toIntOrNull() ?: return null
            return host to port
        }
        val colonIdx = cleaned.lastIndexOf(':')
        if (colonIdx <= 0) return null
        val host = cleaned.substring(0, colonIdx).trim()
        val port = cleaned.substring(colonIdx + 1).trim().toIntOrNull() ?: return null
        return host to port
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in query.split('&')) {
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = safeUrlDecode(pair.substring(0, idx)).lowercase(Locale.US)
                val value = safeUrlDecode(pair.substring(idx + 1))
                map[key] = value
            }
        }
        return map
    }

    private fun safeUrlDecode(raw: String): String {
        if (raw.isEmpty()) return ""
        return runCatching {
            URLDecoder.decode(raw.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(raw)
    }
}
