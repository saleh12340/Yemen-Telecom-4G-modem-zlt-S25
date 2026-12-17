package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartAdvisorAndSpeedTest {

    // =========================================================================
    // 1. Speed Unit Parsing & Formatting Tests
    // =========================================================================
    @Test
    fun speedUnitParsing_convertsAllByteAndBitUnitsAccurately() {
        assertEquals(512L, SpeedMeasurementEngine.parseThroughputToBytesPerSec("512"))
        assertEquals(512L, SpeedMeasurementEngine.parseThroughputToBytesPerSec("512 B/s"))
        assertEquals(10_240L, SpeedMeasurementEngine.parseThroughputToBytesPerSec("10 KB/s"))
        assertEquals(2_097_152L, SpeedMeasurementEngine.parseThroughputToBytesPerSec("2 MB/s"))
        assertEquals(125L, SpeedMeasurementEngine.parseThroughputToBytesPerSec("1000 bps"))
        assertEquals(125_000L, SpeedMeasurementEngine.parseThroughputToBytesPerSec("1000 Kbps"))
        assertEquals(1_250_000L, SpeedMeasurementEngine.parseThroughputToBytesPerSec("10 Mbps"))
        assertEquals(125_000_000L, SpeedMeasurementEngine.parseThroughputToBytesPerSec("1 Gbps"))

        // Negative or malformed values must return null (never 0)
        assertNull(SpeedMeasurementEngine.parseThroughputToBytesPerSec("-100"))
        assertNull(SpeedMeasurementEngine.parseThroughputToBytesPerSec("-5 Mbps"))
        assertNull(SpeedMeasurementEngine.parseThroughputToBytesPerSec(""))
        assertNull(SpeedMeasurementEngine.parseThroughputToBytesPerSec("null"))
        assertNull(SpeedMeasurementEngine.parseThroughputToBytesPerSec("N/A"))
    }

    @Test
    fun speedFormatter_scalesBitsAndBytesWithoutCrashingOnNull() {
        assertEquals("—", TelemetryFormatter.formatSpeedBitsPerSec(null))
        assertEquals("—", TelemetryFormatter.formatSpeedBytesPerSec(null))
        assertEquals("800 bps", TelemetryFormatter.formatSpeedBitsPerSec(100L))
        assertEquals("800.0 Kbps", TelemetryFormatter.formatSpeedBitsPerSec(100_000L))
        assertEquals("8.00 Mbps", TelemetryFormatter.formatSpeedBitsPerSec(1_000_000L))
        assertEquals("1.20 Gbps", TelemetryFormatter.formatSpeedBitsPerSec(150_000_000L))
    }

    // =========================================================================
    // 2. SpeedMeasurementEngine Counter Deltas, Edge Cases, Overflow & Reboots
    // =========================================================================
    @Test
    fun speedEngine_computesCounterDeltasRejectsInvalidIntervalsAndHandlesResetsAndReboots() {
        val engine = SpeedMeasurementEngine { 1000L }

        // First reading only establishes baseline -> null speed, NO_RECENT_READING (not 0 B/s)
        val first = engine.evaluate(
            SpeedMeasurementEngine.EvaluationInput(
                routerReachable = true,
                directRxBytesPerSec = null,
                directTxBytesPerSec = null,
                cumulativeRxBytes = 10_000_000L,
                cumulativeTxBytes = 2_000_000L,
                sessionUptimeSec = 100L,
                monotonicMs = 1000L
            )
        )
        assertNull(first.downloadBytesPerSec)
        assertEquals(SpeedMeasurementSource.NO_RECENT_READING, first.source)
        assertTrue(first.baselineEstablished)

        // Interval too short (150ms < 400ms) -> rejected
        val tooFast = engine.evaluate(
            SpeedMeasurementEngine.EvaluationInput(
                routerReachable = true,
                directRxBytesPerSec = null,
                directTxBytesPerSec = null,
                cumulativeRxBytes = 10_500_000L,
                cumulativeTxBytes = 2_100_000L,
                sessionUptimeSec = 100L,
                monotonicMs = 1150L
            )
        )
        assertNull(tooFast.downloadBytesPerSec)
        assertEquals(SpeedMeasurementSource.NO_RECENT_READING, tooFast.source)

        // Valid interval (2000ms after 1000ms): +1,000,000 RX, +200,000 TX -> 500,000 B/s, 100,000 B/s
        val valid = engine.evaluate(
            SpeedMeasurementEngine.EvaluationInput(
                routerReachable = true,
                directRxBytesPerSec = null,
                directTxBytesPerSec = null,
                cumulativeRxBytes = 11_000_000L,
                cumulativeTxBytes = 2_200_000L,
                sessionUptimeSec = 102L,
                monotonicMs = 3000L
            )
        )
        assertEquals(500_000L, valid.downloadBytesPerSec)
        assertEquals(100_000L, valid.uploadBytesPerSec)
        assertEquals(SpeedMeasurementSource.COUNTER_DELTA, valid.source)
        assertEquals(ConfidenceLevel.HIGH, valid.confidence)

        // Counter reset (rx dropped from 11M to 50K) -> detects reset and skips fake negative/wrap spike
        val reset = engine.evaluate(
            SpeedMeasurementEngine.EvaluationInput(
                routerReachable = true,
                directRxBytesPerSec = null,
                directTxBytesPerSec = null,
                cumulativeRxBytes = 50_000L,
                cumulativeTxBytes = 10_000L,
                sessionUptimeSec = 104L,
                monotonicMs = 5000L
            )
        )
        assertTrue(reset.counterResetDetected)
        assertNull(reset.downloadBytesPerSec)

        // Router reboot (session uptime dropped from 104 to 3) -> detects reboot and resets baseline
        val reboot = engine.evaluate(
            SpeedMeasurementEngine.EvaluationInput(
                routerReachable = true,
                directRxBytesPerSec = null,
                directTxBytesPerSec = null,
                cumulativeRxBytes = 80_000L,
                cumulativeTxBytes = 20_000L,
                sessionUptimeSec = 3L,
                monotonicMs = 7000L
            )
        )
        assertTrue(reboot.routerRebootDetected)
        assertNull(reboot.downloadBytesPerSec)

        // Recovery after reboot (2s later: +400,000 RX)
        val recovered = engine.evaluate(
            SpeedMeasurementEngine.EvaluationInput(
                routerReachable = true,
                directRxBytesPerSec = null,
                directTxBytesPerSec = null,
                cumulativeRxBytes = 480_000L,
                cumulativeTxBytes = 70_000L,
                sessionUptimeSec = 5L,
                monotonicMs = 9000L
            )
        )
        assertEquals(200_000L, recovered.downloadBytesPerSec)
        assertEquals(25_000L, recovered.uploadBytesPerSec)
    }

    @Test
    fun speedEngine_rejectsStaleCountersOutliersAndDisconnectsAndNeverUsesPhyLinkRate() {
        val engine = SpeedMeasurementEngine { 1000L }
        engine.evaluate(
            SpeedMeasurementEngine.EvaluationInput(
                routerReachable = true,
                directRxBytesPerSec = null,
                directTxBytesPerSec = null,
                cumulativeRxBytes = 1_000_000L,
                cumulativeTxBytes = 500_000L,
                sessionUptimeSec = 10L,
                monotonicMs = 1000L
            )
        )

        // Stale counter (90 seconds elapsed > 60s max)
        val stale = engine.evaluate(
            SpeedMeasurementEngine.EvaluationInput(
                routerReachable = true,
                directRxBytesPerSec = null,
                directTxBytesPerSec = null,
                cumulativeRxBytes = 5_000_000L,
                cumulativeTxBytes = 1_000_000L,
                sessionUptimeSec = 100L,
                monotonicMs = 91_000L
            )
        )
        assertNull(stale.downloadBytesPerSec)
        assertTrue(stale.baselineEstablished)

        // Huge Long delta would overflow naive (delta * 1000) -> BigInteger computes cleanly, ceiling rejects >500 MB/s spike
        val computedSafe = SpeedMeasurementEngine.safeComputeBytesPerSec(Long.MAX_VALUE / 500L, 1000L)
        assertNotNull(computedSafe)
        val spike = engine.evaluate(
            SpeedMeasurementEngine.EvaluationInput(
                routerReachable = true,
                directRxBytesPerSec = null,
                directTxBytesPerSec = null,
                cumulativeRxBytes = 5_000_000L + 2_000_000_000L, // 1 GB/s over 2s > 500 MB/s ceiling
                cumulativeTxBytes = 1_100_000L,
                sessionUptimeSec = 102L,
                monotonicMs = 93_000L
            )
        )
        assertNull(spike.downloadBytesPerSec)

        // Disconnect clears baseline
        val disc = engine.evaluate(
            SpeedMeasurementEngine.EvaluationInput(
                routerReachable = false,
                directRxBytesPerSec = 1000L,
                directTxBytesPerSec = 500L,
                cumulativeRxBytes = 10L,
                cumulativeTxBytes = 10L,
                sessionUptimeSec = 10L,
                monotonicMs = 95_000L
            )
        )
        assertEquals(SpeedMeasurementSource.DISCONNECTED, disc.source)
        assertNull(disc.downloadBytesPerSec)

        // Parser must NOT treat Wi-Fi PHY link_rate as internet download speed when throughput & counters are absent
        val onlyPhyJson = """
            {
              "network_type": "LTE",
              "station_list": [
                { "hostname": "MyPhone", "ip_addr": "192.168.0.10", "mac_addr": "AA:BB:CC:DD:EE:01", "link_rate": "433" }
              ]
            }
        """.trimIndent()
        val phySnap = RouterTelemetryParser.parsePayload(onlyPhyJson, "http://192.168.0.1/")
        assertNull(phySnap.speed.downloadBytesPerSec)
        assertEquals(433, phySnap.devices.first().linkRateMbps)
        assertNull(phySnap.devices.first().downloadBps)
    }

    // =========================================================================
    // 3. SmartAdvisorEngine: Signal, Stability, Devices, Quota, Dedup & Cooldown
    // =========================================================================
    @Test
    fun smartAdvisor_detectsWeakSignalStabilityDropsNewDeviceAndRespectsDeduplicationCooldown() {
        val baseTime = 1_000_000_000L
        val knownDev = ConnectedDeviceInfo(
            id = "AA:11:22:33:44:55",
            name = "KnownPhone",
            ipAddress = "192.168.0.20",
            macAddress = "AA:11:22:33:44:55",
            connectionType = "Wi-Fi",
            rxBytes = 50_000_000L
        )
        val unknownDev = ConnectedDeviceInfo(
            id = "BB:66:77:88:99:00",
            name = "NewLaptop",
            ipAddress = "192.168.0.55",
            macAddress = "BB:66:77:88:99:00",
            connectionType = "Wi-Fi",
            rxBytes = 200_000_000L
        )

        val initialState = AdvisorState(
            knownDevices = mapOf(
                knownDev.id to KnownDeviceRecord(knownDev.id, knownDev.name, knownDev.ipAddress, baseTime - 3600_000L, baseTime - 60_000L)
            ),
            lastKnownBand = "Band 3",
            lastKnownRsrp = -95
        )

        val snap = RouterTelemetrySnapshot(
            fetchedAtMs = baseTime,
            monotonicMs = 50_000L,
            sourceAvailable = true,
            wifiConnected = true,
            speed = SpeedStats(
                downloadBytesPerSec = 100_000L,
                uploadBytesPerSec = 40_000L,
                source = SpeedMeasurementSource.COUNTER_DELTA,
                confidence = ConfidenceLevel.HIGH,
                band = "Band 28",
                rsrp = "-110 dBm",
                rsrq = "-17 dB",
                sinr = "-1 dB",
                gatewayLatencyMs = 260L
            ),
            usage = UsageStats(
                monthlyRxBytes = 90L * 1024L * 1024L * 1024L,
                monthlyTxBytes = 0L,
                monthlyLimitBytes = 100L * 1024L * 1024L * 1024L,
                hasUsageData = true
            ),
            devices = listOf(knownDev, unknownDev)
        )

        val out1 = SmartAdvisorEngine.analyze(
            snapshot = snap,
            speedHistory = listOf(
                SpeedSample(baseTime - 5000L, 45_000L, 90_000L, 30_000L),
                SpeedSample(baseTime - 2500L, 47_500L, 95_000L, 35_000L),
                SpeedSample(baseTime, 50_000L, 100_000L, 40_000L)
            ),
            stability = StabilityMetrics(disconnectCountRecent = 3, recentLatenciesMs = listOf(120L, 200L, 260L)),
            state = initialState,
            config = AdvisorConfig(monthlyAlertPercent = 85),
            nowMs = baseTime
        )

        val activeKeys = out1.activeRecommendations.map { it.dedupKey }.toSet()
        assertTrue(activeKeys.contains("signal_weak_rsrp"))
        assertTrue(activeKeys.contains("signal_low_sinr"))
        assertTrue(activeKeys.contains("signal_drop"))
        assertTrue(activeKeys.contains("stability_frequent_drops"))
        assertTrue(activeKeys.contains("stability_high_latency"))
        assertTrue(activeKeys.contains("devices_new_detected"))
        assertTrue(activeKeys.contains("devices_top_consumer"))
        assertTrue(activeKeys.contains("usage_quota_threshold"))
        assertTrue(activeKeys.contains("perf_band_changed"))
        assertTrue(out1.newUnrecognizedDeviceIds.contains(unknownDev.id))

        // History must not duplicate entries on immediate re-evaluation within cooldown window
        val histCountAfterFirst = out1.historyRecommendations.size
        val out2 = SmartAdvisorEngine.analyze(
            snapshot = snap.copy(fetchedAtMs = baseTime + 5000L),
            speedHistory = emptyList(),
            stability = StabilityMetrics(disconnectCountRecent = 3, recentLatenciesMs = listOf(260L)),
            state = out1.updatedState,
            config = AdvisorConfig(monthlyAlertPercent = 85),
            nowMs = baseTime + 5000L
        )
        assertEquals(histCountAfterFirst, out2.historyRecommendations.size)

        // Insufficient checkpoints (< 1 hour) must keep forecastConfidence LOW
        assertEquals(ConfidenceLevel.LOW, out1.forecastConfidence)
        assertNull(out1.averageDailyBytes)

        // With >= 2 hours of checkpoints, quota forecast computes burn rate cleanly
        val stateWithHistory = out1.updatedState.copy(
            usageCheckpoints = listOf(
                UsageCheckpoint(baseTime - 3 * 3600_000L, 1_000_000_000L),
                UsageCheckpoint(baseTime, 2_500_000_000L) // +1.5 GB in 3h = 12 GB/day
            )
        )
        val out3 = SmartAdvisorEngine.analyze(
            snapshot = snap.copy(fetchedAtMs = baseTime + 10_000L),
            speedHistory = emptyList(),
            stability = StabilityMetrics(),
            state = stateWithHistory,
            nowMs = baseTime + 10_000L
        )
        assertNotNull(out3.averageDailyBytes)
        assertEquals(ConfidenceLevel.MEDIUM, out3.forecastConfidence)
    }

    // =========================================================================
    // 4. Persistent Speed Notification Formatting
    // =========================================================================
    @Test
    fun speedNotificationFormatter_showsAccurateSpeedsSourceAndPausedState() {
        val snap = RouterTelemetrySnapshot(
            fetchedAtMs = 1_700_000_000_000L,
            sourceAvailable = true,
            wifiConnected = true,
            speed = SpeedStats(
                downloadBytesPerSec = 1_500_000L, // 12.00 Mbps
                uploadBytesPerSec = 250_000L,     // 2.00 Mbps
                source = SpeedMeasurementSource.DIRECT_THROUGHPUT,
                confidence = ConfidenceLevel.HIGH
            )
        )
        val running = SpeedMonitorService.formatNotificationContent(snap, paused = false)
        assertTrue(running.title.contains("12.00 Mbps"))
        assertTrue(running.title.contains("2.00 Mbps"))
        assertTrue(running.subtitle.contains(SpeedMeasurementSource.DIRECT_THROUGHPUT.arabicLabel))

        val paused = SpeedMonitorService.formatNotificationContent(snap, paused = true)
        assertTrue(paused.title.contains("متوقفة مؤقتاً"))

        val disconnected = SpeedMonitorService.formatNotificationContent(
            RouterTelemetrySnapshot(wifiConnected = false, sourceAvailable = false),
            paused = false
        )
        assertTrue(disconnected.subtitle.contains(SpeedMeasurementSource.DISCONNECTED.arabicLabel))
        assertFalse(disconnected.title.contains("0.00"))
    }
}
