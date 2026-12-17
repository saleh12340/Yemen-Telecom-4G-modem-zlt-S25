package com.example

enum class RecommendationCategory(val arabicLabel: String) {
    SIGNAL("جودة الإشارة"),
    STABILITY("استقرار الاتصال"),
    DEVICES("الأجهزة المتصلة"),
    USAGE("حجم الاستهلاك"),
    PERFORMANCE("أداء الشبكة")
}

enum class AdvisorTargetTab(val arabicButtonLabel: String) {
    ROUTER_PANEL("لوحة الراوتر"),
    SPEED("شاشة السرعة"),
    DEVICES("الأجهزة المتصلة"),
    USAGE("حجم الاستهلاك"),
    PER_DEVICE_TRAFFIC("سحبية الأجهزة"),
    ADVISOR("الاقتراحات الذكية")
}

data class SmartRecommendation(
    val id: String,
    val dedupKey: String,
    val category: RecommendationCategory,
    val title: String,
    val problemDescription: String,
    val technicalReason: String,
    val evidenceReadings: String,
    val confidence: ConfidenceLevel,
    val severity: SeverityLevel,
    val suggestedAction: String,
    val targetTab: AdvisorTargetTab,
    val createdAtMs: Long,
    val dismissed: Boolean = false
)

data class KnownDeviceRecord(
    val id: String,
    val name: String,
    val ipAddress: String,
    val firstSeenMs: Long,
    val lastSeenMs: Long
)

data class UsageCheckpoint(
    val timestampMs: Long,
    val cumulativeBytes: Long
)

data class StabilityMetrics(
    val disconnectCountRecent: Int = 0,
    val recentLatenciesMs: List<Long> = emptyList(),
    val lastDisconnectMs: Long = 0L
)

data class AdvisorConfig(
    val monthlyAlertPercent: Int = 85,
    val dailyAlertMb: Long = 3072L,
    val cooldownMs: Long = 15 * 60 * 1000L
)

data class AdvisorState(
    val knownDevices: Map<String, KnownDeviceRecord> = emptyMap(),
    val usageCheckpoints: List<UsageCheckpoint> = emptyList(),
    val history: List<SmartRecommendation> = emptyList(),
    val cooldownUntilByKey: Map<String, Long> = emptyMap(),
    val lastSeverityByKey: Map<String, SeverityLevel> = emptyMap(),
    val dismissedKeys: Set<String> = emptySet(),
    val lastKnownBand: String = "",
    val lastKnownRsrp: Int? = null
)

data class AdvisorOutput(
    val activeRecommendations: List<SmartRecommendation>,
    val historyRecommendations: List<SmartRecommendation>,
    val newUnrecognizedDeviceIds: Set<String>,
    val remainingQuotaBytes: Long?,
    val dailyUsedBytes: Long?,
    val averageDailyBytes: Long?,
    val estimatedDaysRemaining: Double?,
    val forecastConfidence: ConfidenceLevel,
    val forecastMessage: String,
    val updatedState: AdvisorState
)
