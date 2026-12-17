package com.example

import java.util.Locale

/**
 * Pure parser for ZLT S25 / Tozed (tozed_reqproc) and standard LTE CPE JSON responses.
 * Integrates SpeedMeasurementEngine for high-precision monotonic speed calculation.
 */
object RouterTelemetryParser {

    fun parsePayload(
        rawJson: String,
        routerUrl: String,
        previousSnapshot: RouterTelemetrySnapshot? = null,
        speedEngine: SpeedMeasurementEngine? = null,
        nowMs: Long = System.currentTimeMillis(),
        monotonicMs: Long = speedEngine?.currentMonotonicTimeMs() ?: nowMs,
        gatewayLatencyMs: Long = -1L,
        wifiConnected: Boolean = true
    ): RouterTelemetrySnapshot {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty() || !trimmed.startsWith("{")) {
            return RouterTelemetrySnapshot(
                fetchedAtMs = nowMs,
                monotonicMs = monotonicMs,
                sourceAvailable = false,
                requiresLogin = trimmed.contains("login", ignoreCase = true) ||
                    trimmed.contains("password", ignoreCase = true),
                wifiConnected = wifiConnected,
                routerUrl = routerUrl,
                errorMessage = "لم يُرجع الراوتر بيانات JSON صالحة بعد.",
                speed = SpeedStats(
                    source = if (wifiConnected) SpeedMeasurementSource.NO_RECENT_READING else SpeedMeasurementSource.DISCONNECTED,
                    confidence = ConfidenceLevel.LOW,
                    gatewayLatencyMs = gatewayLatencyMs
                )
            )
        }

        return try {
            val root = SimpleJson.parseObject(trimmed)
            val dataMap = unwrapDataMap(root)

            val logInfo = pickString(dataMap, "loginfo", "login_status", "is_login", "auth_status")
            val hasCoreFields = dataMap.isNotEmpty() && hasAnyRouterKeys(dataMap)
            val explicitlyLoggedOut = logInfo.equals("0", ignoreCase = true) ||
                logInfo.equals("false", ignoreCase = true) ||
                logInfo.equals("logout", ignoreCase = true) ||
                logInfo.equals("need_login", ignoreCase = true)

            if (!hasCoreFields && explicitlyLoggedOut) {
                return RouterTelemetrySnapshot(
                    fetchedAtMs = nowMs,
                    monotonicMs = monotonicMs,
                    sourceAvailable = false,
                    requiresLogin = true,
                    wifiConnected = wifiConnected,
                    routerUrl = routerUrl,
                    errorMessage = "يرجى تسجيل الدخول في تبويب «لوحة الراوتر» لعرض البيانات.",
                    speed = SpeedStats(
                        source = SpeedMeasurementSource.NO_RECENT_READING,
                        confidence = ConfidenceLevel.LOW,
                        gatewayLatencyMs = gatewayLatencyMs
                    )
                )
            }

            val directRxSpeed = pickNullableRateToBytesPerSec(
                dataMap,
                "realtime_rx_thrpt", "rx_thrpt", "down_speed", "download_speed", "rx_speed", "cur_down_speed"
            )
            val directTxSpeed = pickNullableRateToBytesPerSec(
                dataMap,
                "realtime_tx_thrpt", "tx_thrpt", "up_speed", "upload_speed", "tx_speed", "cur_up_speed"
            )

            val sessionRx = parseNullableSizeToBytes(
                dataMap,
                "realtime_rx_bytes", "rx_bytes", "cur_rx_bytes", "session_rx_bytes"
            )
            val sessionTx = parseNullableSizeToBytes(
                dataMap,
                "realtime_tx_bytes", "tx_bytes", "cur_tx_bytes", "session_tx_bytes"
            )
            val sessionDuration = parseLongField(
                dataMap,
                "realtime_time", "online_time", "connect_time", "uptime"
            )

            val monthlyRx = parseNullableSizeToBytes(
                dataMap,
                "monthly_rx_bytes", "month_rx_bytes", "mon_rx_bytes"
            )
            val monthlyTx = parseNullableSizeToBytes(
                dataMap,
                "monthly_tx_bytes", "month_tx_bytes", "mon_tx_bytes"
            )
            val monthlyLimit = parseNullableSizeToBytes(
                dataMap,
                "data_volume_limit_size", "monthly_limit", "flux_limit"
            ) ?: 0L

            val totalRx = parseNullableSizeToBytes(
                dataMap,
                "total_rx_bytes", "all_rx_bytes", "history_rx_bytes"
            ) ?: monthlyRx ?: sessionRx

            val totalTx = parseNullableSizeToBytes(
                dataMap,
                "total_tx_bytes", "all_tx_bytes", "history_tx_bytes"
            ) ?: monthlyTx ?: sessionTx

            val totalDuration = parseLongField(dataMap, "total_time", "all_time")
                .let { if (it > 0L) it else sessionDuration }

            // Cumulative counter source for Priority 2 speed delta (session preferred, fallback total)
            val cumulativeRx = sessionRx ?: totalRx
            val cumulativeTx = sessionTx ?: totalTx

            val parsedDevices = parseDeviceLists(dataMap)
            val hasUsageData = sessionRx != null || sessionTx != null ||
                monthlyRx != null || monthlyTx != null ||
                totalRx != null || totalTx != null

            val available = hasCoreFields && !(explicitlyLoggedOut && parsedDevices.isEmpty() && !hasUsageData && directRxSpeed == null)

            val speedEval = if (speedEngine != null) {
                speedEngine.evaluate(
                    SpeedMeasurementEngine.EvaluationInput(
                        routerReachable = available,
                        directRxBytesPerSec = directRxSpeed,
                        directTxBytesPerSec = directTxSpeed,
                        cumulativeRxBytes = cumulativeRx,
                        cumulativeTxBytes = cumulativeTx,
                        sessionUptimeSec = sessionDuration,
                        monotonicMs = monotonicMs
                    )
                )
            } else {
                statelessEvaluateSpeed(
                    available = available,
                    directRx = directRxSpeed,
                    directTx = directTxSpeed,
                    cumulativeRx = cumulativeRx,
                    cumulativeTx = cumulativeTx,
                    sessionDuration = sessionDuration,
                    previousSnapshot = previousSnapshot,
                    monotonicMs = monotonicMs
                )
            }

            val networkMode = pickString(dataMap, "network_type", "wan_network_type", "net_mode", "sys_mode")
            val rawBand = pickString(dataMap, "lte_band", "band", "work_band", "cur_band")
            val formattedBand = when {
                rawBand.isBlank() -> ""
                rawBand.startsWith("Band", ignoreCase = true) || rawBand.startsWith("B", ignoreCase = true) -> rawBand
                rawBand.all { it.isDigit() } -> "Band $rawBand"
                else -> rawBand
            }
            val signalBars = pickString(dataMap, "signalbar", "signal_bar", "signal_level").toIntOrNull() ?: -1
            val rsrp = pickString(dataMap, "lte_rsrp", "rsrp")
            val rsrq = pickString(dataMap, "lte_rsrq", "rsrq")
            val sinr = pickString(dataMap, "lte_sinr", "sinr")
            val rssi = pickString(dataMap, "lte_rssi", "rssi")
            val wanIp = pickString(dataMap, "wan_active_ip", "wan_ipaddr", "ipv4_wan_ipaddr", "wan_ip")

            val enrichedDevices = computePerDeviceSpeedDeltas(
                parsedDevices,
                previousSnapshot,
                monotonicMs
            )

            RouterTelemetrySnapshot(
                fetchedAtMs = nowMs,
                monotonicMs = monotonicMs,
                sourceAvailable = available,
                requiresLogin = explicitlyLoggedOut && !available,
                wifiConnected = wifiConnected,
                routerUrl = routerUrl,
                errorMessage = if (available) "" else "يرجى تسجيل الدخول في تبويب «لوحة الراوتر» لعرض البيانات.",
                speed = SpeedStats(
                    downloadBytesPerSec = speedEval.downloadBytesPerSec,
                    uploadBytesPerSec = speedEval.uploadBytesPerSec,
                    source = speedEval.source,
                    confidence = speedEval.confidence,
                    sourceDetail = speedEval.detailNote,
                    networkMode = networkMode,
                    band = formattedBand,
                    signalBars = signalBars,
                    rsrp = rsrp,
                    rsrq = rsrq,
                    sinr = sinr,
                    rssi = rssi,
                    wanIp = wanIp,
                    gatewayLatencyMs = gatewayLatencyMs
                ),
                usage = UsageStats(
                    sessionRxBytes = sessionRx,
                    sessionTxBytes = sessionTx,
                    sessionDurationSec = sessionDuration,
                    monthlyRxBytes = monthlyRx,
                    monthlyTxBytes = monthlyTx,
                    monthlyLimitBytes = monthlyLimit,
                    totalRxBytes = totalRx,
                    totalTxBytes = totalTx,
                    totalDurationSec = totalDuration,
                    hasUsageData = hasUsageData
                ),
                devices = enrichedDevices
            )
        } catch (ex: Exception) {
            RouterTelemetrySnapshot(
                fetchedAtMs = nowMs,
                monotonicMs = monotonicMs,
                sourceAvailable = false,
                wifiConnected = wifiConnected,
                routerUrl = routerUrl,
                errorMessage = ex.localizedMessage ?: "خطأ في قراءة استجابة الراوتر",
                speed = SpeedStats(
                    source = SpeedMeasurementSource.NO_RECENT_READING,
                    confidence = ConfidenceLevel.LOW,
                    gatewayLatencyMs = gatewayLatencyMs
                )
            )
        }
    }

    private fun statelessEvaluateSpeed(
        available: Boolean,
        directRx: Long?,
        directTx: Long?,
        cumulativeRx: Long?,
        cumulativeTx: Long?,
        sessionDuration: Long,
        previousSnapshot: RouterTelemetrySnapshot?,
        monotonicMs: Long
    ): SpeedMeasurementEngine.EvaluationResult {
        val tempEngine = SpeedMeasurementEngine { monotonicMs }
        if (previousSnapshot != null && previousSnapshot.sourceAvailable) {
            val prevRx = previousSnapshot.usage.sessionRxBytes ?: previousSnapshot.usage.totalRxBytes
            val prevTx = previousSnapshot.usage.sessionTxBytes ?: previousSnapshot.usage.totalTxBytes
            tempEngine.evaluate(
                SpeedMeasurementEngine.EvaluationInput(
                    routerReachable = true,
                    directRxBytesPerSec = null,
                    directTxBytesPerSec = null,
                    cumulativeRxBytes = prevRx,
                    cumulativeTxBytes = prevTx,
                    sessionUptimeSec = previousSnapshot.usage.sessionDurationSec,
                    monotonicMs = previousSnapshot.monotonicMs
                )
            )
        }
        return tempEngine.evaluate(
            SpeedMeasurementEngine.EvaluationInput(
                routerReachable = available,
                directRxBytesPerSec = directRx,
                directTxBytesPerSec = directTx,
                cumulativeRxBytes = cumulativeRx,
                cumulativeTxBytes = cumulativeTx,
                sessionUptimeSec = sessionDuration,
                monotonicMs = monotonicMs
            )
        )
    }

    private fun unwrapDataMap(root: Map<String, Any?>): Map<String, Any?> {
        val merged = LinkedHashMap<String, Any?>(root)
        for (nestedKey in listOf("data", "result", "response", "status_info")) {
            val child = root[nestedKey]
            if (child is Map<*, *>) {
                for ((k, v) in child) {
                    if (k is String) merged[k] = v
                }
            }
        }
        return merged
    }

    private fun hasAnyRouterKeys(obj: Map<String, Any?>): Boolean {
        val knownKeys = listOf(
            "network_type", "wan_ipaddr", "wan_active_ip", "signalbar",
            "realtime_tx_thrpt", "realtime_rx_thrpt", "realtime_tx_bytes", "realtime_rx_bytes",
            "monthly_tx_bytes", "monthly_rx_bytes", "total_tx_bytes", "total_rx_bytes",
            "station_list", "lan_station_list", "wifi_station_list", "dhcp_list",
            "attached_devices", "client_list", "online_device_list", "device_list", "dev_list",
            "modem_main_state"
        )
        return knownKeys.any { obj[it] != null }
    }

    private fun parseDeviceLists(dataObj: Map<String, Any?>): List<ConnectedDeviceInfo> {
        val mergedByKey = LinkedHashMap<String, ConnectedDeviceInfo>()
        val listCandidates = listOf(
            "station_list" to "Wi-Fi",
            "wifi_station_list" to "Wi-Fi",
            "wlan_sta_list" to "Wi-Fi",
            "lan_station_list" to "LAN",
            "attached_devices" to "",
            "online_device_list" to "",
            "client_list" to "",
            "device_list" to "",
            "dev_list" to "",
            "dhcp_list" to "DHCP",
            "arp_list" to ""
        )

        for ((field, defaultType) in listCandidates) {
            val rawVal = dataObj[field] ?: continue
            val parsed = parseDeviceListValue(rawVal, defaultType)
            for (dev in parsed) {
                val mergeKey = dev.macAddress.ifBlank { dev.ipAddress }.ifBlank { dev.id }
                val existing = mergedByKey[mergeKey]
                mergedByKey[mergeKey] = if (existing == null) dev else mergeDeviceInfo(existing, dev)
            }
        }
        return mergedByKey.values.toList()
    }

    private fun parseDeviceListValue(rawVal: Any, defaultType: String): List<ConnectedDeviceInfo> {
        val items = mutableListOf<ConnectedDeviceInfo>()
        when (rawVal) {
            is List<*> -> {
                for (elem in rawVal) {
                    when (elem) {
                        is Map<*, *> -> {
                            @Suppress("UNCHECKED_CAST")
                            parseDeviceMap(elem as Map<String, Any?>, defaultType)?.let { items.add(it) }
                        }
                        is String -> parseDelimitedDeviceLine(elem, defaultType)?.let { items.add(it) }
                    }
                }
            }
            is String -> {
                val text = rawVal.trim()
                if (text.isEmpty() || text == "[]" || text == "null") return emptyList()
                if (text.startsWith("[")) {
                    try {
                        val arr = SimpleJson.parseValue(text)
                        if (arr is List<*>) return parseDeviceListValue(arr, defaultType)
                    } catch (_: Exception) {
                    }
                }
                val lines = text.split(";", "\n").map { it.trim() }.filter { it.isNotEmpty() }
                for (line in lines) {
                    parseDelimitedDeviceLine(line, defaultType)?.let { items.add(it) }
                }
            }
        }
        return items
    }

    private fun parseDeviceMap(obj: Map<String, Any?>, defaultType: String): ConnectedDeviceInfo? {
        val mac = pickString(obj, "mac", "mac_addr", "macAddress", "mac_address", "hwaddr")
            .uppercase(Locale.US)
        val ip = pickString(obj, "ip", "ip_addr", "ipAddress", "ip_address", "client_ip")
        if (mac.isBlank() && ip.isBlank()) return null

        val rawName = pickString(obj, "hostname", "host_name", "name", "device_name", "dev_name", "alias")
        val name = rawName.takeIf { it.isNotBlank() && it != "*" && it != "unknown" }
            ?: if (ip.isNotBlank()) "جهاز ($ip)" else "جهاز متصل"

        val rawType = pickString(obj, "connect_type", "conn_type", "type", "interface", "port", "band")
        val normalizedType = normalizeConnectionType(rawType, defaultType)
        val duration = parseLongField(obj, "connect_time", "online_time", "uptime", "lease_time", "duration")

        val rxBytes = parseNullableSizeToBytes(
            obj,
            "rx_bytes", "down_bytes", "download_bytes", "recv_bytes", "rx_flux", "down_traffic"
        )
        val txBytes = parseNullableSizeToBytes(
            obj,
            "tx_bytes", "up_bytes", "upload_bytes", "send_bytes", "tx_flux", "up_traffic"
        )
        val totalFlux = parseNullableSizeToBytes(obj, "total_bytes", "flux", "traffic", "bytes")
        val finalRx = rxBytes ?: if (totalFlux != null && txBytes == null) totalFlux else null

        val dlSpeed = pickNullableRateToBytesPerSec(
            obj,
            "rx_speed", "down_speed", "download_speed", "rx_rate", "down_rate", "cur_down_speed"
        )
        val ulSpeed = pickNullableRateToBytesPerSec(
            obj,
            "tx_speed", "up_speed", "upload_speed", "tx_rate", "up_rate", "cur_up_speed"
        )
        // link_rate is strictly stored separately as PHY link speed (never treated as internet speed)
        val linkRate = parseNullableIntField(obj, "link_rate", "phy_rate", "txrate", "speed_mbps")
        val rssi = pickString(obj, "rssi", "signal", "signal_strength")

        return ConnectedDeviceInfo(
            id = mac.ifBlank { ip },
            name = name,
            ipAddress = ip,
            macAddress = mac,
            connectionType = normalizedType,
            connectedDurationSec = duration,
            rxBytes = finalRx,
            txBytes = txBytes,
            downloadBps = dlSpeed,
            uploadBps = ulSpeed,
            linkRateMbps = linkRate,
            signalRssi = rssi
        )
    }

    private fun parseDelimitedDeviceLine(line: String, defaultType: String): ConnectedDeviceInfo? {
        val parts = line.split(",", "|").map { it.trim() }
        if (parts.size < 2) return null
        val mac = parts.firstOrNull { it.matches(MAC_REGEX) }?.uppercase(Locale.US).orEmpty()
        val ip = parts.firstOrNull { RouterNetworkHelper.isPrivateLanIp(it) }.orEmpty()
        if (mac.isBlank() && ip.isBlank()) return null

        val name = parts.firstOrNull {
            it.isNotBlank() && !it.matches(MAC_REGEX) && !RouterNetworkHelper.isPrivateLanIp(it) && !it.all { ch -> ch.isDigit() }
        } ?: if (ip.isNotBlank()) "جهاز ($ip)" else "جهاز متصل"

        return ConnectedDeviceInfo(
            id = mac.ifBlank { ip },
            name = name,
            ipAddress = ip,
            macAddress = mac,
            connectionType = normalizeConnectionType("", defaultType)
        )
    }

    private fun mergeDeviceInfo(a: ConnectedDeviceInfo, b: ConnectedDeviceInfo): ConnectedDeviceInfo {
        val betterName = if (a.name.startsWith("جهاز (") && !b.name.startsWith("جهاز (")) b.name else a.name
        val betterType = when {
            a.connectionType.contains("2.4G") || a.connectionType.contains("5G") -> a.connectionType
            b.connectionType.contains("2.4G") || b.connectionType.contains("5G") -> b.connectionType
            a.connectionType == "متصل (DHCP)" && b.connectionType.isNotBlank() -> b.connectionType
            else -> a.connectionType.ifBlank { b.connectionType }
        }
        return a.copy(
            name = betterName,
            ipAddress = a.ipAddress.ifBlank { b.ipAddress },
            macAddress = a.macAddress.ifBlank { b.macAddress },
            connectionType = betterType,
            connectedDurationSec = maxOf(a.connectedDurationSec, b.connectedDurationSec),
            rxBytes = a.rxBytes ?: b.rxBytes,
            txBytes = a.txBytes ?: b.txBytes,
            downloadBps = a.downloadBps ?: b.downloadBps,
            uploadBps = a.uploadBps ?: b.uploadBps,
            linkRateMbps = a.linkRateMbps ?: b.linkRateMbps,
            signalRssi = a.signalRssi.ifBlank { b.signalRssi }
        )
    }

    private fun computePerDeviceSpeedDeltas(
        devices: List<ConnectedDeviceInfo>,
        previousSnapshot: RouterTelemetrySnapshot?,
        monotonicMs: Long
    ): List<ConnectedDeviceInfo> {
        if (previousSnapshot == null || !previousSnapshot.sourceAvailable) return devices
        val elapsedMs = monotonicMs - previousSnapshot.monotonicMs
        if (elapsedMs !in SpeedMeasurementEngine.MIN_VALID_INTERVAL_MS..SpeedMeasurementEngine.MAX_VALID_INTERVAL_MS) {
            return devices
        }

        val prevMap = previousSnapshot.devices.associateBy { it.id }
        return devices.map { dev ->
            val prev = prevMap[dev.id] ?: return@map dev
            val dl = dev.downloadBps ?: run {
                val curRx = dev.rxBytes
                val oldRx = prev.rxBytes
                if (curRx != null && oldRx != null && curRx >= oldRx) {
                    SpeedMeasurementEngine.safeComputeBytesPerSec(curRx - oldRx, elapsedMs)
                        ?.takeIf { it <= SpeedMeasurementEngine.MAX_REALISTIC_BYTES_PER_SEC }
                } else null
            }
            val ul = dev.uploadBps ?: run {
                val curTx = dev.txBytes
                val oldTx = prev.txBytes
                if (curTx != null && oldTx != null && curTx >= oldTx) {
                    SpeedMeasurementEngine.safeComputeBytesPerSec(curTx - oldTx, elapsedMs)
                        ?.takeIf { it <= SpeedMeasurementEngine.MAX_REALISTIC_BYTES_PER_SEC }
                } else null
            }
            dev.copy(downloadBps = dl, uploadBps = ul)
        }
    }

    private fun normalizeConnectionType(raw: String, fallback: String): String {
        val src = (raw.ifBlank { fallback }).lowercase(Locale.US)
        return when {
            src.contains("5g") || src.contains("wlan1") -> "Wi-Fi 5G"
            src.contains("2.4") || src.contains("2g") || src.contains("wlan0") -> "Wi-Fi 2.4G"
            src.contains("wifi") || src.contains("wi-fi") || src.contains("wlan") || src.contains("wireless") -> "Wi-Fi"
            src.contains("lan") || src.contains("eth") || src.contains("wired") || src.contains("cable") -> "سلكي LAN"
            src.contains("dhcp") -> "متصل (DHCP)"
            else -> "Wi-Fi"
        }
    }

    private fun pickString(obj: Map<String, Any?>, vararg keys: String): String {
        for (key in keys) {
            val raw = obj[key] ?: continue
            val v = raw.toString().trim()
            if (v.isNotEmpty() && v != "null" && v != "undefined") {
                return v
            }
        }
        return ""
    }

    private fun parseLongField(obj: Map<String, Any?>, vararg keys: String): Long {
        val raw = pickString(obj, *keys)
        return raw.toLongOrNull() ?: raw.toDoubleOrNull()?.toLong() ?: 0L
    }

    private fun parseNullableIntField(obj: Map<String, Any?>, vararg keys: String): Int? {
        val raw = pickString(obj, *keys)
        if (raw.isBlank()) return null
        val digits = Regex("(\\d+)").find(raw)?.groupValues?.get(1) ?: return null
        return digits.toIntOrNull()
    }

    private fun parseNullableSizeToBytes(obj: Map<String, Any?>, vararg keys: String): Long? {
        val raw = pickString(obj, *keys)
        if (raw.isBlank()) return null
        raw.toLongOrNull()?.let { return if (it >= 0L) it else null }
        val match = SIZE_WITH_UNIT_REGEX.matchEntire(raw) ?: return null
        val num = match.groupValues[1].toDoubleOrNull() ?: return null
        if (num < 0.0) return null
        val unit = match.groupValues[2].uppercase(Locale.US)
        val multiplier = when (unit) {
            "B", "" -> 1.0
            "K", "KB" -> 1024.0
            "M", "MB" -> 1024.0 * 1024.0
            "G", "GB" -> 1024.0 * 1024.0 * 1024.0
            "T", "TB" -> 1024.0 * 1024.0 * 1024.0 * 1024.0
            else -> 1.0
        }
        return (num * multiplier).toLong().coerceAtLeast(0L)
    }

    private fun pickNullableRateToBytesPerSec(obj: Map<String, Any?>, vararg keys: String): Long? {
        for (key in keys) {
            val raw = obj[key]?.toString()?.trim().orEmpty()
            if (raw.isEmpty() || raw.equals("null", true) || raw.equals("undefined", true)) continue
            val parsed = SpeedMeasurementEngine.parseThroughputToBytesPerSec(raw)
            if (parsed != null) return parsed
        }
        return null
    }

    private val MAC_REGEX = Regex("^(?:[0-9a-fA-F]{2}[:-]){5}[0-9a-fA-F]{2}$")
    private val SIZE_WITH_UNIT_REGEX = Regex("^(\\d+(?:\\.\\d+)?)\\s*([KMGTP]?B?)$", RegexOption.IGNORE_CASE)

    private class SimpleJson(private val src: String) {
        private var pos = 0

        companion object {
            fun parseObject(json: String): Map<String, Any?> {
                val parsed = SimpleJson(json).readValue()
                @Suppress("UNCHECKED_CAST")
                return parsed as? Map<String, Any?> ?: throw IllegalArgumentException("Expected JSON object")
            }

            fun parseValue(json: String): Any? = SimpleJson(json).readValue()
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun readValue(): Any? {
            skipWs()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't', 'f' -> readBoolean()
                'n' -> readNull()
                else -> readNumber()
            }
        }

        private fun readObject(): Map<String, Any?> {
            pos++
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (pos < src.length) {
                skipWs()
                val key = readString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') throw IllegalArgumentException("Expected ':'")
                pos++
                val value = readValue()
                map[key] = value
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else if (pos < src.length && src[pos] == '}') {
                    pos++
                    return map
                } else {
                    throw IllegalArgumentException("Expected ',' or '}'")
                }
            }
            return map
        }

        private fun readArray(): List<Any?> {
            pos++
            val list = ArrayList<Any?>()
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (pos < src.length) {
                list.add(readValue())
                skipWs()
                if (pos < src.length && src[pos] == ',') {
                    pos++
                } else if (pos < src.length && src[pos] == ']') {
                    pos++
                    return list
                } else {
                    throw IllegalArgumentException("Expected ',' or ']'")
                }
            }
            return list
        }

        private fun readString(): String {
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\' && pos < src.length) {
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 <= src.length) {
                                sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun readBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4; true
            } else if (src.startsWith("false", pos)) {
                pos += 5; false
            } else {
                throw IllegalArgumentException("Invalid boolean")
            }
        }

        private fun readNull(): Any? {
            if (src.startsWith("null", pos)) {
                pos += 4
                return null
            }
            throw IllegalArgumentException("Invalid null")
        }

        private fun readNumber(): String {
            val start = pos
            while (pos < src.length) {
                val c = src[pos]
                if (c in '0'..'9' || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') {
                    pos++
                } else {
                    break
                }
            }
            if (start == pos) throw IllegalArgumentException("Unexpected token at $pos")
            return src.substring(start, pos)
        }
    }
}
