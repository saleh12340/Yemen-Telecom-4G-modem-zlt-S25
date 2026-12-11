package com.example

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import javax.net.ssl.SSLSession
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Pure Kotlin HTTP/HTTPS client & ZLT S25 router probe engine.
 * Free of Android framework stubs so JVM unit tests run against real local HTTP/HTTPS servers.
 */
class RouterHttpClient(
    private val transport: NetworkTransport = DefaultNetworkTransport(),
    private val hostValidator: (String) -> Boolean = { RouterNativeBridge.isPrivateLanIp(it) },
    private val trustedFingerprintProvider: (String) -> String? = { null }
) {
    interface NetworkTransport {
        data class OpenResult(val connection: HttpURLConnection, val transportLabel: String)
        fun openConnection(url: URL): OpenResult
        fun createSocket(host: String, port: Int, timeoutMs: Int): Socket
        fun supportsFallbackRetry(): Boolean = false
        fun openFallbackConnection(url: URL): OpenResult = openConnection(url)
    }

    class DefaultNetworkTransport : NetworkTransport {
        override fun openConnection(url: URL): NetworkTransport.OpenResult {
            return NetworkTransport.OpenResult(url.openConnection() as HttpURLConnection, "default")
        }

        override fun createSocket(host: String, port: Int, timeoutMs: Int): Socket {
            return Socket().apply {
                soTimeout = timeoutMs
                connect(InetSocketAddress(host, port), timeoutMs)
            }
        }
    }

    data class CertInspectionResult(
        val fingerprintSha256: String,
        val subject: String,
        val issuer: String
    )

    data class HttpResult(
        val ok: Boolean,
        val status: Int,
        val body: String = "",
        val location: String = "",
        val errorCode: String = "",
        val error: String = "",
        val effectiveScheme: String = "",
        val effectivePort: Int = -1,
        val effectivePath: String = "",
        val redirected: Boolean = false,
        val redirectChain: List<String> = emptyList(),
        val transportUsed: String = "default",
        val authRequired: Boolean = false,
        val certFingerprint: String = "",
        val certSubject: String = "",
        val certIssuer: String = ""
    )

    data class ProbeResult(
        val reachable: Boolean,
        val scheme: String = "http",
        val port: Int = -1,
        val effectivePath: String = "/",
        val redirected: Boolean = false,
        val redirectChain: List<String> = emptyList(),
        val apiType: String = "",
        val apiEndpointGet: String = "",
        val apiEndpointPost: String = "",
        val status: Int = 0,
        val httpStatus: Int = 0,
        val apiHttpStatus: Int = 0,
        val isRouterPage: Boolean = false,
        val htmlTitle: String = "",
        val detectedHints: List<String> = emptyList(),
        val loginHints: List<String> = emptyList(),
        val loginSnippet: String = "",
        val authRequired: Boolean = false,
        val sslSelfSigned: Boolean = false,
        val sslCertMismatch: Boolean = false,
        val certFingerprint: String = "",
        val certSubject: String = "",
        val certIssuer: String = "",
        val firmwareData: String = "",
        val transportUsed: String = "default",
        val errorCode: String = "",
        val error: String = ""
    )

    data class ParsedRawHttpResponse(
        val statusCode: Int,
        val location: String,
        val setCookies: List<String>,
        val body: String
    )

    private val cookieJar = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()
    private val effectivePorts = ConcurrentHashMap<String, Int>()

    fun clearSessionCookies(ip: String) {
        cookieJar.remove(ip.trim())
    }

    fun getCookieCount(ip: String): Int = cookieJar[ip.trim()]?.size ?: 0

    fun setRouterPort(ip: String, port: Int) {
        val cleanIp = ip.trim()
        if (port in 1..65535) {
            effectivePorts[cleanIp] = port
        } else {
            effectivePorts.remove(cleanIp)
        }
    }

    fun getRouterPort(ip: String): Int = effectivePorts[ip.trim()] ?: -1

    fun executeHttp(
        method: String,
        ip: String,
        scheme: String,
        path: String,
        body: String? = null,
        headers: Map<String, String> = emptyMap(),
        connectTimeoutMs: Int = 5000,
        readTimeoutMs: Int = 8000,
        explicitPort: Int = -1,
        maxRedirects: Int = 3
    ): HttpResult {
        val cleanIp = ip.trim()
        val initialScheme = scheme.trim().lowercase()
        val cleanMethod = method.trim().uppercase()

        if (!hostValidator(cleanIp)) {
            return HttpResult(false, 400, errorCode = "INVALID_IP", error = "عنوان الراوتر خارج نطاق الشبكة المحلية المسموح به")
        }
        if (initialScheme != "http" && initialScheme != "https") {
            return HttpResult(false, 400, errorCode = "INVALID_SCHEME", error = "بروتوكول الاتصال غير مدعوم")
        }
        if (cleanMethod != "GET" && cleanMethod != "POST") {
            return HttpResult(false, 400, errorCode = "INVALID_METHOD", error = "نوع الطلب غير مدعوم")
        }
        if (!path.startsWith("/") || path.contains("..") || path.contains("\r") || path.contains("\n")) {
            return HttpResult(false, 400, errorCode = "INVALID_PATH", error = "مسار الطلب غير صالح")
        }

        var currentScheme = initialScheme
        var currentPort = if (explicitPort in 1..65535) explicitPort else (effectivePorts[cleanIp] ?: -1)
        var currentPath = path
        var currentMethod = cleanMethod
        var currentBody = body
        val redirectChain = mutableListOf<String>()
        var transportUsed = "default"

        for (hop in 0..maxRedirects) {
            val currentUrl = buildUrl(currentScheme, cleanIp, currentPort, currentPath)
            val hopHeaders = LinkedHashMap<String, String>()
            hopHeaders["Connection"] = "close"
            hopHeaders["Accept-Encoding"] = "identity"
            headers.forEach { (k, v) -> hopHeaders[k] = v }
            if (!hopHeaders.containsKey("Referer")) {
                hopHeaders["Referer"] = buildBaseUrl(currentScheme, cleanIp, currentPort) + "/index.html"
            }

            val singleRes = executeSingleHop(
                method = currentMethod,
                ip = cleanIp,
                scheme = currentScheme,
                port = currentPort,
                path = currentPath,
                url = currentUrl,
                body = currentBody,
                headers = hopHeaders,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs
            )

            transportUsed = singleRes.transportUsed.ifEmpty { transportUsed }
            val status = singleRes.status
            val location = singleRes.location

            if (status in REDIRECT_CODES && location.isNotEmpty() && hop < maxRedirects) {
                val resolved = try {
                    URL(currentUrl, location)
                } catch (_: Exception) {
                    null
                }
                if (resolved == null) {
                    return singleRes.copy(
                        redirectChain = redirectChain,
                        effectiveScheme = currentScheme,
                        effectivePort = currentPort,
                        effectivePath = currentPath
                    )
                }
                val targetHost = resolved.host ?: ""
                val targetScheme = resolved.protocol?.lowercase() ?: ""
                if (targetScheme !in listOf("http", "https") ||
                    targetHost != cleanIp ||
                    !hostValidator(targetHost)
                ) {
                    return HttpResult(
                        ok = false,
                        status = status,
                        location = location,
                        errorCode = "EXTERNAL_REDIRECT_BLOCKED",
                        error = "تم حظر إعادة توجيه من الراوتر إلى عنوان خارجي ($targetHost).",
                        redirectChain = redirectChain
                    )
                }

                redirectChain.add(resolved.toString())
                currentScheme = targetScheme
                currentPort = if (resolved.port in 1..65535) resolved.port else -1
                if (currentPort in 1..65535) {
                    effectivePorts[cleanIp] = currentPort
                } else {
                    effectivePorts.remove(cleanIp)
                }
                val filePart = resolved.file?.takeIf { it.isNotEmpty() } ?: "/"
                currentPath = if (filePart.startsWith("/")) filePart else "/$filePart"
                if (status in listOf(301, 302, 303) && currentMethod == "POST") {
                    currentMethod = "GET"
                    currentBody = null
                }
                continue
            }

            var errCode = singleRes.errorCode
            var errMsg = singleRes.error
            var authReq = singleRes.authRequired
            if (errCode.isEmpty()) {
                when {
                    status == 401 || status == 403 -> {
                        errCode = "HTTP_AUTH_REQUIRED"
                        authReq = true
                        errMsg = "الراوتر يتطلب تسجيل الدخول أولاً (HTTP $status)."
                    }
                    status == 404 -> {
                        errCode = "ENDPOINT_NOT_FOUND"
                        errMsg = "نقطة التحكم المطلوبة غير موجودة في هذا الفيرموير (HTTP 404)."
                    }
                    status >= 400 -> {
                        errCode = "HTTP_ERROR"
                        errMsg = "رد الراوتر برمز خطأ HTTP $status."
                    }
                }
            }

            return singleRes.copy(
                errorCode = errCode,
                error = errMsg,
                authRequired = authReq,
                effectiveScheme = currentScheme,
                effectivePort = currentPort,
                effectivePath = currentPath,
                redirected = redirectChain.isNotEmpty(),
                redirectChain = redirectChain,
                transportUsed = transportUsed
            )
        }

        return HttpResult(
            ok = false,
            status = 310,
            errorCode = "TOO_MANY_REDIRECTS",
            error = "تجاوز الراوتر الحد الأقصى لإعادة التوجيه.",
            redirectChain = redirectChain
        )
    }

    fun probeRouter(
        ip: String,
        connectTimeoutMs: Int = 4000,
        readTimeoutMs: Int = 5000,
        preferredPort: Int = -1
    ): ProbeResult {
        val cleanIp = ip.trim()
        if (!hostValidator(cleanIp)) {
            return ProbeResult(
                reachable = false,
                errorCode = "INVALID_IP",
                error = "عنوان IP غير صالح. يجب أن يكون عنوان شبكة محلية خاص (مثل 192.168.0.1)"
            )
        }

        val schemeOrder = listOf("http", "https")
        var lastFailure: HttpResult? = null
        var firstSslSelfSigned: HttpResult? = null
        var bestHtmlReachable: ProbeResult? = null

        for (scheme in schemeOrder) {
            val portToUse = if (preferredPort in 1..65535) preferredPort else -1

            val rootRes = executeHttp(
                method = "GET",
                ip = cleanIp,
                scheme = scheme,
                path = "/",
                headers = mapOf("Accept" to "text/html,application/xhtml+xml,*/*"),
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs,
                explicitPort = portToUse
            )

            if (rootRes.errorCode == "SSL_SELF_SIGNED" || rootRes.errorCode == "SSL_CERT_MISMATCH") {
                if (firstSslSelfSigned == null) firstSslSelfSigned = rootRes
                continue
            }

            if (rootRes.status !in 200..499) {
                lastFailure = rootRes
                val directApi = probeApiFamilies(
                    cleanIp = cleanIp,
                    scheme = scheme,
                    port = portToUse,
                    connectTimeoutMs = connectTimeoutMs,
                    readTimeoutMs = readTimeoutMs,
                    hints = emptyList()
                )
                if (directApi != null) {
                    return directApi.copy(
                        httpStatus = rootRes.status,
                        transportUsed = rootRes.transportUsed
                    )
                }
                continue
            }

            val effectiveScheme = rootRes.effectiveScheme.ifEmpty { scheme }
            val effectivePort = if (rootRes.effectivePort in 1..65535) rootRes.effectivePort else portToUse
            val effectivePath = rootRes.effectivePath.ifEmpty { "/" }
            val rootBody = rootRes.body
            val htmlTitle = extractHtmlTitle(rootBody)
            val hints = LinkedHashSet<String>()
            val loginHints = LinkedHashSet<String>()
            hints.addAll(extractEndpointHints(rootBody))
            loginHints.addAll(extractLoginHints(rootBody))
            var loginSnippet = extractLoginSnippet(rootBody)

            val scriptPaths = extractLocalScriptPaths(rootBody).take(4)
            for (scriptPath in scriptPaths) {
                if ((hints.contains("/goform/") || hints.contains("/reqproc/")) && loginSnippet.isNotEmpty()) break
                val scriptRes = executeHttp(
                    method = "GET",
                    ip = cleanIp,
                    scheme = effectiveScheme,
                    path = scriptPath,
                    connectTimeoutMs = connectTimeoutMs,
                    readTimeoutMs = readTimeoutMs,
                    explicitPort = effectivePort
                )
                if (scriptRes.ok) {
                    hints.addAll(extractEndpointHints(scriptRes.body))
                    loginHints.addAll(extractLoginHints(scriptRes.body))
                    if (loginSnippet.isEmpty()) {
                        loginSnippet = extractLoginSnippet(scriptRes.body)
                    }
                }
            }

            val apiProbe = probeApiFamilies(
                cleanIp = cleanIp,
                scheme = effectiveScheme,
                port = effectivePort,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs,
                hints = hints.toList()
            )
            if (apiProbe != null) {
                return apiProbe.copy(
                    httpStatus = rootRes.status,
                    effectivePath = effectivePath,
                    redirected = rootRes.redirected,
                    redirectChain = rootRes.redirectChain,
                    htmlTitle = htmlTitle,
                    detectedHints = hints.toList(),
                    loginHints = loginHints.toList(),
                    loginSnippet = loginSnippet,
                    transportUsed = rootRes.transportUsed
                )
            }

            val isRouterPage = rootBody.contains("ZLT", ignoreCase = true) ||
                rootBody.contains("goform", ignoreCase = true) ||
                rootBody.contains("reqproc", ignoreCase = true) ||
                rootBody.contains("login", ignoreCase = true) ||
                rootBody.contains("router", ignoreCase = true) ||
                rootBody.contains("modem", ignoreCase = true) ||
                rootBody.contains("4G", ignoreCase = true) ||
                rootBody.contains("LTE", ignoreCase = true) ||
                rootBody.contains("<html", ignoreCase = true)

            val inferredType = when {
                hints.any { it.contains("reqproc", ignoreCase = true) } -> "tozed_reqproc"
                hints.any { it.contains("goform", ignoreCase = true) } -> "zlt_goform"
                else -> "web_html_only"
            }

            bestHtmlReachable = ProbeResult(
                reachable = true,
                scheme = effectiveScheme,
                port = effectivePort,
                effectivePath = effectivePath,
                redirected = rootRes.redirected,
                redirectChain = rootRes.redirectChain,
                apiType = inferredType,
                apiEndpointGet = when (inferredType) {
                    "tozed_reqproc" -> REQPROC_GET
                    "zlt_goform" -> GOFORM_GET
                    else -> ""
                },
                apiEndpointPost = when (inferredType) {
                    "tozed_reqproc" -> REQPROC_POST
                    "zlt_goform" -> GOFORM_POST
                    else -> ""
                },
                status = rootRes.status,
                httpStatus = rootRes.status,
                isRouterPage = isRouterPage,
                htmlTitle = htmlTitle,
                detectedHints = hints.toList(),
                loginHints = loginHints.toList(),
                loginSnippet = loginSnippet,
                authRequired = rootRes.status in listOf(401, 403) || effectivePath.contains("login", ignoreCase = true),
                transportUsed = rootRes.transportUsed
            )
            if (isRouterPage) {
                return bestHtmlReachable
            }
        }

        if (bestHtmlReachable != null) {
            return bestHtmlReachable
        }

        if (firstSslSelfSigned != null) {
            return ProbeResult(
                reachable = true,
                scheme = "https",
                port = preferredPort,
                sslSelfSigned = firstSslSelfSigned.errorCode == "SSL_SELF_SIGNED",
                sslCertMismatch = firstSslSelfSigned.errorCode == "SSL_CERT_MISMATCH",
                certFingerprint = firstSslSelfSigned.certFingerprint,
                certSubject = firstSslSelfSigned.certSubject,
                certIssuer = firstSslSelfSigned.certIssuer,
                errorCode = firstSslSelfSigned.errorCode,
                error = firstSslSelfSigned.error
            )
        }

        return ProbeResult(
            reachable = false,
            errorCode = lastFailure?.errorCode?.ifEmpty { "UNREACHABLE" } ?: "UNREACHABLE",
            error = lastFailure?.error?.ifEmpty { "تعذر الوصول إلى صفحة إدارة الراوتر على العنوان $cleanIp" }
                ?: "تعذر الوصول إلى صفحة إدارة الراوتر على العنوان $cleanIp"
        )
    }

    private fun probeApiFamilies(
        cleanIp: String,
        scheme: String,
        port: Int,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        hints: List<String>
    ): ProbeResult? {
        val preferReqproc = hints.any { it.contains("reqproc", ignoreCase = true) }
        val families = if (preferReqproc) {
            listOf(
                Triple("tozed_reqproc", REQPROC_GET, REQPROC_POST),
                Triple("zlt_goform", GOFORM_GET, GOFORM_POST)
            )
        } else {
            listOf(
                Triple("zlt_goform", GOFORM_GET, GOFORM_POST),
                Triple("tozed_reqproc", REQPROC_GET, REQPROC_POST)
            )
        }

        var authGatedCandidate: ProbeResult? = null
        val baseUrl = buildBaseUrl(scheme, cleanIp, port)

        for ((apiType, getPath, postPath) in families) {
            val query = "$getPath?isTest=false&cmd=wa_inner_version,cr_version,hardware_version,model_name,loginfo,LD,RD,WEB_ATTR_IF_SUPPORT_SHA256&multi_data=1"
            val apiRes = executeHttp(
                method = "GET",
                ip = cleanIp,
                scheme = scheme,
                path = query,
                headers = mapOf(
                    "Referer" to "$baseUrl/index.html",
                    "X-Requested-With" to "XMLHttpRequest",
                    "Accept" to "application/json, text/javascript, */*; q=0.01"
                ),
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs,
                explicitPort = port
            )

            val status = apiRes.status
            val body = apiRes.body.trim()
            val isJson = isValidJsonObject(body) &&
                (body.contains("wa_inner_version") ||
                    body.contains("cr_version") ||
                    body.contains("model_name") ||
                    body.contains("loginfo") ||
                    body.contains("LD") ||
                    body == "{}")

            if (status in 200..299 && isJson) {
                return ProbeResult(
                    reachable = true,
                    scheme = apiRes.effectiveScheme.ifEmpty { scheme },
                    port = if (apiRes.effectivePort in 1..65535) apiRes.effectivePort else port,
                    apiType = apiType,
                    apiEndpointGet = getPath,
                    apiEndpointPost = postPath,
                    status = status,
                    apiHttpStatus = status,
                    firmwareData = body
                )
            }

            if (status in listOf(401, 403) && authGatedCandidate == null) {
                authGatedCandidate = ProbeResult(
                    reachable = true,
                    scheme = apiRes.effectiveScheme.ifEmpty { scheme },
                    port = if (apiRes.effectivePort in 1..65535) apiRes.effectivePort else port,
                    apiType = apiType,
                    apiEndpointGet = getPath,
                    apiEndpointPost = postPath,
                    status = status,
                    apiHttpStatus = status,
                    authRequired = true
                )
            }
        }
        return authGatedCandidate
    }

    private fun executeSingleHop(
        method: String,
        ip: String,
        scheme: String,
        port: Int,
        path: String,
        url: URL,
        body: String?,
        headers: Map<String, String>,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): HttpResult {
        var conn: HttpURLConnection? = null
        try {
            val openResult = transport.openConnection(url)
            conn = openResult.connection
            return performHttpUrlConnection(
                conn = conn,
                transportLabel = openResult.transportLabel,
                method = method,
                ip = ip,
                scheme = scheme,
                path = path,
                body = body,
                headers = headers,
                connectTimeoutMs = connectTimeoutMs,
                readTimeoutMs = readTimeoutMs
            )
        } catch (e: Exception) {
            conn?.disconnect()
            conn = null

            val msg = e.message ?: ""
            if (scheme == "http" && hostValidator(ip) && msg.contains("CLEARTEXT", ignoreCase = true)) {
                val targetPort = if (port in 1..65535) port else 80
                return executeRawLanHttpFallback(method, ip, targetPort, path, body, headers, connectTimeoutMs, readTimeoutMs)
            }

            if (transport.supportsFallbackRetry() && !isTlsException(e) && e !is SocketTimeoutException) {
                try {
                    val fallbackOpen = transport.openFallbackConnection(url)
                    conn = fallbackOpen.connection
                    return performHttpUrlConnection(
                        conn = conn,
                        transportLabel = fallbackOpen.transportLabel,
                        method = method,
                        ip = ip,
                        scheme = scheme,
                        path = path,
                        body = body,
                        headers = headers,
                        connectTimeoutMs = connectTimeoutMs,
                        readTimeoutMs = readTimeoutMs
                    )
                } catch (fallbackEx: Exception) {
                    conn?.disconnect()
                    return mapNetworkException(ip, scheme, port, fallbackEx)
                }
            }

            return mapNetworkException(ip, scheme, port, e)
        } finally {
            conn?.disconnect()
        }
    }

    private fun performHttpUrlConnection(
        conn: HttpURLConnection,
        transportLabel: String,
        method: String,
        ip: String,
        scheme: String,
        path: String,
        body: String?,
        headers: Map<String, String>,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): HttpResult {
        conn.instanceFollowRedirects = false
        conn.requestMethod = method
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.useCaches = false

        if (conn is HttpsURLConnection && scheme == "https") {
            val pinnedFp = trustedFingerprintProvider(ip)
            if (!pinnedFp.isNullOrBlank()) {
                val sslContext = createPinnedOrSystemSslContext(ip, pinnedFp)
                conn.sslSocketFactory = sslContext.socketFactory
                conn.hostnameVerifier = HostnameVerifier { hostname, session ->
                    verifyLocalRouterHostname(ip, hostname, session, pinnedFp)
                }
            }
        }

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

        val status = try {
            conn.responseCode
        } catch (eof: EOFException) {
            if (scheme == "http" && hostValidator(ip)) {
                val rawPort = conn.url.port.takeIf { it in 1..65535 } ?: 80
                return executeRawLanHttpFallback(method, ip, rawPort, path, body, headers, connectTimeoutMs, readTimeoutMs)
            }
            throw eof
        }

        val setCookieHeaders = conn.headerFields.entries
            .filter { it.key != null && it.key.equals("Set-Cookie", ignoreCase = true) }
            .flatMap { it.value }
        captureSetCookies(ip, setCookieHeaders)
        val location = conn.getHeaderField("Location") ?: ""

        val stream = if (status in 200..399) conn.inputStream else conn.errorStream
        val respText = stream?.use { readLimitedText(it) } ?: ""

        return HttpResult(
            ok = status in 200..299,
            status = status,
            body = respText,
            location = location,
            transportUsed = transportLabel
        )
    }

    private fun mapNetworkException(ip: String, scheme: String, port: Int, e: Exception): HttpResult {
        if (scheme == "https" && isTlsException(e)) {
            val inspected = inspectRouterCertificate(ip, if (port in 1..65535) port else 443)
            val pinned = trustedFingerprintProvider(ip)
            if (inspected != null) {
                val isMismatch = !pinned.isNullOrBlank() &&
                    !pinned.equals(inspected.fingerprintSha256, ignoreCase = true)
                val code = if (isMismatch) "SSL_CERT_MISMATCH" else "SSL_SELF_SIGNED"
                val msg = if (isMismatch) {
                    "تغيرت بصمة شهادة HTTPS للراوتر ($ip). تحقق من الأمان قبل إعادة الوثوق."
                } else {
                    "يستخدم الراوتر ($ip) شهادة HTTPS محلية غير موثقة (Self-Signed)."
                }
                return HttpResult(
                    ok = false,
                    status = 0,
                    errorCode = code,
                    error = msg,
                    certFingerprint = inspected.fingerprintSha256,
                    certSubject = inspected.subject,
                    certIssuer = inspected.issuer
                )
            }
            return HttpResult(false, 0, errorCode = "TLS_ERROR", error = "فشل اتصال HTTPS الآمن بالراوتر ($ip): ${e.message ?: "TLS Error"}")
        }

        val portLabel = if (port in 1..65535) ":$port" else ""
        return when (e) {
            is SocketTimeoutException -> HttpResult(false, 0, errorCode = "TIMEOUT", error = "انتهت مهلة الاتصال بالراوتر ($ip$portLabel).")
            is ConnectException -> {
                val msg = e.message ?: ""
                if (msg.contains("ECONNREFUSED", ignoreCase = true) || msg.contains("refused", ignoreCase = true)) {
                    HttpResult(false, 0, errorCode = "CONNECTION_REFUSED", error = "رفض الراوتر ($ip$portLabel) الاتصال عبر ${scheme.uppercase()}.")
                } else {
                    HttpResult(false, 0, errorCode = "UNREACHABLE", error = "تعذر الوصول إلى الراوتر ($ip$portLabel). تأكد من الاتصال بشبكة Wi-Fi الخاصة بالراوتر.")
                }
            }
            is NoRouteToHostException, is UnknownHostException ->
                HttpResult(false, 0, errorCode = "UNREACHABLE", error = "لا يوجد مسار شبكة إلى الراوتر ($ip). تأكد من الاتصال بشبكة Wi-Fi للراوتر.")
            else ->
                HttpResult(false, 0, errorCode = "NETWORK_ERROR", error = "خطأ في الاتصال بالراوتر ($ip): ${e.message ?: "Network failure"}")
        }
    }

    private fun executeRawLanHttpFallback(
        method: String,
        ip: String,
        port: Int,
        path: String,
        body: String?,
        headers: Map<String, String>,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): HttpResult {
        if (!hostValidator(ip)) {
            return HttpResult(false, 400, errorCode = "INVALID_IP", error = "عنوان غير مسموح")
        }
        var socket: Socket? = null
        return try {
            socket = transport.createSocket(ip, port, connectTimeoutMs).apply {
                soTimeout = readTimeoutMs
            }
            val bodyBytes = (body ?: "").toByteArray(StandardCharsets.UTF_8)
            val hostHeader = if (port != 80) "$ip:$port" else ip
            val req = StringBuilder().apply {
                append("$method $path HTTP/1.1\r\n")
                append("Host: $hostHeader\r\n")
                append("Connection: close\r\n")
                val ipCookies = cookieJar[ip]
                if (!ipCookies.isNullOrEmpty()) {
                    append("Cookie: ${ipCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }}\r\n")
                }
                headers.forEach { (k, v) ->
                    if (!k.equals("Host", ignoreCase = true) && !k.equals("Connection", ignoreCase = true)) {
                        append("$k: $v\r\n")
                    }
                }
                if (method == "POST") {
                    if (headers.keys.none { it.equals("Content-Type", ignoreCase = true) }) {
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
            val parsed = parseRawHttpResponse(rawResponse)
            captureSetCookies(ip, parsed.setCookies)

            HttpResult(
                ok = parsed.statusCode in 200..299,
                status = parsed.statusCode,
                body = parsed.body,
                location = parsed.location,
                transportUsed = "raw_lan_socket"
            )
        } catch (e: Exception) {
            mapNetworkException(ip, "http", port, e)
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun inspectRouterCertificate(ip: String, port: Int): CertInspectionResult? {
        var captured: X509Certificate? = null
        val inspectorTm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (!chain.isNullOrEmpty()) {
                    captured = chain[0]
                }
            }
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        var conn: HttpsURLConnection? = null
        return try {
            val sslCtx = SSLContext.getInstance("TLS")
            sslCtx.init(null, arrayOf<TrustManager>(inspectorTm), SecureRandom())
            val url = buildUrl("https", ip, if (port == 443) -1 else port, "/")
            val opened = transport.openConnection(url).connection as HttpsURLConnection
            conn = opened
            opened.sslSocketFactory = sslCtx.socketFactory
            opened.hostnameVerifier = HostnameVerifier { hostname, _ ->
                hostname == ip && hostValidator(ip)
            }
            opened.connectTimeout = 2500
            opened.readTimeout = 2500
            opened.requestMethod = "HEAD"
            opened.connect()
            val cert = captured ?: (opened.serverCertificates.firstOrNull() as? X509Certificate)
            cert?.let {
                CertInspectionResult(
                    fingerprintSha256 = sha256CertFingerprint(it),
                    subject = it.subjectX500Principal?.name ?: ip,
                    issuer = it.issuerX500Principal?.name ?: ip
                )
            }
        } catch (_: Exception) {
            captured?.let {
                CertInspectionResult(
                    fingerprintSha256 = sha256CertFingerprint(it),
                    subject = it.subjectX500Principal?.name ?: ip,
                    issuer = it.issuerX500Principal?.name ?: ip
                )
            }
        } finally {
            conn?.disconnect()
        }
    }

    private fun createPinnedOrSystemSslContext(ip: String, expectedFingerprint: String): SSLContext {
        val tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(null as KeyStore?)
        }
        val systemTm = tmf.trustManagers.filterIsInstance<X509TrustManager>().firstOrNull()
        val pinnedTm = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                systemTm?.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                if (chain.isNullOrEmpty()) {
                    throw CertificateException("Empty server certificate chain")
                }
                val leafFp = sha256CertFingerprint(chain[0])
                if (hostValidator(ip) && leafFp.equals(expectedFingerprint.trim(), ignoreCase = true)) {
                    return
                }
                if (systemTm != null) {
                    systemTm.checkServerTrusted(chain, authType)
                } else {
                    throw CertificateException("Server certificate fingerprint mismatch for $ip")
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> =
                systemTm?.acceptedIssuers ?: emptyArray()
        }
        return SSLContext.getInstance("TLS").apply {
            init(null, arrayOf<TrustManager>(pinnedTm), SecureRandom())
        }
    }

    private fun verifyLocalRouterHostname(
        expectedIp: String,
        hostname: String,
        session: SSLSession,
        expectedFingerprint: String
    ): Boolean {
        if (hostname != expectedIp || !hostValidator(expectedIp)) return false
        val leaf = session.peerCertificates.firstOrNull() as? X509Certificate ?: return false
        return sha256CertFingerprint(leaf).equals(expectedFingerprint.trim(), ignoreCase = true)
    }

    private fun isTlsException(e: Throwable?): Boolean {
        var cur = e
        while (cur != null) {
            if (cur is SSLHandshakeException ||
                cur is SSLPeerUnverifiedException ||
                cur is SSLException ||
                cur is CertificateException
            ) {
                return true
            }
            cur = cur.cause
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

    private fun readLimitedText(stream: InputStream): String {
        return String(readLimitedBytes(stream), StandardCharsets.UTF_8)
    }

    private fun readLimitedBytes(stream: InputStream): ByteArray {
        val bis = BufferedInputStream(stream)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        val maxBytes = 1024 * 1024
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

    private fun buildBaseUrl(scheme: String, ip: String, port: Int): String {
        val defaultPort = if (scheme == "https") 443 else 80
        return if (port in 1..65535 && port != defaultPort) "$scheme://$ip:$port" else "$scheme://$ip"
    }

    private fun buildUrl(scheme: String, ip: String, port: Int, path: String): URL {
        return URL(buildBaseUrl(scheme, ip, port) + path)
    }

    companion object {
        private const val GOFORM_GET = "/goform/goform_get_cmd_process"
        private const val GOFORM_POST = "/goform/goform_set_cmd_process"
        private const val REQPROC_GET = "/reqproc/proc_get"
        private const val REQPROC_POST = "/reqproc/proc_post"
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)

        fun sha256CertFingerprint(cert: X509Certificate): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            return digest.joinToString(":") { "%02X".format(it) }
        }

        fun isValidJsonObject(raw: String): Boolean {
            val trimmed = raw.trim()
            return trimmed.startsWith("{") && trimmed.endsWith("}") && trimmed.contains(":") || trimmed == "{}"
        }

        fun extractHtmlTitle(html: String): String {
            val match = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
                .find(html)
            return match?.groupValues?.getOrNull(1)?.replace(Regex("\\s+"), " ")?.trim() ?: ""
        }

        fun extractLocalScriptPaths(html: String): List<String> {
            val regex = Regex("<script[^>]+src=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
            val result = mutableListOf<String>()
            for (m in regex.findAll(html)) {
                val src = m.groupValues[1].trim()
                if (src.startsWith("http://") || src.startsWith("https://") || src.startsWith("//")) continue
                if (src.contains("jquery", ignoreCase = true) || src.contains("bootstrap", ignoreCase = true)) continue
                val normalized = if (src.startsWith("/")) src else "/$src"
                if (!normalized.contains("..") && !result.contains(normalized)) {
                    result.add(normalized)
                }
            }
            return result.sortedByDescending { path ->
                when {
                    path.contains("login", ignoreCase = true) -> 4
                    path.contains("service", ignoreCase = true) -> 3
                    path.contains("main", ignoreCase = true) || path.contains("app", ignoreCase = true) -> 2
                    path.contains("config", ignoreCase = true) -> 1
                    else -> 0
                }
            }
        }

        fun extractEndpointHints(text: String): List<String> {
            val patterns = listOf(
                "/goform/goform_get_cmd_process",
                "/goform/goform_set_cmd_process",
                "/goform/",
                "/reqproc/proc_get",
                "/reqproc/proc_post",
                "/reqproc/",
                "/cgi-bin/",
                "goformId",
                "LOGIN",
                "wa_inner_version"
            )
            return patterns.filter { text.contains(it, ignoreCase = true) }
        }

        fun extractLoginHints(text: String): List<String> {
            val patterns = listOf(
                "hex_sha256",
                "CryptoJS.SHA256",
                "sha256",
                "hex_md5",
                "CryptoJS.MD5",
                "md5",
                "toUpperCase",
                "hexcase=1",
                "hexcase = 1",
                "Base64",
                "encode64",
                "btoa",
                "WEB_ATTR_IF_SUPPORT_SHA256",
                "login_pwd",
                "\"AD\"",
                "'AD'",
                "AD:",
                "RD",
                "LD",
                "csrf_token"
            )
            return patterns.filter { text.contains(it, ignoreCase = true) }
        }

        fun extractLoginSnippet(text: String): String {
            val idx = text.indexOf("LOGIN").takeIf { it >= 0 }
                ?: text.indexOf("login_pwd").takeIf { it >= 0 }
                ?: return ""
            val start = maxOf(0, idx - 120)
            val end = minOf(text.length, idx + 240)
            return text.substring(start, end)
                .replace(Regex("[\\r\\n\\t]+"), " ")
                .replace(Regex("\\s{2,}"), " ")
                .trim()
        }

        fun parseRawHttpResponse(rawBytes: ByteArray): ParsedRawHttpResponse {
            val rawStr = String(rawBytes, StandardCharsets.UTF_8)
            var splitIdx = rawStr.indexOf("\r\n\r\n")
            var separatorLen = 4
            if (splitIdx < 0) {
                splitIdx = rawStr.indexOf("\n\n")
                separatorLen = 2
            }
            val headerPart = if (splitIdx >= 0) rawStr.substring(0, splitIdx) else rawStr
            val bodyRaw = if (splitIdx >= 0) rawStr.substring(splitIdx + separatorLen) else ""
            val lines = headerPart.split(Regex("\\r?\\n"))
            val statusCode = lines.firstOrNull()?.split(Regex("\\s+"))?.getOrNull(1)?.toIntOrNull() ?: 0

            val setCookies = mutableListOf<String>()
            var location = ""
            var isChunked = false

            for (line in lines.drop(1)) {
                val colon = line.indexOf(':')
                if (colon <= 0) continue
                val name = line.substring(0, colon).trim()
                val value = line.substring(colon + 1).trim()
                when {
                    name.equals("Set-Cookie", ignoreCase = true) -> setCookies.add(value)
                    name.equals("Location", ignoreCase = true) -> location = value
                    name.equals("Transfer-Encoding", ignoreCase = true) &&
                        value.contains("chunked", ignoreCase = true) -> isChunked = true
                }
            }

            val body = if (isChunked) decodeChunkedText(bodyRaw) else bodyRaw
            return ParsedRawHttpResponse(statusCode, location, setCookies, body)
        }

        fun decodeChunkedText(chunked: String): String {
            val sb = StringBuilder()
            var pos = 0
            val len = chunked.length
            while (pos < len) {
                val lineEnd = chunked.indexOf("\r\n", pos).takeIf { it >= 0 }
                    ?: chunked.indexOf('\n', pos).takeIf { it >= 0 }
                    ?: break
                val sizeLine = chunked.substring(pos, lineEnd).substringBefore(";").trim()
                val chunkSize = sizeLine.toIntOrNull(16) ?: break
                val eolLen = if (chunked.startsWith("\r\n", lineEnd)) 2 else 1
                pos = lineEnd + eolLen
                if (chunkSize == 0) break
                val end = minOf(pos + chunkSize, len)
                sb.append(chunked, pos, end)
                pos = end
                if (chunked.startsWith("\r\n", pos)) pos += 2
                else if (pos < len && chunked[pos] == '\n') pos += 1
            }
            return sb.toString()
        }
    }
}
