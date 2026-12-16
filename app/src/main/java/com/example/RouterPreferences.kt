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

    companion object {
        private const val PREFS_NAME = "zlt_s25_router_prefs"
        private const val KEY_CUSTOM_GATEWAY_IP = "custom_gateway_ip"
        private const val KEY_PREFERRED_SCHEME = "preferred_scheme"
        private const val KEY_ARABIC_ENABLED = "arabic_translation_enabled"

        const val SCHEME_AUTO = "auto"
        const val SCHEME_HTTP = "http"
        const val SCHEME_HTTPS = "https"
    }
}
