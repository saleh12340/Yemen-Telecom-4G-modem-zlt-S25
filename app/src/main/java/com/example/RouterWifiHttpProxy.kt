package com.example

import android.net.Network
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Per-request Wi-Fi HTTP/HTTPS proxy using Network.openConnection().
 * Keeps mobile cellular data completely unaffected by avoiding global bindProcessToNetwork().
 */
object RouterWifiHttpProxy {

    fun executeWebViewGet(
        wifiNetwork: Network?,
        request: WebResourceRequest
    ): WebResourceResponse? {
        val urlStr = request.url?.toString() ?: return null
        if (!RouterNetworkHelper.isLocalRouterUrl(urlStr)) return null
        val method = request.method?.uppercase(Locale.US) ?: "GET"
        if (method != "GET" && method != "HEAD") return null

        var currentUrl = urlStr
        for (hop in 0 until 4) {
            if (!RouterNetworkHelper.isLocalRouterUrl(currentUrl)) return null
            var conn: HttpURLConnection? = null
            try {
                val urlObj = URL(currentUrl)
                conn = openBoundConnection(wifiNetwork, urlObj, currentUrl)
                conn.requestMethod = method
                conn.connectTimeout = 4500
                conn.readTimeout = 6500
                conn.instanceFollowRedirects = false
                conn.useCaches = false

                // Forward safe headers without exposing credentials to logs
                for ((k, v) in request.requestHeaders) {
                    if (k.equals("Accept-Encoding", ignoreCase = true)) continue
                    if (k.equals("Host", ignoreCase = true)) continue
                    conn.setRequestProperty(k, v)
                }
                val cookies = safeGetCookie(currentUrl)
                if (cookies.isNotBlank()) {
                    conn.setRequestProperty("Cookie", cookies)
                }

                val status = conn.responseCode
                saveResponseCookies(currentUrl, conn)

                if (status in listOf(301, 302, 303, 307, 308)) {
                    val location = conn.getHeaderField("Location")?.trim().orEmpty()
                    if (location.isNotEmpty()) {
                        val nextUrl = URL(urlObj, location).toString()
                        if (RouterNetworkHelper.isLocalRouterUrl(nextUrl)) {
                            currentUrl = nextUrl
                            continue
                        }
                    }
                }

                val rawContentType = conn.contentType ?: inferMimeType(currentUrl)
                val mimeType = rawContentType.substringBefore(';').trim().ifBlank { inferMimeType(currentUrl) }
                val charset = extractCharset(rawContentType)

                val bodyBytes = if (method == "HEAD") {
                    ByteArray(0)
                } else {
                    val stream: InputStream? = if (status in 200..399) conn.inputStream else conn.errorStream
                    stream?.use { it.readBytes() } ?: ByteArray(0)
                }

                val respHeaders = LinkedHashMap<String, String>()
                conn.headerFields?.forEach { (key, values) ->
                    if (key != null && values != null && values.isNotEmpty() &&
                        !key.equals("Transfer-Encoding", ignoreCase = true) &&
                        !key.equals("Content-Encoding", ignoreCase = true) &&
                        !key.equals("Set-Cookie", ignoreCase = true)
                    ) {
                        respHeaders[key] = values.last()
                    }
                }

                return WebResourceResponse(
                    mimeType,
                    charset,
                    status.coerceIn(100, 599),
                    conn.responseMessage?.takeIf { it.isNotBlank() } ?: "OK",
                    respHeaders,
                    ByteArrayInputStream(bodyBytes)
                )
            } catch (_: Exception) {
                return null
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    fun executeLocalAjaxPost(
        wifiNetwork: Network?,
        targetUrl: String,
        body: String,
        contentType: String
    ): String {
        if (!RouterNetworkHelper.isLocalRouterUrl(targetUrl)) {
            return JSONObject().put("ok", false).put("status", 403).put("body", "").toString()
        }
        var conn: HttpURLConnection? = null
        return try {
            val urlObj = URL(targetUrl)
            conn = openBoundConnection(wifiNetwork, urlObj, targetUrl)
            conn.requestMethod = "POST"
            conn.connectTimeout = 5000
            conn.readTimeout = 8000
            conn.doOutput = true
            conn.instanceFollowRedirects = false
            conn.setRequestProperty(
                "Content-Type",
                contentType.ifBlank { "application/x-www-form-urlencoded; charset=UTF-8" }
            )
            conn.setRequestProperty("X-Requested-With", "XMLHttpRequest")
            conn.setRequestProperty("Accept", "application/json, text/plain, */*")
            val cookies = safeGetCookie(targetUrl)
            if (cookies.isNotBlank()) {
                conn.setRequestProperty("Cookie", cookies)
            }

            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(body)
                writer.flush()
            }

            val code = conn.responseCode
            saveResponseCookies(targetUrl, conn)
            val stream = if (code in 200..399) conn.inputStream else conn.errorStream
            val respBody = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()

            JSONObject()
                .put("ok", code in 200..299)
                .put("status", code)
                .put("contentType", conn.contentType ?: "application/json")
                .put("body", respBody)
                .toString()
        } catch (ex: Exception) {
            JSONObject()
                .put("ok", false)
                .put("status", 0)
                .put("body", "")
                .put("error", ex.javaClass.simpleName)
                .toString()
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * Injected safely into local router pages so jQuery/XHR/fetch POSTs route over Wi-Fi Network.openConnection()
     * while mobile cellular data stays enabled. Passes through FormData / file uploads natively.
     */
    fun buildAjaxPostHookJs(): String {
        return """
            (function(){
              if (window.__zltWifiAjaxHooked || !window.ZltWifiPostBridge) return;
              window.__zltWifiAjaxHooked = true;
              var isLocalRouterUrl = function(u) {
                try {
                  var parsed = new URL(u, window.location.href);
                  return /^(192\.168\.|10\.|172\.(1[6-9]|2\d|3[01])\.)/.test(parsed.hostname);
                } catch(e) { return false; }
              };
              var NativeXHR = window.XMLHttpRequest;
              if (NativeXHR && NativeXHR.prototype) {
                var origOpen = NativeXHR.prototype.open;
                var origSend = NativeXHR.prototype.send;
                var origSetHeader = NativeXHR.prototype.setRequestHeader;
                NativeXHR.prototype.open = function(method, url) {
                  this.__zltMethod = (method || "GET").toUpperCase();
                  this.__zltUrl = url ? new URL(url, window.location.href).href : "";
                  this.__zltHeaders = {};
                  return origOpen.apply(this, arguments);
                };
                NativeXHR.prototype.setRequestHeader = function(k, v) {
                  if (this.__zltHeaders && k) this.__zltHeaders[k.toLowerCase()] = v;
                  return origSetHeader.apply(this, arguments);
                };
                NativeXHR.prototype.send = function(body) {
                  if (this.__zltMethod === "POST" && isLocalRouterUrl(this.__zltUrl) &&
                      (body === null || body === undefined || typeof body === "string" || body instanceof URLSearchParams)) {
                    var xhr = this;
                    var strBody = body instanceof URLSearchParams ? body.toString() : (body || "");
                    var ct = (this.__zltHeaders && this.__zltHeaders["content-type"]) || "application/x-www-form-urlencoded; charset=UTF-8";
                    setTimeout(function() {
                      try {
                        var resJson = JSON.parse(window.ZltWifiPostBridge.postOverWifi(xhr.__zltUrl, String(strBody), ct));
                        Object.defineProperty(xhr, "readyState", { configurable: true, get: function(){ return 4; } });
                        Object.defineProperty(xhr, "status", { configurable: true, get: function(){ return resJson.status || 0; } });
                        Object.defineProperty(xhr, "responseText", { configurable: true, get: function(){ return resJson.body || ""; } });
                        Object.defineProperty(xhr, "response", { configurable: true, get: function(){ return resJson.body || ""; } });
                        if (typeof xhr.onreadystatechange === "function") xhr.onreadystatechange();
                        if (resJson.status > 0 && typeof xhr.onload === "function") xhr.onload();
                        else if (resJson.status === 0 && typeof xhr.onerror === "function") xhr.onerror();
                      } catch(err) {
                        if (typeof xhr.onerror === "function") xhr.onerror(err);
                      }
                    }, 0);
                    return;
                  }
                  return origSend.apply(this, arguments);
                };
              }
            })();
        """.trimIndent()
    }

    fun openBoundConnection(wifiNetwork: Network?, urlObj: URL, fullUrl: String): HttpURLConnection {
        val conn = (if (wifiNetwork != null) {
            wifiNetwork.openConnection(urlObj)
        } else {
            urlObj.openConnection()
        }) as HttpURLConnection

        if (conn is HttpsURLConnection && RouterNetworkHelper.shouldProceedLocalSsl(fullUrl)) {
            val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            })
            val sslCtx = SSLContext.getInstance("TLS")
            sslCtx.init(null, trustAll, SecureRandom())
            conn.sslSocketFactory = sslCtx.socketFactory
            conn.setHostnameVerifier { hostname, _ -> RouterNetworkHelper.isPrivateLanIp(hostname) }
        }
        return conn
    }

    private fun safeGetCookie(url: String): String {
        return try {
            CookieManager.getInstance().getCookie(url).orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun saveResponseCookies(url: String, conn: HttpURLConnection) {
        try {
            val cm = CookieManager.getInstance()
            val setCookies = conn.headerFields?.entries
                ?.firstOrNull { it.key.equals("Set-Cookie", ignoreCase = true) }
                ?.value ?: return
            for (cookieVal in setCookies) {
                if (!cookieVal.isNullOrBlank()) {
                    cm.setCookie(url, cookieVal)
                }
            }
            cm.flush()
        } catch (_: Exception) {
        }
    }

    private fun extractCharset(contentType: String): String {
        val match = Regex("charset=([A-Za-z0-9_-]+)", RegexOption.IGNORE_CASE).find(contentType)
        return match?.groupValues?.get(1) ?: "UTF-8"
    }

    private fun inferMimeType(url: String): String {
        val path = url.substringBefore('?').substringBefore('#').lowercase(Locale.US)
        return when {
            path.endsWith(".js") -> "application/javascript"
            path.endsWith(".css") -> "text/css"
            path.endsWith(".json") -> "application/json"
            path.endsWith(".png") -> "image/png"
            path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
            path.endsWith(".svg") -> "image/svg+xml"
            path.endsWith(".gif") -> "image/gif"
            path.endsWith(".ico") -> "image/x-icon"
            path.endsWith(".woff2") -> "font/woff2"
            path.endsWith(".woff") -> "font/woff"
            path.endsWith(".ttf") -> "font/ttf"
            else -> "text/html"
        }
    }
}
