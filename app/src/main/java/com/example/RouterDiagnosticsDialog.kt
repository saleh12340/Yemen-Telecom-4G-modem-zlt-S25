package com.example

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.util.concurrent.Executors

object RouterDiagnosticsDialog {

    private val COLOR_WHITE = Color.parseColor("#FFFFFF")
    private val COLOR_CARD_BG = Color.parseColor("#F8FAFC")
    private val COLOR_CHIP_BG = Color.parseColor("#F1F5F9")
    private val COLOR_PRIMARY = Color.parseColor("#0052CC")
    private val COLOR_PRIMARY_SOFT = Color.parseColor("#E8F0FE")
    private val COLOR_DARK = Color.parseColor("#0F172A")
    private val COLOR_MUTED = Color.parseColor("#475569")
    private val COLOR_BORDER = Color.parseColor("#CBD5E1")
    private val COLOR_DIVIDER = Color.parseColor("#D8E2EF")
    private val COLOR_SUCCESS = Color.parseColor("#047857")
    private val COLOR_DANGER = Color.parseColor("#B91C1C")

    fun show(
        context: Context,
        amiriTypeface: Typeface?,
        connectivityManager: ConnectivityManager,
        wifiNetwork: Network?,
        activeGatewayIp: String,
        activeUrl: String,
        translatedCount: Int,
        preferences: RouterPreferences,
        onApplySettings: (gatewayIp: String, scheme: String) -> Unit,
        onClearSession: () -> Unit
    ) {
        val dialog = Dialog(context)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val dp = { v: Int ->
            TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                v.toFloat(),
                context.resources.displayMetrics
            ).toInt()
        }

        val snapshot = RouterNetworkHelper.collectDiagnostics(connectivityManager, wifiNetwork)
        val probeExecutor = Executors.newSingleThreadExecutor()
        var selectedScheme = preferences.preferredScheme

        val outerContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                setColor(COLOR_WHITE)
                setStroke(dp(1), COLOR_DIVIDER)
            }
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        // Header row
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val iconView = ImageView(context).apply {
            setImageResource(R.drawable.zlt_router_icon)
            contentDescription = context.getString(R.string.app_name)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        val titleCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, dp(10), 0)
        }
        titleCol.addView(TextView(context).apply {
            text = context.getString(R.string.diag_title)
            typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTextColor(COLOR_DARK)
        })
        titleCol.addView(TextView(context).apply {
            text = "ZLT S25 • فحص الشبكة وإعدادات الاتصال"
            typeface = amiriTypeface ?: Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(COLOR_MUTED)
        })
        val closeBtn = Button(context).apply {
            text = "إغلاق"
            isAllCaps = false
            typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(COLOR_DARK)
            minWidth = dp(48)
            minHeight = dp(48)
            setPadding(dp(12), dp(6), dp(12), dp(6))
            stateListAnimator = null
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(COLOR_CHIP_BG)
                setStroke(dp(1), COLOR_BORDER)
            }
            setOnClickListener { dialog.dismiss() }
        }
        headerRow.addView(iconView, LinearLayout.LayoutParams(dp(40), dp(40)))
        headerRow.addView(titleCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        headerRow.addView(closeBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))
        outerContainer.addView(headerRow)

        val scrollContent = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, dp(4))
        }

        // Section 1: Real-time Network Diagnostics
        val diagCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(COLOR_CARD_BG)
                setStroke(dp(1), COLOR_DIVIDER)
            }
        }
        diagCard.addView(TextView(context).apply {
            text = context.getString(R.string.diag_section_network)
            typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(COLOR_PRIMARY)
            setPadding(0, 0, 0, dp(8))
        })

        fun addInfoRow(label: String, value: String, valueColor: Int = COLOR_DARK) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, dp(4))
            }
            row.addView(TextView(context).apply {
                text = label
                typeface = amiriTypeface ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTextColor(COLOR_MUTED)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            row.addView(TextView(context).apply {
                text = value
                typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                setTextColor(valueColor)
                gravity = Gravity.END
            })
            diagCard.addView(row)
        }

        addInfoRow(
            "توفر شبكة Wi-Fi واتصالها",
            if (snapshot.wifiAvailable && snapshot.wifiConnected) "متاحة ومتصلة" else "غير متصلة",
            if (snapshot.wifiConnected) COLOR_SUCCESS else COLOR_DANGER
        )
        addInfoRow(
            "بيانات الهاتف (تعمل بالتوازي)",
            if (snapshot.mobileDataAvailable) "متاحة ونشطة" else "غير مفعّلة",
            COLOR_DARK
        )
        addInfoRow(
            "الشبكة الافتراضية للنظام",
            snapshot.defaultActiveNetworkLabel,
            COLOR_PRIMARY
        )
        addInfoRow(
            "اختيار شبكة Wi-Fi للراوتر",
            if (snapshot.routerRequestBoundToWifi) "تم تحديد شبكة Wi-Fi" else "غير محددة",
            if (snapshot.routerRequestBoundToWifi) COLOR_SUCCESS else COLOR_DANGER
        )
        addInfoRow(
            "ربط طلبات الراوتر عبر Wi-Fi",
            if (snapshot.routerRequestBoundToWifi) "مربوطة لكل طلب (مع بقاء الإنترنت العام على النظام)" else "غير مربوطة",
            if (snapshot.routerRequestBoundToWifi) COLOR_SUCCESS else COLOR_MUTED
        )
        addInfoRow(
            "عنوان الجهاز المحلي",
            snapshot.localWifiIp.ifBlank { "غير متوفر" }
        )
        addInfoRow(
            "بوابة الراوتر المكتشفة",
            snapshot.detectedGatewayIp
        )
        addInfoRow(
            "الرابط النشط الآن",
            activeUrl,
            COLOR_PRIMARY
        )
        addInfoRow(
            "العناصر المترجمة في الصفحة",
            "$translatedCount عنصر"
        )

        val probeStatusText = TextView(context).apply {
            text = "اضغط على فحص الوصول للتأكد الفعلي من استجابة الراوتر."
            typeface = amiriTypeface ?: Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(COLOR_MUTED)
            setPadding(0, dp(8), 0, dp(8))
        }
        diagCard.addView(probeStatusText)

        val probeBtn = Button(context).apply {
            text = context.getString(R.string.diag_probe_btn)
            isAllCaps = false
            typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(COLOR_PRIMARY)
            minHeight = dp(48)
            stateListAnimator = null
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(COLOR_PRIMARY_SOFT)
                setStroke(dp(1), COLOR_PRIMARY)
            }
            setOnClickListener {
                isEnabled = false
                probeStatusText.setTextColor(COLOR_MUTED)
                probeStatusText.text = "جاري فحص الاتصال المباشر عبر Wi-Fi..."
                val currentWifi = RouterNetworkHelper.findActiveWifiNetwork(connectivityManager, wifiNetwork)
                probeExecutor.execute {
                    val result = RouterNetworkHelper.probeRouterReachability(
                        currentWifi,
                        activeGatewayIp,
                        selectedScheme
                    )
                    probeStatusText.post {
                        isEnabled = true
                        if (result.reachable) {
                            probeStatusText.setTextColor(COLOR_SUCCESS)
                            probeStatusText.text =
                                "الراوتر يستجيب بنجاح (${result.url}) • HTTP ${result.statusCode} • ${result.latencyMs} ms"
                        } else {
                            probeStatusText.setTextColor(COLOR_DANGER)
                            probeStatusText.text =
                                "تعذر الوصول إلى ${result.url}: ${result.errorMessage}"
                        }
                    }
                }
            }
        }
        diagCard.addView(
            probeBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        )
        scrollContent.addView(diagCard)

        // Section 2: Gateway & Protocol Settings
        val settingsCard = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(COLOR_CARD_BG)
                setStroke(dp(1), COLOR_DIVIDER)
            }
        }
        settingsCard.addView(TextView(context).apply {
            text = context.getString(R.string.diag_section_gateway)
            typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(COLOR_PRIMARY)
            setPadding(0, 0, 0, dp(8))
        })

        val gatewayInput = EditText(context).apply {
            hint = "اتركه فارغاً للاكتشاف التلقائي (${snapshot.detectedGatewayIp})"
            setText(preferences.customGatewayIp)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            setTextColor(COLOR_DARK)
            setHintTextColor(COLOR_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            minHeight = dp(48)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(COLOR_WHITE)
                setStroke(dp(1), COLOR_BORDER)
            }
        }
        settingsCard.addView(
            gatewayInput,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply {
                bottomMargin = dp(8)
            }
        )

        // Quick gateway presets
        val presetRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val presets = listOf("تلقائي" to "", "192.168.0.1" to "192.168.0.1", "192.168.1.1" to "192.168.1.1")
        presets.forEachIndexed { idx, (label, ipVal) ->
            val chip = Button(context).apply {
                text = label
                isAllCaps = false
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTextColor(COLOR_DARK)
                minWidth = dp(48)
                minHeight = dp(48)
                setPadding(dp(10), dp(4), dp(10), dp(4))
                stateListAnimator = null
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(COLOR_WHITE)
                    setStroke(dp(1), COLOR_BORDER)
                }
                setOnClickListener {
                    gatewayInput.setText(ipVal)
                }
            }
            presetRow.addView(
                chip,
                LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    if (idx < presets.lastIndex) marginEnd = dp(6)
                }
            )
        }
        settingsCard.addView(
            presetRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply {
                bottomMargin = dp(10)
            }
        )

        // Protocol selector
        settingsCard.addView(TextView(context).apply {
            text = "بروتوكول الاتصال"
            typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(COLOR_MUTED)
            setPadding(0, 0, 0, dp(6))
        })

        val schemeRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val schemeButtons = mutableListOf<Pair<String, Button>>()
        val schemes = listOf(
            RouterPreferences.SCHEME_AUTO to "تلقائي",
            RouterPreferences.SCHEME_HTTP to "HTTP",
            RouterPreferences.SCHEME_HTTPS to "HTTPS"
        )
        fun refreshSchemeChips() {
            for ((key, btn) in schemeButtons) {
                val active = key == selectedScheme
                btn.setTextColor(if (active) COLOR_WHITE else COLOR_DARK)
                btn.background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    setColor(if (active) COLOR_PRIMARY else COLOR_WHITE)
                    setStroke(dp(1), if (active) COLOR_PRIMARY else COLOR_BORDER)
                }
            }
        }
        schemes.forEachIndexed { idx, (key, title) ->
            val btn = Button(context).apply {
                text = title
                isAllCaps = false
                typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                minWidth = dp(48)
                minHeight = dp(48)
                stateListAnimator = null
                setOnClickListener {
                    selectedScheme = key
                    refreshSchemeChips()
                }
            }
            schemeButtons.add(key to btn)
            schemeRow.addView(
                btn,
                LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    if (idx < schemes.lastIndex) marginEnd = dp(6)
                }
            )
        }
        refreshSchemeChips()
        settingsCard.addView(
            schemeRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply {
                bottomMargin = dp(12)
            }
        )

        val gatewayErrText = TextView(context).apply {
            visibility = View.GONE
            typeface = amiriTypeface ?: Typeface.DEFAULT
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(COLOR_DANGER)
            setPadding(0, 0, 0, dp(8))
        }
        settingsCard.addView(gatewayErrText)

        val applyBtn = Button(context).apply {
            text = context.getString(R.string.diag_apply_btn)
            isAllCaps = false
            typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            setTextColor(COLOR_WHITE)
            minHeight = dp(48)
            stateListAnimator = null
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(COLOR_PRIMARY)
            }
            setOnClickListener {
                val entered = gatewayInput.text.toString().trim()
                if (entered.isNotEmpty() && !RouterNetworkHelper.isPrivateLanIp(entered)) {
                    gatewayErrText.text = "يرجى إدخال عنوان شبكة محلية صحيح مثل 192.168.0.1"
                    gatewayErrText.visibility = View.VISIBLE
                    return@setOnClickListener
                }
                gatewayErrText.visibility = View.GONE
                preferences.customGatewayIp = entered
                preferences.preferredScheme = selectedScheme
                dialog.dismiss()
                onApplySettings(entered, selectedScheme)
            }
        }
        settingsCard.addView(
            applyBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)).apply {
                bottomMargin = dp(8)
            }
        )

        val clearSessionBtn = Button(context).apply {
            text = context.getString(R.string.diag_clear_session_btn)
            isAllCaps = false
            typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            setTextColor(COLOR_DANGER)
            minHeight = dp(48)
            stateListAnimator = null
            background = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(COLOR_WHITE)
                setStroke(dp(1), COLOR_BORDER)
            }
            setOnClickListener {
                dialog.dismiss()
                onClearSession()
            }
        }
        settingsCard.addView(
            clearSessionBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48))
        )

        scrollContent.addView(
            settingsCard,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            }
        )

        val scrollView = ScrollView(context).apply {
            addView(scrollContent)
        }
        outerContainer.addView(
            scrollView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        dialog.setContentView(outerContainer)
        dialog.setOnDismissListener {
            probeExecutor.shutdownNow()
        }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val widthPx = context.resources.displayMetrics.widthPixels
            val maxDialogWidth = minOf((widthPx * 0.94f).toInt(), dp(560))
            setLayout(maxDialogWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog.show()
    }
}
