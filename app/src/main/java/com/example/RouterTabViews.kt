package com.example

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.RouterTabUiHelpers.COLOR_BG
import com.example.RouterTabUiHelpers.COLOR_CHIP
import com.example.RouterTabUiHelpers.COLOR_DARK
import com.example.RouterTabUiHelpers.COLOR_DIVIDER
import com.example.RouterTabUiHelpers.COLOR_MUTED
import com.example.RouterTabUiHelpers.COLOR_PRIMARY
import com.example.RouterTabUiHelpers.COLOR_PRIMARY_SOFT
import com.example.RouterTabUiHelpers.COLOR_SUCCESS
import com.example.RouterTabUiHelpers.COLOR_SUCCESS_SOFT
import com.example.RouterTabUiHelpers.COLOR_WARN
import com.example.RouterTabUiHelpers.COLOR_WARN_SOFT
import com.example.RouterTabUiHelpers.dp
import com.example.RouterTabUiHelpers.formatTimestamp
import com.example.RouterTabUiHelpers.makeActionButton
import com.example.RouterTabUiHelpers.makeBadge
import com.example.RouterTabUiHelpers.makeBannerStateCard
import com.example.RouterTabUiHelpers.makeCard
import com.example.RouterTabUiHelpers.makeMetricRow
import com.example.RouterTabUiHelpers.makeProportionalBar

data class TelemetryUiState(
    val snapshot: RouterTelemetrySnapshot = RouterTelemetrySnapshot(),
    val speedHistory: List<SpeedSample> = emptyList(),
    val advisorOutput: AdvisorOutput = AdvisorOutput(
        activeRecommendations = emptyList(),
        historyRecommendations = emptyList(),
        newUnrecognizedDeviceIds = emptySet(),
        remainingQuotaBytes = null,
        dailyUsedBytes = null,
        averageDailyBytes = null,
        estimatedDaysRemaining = null,
        forecastConfidence = ConfidenceLevel.LOW,
        forecastMessage = "لا تتوفر قراءات زمنية كافية بعد.",
        updatedState = AdvisorState()
    ),
    val livePolling: Boolean = true,
    val serviceState: MonitorServiceState = MonitorServiceState.STOPPED,
    val notificationEnabled: Boolean = true,
    val notificationPermissionGranted: Boolean = true,
    val monitorIntervalMs: Long = 2500L,
    val monthlyAlertPercent: Int = 85,
    val dailyAlertMb: Long = 3072L
)

class RouterTelemetryTabPanel(
    private val context: Context,
    private val amiri: Typeface?,
    private val onRequestRefresh: () -> Unit,
    private val onToggleLivePolling: () -> Unit,
    private val onGoToRouterTab: () -> Unit,
    private val onToggleNotificationService: () -> Unit,
    private val onTogglePauseService: () -> Unit,
    private val onChangeMonitorIntervalMs: (Long) -> Unit,
    private val onDismissRecommendation: (String) -> Unit,
    private val onRestoreDismissed: () -> Unit,
    private val onReanalyzeAdvisor: () -> Unit,
    private val onNavigateToTargetTab: (AdvisorTargetTab) -> Unit,
    private val onUpdateMonthlyAlertPercent: (Int) -> Unit,
    private val onUpdateDailyAlertMb: (Long) -> Unit
) {

    enum class TabKind {
        ADVISOR,
        DEVICES,
        SPEED,
        USAGE,
        PER_DEVICE_TRAFFIC
    }

    private enum class DeviceFilter { ALL, WIFI, LAN }
    private enum class PerDeviceSort { CONSUMPTION, SPEED, NAME }

    private var deviceFilter = DeviceFilter.ALL
    private var perDeviceSort = PerDeviceSort.CONSUMPTION
    private var showAdvisorHistory = false

    val rootScrollView: ScrollView
    private val contentColumn: LinearLayout
    private var currentKind = TabKind.DEVICES
    private var uiState = TelemetryUiState()

    init {
        contentColumn = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(context, 14), dp(context, 12), dp(context, 14), dp(context, 24))
            setBackgroundColor(COLOR_BG)
        }
        rootScrollView = ScrollView(context).apply {
            isFillViewport = true
            setBackgroundColor(COLOR_BG)
            visibility = View.GONE
            addView(
                contentColumn,
                ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
    }

    fun showTab(kind: TabKind, state: TelemetryUiState) {
        currentKind = kind
        uiState = state
        rootScrollView.visibility = View.VISIBLE
        render()
    }

    fun updateData(state: TelemetryUiState) {
        uiState = state
        if (rootScrollView.visibility == View.VISIBLE) {
            render()
        }
    }

    fun hide() {
        rootScrollView.visibility = View.GONE
    }

    private fun render() {
        contentColumn.removeAllViews()
        when (currentKind) {
            TabKind.ADVISOR -> renderAdvisorTab()
            TabKind.DEVICES -> renderDevicesTab()
            TabKind.SPEED -> renderSpeedTab()
            TabKind.USAGE -> renderUsageTab()
            TabKind.PER_DEVICE_TRAFFIC -> renderPerDeviceTrafficTab()
        }
    }

    private fun renderHeaderWithStatusIfNeeded(title: String, subtitle: String) {
        val snap = uiState.snapshot
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        titleCol.addView(TextView(context).apply {
            text = title
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(COLOR_DARK)
        })
        titleCol.addView(TextView(context).apply {
            text = subtitle
            typeface = amiri ?: Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(COLOR_MUTED)
        })

        headerRow.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(
            makeActionButton(context, "تحديث", amiri, primary = false, onClick = onRequestRefresh).apply {
                contentDescription = "تحديث البيانات"
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 48))
        )
        contentColumn.addView(
            headerRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 10)
            }
        )

        if (!snap.sourceAvailable) {
            val bannerTitle = if (snap.requiresLogin) {
                "مطلوب تسجيل الدخول للراوتر"
            } else {
                "في انتظار بيانات الراوتر الحقيقية"
            }
            val bannerMsg = if (snap.requiresLogin) {
                "يرجى تسجيل الدخول في تبويب «لوحة الراوتر» أولاً حتى يتمكن التطبيق من جلب البيانات المباشرة من الراوتر."
            } else {
                snap.errorMessage.ifBlank {
                    "تأكد من الاتصال بشبكة Wi-Fi الخاصة براوتر ZLT S25 وتسجيل الدخول في «لوحة الراوتر»."
                }
            }
            contentColumn.addView(
                makeBannerStateCard(
                    ctx = context,
                    amiri = amiri,
                    title = bannerTitle,
                    message = bannerMsg,
                    isWarning = snap.requiresLogin,
                    onGoToRouterLogin = onGoToRouterTab,
                    onRefresh = onRequestRefresh
                ),
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(context, 12)
                }
            )
        }
    }

    // =========================================================================
    // Tab: Smart Advisor
    // =========================================================================
    private fun renderAdvisorTab() {
        val snap = uiState.snapshot
        renderHeaderWithStatusIfNeeded(
            "الاقتراحات الذكية",
            "تحليل محلي للإشارة والاستهلاك والأجهزة • ${formatTimestamp(snap.fetchedAtMs)}"
        )
        SmartAdvisorTabView.render(
            context = context,
            container = contentColumn,
            amiri = amiri,
            snapshot = snap,
            advisorOutput = uiState.advisorOutput,
            serviceState = uiState.serviceState,
            notificationEnabled = uiState.notificationEnabled,
            notificationPermissionGranted = uiState.notificationPermissionGranted,
            showHistoryExpanded = showAdvisorHistory,
            onToggleHistory = {
                showAdvisorHistory = !showAdvisorHistory
                render()
            },
            onReanalyzeNow = onReanalyzeAdvisor,
            onDismissRecommendation = onDismissRecommendation,
            onRestoreDismissed = onRestoreDismissed,
            onNavigateToTargetTab = onNavigateToTargetTab,
            onToggleNotificationService = onToggleNotificationService,
            onTogglePauseService = onTogglePauseService,
            onOpenRouterLogin = onGoToRouterTab
        )
    }

    // =========================================================================
    // Tab: Connected Devices
    // =========================================================================
    private fun renderDevicesTab() {
        val snap = uiState.snapshot
        val devices = snap.devices
        val wifiCount = devices.count { it.isWireless }
        val lanCount = devices.size - wifiCount
        val newIds = uiState.advisorOutput.newUnrecognizedDeviceIds

        renderHeaderWithStatusIfNeeded(
            "الأجهزة المتصلة بالراوتر",
            "آخر تحديث: ${formatTimestamp(snap.fetchedAtMs)}"
        )

        val kpiRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        fun addKpi(label: String, countVal: Int, accent: Int, isLast: Boolean) {
            val card = makeCard(context).apply {
                gravity = Gravity.CENTER
                setPadding(dp(context, 8), dp(context, 10), dp(context, 8), dp(context, 10))
            }
            card.addView(TextView(context).apply {
                text = countVal.toString()
                typeface = Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                setTextColor(accent)
                gravity = Gravity.CENTER
            })
            card.addView(TextView(context).apply {
                text = label
                typeface = amiri ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(COLOR_MUTED)
                gravity = Gravity.CENTER
            })
            kpiRow.addView(
                card,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (!isLast) marginEnd = dp(context, 8)
                }
            )
        }
        addKpi("الإجمالي", devices.size, COLOR_PRIMARY, false)
        addKpi("لاسلكي Wi-Fi", wifiCount, COLOR_SUCCESS, false)
        addKpi("سلكي LAN", lanCount, COLOR_DARK, true)

        contentColumn.addView(
            kpiRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 10)
            }
        )

        val filterRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val filters = listOf(
            DeviceFilter.ALL to "الكل (${devices.size})",
            DeviceFilter.WIFI to "Wi-Fi ($wifiCount)",
            DeviceFilter.LAN to "LAN ($lanCount)"
        )
        filters.forEachIndexed { idx, (f, label) ->
            val btn = makeActionButton(context, label, amiri, primary = deviceFilter == f) {
                deviceFilter = f
                render()
            }
            filterRow.addView(
                btn,
                LinearLayout.LayoutParams(0, dp(context, 48), 1f).apply {
                    if (idx < filters.lastIndex) marginEnd = dp(context, 6)
                }
            )
        }
        contentColumn.addView(
            filterRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        )

        val filtered = when (deviceFilter) {
            DeviceFilter.ALL -> devices
            DeviceFilter.WIFI -> devices.filter { it.isWireless }
            DeviceFilter.LAN -> devices.filter { !it.isWireless }
        }

        if (filtered.isEmpty()) {
            val emptyCard = makeCard(context)
            emptyCard.addView(TextView(context).apply {
                text = if (snap.sourceAvailable) {
                    "لا توجد أجهزة مطابقة ضمن هذا القسم حالياً."
                } else {
                    "لم يتم جلب قائمة الأجهزة بعد. تأكد من الاتصال بالراوتر أو تسجيل الدخول."
                }
                typeface = amiri ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(COLOR_MUTED)
                gravity = Gravity.CENTER
            })
            contentColumn.addView(emptyCard)
            return
        }

        for (dev in filtered) {
            val card = makeCard(context)
            val isNew = dev.id in newIds
            val topLine = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            topLine.addView(
                TextView(context).apply {
                    text = dev.name
                    typeface = amiri ?: Typeface.DEFAULT_BOLD
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                    setTextColor(COLOR_DARK)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            topLine.addView(
                makeBadge(
                    context,
                    dev.connectionType,
                    if (dev.isWireless) COLOR_PRIMARY else COLOR_SUCCESS,
                    if (dev.isWireless) COLOR_PRIMARY_SOFT else COLOR_SUCCESS_SOFT
                )
            )
            card.addView(topLine)

            if (isNew) {
                card.addView(
                    makeBadge(context, "جهاز جديد — غير مسجل في السجل المحلي سابقاً", COLOR_WARN, COLOR_WARN_SOFT),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = dp(context, 4)
                        bottomMargin = dp(context, 4)
                    }
                )
            }

            if (dev.ipAddress.isNotBlank()) {
                card.addView(makeMetricRow(context, "عنوان IP", dev.ipAddress, amiri))
            }
            if (dev.macAddress.isNotBlank()) {
                card.addView(makeMetricRow(context, "عنوان MAC", dev.macAddress, amiri))
            }
            if (dev.connectedDurationSec > 0L) {
                card.addView(makeMetricRow(context, "مدة الاتصال", TelemetryFormatter.formatDuration(dev.connectedDurationSec), amiri))
            }
            if (dev.linkRateMbps != null) {
                card.addView(makeMetricRow(context, "سرعة الربط (PHY)", "${dev.linkRateMbps} Mbps", amiri, COLOR_PRIMARY))
            }
            if (dev.signalRssi.isNotBlank()) {
                card.addView(makeMetricRow(context, "إشارة Wi-Fi", dev.signalRssi, amiri))
            }

            contentColumn.addView(
                card,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(context, 10)
                }
            )
        }
    }

    // =========================================================================
    // Tab: Live Connection Speed + Background Notification Controls
    // =========================================================================
    private fun renderSpeedTab() {
        val snap = uiState.snapshot
        val sp = snap.speed
        renderHeaderWithStatusIfNeeded(
            "سرعة الاتصال الحية",
            "التحديث: ${if (uiState.livePolling) "كل ${formatIntervalLabel(uiState.monitorIntervalMs)}" else "متوقف مؤقتاً"} • ${formatTimestamp(snap.fetchedAtMs)}"
        )

        // Speed Measurement Source & Confidence Strip
        val sourceCard = makeCard(context)
        val sourceRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        sourceRow.addView(TextView(context).apply {
            text = "مصدر القياس: ${sp.source.arabicLabel}"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(COLOR_DARK)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val confColor = when (sp.confidence) {
            ConfidenceLevel.HIGH -> COLOR_SUCCESS
            ConfidenceLevel.MEDIUM -> COLOR_PRIMARY
            ConfidenceLevel.LOW -> COLOR_WARN
        }
        val confBg = when (sp.confidence) {
            ConfidenceLevel.HIGH -> COLOR_SUCCESS_SOFT
            ConfidenceLevel.MEDIUM -> COLOR_PRIMARY_SOFT
            ConfidenceLevel.LOW -> COLOR_WARN_SOFT
        }
        sourceRow.addView(makeBadge(context, "الثقة: ${sp.confidence.arabicLabel}", confColor, confBg))
        sourceCard.addView(sourceRow)

        if (sp.sourceDetail.isNotBlank()) {
            sourceCard.addView(TextView(context).apply {
                text = sp.sourceDetail
                typeface = amiri ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(COLOR_MUTED)
                setPadding(0, dp(context, 4), 0, 0)
            })
        }
        contentColumn.addView(
            sourceCard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 10)
            }
        )

        // Hero Download & Upload Speed Cards
        val speedRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }

        val dlCard = makeCard(context).apply { gravity = Gravity.CENTER }
        dlCard.addView(TextView(context).apply {
            text = "سرعة التحميل (Download)"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(COLOR_MUTED)
            gravity = Gravity.CENTER
        })
        dlCard.addView(TextView(context).apply {
            text = if (snap.sourceAvailable) TelemetryFormatter.formatSpeedBitsPerSec(sp.downloadBytesPerSec) else "—"
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(COLOR_PRIMARY)
            gravity = Gravity.CENTER
            setPadding(0, dp(context, 4), 0, dp(context, 2))
        })
        dlCard.addView(TextView(context).apply {
            text = if (snap.sourceAvailable) TelemetryFormatter.formatSpeedBytesPerSec(sp.downloadBytesPerSec) else ""
            typeface = Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(COLOR_MUTED)
            gravity = Gravity.CENTER
        })

        val ulCard = makeCard(context).apply { gravity = Gravity.CENTER }
        ulCard.addView(TextView(context).apply {
            text = "سرعة الرفع (Upload)"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(COLOR_MUTED)
            gravity = Gravity.CENTER
        })
        ulCard.addView(TextView(context).apply {
            text = if (snap.sourceAvailable) TelemetryFormatter.formatSpeedBitsPerSec(sp.uploadBytesPerSec) else "—"
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(COLOR_SUCCESS)
            gravity = Gravity.CENTER
            setPadding(0, dp(context, 4), 0, dp(context, 2))
        })
        ulCard.addView(TextView(context).apply {
            text = if (snap.sourceAvailable) TelemetryFormatter.formatSpeedBytesPerSec(sp.uploadBytesPerSec) else ""
            typeface = Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(COLOR_MUTED)
            gravity = Gravity.CENTER
        })

        speedRow.addView(
            dlCard,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(context, 8) }
        )
        speedRow.addView(ulCard, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        contentColumn.addView(
            speedRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        )

        // Live Speed Chart Card
        val chartCard = makeCard(context)
        val chartTitleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        chartTitleRow.addView(TextView(context).apply {
            text = "مخطط السرعة اللحظي"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(COLOR_DARK)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        chartTitleRow.addView(makeBadge(context, "تحميل", COLOR_PRIMARY, COLOR_PRIMARY_SOFT))
        chartTitleRow.addView(
            makeBadge(context, "رفع", COLOR_SUCCESS, COLOR_SUCCESS_SOFT),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(context, 6)
            }
        )
        chartCard.addView(chartTitleRow)

        val chartView = SpeedHistoryChartView(context).apply {
            submitSamples(uiState.speedHistory)
        }
        chartCard.addView(
            chartView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 150)).apply {
                topMargin = dp(context, 8)
            }
        )
        contentColumn.addView(
            chartCard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        )

        // Signal & Network Metrics Card
        val netCard = makeCard(context)
        netCard.addView(TextView(context).apply {
            text = "تفاصيل الشبكة والإشارة"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(COLOR_PRIMARY)
            setPadding(0, 0, 0, dp(context, 6))
        })
        netCard.addView(makeMetricRow(context, "وضع الشبكة", sp.networkMode.ifBlank { "—" }, amiri))
        netCard.addView(makeMetricRow(context, "نطاق التردد", sp.band.ifBlank { "—" }, amiri))
        netCard.addView(
            makeMetricRow(
                context,
                "قوة الإشارة",
                if (sp.signalBars >= 0) "${sp.signalBars} / 5" else "—",
                amiri
            )
        )
        if (sp.rsrp.isNotBlank()) netCard.addView(makeMetricRow(context, "RSRP", sp.rsrp, amiri))
        if (sp.rsrq.isNotBlank()) netCard.addView(makeMetricRow(context, "RSRQ", sp.rsrq, amiri))
        if (sp.sinr.isNotBlank()) netCard.addView(makeMetricRow(context, "SINR", sp.sinr, amiri))
        if (sp.rssi.isNotBlank()) netCard.addView(makeMetricRow(context, "RSSI", sp.rssi, amiri))
        if (sp.gatewayLatencyMs >= 0L) {
            netCard.addView(makeMetricRow(context, "زمن استجابة البوابة", "${sp.gatewayLatencyMs} ms", amiri))
        }
        netCard.addView(makeMetricRow(context, "عنوان WAN IP", sp.wanIp.ifBlank { "—" }, amiri))
        netCard.addView(
            makeMetricRow(
                context,
                "مدة الجلسة الحالية",
                TelemetryFormatter.formatDuration(snap.usage.sessionDurationSec),
                amiri
            )
        )
        contentColumn.addView(
            netCard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        )

        // Background Speed Notification & Polling Interval Card
        val svcCard = makeCard(context)
        val svcHeader = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(context, 6))
        }
        svcHeader.addView(TextView(context).apply {
            text = "مراقبة السرعة في إشعارات الهاتف"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(COLOR_PRIMARY)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val stColor = when (uiState.serviceState) {
            MonitorServiceState.RUNNING -> COLOR_SUCCESS
            MonitorServiceState.PAUSED -> COLOR_WARN
            MonitorServiceState.STOPPED -> COLOR_MUTED
        }
        val stBg = when (uiState.serviceState) {
            MonitorServiceState.RUNNING -> COLOR_SUCCESS_SOFT
            MonitorServiceState.PAUSED -> COLOR_WARN_SOFT
            MonitorServiceState.STOPPED -> COLOR_CHIP
        }
        svcHeader.addView(makeBadge(context, uiState.serviceState.arabicLabel, stColor, stBg))
        svcCard.addView(svcHeader)

        svcCard.addView(TextView(context).apply {
            text = "يستمر الإشعار بتحديث سرعة التنزيل والرفع الفعلية في الخلفية وعند إغلاق الشاشة، وفق صلاحيات النظام."
            typeface = amiri ?: Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(COLOR_MUTED)
            setPadding(0, 0, 0, dp(context, 8))
        })

        if (!uiState.notificationPermissionGranted) {
            svcCard.addView(TextView(context).apply {
                text = "تنبيه: يرجى منح صلاحية الإشعارات لعرض السرعة في شريط النظام."
                typeface = amiri ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(COLOR_WARN)
                setPadding(0, 0, 0, dp(context, 8))
            })
        }

        val svcBtnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, 0, 0, dp(context, 10))
        }
        val notifToggleText = if (uiState.notificationEnabled && uiState.serviceState != MonitorServiceState.STOPPED) {
            "إيقاف الإشعار"
        } else {
            "تفعيل إشعار السرعة"
        }
        svcBtnRow.addView(
            makeActionButton(
                context,
                notifToggleText,
                amiri,
                primary = uiState.serviceState == MonitorServiceState.STOPPED,
                onClick = onToggleNotificationService
            ).apply { contentDescription = notifToggleText },
            LinearLayout.LayoutParams(0, dp(context, 48), 1f).apply { marginEnd = dp(context, 8) }
        )
        if (uiState.serviceState != MonitorServiceState.STOPPED) {
            val pauseText = if (uiState.serviceState == MonitorServiceState.PAUSED) "استئناف" else "إيقاف مؤقت"
            svcBtnRow.addView(
                makeActionButton(context, pauseText, amiri, primary = false, onClick = onTogglePauseService).apply {
                    contentDescription = pauseText
                },
                LinearLayout.LayoutParams(0, dp(context, 48), 1f)
            )
        }
        svcCard.addView(svcBtnRow)

        svcCard.addView(TextView(context).apply {
            text = "فاصل تحديث القياس والإشعار"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(COLOR_DARK)
            setPadding(0, 0, 0, dp(context, 6))
        })

        val intervalRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val intervals = listOf(1000L to "1 ث", 2500L to "2.5 ث", 5000L to "5 ث", 10_000L to "10 ث")
        intervals.forEachIndexed { idx, (ms, label) ->
            intervalRow.addView(
                makeActionButton(context, label, amiri, primary = uiState.monitorIntervalMs == ms) {
                    onChangeMonitorIntervalMs(ms)
                }.apply { contentDescription = "تحديث كل $label" },
                LinearLayout.LayoutParams(0, dp(context, 48), 1f).apply {
                    if (idx < intervals.lastIndex) marginEnd = dp(context, 6)
                }
            )
        }
        svcCard.addView(intervalRow)
        contentColumn.addView(
            svcCard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        )

        contentColumn.addView(
            makeActionButton(
                context,
                if (uiState.livePolling) "إيقاف التحديث داخل الشاشة مؤقتاً" else "تشغيل التحديث داخل الشاشة",
                amiri,
                primary = !uiState.livePolling,
                onClick = onToggleLivePolling
            ),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 48))
        )
    }

    // =========================================================================
    // Tab: Data Consumption / Usage + Quota Forecast & Thresholds
    // =========================================================================
    private fun renderUsageTab() {
        val snap = uiState.snapshot
        val u = snap.usage
        val adv = uiState.advisorOutput
        renderHeaderWithStatusIfNeeded(
            "حجم استهلاك البيانات",
            "إحصائيات الاستهلاك الفعلية من الراوتر • ${formatTimestamp(snap.fetchedAtMs)}"
        )

        // Forecast & Remaining Quota Card
        val forecastCard = makeCard(context)
        forecastCard.addView(TextView(context).apply {
            text = "ملخص اليوم وتوقعات الباقة"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            setTextColor(COLOR_PRIMARY)
            setPadding(0, 0, 0, dp(context, 6))
        })
        forecastCard.addView(
            makeMetricRow(
                context,
                "الاستهلاك اليومي الملاحظ",
                adv.dailyUsedBytes?.let { TelemetryFormatter.formatBytes(it) } ?: "غير متاح",
                amiri
            )
        )
        forecastCard.addView(
            makeMetricRow(
                context,
                "المتبقي من الباقة",
                adv.remainingQuotaBytes?.let { TelemetryFormatter.formatBytes(it) } ?: "غير محدد بالراوتر",
                amiri,
                COLOR_PRIMARY
            )
        )
        forecastCard.addView(
            makeMetricRow(
                context,
                "معدل الاستهلاك اليومي",
                adv.averageDailyBytes?.let { "${TelemetryFormatter.formatBytes(it)} / يوم" } ?: "بانتظار ساعة قراءات",
                amiri
            )
        )
        forecastCard.addView(makeMetricRow(context, "ثقة التوقع", adv.forecastConfidence.arabicLabel, amiri))
        forecastCard.addView(TextView(context).apply {
            text = adv.forecastMessage
            typeface = amiri ?: Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(COLOR_DARK)
            setPadding(0, dp(context, 4), 0, 0)
        })
        contentColumn.addView(
            forecastCard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        )

        fun addUsageSectionCard(title: String, rx: Long?, tx: Long?, total: Long, durationSec: Long, quotaBytes: Long = 0L) {
            val card = makeCard(context)
            val hasData = rx != null || tx != null
            val topRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(context, 6))
            }
            topRow.addView(TextView(context).apply {
                text = title
                typeface = amiri ?: Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                setTextColor(COLOR_PRIMARY)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            topRow.addView(
                makeBadge(
                    context,
                    if (hasData) TelemetryFormatter.formatBytes(total) else "غير متاح",
                    COLOR_DARK,
                    COLOR_PRIMARY_SOFT
                )
            )
            card.addView(topRow)

            card.addView(
                makeMetricRow(
                    context,
                    "بيانات التحميل (Download)",
                    rx?.let { TelemetryFormatter.formatBytes(it) } ?: "غير متاح",
                    amiri,
                    COLOR_PRIMARY
                )
            )
            card.addView(
                makeMetricRow(
                    context,
                    "بيانات الرفع (Upload)",
                    tx?.let { TelemetryFormatter.formatBytes(it) } ?: "غير متاح",
                    amiri,
                    COLOR_SUCCESS
                )
            )
            if (durationSec > 0L) {
                card.addView(makeMetricRow(context, "المدة الزمنية", TelemetryFormatter.formatDuration(durationSec), amiri))
            }

            if (hasData && total > 0L && rx != null) {
                val dlRatio = rx.toFloat() / total.toFloat()
                card.addView(TextView(context).apply {
                    text = "نسبة التحميل مقابل الرفع"
                    typeface = amiri ?: Typeface.DEFAULT
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(COLOR_MUTED)
                    setPadding(0, dp(context, 6), 0, dp(context, 4))
                })
                card.addView(
                    makeProportionalBar(context, dlRatio, COLOR_PRIMARY, COLOR_SUCCESS_SOFT),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 8))
                )
            }

            if (quotaBytes > 0L && hasData) {
                val quotaFraction = (total.toFloat() / quotaBytes.toFloat()).coerceIn(0f, 1f)
                val pct = (quotaFraction * 100f).toInt()
                card.addView(TextView(context).apply {
                    text = "الاستهلاك من الباقة (${TelemetryFormatter.formatBytes(quotaBytes)}): $pct%"
                    typeface = amiri ?: Typeface.DEFAULT_BOLD
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTextColor(if (pct >= uiState.monthlyAlertPercent) COLOR_WARN else COLOR_DARK)
                    setPadding(0, dp(context, 8), 0, dp(context, 4))
                })
                card.addView(
                    makeProportionalBar(context, quotaFraction, if (pct >= uiState.monthlyAlertPercent) COLOR_WARN else COLOR_PRIMARY),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 8))
                )
            }

            contentColumn.addView(
                card,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(context, 12)
                }
            )
        }

        addUsageSectionCard(
            title = "استهلاك الجلسة الحالية",
            rx = u.sessionRxBytes,
            tx = u.sessionTxBytes,
            total = u.sessionTotalBytes,
            durationSec = u.sessionDurationSec
        )
        addUsageSectionCard(
            title = "الاستهلاك الشهري",
            rx = u.monthlyRxBytes,
            tx = u.monthlyTxBytes,
            total = u.monthlyTotalBytes,
            durationSec = 0L,
            quotaBytes = u.monthlyLimitBytes
        )
        addUsageSectionCard(
            title = "الاستهلاك الإجمالي التراكمي",
            rx = u.totalRxBytes,
            tx = u.totalTxBytes,
            total = u.allTimeTotalBytes,
            durationSec = u.totalDurationSec
        )

        // Customizable Alert Thresholds Card
        val threshCard = makeCard(context)
        threshCard.addView(TextView(context).apply {
            text = "تخصيص تنبيهات الاستهلاك"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(COLOR_PRIMARY)
            setPadding(0, 0, 0, dp(context, 6))
        })

        val pctRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(context, 4), 0, dp(context, 8))
        }
        pctRow.addView(TextView(context).apply {
            text = "تنبيه الباقة الشهرية عند: ${uiState.monthlyAlertPercent}%"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(COLOR_DARK)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        pctRow.addView(
            makeActionButton(context, "-5%", amiri, primary = false) {
                onUpdateMonthlyAlertPercent((uiState.monthlyAlertPercent - 5).coerceIn(50, 99))
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 48)).apply { marginEnd = dp(context, 6) }
        )
        pctRow.addView(
            makeActionButton(context, "+5%", amiri, primary = false) {
                onUpdateMonthlyAlertPercent((uiState.monthlyAlertPercent + 5).coerceIn(50, 99))
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 48))
        )
        threshCard.addView(pctRow)

        threshCard.addView(TextView(context).apply {
            text = "حد التنبيه اليومي (${TelemetryFormatter.formatBytes(uiState.dailyAlertMb * 1024L * 1024L)}):"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(COLOR_MUTED)
            setPadding(0, 0, 0, dp(context, 6))
        })
        val dailyRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val dailyPresets = listOf(1024L to "1 GB", 2048L to "2 GB", 3072L to "3 GB", 5120L to "5 GB", 10240L to "10 GB")
        dailyPresets.forEachIndexed { idx, (mb, label) ->
            dailyRow.addView(
                makeActionButton(context, label, amiri, primary = uiState.dailyAlertMb == mb) {
                    onUpdateDailyAlertMb(mb)
                },
                LinearLayout.LayoutParams(0, dp(context, 48), 1f).apply {
                    if (idx < dailyPresets.lastIndex) marginEnd = dp(context, 4)
                }
            )
        }
        threshCard.addView(dailyRow)
        contentColumn.addView(threshCard)
    }

    // =========================================================================
    // Tab: Per-Device Consumption & Connection Speed
    // =========================================================================
    private fun renderPerDeviceTrafficTab() {
        val snap = uiState.snapshot
        val devices = snap.devices
        renderHeaderWithStatusIfNeeded(
            "سحبية وسرعة كل جهاز",
            "تفصيل الاستهلاك والسرعة لكل جهاز متصل • ${formatTimestamp(snap.fetchedAtMs)}"
        )

        val sortRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val sorts = listOf(
            PerDeviceSort.CONSUMPTION to "الأكثر سحباً",
            PerDeviceSort.SPEED to "الأعلى سرعة",
            PerDeviceSort.NAME to "الاسم"
        )
        sorts.forEachIndexed { idx, (s, label) ->
            sortRow.addView(
                makeActionButton(context, label, amiri, primary = perDeviceSort == s) {
                    perDeviceSort = s
                    render()
                },
                LinearLayout.LayoutParams(0, dp(context, 48), 1f).apply {
                    if (idx < sorts.lastIndex) marginEnd = dp(context, 6)
                }
            )
        }
        contentColumn.addView(
            sortRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        )

        if (devices.isEmpty()) {
            val emptyCard = makeCard(context)
            emptyCard.addView(TextView(context).apply {
                text = "لا توجد أجهزة ظاهرة حالياً. سجّل الدخول في «لوحة الراوتر» ليتم جلب استهلاك وسرعة كل جهاز."
                typeface = amiri ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setTextColor(COLOR_MUTED)
                gravity = Gravity.CENTER
            })
            contentColumn.addView(emptyCard)
            return
        }

        val hasAnyPerDeviceBytes = devices.any { it.totalBytes != null }
        val hasAnyPerDeviceSpeed = devices.any { it.totalBps != null || it.linkRateMbps != null }
        val totalCombinedDeviceBytes = devices.sumOf { it.totalBytes ?: 0L }.coerceAtLeast(1L)

        if (snap.sourceAvailable && !hasAnyPerDeviceBytes) {
            val noteCard = makeCard(context).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(ctx = context, value = 12).toFloat()
                    setColor(COLOR_WARN_SOFT)
                    setStroke(dp(context, 1), COLOR_DIVIDER)
                }
            }
            noteCard.addView(TextView(context).apply {
                text = "ملاحظة: يتم عرض بيانات الأجهزة الفعلية كما يرسلها الراوتر. إذا لم يزوّد هذا الإصدار عدادات استهلاك منفصلة لكل جهاز، سيظهر «غير متاح من الراوتر» بدلاً من أي قيم تقديرية."
                typeface = amiri ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(COLOR_DARK)
            })
            contentColumn.addView(
                noteCard,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(context, 10)
                }
            )
        }

        val sorted = when (perDeviceSort) {
            PerDeviceSort.CONSUMPTION -> devices.sortedByDescending { it.totalBytes ?: -1L }
            PerDeviceSort.SPEED -> devices.sortedByDescending { (it.totalBps ?: -1L) + (it.linkRateMbps?.toLong() ?: 0L) }
            PerDeviceSort.NAME -> devices.sortedBy { it.name.lowercase() }
        }

        for (dev in sorted) {
            val card = makeCard(context)
            val headRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(context, 4))
            }
            val nameCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
            nameCol.addView(TextView(context).apply {
                text = dev.name
                typeface = amiri ?: Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
                setTextColor(COLOR_DARK)
            })
            val subIdentity = listOfNotNull(
                dev.ipAddress.takeIf { it.isNotBlank() },
                dev.macAddress.takeIf { it.isNotBlank() }
            ).joinToString(" • ")
            if (subIdentity.isNotBlank()) {
                nameCol.addView(TextView(context).apply {
                    text = subIdentity
                    typeface = Typeface.DEFAULT
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setTextColor(COLOR_MUTED)
                })
            }
            headRow.addView(nameCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            headRow.addView(
                makeBadge(
                    context,
                    dev.connectionType,
                    if (dev.isWireless) COLOR_PRIMARY else COLOR_SUCCESS,
                    if (dev.isWireless) COLOR_PRIMARY_SOFT else COLOR_SUCCESS_SOFT
                )
            )
            card.addView(headRow)

            card.addView(
                View(context).apply { setBackgroundColor(COLOR_DIVIDER) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 1)).apply {
                    topMargin = dp(context, 4)
                    bottomMargin = dp(context, 6)
                }
            )

            val devTotalBytes = dev.totalBytes
            val devRxText = dev.rxBytes?.let { TelemetryFormatter.formatBytes(it) } ?: "غير متاح من الراوتر"
            val devTxText = dev.txBytes?.let { TelemetryFormatter.formatBytes(it) } ?: "غير متاح من الراوتر"
            val devTotalText = devTotalBytes?.let { TelemetryFormatter.formatBytes(it) } ?: "غير متاح من الراوتر"

            card.addView(makeMetricRow(context, "إجمالي سحبية الجهاز", devTotalText, amiri, COLOR_PRIMARY))
            card.addView(makeMetricRow(context, "سحب التحميل", devRxText, amiri))
            card.addView(makeMetricRow(context, "سحب الرفع", devTxText, amiri))

            if (devTotalBytes != null && hasAnyPerDeviceBytes) {
                val share = devTotalBytes.toFloat() / totalCombinedDeviceBytes.toFloat()
                val pct = (share * 100f).toInt()
                card.addView(TextView(context).apply {
                    text = "نسبة الاستهلاك من الأجهزة المتصلة: $pct%"
                    typeface = amiri ?: Typeface.DEFAULT
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setTextColor(COLOR_MUTED)
                    setPadding(0, dp(context, 4), 0, dp(context, 4))
                })
                card.addView(
                    makeProportionalBar(context, share, COLOR_PRIMARY),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 7)).apply {
                        bottomMargin = dp(context, 6)
                    }
                )
            }

            val dlBpsText = dev.downloadBps?.let { TelemetryFormatter.formatSpeedBitsPerSec(it) }
                ?: if (dev.rxBytes != null) "بانتظار القراءة التالية..." else "غير متاح من الراوتر"
            val ulBpsText = dev.uploadBps?.let { TelemetryFormatter.formatSpeedBitsPerSec(it) }
                ?: if (dev.txBytes != null) "بانتظار القراءة التالية..." else "غير متاح من الراوتر"

            card.addView(makeMetricRow(context, "سرعة التحميل الحالية", dlBpsText, amiri, COLOR_SUCCESS))
            card.addView(makeMetricRow(context, "سرعة الرفع الحالية", ulBpsText, amiri))
            if (dev.linkRateMbps != null || hasAnyPerDeviceSpeed) {
                card.addView(
                    makeMetricRow(
                        context,
                        "سرعة ربط الواي فاي (Link)",
                        dev.linkRateMbps?.let { "$it Mbps" } ?: "—",
                        amiri
                    )
                )
            }

            contentColumn.addView(
                card,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(context, 10)
                }
            )
        }
    }

    private fun formatIntervalLabel(ms: Long): String {
        return when (ms) {
            1000L -> "ثانية"
            2500L -> "2.5 ثانية"
            5000L -> "5 ثوانٍ"
            10_000L -> "10 ثوانٍ"
            else -> "${ms / 1000.0} ث"
        }
    }
}
