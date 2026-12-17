package com.example

import android.net.Network
import android.webkit.CookieManager
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Real telemetry client for ZLT S25 (Tozed reqproc / goform) routers.
 * Works both inside the authenticated WebView session and directly via Wi-Fi Network binding.
 */
object RouterTelemetryClient {

    private const val TOZED_CMD_FIELDS =
        "loginfo,modem_main_state,network_type,lte_band,band,signalbar,lte_rsrp,lte_rsrq,lte_sinr," +
            "wan_ipaddr,wan_active_ip,ipv4_wan_ipaddr," +
            "realtime_tx_thrpt,realtime_rx_thrpt,down_speed,up_speed," +
            "realtime_tx_bytes,realtime_rx_bytes,realtime_time," +
            "monthly_tx_bytes,monthly_rx_bytes,monthly_time," +
            "total_tx_bytes,total_rx_bytes,total_time," +
            "data_volume_limit_switch,data_volume_limit_size," +
            "station_list,lan_station_list,wifi_station_list,wlan_sta_list," +
            "dhcp_list,arp_list,attached_devices,client_list,online_device_list,device_list,dev_list"

    val TELEMETRY_RELATIVE_PATHS = listOf(
        "/reqproc/proc_get?isTest=false&cmd=$TOZED_CMD_FIELDS&multi_data=1",
        "/goform/goform_get_cmd_process?isTest=false&cmd=$TOZED_CMD_FIELDS&multi_data=1"
    )

    fun buildWebViewFetchJs(): String {
        val pathsJson = TELEMETRY_RELATIVE_PATHS.joinToString(",") { "\"$it\"" }
        return """
            (function() {
              if (window.__zltTelemetryBusy) return;
              window.__zltTelemetryBusy = true;
              var paths = [$pathsJson];
              var tryNext = function(idx) {
                if (idx >= paths.length) {
                  window.__zltTelemetryBusy = false;
                  if (window.ZltTelemetryBridge) {
                    window.ZltTelemetryBridge.onTelemetryJson("");
                  }
                  return;
                }
                fetch(paths[idx] + "&_=" + Date.now(), {
                  method: "GET",
                  credentials: "include",
                  cache: "no-store",
                  headers: { "Accept": "application/json, text/plain, */*", "X-Requested-With": "XMLHttpRequest" }
                }).then(function(resp) {
                  if (!resp.ok) throw new Error("HTTP " + resp.status);
                  return resp.text();
                }).then(function(txt) {
                  var trimmed = (txt || "").trim();
                  if (trimmed.indexOf("{") === 0) {
                    window.__zltTelemetryBusy = false;
                    if (window.ZltTelemetryBridge) {
                      window.ZltTelemetryBridge.onTelemetryJson(trimmed);
                    }
                  } else {
                    tryNext(idx + 1);
                  }
                }).catch(function() {
                  tryNext(idx + 1);
                });
              };
              tryNext(0);
            })();
        """.trimIndent()
    }

    fun fetchDirectlyOverWifi(
        wifiNetwork: Network?,
        routerUrl: String,
        previousSnapshot: RouterTelemetrySnapshot?
    ): RouterTelemetrySnapshot {
        val scheme = RouterNetworkHelper.extractScheme(routerUrl).ifBlank { "http" }
        val host = RouterNetworkHelper.extractHost(routerUrl)
            .takeIf { RouterNetworkHelper.isPrivateLanIp(it) }
            ?: RouterNetworkHelper.DEFAULT_GATEWAY_IP
        val baseUrl = RouterNetworkHelper.buildRouterUrl(scheme, host, "/").removeSuffix("/")

        val cookies = try {
            CookieManager.getInstance().getCookie(baseUrl).orEmpty()
        } catch (_: Exception) {
            ""
        }

        var lastError = ""
        for (relPath in TELEMETRY_RELATIVE_PATHS) {
            val fullUrl = "$baseUrl$relPath&_=${System.currentTimeMillis()}"
            var conn: HttpURLConnection? = null
            try {
                val urlObj = URL(fullUrl)
                conn = (if (wifiNetwork != null) {
                    wifiNetwork.openConnection(urlObj)
                } else {
                    urlObj.openConnection()
                }) as HttpURLConnection

                conn.connectTimeout = 3000
                conn.readTimeout = 3500
                conn.requestMethod = "GET"
                conn.setRequestProperty("Accept", "application/json, text/plain, */*")
                conn.setRequestProperty("X-Requested-With", "XMLHttpRequest")
                conn.setRequestProperty("Referer", "$baseUrl/")
                if (cookies.isNotBlank()) {
                    conn.setRequestProperty("Cookie", cookies)
                }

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

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = if (stream != null) {
                    BufferedReader(InputStreamReader(stream, StandardCharsets.UTF_8)).use { it.readText() }
                } else {
                    ""
                }

                if (code in 200..299 && body.trim().startsWith("{")) {
                    return RouterTelemetryParser.parsePayload(
                        rawJson = body,
                        routerUrl = "$baseUrl/",
                        previousSnapshot = previousSnapshot
                    )
                } else if (code == 401 || code == 403) {
                    return RouterTelemetrySnapshot(
                        sourceAvailable = false,
                        requiresLogin = true,
                        routerUrl = "$baseUrl/",
                        errorMessage = "يرجى تسجيل الدخول في تبويب «لوحة الراوتر» لعرض البيانات."
                    )
                }
            } catch (ex: Exception) {
                lastError = ex.localizedMessage ?: ex.javaClass.simpleName
            } finally {
                conn?.disconnect()
            }
        }

        return RouterTelemetrySnapshot(
            sourceAvailable = false,
            requiresLogin = false,
            routerUrl = "$baseUrl/",
            errorMessage = lastError.ifBlank { "تعذر قراءة بيانات القياس من الراوتر ($host)." }
        )
    }
}
