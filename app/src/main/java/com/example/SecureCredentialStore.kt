package com.example

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts saved router profiles using Android KeyStore (AES-256-GCM)
 * so credentials are never stored in plaintext SharedPreferences or WebView localStorage.
 */
class SecureCredentialStore(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry
        if (existing != null) {
            return existing.secretKey
        }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encrypt(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(1 + iv.size + cipherBytes.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(cipherBytes, 0, combined, 1 + iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        if (combined.size < 14) return ""
        val ivLen = combined[0].toInt() and 0xFF
        if (combined.size <= 1 + ivLen) return ""
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val cipherBytes = combined.copyOfRange(1 + ivLen, combined.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
        val plainBytes = cipher.doFinal(cipherBytes)
        return String(plainBytes, StandardCharsets.UTF_8)
    }

    fun saveProfile(
        ip: String,
        scheme: String,
        username: String,
        password: String,
        ssidHint: String,
        rememberPassword: Boolean
    ): Boolean {
        return try {
            val profiles = loadProfilesInternal()
            val updated = JSONArray()
            var replaced = false
            for (i in 0 until profiles.length()) {
                val item = profiles.optJSONObject(i) ?: continue
                if (item.optString("ip") == ip) {
                    updated.put(buildProfileJson(ip, scheme, username, if (rememberPassword) password else "", ssidHint, rememberPassword))
                    replaced = true
                } else {
                    updated.put(item)
                }
            }
            if (!replaced) {
                updated.put(buildProfileJson(ip, scheme, username, if (rememberPassword) password else "", ssidHint, rememberPassword))
            }
            val payload = encrypt(updated.toString())
            prefs.edit()
                .putString(KEY_PROFILES_ENC, payload)
                .putString(KEY_ACTIVE_IP, ip)
                .apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getProfiles(): JSONArray {
        return try {
            loadProfilesInternal()
        } catch (_: Exception) {
            JSONArray()
        }
    }

    fun getActiveProfile(): JSONObject? {
        val activeIp = prefs.getString(KEY_ACTIVE_IP, null) ?: return null
        val profiles = getProfiles()
        for (i in 0 until profiles.length()) {
            val obj = profiles.optJSONObject(i) ?: continue
            if (obj.optString("ip") == activeIp) return obj
        }
        return if (profiles.length() > 0) profiles.optJSONObject(0) else null
    }

    fun deleteProfile(ip: String): Boolean {
        return try {
            val profiles = loadProfilesInternal()
            val updated = JSONArray()
            for (i in 0 until profiles.length()) {
                val obj = profiles.optJSONObject(i) ?: continue
                if (obj.optString("ip") != ip) updated.put(obj)
            }
            val editor = prefs.edit()
            if (updated.length() == 0) {
                editor.remove(KEY_PROFILES_ENC).remove(KEY_ACTIVE_IP)
            } else {
                editor.putString(KEY_PROFILES_ENC, encrypt(updated.toString()))
                if (prefs.getString(KEY_ACTIVE_IP, "") == ip) {
                    editor.putString(KEY_ACTIVE_IP, updated.optJSONObject(0)?.optString("ip") ?: "")
                }
            }
            editor.apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun saveTrustedCertFingerprint(ip: String, fingerprintSha256: String): Boolean {
        return try {
            val obj = loadTrustedCertsInternal()
            obj.put(ip.trim(), fingerprintSha256.trim().uppercase())
            prefs.edit().putString(KEY_TRUSTED_CERTS_ENC, encrypt(obj.toString())).apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getTrustedCertFingerprint(ip: String): String? {
        return try {
            val obj = loadTrustedCertsInternal()
            obj.optString(ip.trim(), "").takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    fun clearTrustedCertFingerprint(ip: String): Boolean {
        return try {
            val obj = loadTrustedCertsInternal()
            obj.remove(ip.trim())
            prefs.edit().putString(KEY_TRUSTED_CERTS_ENC, encrypt(obj.toString())).apply()
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun loadProfilesInternal(): JSONArray {
        val enc = prefs.getString(KEY_PROFILES_ENC, null) ?: return JSONArray()
        val raw = decrypt(enc)
        return if (raw.isBlank()) JSONArray() else JSONArray(raw)
    }

    private fun loadTrustedCertsInternal(): JSONObject {
        val enc = prefs.getString(KEY_TRUSTED_CERTS_ENC, null) ?: return JSONObject()
        val raw = decrypt(enc)
        return if (raw.isBlank()) JSONObject() else JSONObject(raw)
    }

    private fun buildProfileJson(
        ip: String,
        scheme: String,
        username: String,
        password: String,
        ssidHint: String,
        rememberPassword: Boolean
    ): JSONObject {
        return JSONObject().apply {
            put("ip", ip)
            put("scheme", scheme)
            put("username", username)
            put("password", password)
            put("ssidHint", ssidHint)
            put("rememberPassword", rememberPassword)
            put("updatedAt", System.currentTimeMillis())
        }
    }

    companion object {
        private const val PREFS_NAME = "zlt_s25_secure_profiles"
        private const val KEY_PROFILES_ENC = "profiles_enc_v1"
        private const val KEY_TRUSTED_CERTS_ENC = "trusted_certs_enc_v1"
        private const val KEY_ACTIVE_IP = "active_ip"
        private const val KEY_ALIAS = "zlt_s25_master_key_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
