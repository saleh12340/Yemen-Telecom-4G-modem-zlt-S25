package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ExampleUnitTest {

  @Test
  fun privateLanIp_acceptsRouterIpsAndRejectsExternalHosts() {
    assertTrue(RouterNetworkHelper.isPrivateLanIp("192.168.0.1"))
    assertTrue(RouterNetworkHelper.isPrivateLanIp("192.168.1.1"))
    assertTrue(RouterNetworkHelper.isPrivateLanIp("10.0.0.1"))
    assertTrue(RouterNetworkHelper.isPrivateLanIp("172.16.0.1"))

    assertFalse(RouterNetworkHelper.isPrivateLanIp("8.8.8.8"))
    assertFalse(RouterNetworkHelper.isPrivateLanIp("127.0.0.1"))
    assertFalse(RouterNetworkHelper.isPrivateLanIp("example.com"))
    assertFalse(RouterNetworkHelper.isPrivateLanIp(""))
  }

  @Test
  fun sslProceed_isAllowedOnlyForLocalRouterLanHosts() {
    assertTrue(RouterNetworkHelper.shouldProceedLocalSsl("https://192.168.0.1/index.html"))
    assertTrue(RouterNetworkHelper.shouldProceedLocalSsl("https://192.168.1.1/"))
    assertFalse(RouterNetworkHelper.shouldProceedLocalSsl("https://google.com/"))
    assertFalse(RouterNetworkHelper.shouldProceedLocalSsl("https://127.0.0.1/"))
    assertFalse(RouterNetworkHelper.shouldProceedLocalSsl(null))
  }

  @Test
  fun alternateSchemeUrl_togglesBetweenHttpAndHttpsOnRouterHost() {
    assertEquals(
      "https://192.168.0.1/",
      RouterNetworkHelper.buildAlternateSchemeUrl("http://192.168.0.1/login.html")
    )
    assertEquals(
      "http://192.168.0.1/",
      RouterNetworkHelper.buildAlternateSchemeUrl("https://192.168.0.1/")
    )
    assertEquals(
      "https://192.168.1.1/",
      RouterNetworkHelper.buildAlternateSchemeUrl("http://192.168.1.1/")
    )
  }

  @Test
  fun manifestAndSecurityConfig_enableCleartextAndAvoidLocationPermission() {
    val manifest = File("src/main/AndroidManifest.xml").takeIf { it.exists() }
      ?: File("app/src/main/AndroidManifest.xml")
    assertTrue(manifest.exists())
    val manifestXml = manifest.readText()
    assertTrue(manifestXml.contains("android.permission.INTERNET"))
    assertTrue(manifestXml.contains("android.permission.ACCESS_NETWORK_STATE"))
    assertTrue(manifestXml.contains("android.permission.ACCESS_WIFI_STATE"))
    assertTrue(manifestXml.contains("android:usesCleartextTraffic=\"true\""))
    assertTrue(manifestXml.contains("android.webkit.WebView.MetricsOptOut"))
    assertFalse("Location permission must not be requested", manifestXml.contains("ACCESS_FINE_LOCATION"))

    val secConfig = File("src/main/res/xml/network_security_config.xml").takeIf { it.exists() }
      ?: File("app/src/main/res/xml/network_security_config.xml")
    assertTrue(secConfig.exists())
    val secXml = secConfig.readText()
    assertTrue(secXml.contains("cleartextTrafficPermitted=\"true\""))
    assertTrue(secXml.contains("192.168.0.1"))
  }

  @Test
  fun bundledAssets_includeTranslatorScriptAndAmiriFont() {
    val translatorFile = File("src/main/assets/www/js/router-translator.js").takeIf { it.exists() }
      ?: File("app/src/main/assets/www/js/router-translator.js")
    assertTrue("Translator script must exist", translatorFile.exists())
    assertTrue(translatorFile.readText().contains("RouterPageTranslator"))

    val amiriFont = File("src/main/res/font/amiri.ttf").takeIf { it.exists() }
      ?: File("app/src/main/res/font/amiri.ttf")
    assertTrue("Amiri font resource must exist", amiriFont.exists())
  }
}
