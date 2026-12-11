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
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection

/**
 * Restricted native bridge for local ZLT S25 router discovery, Wi-Fi-bound HTTP requests,
 * session cookie management, cryptographic hashing, and encrypted credential persistence.
 *
 * Security guarantees:
 * - Strictly restricts network calls to RFC1918 private LAN IPv4 addresses.
 * - Never logs credentials, passwords, or session cookies.
 * - Binds router requests to the active Wi-Fi Network on Android 8+ to prevent cellular routing issues.
 */
class RouterNativeBridge(
    private val context: Context,
    private val credentialStore: SecureCredentialStore
) {
    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val wifiManager =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    // In-memory cookie jar keyed by router IP; never persisted to disk or localStorage.
    private val cookieJar = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()
    // Verified router endpoints (discovered Wi-Fi default gateway or probeRouter-confirmed ZLT/router UI).
    private val verifiedRouterIps = ConcurrentHashMap.newKeySet<String>()
    @Volatile
    private var lastDiscoveredGateway: String = ""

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
            val wifiNetwork = findActiveWifiNetwork()
            val activeNetwork = connectivityManager.activeNetwork
            val targetNetwork = wifiNetwork ?: activeNetwork

            val caps = targetNetwork?.let { connectivityManager.getNetworkCapabilities(it) }
            val isWifi = wifiNetwork != null ||
                (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true)
            val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true

            val linkProps = targetNetwork?.let { connectivityManager.getLinkProperties(it) }
            var gatewayIp = ""
            var localIp = ""

            if (linkProps != null) {
                for (route in linkProps.routes) {
                    val gw = route.gateway
                    if (route.isDefaultRoute && gw is Inet4Address) {
                        val host = gw.hostAddress ?: ""
                        if (isPrivateLanIp(host)) {
                            gatewayIp = host
                            break
                        }
                    }
                }
                for (linkAddr in linkProps.linkAddresses) {
                    val addr = linkAddr.address
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        localIp = addr.hostAddress ?: ""
                        break
                    }
                }
            }

            if (gatewayIp.isEmpty() && isWifi) {
                @Suppress("DEPRECATION")
                val dhcpGateway = wifiManager.dhcpInfo?.gateway ?: 0
                if (dhcpGateway != 0) {
                    val candidate = intToIpv4(dhcpGateway)
                    if (isPrivateLanIp(candidate)) {
                        gatewayIp = candidate
                    }
                }
            }

            if (gatewayIp.isNotEmpty()) {
                lastDiscoveredGateway = gatewayIp
                verifiedRouterIps.add(gatewayIp)
            }

            // Fallback heuristic from local IP subnet (e.g. 192.168.0.x -> 192.168.0.1)
            val suggestedGateway = when {
                gatewayIp.isNotEmpty() -> gatewayIp
                localIp.startsWith("192.168.") -> localIp.substringBeforeLast('.') + ".1"
                else -> ""
            }

            val ssid = resolveWifiSsid()
            val locationGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

            result.put("connectedToWifi", isWifi)
            result.put("hasInternetCapability", hasInternet)
            result.put("localIp", localIp)
            result.put("gatewayIp", gatewayIp)
            result.put("suggestedGateway", suggestedGateway)
            result.put("ssid", ssid)
            result.put("locationPermissionGranted", locationGranted)
        } catch (e: Exception) {
            result.put("connectedToWifi", false)
            result.put("error", e.message ?: "Network inspection failed")
        }
        return result.toString()
    }

    @JavascriptInterface
    fun probeRouter(ip: String): String {
        val cleanIp = ip.trim()
        if (!isPrivateLanIp(cleanIp)) {
            return JSONObject().apply {
                put("reachable", false)
                put("error", "عنوان IP غير صالح. يجب أن يكون عنوان شبكة محلية خاص (مثل 192.168.0.1)")
            }.toString()
        }

        val wifiNet = findActiveWifiNetwork()
        // Try HTTP first (standard for ZLT S25 local gateway), then HTTPS
        val schemes = listOf("http", "https")
        for (scheme in schemes) {
            val probeApi = executeHttp(
                method = "GET",
                ip = cleanIp,
                scheme = scheme,
                path = "/goform/goform_get_cmd_process?isTest=false&cmd=wa_inner_version,cr_version,hardware_version,model_name&multi_data=1",
                body = null,
                headers = mapOf(
                    "Referer" to "$scheme://$cleanIp/index.html",
                    "X-Requested-With" to "XMLHttpRequest"
                ),
                network = wifiNet,
                connectTimeoutMs = 2500,
                readTimeoutMs = 3000
            )
            if (probeApi.optBoolean("ok") || probeApi.optInt("status", 0) in 200..499) {
                val respBody = probeApi.optString("body", "")
                val isZltGoform = respBody.contains("wa_inner_version") ||
                    respBody.contains("cr_version") ||
                    respBody.trim().startsWith("{")
                if (isZltGoform) {
                    verifiedRouterIps.add(cleanIp)
                    return JSONObject().apply {
                        put("reachable", true)
                        put("scheme", scheme)
                        put("apiType", "zlt_goform")
                        put("status", probeApi.optInt("status"))
                        put("firmwareData", respBody)
                    }.toString()
                }
            }

            // Probe root login page as secondary check
            val probeRoot = executeHttp(
                method = "GET",
                ip = cleanIp,
                scheme = scheme,
                path = "/",
                body = null,
                headers = emptyMap(),
                network = wifiNet,
                connectTimeoutMs = 2500,
                readTimeoutMs = 3000
            )
            if (probeRoot.optInt("status", 0) in 200..499) {
                val html = probeRoot.optString("body", "")
                val isRouterPage = html.contains("ZLT", ignoreCase = true) ||
                    html.contains("goform", ignoreCase = true) ||
                    html.contains("login", ignoreCase = true) ||
                    html.contains("router", ignoreCase = true) ||
                    html.contains("<html", ignoreCase = true)
                if (isRouterPage) {
                    verifiedRouterIps.add(cleanIp)
                }
                return JSONObject().apply {
                    put("reachable", true)
                    put("scheme", scheme)
                    put("apiType", if (html.contains("goform", ignoreCase = true)) "zlt_goform" else "web_generic")
                    put("status", probeRoot.optInt("status"))
                    put("isRouterPage", isRouterPage)
                }.toString()
            }
        }

        return JSONObject().apply {
            put("reachable", false)
            put("error", "تعذر الوصول إلى صفحة إدارة الراوتر على العنوان $cleanIp")
        }.toString()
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
            // Verify target actually responds as a router/gateway before issuing API commands
            val probeJson = JSONObject(probeRouter(cleanIp))
            if (!probeJson.optBoolean("reachable", false)) {
                return errorJson(403, "UNVERIFIED_ROUTER", "العنوان $cleanIp غير مُتحقق كبوابة راوتر ZLT S25 على هذه الشبكة")
            }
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
        if (!headerMap.containsKey("X-Requested-With")) {
            headerMap["X-Requested-With"] = "XMLHttpRequest"
        }

        val wifiNet = findActiveWifiNetwork()
        return executeHttp(
            method = cleanMethod,
            ip = cleanIp,
            scheme = cleanScheme,
            path = path,
            body = body,
            headers = headerMap,
            network = wifiNet,
            connectTimeoutMs = 5000,
            readTimeoutMs = 8000
        ).toString()
    }

    @JavascriptInterface
    fun clearSessionCookies(ip: String) {
        cookieJar.remove(ip.trim())
    }

    @JavascriptInterface
    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val hash = digest.digest(input.toByteArray(StandardCharsets.UTF_8))
        return hash.joinToString("") { "%02x".format(it) }
    }

    @JavascriptInterface
    fun base64Encode(input: String): String {
        return Base64.encodeToString(input.toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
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

            // Also offer text share sheet so the user can save to Downloads/Drive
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

    private fun executeHttp(
        method: String,
        ip: String,
        scheme: String,
        path: String,
        body: String?,
        headers: Map<String, String>,
        network: Network?,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): JSONObject {
        val url = URL("$scheme://$ip$path")
        var conn: HttpURLConnection? = null
        try {
            conn = (if (network != null) {
                network.openConnection(url)
            } else {
                url.openConnection()
            }) as HttpURLConnection

            conn.instanceFollowRedirects = false
            conn.requestMethod = method
            conn.connectTimeout = connectTimeoutMs
            conn.readTimeout = readTimeoutMs
            conn.useCaches = false

            if (conn is HttpsURLConnection) {
                // Keep strict platform TLS verification on HTTPS
            }

            // Attach stored cookies for this router IP
            val ipCookies = cookieJar[ip]
            if (!ipCookies.isNullOrEmpty()) {
                val cookieHeader = ipCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
                conn.setRequestProperty("Cookie", cookieHeader)
            }

            headers.forEach { (k, v) ->
                conn.setRequestProperty(k, v)
            }

            if (method == "POST") {
                conn.doOutput = true
                if (!headers.containsKey("Content-Type")) {
                    conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                }
                val bytes = (body ?: "").toByteArray(StandardCharsets.UTF_8)
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use { out ->
                    out.write(bytes)
                }
            }

            val status = conn.responseCode
            captureSetCookies(ip, conn.headerFields["Set-Cookie"])

            val stream = if (status in 200..399) conn.inputStream else conn.errorStream
            val respText = stream?.use { readLimitedText(it) } ?: ""

            return JSONObject().apply {
                put("ok", status in 200..299)
                put("status", status)
                put("body", respText)
            }
        } catch (e: Exception) {
            val msg = e.message ?: ""
            // Narrow RFC1918 fallback if user configured a custom LAN IP not enumerated in network_security_config
            if (scheme == "http" && isPrivateLanIp(ip) && msg.contains("CLEARTEXT", ignoreCase = true)) {
                return executeRawLanHttpFallback(method, ip, path, body, headers, network, connectTimeoutMs, readTimeoutMs)
            }
            val code = when (e) {
                is SocketTimeoutException -> "TIMEOUT"
                else -> "NETWORK_ERROR"
            }
            val arabicError = when (e) {
                is SocketTimeoutException -> "انتهت مهلة الاتصال بالراوتر ($ip)"
                else -> "تعذر الاتصال بالراوتر ($ip). تأكد من الاتصال بشبكة Wi-Fi الخاصة بالراوتر."
            }
            return JSONObject().apply {
                put("ok", false)
                put("status", 0)
                put("errorCode", code)
                put("error", arabicError)
            }
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Minimal HTTP/1.1 socket fallback strictly gated by isPrivateLanIp(ip) for custom manual LAN IPs
     * (e.g. 192.168.43.1) when Android's static XML domain-config doesn't list that exact IP.
     */
    private fun executeRawLanHttpFallback(
        method: String,
        ip: String,
        path: String,
        body: String?,
        headers: Map<String, String>,
        network: Network?,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): JSONObject {
        if (!isPrivateLanIp(ip)) {
            return JSONObject().apply {
                put("ok", false)
                put("status", 400)
                put("errorCode", "INVALID_IP")
                put("error", "عنوان غير مسموح")
            }
        }
        val socket = if (network != null) network.socketFactory.createSocket() else Socket()
        return try {
            socket.soTimeout = readTimeoutMs
            socket.connect(InetSocketAddress(ip, 80), connectTimeoutMs)
            val bodyBytes = (body ?: "").toByteArray(StandardCharsets.UTF_8)
            val req = StringBuilder().apply {
                append("$method $path HTTP/1.1\r\n")
                append("Host: $ip\r\n")
                append("Connection: close\r\n")
                val ipCookies = cookieJar[ip]
                if (!ipCookies.isNullOrEmpty()) {
                    append("Cookie: ${ipCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }}\r\n")
                }
                headers.forEach { (k, v) -> append("$k: $v\r\n") }
                if (method == "POST") {
                    if (!headers.containsKey("Content-Type")) {
                        append("Content-Type: application/x-www-form-urlencoded; charset=UTF-8\r\n")
                    }
                    append("Content-Length: ${bodyBytes.size}\r\n")
                }
                append("\r\n")
            }
            val out: OutputStream = socket.getOutputStream()
            out.write(req.toString().toByteArray(StandardCharsets.UTF_8))
            if (method == "POST" && bodyBytes.isNotEmpty()) {
                out.write(bodyBytes)
            }
            out.flush()

            val rawResponse = readLimitedBytes(socket.getInputStream())
            val rawStr = String(rawResponse, StandardCharsets.UTF_8)
            val splitIdx = rawStr.indexOf("\r\n\r\n")
            val headerPart = if (splitIdx >= 0) rawStr.substring(0, splitIdx) else rawStr
            val bodyPart = if (splitIdx >= 0) rawStr.substring(splitIdx + 4) else ""
            val lines = headerPart.split("\r\n")
            val statusCode = lines.firstOrNull()?.split(" ")?.getOrNull(1)?.toIntOrNull() ?: 0
            val setCookies = lines.drop(1)
                .filter { it.startsWith("Set-Cookie:", ignoreCase = true) }
                .map { it.substringAfter(":").trim() }
            captureSetCookies(ip, setCookies)

            JSONObject().apply {
                put("ok", statusCode in 200..299)
                put("status", statusCode)
                put("body", bodyPart)
            }
        } catch (e: Exception) {
            JSONObject().apply {
                put("ok", false)
                put("status", 0)
                put("errorCode", if (e is SocketTimeoutException) "TIMEOUT" else "NETWORK_ERROR")
                put("error", "تعذر الاتصال بالراوتر ($ip)")
            }
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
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

    private fun captureSetCookies(ip: String, setCookies: List<String>?) {
        if (setCookies.isNullOrEmpty()) return
        val jar = cookieJar.computeIfAbsent(ip) { ConcurrentHashMap() }
        for (raw in setCookies) {
            val pair = raw.substringBefore(";").trim()
            val eqIdx = pair.indexOf('=')
            if (eqIdx > 0) {
                val name = pair.substring(0, eqIdx).trim().replace(Regex("[\\r\\n;\\s]"), "")
                val value = pair.substring(eqIdx + 1).trim().replace(Regex("[\\r\\n;]"), "")
                if (name.isEmpty()) continue
                if (value.isEmpty() || value == "deleted") {
                    jar.remove(name)
                } else {
                    jar[name] = value
                }
            }
        }
    }

    private fun findActiveWifiNetwork(): Network? {
        @Suppress("DEPRECATION")
        val all = connectivityManager.allNetworks
        for (net in all) {
            val caps = connectivityManager.getNetworkCapabilities(net) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                return net
            }
        }
        return null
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

    private fun readLimitedText(stream: InputStream): String {
        return String(readLimitedBytes(stream), StandardCharsets.UTF_8)
    }

    private fun readLimitedBytes(stream: InputStream): ByteArray {
        val bis = BufferedInputStream(stream)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        val maxBytes = 1024 * 1024 // 1 MB safety cap
        while (true) {
            val read = bis.read(buf)
            if (read <= 0) break
            val allowed = minOf(read, maxBytes - total)
            if (allowed > 0) {
                out.write(buf, 0, allowed)
                total += allowed
            }
            if (total >= maxBytes) break
        }
        return out.toByteArray()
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
