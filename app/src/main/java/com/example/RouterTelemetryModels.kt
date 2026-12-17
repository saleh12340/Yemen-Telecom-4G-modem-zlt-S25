package com.example

import java.util.Locale

enum class SpeedMeasurementSource(val arabicLabel: String) {
    DIRECT_THROUGHPUT("قياس مباشر"),
    COUNTER_DELTA("محسوب من عدادات البيانات"),
    NO_RECENT_READING("لا توجد قراءة حديثة"),
    DISCONNECTED("غير متصل بالراوتر")
}

enum class ConfidenceLevel(val arabicLabel: String) {
    HIGH("مرتفعة"),
    MEDIUM("متوسطة"),
    LOW("منخفضة")
}

enum class SeverityLevel(val arabicLabel: String) {
    HIGH("عالية"),
    MEDIUM("متوسطة"),
    LOW("منخفضة")
}

data class SpeedStats(
    val downloadBytesPerSec: Long? = null,
    val uploadBytesPerSec: Long? = null,
    val source: SpeedMeasurementSource = SpeedMeasurementSource.NO_RECENT_READING,
    val confidence: ConfidenceLevel = ConfidenceLevel.LOW,
    val sourceDetail: String = "",
    val networkMode: String = "",
    val band: String = "",
    val signalBars: Int = -1,
    val rsrp: String = "",
    val rsrq: String = "",
    val sinr: String = "",
    val rssi: String = "",
    val wanIp: String = "",
    val gatewayLatencyMs: Long = -1L
) {
    val hasValidSpeed: Boolean
        get() = downloadBytesPerSec != null && uploadBytesPerSec != null
}

data class UsageStats(
    val sessionRxBytes: Long? = null,
    val sessionTxBytes: Long? = null,
    val sessionDurationSec: Long = 0L,
    val monthlyRxBytes: Long? = null,
    val monthlyTxBytes: Long? = null,
    val monthlyLimitBytes: Long = 0L,
    val totalRxBytes: Long? = null,
    val totalTxBytes: Long? = null,
    val totalDurationSec: Long = 0L,
    val hasUsageData: Boolean = false
) {
    val sessionTotalBytes: Long get() = (sessionRxBytes ?: 0L) + (sessionTxBytes ?: 0L)
    val monthlyTotalBytes: Long get() = (monthlyRxBytes ?: 0L) + (monthlyTxBytes ?: 0L)
    val allTimeTotalBytes: Long get() = (totalRxBytes ?: 0L) + (totalTxBytes ?: 0L)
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
    val monotonicMs: Long,
    val downloadBytesPerSec: Long,
    val uploadBytesPerSec: Long
)

data class RouterTelemetrySnapshot(
    val fetchedAtMs: Long = System.currentTimeMillis(),
    val monotonicMs: Long = 0L,
    val sourceAvailable: Boolean = false,
    val requiresLogin: Boolean = false,
    val wifiConnected: Boolean = true,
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

    /**
     * Formats speed in bits/sec units (bps, Kbps, Mbps, Gbps) cleanly.
     */
    fun formatSpeedBitsPerSec(bytesPerSec: Long?): String {
        if (bytesPerSec == null || bytesPerSec < 0L) return "—"
        val bitsPerSec = bytesPerSec.toDouble() * 8.0
        return when {
            bitsPerSec < 1_000.0 -> String.format(Locale.US, "%.0f bps", bitsPerSec)
            bitsPerSec < 1_000_000.0 -> String.format(Locale.US, "%.1f Kbps", bitsPerSec / 1_000.0)
            bitsPerSec < 1_000_000_000.0 -> String.format(Locale.US, "%.2f Mbps", bitsPerSec / 1_000_000.0)
            else -> String.format(Locale.US, "%.2f Gbps", bitsPerSec / 1_000_000_000.0)
        }
    }

    /**
     * Formats speed in byte/sec units (B/s, KB/s, MB/s).
     */
    fun formatSpeedBytesPerSec(bytesPerSec: Long?): String {
        if (bytesPerSec == null || bytesPerSec < 0L) return "—"
        return when {
            bytesPerSec < 1024L -> String.format(Locale.US, "%d B/s", bytesPerSec)
            bytesPerSec < 1024L * 1024L -> String.format(Locale.US, "%.1f KB/s", bytesPerSec / 1024.0)
            else -> String.format(Locale.US, "%.2f MB/s", bytesPerSec / (1024.0 * 1024.0))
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
