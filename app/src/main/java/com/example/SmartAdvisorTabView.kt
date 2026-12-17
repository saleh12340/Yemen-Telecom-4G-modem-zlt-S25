package com.example

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.example.RouterTabUiHelpers.COLOR_BORDER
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
import com.example.RouterTabUiHelpers.COLOR_WHITE
import com.example.RouterTabUiHelpers.dp
import com.example.RouterTabUiHelpers.formatTimestamp
import com.example.RouterTabUiHelpers.makeActionButton
import com.example.RouterTabUiHelpers.makeBadge
import com.example.RouterTabUiHelpers.makeCard
import com.example.RouterTabUiHelpers.makeMetricRow

internal object SmartAdvisorTabView {

    private val COLOR_DANGER = Color.parseColor("#B91C1C")
    private val COLOR_DANGER_SOFT = Color.parseColor("#FEF2F2")

    fun render(
        context: Context,
        container: LinearLayout,
        amiri: Typeface?,
        snapshot: RouterTelemetrySnapshot,
        advisorOutput: AdvisorOutput,
        serviceState: MonitorServiceState,
        notificationEnabled: Boolean,
        notificationPermissionGranted: Boolean,
        showHistoryExpanded: Boolean,
        onToggleHistory: () -> Unit,
        onReanalyzeNow: () -> Unit,
        onDismissRecommendation: (String) -> Unit,
        onRestoreDismissed: () -> Unit,
        onNavigateToTargetTab: (AdvisorTargetTab) -> Unit,
        onToggleNotificationService: () -> Unit,
        onTogglePauseService: () -> Unit,
        onOpenRouterLogin: () -> Unit
    ) {
        // 1. Summary & Manual Actions Header
        val summaryCard = makeCard(context)
        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(TextView(context).apply {
            text = "ملخص التحليل الذكي المحلي"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            setTextColor(COLOR_PRIMARY)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val activeCount = advisorOutput.activeRecommendations.size
        topRow.addView(
            makeBadge(
                context,
                if (activeCount == 0) "لا توجد تنبيهات" else "$activeCount توصية نشطة",
                if (activeCount == 0) COLOR_SUCCESS else COLOR_WARN,
                if (activeCount == 0) COLOR_SUCCESS_SOFT else COLOR_WARN_SOFT
            )
        )
        summaryCard.addView(topRow)

        summaryCard.addView(TextView(context).apply {
            text = "يعمل محرك الاقتراحات محلياً بالكامل دون إرسال أي بيانات أو كلمات مرور إلى خوادم خارجية."
            typeface = amiri ?: Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(COLOR_MUTED)
            setPadding(0, dp(context, 4), 0, dp(context, 10))
        })

        val actionRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        actionRow.addView(
            makeActionButton(context, "تحديث التحليل", amiri, primary = true, onClick = onReanalyzeNow).apply {
                contentDescription = "تحديث التحليل الذكي الآن"
            },
            LinearLayout.LayoutParams(0, dp(context, 48), 1f).apply { marginEnd = dp(context, 8) }
        )
        val dismissedCount = advisorOutput.updatedState.dismissedKeys.size
        val restoreLabel = if (dismissedCount > 0) "إعادة المتجاهلة ($dismissedCount)" else "إعادة المتجاهلة"
        actionRow.addView(
            makeActionButton(context, restoreLabel, amiri, primary = false, onClick = onRestoreDismissed).apply {
                isEnabled = dismissedCount > 0
                alpha = if (dismissedCount > 0) 1f else 0.5f
                contentDescription = "إعادة إظهار التوصيات المتجاهلة"
            },
            LinearLayout.LayoutParams(0, dp(context, 48), 1f)
        )
        summaryCard.addView(actionRow)
        container.addView(
            summaryCard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        )

        // 2. Background Notification Service Quick Status Card
        val serviceCard = makeCard(context)
        val svcRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(context, 6))
        }
        svcRow.addView(TextView(context).apply {
            text = "إشعار السرعة في الخلفية"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(COLOR_DARK)
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val svcColor = when (serviceState) {
            MonitorServiceState.RUNNING -> COLOR_SUCCESS
            MonitorServiceState.PAUSED -> COLOR_WARN
            MonitorServiceState.STOPPED -> COLOR_MUTED
        }
        val svcBg = when (serviceState) {
            MonitorServiceState.RUNNING -> COLOR_SUCCESS_SOFT
            MonitorServiceState.PAUSED -> COLOR_WARN_SOFT
            MonitorServiceState.STOPPED -> COLOR_CHIP
        }
        svcRow.addView(makeBadge(context, serviceState.arabicLabel, svcColor, svcBg))
        serviceCard.addView(svcRow)

        if (!notificationPermissionGranted) {
            serviceCard.addView(TextView(context).apply {
                text = "تنبيه: صلاحية الإشعارات غير ممنوحة. فعّل الإشعار للسماح بظهور سرعة الإنترنت في شريط النظام."
                typeface = amiri ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(COLOR_WARN)
                setPadding(0, 0, 0, dp(context, 8))
            })
        }

        val svcBtnRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val toggleNotifLabel = if (notificationEnabled && serviceState != MonitorServiceState.STOPPED) {
            "إيقاف إشعار السرعة"
        } else {
            "تشغيل إشعار السرعة"
        }
        svcBtnRow.addView(
            makeActionButton(
                context,
                toggleNotifLabel,
                amiri,
                primary = serviceState == MonitorServiceState.STOPPED,
                onClick = onToggleNotificationService
            ).apply {
                contentDescription = toggleNotifLabel
            },
            LinearLayout.LayoutParams(0, dp(context, 48), 1f).apply { marginEnd = dp(context, 8) }
        )
        if (serviceState != MonitorServiceState.STOPPED) {
            val pauseLabel = if (serviceState == MonitorServiceState.PAUSED) "استئناف القياس" else "إيقاف مؤقت"
            svcBtnRow.addView(
                makeActionButton(context, pauseLabel, amiri, primary = false, onClick = onTogglePauseService).apply {
                    contentDescription = pauseLabel
                },
                LinearLayout.LayoutParams(0, dp(context, 48), 1f)
            )
        } else {
            svcBtnRow.addView(
                makeActionButton(context, "إعدادات السرعة", amiri, primary = false) {
                    onNavigateToTargetTab(AdvisorTargetTab.SPEED)
                }.apply {
                    contentDescription = "الانتقال إلى شاشة سرعة الاتصال"
                },
                LinearLayout.LayoutParams(0, dp(context, 48), 1f)
            )
        }
        serviceCard.addView(svcBtnRow)
        container.addView(
            serviceCard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(context, 12)
            }
        )

        // 3. Active Smart Recommendations
        val activeRecs = advisorOutput.activeRecommendations
        if (activeRecs.isEmpty()) {
            val emptyCard = makeCard(context)
            emptyCard.addView(TextView(context).apply {
                text = if (!snapshot.sourceAvailable) {
                    "بانتظار قراءة بيانات الراوتر لتحليل جودة الإشارة والأجهزة والاستهلاك."
                } else {
                    "الوضع مستقر حالياً ولا توجد مشكلات مكتشفة تستدعي إجراءً فورياً."
                }
                typeface = amiri ?: Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setTextColor(if (snapshot.sourceAvailable) COLOR_SUCCESS else COLOR_DARK)
                gravity = Gravity.CENTER
                setPadding(0, dp(context, 6), 0, dp(context, 6))
            })
            if (!snapshot.sourceAvailable) {
                emptyCard.addView(
                    makeActionButton(context, "الانتقال لتسجيل الدخول في لوحة الراوتر", amiri, primary = true, onClick = onOpenRouterLogin),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 48)).apply {
                        topMargin = dp(context, 8)
                    }
                )
            }
            container.addView(
                emptyCard,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(context, 12)
                }
            )
        } else {
            for (rec in activeRecs) {
                container.addView(
                    buildRecommendationCard(
                        context = context,
                        amiri = amiri,
                        rec = rec,
                        isHistoryItem = false,
                        onNavigateToTargetTab = onNavigateToTargetTab,
                        onDismiss = { onDismissRecommendation(rec.dedupKey) }
                    ),
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = dp(context, 10)
                    }
                )
            }
        }

        // 4. Quota Forecast Card (when telemetry is available)
        if (snapshot.sourceAvailable && (advisorOutput.dailyUsedBytes != null || advisorOutput.remainingQuotaBytes != null)) {
            val forecastCard = makeCard(context)
            forecastCard.addView(TextView(context).apply {
                text = "تحليل وتوقعات الباقة"
                typeface = amiri ?: Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
                setTextColor(COLOR_PRIMARY)
                setPadding(0, 0, 0, dp(context, 6))
            })
            advisorOutput.dailyUsedBytes?.let {
                forecastCard.addView(makeMetricRow(context, "الاستهلاك اليومي الملاحظ", TelemetryFormatter.formatBytes(it), amiri))
            }
            advisorOutput.remainingQuotaBytes?.let {
                forecastCard.addView(makeMetricRow(context, "المتبقي من الباقة", TelemetryFormatter.formatBytes(it), amiri, COLOR_PRIMARY))
            }
            advisorOutput.averageDailyBytes?.let {
                forecastCard.addView(makeMetricRow(context, "معدل الصرف اليومي", "${TelemetryFormatter.formatBytes(it)} / يوم", amiri))
            }
            forecastCard.addView(
                makeMetricRow(
                    context,
                    "درجة الثقة بالتوقع",
                    advisorOutput.forecastConfidence.arabicLabel,
                    amiri
                )
            )
            forecastCard.addView(TextView(context).apply {
                text = advisorOutput.forecastMessage
                typeface = amiri ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(COLOR_DARK)
                setPadding(0, dp(context, 4), 0, 0)
            })
            container.addView(
                forecastCard,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(context, 12)
                }
            )
        }

        // 5. History Log Toggle & Entries
        val historyList = advisorOutput.historyRecommendations
        val historyBtnLabel = if (showHistoryExpanded) {
            "إخفاء سجل الاقتراحات السابقة (${historyList.size})"
        } else {
            "عرض سجل الاقتراحات السابقة (${historyList.size})"
        }
        container.addView(
            makeActionButton(context, historyBtnLabel, amiri, primary = false, onClick = onToggleHistory).apply {
                contentDescription = historyBtnLabel
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(context, 48)).apply {
                bottomMargin = dp(context, 10)
            }
        )

        if (showHistoryExpanded) {
            if (historyList.isEmpty()) {
                val noHist = makeCard(context)
                noHist.addView(TextView(context).apply {
                    text = "سجل الاقتراحات السابقة فارغ حالياً."
                    typeface = amiri ?: Typeface.DEFAULT
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setTextColor(COLOR_MUTED)
                    gravity = Gravity.CENTER
                })
                container.addView(noHist)
            } else {
                for (histRec in historyList.take(20)) {
                    container.addView(
                        buildRecommendationCard(
                            context = context,
                            amiri = amiri,
                            rec = histRec,
                            isHistoryItem = true,
                            onNavigateToTargetTab = onNavigateToTargetTab,
                            onDismiss = {}
                        ),
                        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            bottomMargin = dp(context, 8)
                        }
                    )
                }
            }
        }
    }

    private fun buildRecommendationCard(
        context: Context,
        amiri: Typeface?,
        rec: SmartRecommendation,
        isHistoryItem: Boolean,
        onNavigateToTargetTab: (AdvisorTargetTab) -> Unit,
        onDismiss: () -> Unit
    ): LinearLayout {
        val (sevText, sevBg) = when (rec.severity) {
            SeverityLevel.HIGH -> COLOR_DANGER to COLOR_DANGER_SOFT
            SeverityLevel.MEDIUM -> COLOR_WARN to COLOR_WARN_SOFT
            SeverityLevel.LOW -> COLOR_SUCCESS to COLOR_SUCCESS_SOFT
        }

        val card = makeCard(context).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(context, 14).toFloat()
                setColor(if (isHistoryItem) COLOR_CHIP else COLOR_WHITE)
                setStroke(dp(context, 1), if (rec.severity == SeverityLevel.HIGH && !isHistoryItem) COLOR_DANGER else COLOR_DIVIDER)
            }
        }

        // Top badges row: category + severity + confidence
        val badgesRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(context, 6))
        }
        badgesRow.addView(makeBadge(context, rec.category.arabicLabel, COLOR_PRIMARY, COLOR_PRIMARY_SOFT))
        badgesRow.addView(
            makeBadge(context, "الأهمية: ${rec.severity.arabicLabel}", sevText, sevBg),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(context, 6)
            }
        )
        badgesRow.addView(
            makeBadge(context, "الثقة: ${rec.confidence.arabicLabel}", COLOR_DARK, COLOR_CHIP),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(context, 6)
            }
        )
        card.addView(badgesRow)

        card.addView(TextView(context).apply {
            text = rec.title
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            setTextColor(COLOR_DARK)
            setPadding(0, 0, 0, dp(context, 4))
        })

        card.addView(TextView(context).apply {
            text = "المشكلة: ${rec.problemDescription}"
            typeface = amiri ?: Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(COLOR_DARK)
            setPadding(0, 0, 0, dp(context, 3))
        })

        card.addView(TextView(context).apply {
            text = "السبب الفني: ${rec.technicalReason}"
            typeface = amiri ?: Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(COLOR_MUTED)
            setPadding(0, 0, 0, dp(context, 4))
        })

        // Evidence box
        card.addView(TextView(context).apply {
            text = "القراءات الداعمة: ${rec.evidenceReadings}"
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTextColor(COLOR_PRIMARY)
            setPadding(dp(context, 10), dp(context, 6), dp(context, 10), dp(context, 6))
            background = GradientDrawable().apply {
                cornerRadius = dp(context, 8).toFloat()
                setColor(COLOR_PRIMARY_SOFT)
            }
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(context, 6)
        })

        card.addView(TextView(context).apply {
            text = "الإجراء المقترح: ${rec.suggestedAction}"
            typeface = amiri ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(COLOR_SUCCESS)
            setPadding(0, 0, 0, dp(context, 8))
        })

        if (isHistoryItem) {
            card.addView(TextView(context).apply {
                val dismissedTag = if (rec.dismissed) " • متجاهلة" else ""
                text = "الوقت: ${formatTimestamp(rec.createdAtMs)}$dismissedTag"
                typeface = Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(COLOR_MUTED)
            })
        } else {
            val btnRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            btnRow.addView(
                makeActionButton(
                    context,
                    "فتح: ${rec.targetTab.arabicButtonLabel}",
                    amiri,
                    primary = true
                ) { onNavigateToTargetTab(rec.targetTab) }.apply {
                    contentDescription = "الانتقال إلى ${rec.targetTab.arabicButtonLabel}"
                },
                LinearLayout.LayoutParams(0, dp(context, 48), 1f).apply { marginEnd = dp(context, 8) }
            )
            btnRow.addView(
                makeActionButton(context, "تجاهل", amiri, primary = false, onClick = onDismiss).apply {
                    contentDescription = "تجاهل توصية ${rec.title}"
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(context, 48))
            )
            card.addView(btnRow)
        }

        return card
    }
}
