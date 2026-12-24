package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "proxy_configs",
    indices = [
        Index(value = ["fingerprint"], unique = true),
        Index(value = ["subscriptionId"]),
        Index(value = ["protocol"]),
        Index(value = ["isFavorite"])
    ]
)
data class ProxyConfigEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val rawUri: String,
    val protocol: String,
    val name: String,
    val host: String,
    val port: Int,
    val security: String = "",
    val network: String = "",
    val sni: String = "",
    val countryFlag: String = "🌐",
    val countryLabel: String = "",
    val subscriptionId: Long? = null,
    val sourceName: String = "",
    val isFavorite: Boolean = false,
    /**
     * null = untested, -1 = timeout/failed, >=0 = real TCP latency in milliseconds
     */
    val pingMs: Int? = null,
    val pingTestedAt: Long = 0L,
    /**
     * "real" = Xray-core end-to-end HTTP Real Delay, "tcp" = raw TCP handshake, "" = legacy/untested
     */
    val pingType: String = "",
    val addedAt: Long = System.currentTimeMillis(),
    val fingerprint: String
) {
    val protocolEnum: ProxyProtocol
        get() = ProxyProtocol.fromScheme(protocol) ?: ProxyProtocol.VLESS

    val isReachable: Boolean
        get() = pingMs != null && pingMs >= 0

    val isFailed: Boolean
        get() = pingMs != null && pingMs < 0

    val isRealDelayResult: Boolean
        get() = pingType.equals(PingMode.REAL_DELAY.storageKey, ignoreCase = true)
}
