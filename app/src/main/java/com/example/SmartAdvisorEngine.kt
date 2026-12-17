package com.example

import java.util.Locale
import kotlin.math.abs

/**
 * Pure local Smart Advisor Engine for ZLT S25 LTE routers.
 * Evaluates real LTE signal metrics, connection stability, connected devices,
 * consumption checkpoints, and network performance with strict deduplication & cooldowns.
 * Never fabricates readings or predicts unverified quota exhaustion as fact.
 */
object SmartAdvisorEngine {

    fun analyze(
        snapshot: RouterTelemetrySnapshot,
        speedHistory: List<SpeedSample>,
        stability: StabilityMetrics,
        state: AdvisorState,
        config: AdvisorConfig = AdvisorConfig(),
        nowMs: Long = snapshot.fetchedAtMs,
        bypassCooldown: Boolean = false
    ): AdvisorOutput {
        val candidates = mutableListOf<SmartRecommendation>()
        var updatedKnownDevices = state.knownDevices.toMutableMap()
        val newUnrecognizedIds = linkedSetOf<String>()
        var nextBand = state.lastKnownBand
        var nextRsrp = state.lastKnownRsrp

        // =====================================================================
        // 1. Signal Quality Analysis (RSRP, RSRQ, SINR, Signal Bars)
        // =====================================================================
        val rsrpDbm = parseNumericDb(snapshot.speed.rsrp)
        val rsrqDb = parseNumericDb(snapshot.speed.rsrq)
        val sinrDb = parseNumericDb(snapshot.speed.sinr)
        val bars = snapshot.speed.signalBars

        if (snapshot.sourceAvailable) {
            if (rsrpDbm != null) {
                when {
                    rsrpDbm <= -108 -> {
                        candidates.add(
                            makeRec(
                                key = "signal_weak_rsrp",
                                category = RecommendationCategory.SIGNAL,
                                title = "إشارة LTE ضعيفة جداً",
                                problem = "مستوى استقبال إشارة الجيل الرابع ضعيف وقد يسبب بطء التصفح أو تقطّع الاتصال.",
                                reason = "قيمة RSRP منخفضة عن الحد الموصى به (-105 dBm فأقل).",
                                evidence = buildSignalEvidence(rsrpDbm, rsrqDb, sinrDb, bars, snapshot.speed.band),
                                confidence = ConfidenceLevel.HIGH,
                                severity = SeverityLevel.HIGH,
                                action = "انقل الراوتر قرب نافذة باتجاه البرج أو فعّل الهوائي الخارجي من إعدادات الجهاز.",
                                target = AdvisorTargetTab.SPEED,
                                nowMs = nowMs
                            )
                        )
                    }
                    rsrpDbm <= -98 -> {
                        candidates.add(
                            makeRec(
                                key = "signal_weak_rsrp",
                                category = RecommendationCategory.SIGNAL,
                                title = "إشارة LTE متوسطة تميل للضعف",
                                problem = "قوة الإشارة الواصلة للراوتر أقل من المستوى المثالي مما يحد من أعلى سرعة ممكنة.",
                                reason = "قيمة RSRP تقع في النطاق المتوسط المنخفض (-98 إلى -107 dBm).",
                                evidence = buildSignalEvidence(rsrpDbm, rsrqDb, sinrDb, bars, snapshot.speed.band),
                                confidence = ConfidenceLevel.HIGH,
                                severity = SeverityLevel.MEDIUM,
                                action = "جرّب رفع الراوتر في مكان مكشوف وبعيد عن الجدران السميكة.",
                                target = AdvisorTargetTab.SPEED,
                                nowMs = nowMs
                            )
                        )
                    }
                }

                val prevRsrp = state.lastKnownRsrp
                if (prevRsrp != null) {
                    val delta = rsrpDbm - prevRsrp
                    if (delta <= -8) {
                        candidates.add(
                            makeRec(
                                key = "signal_drop",
                                category = RecommendationCategory.SIGNAL,
                                title = "تراجع ملحوظ في قوة الإشارة",
                                problem = "انخفضت قوة إشارة LTE بمقدار ${abs(delta)} dB مقارنة بالقراءة السابقة.",
                                reason = "تغير RSRP من $prevRsrp dBm إلى $rsrpDbm dBm.",
                                evidence = buildSignalEvidence(rsrpDbm, rsrqDb, sinrDb, bars, snapshot.speed.band),
                                confidence = ConfidenceLevel.MEDIUM,
                                severity = SeverityLevel.MEDIUM,
                                action = "تحقق من ثبات موقع الراوتر أو انتقاله إلى برج آخر.",
                                target = AdvisorTargetTab.SPEED,
                                nowMs = nowMs
                            )
                        )
                    } else if (delta >= 8 && rsrpDbm >= -95) {
                        candidates.add(
                            makeRec(
                                key = "signal_improved",
                                category = RecommendationCategory.SIGNAL,
                                title = "تحسّن جودة استقبال الإشارة",
                                problem = "ارتفعت قوة إشارة LTE بمقدار +$delta dB وأصبحت في نطاق جيد.",
                                reason = "تحسن RSRP من $prevRsrp dBm إلى $rsrpDbm dBm.",
                                evidence = buildSignalEvidence(rsrpDbm, rsrqDb, sinrDb, bars, snapshot.speed.band),
                                confidence = ConfidenceLevel.MEDIUM,
                                severity = SeverityLevel.LOW,
                                action = "حافظ على موقع الراوتر الحالي لأفضل استقرار.",
                                target = AdvisorTargetTab.SPEED,
                                nowMs = nowMs
                            )
                        )
                    }
                }
                nextRsrp = rsrpDbm
            } else if (bars in 0..1) {
                candidates.add(
                    makeRec(
                        key = "signal_low_bars",
                        category = RecommendationCategory.SIGNAL,
                        title = "انخفاض مؤشر إشارة الشبكة ($bars/5)",
                        problem = "مؤشر تغطية الشبكة منخفض حالياً.",
                        reason = "أبلغ الراوتر عن $bars من 5 درجات لقوة الإشارة.",
                        evidence = "أشرطة الإشارة: $bars / 5",
                        confidence = ConfidenceLevel.MEDIUM,
                        severity = SeverityLevel.MEDIUM,
                        action = "ضع الراوتر قرب نافذة مفتوحة وتحقق من حالة الهوائي.",
                        target = AdvisorTargetTab.SPEED,
                        nowMs = nowMs
                    )
                )
            }

            if (sinrDb != null && sinrDb <= 3) {
                candidates.add(
                    makeRec(
                        key = "signal_low_sinr",
                        category = RecommendationCategory.SIGNAL,
                        title = "تشويش مرتفع على إشارة LTE",
                        problem = "جودة الإشارة صافيةً منخفضة بسبب التداخل أو التشويش، ما يخفض سرعة التحميل والرفع.",
                        reason = "قيمة SINR ($sinrDb dB) أقل من 3 dB تشير إلى نسبة ضوضاء مرتفعة.",
                        evidence = buildSignalEvidence(rsrpDbm, rsrqDb, sinrDb, bars, snapshot.speed.band),
                        confidence = ConfidenceLevel.HIGH,
                        severity = if (sinrDb <= 0) SeverityLevel.HIGH else SeverityLevel.MEDIUM,
                        action = "أبعد الراوتر عن الأجهزة الإلكترونية المسببة للتداخل أو جرّب تردداً آخر إن كان مدعوماً.",
                        target = AdvisorTargetTab.ROUTER_PANEL,
                        nowMs = nowMs
                    )
                )
            } else if (rsrqDb != null && rsrqDb <= -15) {
                candidates.add(
                    makeRec(
                        key = "signal_poor_rsrq",
                        category = RecommendationCategory.SIGNAL,
                        title = "انخفاض جودة الإشارة المرجعية (RSRQ)",
                        problem = "تشير قراءة RSRQ إلى ضغط أو تداخل على الخلية المستقبلة.",
                        reason = "قيمة RSRQ ($rsrqDb dB) أقل من -15 dB.",
                        evidence = buildSignalEvidence(rsrpDbm, rsrqDb, sinrDb, bars, snapshot.speed.band),
                        confidence = ConfidenceLevel.MEDIUM,
                        severity = SeverityLevel.MEDIUM,
                        action = "تابع سرعة الاتصال وتأكد من عدد الأجهزة النشطة.",
                        target = AdvisorTargetTab.SPEED,
                        nowMs = nowMs
                    )
                )
            }
        }

        // =====================================================================
        // 2. Internet & Gateway Stability Analysis
        // =====================================================================
        if (!snapshot.wifiConnected) {
            candidates.add(
                makeRec(
                    key = "stability_wifi_lost",
                    category = RecommendationCategory.STABILITY,
                    title = "فقد الاتصال بشبكة Wi-Fi الراوتر",
                    problem = "الهاتف غير متصل حالياً بشبكة الواي فاي الخاصة براوتر ZLT S25.",
                    reason = "لم يتم رصد شبكة Wi-Fi نشطة عبر ConnectivityManager.",
                    evidence = "Wi-Fi: غير متصل",
                    confidence = ConfidenceLevel.HIGH,
                    severity = SeverityLevel.HIGH,
                    action = "أعد توصيل الهاتف بشبكة Wi-Fi الخاصة بالراوتر وتأكد من تشغيله.",
                    target = AdvisorTargetTab.ROUTER_PANEL,
                    nowMs = nowMs
                )
            )
        } else if (!snapshot.sourceAvailable && !snapshot.requiresLogin) {
            candidates.add(
                makeRec(
                    key = "stability_router_unreachable",
                    category = RecommendationCategory.STABILITY,
                    title = "تعذر استلام قراءات من بوابة الراوتر",
                    problem = "شبكة Wi-Fi متصلة لكن بوابة الراوتر لم تستجب لطلبات القراءة.",
                    reason = snapshot.errorMessage.ifBlank { "انتهت مهلة الاستجابة أو البوابة لا تجيب." },
                    evidence = "العنوان: ${snapshot.routerUrl}",
                    confidence = ConfidenceLevel.MEDIUM,
                    severity = SeverityLevel.HIGH,
                    action = "افحص اتصال البوابة من زر «الشبكة» أو سجل الدخول من «لوحة الراوتر».",
                    target = AdvisorTargetTab.ROUTER_PANEL,
                    nowMs = nowMs
                )
            )
        }

        if (stability.disconnectCountRecent >= 2) {
            candidates.add(
                makeRec(
                    key = "stability_frequent_drops",
                    category = RecommendationCategory.STABILITY,
                    title = "انقطاعات متكررة في الاتصال",
                    problem = "تم رصد ${stability.disconnectCountRecent} حالات فقدان اتصال مؤخراً.",
                    reason = "تكرر انقطاع الاتصال بين الهاتف أو البوابة خلال الجلسة الأخيرة.",
                    evidence = "عدد الانقطاعات المسجلة: ${stability.disconnectCountRecent}",
                    confidence = ConfidenceLevel.HIGH,
                    severity = SeverityLevel.HIGH,
                    action = "تحقق من استقرار تغذية الراوتر بالكهرباء ومن جودة إشارة Wi-Fi.",
                    target = AdvisorTargetTab.ROUTER_PANEL,
                    nowMs = nowMs
                )
            )
        }

        val lat = snapshot.speed.gatewayLatencyMs
        if (lat >= 120L) {
            val medianLat = stability.recentLatenciesMs.sorted().let {
                if (it.isEmpty()) lat else it[it.size / 2]
            }
            candidates.add(
                makeRec(
                    key = "stability_high_latency",
                    category = RecommendationCategory.STABILITY,
                    title = "بطء استجابة بوابة الراوتر المحلية",
                    problem = "زمن استجابة الراوتر الداخلي مرتفع ($lat ms) مما قد يبطئ تصفح الصفحات.",
                    reason = "تأخر استجابة الشبكة المحلية (الوسيط المعتاد: $medianLat ms).",
                    evidence = "زمن استجابة البوابة: $lat ms",
                    confidence = if (stability.recentLatenciesMs.size >= 3) ConfidenceLevel.HIGH else ConfidenceLevel.MEDIUM,
                    severity = if (lat >= 250L) SeverityLevel.MEDIUM else SeverityLevel.LOW,
                    action = "اقترب من الراوتر أو قلّل الأجهزة التي تستهلك الشبكة المحلية بكثافة.",
                    target = AdvisorTargetTab.DEVICES,
                    nowMs = nowMs
                )
            )
        }

        // =====================================================================
        // 3. Connected Devices Analysis & Known Devices Registry
        // =====================================================================
        val hadSeededRegistry = updatedKnownDevices.isNotEmpty()
        if (snapshot.sourceAvailable && snapshot.devices.isNotEmpty()) {
            for (dev in snapshot.devices) {
                val existing = updatedKnownDevices[dev.id]
                if (existing == null) {
                    if (hadSeededRegistry) {
                        newUnrecognizedIds.add(dev.id)
                    }
                    updatedKnownDevices[dev.id] = KnownDeviceRecord(
                        id = dev.id,
                        name = dev.name,
                        ipAddress = dev.ipAddress,
                        firstSeenMs = nowMs,
                        lastSeenMs = nowMs
                    )
                } else {
                    updatedKnownDevices[dev.id] = existing.copy(
                        name = if (dev.name.startsWith("جهاز (") && !existing.name.startsWith("جهاز (")) existing.name else dev.name,
                        ipAddress = dev.ipAddress.ifBlank { existing.ipAddress },
                        lastSeenMs = nowMs
                    )
                }
            }
        }

        if (newUnrecognizedIds.isNotEmpty()) {
            val newNames = snapshot.devices
                .filter { it.id in newUnrecognizedIds }
                .joinToString("، ") { "${it.name} (${it.ipAddress.ifBlank { it.macAddress }})" }
            candidates.add(
                makeRec(
                    key = "devices_new_detected",
                    category = RecommendationCategory.DEVICES,
                    title = "رصد ${newUnrecognizedIds.size} جهاز جديد على الشبكة",
                    problem = "تم اتصال جهاز غير موجود في السجل المحلي للأجهزة المعروفة سابقاً.",
                    reason = "مقارنة الأجهزة المتصلة حالياً بسجل الأجهزة المحفوظ محلياً.",
                    evidence = "الأجهزة الجديدة: $newNames",
                    confidence = ConfidenceLevel.HIGH,
                    severity = SeverityLevel.MEDIUM,
                    action = "راجع قائمة الأجهزة للتأكد من أنها تعود لأجهزتك أو أفراد عائلتك.",
                    target = AdvisorTargetTab.DEVICES,
                    nowMs = nowMs
                )
            )
        }

        val devicesWithTraffic = snapshot.devices.filter { (it.totalBytes ?: 0L) > 0L }
        if (devicesWithTraffic.size >= 2) {
            val totalCombined = devicesWithTraffic.sumOf { it.totalBytes ?: 0L }
            val topConsumer = devicesWithTraffic.maxByOrNull { it.totalBytes ?: 0L }
            if (topConsumer != null && totalCombined >= 20L * 1024L * 1024L) {
                val topBytes = topConsumer.totalBytes ?: 0L
                val sharePct = ((topBytes * 100L) / totalCombined).toInt()
                if (sharePct >= 75) {
                    candidates.add(
                        makeRec(
                            key = "devices_top_consumer",
                            category = RecommendationCategory.DEVICES,
                            title = "جهاز واحد يستحوذ على $sharePct% من السحب",
                            problem = "يستهلك «${topConsumer.name}» الحصة الأكبر من بيانات الأجهزة المتصلة.",
                            reason = "سحب ${TelemetryFormatter.formatBytes(topBytes)} من أصل ${TelemetryFormatter.formatBytes(totalCombined)}.",
                            evidence = "الجهاز: ${topConsumer.name} • ${TelemetryFormatter.formatBytes(topBytes)}",
                            confidence = ConfidenceLevel.HIGH,
                            severity = SeverityLevel.LOW,
                            action = "تحقق من التحميلات أو التحديثات التلقائية الجارية على هذا الجهاز.",
                            target = AdvisorTargetTab.PER_DEVICE_TRAFFIC,
                            nowMs = nowMs
                        )
                    )
                }
            }
        }

        val highSpeedDevice = snapshot.devices.maxByOrNull { it.totalBps ?: 0L }
        val highDevBps = highSpeedDevice?.totalBps ?: 0L
        if (highSpeedDevice != null && highDevBps >= 2_500_000L) {
            candidates.add(
                makeRec(
                    key = "devices_speed_spike",
                    category = RecommendationCategory.DEVICES,
                    title = "نشاط سحب عالٍ على جهاز «${highSpeedDevice.name}»",
                    problem = "يسحب هذا الجهاز سرعة مرتفعة قد تؤثر على استجابة باقي الأجهزة.",
                    reason = "سرعة السحب الحالية للجهاز بلغت ${TelemetryFormatter.formatSpeedBitsPerSec(highDevBps)}.",
                    evidence = "الجهاز: ${highSpeedDevice.name} • التنزيل: ${TelemetryFormatter.formatSpeedBitsPerSec(highSpeedDevice.downloadBps)}",
                    confidence = ConfidenceLevel.MEDIUM,
                    severity = SeverityLevel.LOW,
                    action = "افتح شاشة سحبية الأجهزة لمتابعة الاستهلاك المباشر.",
                    target = AdvisorTargetTab.PER_DEVICE_TRAFFIC,
                    nowMs = nowMs
                )
            )
        }

        // =====================================================================
        // 4. Internet Consumption & Quota Forecasting Analysis
        // =====================================================================
        val updatedCheckpoints = state.usageCheckpoints.toMutableList()
        val observedTotal = snapshot.usage.allTimeTotalBytes.takeIf { it > 0L }
            ?: snapshot.usage.monthlyTotalBytes.takeIf { it > 0L }
            ?: snapshot.usage.sessionTotalBytes.takeIf { it > 0L }

        if (snapshot.sourceAvailable && observedTotal != null) {
            val lastCp = updatedCheckpoints.lastOrNull()
            val shouldAppend = lastCp == null ||
                (nowMs - lastCp.timestampMs) >= 15 * 60 * 1000L ||
                abs(observedTotal - lastCp.cumulativeBytes) >= 5L * 1024L * 1024L
            if (shouldAppend) {
                updatedCheckpoints.add(UsageCheckpoint(nowMs, observedTotal))
                while (updatedCheckpoints.size > 48) {
                    updatedCheckpoints.removeAt(0)
                }
            }
        }

        val monthlyTotal = snapshot.usage.monthlyTotalBytes
        val monthlyLimit = snapshot.usage.monthlyLimitBytes
        val remainingQuota = if (monthlyLimit > 0L) (monthlyLimit - monthlyTotal).coerceAtLeast(0L) else null

        val dayAgoMs = nowMs - 24L * 60L * 60L * 1000L
        val dailyBaselineCp = updatedCheckpoints.firstOrNull { it.timestampMs >= dayAgoMs }
        val dailyUsed = if (observedTotal != null && dailyBaselineCp != null && observedTotal >= dailyBaselineCp.cumulativeBytes) {
            observedTotal - dailyBaselineCp.cumulativeBytes
        } else {
            snapshot.usage.sessionTotalBytes.takeIf { snapshot.usage.hasUsageData }
        }

        // Compute real average daily burn rate only when checkpoints span >= 1 hour
        var avgDailyBytes: Long? = null
        var estDaysLeft: Double? = null
        var forecastConf = ConfidenceLevel.LOW
        var forecastMsg = "لا تتوفر قراءات زمنية كافية لتقدير معدل الاستهلاك اليومي بدقة."

        if (updatedCheckpoints.size >= 2) {
            val firstCp = updatedCheckpoints.first()
            val lastCp = updatedCheckpoints.last()
            val spanMs = lastCp.timestampMs - firstCp.timestampMs
            val deltaBytes = lastCp.cumulativeBytes - firstCp.cumulativeBytes
            if (spanMs >= 60L * 60L * 1000L && deltaBytes > 0L) {
                val perDay = ((deltaBytes.toDouble() / spanMs.toDouble()) * 86_400_000.0).toLong()
                avgDailyBytes = perDay
                forecastConf = if (spanMs >= 24L * 60L * 60L * 1000L) ConfidenceLevel.HIGH else ConfidenceLevel.MEDIUM

                if (remainingQuota != null && perDay > 0L) {
                    estDaysLeft = remainingQuota.toDouble() / perDay.toDouble()
                    val daysRounded = String.format(Locale.US, "%.1f", estDaysLeft)
                    forecastMsg = "بالمعدل الحالي (${TelemetryFormatter.formatBytes(perDay)}/يوم)، تكفي الباقة قرابة $daysRounded يوماً."
                } else {
                    forecastMsg = "معدل الاستهلاك المحسوب من السجل الفعلي: ${TelemetryFormatter.formatBytes(perDay)} يومياً."
                }
            }
        }

        if (remainingQuota != null && monthlyLimit > 0L) {
            val usedPct = ((monthlyTotal * 100L) / monthlyLimit).toInt()
            if (usedPct >= config.monthlyAlertPercent) {
                candidates.add(
                    makeRec(
                        key = "usage_quota_threshold",
                        category = RecommendationCategory.USAGE,
                        title = "اقتراب نفاد الباقة الشهرية ($usedPct%)",
                        problem = "وصل استهلاكك الشهري إلى ${TelemetryFormatter.formatBytes(monthlyTotal)} من أصل ${TelemetryFormatter.formatBytes(monthlyLimit)}.",
                        reason = "تجاوز الاستهلاك نسبة التنبيه المحددة (${config.monthlyAlertPercent}%).",
                        evidence = "المتبقي: ${TelemetryFormatter.formatBytes(remainingQuota)} • $forecastMsg",
                        confidence = ConfidenceLevel.HIGH,
                        severity = if (usedPct >= 95) SeverityLevel.HIGH else SeverityLevel.MEDIUM,
                        action = "راقب استهلاك الأجهزة الأكثر سحباً أو فعّل توفير البيانات على الهواتف.",
                        target = AdvisorTargetTab.USAGE,
                        nowMs = nowMs
                    )
                )
            }
        }

        val dailyLimitBytes = config.dailyAlertMb * 1024L * 1024L
        if (dailyUsed != null && dailyUsed >= dailyLimitBytes) {
            candidates.add(
                makeRec(
                    key = "usage_daily_spike",
                    category = RecommendationCategory.USAGE,
                    title = "استهلاك يومي مرتفع (${TelemetryFormatter.formatBytes(dailyUsed)})",
                    problem = "تجاوز الاستهلاك الملاحظ خلال 24 ساعة الحد التنبيهي (${TelemetryFormatter.formatBytes(dailyLimitBytes)}).",
                    reason = "مقارنة استهلاك الجلسة/السجل اليومي بالحد القابل للتخصيص.",
                    evidence = "الاستهلاك الملاحظ: ${TelemetryFormatter.formatBytes(dailyUsed)}",
                    confidence = if (dailyBaselineCp != null) ConfidenceLevel.HIGH else ConfidenceLevel.MEDIUM,
                    severity = SeverityLevel.MEDIUM,
                    action = "راجع تبويب «سحبية الأجهزة» لمعرفة أي جهاز يستهلك البيانات.",
                    target = AdvisorTargetTab.PER_DEVICE_TRAFFIC,
                    nowMs = nowMs
                )
            )
        }

        // =====================================================================
        // 5. Smart Network Performance & Band Analysis
        // =====================================================================
        val curBand = snapshot.speed.band
        if (snapshot.sourceAvailable && curBand.isNotBlank()) {
            if (state.lastKnownBand.isNotBlank() && state.lastKnownBand != curBand) {
                candidates.add(
                    makeRec(
                        key = "perf_band_changed",
                        category = RecommendationCategory.PERFORMANCE,
                        title = "انتقل الراوتر إلى $curBand",
                        problem = "تغيّر نطاق LTE الفعال من ${state.lastKnownBand} إلى $curBand.",
                        reason = "بدّل المودم التردد المتصل بالبرج؛ بعض النطاقات تعطي تغطية أوسع وأخرى سعة سرعة أعلى.",
                        evidence = "النطاق السابق: ${state.lastKnownBand} ← الحالي: $curBand",
                        confidence = ConfidenceLevel.HIGH,
                        severity = SeverityLevel.LOW,
                        action = "راقب سرعة التحميل على النطاق الجديد في شاشة السرعة.",
                        target = AdvisorTargetTab.SPEED,
                        nowMs = nowMs
                    )
                )
            }
            nextBand = curBand
        }

        val dlNow = snapshot.speed.downloadBytesPerSec
        val hasCongestionEvidence = snapshot.sourceAvailable &&
            snapshot.devices.size >= 6 &&
            ((sinrDb != null && sinrDb <= 5) || lat >= 80L || (dlNow != null && dlNow < 150_000L && speedHistory.size >= 3))

        if (hasCongestionEvidence) {
            candidates.add(
                makeRec(
                    key = "perf_network_congestion",
                    category = RecommendationCategory.PERFORMANCE,
                    title = "ضغط ملحوظ على الشبكة (${snapshot.devices.size} أجهزة)",
                    problem = "عدد الأجهزة المتصلة مرتفع بالتزامن مع مؤشرات ضغط على الاتصال.",
                    reason = "تزامن اتصال ${snapshot.devices.size} أجهزة مع انخفاض جودة الاستجابة أو السرعة.",
                    evidence = "الأجهزة: ${snapshot.devices.size}" +
                        (if (sinrDb != null) " • SINR: $sinrDb dB" else "") +
                        (if (lat > 0L) " • استجابة: $lat ms" else ""),
                    confidence = ConfidenceLevel.MEDIUM,
                    severity = SeverityLevel.MEDIUM,
                    action = "افصل الأجهزة غير المستخدمة مؤقتاً لتحسين استجابة الشبكة.",
                    target = AdvisorTargetTab.DEVICES,
                    nowMs = nowMs
                )
            )
        }

        // =====================================================================
        // 6. Deduplication, Cooldown, Dismissal & History Management
        // =====================================================================
        val nextCooldowns = state.cooldownUntilByKey.toMutableMap()
        val nextLastSeverity = state.lastSeverityByKey.toMutableMap()
        val nextHistory = state.history.toMutableList()
        val activeOut = mutableListOf<SmartRecommendation>()

        for (rec in candidates) {
            if (state.dismissedKeys.contains(rec.dedupKey)) {
                continue
            }
            val cooldownEnd = nextCooldowns[rec.dedupKey] ?: 0L
            val prevSeverity = nextLastSeverity[rec.dedupKey]
            val escalated = prevSeverity != null && rec.severity.ordinal < prevSeverity.ordinal // HIGH=0 < MEDIUM=1 < LOW=2

            activeOut.add(rec)

            if (bypassCooldown || nowMs >= cooldownEnd || escalated) {
                nextCooldowns[rec.dedupKey] = nowMs + config.cooldownMs
                nextLastSeverity[rec.dedupKey] = rec.severity
                // Avoid exact duplicate adjacent entry in history
                val latestSame = nextHistory.firstOrNull { it.dedupKey == rec.dedupKey }
                if (latestSame == null || latestSame.evidenceReadings != rec.evidenceReadings || (nowMs - latestSame.createdAtMs) >= config.cooldownMs) {
                    nextHistory.add(0, rec)
                }
            }
        }

        while (nextHistory.size > 50) {
            nextHistory.removeAt(nextHistory.lastIndex)
        }

        val sortedActive = activeOut.sortedBy { it.severity.ordinal }

        val updatedState = state.copy(
            knownDevices = updatedKnownDevices,
            usageCheckpoints = updatedCheckpoints,
            history = nextHistory,
            cooldownUntilByKey = nextCooldowns,
            lastSeverityByKey = nextLastSeverity,
            lastKnownBand = nextBand,
            lastKnownRsrp = nextRsrp
        )

        return AdvisorOutput(
            activeRecommendations = sortedActive,
            historyRecommendations = nextHistory,
            newUnrecognizedDeviceIds = newUnrecognizedIds,
            remainingQuotaBytes = remainingQuota,
            dailyUsedBytes = dailyUsed,
            averageDailyBytes = avgDailyBytes,
            estimatedDaysRemaining = estDaysLeft,
            forecastConfidence = forecastConf,
            forecastMessage = forecastMsg,
            updatedState = updatedState
        )
    }

    private fun makeRec(
        key: String,
        category: RecommendationCategory,
        title: String,
        problem: String,
        reason: String,
        evidence: String,
        confidence: ConfidenceLevel,
        severity: SeverityLevel,
        action: String,
        target: AdvisorTargetTab,
        nowMs: Long
    ): SmartRecommendation {
        return SmartRecommendation(
            id = "${key}_$nowMs",
            dedupKey = key,
            category = category,
            title = title,
            problemDescription = problem,
            technicalReason = reason,
            evidenceReadings = evidence,
            confidence = confidence,
            severity = severity,
            suggestedAction = action,
            targetTab = target,
            createdAtMs = nowMs
        )
    }

    private fun buildSignalEvidence(
        rsrp: Int?,
        rsrq: Int?,
        sinr: Int?,
        bars: Int,
        band: String
    ): String {
        val parts = mutableListOf<String>()
        if (rsrp != null) parts.add("RSRP: $rsrp dBm")
        if (rsrq != null) parts.add("RSRQ: $rsrq dB")
        if (sinr != null) parts.add("SINR: $sinr dB")
        if (bars >= 0) parts.add("الأشرطة: $bars/5")
        if (band.isNotBlank()) parts.add(band)
        return parts.joinToString(" • ").ifBlank { "لا توجد قراءات إشارة تفصيلية" }
    }

    fun parseNumericDb(raw: String): Int? {
        val clean = raw.trim()
        if (clean.isEmpty()) return null
        val match = Regex("([-+]?\\d+)").find(clean) ?: return null
        return match.groupValues[1].toIntOrNull()
    }
}
