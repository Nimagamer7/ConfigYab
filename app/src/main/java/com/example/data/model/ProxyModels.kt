package com.example.data.model

enum class ProxyProtocol(val scheme: String, val label: String) {
    VLESS("vless", "VLESS"),
    VMESS("vmess", "VMess"),
    TROJAN("trojan", "Trojan"),
    SS("ss", "SS"),
    HY2("hy2", "HY2"),
    TUIC("tuic", "TUIC");

    companion object {
        fun fromScheme(raw: String): ProxyProtocol? = when (raw.lowercase()) {
            "vless" -> VLESS
            "vmess" -> VMESS
            "trojan" -> TROJAN
            "ss" -> SS
            "hy2", "hysteria2", "hysteria" -> HY2
            "tuic" -> TUIC
            else -> null
        }
    }
}

enum class SortOption(val labelResId: Int) {
    PING(com.example.R.string.sort_ping),
    NEWEST(com.example.R.string.sort_newest),
    NAME(com.example.R.string.sort_name),
    PROTOCOL(com.example.R.string.sort_protocol)
}

data class SubscriptionUserInfo(
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireTimestampSec: Long = 0L
) {
    val usedBytes: Long get() = uploadBytes + downloadBytes
    val hasQuota: Boolean get() = totalBytes > 0L
    val usageFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

enum class PingMode(val storageKey: String) {
    REAL_DELAY("real"),
    TCP("tcp");

    companion object {
        fun fromKey(raw: String?): PingMode = when (raw?.lowercase()) {
            "tcp" -> TCP
            else -> REAL_DELAY
        }
    }
}
