package com.example

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
  fun telemetryParser_parsesSpeedUsageDevicesAndComputesPerDeviceDeltaSpeed() {
    val jsonPoll1 = """
      {
        "network_type": "LTE",
        "lte_band": "28",
        "signalbar": "4",
        "wan_active_ip": "10.55.12.9",
        "realtime_rx_thrpt": "524288",
        "realtime_tx_thrpt": "131072",
        "realtime_rx_bytes": "10485760",
        "realtime_tx_bytes": "2097152",
        "realtime_time": "3661",
        "monthly_rx_bytes": "1073741824",
        "monthly_tx_bytes": "268435456",
        "total_rx_bytes": "5368709120",
        "total_tx_bytes": "1073741824",
        "station_list": [
          {
            "hostname": "Galaxy-S24",
            "ip_addr": "192.168.0.105",
            "mac_addr": "aa:bb:cc:11:22:33",
            "connect_type": "2.4G",
            "rx_bytes": "1000000",
            "tx_bytes": "200000",
            "link_rate": "144"
          }
        ],
        "lan_station_list": [
          {
            "hostname": "Office-PC",
            "ip_addr": "192.168.0.120",
            "mac_addr": "dd:ee:ff:44:55:66"
          }
        ]
      }
    """.trimIndent()

    val snap1 = RouterTelemetryParser.parsePayload(
      rawJson = jsonPoll1,
      routerUrl = "http://192.168.0.1/",
      nowMs = 10_000L
    )

    assertTrue(snap1.sourceAvailable)
    assertEquals(524288L, snap1.speed.downloadBytesPerSec)
    assertEquals(131072L, snap1.speed.uploadBytesPerSec)
    assertEquals("Band 28", snap1.speed.band)
    assertEquals(10485760L + 2097152L, snap1.usage.sessionTotalBytes)
    assertEquals(2, snap1.devices.size)

    val phone1 = snap1.devices.first { it.name == "Galaxy-S24" }
    assertEquals("AA:BB:CC:11:22:33", phone1.macAddress)
    assertEquals(1_200_000L, phone1.totalBytes)
    assertEquals(144, phone1.linkRateMbps)

    val pc1 = snap1.devices.first { it.name == "Office-PC" }
    assertNull(pc1.totalBytes)
    assertNull(pc1.downloadBps)

    // Second poll 2 seconds later with +400,000 rx_bytes and +100,000 tx_bytes
    val jsonPoll2 = jsonPoll1
      .replace("\"rx_bytes\": \"1000000\"", "\"rx_bytes\": \"1400000\"")
      .replace("\"tx_bytes\": \"200000\"", "\"tx_bytes\": \"300000\"")

    val snap2 = RouterTelemetryParser.parsePayload(
      rawJson = jsonPoll2,
      routerUrl = "http://192.168.0.1/",
      previousSnapshot = snap1,
      nowMs = 12_000L
    )

    val phone2 = snap2.devices.first { it.name == "Galaxy-S24" }
    assertNotNull(phone2.downloadBps)
    assertEquals(200_000L, phone2.downloadBps)
    assertEquals(50_000L, phone2.uploadBps)
  }

  @Test
  fun telemetryFormatter_usesWesternDigitsAndUnits() {
    assertEquals("1.00 MB", TelemetryFormatter.formatBytes(1024L * 1024L))
    assertEquals("4.00 Mbps", TelemetryFormatter.formatSpeedBitsPerSec(500_000L))
    assertEquals("488.3 KB/s", TelemetryFormatter.formatSpeedBytesPerSec(500_000L))
    assertEquals("01:01:01", TelemetryFormatter.formatDuration(3661L))
  }

  @Test
  fun manifestAndSecurityConfig_enableCleartextAndServiceAndAvoidLocationPermission() {
    val manifest = File("src/main/AndroidManifest.xml").takeIf { it.exists() }
      ?: File("app/src/main/AndroidManifest.xml")
    assertTrue(manifest.exists())
    val manifestXml = manifest.readText()
    assertTrue(manifestXml.contains("android.permission.INTERNET"))
    assertTrue(manifestXml.contains("android.permission.ACCESS_NETWORK_STATE"))
    assertTrue(manifestXml.contains("android.permission.ACCESS_WIFI_STATE"))
    assertTrue(manifestXml.contains("android.permission.POST_NOTIFICATIONS"))
    assertTrue(manifestXml.contains("android.permission.FOREGROUND_SERVICE_DATA_SYNC"))
    assertTrue(manifestXml.contains("SpeedMonitorService"))
    assertTrue(manifestXml.contains("android:foregroundServiceType=\"dataSync\""))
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
