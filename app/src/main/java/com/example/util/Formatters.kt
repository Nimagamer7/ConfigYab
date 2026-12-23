package com.example.util

import java.util.Locale

object Formatters {
    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        val tb = gb * 1024.0
        return when {
            bytes >= tb -> String.format(Locale.US, "%.2f TB", bytes / tb)
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun formatRelativeTimeFa(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs <= 0L) return "هرگز آپدیت نشده"
        val diffSec = ((nowMs - timestampMs) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 60 -> "همین الان"
            diffSec < 3600 -> "${diffSec / 60} دقیقه پیش"
            diffSec < 86400 -> "${diffSec / 3600} ساعت پیش"
            else -> "${diffSec / 86400} روز پیش"
        }
    }

    fun formatExpireDaysFa(expireTimestampSec: Long, nowMs: Long = System.currentTimeMillis()): String? {
        if (expireTimestampSec <= 0L) return null
        val diffMs = expireTimestampSec * 1000L - nowMs
        if (diffMs <= 0L) return "منقضی شده"
        val days = diffMs / (86_400_000L)
        return if (days == 0L) "کمتر از ۱ روز" else "$days روز باقی‌مانده"
    }
}
