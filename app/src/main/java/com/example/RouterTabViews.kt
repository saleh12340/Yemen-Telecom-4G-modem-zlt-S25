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
import com.example.RouterTabUiHelpers.COLOR_BORDER
import com.example.RouterTabUiHelpers.COLOR_DARK
import com.example.RouterTabUiHelpers.COLOR_DIVIDER
import com.example.RouterTabUiHelpers.COLOR_MUTED
import com.example.RouterTabUiHelpers.COLOR_PRIMARY
import com.example.RouterTabUiHelpers.COLOR_PRIMARY_SOFT
import com.example.RouterTabUiHelpers.COLOR_SUCCESS
import com.example.RouterTabUiHelpers.COLOR_SUCCESS_SOFT
import com.example.RouterTabUiHelpers.COLOR_WARN
import com.example.RouterTabUiHelpers.COLOR_WARN_SOFT
import com.example.RouterTabUiHelpers.COLOR_WHITE
import com.example.RouterTabUiHelpers.dp
import com.example.RouterTabUiHelpers.formatTimestamp
import com.example.RouterTabUiHelpers.makeActionButton
import com.example.RouterTabUiHelpers.makeBadge
import com.example.RouterTabUiHelpers.makeBannerStateCard
import com.example.RouterTabUiHelpers.makeCard
import com.example.RouterTabUiHelpers.makeMetricRow
import com.example.RouterTabUiHelpers.makeProportionalBar

class RouterTelemetryTabPanel(
    private val context: Context,
    private val amiri: Typeface?,
    private val onRequestRefresh: () -> Unit,
    private val onToggleLivePolling: () -> Unit,
    private val onGoToRouterTab: () -> Unit
) {

    enum class TabKind {
        DEVICES,
        SPEED,
        USAGE,
        PER_DEVICE_TRAFFIC
    }

    private enum class DeviceFilter { ALL, WIFI, LAN }
    private enum class PerDeviceSort { CONSUMPTION, SPEED, NAME }

    private var deviceFilter = DeviceFilter.ALL
    private var perDeviceSort = PerDeviceSort.CONSUMPTION

    val rootScrollView: ScrollView
    private val contentColumn: LinearLayout
    private var currentKind = TabKind.DEVICES
    private var lastSnapshot = RouterTelemetrySnapshot()
    private var lastSpeedHistory: List<SpeedSample> = emptyList()
    private var isLivePollingActive = true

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

    fun showTab(
        kind: TabKind,
        snapshot: RouterTelemetrySnapshot,
        speedHistory: List<SpeedSample>,
        livePolling: Boolean
    ) {
        currentKind = kind
        lastSnapshot = snapshot
        lastSpeedHistory = speedHistory
        isLivePollingActive = livePolling
        rootScrollView.visibility = View.VISIBLE
        render()
    }

    fun updateData(
        snapshot: RouterTelemetrySnapshot,
        speedHistory: List<SpeedSample>,
        livePolling: Boolean
    ) {
        lastSnapshot = snapshot
        lastSpeedHistory = speedHistory
        isLivePollingActive = livePolling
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
            TabKind.DEVICES -> renderDevicesTab()
            TabKind.SPEED -> renderSpeedTab()
            TabKind.USAGE -> renderUsageTab()
            TabKind.PER_DEVICE_TRAFFIC -> renderPerDeviceTrafficTab()
        }
    }

    private fun renderHeaderWithStatusIfNeeded(title: String, subtitle: String) {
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
            makeActionButton(context, "تحديث", amiri, primary = false, onClick = onRequestRefresh),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 48))
        )
        contentColumn.addView(
            headerRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 10)
            }
        )

        if (!lastSnapshot.sourceAvailable) {
            val bannerTitle = if (lastSnapshot.requiresLogin) {
                "مطلوب تسجيل الدخول للراوتر"
            } else {
                "في انتظار بيانات الراوتر الحقيقية"
            }
            val bannerMsg = if (lastSnapshot.requiresLogin) {
                "يرجى تسجيل الدخول في تبويب «لوحة الراوتر» أولاً حتى يتمكن التطبيق من جلب البيانات المباشرة من الراوتر."
            } else {
                lastSnapshot.errorMessage.ifBlank {
                    "تأكد من الاتصال بشبكة Wi-Fi الخاصة براوتر ZLT S25 وتسجيل الدخول في «لوحة الراوتر»."
                }
            }
            contentColumn.addView(
                makeBannerStateCard(
                    ctx = context,
                    amiri = amiri,
                    title = bannerTitle,
                    message = bannerMsg,
                    isWarning = lastSnapshot.requiresLogin,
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
    // Tab 2: Connected Devices
    // =========================================================================
    private fun renderDevicesTab() {
        val devices = lastSnapshot.devices
        val wifiCount = devices.count { it.isWireless }
        val lanCount = devices.size - wifiCount

        renderHeaderWithStatusIfNeeded(
            "الأجهزة المتصلة بالراوتر",
            "آخر تحديث: ${formatTimestamp(lastSnapshot.fetchedAtMs)}"
        )

        // Summary KPI Strip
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

        // Filter row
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
                text = if (lastSnapshot.sourceAvailable) {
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
    // Tab 3: Live Connection Speed
    // =========================================================================
    private fun renderSpeedTab() {
        val sp = lastSnapshot.speed
        renderHeaderWithStatusIfNeeded(
            "سرعة الاتصال الحية",
            "التحديث التلقائي: ${if (isLivePollingActive) "نشط (كل 2.5 ثانية)" else "متوقف مؤقتاً"} • ${formatTimestamp(lastSnapshot.fetchedAtMs)}"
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
            text = if (lastSnapshot.sourceAvailable) {
                TelemetryFormatter.formatSpeedBytesPerSec(sp.downloadBytesPerSec)
            } else "—"
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(COLOR_PRIMARY)
            gravity = Gravity.CENTER
            setPadding(0, dp(context, 4), 0, dp(context, 2))
        })
        dlCard.addView(TextView(context).apply {
            text = if (lastSnapshot.sourceAvailable) {
                TelemetryFormatter.formatSpeedCompactKbOrMb(sp.downloadBytesPerSec)
            } else ""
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
            text = if (lastSnapshot.sourceAvailable) {
                TelemetryFormatter.formatSpeedBytesPerSec(sp.uploadBytesPerSec)
            } else "—"
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setTextColor(COLOR_SUCCESS)
            gravity = Gravity.CENTER
            setPadding(0, dp(context, 4), 0, dp(context, 2))
        })
        ulCard.addView(TextView(context).apply {
            text = if (lastSnapshot.sourceAvailable) {
                TelemetryFormatter.formatSpeedCompactKbOrMb(sp.uploadBytesPerSec)
            } else ""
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
            submitSamples(lastSpeedHistory)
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
        if (sp.sinr.isNotBlank()) netCard.addView(makeMetricRow(context, "SINR", sp.sinr, amiri))
        netCard.addView(makeMetricRow(context, "عنوان WAN IP", sp.wanIp.ifBlank { "—" }, amiri))
        netCard.addView(
            makeMetricRow(
                context,
                "مدة الجلسة الحالية",
                TelemetryFormatter.formatDuration(lastSnapshot.usage.sessionDurationSec),
                amiri
            )
        )
        contentColumn.addView(
            netCard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        )

        contentColumn.addView(
            makeActionButton(
                context,
                if (isLivePollingActive) "إيقاف التحديث الحي مؤقتاً" else "تشغيل التحديث الحي",
                amiri,
                primary = !isLivePollingActive,
                onClick = onToggleLivePolling
            ),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 48))
        )
    }

    // =========================================================================
    // Tab 4: Data Consumption / Usage
    // =========================================================================
    private fun renderUsageTab() {
        val u = lastSnapshot.usage
        renderHeaderWithStatusIfNeeded(
            "حجم استهلاك البيانات",
            "إحصائيات الاستهلاك الفعلية من الراوتر • ${formatTimestamp(lastSnapshot.fetchedAtMs)}"
        )

        fun addUsageSectionCard(title: String, rx: Long, tx: Long, total: Long, durationSec: Long, quotaBytes: Long = 0L) {
            val card = makeCard(context)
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

            topRow.addView(makeBadge(context, TelemetryFormatter.formatBytes(total), COLOR_DARK, COLOR_PRIMARY_SOFT))
            card.addView(topRow)

            card.addView(makeMetricRow(context, "بيانات التحميل (Download)", TelemetryFormatter.formatBytes(rx), amiri, COLOR_PRIMARY))
            card.addView(makeMetricRow(context, "بيانات الرفع (Upload)", TelemetryFormatter.formatBytes(tx), amiri, COLOR_SUCCESS))
            if (durationSec > 0L) {
                card.addView(makeMetricRow(context, "المدة الزمنية", TelemetryFormatter.formatDuration(durationSec), amiri))
            }

            if (total > 0L) {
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

            if (quotaBytes > 0L) {
                val quotaFraction = (total.toFloat() / quotaBytes.toFloat()).coerceIn(0f, 1f)
                val pct = (quotaFraction * 100f).toInt()
                card.addView(TextView(context).apply {
                    text = "الاستهلاك من الباقة (${TelemetryFormatter.formatBytes(quotaBytes)}): $pct%"
                    typeface = amiri ?: Typeface.DEFAULT_BOLD
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTextColor(if (pct >= 85) COLOR_WARN else COLOR_DARK)
                    setPadding(0, dp(context, 8), 0, dp(context, 4))
                })
                card.addView(
                    makeProportionalBar(context, quotaFraction, if (pct >= 85) COLOR_WARN else COLOR_PRIMARY),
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
    }

    // =========================================================================
    // Tab 5: Per-Device Consumption & Connection Speed
    // =========================================================================
    private fun renderPerDeviceTrafficTab() {
        val devices = lastSnapshot.devices
        renderHeaderWithStatusIfNeeded(
            "سحبية وسرعة كل جهاز",
            "تفصيل الاستهلاك والسرعة لكل جهاز متصل • ${formatTimestamp(lastSnapshot.fetchedAtMs)}"
        )

        // Sort controls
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

        if (lastSnapshot.sourceAvailable && !hasAnyPerDeviceBytes) {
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

            // Divider
            card.addView(
                View(context).apply { setBackgroundColor(COLOR_DIVIDER) },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 1)).apply {
                    topMargin = dp(context, 4)
                    bottomMargin = dp(context, 6)
                }
            )

            // Per-device Consumption ("سحبية الجهاز")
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

            // Per-device Connection Speed ("سرعة اتصال الجهاز")
            val dlBpsText = dev.downloadBps?.let { TelemetryFormatter.formatSpeedBytesPerSec(it) }
                ?: if (dev.rxBytes != null) "بانتظار القراءة التالية..." else "غير متاح من الراوتر"
            val ulBpsText = dev.uploadBps?.let { TelemetryFormatter.formatSpeedBytesPerSec(it) }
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
}
