package com.telegramplus.util

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToLong

object Formatters {

    private const val KB = 1024.0
    private const val MB = KB * 1024.0
    private const val GB = MB * 1024.0
    private const val TB = GB * 1024.0

    fun formatBytes(bytes: Long): String {
        if (bytes < 0L) return "0 B"
        val value = bytes.toDouble()
        return when {
            value >= TB -> String.format(Locale.US, "%.2f TB", value / TB)
            value >= GB -> String.format(Locale.US, "%.2f GB", value / GB)
            value >= MB -> String.format(Locale.US, "%.1f MB", value / MB)
            value >= KB -> String.format(Locale.US, "%.0f KB", value / KB)
            else -> "$bytes B"
        }
    }

    fun formatSpeedMBps(bytesPerSecond: Double): String {
        if (bytesPerSecond <= 0.0 || !bytesPerSecond.isFinite()) return "0.0 MB/s"
        val mbps = bytesPerSecond / MB
        return if (mbps >= 100.0) {
            String.format(Locale.US, "%.0f MB/s", mbps)
        } else if (mbps >= 1.0) {
            String.format(Locale.US, "%.1f MB/s", mbps)
        } else {
            val kbps = bytesPerSecond / KB
            String.format(Locale.US, "%.0f KB/s", kbps)
        }
    }

    fun formatSpeedMbps(bytesPerSecond: Double): String {
        if (bytesPerSecond <= 0.0 || !bytesPerSecond.isFinite()) return "0 Mbps"
        val megabits = (bytesPerSecond * 8.0) / 1_000_000.0
        return if (megabits >= 10.0) {
            String.format(Locale.US, "%.0f Mbps", megabits)
        } else {
            String.format(Locale.US, "%.1f Mbps", megabits)
        }
    }

    fun formatSpeedPair(bytesPerSecond: Double): String {
        return "${formatSpeedMBps(bytesPerSecond)} • ${formatSpeedMbps(bytesPerSecond)}"
    }

    fun formatPercent(transferred: Long, total: Long): String {
        if (total <= 0L) return "0%"
        val pct = ((transferred.toDouble() / total.toDouble()) * 100.0).coerceIn(0.0, 100.0)
        return String.format(Locale.US, "%.1f%%", pct)
    }

    fun formatEta(remainingBytes: Long, bytesPerSecond: Double): String {
        if (remainingBytes <= 0L) return "0 sn"
        if (bytesPerSecond < 1024.0 || !bytesPerSecond.isFinite()) return "Hesaplanıyor..."
        val totalSeconds = (remainingBytes.toDouble() / bytesPerSecond).roundToLong().coerceAtLeast(1L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0L -> "${hours} sa ${minutes} dk"
            minutes > 0L -> "${minutes} dk ${seconds} sn"
            else -> "${seconds} sn"
        }
    }

    fun formatDurationMillis(durationMillis: Long?): String? {
        if (durationMillis == null || durationMillis <= 0L) return null
        val totalSeconds = durationMillis / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatIsoDate(isoString: String?): String {
        if (isoString.isNullOrBlank()) return ""
        return runCatching {
            val parser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = runCatching { parser.parse(isoString) }.getOrNull()
                ?: SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(isoString)
            if (parsed != null) {
                SimpleDateFormat("d MMM yyyy, HH:mm", Locale("tr", "TR")).format(parsed)
            } else {
                isoString.take(10)
            }
        }.getOrDefault(isoString.take(10))
    }
}
