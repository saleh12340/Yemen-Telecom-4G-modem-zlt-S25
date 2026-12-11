package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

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
}
