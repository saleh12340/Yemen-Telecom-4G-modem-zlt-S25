package com.example

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : ComponentActivity() {
    private lateinit var webView: WebView
    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var nativeBridge: RouterNativeBridge

    private val mainHandler = Handler(Looper.getMainLooper())
    private var isActivityDestroyed = false
    private val pendingNetworkNotifyRunnable = Runnable {
        if (!isActivityDestroyed && ::webView.isInitialized) {
            try {
                webView.evaluateJavascript("window.onNetworkStateChanged && window.onNetworkStateChanged()", null)
            } catch (_: Exception) {
            }
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        notifyJsNetworkChanged()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val credentialStore = SecureCredentialStore(applicationContext)
        nativeBridge = RouterNativeBridge(applicationContext, credentialStore)

        registerWifiNetworkCallback()
        checkAndRequestPermissions()

        webView = WebView(this).apply {
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                cacheMode = WebSettings.LOAD_DEFAULT
                setSupportZoom(false)
                builtInZoomControls = false
                displayZoomControls = false
                loadWithOverviewMode = true
                useWideViewPort = true
            }

            val currentWebView = this
            try {
                CookieManager.getInstance().apply {
                    setAcceptCookie(true)
                    setAcceptThirdPartyCookies(currentWebView, true)
                }
            } catch (_: Exception) {
            }

            addJavascriptInterface(nativeBridge, "AndroidRouterBridge")

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val url = request?.url?.toString() ?: return true
                    // Strictly confine WebView navigation to bundled local assets
                    return !url.startsWith("file:///android_asset/www/")
                }

                override fun onReceivedSslError(
                    view: WebView?,
                    handler: SslErrorHandler?,
                    error: SslError?
                ) {
                    // Never bypass TLS verification silently in WebView
                    handler?.cancel()
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    super.onReceivedError(view, request, error)
                    if (request?.isForMainFrame == true && !isActivityDestroyed) {
                        val msg = (error?.description?.toString() ?: "تعذر تحميل واجهة التطبيق")
                            .replace("'", "\\'")
                        mainHandler.post {
                            if (!isActivityDestroyed && ::webView.isInitialized) {
                                webView.evaluateJavascript(
                                    "window.onWebViewLoadError && window.onWebViewLoadError('$msg')",
                                    null
                                )
                            }
                        }
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?
                ) {
                    super.onReceivedHttpError(view, request, errorResponse)
                }

                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    if (!isActivityDestroyed && ::webView.isInitialized) {
                        mainHandler.post {
                            if (!isActivityDestroyed) {
                                recreate()
                            }
                        }
                    }
                    return true
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    registerWifiNetworkCallback()
                }
            }

            loadUrl("file:///android_asset/www/index.html")
        }

        val rootContainer = android.widget.FrameLayout(this).apply {
            setBackgroundColor(android.graphics.Color.parseColor("#004FC6"))
            addView(
                webView,
                android.widget.FrameLayout.LayoutParams(
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                    android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

        ViewCompat.setOnApplyWindowInsetsListener(rootContainer) { view, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val imeInsets = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            val bottomPadding = maxOf(systemBars.bottom, imeInsets.bottom)
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, bottomPadding)
            WindowInsetsCompat.CONSUMED
        }

        setContentView(rootContainer)

        // Delegate hardware back button to the HTML SPA first (modals / sub-screens -> Home -> exit)
        onBackPressedDispatcher.addCallback(this) {
            if (!::webView.isInitialized || isActivityDestroyed) {
                finish()
                return@addCallback
            }
            webView.evaluateJavascript(
                "(function(){ return typeof window.handleNativeBack === 'function' ? window.handleNativeBack() : false; })()"
            ) { result ->
                if (result != "true" && !isActivityDestroyed) {
                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        finish()
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            webView.onResume()
            notifyJsNetworkChanged()
        }
    }

    override fun onPause() {
        if (::webView.isInitialized) {
            webView.onPause()
        }
        try {
            CookieManager.getInstance().flush()
        } catch (_: Exception) {
        }
        super.onPause()
    }

    private var wifiNetworkCallback: ConnectivityManager.NetworkCallback? = null
    private var wifiRequestCallback: ConnectivityManager.NetworkCallback? = null
    private var defaultNetworkCallback: ConnectivityManager.NetworkCallback? = null

    override fun onDestroy() {
        isActivityDestroyed = true
        mainHandler.removeCallbacks(pendingNetworkNotifyRunnable)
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
        defaultNetworkCallback?.let {
            try {
                connectivityManager.unregisterNetworkCallback(it)
            } catch (_: Exception) {
            }
        }
        if (::webView.isInitialized) {
            webView.removeJavascriptInterface("AndroidRouterBridge")
            webView.destroy()
        }
        super.onDestroy()
    }

    private fun registerWifiNetworkCallback() {
        if (wifiNetworkCallback != null) return

        val wifiRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        val wifiCb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (::nativeBridge.isInitialized) {
                    nativeBridge.onWifiNetworkAvailable(network)
                }
                notifyJsNetworkChanged()
            }

            override fun onLost(network: Network) {
                if (::nativeBridge.isInitialized) {
                    nativeBridge.onWifiNetworkLost(network)
                }
                notifyJsNetworkChanged()
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                if (networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                    if (::nativeBridge.isInitialized) {
                        nativeBridge.onWifiNetworkAvailable(network)
                    }
                    notifyJsNetworkChanged()
                }
            }
        }
        wifiNetworkCallback = wifiCb
        try {
            connectivityManager.registerNetworkCallback(wifiRequest, wifiCb)
        } catch (_: Exception) {
        }

        // Active requestNetwork to retain Wi-Fi link when mobile data is primary
        val reqCb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (::nativeBridge.isInitialized) {
                    nativeBridge.onWifiNetworkAvailable(network)
                }
                notifyJsNetworkChanged()
            }

            override fun onLost(network: Network) {
                if (::nativeBridge.isInitialized) {
                    nativeBridge.onWifiNetworkLost(network)
                }
                notifyJsNetworkChanged()
            }
        }
        wifiRequestCallback = reqCb
        try {
            connectivityManager.requestNetwork(wifiRequest, reqCb)
        } catch (_: Exception) {
        }

        // Track default active network without altering device defaults
        try {
            val defCb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (::nativeBridge.isInitialized) {
                        nativeBridge.onDefaultNetworkChanged(network)
                    }
                    notifyJsNetworkChanged()
                }

                override fun onLost(network: Network) {
                    if (::nativeBridge.isInitialized) {
                        nativeBridge.onDefaultNetworkChanged(null)
                    }
                    notifyJsNetworkChanged()
                }
            }
            defaultNetworkCallback = defCb
            connectivityManager.registerDefaultNetworkCallback(defCb)
        } catch (_: Exception) {
        }
    }

    private fun notifyJsNetworkChanged() {
        if (isActivityDestroyed || !::webView.isInitialized) return
        mainHandler.removeCallbacks(pendingNetworkNotifyRunnable)
        mainHandler.postDelayed(pendingNetworkNotifyRunnable, 350L)
    }

    private fun checkAndRequestPermissions() {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            permissions.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val needed = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (needed.isNotEmpty()) {
            requestPermissionLauncher.launch(needed.toTypedArray())
        }
    }
}
