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
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.nio.charset.StandardCharsets

class MainActivity : ComponentActivity() {

    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var backBtn: Button
    private lateinit var reloadBtn: Button
    private lateinit var browserBtn: Button
    private lateinit var translateBtn: Button
    private lateinit var errorOverlay: LinearLayout
    private lateinit var errorMessageView: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private var amiriTypeface: Typeface? = null
    private var translatorScript: String = ""

    private var isArabicEnabled = true
    private var isActivityDestroyed = false
    private var isPageInErrorState = false
    private var activeGatewayIp = RouterNetworkHelper.DEFAULT_GATEWAY_IP
    private var currentRouterUrl = RouterNetworkHelper.DEFAULT_ROUTER_URL
    private val attemptedSchemes = mutableSetOf<String>()

    @Volatile
    private var currentWifiNetwork: Network? = null
    private var wifiNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var wifiRequestCallback: ConnectivityManager.NetworkCallback? = null

    private val pendingReconnectRunnable = Runnable {
        if (!isActivityDestroyed && isPageInErrorState) {
            startRouterLoad(resetSchemes = true)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE),
            navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE)
        )
        super.onCreate(savedInstanceState)

        connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        amiriTypeface = loadAmiriTypeface()
        translatorScript = loadTranslatorScript()

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COLOR_WHITE)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }

        val topBar = buildTopControlBar()
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            visibility = View.GONE
            progressTintList = android.content.res.ColorStateList.valueOf(COLOR_PRIMARY)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(COLOR_DIVIDER)
        }

        val contentFrame = FrameLayout(this).apply {
            setBackgroundColor(COLOR_WHITE)
        }

        webView = createConfiguredWebView()
        errorOverlay = buildErrorOverlay()

        contentFrame.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        contentFrame.addView(
            errorOverlay,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )

        rootLayout.addView(
            topBar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        rootLayout.addView(
            progressBar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(3)
            )
        )
        rootLayout.addView(
            contentFrame,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        ViewCompat.setOnApplyWindowInsetsListener(rootLayout) { view, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            WindowInsetsCompat.CONSUMED
        }

        setContentView(rootLayout)

        onBackPressedDispatcher.addCallback(this) {
            if (!isActivityDestroyed && ::webView.isInitialized && webView.canGoBack()) {
                webView.goBack()
                updateNavigationUi()
            } else {
                finish()
            }
        }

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
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }

        backBtn = createControlButton(getString(R.string.btn_back), isPrimary = false).apply {
            contentDescription = "الرجوع للصفحة السابقة"
            setOnClickListener {
                if (::webView.isInitialized && webView.canGoBack()) {
                    webView.goBack()
                    updateNavigationUi()
                }
            }
        }

        reloadBtn = createControlButton(getString(R.string.btn_reload), isPrimary = false).apply {
            contentDescription = "إعادة تحميل صفحة الراوتر"
            setOnClickListener {
                if (isPageInErrorState) {
                    updateGatewayFromNetwork()
                    startRouterLoad(resetSchemes = true)
                } else if (::webView.isInitialized) {
                    attemptedSchemes.clear()
                    webView.reload()
                }
            }
        }

        browserBtn = createControlButton(getString(R.string.btn_browser), isPrimary = false).apply {
            contentDescription = "فتح لوحة الراوتر في المتصفح الخارجي"
            setOnClickListener {
                openInExternalBrowser(currentRouterUrl)
            }
        }

        translateBtn = createControlButton(getString(R.string.btn_lang_arabic), isPrimary = true).apply {
            contentDescription = "التبديل بين الترجمة العربية والأصل الإنجليزي"
            setOnClickListener {
                isArabicEnabled = !isArabicEnabled
                refreshTranslateToggleStyle()
                applyTranslationToLivePage()
            }
        }

        val spacer = View(this)
        val btnParams = { marginEndDp: Int ->
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                dp(48)
            ).apply {
                marginEnd = dp(marginEndDp)
            }
        }

        barRow.addView(backBtn, btnParams(6))
        barRow.addView(reloadBtn, btnParams(6))
        barRow.addView(browserBtn, btnParams(6))
        barRow.addView(spacer, LinearLayout.LayoutParams(0, 1, 1f))
        barRow.addView(
            translateBtn,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48))
        )

        val scrollWrapper = HorizontalScrollView(this).apply {
            isFillViewport = true
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(
                barRow,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        val divider = View(this).apply {
            setBackgroundColor(COLOR_DIVIDER)
        }

        barContainer.addView(scrollWrapper)
        barContainer.addView(
            divider,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        )
        return barContainer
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
            setPadding(dp(12), dp(6), dp(12), dp(6))
            stateListAnimator = null
            elevation = 0f
            applyButtonStyle(this, isPrimary)
        }
    }

    private fun applyButtonStyle(button: Button, isPrimary: Boolean) {
        val bg = GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            if (isPrimary) {
                setColor(COLOR_PRIMARY)
                setStroke(dp(1), COLOR_PRIMARY)
            } else {
                setColor(COLOR_SURFACE_LIGHT)
                setStroke(dp(1), COLOR_BORDER)
            }
        }
        button.background = bg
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

    private fun buildErrorOverlay(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(COLOR_WHITE)
            setPadding(dp(24), dp(24), dp(24), dp(24))
            visibility = View.GONE

            val titleView = TextView(this@MainActivity).apply {
                text = getString(R.string.error_title)
                typeface = amiriTypeface ?: Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                setTextColor(COLOR_DARK_TEXT)
                gravity = Gravity.CENTER
            }

            errorMessageView = TextView(this@MainActivity).apply {
                text = "تعذر الوصول إلى صفحة الراوتر (${RouterNetworkHelper.DEFAULT_GATEWAY_IP}).\nتأكد من الاتصال بشبكة Wi-Fi الخاصة براوتر ZLT S25 ثم أعد المحاولة."
                typeface = amiriTypeface ?: Typeface.DEFAULT
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTextColor(COLOR_MUTED_TEXT)
                gravity = Gravity.CENTER
                setLineSpacing(dp(4).toFloat(), 1.15f)
            }

            val actionsRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }

            val retryBtn = createControlButton(getString(R.string.btn_retry), isPrimary = true).apply {
                setPadding(dp(20), dp(8), dp(20), dp(8))
                setOnClickListener {
                    updateGatewayFromNetwork()
                    startRouterLoad(resetSchemes = true)
                }
            }

            val openExtBtn = createControlButton("فتح في المتصفح", isPrimary = false).apply {
                setPadding(dp(18), dp(8), dp(18), dp(8))
                setOnClickListener {
                    openInExternalBrowser(currentRouterUrl)
                }
            }

            actionsRow.addView(
                retryBtn,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply {
                    marginEnd = dp(10)
                }
            )
            actionsRow.addView(
                openExtBtn,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(48))
            )

            addView(
                titleView,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(10)
                }
            )
            addView(
                errorMessageView,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(20)
                }
            )
            addView(
                actionsRow,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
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
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val uri = request?.url
                    if (uri != null &&
                        RouterNetworkHelper.isPrivateLanIp(uri.host) &&
                        uri.encodedPath == "/__zlt_manager__/amiri.ttf"
                    ) {
                        return try {
                            val fontStream = resources.openRawResource(R.font.amiri)
                            WebResourceResponse(
                                "font/ttf",
                                null,
                                200,
                                "OK",
                                mapOf("Access-Control-Allow-Origin" to "*"),
                                fontStream
                            )
                        } catch (_: Exception) {
                            null
                        }
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val url = request?.url?.toString() ?: return false
                    if (RouterNetworkHelper.isLocalRouterUrl(url) || url == "about:blank") {
                        currentRouterUrl = url
                        return false
                    }
                    // Open external non-LAN links in device browser without breaking router session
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
                    updateNavigationUi()
                }

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: SslErrorHandler?,
                    error: SslError?
                ) {
                    val failingUrl = error?.url
                    if (RouterNetworkHelper.shouldProceedLocalSsl(failingUrl)) {
                        handler?.proceed()
                    } else {
                        handler?.cancel()
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    if (isActivityDestroyed || request?.isForMainFrame != true) return

                    val failingUrl = request.url?.toString() ?: currentRouterUrl
                    val currentScheme = RouterNetworkHelper.extractScheme(failingUrl)
                    val altScheme = if (currentScheme == "https") "http" else "https"

                    if (!attemptedSchemes.contains(altScheme) && RouterNetworkHelper.isPrivateLanIp(activeGatewayIp)) {
                        attemptedSchemes.add(altScheme)
                        val altUrl = RouterNetworkHelper.buildAlternateSchemeUrl(failingUrl, activeGatewayIp)
                        currentRouterUrl = altUrl
                        mainHandler.post {
                            if (!isActivityDestroyed && ::webView.isInitialized) {
                                webView.loadUrl(altUrl)
                            }
                        }
                        return
                    }

                    val errorDesc = error?.description?.toString()?.takeIf { it.isNotBlank() } ?: "تعذر الاتصال"
                    mainHandler.post {
                        showRouterConnectionError(errorDesc)
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?
                ) {
                    super.onReceivedHttpError(view, request, errorResponse)
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    if (isActivityDestroyed) return
                    if (!url.isNullOrBlank() && RouterNetworkHelper.isLocalRouterUrl(url)) {
                        currentRouterUrl = url
                        hideRouterConnectionError()
                    }
                    try {
                        CookieManager.getInstance().flush()
                    } catch (_: Exception) {
                    }
                    applyTranslationToLivePage()
                    updateNavigationUi()
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    if (!isActivityDestroyed) {
                        mainHandler.post {
                            if (!isActivityDestroyed) recreate()
                        }
                    }
                    return true
                }
            }
        }
    }

    private fun startRouterLoad(resetSchemes: Boolean) {
        if (isActivityDestroyed || !::webView.isInitialized) return
        if (resetSchemes) {
            attemptedSchemes.clear()
        }
        hideRouterConnectionError()
        bindActiveWifiToProcess()

        if (currentWifiNetwork == null && !hasAnyNetworkTransport()) {
            showRouterConnectionError("لا يوجد اتصال بشبكة Wi-Fi")
            return
        }

        val scheme = RouterNetworkHelper.extractScheme(currentRouterUrl).takeIf { it == "http" || it == "https" }
            ?: "http"
        val targetUrl = RouterNetworkHelper.buildRouterUrl(scheme, activeGatewayIp, "/")
        currentRouterUrl = targetUrl
        attemptedSchemes.add(scheme)
        webView.loadUrl(targetUrl)
    }

    private fun applyTranslationToLivePage() {
        if (isActivityDestroyed || !::webView.isInitialized || translatorScript.isBlank()) return
        val desiredFlag = if (isArabicEnabled) "true" else "false"
        val payload = """
            (function(){
              try {
                window.__zltDesiredArabic = $desiredFlag;
                if (window.__zltTranslator) {
                  window.__zltTranslator.setEnabled($desiredFlag);
                } else {
                  $translatorScript
                }
              } catch (e) {}
            })();
        """.trimIndent()
        webView.post {
            if (!isActivityDestroyed && ::webView.isInitialized) {
                webView.evaluateJavascript(payload, null)
            }
        }
    }

    private fun showRouterConnectionError(reason: String) {
        if (isActivityDestroyed) return
        isPageInErrorState = true
        progressBar.visibility = View.GONE
        errorMessageView.text =
            "تعذر فتح صفحة الراوتر ($activeGatewayIp).\n" +
            "تأكد من اتصالك بشبكة Wi-Fi الخاصة براوتر ZLT S25 وتشغيل الجهاز.\n" +
            "التفاصيل: $reason"
        errorOverlay.visibility = View.VISIBLE
        updateNavigationUi()
    }

    private fun hideRouterConnectionError() {
        isPageInErrorState = false
        if (::errorOverlay.isInitialized) {
            errorOverlay.visibility = View.GONE
        }
    }

    private fun updateNavigationUi() {
        if (!::backBtn.isInitialized || !::webView.isInitialized) return
        val canGoBack = webView.canGoBack() && !isPageInErrorState
        backBtn.isEnabled = canGoBack
        backBtn.alpha = if (canGoBack) 1.0f else 0.45f
    }

    private fun openInExternalBrowser(url: String) {
        val safeUrl = url.takeIf { it.startsWith("http://") || it.startsWith("https://") }
            ?: RouterNetworkHelper.DEFAULT_ROUTER_URL
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        } catch (_: Exception) {
        }
    }

    private fun updateGatewayFromNetwork() {
        val wifiNet = RouterNetworkHelper.findActiveWifiNetwork(connectivityManager, currentWifiNetwork)
        currentWifiNetwork = wifiNet
        activeGatewayIp = RouterNetworkHelper.resolveGatewayIp(connectivityManager, wifiNet)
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
                if (currentWifiNetwork == network) {
                    currentWifiNetwork = null
                }
                mainHandler.post {
                    if (!isActivityDestroyed) {
                        try {
                            connectivityManager.bindProcessToNetwork(null)
                        } catch (_: Exception) {
                        }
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
            override fun onAvailable(network: Network) {
                currentWifiNetwork = network
            }

            override fun onLost(network: Network) {
                if (currentWifiNetwork == network) {
                    currentWifiNetwork = null
                }
            }
        }
        wifiRequestCallback = reqCb
        try {
            connectivityManager.requestNetwork(wifiReq, reqCb)
        } catch (_: Exception) {
        }
    }

    private fun loadAmiriTypeface(): Typeface? {
        return try {
            resources.getFont(R.font.amiri)
        } catch (_: Exception) {
            null
        }
    }

    private fun loadTranslatorScript(): String {
        return try {
            assets.open("www/js/router-translator.js").bufferedReader(StandardCharsets.UTF_8).use {
                it.readText()
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            webView.onResume()
        }
        bindActiveWifiToProcess()
        updateGatewayFromNetwork()
    }

    override fun onPause() {
        if (::webView.isInitialized) {
            webView.onPause()
        }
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
        wifiNetworkCallback?.let {
            try {
                connectivityManager.unregisterNetworkCallback(it)
            } catch (_: Exception) {
            }
        }
        wifiRequestCallback?.let {
            try {
                connectivityManager.unregisterNetworkCallback(it)
            } catch (_: Exception) {
            }
        }
        try {
            connectivityManager.bindProcessToNetwork(null)
        } catch (_: Exception) {
        }
        if (::webView.isInitialized) {
            webView.destroy()
        }
        super.onDestroy()
    }

    companion object {
        private val COLOR_WHITE = Color.parseColor("#FFFFFF")
        private val COLOR_PRIMARY = Color.parseColor("#0052CC")
        private val COLOR_DARK_TEXT = Color.parseColor("#0F172A")
        private val COLOR_MUTED_TEXT = Color.parseColor("#334155")
        private val COLOR_SURFACE_LIGHT = Color.parseColor("#F1F5F9")
        private val COLOR_BORDER = Color.parseColor("#CBD5E1")
        private val COLOR_DIVIDER = Color.parseColor("#D8E2EF")
    }
}
