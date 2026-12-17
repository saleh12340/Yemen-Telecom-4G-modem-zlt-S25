package com.example

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URI
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class NetworkDiagnosticSnapshot(
    val wifiAvailable: Boolean,
    val wifiConnected: Boolean,
    val wifiBoundToProcess: Boolean,
    val routerRequestBoundToWifi: Boolean,
    val mobileDataAvailable: Boolean,
    val defaultActiveNetworkLabel: String,
    val localWifiIp: String,
    val detectedGatewayIp: String
)

data class RouterProbeResult(
    val reachable: Boolean,
    val url: String,
    val statusCode: Int,
    val latencyMs: Long,
    val errorMessage: String
)

/**
 * Pure helper functions for identifying the ZLT S25 Wi-Fi network, discovering the
 * local gateway without requesting location permissions, probing real reachability,
 * and managing HTTP/HTTPS fallback.
 */
object RouterNetworkHelper {

    const val DEFAULT_GATEWAY_IP = "192.168.0.1"
    const val DEFAULT_ROUTER_URL = "http://192.168.0.1/"
    private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")

    fun isPrivateLanIp(host: String?): Boolean {
        val clean = host?.trim().orEmpty()
        val match = IPV4_REGEX.matchEntire(clean) ?: return false
        val octets = match.groupValues.drop(1).map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val (a, b, _, _) = octets
        return a == 10 || (a == 172 && b in 16..31) || (a == 192 && b == 168)
    }

    fun isLocalRouterUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        return try {
            val uri = URI(url)
            val scheme = uri.scheme?.lowercase().orEmpty()
            val host = uri.host.orEmpty()
            (scheme == "http" || scheme == "https") && isPrivateLanIp(host)
        } catch (_: Exception) {
            false
        }
    }

    fun shouldProceedLocalSsl(url: String?): Boolean = isLocalRouterUrl(url)

    fun extractHost(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return try {
            URI(url).host.orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    fun extractScheme(url: String?): String {
        if (url.isNullOrBlank()) return ""
        return try {
            URI(url).scheme?.lowercase().orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    fun buildRouterUrl(scheme: String, host: String = DEFAULT_GATEWAY_IP, path: String = "/"): String {
        val cleanScheme = if (scheme.equals("https", ignoreCase = true)) "https" else "http"
        val cleanHost = if (isPrivateLanIp(host)) host.trim() else DEFAULT_GATEWAY_IP
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        return "$cleanScheme://$cleanHost$cleanPath"
    }

    fun buildAlternateSchemeUrl(currentUrl: String?, fallbackIp: String = DEFAULT_GATEWAY_IP): String {
        val currentScheme = extractScheme(currentUrl)
        val altScheme = if (currentScheme == "https") "http" else "https"
        val host = extractHost(currentUrl).takeIf { isPrivateLanIp(it) } ?: fallbackIp
        return buildRouterUrl(altScheme, host, "/")
    }

    fun findActiveWifiNetwork(cm: ConnectivityManager, preferredNet: Network? = null): Network? {
        if (preferredNet != null) {
            try {
                val caps = cm.getNetworkCapabilities(preferredNet)
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                    return preferredNet
                }
            } catch (_: Exception) {
            }
        }

        try {
            val active = cm.activeNetwork
            val activeCaps = active?.let { cm.getNetworkCapabilities(it) }
            if (activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                return active
            }
        } catch (_: Exception) {
        }

        return try {
            @Suppress("DEPRECATION")
            val all = cm.allNetworks
            var best: Network? = null
            var bestScore = -1
            for (net in all) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue
                var score = 1
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
                ) {
                    score += 10
                }
                val lp = cm.getLinkProperties(net)
                if (lp != null) {
                    if (lp.routes.any { it.isDefaultRoute && it.gateway is Inet4Address }) {
                        score += 20
                    }
                    if (lp.linkAddresses.any { it.address is Inet4Address && isPrivateLanIp(it.address.hostAddress) }) {
                        score += 10
                    }
                }
                if (score > bestScore) {
                    bestScore = score
                    best = net
                }
            }
            best
        } catch (_: Exception) {
            null
        }
    }

    fun resolveLocalWifiIp(cm: ConnectivityManager, wifiNetwork: Network?): String {
        if (wifiNetwork != null) {
            try {
                val lp = cm.getLinkProperties(wifiNetwork)
                if (lp != null) {
                    for (linkAddr in lp.linkAddresses) {
                        val addr = linkAddr.address
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress.orEmpty()
                            if (isPrivateLanIp(ip)) return ip
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return ""
    }

    fun resolveGatewayIp(cm: ConnectivityManager, wifiNetwork: Network?): String {
        if (wifiNetwork != null) {
            try {
                val lp = cm.getLinkProperties(wifiNetwork)
                if (lp != null) {
                    for (route in lp.routes) {
                        val gw = route.gateway
                        if (route.isDefaultRoute && gw is Inet4Address) {
                            val host = gw.hostAddress.orEmpty()
                            if (isPrivateLanIp(host)) return host
                        }
                    }
                    for (route in lp.routes) {
                        val gw = route.gateway
                        if (gw is Inet4Address) {
                            val host = gw.hostAddress.orEmpty()
                            if (isPrivateLanIp(host)) return host
                        }
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        val dhcpServer = lp.dhcpServerAddress?.hostAddress.orEmpty()
                        if (isPrivateLanIp(dhcpServer)) return dhcpServer
                    }
                    for (linkAddr in lp.linkAddresses) {
                        val addr = linkAddr.address
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress.orEmpty()
                            if (ip.startsWith("192.168.") || ip.startsWith("10.")) {
                                return ip.substringBeforeLast('.') + ".1"
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        // Deep fallback using wlan0 IPv4 interface without location permission
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            if (interfaces != null) {
                for (intf in interfaces) {
                    if (intf.isLoopback || !intf.isUp) continue
                    val name = intf.name?.lowercase().orEmpty()
                    if (!name.startsWith("wlan") && !name.startsWith("wifi") && !name.startsWith("ap")) continue
                    for (addr in intf.inetAddresses) {
                        if (addr is Inet4Address && !addr.isLoopbackAddress) {
                            val ip = addr.hostAddress.orEmpty()
                            if (isPrivateLanIp(ip) && (ip.startsWith("192.168.") || ip.startsWith("10."))) {
                                return ip.substringBeforeLast('.') + ".1"
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        return DEFAULT_GATEWAY_IP
    }

    fun hasMobileDataNetwork(cm: ConnectivityManager): Boolean {
        return try {
            @Suppress("DEPRECATION")
            val networks = cm.allNetworks
            networks.any { net ->
                val caps = cm.getNetworkCapabilities(net)
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            }
        } catch (_: Exception) {
            false
        }
    }

    fun describeDefaultActiveNetwork(cm: ConnectivityManager): String {
        return try {
            val active = cm.activeNetwork ?: return "غير متاح"
            val caps = cm.getNetworkCapabilities(active) ?: return "شبكة نشطة"
            when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) &&
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi + بيانات الهاتف"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "بيانات الهاتف (Cellular)"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "شبكة سلكية Ethernet"
                else -> "شبكة أخرى"
            }
        } catch (_: Exception) {
            "غير معروف"
        }
    }

    fun collectDiagnostics(
        cm: ConnectivityManager,
        preferredWifiNet: Network?
    ): NetworkDiagnosticSnapshot {
        val wifiNet = findActiveWifiNetwork(cm, preferredWifiNet)
        val boundNet = try {
            cm.boundNetworkForProcess
        } catch (_: Exception) {
            null
        }
        return NetworkDiagnosticSnapshot(
            wifiAvailable = wifiNet != null,
            wifiConnected = wifiNet != null,
            wifiBoundToProcess = wifiNet != null && boundNet == wifiNet,
            routerRequestBoundToWifi = wifiNet != null,
            mobileDataAvailable = hasMobileDataNetwork(cm),
            defaultActiveNetworkLabel = describeDefaultActiveNetwork(cm),
            localWifiIp = resolveLocalWifiIp(cm, wifiNet),
            detectedGatewayIp = resolveGatewayIp(cm, wifiNet)
        )
    }

    /**
     * Real reachability check over the Wi-Fi Network object (even while mobile data is enabled).
     * Never simulates results.
     */
    fun probeRouterReachability(
        wifiNetwork: Network?,
        gatewayIp: String,
        preferredScheme: String
    ): RouterProbeResult {
        val cleanIp = gatewayIp.takeIf { isPrivateLanIp(it) } ?: DEFAULT_GATEWAY_IP
        val schemesToTry = when (preferredScheme.lowercase()) {
            "http" -> listOf("http")
            "https" -> listOf("https")
            else -> listOf("http", "https")
        }

        var lastError = "تعذر الوصول"
        for (scheme in schemesToTry) {
            val targetUrl = buildRouterUrl(scheme, cleanIp, "/")
            val startedAt = System.currentTimeMillis()
            var conn: HttpURLConnection? = null
            try {
                // Quick TCP port check over explicit Wi-Fi socketFactory first
                val port = if (scheme == "https") 443 else 80
                val socket = wifiNetwork?.socketFactory?.createSocket() ?: Socket()
                socket.use { s ->
                    s.connect(InetSocketAddress(cleanIp, port), 2500)
                }

                val urlObj = URL(targetUrl)
                conn = (if (wifiNetwork != null) {
                    wifiNetwork.openConnection(urlObj)
                } else {
                    urlObj.openConnection()
                }) as HttpURLConnection

                conn.connectTimeout = 3000
                conn.readTimeout = 3000
                conn.instanceFollowRedirects = false
                conn.requestMethod = "GET"

                if (conn is HttpsURLConnection && shouldProceedLocalSsl(targetUrl)) {
                    val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
                        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                    })
                    val sslCtx = SSLContext.getInstance("TLS")
                    sslCtx.init(null, trustAll, SecureRandom())
                    conn.sslSocketFactory = sslCtx.socketFactory
                    conn.setHostnameVerifier { hostname, _ -> isPrivateLanIp(hostname) }
                }

                val code = conn.responseCode
                val latency = System.currentTimeMillis() - startedAt
                return RouterProbeResult(
                    reachable = true,
                    url = targetUrl,
                    statusCode = code,
                    latencyMs = latency,
                    errorMessage = ""
                )
            } catch (ex: Exception) {
                lastError = ex.localizedMessage ?: ex.javaClass.simpleName
            } finally {
                conn?.disconnect()
            }
        }

        return RouterProbeResult(
            reachable = false,
            url = buildRouterUrl(schemesToTry.first(), cleanIp, "/"),
            statusCode = 0,
            latencyMs = 0L,
            errorMessage = lastError
        )
    }
}
