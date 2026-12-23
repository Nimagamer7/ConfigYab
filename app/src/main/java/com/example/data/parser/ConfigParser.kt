package com.example.data.parser

import com.example.data.model.ProxyConfigEntity
import com.example.data.model.ProxyProtocol
import com.example.data.model.SubscriptionUserInfo
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale

object ConfigParser {

    private val SCHEME_REGEX = Regex(
        """(vless|vmess|trojan|ss|hy2|hysteria2|tuic)://[^\s"'<>]+""",
        RegexOption.IGNORE_CASE
    )

    private val FLAG_EMOJI_REGEX = Regex("""[\uD83C][\uDDE6-\uDDFF][\uD83C][\uDDE6-\uDDFF]""")

    private val COUNTRY_KEYWORDS: List<Triple<List<String>, String, String>> = listOf(
        Triple(listOf("germany", "deutschland", "frankfurt", "berlin", "de"), "🇩🇪", "آلمان"),
        Triple(listOf("netherlands", "holland", "amsterdam", "nl"), "🇳🇱", "هلند"),
        Triple(listOf("united states", "usa", "america", "new york", "los angeles", "dallas", "chicago", "us"), "🇺🇸", "آمریکا"),
        Triple(listOf("united kingdom", "britain", "london", "uk", "gb"), "🇬🇧", "انگلستان"),
        Triple(listOf("france", "paris", "fr"), "🇫🇷", "فرانسه"),
        Triple(listOf("finland", "helsinki", "fi"), "🇫🇮", "فنلاند"),
        Triple(listOf("sweden", "stockholm", "se"), "🇸🇪", "سوئد"),
        Triple(listOf("switzerland", "zurich", "ch"), "🇨🇭", "سوئیس"),
        Triple(listOf("turkey", "istanbul", "ankara", "tr"), "🇹🇷", "ترکیه"),
        Triple(listOf("canada", "toronto", "montreal", "ca"), "🇨🇦", "کانادا"),
        Triple(listOf("singapore", "sg"), "🇸🇬", "سنگاپور"),
        Triple(listOf("japan", "tokyo", "osaka", "jp"), "🇯🇵", "ژاپن"),
        Triple(listOf("korea", "seoul", "kr"), "🇰🇷", "کره جنوبی"),
        Triple(listOf("hong kong", "hk"), "🇭🇰", "هنگ‌کنگ"),
        Triple(listOf("taiwan", "tw"), "🇹🇼", "تایوان"),
        Triple(listOf("russia", "moscow", "ru"), "🇷🇺", "روسیه"),
        Triple(listOf("poland", "warsaw", "pl"), "🇵🇱", "لهستان"),
        Triple(listOf("italy", "milan", "rome", "it"), "🇮🇹", "ایتالیا"),
        Triple(listOf("spain", "madrid", "es"), "🇪🇸", "اسپانیا"),
        Triple(listOf("austria", "vienna", "at"), "🇦🇹", "اتریش"),
        Triple(listOf("uae", "dubai", "emirates", "ae"), "🇦🇪", "امارات"),
        Triple(listOf("india", "mumbai", "delhi", "in"), "🇮🇳", "هند"),
        Triple(listOf("australia", "sydney", "au"), "🇦🇺", "استرالیا"),
        Triple(listOf("romania", "bucharest", "ro"), "🇷🇴", "رومانی"),
        Triple(listOf("ukraine", "kyiv", "ua"), "🇺🇦", "اوکراین"),
        Triple(listOf("norway", "oslo", "no"), "🇳🇴", "نروژ"),
        Triple(listOf("belgium", "brussels", "be"), "🇧🇪", "بلژیک"),
        Triple(listOf("ireland", "dublin", "ie"), "🇮🇪", "ایرلند"),
        Triple(listOf("iran", "tehran", "ir"), "🇮🇷", "ایران")
    )

    private val FLAG_TO_LABEL: Map<String, String> = mapOf(
        "🇩🇪" to "آلمان",
        "🇳🇱" to "هلند",
        "🇺🇸" to "آمریکا",
        "🇬🇧" to "انگلستان",
        "🇫🇷" to "فرانسه",
        "🇫🇮" to "فنلاند",
        "🇸🇪" to "سوئد",
        "🇨🇭" to "سوئیس",
        "🇹🇷" to "ترکیه",
        "🇨🇦" to "کانادا",
        "🇸🇬" to "سنگاپور",
        "🇯🇵" to "ژاپن",
        "🇰🇷" to "کره جنوبی",
        "🇭🇰" to "هنگ‌کنگ",
        "🇹🇼" to "تایوان",
        "🇷🇺" to "روسیه",
        "🇵🇱" to "لهستان",
        "🇮🇹" to "ایتالیا",
        "🇪🇸" to "اسپانیا",
        "🇦🇹" to "اتریش",
        "🇦🇪" to "امارات",
        "🇮🇳" to "هند",
        "🇦🇺" to "استرالیا",
        "🇷🇴" to "رومانی",
        "🇺🇦" to "اوکراین",
        "🇳🇴" to "نروژ",
        "🇧🇪" to "بلژیک",
        "🇮🇪" to "ایرلند",
        "🇮🇷" to "ایران"
    )

    /**
     * Parses a subscription body (either plain newline-separated URIs, Base64-encoded list, or messy text)
     * into deduplicated ProxyConfigEntity objects.
     */
    fun parseSubscriptionContent(
        rawBody: String,
        subscriptionId: Long? = null,
        sourceName: String = "",
        maxCount: Int = 200
    ): List<ProxyConfigEntity> {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return emptyList()

        val decodedText = if (containsProxyScheme(trimmed)) {
            trimmed
        } else {
            val candidate = trimmed.replace("\\s+".toRegex(), "")
            Base64Codec.decodeToString(candidate)?.takeIf { containsProxyScheme(it) } ?: trimmed
        }

        val matches = SCHEME_REGEX.findAll(decodedText)
            .map { it.value.trim().trimEnd(',', ';', ')') }
            .distinct()

        val result = ArrayList<ProxyConfigEntity>()
        val seenFingerprints = HashSet<String>()

        for (uri in matches) {
            if (result.size >= maxCount) break
            val parsed = parseSingleUri(uri, subscriptionId, sourceName) ?: continue
            if (seenFingerprints.add(parsed.fingerprint)) {
                result.add(parsed)
            }
        }
        return result
    }

    fun parseSingleUri(
        rawUri: String,
        subscriptionId: Long? = null,
        sourceName: String = ""
    ): ProxyConfigEntity? {
        val uri = rawUri.trim()
        val schemeEnd = uri.indexOf("://")
        if (schemeEnd <= 0) return null
        val protocol = ProxyProtocol.fromScheme(uri.substring(0, schemeEnd)) ?: return null

        return when (protocol) {
            ProxyProtocol.VMESS -> parseVmess(uri, subscriptionId, sourceName)
            ProxyProtocol.SS -> parseShadowsocks(uri, subscriptionId, sourceName)
            ProxyProtocol.VLESS,
            ProxyProtocol.TROJAN,
            ProxyProtocol.HY2,
            ProxyProtocol.TUIC -> parseStandardUri(protocol, uri, subscriptionId, sourceName)
        }
    }

    private fun parseStandardUri(
        protocol: ProxyProtocol,
        uri: String,
        subscriptionId: Long?,
        sourceName: String
    ): ProxyConfigEntity? {
        val withoutScheme = uri.substringAfter("://")
        val fragmentRaw = if ('#' in withoutScheme) withoutScheme.substringAfter('#') else ""
        val beforeFragment = if ('#' in withoutScheme) withoutScheme.substringBefore('#') else withoutScheme
        val queryRaw = if ('?' in beforeFragment) beforeFragment.substringAfter('?') else ""
        val beforeQuery = if ('?' in beforeFragment) beforeFragment.substringBefore('?') else beforeFragment

        val authorityPart = beforeQuery.substringBefore('/')
        val hostPortPart = if ('@' in authorityPart) authorityPart.substringAfterLast('@') else authorityPart
        val (host, port) = parseHostPort(hostPortPart) ?: return null
        if (host.isBlank() || port !in 1..65535) return null

        val params = parseQueryParams(queryRaw)
        val remark = safeUrlDecode(fragmentRaw).trim().ifBlank { "${protocol.label} • $host" }
        val security = when {
            !params["security"].isNullOrBlank() -> params["security"]!!.uppercase(Locale.US)
            protocol == ProxyProtocol.HY2 || protocol == ProxyProtocol.TUIC -> "TLS"
            protocol == ProxyProtocol.TROJAN -> "TLS"
            else -> ""
        }
        val network = params["type"]?.uppercase(Locale.US)
            ?: params["net"]?.uppercase(Locale.US)
            ?: if (protocol == ProxyProtocol.HY2 || protocol == ProxyProtocol.TUIC) "QUIC" else "TCP"
        val sni = params["sni"] ?: params["peer"] ?: params["host"] ?: ""
        val (flag, countryLabel) = detectCountry(remark, host)
        val userInfo = if ('@' in authorityPart) authorityPart.substringBeforeLast('@') else ""
        val fp = buildFingerprint(protocol.scheme, host, port, userInfo, security, network)

        return ProxyConfigEntity(
            rawUri = uri,
            protocol = protocol.scheme,
            name = remark.take(80),
            host = host,
            port = port,
            security = security,
            network = network,
            sni = sni,
            countryFlag = flag,
            countryLabel = countryLabel,
            subscriptionId = subscriptionId,
            sourceName = sourceName,
            fingerprint = fp
        )
    }

    private fun parseVmess(
        uri: String,
        subscriptionId: Long?,
        sourceName: String
    ): ProxyConfigEntity? {
        val payload = uri.substringAfter("://").substringBefore('#').trim()
        val jsonText = Base64Codec.decodeToString(payload) ?: return null
        val fields = parseSimpleJsonStrings(jsonText)

        val host = fields["add"]?.trim().orEmpty()
        val port = fields["port"]?.trim()?.toIntOrNull() ?: return null
        if (host.isBlank() || port !in 1..65535) return null

        val id = fields["id"].orEmpty()
        val remark = fields["ps"]?.trim().orEmpty().ifBlank { "VMess • $host" }
        val net = fields["net"]?.trim().orEmpty().uppercase(Locale.US).ifBlank { "TCP" }
        val tlsRaw = fields["tls"]?.trim().orEmpty()
        val security = if (tlsRaw.equals("tls", ignoreCase = true)) "TLS" else ""
        val sni = fields["sni"]?.takeIf { it.isNotBlank() } ?: fields["host"].orEmpty()
        val (flag, countryLabel) = detectCountry(remark, host)
        val fp = buildFingerprint(ProxyProtocol.VMESS.scheme, host, port, id, security, net)

        return ProxyConfigEntity(
            rawUri = uri,
            protocol = ProxyProtocol.VMESS.scheme,
            name = remark.take(80),
            host = host,
            port = port,
            security = security,
            network = net,
            sni = sni,
            countryFlag = flag,
            countryLabel = countryLabel,
            subscriptionId = subscriptionId,
            sourceName = sourceName,
            fingerprint = fp
        )
    }

    private fun parseShadowsocks(
        uri: String,
        subscriptionId: Long?,
        sourceName: String
    ): ProxyConfigEntity? {
        val withoutScheme = uri.substringAfter("://")
        val fragmentRaw = if ('#' in withoutScheme) withoutScheme.substringAfter('#') else ""
        val body = withoutScheme.substringBefore('#').substringBefore('?')

        val (credentials, hostPortPart) = if ('@' in body) {
            val left = body.substringBeforeLast('@')
            val right = body.substringAfterLast('@')
            val decodedLeft = Base64Codec.decodeToString(left) ?: left
            decodedLeft to right
        } else {
            val decoded = Base64Codec.decodeToString(body) ?: return null
            if ('@' !in decoded) return null
            decoded.substringBeforeLast('@') to decoded.substringAfterLast('@')
        }

        val (host, port) = parseHostPort(hostPortPart) ?: return null
        if (host.isBlank() || port !in 1..65535) return null

        val cipher = credentials.substringBefore(':').uppercase(Locale.US).take(24)
        val remark = safeUrlDecode(fragmentRaw).trim().ifBlank { "SS • $host" }
        val (flag, countryLabel) = detectCountry(remark, host)
        val fp = buildFingerprint(ProxyProtocol.SS.scheme, host, port, credentials, cipher, "TCP")

        return ProxyConfigEntity(
            rawUri = uri,
            protocol = ProxyProtocol.SS.scheme,
            name = remark.take(80),
            host = host,
            port = port,
            security = cipher.takeIf { it.isNotBlank() && !it.contains(" ") } ?: "AEAD",
            network = "TCP",
            sni = "",
            countryFlag = flag,
            countryLabel = countryLabel,
            subscriptionId = subscriptionId,
            sourceName = sourceName,
            fingerprint = fp
        )
    }

    fun parseUserInfoHeader(header: String?): SubscriptionUserInfo? {
        if (header.isNullOrBlank()) return null
        var upload = 0L
        var download = 0L
        var total = 0L
        var expire = 0L
        header.split(';').forEach { part ->
            val kv = part.trim().split('=', limit = 2)
            if (kv.size == 2) {
                val value = kv[1].trim().toLongOrNull() ?: 0L
                when (kv[0].trim().lowercase(Locale.US)) {
                    "upload" -> upload = value
                    "download" -> download = value
                    "total" -> total = value
                    "expire" -> expire = value
                }
            }
        }
        return if (upload > 0 || download > 0 || total > 0 || expire > 0) {
            SubscriptionUserInfo(upload, download, total, expire)
        } else null
    }

    private fun containsProxyScheme(text: String): Boolean {
        val lower = text.lowercase(Locale.US)
        return lower.contains("vless://") ||
            lower.contains("vmess://") ||
            lower.contains("trojan://") ||
            lower.contains("ss://") ||
            lower.contains("hy2://") ||
            lower.contains("hysteria2://") ||
            lower.contains("tuic://")
    }

    private fun parseHostPort(raw: String): Pair<String, Int>? {
        val cleaned = raw.trim().trimEnd('/')
        if (cleaned.startsWith('[')) {
            // IPv6 [::1]:443
            val closeIdx = cleaned.indexOf(']')
            if (closeIdx <= 1) return null
            val host = cleaned.substring(1, closeIdx)
            val portStr = cleaned.substring(closeIdx + 1).removePrefix(":")
            val port = portStr.toIntOrNull() ?: return null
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

    /**
     * Lightweight JSON flat-field extractor for VMess configs that works identically
     * on Android and pure JVM unit tests without org.json stub exceptions.
     */
    internal fun parseSimpleJsonStrings(json: String): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        val pairRegex = Regex(""""([^"]+)"\s*:\s*(?:"((?:\\.|[^"\\])*)"|([0-9.-]+|true|false|null))""")
        for (m in pairRegex.findAll(json)) {
            val key = m.groupValues[1]
            val strVal = m.groupValues[2]
            val primVal = m.groupValues[3]
            val value = if (primVal.isNotEmpty()) primVal else unescapeJson(strVal)
            result[key] = value
        }
        return result
    }

    private fun unescapeJson(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    '\\' -> { sb.append('\\'); i += 2 }
                    '"' -> { sb.append('"'); i += 2 }
                    '/' -> { sb.append('/'); i += 2 }
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'u' -> {
                        if (i + 5 < raw.length) {
                            val code = raw.substring(i + 2, i + 6).toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 6
                            } else {
                                sb.append(next); i += 2
                            }
                        } else {
                            sb.append(next); i += 2
                        }
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }

    private fun detectCountry(remark: String, host: String): Pair<String, String> {
        val flagMatch = FLAG_EMOJI_REGEX.find(remark)?.value
        if (flagMatch != null) {
            return flagMatch to (FLAG_TO_LABEL[flagMatch] ?: "")
        }
        val haystack = "${remark.lowercase(Locale.US)} ${host.lowercase(Locale.US)}"
        // Pass 1: full country/city names
        for ((keywords, flag, label) in COUNTRY_KEYWORDS) {
            if (keywords.any { it.length > 2 && haystack.contains(it) }) {
                return flag to label
            }
        }
        // Pass 2: bounded 2-letter ISO codes (avoids matching "node" -> "de")
        val tokens = haystack.split(Regex("[^a-z]+")).filter { it.length == 2 }.toSet()
        for ((keywords, flag, label) in COUNTRY_KEYWORDS) {
            if (keywords.any { it.length == 2 && it in tokens }) {
                return flag to label
            }
        }
        return "🌐" to ""
    }

    private fun buildFingerprint(
        protocol: String,
        host: String,
        port: Int,
        credential: String,
        security: String,
        network: String
    ): String {
        val seed = "$protocol|${host.lowercase(Locale.US)}|$port|$credential|${security.lowercase(Locale.US)}|${network.lowercase(Locale.US)}"
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        return buildString(24) {
            for (i in 0 until 12) {
                append(String.format(Locale.US, "%02x", digest[i]))
            }
        }
    }
}
