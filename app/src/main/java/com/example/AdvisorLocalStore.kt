package com.example

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local-only encrypted/private SharedPreferences persistence for known devices,
 * usage checkpoints, recommendation history, cooldowns, and dismissed alerts.
 * Never stores router passwords or session cookies.
 */
class AdvisorLocalStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun loadState(): AdvisorState {
        return try {
            val devicesMap = LinkedHashMap<String, KnownDeviceRecord>()
            val devArr = JSONArray(prefs.getString(KEY_KNOWN_DEVICES, "[]"))
            for (i in 0 until devArr.length()) {
                val o = devArr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                devicesMap[id] = KnownDeviceRecord(
                    id = id,
                    name = o.optString("name", ""),
                    ipAddress = o.optString("ip", ""),
                    firstSeenMs = o.optLong("first", 0L),
                    lastSeenMs = o.optLong("last", 0L)
                )
            }

            val checkpoints = mutableListOf<UsageCheckpoint>()
            val cpArr = JSONArray(prefs.getString(KEY_USAGE_CHECKPOINTS, "[]"))
            for (i in 0 until cpArr.length()) {
                val o = cpArr.optJSONObject(i) ?: continue
                checkpoints.add(UsageCheckpoint(o.optLong("t", 0L), o.optLong("b", 0L)))
            }

            val history = mutableListOf<SmartRecommendation>()
            val histArr = JSONArray(prefs.getString(KEY_HISTORY, "[]"))
            for (i in 0 until histArr.length()) {
                val o = histArr.optJSONObject(i) ?: continue
                val rec = recommendationFromJson(o) ?: continue
                history.add(rec)
            }

            val cooldowns = LinkedHashMap<String, Long>()
            val cdObj = JSONObject(prefs.getString(KEY_COOLDOWNS, "{}").orEmpty().ifBlank { "{}" })
            cdObj.keys().forEach { k -> cooldowns[k] = cdObj.optLong(k, 0L) }

            val lastSev = LinkedHashMap<String, SeverityLevel>()
            val sevObj = JSONObject(prefs.getString(KEY_LAST_SEVERITY, "{}").orEmpty().ifBlank { "{}" })
            sevObj.keys().forEach { k ->
                runCatching { SeverityLevel.valueOf(sevObj.optString(k)) }.getOrNull()?.let {
                    lastSev[k] = it
                }
            }

            val dismissed = prefs.getStringSet(KEY_DISMISSED, emptySet())?.toSet() ?: emptySet()

            AdvisorState(
                knownDevices = devicesMap,
                usageCheckpoints = checkpoints,
                history = history,
                cooldownUntilByKey = cooldowns,
                lastSeverityByKey = lastSev,
                dismissedKeys = dismissed,
                lastKnownBand = prefs.getString(KEY_LAST_BAND, "").orEmpty(),
                lastKnownRsrp = if (prefs.contains(KEY_LAST_RSRP)) prefs.getInt(KEY_LAST_RSRP, 0) else null
            )
        } catch (_: Exception) {
            AdvisorState()
        }
    }

    @Synchronized
    fun saveState(state: AdvisorState) {
        try {
            val devArr = JSONArray()
            for (d in state.knownDevices.values) {
                devArr.put(
                    JSONObject()
                        .put("id", d.id)
                        .put("name", d.name)
                        .put("ip", d.ipAddress)
                        .put("first", d.firstSeenMs)
                        .put("last", d.lastSeenMs)
                )
            }

            val cpArr = JSONArray()
            for (cp in state.usageCheckpoints.takeLast(48)) {
                cpArr.put(JSONObject().put("t", cp.timestampMs).put("b", cp.cumulativeBytes))
            }

            val histArr = JSONArray()
            for (rec in state.history.take(50)) {
                histArr.put(recommendationToJson(rec))
            }

            val cdObj = JSONObject()
            state.cooldownUntilByKey.forEach { (k, v) -> cdObj.put(k, v) }

            val sevObj = JSONObject()
            state.lastSeverityByKey.forEach { (k, v) -> sevObj.put(k, v.name) }

            val editor = prefs.edit()
                .putString(KEY_KNOWN_DEVICES, devArr.toString())
                .putString(KEY_USAGE_CHECKPOINTS, cpArr.toString())
                .putString(KEY_HISTORY, histArr.toString())
                .putString(KEY_COOLDOWNS, cdObj.toString())
                .putString(KEY_LAST_SEVERITY, sevObj.toString())
                .putStringSet(KEY_DISMISSED, state.dismissedKeys)
                .putString(KEY_LAST_BAND, state.lastKnownBand)

            if (state.lastKnownRsrp != null) {
                editor.putInt(KEY_LAST_RSRP, state.lastKnownRsrp)
            } else {
                editor.remove(KEY_LAST_RSRP)
            }
            editor.apply()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun dismissRecommendation(dedupKey: String): AdvisorState {
        val cur = loadState()
        val updatedHistory = cur.history.map {
            if (it.dedupKey == dedupKey) it.copy(dismissed = true) else it
        }
        val next = cur.copy(
            history = updatedHistory,
            dismissedKeys = cur.dismissedKeys + dedupKey
        )
        saveState(next)
        return next
    }

    @Synchronized
    fun clearDismissed(): AdvisorState {
        val cur = loadState()
        val next = cur.copy(
            dismissedKeys = emptySet(),
            cooldownUntilByKey = emptyMap(),
            history = cur.history.map { it.copy(dismissed = false) }
        )
        saveState(next)
        return next
    }

    private fun recommendationToJson(r: SmartRecommendation): JSONObject = JSONObject()
        .put("id", r.id)
        .put("dedupKey", r.dedupKey)
        .put("category", r.category.name)
        .put("title", r.title)
        .put("problem", r.problemDescription)
        .put("reason", r.technicalReason)
        .put("evidence", r.evidenceReadings)
        .put("confidence", r.confidence.name)
        .put("severity", r.severity.name)
        .put("action", r.suggestedAction)
        .put("targetTab", r.targetTab.name)
        .put("createdAtMs", r.createdAtMs)
        .put("dismissed", r.dismissed)

    private fun recommendationFromJson(o: JSONObject): SmartRecommendation? {
        return try {
            SmartRecommendation(
                id = o.optString("id"),
                dedupKey = o.optString("dedupKey"),
                category = RecommendationCategory.valueOf(o.optString("category")),
                title = o.optString("title"),
                problemDescription = o.optString("problem"),
                technicalReason = o.optString("reason"),
                evidenceReadings = o.optString("evidence"),
                confidence = ConfidenceLevel.valueOf(o.optString("confidence")),
                severity = SeverityLevel.valueOf(o.optString("severity")),
                suggestedAction = o.optString("action"),
                targetTab = AdvisorTargetTab.valueOf(o.optString("targetTab")),
                createdAtMs = o.optLong("createdAtMs"),
                dismissed = o.optBoolean("dismissed", false)
            )
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val PREFS_NAME = "zlt_s25_advisor_store"
        private const val KEY_KNOWN_DEVICES = "known_devices"
        private const val KEY_USAGE_CHECKPOINTS = "usage_checkpoints"
        private const val KEY_HISTORY = "recommendation_history"
        private const val KEY_COOLDOWNS = "cooldowns"
        private const val KEY_LAST_SEVERITY = "last_severity"
        private const val KEY_DISMISSED = "dismissed_keys"
        private const val KEY_LAST_BAND = "last_band"
        private const val KEY_LAST_RSRP = "last_rsrp"
    }
}
