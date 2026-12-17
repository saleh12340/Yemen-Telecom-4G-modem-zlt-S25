package com.example

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Foreground Service monitoring real ZLT S25 router download/upload speeds in the background
 * (screen off, backgrounded, or other apps active) and updating a single persistent notification.
 */
class SpeedMonitorService : Service() {

    private lateinit var notificationManager: NotificationManager
    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var preferences: RouterPreferences
    private val speedEngine = SpeedMeasurementEngine()
    private val busListener = object : RouterTelemetryBus.Listener {
        override fun onTelemetryUpdated(
            snapshot: RouterTelemetrySnapshot,
            history: List<SpeedSample>,
            serviceState: MonitorServiceState
        ) {
            if (!isStopped && !isPaused) {
                lastUpdatedSnapshot = snapshot
                refreshNotification(snapshot)
            }
        }
    }

    private var scheduler: ScheduledExecutorService? = null
    private var pollFuture: ScheduledFuture<*>? = null
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile
    private var wifiNetwork: Network? = null

    @Volatile
    private var isPaused = false

    @Volatile
    private var isStopped = false

    @Volatile
    private var lastUpdatedSnapshot = RouterTelemetryBus.latestSnapshot

    override fun onCreate() {
        super.onCreate()
        notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        preferences = RouterPreferences(this)
        createNotificationChannel()
        registerWifiMonitor()
        scheduler = Executors.newSingleThreadScheduledExecutor()
        RouterTelemetryBus.addListener(busListener)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                preferences.speedNotificationEnabled = false
                stopGracefully()
                return START_NOT_STICKY
            }
            ACTION_PAUSE -> {
                isPaused = true
                pollFuture?.cancel(false)
                speedEngine.resetBaseline()
                RouterTelemetryBus.updateServiceState(MonitorServiceState.PAUSED)
                startForegroundCompat(buildNotification(lastUpdatedSnapshot, paused = true))
                return START_STICKY
            }
            ACTION_RESUME, ACTION_START, null -> {
                isPaused = false
                isStopped = false
                preferences.speedNotificationEnabled = true
                RouterTelemetryBus.updateServiceState(MonitorServiceState.RUNNING)
                startForegroundCompat(buildNotification(lastUpdatedSnapshot, paused = false))
                reschedulePolling()
                return START_STICKY
            }
            ACTION_REFRESH_INTERVAL -> {
                if (!isPaused && !isStopped) {
                    reschedulePolling()
                }
                return START_STICKY
            }
        }
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        // Android 15+ dataSync FGS timeout compliance: stop cleanly instead of crashing
        stopGracefully()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isStopped = true
        RouterTelemetryBus.removeListener(busListener)
        pollFuture?.cancel(true)
        scheduler?.shutdownNow()
        wifiCallback?.let {
            try {
                connectivityManager.unregisterNetworkCallback(it)
            } catch (_: Exception) {
            }
        }
        RouterTelemetryBus.updateServiceState(MonitorServiceState.STOPPED)
        super.onDestroy()
    }

    private fun stopGracefully() {
        isStopped = true
        pollFuture?.cancel(true)
        RouterTelemetryBus.updateServiceState(MonitorServiceState.STOPPED)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun startForegroundCompat(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun reschedulePolling() {
        pollFuture?.cancel(false)
        val intervalMs = preferences.monitorIntervalMs
        val exec = scheduler ?: return
        pollFuture = exec.scheduleWithFixedDelay(
            {
                if (!isStopped && !isPaused) {
                    performBackgroundPoll()
                }
            },
            0L,
            intervalMs,
            TimeUnit.MILLISECONDS
        )
    }

    private fun performBackgroundPoll() {
        val currentWifi = RouterNetworkHelper.findActiveWifiNetwork(connectivityManager, wifiNetwork)
        wifiNetwork = currentWifi
        val routerUrl = preferences.lastResolvedRouterUrl
        val prev = RouterTelemetryBus.latestSnapshot
        val snapshot = RouterTelemetryClient.fetchDirectlyOverWifi(
            wifiNetwork = currentWifi,
            routerUrl = routerUrl,
            previousSnapshot = prev,
            speedEngine = speedEngine
        )
        lastUpdatedSnapshot = snapshot
        RouterTelemetryBus.publishSnapshot(snapshot)
    }

    private fun refreshNotification(snapshot: RouterTelemetrySnapshot) {
        if (isStopped) return
        notificationManager.notify(NOTIFICATION_ID, buildNotification(snapshot, isPaused))
    }

    private fun buildNotification(snapshot: RouterTelemetrySnapshot, paused: Boolean): Notification {
        val formatted = formatNotificationContent(snapshot, paused)

        val openSpeedIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, TAB_KEY_SPEED)
        }
        val openSpeedPending = PendingIntent.getActivity(
            this,
            REQ_OPEN_SPEED,
            openSpeedIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleActionIntent = Intent(this, SpeedMonitorService::class.java).apply {
            action = if (paused) ACTION_RESUME else ACTION_PAUSE
        }
        val togglePending = PendingIntent.getService(
            this,
            REQ_TOGGLE_PAUSE,
            toggleActionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, SpeedMonitorService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            REQ_STOP,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(formatted.title)
            .setContentText(formatted.subtitle)
            .setStyle(NotificationCompat.BigTextStyle().bigText(formatted.expandedText))
            .setContentIntent(openSpeedPending)
            .setOngoing(!paused)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                0,
                if (paused) "استئناف المراقبة" else "إيقاف المراقبة",
                togglePending
            )
            .addAction(0, "فتح السرعة", openSpeedPending)
            .addAction(0, "إخفاء", stopPending)
            .build()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "مراقبة سرعة الإنترنت (ZLT S25)",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "عرض سرعة التنزيل والرفع الفعلية من راوتر ZLT S25"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun registerWifiMonitor() {
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                wifiNetwork = network
            }

            override fun onLost(network: Network) {
                if (wifiNetwork == network) {
                    wifiNetwork = null
                    speedEngine.resetBaseline()
                }
            }
        }
        wifiCallback = cb
        try {
            connectivityManager.registerNetworkCallback(req, cb)
        } catch (_: Exception) {
        }
    }

    data class NotificationDisplayContent(
        val title: String,
        val subtitle: String,
        val expandedText: String
    )

    companion object {
        const val CHANNEL_ID = "zlt_s25_speed_monitor"
        const val NOTIFICATION_ID = 1001
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val TAB_KEY_SPEED = "speed"
        const val TAB_KEY_ADVISOR = "advisor"

        const val ACTION_START = "com.example.action.SPEED_MONITOR_START"
        const val ACTION_PAUSE = "com.example.action.SPEED_MONITOR_PAUSE"
        const val ACTION_RESUME = "com.example.action.SPEED_MONITOR_RESUME"
        const val ACTION_STOP = "com.example.action.SPEED_MONITOR_STOP"
        const val ACTION_REFRESH_INTERVAL = "com.example.action.SPEED_MONITOR_REFRESH_INTERVAL"

        private const val REQ_OPEN_SPEED = 201
        private const val REQ_TOGGLE_PAUSE = 202
        private const val REQ_STOP = 203

        fun startService(context: Context, action: String = ACTION_START) {
            val intent = Intent(context.applicationContext, SpeedMonitorService::class.java).apply {
                this.action = action
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && action != ACTION_STOP) {
                context.applicationContext.startForegroundService(intent)
            } else {
                context.applicationContext.startService(intent)
            }
        }

        fun formatNotificationContent(
            snapshot: RouterTelemetrySnapshot,
            paused: Boolean
        ): NotificationDisplayContent {
            if (paused) {
                return NotificationDisplayContent(
                    title = "مراقبة سرعة ZLT S25 متوقفة مؤقتاً",
                    subtitle = "اضغط «استئناف المراقبة» لمتابعة القياس",
                    expandedText = "المراقبة متوقفة مؤقتاً بناءً على طلبك.\nاضغط استئناف المراقبة أو افتح شاشة السرعة."
                )
            }

            val dlStr = snapshot.speed.downloadBytesPerSec?.let { TelemetryFormatter.formatSpeedBitsPerSec(it) } ?: "—"
            val ulStr = snapshot.speed.uploadBytesPerSec?.let { TelemetryFormatter.formatSpeedBitsPerSec(it) } ?: "—"
            val statusLabel = when {
                !snapshot.wifiConnected -> SpeedMeasurementSource.DISCONNECTED.arabicLabel
                !snapshot.sourceAvailable && snapshot.speed.source == SpeedMeasurementSource.DISCONNECTED ->
                    SpeedMeasurementSource.DISCONNECTED.arabicLabel
                else -> snapshot.speed.source.arabicLabel
            }
            val timeStr = if (snapshot.fetchedAtMs > 0L) {
                SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(snapshot.fetchedAtMs))
            } else {
                "—"
            }

            val title = "التنزيل: $dlStr  |  الرفع: $ulStr"
            val subtitle = "$statusLabel • آخر تحديث: $timeStr"
            val expanded = "سرعة التنزيل: $dlStr\n" +
                "سرعة الرفع: $ulStr\n" +
                "حالة الاتصال: $statusLabel\n" +
                "آخر تحديث: $timeStr"
            return NotificationDisplayContent(title, subtitle, expanded)
        }
    }
}
