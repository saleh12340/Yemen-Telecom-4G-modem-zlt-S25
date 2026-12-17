package com.example

import android.content.Context

class RouterPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var customGatewayIp: String
        get() {
            val saved = prefs.getString(KEY_CUSTOM_GATEWAY_IP, "").orEmpty().trim()
            return if (RouterNetworkHelper.isPrivateLanIp(saved)) saved else ""
        }
        set(value) {
            val clean = value.trim()
            prefs.edit().putString(
                KEY_CUSTOM_GATEWAY_IP,
                if (RouterNetworkHelper.isPrivateLanIp(clean)) clean else ""
            ).apply()
        }

    var lastResolvedRouterUrl: String
        get() {
            val saved = prefs.getString(KEY_LAST_ROUTER_URL, RouterNetworkHelper.DEFAULT_ROUTER_URL).orEmpty()
            return if (RouterNetworkHelper.isLocalRouterUrl(saved)) saved else RouterNetworkHelper.DEFAULT_ROUTER_URL
        }
        set(value) {
            if (RouterNetworkHelper.isLocalRouterUrl(value)) {
                prefs.edit().putString(KEY_LAST_ROUTER_URL, value).apply()
            }
        }

    var preferredScheme: String
        get() {
            return when (prefs.getString(KEY_PREFERRED_SCHEME, SCHEME_AUTO)) {
                SCHEME_HTTP -> SCHEME_HTTP
                SCHEME_HTTPS -> SCHEME_HTTPS
                else -> SCHEME_AUTO
            }
        }
        set(value) {
            val clean = when (value.lowercase()) {
                SCHEME_HTTP -> SCHEME_HTTP
                SCHEME_HTTPS -> SCHEME_HTTPS
                else -> SCHEME_AUTO
            }
            prefs.edit().putString(KEY_PREFERRED_SCHEME, clean).apply()
        }

    var arabicTranslationEnabled: Boolean
        get() = prefs.getBoolean(KEY_ARABIC_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_ARABIC_ENABLED, value).apply()
        }

    var speedNotificationEnabled: Boolean
        get() = prefs.getBoolean(KEY_SPEED_NOTIFICATION_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_SPEED_NOTIFICATION_ENABLED, value).apply()
        }

    var monitorIntervalMs: Long
        get() = prefs.getLong(KEY_MONITOR_INTERVAL_MS, 2500L).coerceIn(1000L, 10_000L)
        set(value) {
            prefs.edit().putLong(KEY_MONITOR_INTERVAL_MS, value.coerceIn(1000L, 10_000L)).apply()
        }

    var monthlyAlertPercent: Int
        get() = prefs.getInt(KEY_MONTHLY_ALERT_PERCENT, 85).coerceIn(50, 99)
        set(value) {
            prefs.edit().putInt(KEY_MONTHLY_ALERT_PERCENT, value.coerceIn(50, 99)).apply()
        }

    var dailyAlertMb: Long
        get() = prefs.getLong(KEY_DAILY_ALERT_MB, 3072L).coerceIn(200L, 102_400L)
        set(value) {
            prefs.edit().putLong(KEY_DAILY_ALERT_MB, value.coerceIn(200L, 102_400L)).apply()
        }

    companion object {
        private const val PREFS_NAME = "zlt_s25_router_prefs"
        private const val KEY_CUSTOM_GATEWAY_IP = "custom_gateway_ip"
        private const val KEY_LAST_ROUTER_URL = "last_resolved_router_url"
        private const val KEY_PREFERRED_SCHEME = "preferred_scheme"
        private const val KEY_ARABIC_ENABLED = "arabic_translation_enabled"
        private const val KEY_SPEED_NOTIFICATION_ENABLED = "speed_notification_enabled"
        private const val KEY_MONITOR_INTERVAL_MS = "monitor_interval_ms"
        private const val KEY_MONTHLY_ALERT_PERCENT = "monthly_alert_percent"
        private const val KEY_DAILY_ALERT_MB = "daily_alert_mb"

        const val SCHEME_AUTO = "auto"
        const val SCHEME_HTTP = "http"
        const val SCHEME_HTTPS = "https"
    }
}
