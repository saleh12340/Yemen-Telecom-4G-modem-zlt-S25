package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Base64
import android.webkit.JavascriptInterface
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Restricted native bridge for local ZLT S25 router discovery, Wi-Fi-bound HTTP/HTTPS requests,
 * session cookie management, opt-in local certificate pinning, hashing, and encrypted profiles.
 */
class RouterNativeBridge(
    private val context: Context,
    private val credentialStore: SecureCredentialStore
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    private val verifiedRouterIps = ConcurrentHashMap.newKeySet<String>()
    private val sessionTrustedFingerprints = ConcurrentHashMap<String, String>()

    @Volatile
    private var callbackWifiNetwork: Network? = null
    @Volatile
    private var callbackDefaultNetwork: Network? = null
    @Volatile
    private var lastDiscoveredGateway: String = ""
    @Volatile
    private var lastDetectedLocalIp: String = ""

    fun onWifiNetworkAvailable(network: Network) {
        callbackWifiNetwork = network
    }

    fun onWifiNetworkLost(network: Network) {
        if (callbackWifiNetwork == network) {
            callbackWifiNetwork = null
        }
    }

    fun onDefaultNetworkChanged(network: Network?) {
        callbackDefaultNetwork = network
    }

    private val wifiTransport = object : RouterHttpClient.NetworkTransport {
        override fun openConnection(url: URL): RouterHttpClient.NetworkTransport.OpenResult {
            val wifiNet = findActiveWifiNetwork(url.host)
            return if (wifiNet != null) {
                RouterHttpClient.NetworkTransport.OpenResult(
                    wifiNet.openConnection(url) as HttpURLConnection,
                    "wifi_network_bound"
                )
            } else {
                RouterHttpClient.NetworkTransport.OpenResult(
                    url.openConnection() as HttpURLConnection,
                    "default_unbound"
                )
            }
        }

        override fun createSocket(host: String, port: Int, timeoutMs: Int): Socket {
            val wifiNet = findActiveWifiNetwork(host)
            val sock = Socket()
            var boundToWifi = false

            if (wifiNet != null) {
                try {
                    wifiNet.bindSocket(sock)
                    boundToWifi = true
                } catch (_: Exception) {
                }
            }

            if (!boundToWifi) {
                val bindIp = lastDetectedLocalIp.takeIf { isPrivateLanIp(it) }
                if (bindIp != null) {
                    try {
                        sock.bind(InetSocketAddress(bindIp, 0))
                    } catch (_: Exception) {
                    }
                }
            }

            sock.soTimeout = timeoutMs
            sock.connect(InetSocketAddress(host, port), timeoutMs)
            return sock
        }

        override fun supportsFallbackRetry(): Boolean = findActiveWifiNetwork() != null || lastDetectedLocalIp.isNotEmpty()

        override fun openFallbackConnection(url: URL): RouterHttpClient.NetworkTransport.OpenResult {
            val wifiNet = findActiveWifiNetwork(url.host)
            return if (wifiNet != null) {
                RouterHttpClient.NetworkTransport.OpenResult(
                    wifiNet.openConnection(url) as HttpURLConnection,
                    "wifi_network_fallback"
                )
            } else {
                RouterHttpClient.NetworkTransport.OpenResult(
                    url.openConnection() as HttpURLConnection,
                    "default_fallback"
                )
            }
        }
    }

    private val httpClient = RouterHttpClient(
        transport = wifiTransport,
        hostValidator = { ip -> isPrivateLanIp(ip) },
        trustedFingerprintProvider = { ip ->
            sessionTrustedFingerprints[ip] ?: credentialStore.getTrustedCertFingerprint(ip)
        }
    )

    @JavascriptInterface
    fun getAppInfo(): String {
        return JSONObject().apply {
            put("packageName", context.packageName)
            put("versionName", BuildConfig.VERSION_NAME)
            put("versionCode", BuildConfig.VERSION_CODE)
            put("androidSdk", Build.VERSION.SDK_INT)
            put("deviceModel", Build.MODEL ?: "Android")
        }.toString()
    }

    @JavascriptInterface
    fun getNetworkInfo(): String {
        val result = JSONObject()
        try {
            val activeNet = connectivityManager.activeNetwork
            val activeCaps = activeNet?.let { connectivityManager.getNetworkCapabilities(it) }

            val defaultActiveNetwork = when {
                activeCaps == null -> "none"
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                else -> "other"
            }

            var mobileDataAvailable = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
            if (!mobileDataAvailable) {
                @Suppress("DEPRECATION")
                val allNets = connectivityManager.allNetworks
                for (net in allNets) {
                    val caps = connectivityManager.getNetworkCapabilities(net) ?: continue
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                        mobileDataAvailable = true
                        break
                    }
                }
            }

            val wifiNetwork = findActiveWifiNetwork()
            var gatewayIp = ""
            var localIp = ""

            val wifiLinkProps = wifiNetwork?.let { connectivityManager.getLinkProperties(it) }
            if (wifiLinkProps != null) {
                for (route in wifiLinkProps.routes) {
                    val gw = route.gateway
                    if (route.isDefaultRoute && gw is Inet4Address) {
                        val host = gw.hostAddress ?: ""
                        if (isPrivateLanIp(host)) {
                            gatewayIp = host
                            break
                        }
                    }
                }
                if (gatewayIp.isEmpty()) {
                    for (route in wifiLinkProps.routes) {
                        val gw = route.gateway
                        if (gw is Inet4Address) {
                            val host = gw.hostAddress ?: ""
                            if (isPrivateLanIp(host)) {
                                gatewayIp = host
                                break
                            }
                        }
                    }
                }
                for (linkAddr in wifiLinkProps.linkAddresses) {
                    val addr = linkAddr.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        localIp = addr.hostAddress ?: ""
                        break
                    }
                }
                if (gatewayIp.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    try {
                        val dhcpServer = wifiLinkProps.dhcpServerAddress?.hostAddress ?: ""
                        if (isPrivateLanIp(dhcpServer)) {
                            gatewayIp = dhcpServer
                        }
                    } catch (_: Exception) {
                    }
                }
            }

            // Inspect DHCP info as secondary source
            try {
                @Suppress("DEPRECATION")
                val dhcp = wifiManager.dhcpInfo
                if (dhcp != null) {
                    if (gatewayIp.isEmpty() && dhcp.gateway != 0) {
                        val candidate = intToIpv4(dhcp.gateway)
                        if (isPrivateLanIp(candidate)) {
                            gatewayIp = candidate
                        }
                    }
                    if (localIp.isEmpty() && dhcp.ipAddress != 0) {
                        val candidate = intToIpv4(dhcp.ipAddress)
                        if (isPrivateLanIp(candidate)) {
                            localIp = candidate
                        }
                    }
                    if (gatewayIp.isEmpty() && dhcp.serverAddress != 0) {
                        val candidate = intToIpv4(dhcp.serverAddress)
                        if (isPrivateLanIp(candidate)) {
                            gatewayIp = candidate
                        }
                    }
                }
            } catch (_: Exception) {
            }

            // Inspect connectionInfo for SSID and IP
            val ssid = resolveWifiSsid()
            try {
                @Suppress("DEPRECATION")
                val cInfo = wifiManager.connectionInfo
                if (cInfo != null && cInfo.ipAddress != 0 && localIp.isEmpty()) {
                    val candidate = intToIpv4(cInfo.ipAddress)
                    if (isPrivateLanIp(candidate)) {
                        localIp = candidate
                    }
                }
            } catch (_: Exception) {
            }

            // Inspect Linux NetworkInterface as deep fallback for wlan0 IP
            val (intfIp, isWlan) = findLocalPrivateLanIpAndType()
            if (localIp.isEmpty() && intfIp.isNotEmpty()) {
                localIp = intfIp
            }

            if (localIp.isNotEmpty()) {
                lastDetectedLocalIp = localIp
            }

            if (gatewayIp.isNotEmpty()) {
                lastDiscoveredGateway = gatewayIp
                verifiedRouterIps.add(gatewayIp)
            }

            val wifiConnected = wifiNetwork != null || localIp.isNotEmpty() || (ssid.isNotEmpty() && ssid != "<unknown ssid>") || isWlan
            val wifiNetworkAvailable = wifiConnected || callbackWifiNetwork != null
            val routerWifiNetworkSelected = wifiNetwork != null

            val bindingStatus = when {
                routerWifiNetworkSelected -> "wifi_network_bound"
                localIp.isNotEmpty() -> "interface_socket_bound"
                else -> "default_unbound"
            }

            val suggestedGateway = when {
                gatewayIp.isNotEmpty() -> gatewayIp
                localIp.startsWith("192.168.") -> localIp.substringBeforeLast('.') + ".1"
                localIp.startsWith("10.") -> localIp.substringBeforeLast('.') + ".1"
                wifiConnected -> "192.168.0.1"
                else -> "192.168.0.1"
            }

            val targetGateway = if (gatewayIp.isNotEmpty()) gatewayIp else suggestedGateway
            val reachable = if (targetGateway.isNotEmpty()) {
                verifiedRouterIps.contains(targetGateway) || quickSocketCheck(targetGateway, wifiNetwork, 250)
            } else {
                false
            }

            val locationGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            // Explicit separate diagnostic reporting fields:
            result.put("wifiNetworkAvailable", wifiNetworkAvailable)
            result.put("wifiConnected", wifiConnected)
            result.put("mobileDataAvailable", mobileDataAvailable)
            result.put("defaultActiveNetwork", defaultActiveNetwork)
            result.put("routerWifiNetworkSelected", routerWifiNetworkSelected)
            result.put("routerRequestNetworkBindingStatus", bindingStatus)
            result.put("routerGateway", targetGateway)
            result.put("localRouterReachability", reachable)

            // Backward compatibility fields for frontend UI:
            result.put("connectedToWifi", wifiConnected)
            result.put("hasInternetCapability", activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
            result.put("hasCellularData", mobileDataAvailable)
            result.put("wifiNetworkBound", routerWifiNetworkSelected)
            result.put("localIp", localIp)
            result.put("gatewayIp", gatewayIp)
            result.put("suggestedGateway", suggestedGateway)
            result.put("ssid", ssid)
            result.put("locationPermissionGranted", locationGranted)
        } catch (e: Exception) {
            result.put("connectedToWifi", false)
            result.put("wifiNetworkAvailable", false)
            result.put("wifiConnected", false)
            result.put("error", e.message ?: "Network inspection failed")
        }
        return result.toString()
    }

    @JavascriptInterface
    fun probeRouter(ip: String): String {
        val cleanIp = ip.trim()
        val probe = httpClient.probeRouter(cleanIp)
        if (probe.reachable) {
            verifiedRouterIps.add(cleanIp)
        }
        return probeToJson(probe).toString()
    }

    @JavascriptInterface
    fun trustRouterCertificate(ip: String, fingerprintSha256: String): Boolean {
        val cleanIp = ip.trim()
        val cleanFp = fingerprintSha256.trim().uppercase()
        if (!isPrivateLanIp(cleanIp)) return false
        if (!SHA256_FINGERPRINT_REGEX.matches(cleanFp)) return false
        sessionTrustedFingerprints[cleanIp] = cleanFp
        verifiedRouterIps.add(cleanIp)
        credentialStore.saveTrustedCertFingerprint(cleanIp, cleanFp)
        return true
    }

    @JavascriptInterface
    fun clearTrustedRouterCertificate(ip: String): Boolean {
        val cleanIp = ip.trim()
        sessionTrustedFingerprints.remove(cleanIp)
        return credentialStore.clearTrustedCertFingerprint(cleanIp)
    }

    @JavascriptInterface
    fun setRouterPort(ip: String, port: Int): Boolean {
        val cleanIp = ip.trim()
        if (!isPrivateLanIp(cleanIp)) return false
        httpClient.setRouterPort(cleanIp, port)
        return true
    }

    @JavascriptInterface
    fun requestRouter(
        method: String,
        ip: String,
        scheme: String,
        path: String,
        body: String?,
        headersJson: String?
    ): String {
        val cleanIp = ip.trim()
        val cleanScheme = scheme.trim().lowercase()
        val cleanMethod = method.trim().uppercase()

        if (!isPrivateLanIp(cleanIp)) {
            return errorJson(400, "INVALID_IP", "عنوان الراوتر خارج نطاق الشبكة المحلية المسموح به")
        }
        if (!isVerifiedRouterTarget(cleanIp)) {
            val probe = httpClient.probeRouter(cleanIp)
            if (!probe.reachable) {
                val code = probe.errorCode.ifEmpty { "UNVERIFIED_ROUTER" }
                val msg = probe.error.ifEmpty {
                    "العنوان $cleanIp غير مُتحقق كبوابة راوتر ZLT S25 على هذه الشبكة"
                }
                return errorJson(403, code, msg)
            }
            verifiedRouterIps.add(cleanIp)
        }
        if (cleanScheme != "http" && cleanScheme != "https") {
            return errorJson(400, "INVALID_SCHEME", "بروتوكول الاتصال غير مدعوم")
        }
        if (cleanMethod != "GET" && cleanMethod != "POST") {
            return errorJson(400, "INVALID_METHOD", "نوع الطلب غير مدعوم")
        }
        if (!path.startsWith("/") || path.contains("..") || path.contains("\r") || path.contains("\n")) {
            return errorJson(400, "INVALID_PATH", "مسار الطلب غير صالح")
        }

        val headerMap = mutableMapOf<String, String>()
        if (!headersJson.isNullOrBlank()) {
            try {
                val obj = JSONObject(headersJson)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next().replace(Regex("[\\r\\n:]"), "")
                    val value = obj.optString(key).replace(Regex("[\\r\\n]"), "")
                    if (key.isNotBlank()) headerMap[key] = value
                }
            } catch (_: Exception) {
            }
        }
        if (!headerMap.containsKey("Referer")) {
            headerMap["Referer"] = "$cleanScheme://$cleanIp/index.html"
        }
        if (!headerMap.containsKey("Origin")) {
            headerMap["Origin"] = "$cleanScheme://$cleanIp"
        }
        if (!headerMap.containsKey("X-Requested-With")) {
            headerMap["X-Requested-With"] = "XMLHttpRequest"
        }

        val res = httpClient.executeHttp(
            method = cleanMethod,
            ip = cleanIp,
            scheme = cleanScheme,
            path = path,
            body = body,
            headers = headerMap,
            connectTimeoutMs = 5000,
            readTimeoutMs = 8000
        )
        return httpResultToJson(res).toString()
    }

    @JavascriptInterface
    fun clearSessionCookies(ip: String) {
        httpClient.clearSessionCookies(ip)
    }

    @JavascriptInterface
    fun sha256Hex(input: String): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val hash = digest.digest(input.toByteArray(StandardCharsets.UTF_8))
            hash.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }

    @JavascriptInterface
    fun md5Hex(input: String): String {
        return try {
            val digest = MessageDigest.getInstance("MD5")
            val hash = digest.digest(input.toByteArray(StandardCharsets.UTF_8))
            hash.joinToString("") { "%02x".format(it) }
        } catch (_: Exception) {
            ""
        }
    }

    @JavascriptInterface
    fun base64Encode(input: String): String {
        return try {
            Base64.encodeToString(input.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
        } catch (_: Exception) {
            ""
        }
    }

    @JavascriptInterface
    fun saveProfile(
        ip: String,
        scheme: String,
        username: String,
        password: String,
        ssidHint: String,
        rememberPassword: Boolean
    ): Boolean {
        val cleanIp = ip.trim()
        if (!isPrivateLanIp(cleanIp)) return false
        verifiedRouterIps.add(cleanIp)
        return credentialStore.saveProfile(
            ip = cleanIp,
            scheme = if (scheme == "https") "https" else "http",
            username = username.trim(),
            password = password,
            ssidHint = ssidHint.trim(),
            rememberPassword = rememberPassword
        )
    }

    @JavascriptInterface
    fun getSavedProfiles(): String {
        return credentialStore.getProfiles().toString()
    }

    @JavascriptInterface
    fun getActiveProfile(): String {
        return credentialStore.getActiveProfile()?.toString() ?: ""
    }

    @JavascriptInterface
    fun deleteProfile(ip: String): Boolean {
        return credentialStore.deleteProfile(ip.trim())
    }

    @JavascriptInterface
    fun exportBackupText(filename: String, content: String): String {
        return try {
            val safeName = filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val backupsDir = File(context.filesDir, "backups").apply { mkdirs() }
            val file = File(backupsDir, safeName)
            file.writeText(content, StandardCharsets.UTF_8)

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_SUBJECT, safeName)
                putExtra(Intent.EXTRA_TEXT, content)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            val chooser = Intent.createChooser(shareIntent, "حفظ نسخة إعدادات ZLT S25").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)

            JSONObject().apply {
                put("ok", true)
                put("path", file.absolutePath)
                put("fileName", safeName)
            }.toString()
        } catch (e: Exception) {
            JSONObject().apply {
                put("ok", false)
                put("error", e.message ?: "فشل تصدير النسخة الاحتياطية")
            }.toString()
        }
    }

    private fun httpResultToJson(res: RouterHttpClient.HttpResult): JSONObject {
        return JSONObject().apply {
            put("ok", res.ok)
            put("status", res.status)
            put("body", res.body)
            if (res.location.isNotEmpty()) put("location", res.location)
            if (res.errorCode.isNotEmpty()) put("errorCode", res.errorCode)
            if (res.error.isNotEmpty()) put("error", res.error)
            if (res.effectiveScheme.isNotEmpty()) put("effectiveScheme", res.effectiveScheme)
            put("effectivePort", res.effectivePort)
            if (res.effectivePath.isNotEmpty()) put("effectivePath", res.effectivePath)
            put("redirected", res.redirected)
            put("redirectChain", JSONArray(res.redirectChain))
            put("transportUsed", res.transportUsed)
            if (res.authRequired) put("authRequired", true)
            if (res.certFingerprint.isNotEmpty()) put("certFingerprint", res.certFingerprint)
            if (res.certSubject.isNotEmpty()) put("certSubject", res.certSubject)
            if (res.certIssuer.isNotEmpty()) put("certIssuer", res.certIssuer)
        }
    }

    private fun probeToJson(p: RouterHttpClient.ProbeResult): JSONObject {
        return JSONObject().apply {
            put("reachable", p.reachable)
            put("scheme", p.scheme)
            put("port", p.port)
            put("effectivePath", p.effectivePath)
            put("redirected", p.redirected)
            put("redirectChain", JSONArray(p.redirectChain))
            if (p.apiType.isNotEmpty()) put("apiType", p.apiType)
            if (p.apiEndpointGet.isNotEmpty()) put("apiEndpointGet", p.apiEndpointGet)
            if (p.apiEndpointPost.isNotEmpty()) put("apiEndpointPost", p.apiEndpointPost)
            put("status", p.status)
            put("httpStatus", p.httpStatus)
            put("apiHttpStatus", p.apiHttpStatus)
            put("isRouterPage", p.isRouterPage)
            if (p.htmlTitle.isNotEmpty()) put("htmlTitle", p.htmlTitle)
            put("detectedHints", JSONArray(p.detectedHints))
            put("loginHints", JSONArray(p.loginHints))
            if (p.loginSnippet.isNotEmpty()) put("loginSnippet", p.loginSnippet)
            if (p.authRequired) put("authRequired", true)
            if (p.sslSelfSigned) put("sslSelfSigned", true)
            if (p.sslCertMismatch) put("sslCertMismatch", true)
            if (p.certFingerprint.isNotEmpty()) put("certFingerprint", p.certFingerprint)
            if (p.certSubject.isNotEmpty()) put("certSubject", p.certSubject)
            if (p.certIssuer.isNotEmpty()) put("certIssuer", p.certIssuer)
            if (p.firmwareData.isNotEmpty()) put("firmwareData", p.firmwareData)
            put("transportUsed", p.transportUsed)
            if (p.errorCode.isNotEmpty()) put("errorCode", p.errorCode)
            if (p.error.isNotEmpty()) put("error", p.error)
        }
    }

    private fun isVerifiedRouterTarget(ip: String): Boolean {
        if (ip == lastDiscoveredGateway || verifiedRouterIps.contains(ip)) return true
        val profiles = credentialStore.getProfiles()
        for (i in 0 until profiles.length()) {
            if (profiles.optJSONObject(i)?.optString("ip") == ip) {
                verifiedRouterIps.add(ip)
                return true
            }
        }
        return false
    }

    private fun findActiveWifiNetwork(targetIp: String? = null): Network? {
        val cbNet = callbackWifiNetwork
        if (cbNet != null) {
            val caps = connectivityManager.getNetworkCapabilities(cbNet)
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                if (targetIp.isNullOrBlank()) return cbNet
                val linkProps = connectivityManager.getLinkProperties(cbNet)
                val matchesTarget = linkProps?.routes?.any {
                    it.gateway is Inet4Address && (it.gateway as Inet4Address).hostAddress == targetIp
                } == true
                if (matchesTarget) return cbNet
            }
        }

        @Suppress("DEPRECATION")
        val all = connectivityManager.allNetworks
        var bestNetwork: Network? = null
        var bestScore = -1

        for (net in all) {
            val caps = connectivityManager.getNetworkCapabilities(net) ?: continue
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue

            var score = 1
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
            ) {
                score += 10
            }

            val linkProps = connectivityManager.getLinkProperties(net)
            if (linkProps != null) {
                for (route in linkProps.routes) {
                    val gw = route.gateway
                    if (gw is Inet4Address) {
                        val host = gw.hostAddress ?: ""
                        if (!targetIp.isNullOrBlank() && host == targetIp) {
                            score += 50
                        } else if (isPrivateLanIp(host)) {
                            score += 5
                        }
                    }
                }
                for (linkAddr in linkProps.linkAddresses) {
                    val addr = linkAddr.address
                    if (addr is Inet4Address && isPrivateLanIp(addr.hostAddress ?: "")) {
                        score += 10
                    }
                }
            }

            if (score > bestScore) {
                bestScore = score
                bestNetwork = net
            }
        }

        if (bestNetwork != null) return bestNetwork

        if (cbNet != null) {
            val caps = connectivityManager.getNetworkCapabilities(cbNet)
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                return cbNet
            }
        }

        val activeNet = connectivityManager.activeNetwork
        if (activeNet != null) {
            val caps = connectivityManager.getNetworkCapabilities(activeNet)
            if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true) {
                return activeNet
            }
        }

        return null
    }

    private fun quickSocketCheck(ip: String, network: Network?, timeoutMs: Int): Boolean {
        if (!isPrivateLanIp(ip)) return false
        val ports = listOf(80, 443)
        for (p in ports) {
            var sock: Socket? = null
            try {
                sock = Socket()
                if (network != null) {
                    try { network.bindSocket(sock) } catch (_: Exception) {}
                } else if (lastDetectedLocalIp.isNotEmpty() && isPrivateLanIp(lastDetectedLocalIp)) {
                    try { sock.bind(InetSocketAddress(lastDetectedLocalIp, 0)) } catch (_: Exception) {}
                }
                sock.soTimeout = timeoutMs
                sock.connect(InetSocketAddress(ip, p), timeoutMs)
                verifiedRouterIps.add(ip)
                return true
            } catch (_: Exception) {
            } finally {
                try { sock?.close() } catch (_: Exception) {}
            }
        }
        return false
    }

    private fun findLocalPrivateLanIpAndType(): Pair<String, Boolean> {
        return try {
            val interfaces = java.net.NetworkInterface.getNetworkInterfaces() ?: return Pair("", false)
            var foundIp = ""
            var isWlan = false
            for (intf in interfaces) {
                if (intf.isLoopback || !intf.isUp) continue
                val name = intf.name?.lowercase() ?: ""
                val ifaceIsWlan = name.startsWith("wlan") || name.startsWith("ap") || name.startsWith("wifi") || name.startsWith("p2p")
                for (addr in intf.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val host = addr.hostAddress ?: ""
                        if (isPrivateLanIp(host)) {
                            if (ifaceIsWlan) {
                                return Pair(host, true)
                            }
                            if (foundIp.isEmpty()) {
                                foundIp = host
                                isWlan = ifaceIsWlan
                            }
                        }
                    }
                }
            }
            Pair(foundIp, isWlan)
        } catch (_: Exception) {
            Pair("", false)
        }
    }

    private fun resolveWifiSsid(): String {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) return ""
        return try {
            @Suppress("DEPRECATION")
            val info = wifiManager.connectionInfo
            val raw = info?.ssid ?: ""
            if (raw == "<unknown ssid>") "" else raw.trim('"')
        } catch (_: Exception) {
            ""
        }
    }

    private fun errorJson(status: Int, code: String, message: String): String {
        return JSONObject().apply {
            put("ok", false)
            put("status", status)
            put("errorCode", code)
            put("error", message)
        }.toString()
    }

    companion object {
        private val IPV4_REGEX = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$")
        private val SHA256_FINGERPRINT_REGEX = Regex("^([0-9A-F]{2}:){31}[0-9A-F]{2}$")

        fun isPrivateLanIp(ip: String): Boolean {
            val match = IPV4_REGEX.matchEntire(ip.trim()) ?: return false
            val octets = match.groupValues.drop(1).map { it.toIntOrNull() ?: return false }
            if (octets.any { it !in 0..255 }) return false
            val (a, b, _, _) = octets
            return when {
                a == 10 -> true
                a == 172 && b in 16..31 -> true
                a == 192 && b == 168 -> true
                else -> false
            }
        }

        fun intToIpv4(addr: Int): String {
            return "${addr and 0xFF}.${(addr shr 8) and 0xFF}.${(addr shr 16) and 0xFF}.${(addr shr 24) and 0xFF}"
        }
    }
}
