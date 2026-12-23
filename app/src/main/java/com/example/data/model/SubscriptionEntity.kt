package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "subscriptions",
    indices = [Index(value = ["url"], unique = true)]
)
data class SubscriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val url: String,
    val isEnabled: Boolean = true,
    val isBuiltInFeed: Boolean = false,
    val lastUpdatedAt: Long = 0L,
    val lastConfigCount: Int = 0,
    val lastStatus: String = "",
    val isError: Boolean = false,
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireTimestampSec: Long = 0L
) {
    val hasQuota: Boolean get() = totalBytes > 0L
    val usedBytes: Long get() = uploadBytes + downloadBytes
    val usageFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

object BuiltInFeeds {
    val defaults: List<SubscriptionEntity> = listOf(
        SubscriptionEntity(
            name = "Barry-Far ترکیبی (Sub 1)",
            url = "https://raw.githubusercontent.com/barry-far/V2ray-config/main/Sub1.txt",
            isEnabled = true,
            isBuiltInFeed = true
        ),
        SubscriptionEntity(
            name = "MatinGhanbari (VLESS فیلترشده)",
            url = "https://raw.githubusercontent.com/MatinGhanbari/v2ray-configs/main/subscriptions/filtered/subs/vless.txt",
            isEnabled = true,
            isBuiltInFeed = true
        ),
        SubscriptionEntity(
            name = "Barry-Far (Trojan)",
            url = "https://raw.githubusercontent.com/barry-far/V2ray-config/main/Splitted-By-Protocol/trojan.txt",
            isEnabled = true,
            isBuiltInFeed = true
        ),
        SubscriptionEntity(
            name = "Barry-Far (VMess)",
            url = "https://raw.githubusercontent.com/barry-far/V2ray-config/main/Splitted-By-Protocol/vmess.txt",
            isEnabled = false,
            isBuiltInFeed = true
        ),
        SubscriptionEntity(
            name = "Barry-Far (Shadowsocks)",
            url = "https://raw.githubusercontent.com/barry-far/V2ray-config/main/Splitted-By-Protocol/ss.txt",
            isEnabled = false,
            isBuiltInFeed = true
        ),
        SubscriptionEntity(
            name = "MatinGhanbari (VMess فیلترشده)",
            url = "https://raw.githubusercontent.com/MatinGhanbari/v2ray-configs/main/subscriptions/filtered/subs/vmess.txt",
            isEnabled = false,
            isBuiltInFeed = true
        )
    )
}
