package com.example

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.nio.charset.StandardCharsets
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {

    private enum class AppTab {
        ROUTER_PANEL,
        CONNECTED_DEVICES,
        CONNECTION_SPEED,
        DATA_USAGE,
        PER_DEVICE_TRAFFIC
    }

    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var preferences: RouterPreferences
    private lateinit var webView: WebView
    private lateinit var routerStage: FrameLayout
    private lateinit var telemetryPanel: RouterTelemetryTabPanel
    private lateinit var progressBar: ProgressBar
    private lateinit var backBtn: Button
    private lateinit var reloadBtn: Button
    private lateinit var networkBtn: Button
    private lateinit var browserBtn: Button
    private lateinit var translateBtn: Button
    private lateinit var statusPillView: TextView
    private lateinit var dualNetBadgeView: TextView
    private lateinit var loadingOverlay: LinearLayout
    private lateinit var loadingUrlView: TextView
    private lateinit var errorOverlay: ScrollView
    private lateinit var errorMessageView: TextView

    private val tabViews = linkedMapOf<AppTab, LinearLayout>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val telemetryExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private var amiriTypeface: Typeface? = null
    private var translatorScript: String = ""

    private var activeTab = AppTab.ROUTER_PANEL
    private var isArabicEnabled = true
    private var isActivityDestroyed = false
    private var isPageInErrorState = false
    private var isInitialLoading = true
    private var isRouterConnected = false
    private var isLivePollingEnabled = true
    private var isTelemetryFetchInFlight = false
    private var lastTranslatedCount = 0
    private var activeGatewayIp = RouterNetworkHelper.DEFAULT_GATEWAY_IP
    private var currentRouterUrl = RouterNetworkHelper.DEFAULT_ROUTER_URL
    private val attemptedSchemes = mutableSetOf<String>()

    private var latestSnapshot = RouterTelemetrySnapshot()
    private val speedHistory = ArrayDeque<SpeedSample>(32)

    @Volatile
    private var currentWifiNetwork: Network? = null
    private var wifiNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var wifiRequestCallback: ConnectivityManager.NetworkCallback? = null

    private val pendingReconnectRunnable = Runnable {
        if (!isActivityDestroyed && isPageInErrorState) {
            startRouterLoad(resetSchemes = true)
        }
    }

    private val delayedTranslateSweepRunnable = Runnable {
        if (!isActivityDestroyed && !isPageInErrorState && isArabicEnabled) {
            applyTranslationToLivePage()
        }
    }

    private val telemetryPollingRunnable = object : Runnable {
        override fun run() {
            if (isActivityDestroyed) return
            if (isLivePollingEnabled && activeTab != AppTab.ROUTER_PANEL) {
                refreshTelemetryNow()
                mainHandler.postDelayed(this, TELEMETRY_POLL_INTERVAL_MS)
            }
        }
    }

    private val telemetryFetchTimeoutRunnable = Runnable {
        isTelemetryFetchInFlight = false
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE),
            navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE)
        )
        super.onCreate(savedInstanceState)

        connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        preferences = RouterPreferences(this)
        isArabicEnabled = preferences.arabicTranslationEnabled
        amiriTypeface = loadAmiriTypeface()
        translatorScript = loadTranslatorScript()

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_WHITE)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val topHeader = buildTopControlBar()
        val tabStrip = buildOrganizedTabsBar()
        refreshTranslateToggleStyle()

        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            progressTintList = android.content.res.ColorStateList.valueOf(COLOR_PRIMARY)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(COLOR_DIVIDER)
        }

        val mainContentFrame = FrameLayout(this).apply {
            setBackgroundColor(COLOR_WHITE)
        }

        // Router WebView + Overlays Stage (Tab 0)
        routerStage = FrameLayout(this).apply { setBackgroundColor(COLOR_WHITE) }
        webView = createConfiguredWebView()
        val loadRefs = RouterOverlays.createLoadingOverlay(this, amiriTypeface, currentRouterUrl)
        loadingOverlay = loadRefs.root
        loadingUrlView = loadRefs.urlView

        val errRefs = RouterOverlays.createErrorOverlay(
            ctx = this,
            amiri = amiriTypeface,
            onRetry = {
                updateGatewayFromNetwork()
                startRouterLoad(resetSchemes = true)
            },
            onSwitchScheme = {
                val altUrl = RouterNetworkHelper.buildAlternateSchemeUrl(currentRouterUrl, activeGatewayIp)
                currentRouterUrl = altUrl
                hideRouterConnectionError()
                showInitialLoading(altUrl)
                webView.loadUrl(altUrl)
            },
            onOpenDiagnostics = { openDiagnosticsScreen() },
            onOpenBrowser = { openInExternalBrowser(currentRouterUrl) }
        )
        errorOverlay = errRefs.root
        errorMessageView = errRefs.messageView

        routerStage.addView(webView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        routerStage.addView(loadingOverlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        routerStage.addView(errorOverlay, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Telemetry Tabs Panel (Tabs 1..4)
        telemetryPanel = RouterTelemetryTabPanel(
            context = this,
            amiri = amiriTypeface,
            onRequestRefresh = { refreshTelemetryNow() },
            onToggleLivePolling = {
                isLivePollingEnabled = !isLivePollingEnabled
                telemetryPanel.updateData(latestSnapshot, speedHistory.toList(), isLivePollingEnabled)
                rescheduleTelemetryPolling()
            },
            onGoToRouterTab = { selectTab(AppTab.ROUTER_PANEL) }
        )

        mainContentFrame.addView(routerStage, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        mainContentFrame.addView(telemetryPanel.rootScrollView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        rootLayout.addView(topHeader, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        rootLayout.addView(tabStrip, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        rootLayout.addView(progressBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)))
        rootLayout.addView(mainContentFrame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { view, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            WindowInsetsCompat.CONSUMED
        }

        setContentView(rootLayout)

        onBackPressedDispatcher.addCallback(this) {
            if (isActivityDestroyed) {
                finish()
                return@addCallback
            }
            if (activeTab != AppTab.ROUTER_PANEL) {
                selectTab(AppTab.ROUTER_PANEL)
            } else if (::webView.isInitialized && webView.canGoBack() && !isPageInErrorState) {
                webView.goBack()
                updateNavigationUi()
            } else {
                finish()
            }
        }

        selectTab(AppTab.ROUTER_PANEL)
        registerWifiNetworkCallbacks()
        bindActiveWifiToProcess()
        updateGatewayFromNetwork()
        startRouterLoad(resetSchemes = true)
    }

    private fun buildTopControlBar(): LinearLayout {
        val barContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_WHITE)
        }

        val barRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(COLOR_WHITE)
            setPadding(dp(8), dp(6), dp(8), dp(4))
        }

        backBtn = createControlButton(getString(R.string.btn_back), isPrimary = false).apply {
            contentDescription = "الرجوع للصفحة السابقة"
            setOnClickListener {
                if (activeTab != AppTab.ROUTER_PANEL) {
                    selectTab(AppTab.ROUTER_PANEL)
                } else if (::webView.isInitialized && webView.canGoBack()) {
                    webView.goBack()
                    updateNavigationUi()
                }
            }
        }

        reloadBtn = createControlButton(getString(R.string.btn_reload), isPrimary = false).apply {
            contentDescription = "إعادة تحميل"
            setOnClickListener {
                if (activeTab != AppTab.ROUTER_PANEL) {
                    refreshTelemetryNow()
                } else if (isPageInErrorState) {
                    updateGatewayFromNetwork()
                    startRouterLoad(resetSchemes = true)
                } else if (::webView.isInitialized) {
                    attemptedSchemes.clear()
                    webView.reload()
                }
            }
        }

        networkBtn = createControlButton(getString(R.string.btn_network), isPrimary = false).apply {
            contentDescription = "حالة الشبكة وإعدادات الراوتر"
            setOnClickListener { openDiagnosticsScreen() }
        }

        browserBtn = createControlButton(getString(R.string.btn_browser), isPrimary = false).apply {
            contentDescription = "فتح لوحة الراوتر في المتصفح الخارجي"
            setOnClickListener { openInExternalBrowser(currentRouterUrl) }
        }

        translateBtn = createControlButton(getString(R.string.btn_lang_arabic), isPrimary = true).apply {
            contentDescription = "التبديل بين الترجمة العربية والأصل الإنجليزي"
            setOnClickListener {
                isArabicEnabled = !isArabicEnabled
                preferences.arabicTranslationEnabled = isArabicEnabled
                refreshTranslateToggleStyle()
                applyTranslationToLivePage()
            }
        }

        val btnParams = { marginEndDp: Int ->
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply {
                marginEnd = dp(marginEndDp)
            }
        }

        barRow.addView(backBtn, btnParams(6))
        barRow.addView(reloadBtn, btnParams(6))
        barRow.addView(networkBtn, btnParams(6))
        barRow.addView(browserBtn, btnParams(6))
        barRow.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        barRow.addView(translateBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))

        val scrollWrapper = HorizontalScrollView(this).apply {
            isFillViewport = true
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(barRow, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

        val statusStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(COLOR_STRIP_BG)
            setPadding(dp(10), 0, dp(10), 0)
        }

        statusPillView = TextView(this).apply {
            typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(COLOR_PRIMARY)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(48)
            setPadding(dp(4), 0, dp(4), 0)
            contentDescription = "عرض حالة الاتصال بالراوتر"
            setOnClickListener { openDiagnosticsScreen() }
        }

        dualNetBadgeView = TextView(this).apply {
            text = "Wi-Fi + 4G"
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(COLOR_SUCCESS)
            visibility = View.GONE
            setPadding(dp(8), dp(3), dp(8), dp(3))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(COLOR_SUCCESS_SOFT)
                setStroke(dp(1), COLOR_SUCCESS_BORDER)
            }
        }

        val routerHomeBtn = TextView(this).apply {
            text = getString(R.string.btn_router_home)
            typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setTextColor(COLOR_PRIMARY)
            gravity = Gravity.CENTER
            minWidth = dp(48)
            minHeight = dp(48)
            setPadding(dp(10), 0, dp(6), 0)
            contentDescription = "الانتقال إلى الصفحة الرئيسية للراوتر"
            setOnClickListener {
                selectTab(AppTab.ROUTER_PANEL)
                updateGatewayFromNetwork()
                startRouterLoad(resetSchemes = true)
            }
        }

        statusStrip.addView(statusPillView, LinearLayout.LayoutParams(0, dp(48), 1f))
        statusStrip.addView(
            dualNetBadgeView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(6)
            }
        )
        statusStrip.addView(routerHomeBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)))

        barContainer.addView(scrollWrapper)
        barContainer.addView(View(this).apply { setBackgroundColor(COLOR_DIVIDER) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        barContainer.addView(statusStrip)
        barContainer.addView(View(this).apply { setBackgroundColor(COLOR_DIVIDER) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        return barContainer
    }

    private fun buildOrganizedTabsBar(): LinearLayout {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_WHITE)
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), 0)
            setBackgroundColor(COLOR_WHITE)
        }

        val specs = listOf(
            AppTab.ROUTER_PANEL to getString(R.string.tab_router),
            AppTab.CONNECTED_DEVICES to getString(R.string.tab_devices),
            AppTab.CONNECTION_SPEED to getString(R.string.tab_speed),
            AppTab.DATA_USAGE to getString(R.string.tab_usage),
            AppTab.PER_DEVICE_TRAFFIC to getString(R.string.tab_per_device)
        )

        for ((tab, title) in specs) {
            val tabBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                minimumWidth = dp(48)
                minimumHeight = dp(48)
                setPadding(dp(10), 0, dp(10), 0)
                contentDescription = title
                setOnClickListener { selectTab(tab) }
            }
            val labelView = TextView(this).apply {
                text = title
                typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                maxLines = 1
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(10), dp(4), dp(8))
            }
            val indicator = View(this)
            tabBox.addView(labelView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            tabBox.addView(indicator, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3)))

            tabViews[tab] = tabBox
            row.addView(
                tabBox,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply { marginEnd = dp(4) }
            )
        }

        val scroll = HorizontalScrollView(this).apply {
            isFillViewport = true
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(row, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        container.addView(scroll)
        container.addView(View(this).apply { setBackgroundColor(COLOR_DIVIDER) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
        return container
    }

    private fun selectTab(tab: AppTab) {
        activeTab = tab
        for ((key, box) in tabViews) {
            val selected = key == tab
            val labelView = box.getChildAt(0) as? TextView
            val indicator = box.getChildAt(1)
            labelView?.setTextColor(if (selected) COLOR_PRIMARY else COLOR_MUTED_TEXT)
            labelView?.setTypeface(amiriTypeface ?: Typeface.DEFAULT_BOLD, if (selected) Typeface.BOLD else Typeface.NORMAL)
            indicator?.setBackgroundColor(if (selected) COLOR_PRIMARY else Color.TRANSPARENT)
            box.setBackgroundColor(if (selected) COLOR_PRIMARY_SOFT else COLOR_WHITE)
        }

        if (tab == AppTab.ROUTER_PANEL) {
            routerStage.visibility = View.VISIBLE
            telemetryPanel.hide()
        } else {
            routerStage.visibility = View.GONE
            val kind = when (tab) {
                AppTab.CONNECTED_DEVICES -> RouterTelemetryTabPanel.TabKind.DEVICES
                AppTab.CONNECTION_SPEED -> RouterTelemetryTabPanel.TabKind.SPEED
                AppTab.DATA_USAGE -> RouterTelemetryTabPanel.TabKind.USAGE
                AppTab.PER_DEVICE_TRAFFIC -> RouterTelemetryTabPanel.TabKind.PER_DEVICE_TRAFFIC
                AppTab.ROUTER_PANEL -> RouterTelemetryTabPanel.TabKind.DEVICES
            }
            telemetryPanel.showTab(kind, latestSnapshot, speedHistory.toList(), isLivePollingEnabled)
            refreshTelemetryNow()
        }
        rescheduleTelemetryPolling()
        updateNavigationUi()
    }

    private fun rescheduleTelemetryPolling() {
        mainHandler.removeCallbacks(telemetryPollingRunnable)
        if (!isActivityDestroyed && isLivePollingEnabled && activeTab != AppTab.ROUTER_PANEL) {
            mainHandler.postDelayed(telemetryPollingRunnable, TELEMETRY_POLL_INTERVAL_MS)
        }
    }

    private fun refreshTelemetryNow() {
        if (isActivityDestroyed || isTelemetryFetchInFlight) return
        isTelemetryFetchInFlight = true
        mainHandler.removeCallbacks(telemetryFetchTimeoutRunnable)
        mainHandler.postDelayed(telemetryFetchTimeoutRunnable, 6500L)
        bindActiveWifiToProcess()

        val canUseWebViewBridge = ::webView.isInitialized &&
            isRouterConnected &&
            !isPageInErrorState &&
            RouterNetworkHelper.isLocalRouterUrl(currentRouterUrl)

        if (canUseWebViewBridge) {
            val js = RouterTelemetryClient.buildWebViewFetchJs()
            webView.post {
                if (!isActivityDestroyed && ::webView.isInitialized) {
                    webView.evaluateJavascript(js, null)
                } else {
                    mainHandler.removeCallbacks(telemetryFetchTimeoutRunnable)
                    isTelemetryFetchInFlight = false
                }
            }
        } else {
            fetchTelemetryDirectlyOverWifi()
        }
    }

    private fun fetchTelemetryDirectlyOverWifi() {
        val wifiNet = RouterNetworkHelper.findActiveWifiNetwork(connectivityManager, currentWifiNetwork)
        val urlSnapshot = currentRouterUrl
        val prev = latestSnapshot
        telemetryExecutor.execute {
            val parsed = RouterTelemetryClient.fetchDirectlyOverWifi(wifiNet, urlSnapshot, prev)
            mainHandler.post {
                mainHandler.removeCallbacks(telemetryFetchTimeoutRunnable)
                isTelemetryFetchInFlight = false
                if (!isActivityDestroyed) {
                    applyNewTelemetrySnapshot(parsed)
                }
            }
        }
    }

    private fun applyNewTelemetrySnapshot(snapshot: RouterTelemetrySnapshot) {
        latestSnapshot = snapshot
        if (snapshot.sourceAvailable) {
            isRouterConnected = true
            speedHistory.addLast(
                SpeedSample(
                    timestampMs = snapshot.fetchedAtMs,
                    downloadBytesPerSec = snapshot.speed.downloadBytesPerSec,
                    uploadBytesPerSec = snapshot.speed.uploadBytesPerSec
                )
            )
            while (speedHistory.size > 30) {
                speedHistory.removeFirst()
            }
        }
        updateStatusStrip()
        if (::telemetryPanel.isInitialized) {
            telemetryPanel.updateData(latestSnapshot, speedHistory.toList(), isLivePollingEnabled)
        }
    }

    private inner class TelemetryBridge {
        @JavascriptInterface
        fun onTelemetryJson(rawJson: String?) {
            val text = rawJson?.trim().orEmpty()
            mainHandler.post {
                if (isActivityDestroyed) {
                    isTelemetryFetchInFlight = false
                    return@post
                }
                if (text.startsWith("{")) {
                    mainHandler.removeCallbacks(telemetryFetchTimeoutRunnable)
                    isTelemetryFetchInFlight = false
                    val parsed = RouterTelemetryParser.parsePayload(
                        rawJson = text,
                        routerUrl = currentRouterUrl,
                        previousSnapshot = latestSnapshot
                    )
                    applyNewTelemetrySnapshot(parsed)
                } else {
                    fetchTelemetryDirectlyOverWifi()
                }
            }
        }
    }

    private fun createControlButton(label: String, isPrimary: Boolean): Button {
        return Button(this).apply {
            text = label
            isAllCaps = false
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            minWidth = dp(48)
            minHeight = dp(48)
            setPadding(dp(11), dp(6), dp(11), dp(6))
            stateListAnimator = null
            elevation = 0f
            applyButtonStyle(this, isPrimary)
        }
    }

    private fun applyButtonStyle(button: Button, isPrimary: Boolean) {
        button.background = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            if (isPrimary) {
                setColor(COLOR_PRIMARY)
                setStroke(dp(1), COLOR_PRIMARY)
            } else {
                setColor(COLOR_SURFACE_LIGHT)
                setStroke(dp(1), COLOR_BORDER)
            }
        }
        button.setTextColor(if (isPrimary) COLOR_WHITE else COLOR_DARK_TEXT)
    }

    private fun refreshTranslateToggleStyle() {
        if (!::translateBtn.isInitialized) return
        translateBtn.text = if (isArabicEnabled) {
            getString(R.string.btn_lang_arabic)
        } else {
            getString(R.string.btn_lang_english)
        }
        applyButtonStyle(translateBtn, isArabicEnabled)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(): WebView {
        return WebView(this).apply {
            setBackgroundColor(COLOR_WHITE)
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                @Suppress("DEPRECATION")
                databaseEnabled = true
                javaScriptCanOpenWindowsAutomatically = true
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                cacheMode = WebSettings.LOAD_DEFAULT
                loadWithOverviewMode = true
                useWideViewPort = true
                setSupportZoom(true)
                builtInZoomControls = true
                displayZoomControls = false
            }

            addJavascriptInterface(TelemetryBridge(), "ZltTelemetryBridge")

            val currentWebView = this
            try {
                CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setAcceptThirdPartyCookies(currentWebView, true)
                }
            } catch (_: Exception) {
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    if (isActivityDestroyed) return
                    if (newProgress in 1..99) {
                        progressBar.visibility = View.VISIBLE
                        progressBar.progress = newProgress
                    } else {
                        progressBar.visibility = View.GONE
                    }
                    if (newProgress >= 35 && isInitialLoading) {
                        hideInitialLoading()
                    }
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                    val uri = request?.url
                    if (uri != null &&
                        RouterNetworkHelper.isPrivateLanIp(uri.host) &&
                        uri.encodedPath == "/__zlt_manager__/amiri.ttf"
                    ) {
                        return try {
                            WebResourceResponse(
                                "font/ttf",
                                null,
                                200,
                                "OK",
                                mapOf("Access-Control-Allow-Origin" to "*"),
                                resources.openRawResource(R.font.amiri)
                            )
                        } catch (_: Exception) {
                            null
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                    val url = request?.url?.toString() ?: return false
                    if (RouterNetworkHelper.isLocalRouterUrl(url) || url == "about:blank") {
                        currentRouterUrl = url
                        return false
                    }
                    openInExternalBrowser(url)
                    return true
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    if (!url.isNullOrBlank() && RouterNetworkHelper.isLocalRouterUrl(url)) {
                        currentRouterUrl = url
                        RouterNetworkHelper.extractScheme(url).takeIf { it.isNotEmpty() }?.let {
                            attemptedSchemes.add(it)
                        }
                    }
                    updateStatusStrip()
                    updateNavigationUi()
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                    super.doUpdateVisitedHistory(view, url, isReload)
                    if (!isActivityDestroyed && !url.isNullOrBlank() && RouterNetworkHelper.isLocalRouterUrl(url)) {
                        currentRouterUrl = url
                        scheduleTranslationSweeps()
                        updateNavigationUi()
                    }
                }

                override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                    if (RouterNetworkHelper.shouldProceedLocalSsl(error?.url)) {
                        handler?.proceed()
                    } else {
                        handler?.cancel()
                    }
                }

                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                    super.onReceivedError(view, request, error)
                    if (isActivityDestroyed || request?.isForMainFrame != true) return

                    val failingUrl = request.url?.toString() ?: currentRouterUrl
                    val currentScheme = RouterNetworkHelper.extractScheme(failingUrl)
                    val altScheme = if (currentScheme == "https") "http" else "https"

                    if (preferences.preferredScheme == RouterPreferences.SCHEME_AUTO &&
                        !attemptedSchemes.contains(altScheme) &&
                        RouterNetworkHelper.isPrivateLanIp(activeGatewayIp)
                    ) {
                        attemptedSchemes.add(altScheme)
                        val altUrl = RouterNetworkHelper.buildAlternateSchemeUrl(failingUrl, activeGatewayIp)
                        currentRouterUrl = altUrl
                        mainHandler.post {
                            if (!isActivityDestroyed && ::webView.isInitialized) {
                                updateStatusStrip()
                                webView.loadUrl(altUrl)
                            }
                        }
                        return
                    }

                    val errorDesc = error?.description?.toString()?.takeIf { it.isNotBlank() } ?: "تعذر الاتصال"
                    mainHandler.post { showRouterConnectionError(errorDesc) }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (isActivityDestroyed) return
                    hideInitialLoading()
                    if (!url.isNullOrBlank() && RouterNetworkHelper.isLocalRouterUrl(url)) {
                        currentRouterUrl = url
                        isRouterConnected = true
                        hideRouterConnectionError()
                    }
                    try {
                        CookieManager.getInstance().flush()
                    } catch (_: Exception) {
                    }
                    applyTranslationToLivePage()
                    scheduleTranslationSweeps()
                    updateStatusStrip()
                    updateNavigationUi()
                    refreshTelemetryNow()
                }

                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                    if (!isActivityDestroyed) {
                        mainHandler.post { if (!isActivityDestroyed) recreate() }
                    }
                    return true
                }
            }
        }
    }

    private fun openDiagnosticsScreen() {
        if (isActivityDestroyed) return
        updateGatewayFromNetwork()
        RouterDiagnosticsDialog.show(
            context = this,
            amiriTypeface = amiriTypeface,
            connectivityManager = connectivityManager,
            wifiNetwork = currentWifiNetwork,
            activeGatewayIp = activeGatewayIp,
            activeUrl = currentRouterUrl,
            translatedCount = lastTranslatedCount,
            preferences = preferences,
            onApplySettings = { _, _ ->
                updateGatewayFromNetwork()
                startRouterLoad(resetSchemes = true)
            },
            onClearSession = { clearRouterSessionAndReload() }
        )
    }

    private fun clearRouterSessionAndReload() {
        try {
            CookieManager.getInstance().removeAllCookies(null)
            CookieManager.getInstance().flush()
        } catch (_: Exception) {
        }
        if (::webView.isInitialized) {
            webView.clearCache(true)
            webView.clearHistory()
        }
        startRouterLoad(resetSchemes = true)
    }

    private fun startRouterLoad(resetSchemes: Boolean) {
        if (isActivityDestroyed || !::webView.isInitialized) return
        if (resetSchemes) attemptedSchemes.clear()
        isRouterConnected = false
        hideRouterConnectionError()
        bindActiveWifiToProcess()

        if (currentWifiNetwork == null && !hasAnyNetworkTransport()) {
            hideInitialLoading()
            showRouterConnectionError("لا يوجد اتصال بشبكة Wi-Fi")
            return
        }

        val scheme = when (preferences.preferredScheme) {
            RouterPreferences.SCHEME_HTTP -> "http"
            RouterPreferences.SCHEME_HTTPS -> "https"
            else -> RouterNetworkHelper.extractScheme(currentRouterUrl)
                .takeIf { it == "http" || it == "https" } ?: "http"
        }
        val targetUrl = RouterNetworkHelper.buildRouterUrl(scheme, activeGatewayIp, "/")
        currentRouterUrl = targetUrl
        attemptedSchemes.add(scheme)
        showInitialLoading(targetUrl)
        updateStatusStrip()
        webView.loadUrl(targetUrl)
    }

    private fun showInitialLoading(targetUrl: String) {
        isInitialLoading = true
        if (::loadingUrlView.isInitialized) {
            loadingUrlView.text = "الاتصال المباشر عبر Wi-Fi • $targetUrl"
        }
        if (::loadingOverlay.isInitialized) {
            loadingOverlay.visibility = View.VISIBLE
        }
    }

    private fun hideInitialLoading() {
        isInitialLoading = false
        if (::loadingOverlay.isInitialized) {
            loadingOverlay.visibility = View.GONE
        }
    }

    private fun scheduleTranslationSweeps() {
        mainHandler.removeCallbacks(delayedTranslateSweepRunnable)
        mainHandler.postDelayed(delayedTranslateSweepRunnable, 350L)
        mainHandler.postDelayed(delayedTranslateSweepRunnable, 1100L)
    }

    private fun applyTranslationToLivePage() {
        if (isActivityDestroyed || !::webView.isInitialized || translatorScript.isBlank()) return
        val desiredFlag = if (isArabicEnabled) "true" else "false"
        val payload = """
            (function(){
              try {
                window.__zltDesiredArabic = $desiredFlag;
                if (window.__zltTranslator) {
                  return window.__zltTranslator.setEnabled($desiredFlag);
                } else {
                  $translatorScript
                  return window.__zltTranslator ? window.__zltTranslator.getTranslatedCount() : 0;
                }
              } catch (e) { return 0; }
            })();
        """.trimIndent()
        webView.post {
            if (!isActivityDestroyed && ::webView.isInitialized) {
                webView.evaluateJavascript(payload) { res ->
                    lastTranslatedCount = res?.trim()?.toIntOrNull() ?: lastTranslatedCount
                }
            }
        }
    }

    private fun updateStatusStrip() {
        if (!::statusPillView.isInitialized || !::dualNetBadgeView.isInitialized) return
        val schemeLabel = RouterNetworkHelper.extractScheme(currentRouterUrl).uppercase().ifBlank { "HTTP" }
        when {
            isPageInErrorState -> {
                statusPillView.setTextColor(COLOR_DANGER)
                statusPillView.text = "● تعذر الوصول • $activeGatewayIp"
            }
            isRouterConnected -> {
                statusPillView.setTextColor(COLOR_SUCCESS)
                val devSuffix = if (latestSnapshot.sourceAvailable) " • ${latestSnapshot.devices.size} أجهزة" else ""
                statusPillView.text = "● متصل بالراوتر • $activeGatewayIp ($schemeLabel)$devSuffix"
            }
            else -> {
                statusPillView.setTextColor(COLOR_PRIMARY)
                statusPillView.text = "● جاري الاتصال • $activeGatewayIp ($schemeLabel)"
            }
        }
        val dualActive = currentWifiNetwork != null && RouterNetworkHelper.hasMobileDataNetwork(connectivityManager)
        dualNetBadgeView.visibility = if (dualActive) View.VISIBLE else View.GONE
    }

    private fun showRouterConnectionError(reason: String) {
        if (isActivityDestroyed) return
        hideInitialLoading()
        isRouterConnected = false
        isPageInErrorState = true
        progressBar.visibility = View.GONE
        errorMessageView.text =
            "تعذر فتح صفحة الراوتر ($activeGatewayIp).\n" +
            "تأكد من اتصالك بشبكة Wi-Fi الخاصة براوتر ZLT S25 وتشغيل الجهاز.\n" +
            "التفاصيل: $reason"
        errorOverlay.visibility = View.VISIBLE
        updateStatusStrip()
        updateNavigationUi()
    }

    private fun hideRouterConnectionError() {
        isPageInErrorState = false
        if (::errorOverlay.isInitialized) errorOverlay.visibility = View.GONE
    }

    private fun updateNavigationUi() {
        if (!::backBtn.isInitialized || !::webView.isInitialized) return
        val canGoBack = activeTab != AppTab.ROUTER_PANEL || (webView.canGoBack() && !isPageInErrorState)
        backBtn.isEnabled = canGoBack
        backBtn.alpha = if (canGoBack) 1.0f else 0.45f
    }

    private fun openInExternalBrowser(url: String) {
        val safeUrl = url.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: RouterNetworkHelper.DEFAULT_ROUTER_URL
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (_: ActivityNotFoundException) {
        } catch (_: Exception) {
        }
    }

    private fun updateGatewayFromNetwork() {
        val wifiNet = RouterNetworkHelper.findActiveWifiNetwork(connectivityManager, currentWifiNetwork)
        currentWifiNetwork = wifiNet
        val customIp = preferences.customGatewayIp
        activeGatewayIp = if (customIp.isNotEmpty()) {
            customIp
        } else {
            RouterNetworkHelper.resolveGatewayIp(connectivityManager, wifiNet)
        }
        updateStatusStrip()
    }

    private fun bindActiveWifiToProcess() {
        val wifiNet = RouterNetworkHelper.findActiveWifiNetwork(connectivityManager, currentWifiNetwork)
        currentWifiNetwork = wifiNet
        try {
            connectivityManager.bindProcessToNetwork(wifiNet)
        } catch (_: Exception) {
        }
    }

    private fun hasAnyNetworkTransport(): Boolean {
        return try {
            val active = connectivityManager.activeNetwork ?: return false
            val caps = connectivityManager.getNetworkCapabilities(active) ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        } catch (_: Exception) {
            false
        }
    }

    private fun registerWifiNetworkCallbacks() {
        if (wifiNetworkCallback != null) return
        val wifiReq = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                currentWifiNetwork = network
                mainHandler.post {
                    if (isActivityDestroyed) return@post
                    bindActiveWifiToProcess()
                    updateGatewayFromNetwork()
                    if (isPageInErrorState) {
                        mainHandler.removeCallbacks(pendingReconnectRunnable)
                        mainHandler.postDelayed(pendingReconnectRunnable, 400L)
                    }
                }
            }

            override fun onLost(network: Network) {
                if (currentWifiNetwork == network) currentWifiNetwork = null
                mainHandler.post {
                    if (!isActivityDestroyed) {
                        try {
                            connectivityManager.bindProcessToNetwork(null)
                        } catch (_: Exception) {
                        }
                        updateStatusStrip()
                    }
                }
            }
        }
        wifiNetworkCallback = cb
        try {
            connectivityManager.registerNetworkCallback(wifiReq, cb)
        } catch (_: Exception) {
        }

        val reqCb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { currentWifiNetwork = network }
            override fun onLost(network: Network) { if (currentWifiNetwork == network) currentWifiNetwork = null }
        }
        wifiRequestCallback = reqCb
        try {
            connectivityManager.requestNetwork(wifiReq, reqCb)
        } catch (_: Exception) {
        }
    }

    private fun loadAmiriTypeface(): Typeface? = try {
        resources.getFont(R.font.amiri)
    } catch (_: Exception) {
        null
    }

    private fun loadTranslatorScript(): String = try {
        assets.open("www/js/router-translator.js").bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
    } catch (_: Exception) {
        ""
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        resources.displayMetrics
    ).toInt()

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) webView.onResume()
        bindActiveWifiToProcess()
        updateGatewayFromNetwork()
        rescheduleTelemetryPolling()
    }

    override fun onPause() {
        mainHandler.removeCallbacks(telemetryPollingRunnable)
        if (::webView.isInitialized) webView.onPause()
        try {
            CookieManager.getInstance().flush()
        } catch (_: Exception) {
        }
        try {
            connectivityManager.bindProcessToNetwork(null)
        } catch (_: Exception) {
        }
        super.onPause()
    }

    override fun onDestroy() {
        isActivityDestroyed = true
        mainHandler.removeCallbacks(pendingReconnectRunnable)
        mainHandler.removeCallbacks(delayedTranslateSweepRunnable)
        mainHandler.removeCallbacks(telemetryPollingRunnable)
        mainHandler.removeCallbacks(telemetryFetchTimeoutRunnable)
        telemetryExecutor.shutdownNow()
        wifiNetworkCallback?.let {
            try { connectivityManager.unregisterNetworkCallback(it) } catch (_: Exception) {}
        }
        wifiRequestCallback?.let {
            try { connectivityManager.unregisterNetworkCallback(it) } catch (_: Exception) {}
        }
        try { connectivityManager.bindProcessToNetwork(null) } catch (_: Exception) {}
        if (::webView.isInitialized) webView.destroy()
        super.onDestroy()
    }

    companion object {
        private const val TELEMETRY_POLL_INTERVAL_MS = 2500L
        private val COLOR_WHITE = Color.parseColor("#FFFFFF")
        private val COLOR_STRIP_BG = Color.parseColor("#F8FAFC")
        private val COLOR_PRIMARY = Color.parseColor("#0052CC")
        private val COLOR_PRIMARY_SOFT = Color.parseColor("#E8F0FE")
        private val COLOR_DARK_TEXT = Color.parseColor("#0F172A")
        private val COLOR_MUTED_TEXT = Color.parseColor("#334155")
        private val COLOR_SURFACE_LIGHT = Color.parseColor("#F1F5F9")
        private val COLOR_BORDER = Color.parseColor("#CBD5E1")
        private val COLOR_DIVIDER = Color.parseColor("#D8E2EF")
        private val COLOR_SUCCESS = Color.parseColor("#047857")
        private val COLOR_SUCCESS_SOFT = Color.parseColor("#ECFDF5")
        private val COLOR_SUCCESS_BORDER = Color.parseColor("#A7F3D0")
        private val COLOR_DANGER = Color.parseColor("#B91C1C")
    }
}
