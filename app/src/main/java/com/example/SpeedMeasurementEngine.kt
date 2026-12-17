package com.example

import android.os.SystemClock
import java.math.BigInteger
import java.util.Locale

/**
 * High-precision internet speed computation engine for ZLT S25 LTE routers.
 *
 * Enforces:
 * - Priority 1: Verified direct throughput values from router firmware.
 * - Priority 2: Monotonic elapsedRealtime() RX/TX counter deltas: (deltaBytes * 1000) / deltaMs.
 * - Rejection of invalid intervals, negative values, counter resets, router reboots,
 *   stale counters, Long overflows, and unrealistic spikes.
 * - Never substitutes Wi-Fi PHY link_rate or assumes missing data means 0 B/s.
 */
class SpeedMeasurementEngine(
    private val monotonicClock: () -> Long = { SystemClock.elapsedRealtime() }
) {

    data class CounterBaseline(
        val monotonicMs: Long,
        val rxBytes: Long,
        val txBytes: Long,
        val sessionUptimeSec: Long
    )

    data class EvaluationInput(
        val routerReachable: Boolean,
        val directRxBytesPerSec: Long?,
        val directTxBytesPerSec: Long?,
        val cumulativeRxBytes: Long?,
        val cumulativeTxBytes: Long?,
        val sessionUptimeSec: Long,
        val monotonicMs: Long = SystemClock.elapsedRealtime()
    )

    data class EvaluationResult(
        val downloadBytesPerSec: Long?,
        val uploadBytesPerSec: Long?,
        val source: SpeedMeasurementSource,
        val confidence: ConfidenceLevel,
        val detailNote: String,
        val counterResetDetected: Boolean = false,
        val routerRebootDetected: Boolean = false,
        val baselineEstablished: Boolean = false
    )

    private var baseline: CounterBaseline? = null
    private var lastValidReadingMonotonicMs: Long = -1L

    fun currentMonotonicTimeMs(): Long = monotonicClock()

    @Synchronized
    fun resetBaseline() {
        baseline = null
        lastValidReadingMonotonicMs = -1L
    }

    @Synchronized
    fun evaluate(input: EvaluationInput): EvaluationResult {
        if (!input.routerReachable) {
            resetBaseline()
            return EvaluationResult(
                downloadBytesPerSec = null,
                uploadBytesPerSec = null,
                source = SpeedMeasurementSource.DISCONNECTED,
                confidence = ConfidenceLevel.LOW,
                detailNote = "تعذر الاتصال بالراوتر"
            )
        }

        val nowMono = input.monotonicMs
        var resetDetected = false
        var rebootDetected = false

        val rx = input.cumulativeRxBytes?.takeIf { it >= 0L }
        val tx = input.cumulativeTxBytes?.takeIf { it >= 0L }
        val prev = baseline

        // Check counter resets or router reboots before trusting any delta
        if (prev != null && rx != null && tx != null) {
            if (input.sessionUptimeSec > 0L && prev.sessionUptimeSec > 0L &&
                input.sessionUptimeSec < prev.sessionUptimeSec
            ) {
                rebootDetected = true
            }
            if (rx < prev.rxBytes || tx < prev.txBytes) {
                resetDetected = true
            }
        }

        // Priority 1: Direct Throughput from router interface
        val dRx = input.directRxBytesPerSec
        val dTx = input.directTxBytesPerSec
        if (dRx != null && dTx != null && dRx in 0L..MAX_REALISTIC_BYTES_PER_SEC &&
            dTx in 0L..MAX_REALISTIC_BYTES_PER_SEC
        ) {
            if (rx != null && tx != null) {
                baseline = CounterBaseline(nowMono, rx, tx, input.sessionUptimeSec)
            } else if (resetDetected || rebootDetected) {
                baseline = null
            }
            lastValidReadingMonotonicMs = nowMono
            return EvaluationResult(
                downloadBytesPerSec = dRx,
                uploadBytesPerSec = dTx,
                source = SpeedMeasurementSource.DIRECT_THROUGHPUT,
                confidence = ConfidenceLevel.HIGH,
                detailNote = "قراءة Throughput مباشرة من واجهة الراوتر",
                counterResetDetected = resetDetected,
                routerRebootDetected = rebootDetected
            )
        }

        // Priority 2: Counter Delta calculation using monotonic elapsedRealtime()
        if (rx != null && tx != null) {
            if (prev == null || resetDetected || rebootDetected) {
                baseline = CounterBaseline(nowMono, rx, tx, input.sessionUptimeSec)
                return EvaluationResult(
                    downloadBytesPerSec = null,
                    uploadBytesPerSec = null,
                    source = SpeedMeasurementSource.NO_RECENT_READING,
                    confidence = ConfidenceLevel.LOW,
                    detailNote = when {
                        rebootDetected -> "تم رصد إعادة تشغيل الراوتر — جاري إعادة ضبط المرجع"
                        resetDetected -> "تم رصد تصفير العدادات — جاري إعادة ضبط المرجع"
                        else -> "تم تثبيت القراءة المرجعية الأولى للعدادات"
                    },
                    counterResetDetected = resetDetected,
                    routerRebootDetected = rebootDetected,
                    baselineEstablished = true
                )
            }

            val deltaMs = nowMono - prev.monotonicMs
            if (deltaMs < MIN_VALID_INTERVAL_MS) {
                return EvaluationResult(
                    downloadBytesPerSec = null,
                    uploadBytesPerSec = null,
                    source = SpeedMeasurementSource.NO_RECENT_READING,
                    confidence = ConfidenceLevel.LOW,
                    detailNote = "الفاصل الزمني قصير جداً ($deltaMs ms)"
                )
            }
            if (deltaMs > MAX_VALID_INTERVAL_MS) {
                // Counter is stale; re-establish baseline cleanly
                baseline = CounterBaseline(nowMono, rx, tx, input.sessionUptimeSec)
                return EvaluationResult(
                    downloadBytesPerSec = null,
                    uploadBytesPerSec = null,
                    source = SpeedMeasurementSource.NO_RECENT_READING,
                    confidence = ConfidenceLevel.LOW,
                    detailNote = "عدادات قديمة — تمت إعادة ضبط القراءة المرجعية",
                    baselineEstablished = true
                )
            }

            val deltaRx = rx - prev.rxBytes
            val deltaTx = tx - prev.txBytes

            val dlBps = safeComputeBytesPerSec(deltaRx, deltaMs)
            val ulBps = safeComputeBytesPerSec(deltaTx, deltaMs)

            baseline = CounterBaseline(nowMono, rx, tx, input.sessionUptimeSec)

            if (dlBps == null || ulBps == null ||
                dlBps > MAX_REALISTIC_BYTES_PER_SEC || ulBps > MAX_REALISTIC_BYTES_PER_SEC
            ) {
                return EvaluationResult(
                    downloadBytesPerSec = null,
                    uploadBytesPerSec = null,
                    source = SpeedMeasurementSource.NO_RECENT_READING,
                    confidence = ConfidenceLevel.LOW,
                    detailNote = "قيمة شاذة في فرق العدادات — تم تجاهل القراءة"
                )
            }

            lastValidReadingMonotonicMs = nowMono
            val conf = if (deltaMs in 800L..12_000L) ConfidenceLevel.HIGH else ConfidenceLevel.MEDIUM
            return EvaluationResult(
                downloadBytesPerSec = dlBps,
                uploadBytesPerSec = ulBps,
                source = SpeedMeasurementSource.COUNTER_DELTA,
                confidence = conf,
                detailNote = "محسوب من فرق عدادات RX/TX خلال ${deltaMs}ms"
            )
        }

        return EvaluationResult(
            downloadBytesPerSec = null,
            uploadBytesPerSec = null,
            source = SpeedMeasurementSource.NO_RECENT_READING,
            confidence = ConfidenceLevel.LOW,
            detailNote = "البيانات الواردة من الراوتر لا تحتوي على قراءة سرعة أو عدادات حديثة"
        )
    }

    companion object {
        const val MIN_VALID_INTERVAL_MS = 400L
        const val MAX_VALID_INTERVAL_MS = 60_000L
        // 500 MB/s (4 Gbps) physical ceiling to reject corrupt counter spikes
        const val MAX_REALISTIC_BYTES_PER_SEC = 500_000_000L

        private val RATE_UNIT_REGEX =
            Regex("^\\s*([-+]?\\d+(?:\\.\\d+)?)\\s*([KMG]?b/s|[KMG]?bps|[KMG]?B/s)?\\s*$", RegexOption.IGNORE_CASE)

        /**
         * Safely computes (deltaBytes * 1000) / deltaMs using BigInteger so Long overflow never occurs.
         */
        fun safeComputeBytesPerSec(deltaBytes: Long, deltaMs: Long): Long? {
            if (deltaBytes < 0L || deltaMs <= 0L) return null
            val numerator = BigInteger.valueOf(deltaBytes).multiply(BigInteger.valueOf(1000L))
            val result = numerator.divide(BigInteger.valueOf(deltaMs))
            if (result > BigInteger.valueOf(Long.MAX_VALUE)) return null
            return result.toLong()
        }

        /**
         * Parses router speed values with explicit support for B/s, KB/s, MB/s, GB/s, bps, Kbps, Mbps, Gbps.
         * Negative or malformed inputs return null.
         */
        fun parseThroughputToBytesPerSec(raw: String?): Long? {
            val clean = raw?.trim().orEmpty()
            if (clean.isEmpty() || clean.equals("null", true) || clean.equals("undefined", true)) return null
            val match = RATE_UNIT_REGEX.matchEntire(clean) ?: return null
            val num = match.groupValues[1].toDoubleOrNull() ?: return null
            if (num < 0.0 || num.isNaN() || num.isInfinite()) return null

            val unit = match.groupValues[2].lowercase(Locale.US)
            val bytesPerSec = when (unit) {
                "", "b/s" -> num
                "kb/s" -> num * 1024.0
                "mb/s" -> num * 1024.0 * 1024.0
                "gb/s" -> num * 1024.0 * 1024.0 * 1024.0
                "bps", "b/sec" -> num / 8.0
                "kbps", "kb/sec" -> (num * 1_000.0) / 8.0
                "mbps", "mb/sec" -> (num * 1_000_000.0) / 8.0
                "gbps", "gb/sec" -> (num * 1_000_000_000.0) / 8.0
                else -> return null
            }
            if (bytesPerSec > Long.MAX_VALUE.toDouble()) return null
            return bytesPerSec.toLong()
        }
    }
}
