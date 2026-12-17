package com.example

import java.util.Locale

data class SpeedStats(
    val downloadBytesPerSec: Long = 0L,
    val uploadBytesPerSec: Long = 0L,
    val networkMode: String = "",
    val band: String = "",
    val signalBars: Int = -1,
    val rsrp: String = "",
    val sinr: String = "",
    val wanIp: String = "",
    val hasLiveRate: Boolean = false
)

data class UsageStats(
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val sessionDurationSec: Long = 0L,
    val monthlyRxBytes: Long = 0L,
    val monthlyTxBytes: Long = 0L,
    val monthlyLimitBytes: Long = 0L,
    val totalRxBytes: Long = 0L,
    val totalTxBytes: Long = 0L,
    val totalDurationSec: Long = 0L,
    val hasUsageData: Boolean = false
) {
    val sessionTotalBytes: Long get() = sessionRxBytes + sessionTxBytes
    val monthlyTotalBytes: Long get() = monthlyRxBytes + monthlyTxBytes
    val allTimeTotalBytes: Long get() = totalRxBytes + totalTxBytes
}

data class ConnectedDeviceInfo(
    val id: String,
    val name: String,
    val ipAddress: String,
    val macAddress: String,
    val connectionType: String,
    val connectedDurationSec: Long = 0L,
    val rxBytes: Long? = null,
    val txBytes: Long? = null,
    val downloadBps: Long? = null,
    val uploadBps: Long? = null,
    val linkRateMbps: Int? = null,
    val signalRssi: String = ""
) {
    val totalBytes: Long?
        get() = if (rxBytes != null || txBytes != null) (rxBytes ?: 0L) + (txBytes ?: 0L) else null

    val totalBps: Long?
        get() = if (downloadBps != null || uploadBps != null) (downloadBps ?: 0L) + (uploadBps ?: 0L) else null

    val isWireless: Boolean
        get() = connectionType.contains("Wi-Fi", ignoreCase = true) ||
            connectionType.contains("2.4G", ignoreCase = true) ||
            connectionType.contains("5G", ignoreCase = true) ||
            connectionType.contains("WLAN", ignoreCase = true)
}

data class SpeedSample(
    val timestampMs: Long,
    val downloadBytesPerSec: Long,
    val uploadBytesPerSec: Long
)

data class RouterTelemetrySnapshot(
    val fetchedAtMs: Long = System.currentTimeMillis(),
    val sourceAvailable: Boolean = false,
    val requiresLogin: Boolean = false,
    val routerUrl: String = RouterNetworkHelper.DEFAULT_ROUTER_URL,
    val errorMessage: String = "",
    val speed: SpeedStats = SpeedStats(),
    val usage: UsageStats = UsageStats(),
    val devices: List<ConnectedDeviceInfo> = emptyList()
)

object TelemetryFormatter {

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun formatSpeedBytesPerSec(bytesPerSec: Long): String {
        val safe = bytesPerSec.coerceAtLeast(0L)
        val bitsPerSec = safe * 8.0
        return when {
            safe < 1024L -> String.format(Locale.US, "%d B/s", safe)
            bitsPerSec < 1_000_000.0 -> String.format(Locale.US, "%.1f KB/s", safe / 1024.0)
            else -> String.format(Locale.US, "%.2f Mbps", bitsPerSec / 1_000_000.0)
        }
    }

    fun formatSpeedCompactKbOrMb(bytesPerSec: Long): String {
        val safe = bytesPerSec.coerceAtLeast(0L)
        return when {
            safe < 1024L -> String.format(Locale.US, "%d B/s", safe)
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB/s", safe / 1024.0)
            else -> String.format(Locale.US, "%.2f MB/s", safe / (1024.0 * 1024.0))
        }
    }

    fun formatDuration(seconds: Long): String {
        val safe = seconds.coerceAtLeast(0L)
        if (safe == 0L) return "—"
        val days = safe / 86400L
        val hours = (safe % 86400L) / 3600L
        val mins = (safe % 3600L) / 60L
        val secs = safe % 60L
        return when {
            days > 0 -> String.format(Locale.US, "%dي %02d:%02d:%02d", days, hours, mins, secs)
            hours > 0 -> String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
            else -> String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }
}
