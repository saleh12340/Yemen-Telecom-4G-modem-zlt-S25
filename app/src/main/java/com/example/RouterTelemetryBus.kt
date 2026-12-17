package com.example

import java.util.concurrent.CopyOnWriteArraySet

enum class MonitorServiceState(val arabicLabel: String) {
    STOPPED("متوقفة"),
    RUNNING("نشطة في الخلفية"),
    PAUSED("متوقفة مؤقتاً")
}

/**
 * In-process thread-safe telemetry hub connecting SpeedMonitorService, WebView bridge, and UI tabs.
 */
object RouterTelemetryBus {

    interface Listener {
        fun onTelemetryUpdated(
            snapshot: RouterTelemetrySnapshot,
            history: List<SpeedSample>,
            serviceState: MonitorServiceState
        )
    }

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val historyQueue = ArrayDeque<SpeedSample>(40)

    @Volatile
    var latestSnapshot: RouterTelemetrySnapshot = RouterTelemetrySnapshot()
        private set

    @Volatile
    var serviceState: MonitorServiceState = MonitorServiceState.STOPPED
        private set

    @Synchronized
    fun publishSnapshot(snapshot: RouterTelemetrySnapshot) {
        latestSnapshot = snapshot
        val dl = snapshot.speed.downloadBytesPerSec
        val ul = snapshot.speed.uploadBytesPerSec
        if (snapshot.sourceAvailable && dl != null && ul != null) {
            historyQueue.addLast(
                SpeedSample(
                    timestampMs = snapshot.fetchedAtMs,
                    monotonicMs = snapshot.monotonicMs,
                    downloadBytesPerSec = dl,
                    uploadBytesPerSec = ul
                )
            )
            while (historyQueue.size > 30) {
                historyQueue.removeFirst()
            }
        }
        notifyListeners()
    }

    @Synchronized
    fun updateServiceState(state: MonitorServiceState) {
        serviceState = state
        notifyListeners()
    }

    @Synchronized
    fun getSpeedHistorySnapshot(): List<SpeedSample> = historyQueue.toList()

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        val snap = latestSnapshot
        val hist = historyQueue.toList()
        val st = serviceState
        for (l in listeners) {
            l.onTelemetryUpdated(snap, hist, st)
        }
    }
}
