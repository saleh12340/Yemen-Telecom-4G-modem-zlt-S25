package com.example

import com.sun.net.httpserver.HttpServer
import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext

class ExampleUnitTest {

  @Test
  fun privateLanIpGuard_acceptsRfc1918AndRejectsPublicIps() {
    assertTrue(RouterNativeBridge.isPrivateLanIp("192.168.0.1"))
    assertTrue(RouterNativeBridge.isPrivateLanIp("192.168.1.254"))
    assertTrue(RouterNativeBridge.isPrivateLanIp("10.0.0.1"))
    assertTrue(RouterNativeBridge.isPrivateLanIp("172.16.5.1"))

    assertFalse(RouterNativeBridge.isPrivateLanIp("8.8.8.8"))
    assertFalse(RouterNativeBridge.isPrivateLanIp("169.254.169.254"))
    assertFalse(RouterNativeBridge.isPrivateLanIp("127.0.0.1"))
    assertFalse(RouterNativeBridge.isPrivateLanIp("172.32.0.1"))
    assertFalse(RouterNativeBridge.isPrivateLanIp("invalid-ip"))
  }

  @Test
  fun intToIpv4_convertsLittleEndianDhcpGateway() {
    // 192.168.0.1 in little-endian int = 0x0100A8C0
    assertEquals("192.168.0.1", RouterNativeBridge.intToIpv4(0x0100A8C0))
  }

  @Test
  fun bundledWebAssets_containAllNineSectionsAndNoExternalCdn() {
    val wwwDir = File("src/main/assets/www").takeIf { it.exists() }
      ?: File("app/src/main/assets/www")
    val htmlFile = File(wwwDir, "index.html")
    assertTrue("index.html must exist", htmlFile.exists())
    val html = htmlFile.readText()

    val sections = listOf(
      "sec-home", "sec-lte", "sec-wifi", "sec-devices",
      "sec-signal", "sec-sms", "sec-usage", "sec-admin", "sec-settings"
    )
    sections.forEach { sec ->
      assertTrue("Missing section $sec", html.contains("id=\"$sec\""))
    }
    assertTrue(html.contains("dir=\"rtl\""))
    assertFalse("Must not depend on external Google Fonts CDN", html.contains("fonts.googleapis.com"))

    listOf(
      "css/style.css",
      "js/storage-manager.js",
      "js/security-manager.js",
      "js/router-discovery.js",
      "js/router-client.js",
      "js/charts.js",
      "js/app.js"
    ).forEach { rel ->
      assertTrue("Missing asset $rel", File(wwwDir, rel).exists())
    }
  }

  @Test
  fun securityConfig_blocksGlobalCleartext() {
    val secFile = File("src/main/res/xml/network_security_config.xml").takeIf { it.exists() }
      ?: File("app/src/main/res/xml/network_security_config.xml")
    assertTrue(secFile.exists())
    val xml = secFile.readText()
    assertTrue(xml.contains("<base-config cleartextTrafficPermitted=\"false\">"))
    assertTrue(xml.contains("192.168.0.1"))
  }

  @Test
  fun executeHttp_followsSameHostRedirectPersistsCookiesAndClearsOnLogout() {
    val seenCookieOnSecondCall = AtomicReference("")
    val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
    server.createContext("/start") { ex ->
      ex.responseHeaders.add("Set-Cookie", "zlt_sid=token123; Path=/; HttpOnly")
      ex.responseHeaders.add("Location", "/index.html")
      ex.sendResponseHeaders(302, -1)
      ex.close()
    }
    server.createContext("/index.html") { ex ->
      seenCookieOnSecondCall.set(ex.requestHeaders.getFirst("Cookie") ?: "")
      val bytes = "{\"wa_inner_version\":\"V3T/512M\"}".toByteArray(StandardCharsets.UTF_8)
      ex.sendResponseHeaders(200, bytes.size.toLong())
      ex.responseBody.use { it.write(bytes) }
    }
    server.start()
    try {
      val client = RouterHttpClient(hostValidator = { it == "127.0.0.1" })
      val res = client.executeHttp(
        method = "GET",
        ip = "127.0.0.1",
        scheme = "http",
        path = "/start",
        explicitPort = server.address.port
      )
      assertTrue(res.ok)
      assertEquals(200, res.status)
      assertTrue(res.redirected)
      assertEquals("/index.html", res.effectivePath)
      assertTrue(seenCookieOnSecondCall.get().contains("zlt_sid=token123"))
      assertEquals(1, client.getCookieCount("127.0.0.1"))

      // Second request should replay cookie
      client.executeHttp(
        method = "GET",
        ip = "127.0.0.1",
        scheme = "http",
        path = "/index.html",
        explicitPort = server.address.port
      )
      assertTrue(seenCookieOnSecondCall.get().contains("zlt_sid=token123"))

      // Logout clears cookies
      client.clearSessionCookies("127.0.0.1")
      assertEquals(0, client.getCookieCount("127.0.0.1"))
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun executeHttp_blocksExternalRedirects() {
    val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
    server.createContext("/") { ex ->
      ex.responseHeaders.add("Location", "https://external.invalid/phish")
      ex.sendResponseHeaders(302, -1)
      ex.close()
    }
    server.start()
    try {
      val client = RouterHttpClient(hostValidator = { it == "127.0.0.1" })
      val res = client.executeHttp(
        method = "GET",
        ip = "127.0.0.1",
        scheme = "http",
        path = "/",
        explicitPort = server.address.port
      )
      assertFalse(res.ok)
      assertEquals("EXTERNAL_REDIRECT_BLOCKED", res.errorCode)
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun executeHttp_detectsSocketTimeoutSeparately() {
    val serverSocket = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
    val acceptThread = Thread {
      try {
        val sock = serverSocket.accept()
        Thread.sleep(600)
        sock.close()
      } catch (_: Exception) {
      }
    }
    acceptThread.start()
    try {
      val client = RouterHttpClient(hostValidator = { it == "127.0.0.1" })
      val res = client.executeHttp(
        method = "GET",
        ip = "127.0.0.1",
        scheme = "http",
        path = "/",
        connectTimeoutMs = 500,
        readTimeoutMs = 150,
        explicitPort = serverSocket.localPort
      )
      assertFalse(res.ok)
      assertEquals("TIMEOUT", res.errorCode)
    } finally {
      serverSocket.close()
      acceptThread.join(1000)
    }
  }

  @Test
  fun httpsSelfSigned_requiresOptInFingerprintAndRejectsMismatch() {
    val (ksFile, sslContext) = createEphemeralSelfSignedSslContext()
    val httpsServer = HttpsServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
    httpsServer.httpsConfigurator = HttpsConfigurator(sslContext)
    httpsServer.createContext("/") { ex ->
      val body = "<html><title>ZLT S25</title></html>".toByteArray(StandardCharsets.UTF_8)
      ex.sendResponseHeaders(200, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }
    httpsServer.createContext("/reqproc/proc_get") { ex ->
      val body = "{\"wa_inner_version\":\"V3T/512M\",\"model_name\":\"ZLT S25\"}".toByteArray(StandardCharsets.UTF_8)
      ex.sendResponseHeaders(200, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }
    httpsServer.executor = Executors.newSingleThreadExecutor()
    httpsServer.start()

    try {
      val pinned = AtomicReference<String?>(null)
      val client = RouterHttpClient(
        hostValidator = { it == "127.0.0.1" },
        trustedFingerprintProvider = { pinned.get() }
      )

      // 1. Without opt-in trust, self-signed HTTPS fails cleanly with SSL_SELF_SIGNED + SHA-256 fingerprint
      val untrustedRes = client.executeHttp(
        method = "GET",
        ip = "127.0.0.1",
        scheme = "https",
        path = "/",
        explicitPort = httpsServer.address.port
      )
      assertFalse(untrustedRes.ok)
      assertEquals("SSL_SELF_SIGNED", untrustedRes.errorCode)
      val fp = untrustedRes.certFingerprint
      assertTrue("Fingerprint must be SHA-256 colon hex", fp.matches(Regex("^([0-9A-F]{2}:){31}[0-9A-F]{2}$")))

      // 2. With mismatched fingerprint, rejects with SSL_CERT_MISMATCH
      pinned.set("00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:AA:BB:CC:DD:EE:FF")
      val mismatchRes = client.executeHttp(
        method = "GET",
        ip = "127.0.0.1",
        scheme = "https",
        path = "/",
        explicitPort = httpsServer.address.port
      )
      assertFalse(mismatchRes.ok)
      assertEquals("SSL_CERT_MISMATCH", mismatchRes.errorCode)

      // 3. With matching pinned fingerprint, HTTPS succeeds & probe detects Tozed reqproc endpoint
      pinned.set(fp)
      val probe = client.probeRouter("127.0.0.1", preferredPort = httpsServer.address.port)
      assertTrue(probe.reachable)
      assertEquals("https", probe.scheme)
      assertEquals("tozed_reqproc", probe.apiType)
      assertEquals("/reqproc/proc_get", probe.apiEndpointGet)
      assertTrue(probe.firmwareData.contains("V3T/512M"))
    } finally {
      httpsServer.stop(0)
      ksFile.delete()
    }
  }

  @Test
  fun probeRouter_detectsWebHtmlOnlyWhenApisUnsupported() {
    val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
    server.createContext("/") { ex ->
      val html = "<html><head><title>ZLT S25 Gateway</title></head><body><form action='/custom_login'></form></body></html>"
        .toByteArray(StandardCharsets.UTF_8)
      ex.sendResponseHeaders(200, html.size.toLong())
      ex.responseBody.use { it.write(html) }
    }
    server.createContext("/goform/goform_get_cmd_process") { ex ->
      ex.sendResponseHeaders(404, -1)
      ex.close()
    }
    server.createContext("/reqproc/proc_get") { ex ->
      ex.sendResponseHeaders(404, -1)
      ex.close()
    }
    server.start()
    try {
      val client = RouterHttpClient(hostValidator = { it == "127.0.0.1" })
      val probe = client.probeRouter("127.0.0.1", preferredPort = server.address.port)
      assertTrue(probe.reachable)
      assertEquals("web_html_only", probe.apiType)
      assertEquals("ZLT S25 Gateway", probe.htmlTitle)
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun parseRawHttpResponse_decodesChunkedTransferEncoding() {
    val raw = (
      "HTTP/1.1 200 OK\r\n" +
        "Transfer-Encoding: chunked\r\n" +
        "Set-Cookie: sid=xyz; Path=/\r\n" +
        "\r\n" +
        "1a\r\n{\"wa_inner_version\":\"V3T\"}\r\n0\r\n\r\n"
      ).toByteArray(StandardCharsets.UTF_8)

    val parsed = RouterHttpClient.parseRawHttpResponse(raw)
    assertEquals(200, parsed.statusCode)
    assertEquals(listOf("sid=xyz; Path=/"), parsed.setCookies)
    assertEquals("{\"wa_inner_version\":\"V3T\"}", parsed.body)
  }

  @Test
  fun networkTransport_fallsBackToDefaultWhenPrimaryFails() {
    val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
    server.createContext("/ping") { ex ->
      val body = "{\"ok\":true}".toByteArray(StandardCharsets.UTF_8)
      ex.sendResponseHeaders(200, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }
    server.start()
    try {
      val fallbackTransport = object : RouterHttpClient.NetworkTransport {
        override fun openConnection(url: URL): RouterHttpClient.NetworkTransport.OpenResult {
          throw ConnectException("Simulated Wi-Fi binding failure")
        }

        override fun createSocket(host: String, port: Int, timeoutMs: Int): Socket =
          Socket().apply { connect(InetSocketAddress(host, port), timeoutMs) }

        override fun supportsFallbackRetry(): Boolean = true

        override fun openFallbackConnection(url: URL): RouterHttpClient.NetworkTransport.OpenResult {
          return RouterHttpClient.NetworkTransport.OpenResult(
            url.openConnection() as HttpURLConnection,
            "default_fallback"
          )
        }
      }
      val client = RouterHttpClient(
        transport = fallbackTransport,
        hostValidator = { it == "127.0.0.1" }
      )
      val res = client.executeHttp(
        method = "GET",
        ip = "127.0.0.1",
        scheme = "http",
        path = "/ping",
        explicitPort = server.address.port
      )
      assertTrue(res.ok)
      assertEquals("default_fallback", res.transportUsed)
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun networkTransport_recordsWifiNetworkBoundTransportLabel() {
    val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
    server.createContext("/status") { ex ->
      val body = "{\"wa_inner_version\":\"V3T/512M\"}".toByteArray(StandardCharsets.UTF_8)
      ex.sendResponseHeaders(200, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }
    server.start()
    try {
      val wifiTransport = object : RouterHttpClient.NetworkTransport {
        override fun openConnection(url: URL): RouterHttpClient.NetworkTransport.OpenResult {
          return RouterHttpClient.NetworkTransport.OpenResult(
            url.openConnection() as HttpURLConnection,
            "wifi_network_bound"
          )
        }

        override fun createSocket(host: String, port: Int, timeoutMs: Int): Socket =
          Socket().apply { connect(InetSocketAddress(host, port), timeoutMs) }
      }
      val client = RouterHttpClient(
        transport = wifiTransport,
        hostValidator = { it == "127.0.0.1" }
      )
      val res = client.executeHttp(
        method = "GET",
        ip = "127.0.0.1",
        scheme = "http",
        path = "/status",
        explicitPort = server.address.port
      )
      assertTrue(res.ok)
      assertEquals("wifi_network_bound", res.transportUsed)
    } finally {
      server.stop(0)
    }
  }

  @Test
  fun probeRouter_extractsLoginHintsAndSnippet() {
    val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 0)
    server.createContext("/") { ex ->
      val html = "<html><head><title>ZLT S25</title><script src=\"/js/login.js\"></script></head><body></body></html>"
        .toByteArray(StandardCharsets.UTF_8)
      ex.sendResponseHeaders(200, html.size.toLong())
      ex.responseBody.use { it.write(html) }
    }
    server.createContext("/js/login.js") { ex ->
      val js = """
        function doLogin(pwd, ld, rd) {
          var p = hex_sha256(hex_sha256(pwd).toUpperCase() + ld).toUpperCase();
          return post('/reqproc/proc_post', { goformId: 'LOGIN', password: p, AD: hex_md5(rd) });
        }
      """.trimIndent().toByteArray(StandardCharsets.UTF_8)
      ex.sendResponseHeaders(200, js.size.toLong())
      ex.responseBody.use { it.write(js) }
    }
    server.createContext("/reqproc/proc_get") { ex ->
      val body = "{\"wa_inner_version\":\"V3T/512M\",\"LD\":\"ABCD\",\"RD\":\"1234\"}"
        .toByteArray(StandardCharsets.UTF_8)
      ex.sendResponseHeaders(200, body.size.toLong())
      ex.responseBody.use { it.write(body) }
    }
    server.start()
    try {
      val client = RouterHttpClient(hostValidator = { it == "127.0.0.1" })
      val probe = client.probeRouter("127.0.0.1", preferredPort = server.address.port)
      assertTrue(probe.reachable)
      assertEquals("tozed_reqproc", probe.apiType)
      assertTrue(probe.loginHints.contains("hex_sha256"))
      assertTrue(probe.loginHints.contains("toUpperCase"))
      assertTrue(probe.loginSnippet.contains("goformId: 'LOGIN'"))
    } finally {
      server.stop(0)
    }
  }

  private fun createEphemeralSelfSignedSslContext(): Pair<File, SSLContext> {
    val ksFile = File.createTempFile("zlt-test-cert-", ".p12")
    ksFile.delete()
    val keytoolBin = File(System.getProperty("java.home"), "bin/keytool").takeIf { it.exists() }?.absolutePath
      ?: "keytool"
    val password = "changeit"
    val proc = ProcessBuilder(
      keytoolBin, "-genkeypair",
      "-alias", "zltrouter",
      "-keyalg", "RSA",
      "-keysize", "2048",
      "-validity", "10",
      "-storetype", "PKCS12",
      "-keystore", ksFile.absolutePath,
      "-storepass", password,
      "-keypass", password,
      "-dname", "CN=127.0.0.1,O=ZLT Test,C=YE"
    ).redirectErrorStream(true).start()
    val exit = proc.waitFor()
    assertEquals("keytool failed: ${proc.inputStream.bufferedReader().readText()}", 0, exit)

    val ks = KeyStore.getInstance("PKCS12")
    ksFile.inputStream().use { ks.load(it, password.toCharArray()) }
    val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
    kmf.init(ks, password.toCharArray())
    val sslCtx = SSLContext.getInstance("TLS")
    sslCtx.init(kmf.keyManagers, null, null)
    return Pair(ksFile, sslCtx)
  }
}
