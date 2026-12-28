package com.wifidatacounter.app

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.net.TrafficStats
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlin.math.abs

class MonitorService : Service() {

    private lateinit var store: UsageStore
    private lateinit var notificationManager: NotificationManager
    private lateinit var windowManager: WindowManager

    private val handler = Handler(Looper.getMainLooper())
    private var floatingView: View? = null
    private var floatingParams: WindowManager.LayoutParams? = null

    private var lastTotalWifiBytes: Long = -1L
    private var lastTickTimeMs: Long = 0L
    private var wasMatchingTarget: Boolean = false
    private var tickCount: Int = 0
    private var lastKnownSsid: String = ""

    private val tickRunnable = object : Runnable {
        override fun run() {
            performSampleTick()
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = UsageStore(this)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        createNotificationChannel()
        startForegroundCompat(buildNotification())

        updateFloatingVisibility()
        performSampleTick()
        handler.post(tickRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_TOGGLE_FLOATING -> {
                if (Settings.canDrawOverlays(this)) {
                    store.isFloatingEnabled = !store.isFloatingEnabled
                } else {
                    store.isFloatingEnabled = false
                }
                updateFloatingVisibility()
                refreshAllOutputs(forceWidget = true)
            }
            ACTION_SET_FLOATING -> {
                val enabled = intent.getBooleanExtra(EXTRA_FLOATING_ENABLED, false)
                store.isFloatingEnabled = enabled && Settings.canDrawOverlays(this)
                updateFloatingVisibility()
                refreshAllOutputs(forceWidget = true)
            }
            ACTION_REFRESH -> {
                performSampleTick()
                updateFloatingVisibility()
                refreshAllOutputs(forceWidget = true)
            }
            else -> {
                updateFloatingVisibility()
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tickRunnable)
        removeFloatingView()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun readNonMobileBytes(): Long {
        val totalRx = TrafficStats.getTotalRxBytes()
        val totalTx = TrafficStats.getTotalTxBytes()
        if (totalRx == TrafficStats.UNSUPPORTED.toLong() || totalTx == TrafficStats.UNSUPPORTED.toLong()) {
            return -1L
        }
        val mobileRx = TrafficStats.getMobileRxBytes().takeIf { it >= 0L } ?: 0L
        val mobileTx = TrafficStats.getMobileTxBytes().takeIf { it >= 0L } ?: 0L
        return ((totalRx + totalTx) - (mobileRx + mobileTx)).coerceAtLeast(0L)
    }

    private fun performSampleTick() {
        store.ensurePeriodRollover()
        val now = System.currentTimeMillis()
        val wifiState = WifiHelper.getCurrentWifiState(this)

        if (!wifiState.isWifiConnected) {
            lastKnownSsid = ""
        } else if (wifiState.ssid.isNotBlank()) {
            lastKnownSsid = wifiState.ssid
        }

        val effectiveState = if (wifiState.isWifiConnected && wifiState.ssid.isBlank() && lastKnownSsid.isNotBlank()) {
            wifiState.copy(ssid = lastKnownSsid)
        } else {
            wifiState
        }

        store.lastDetectedSsid = if (effectiveState.isWifiConnected) effectiveState.ssid else ""

        val target = store.targetSsid
        val matches = WifiHelper.matchesTarget(effectiveState, target)
        val currentBytes = readNonMobileBytes()

        var speedBps = 0L
        if (matches && currentBytes >= 0L) {
            if (wasMatchingTarget && lastTotalWifiBytes >= 0L && currentBytes >= lastTotalWifiBytes) {
                val delta = currentBytes - lastTotalWifiBytes
                val elapsedMs = (now - lastTickTimeMs).coerceAtLeast(500L)
                // Guard against absurd counter spikes (> 500 MB in 2 sec)
                if (delta in 1L..(500L * UsageStore.BYTES_PER_MB)) {
                    store.addUsageBytes(delta)
                    speedBps = (delta * 1000L) / elapsedMs
                }
            }
            lastTotalWifiBytes = currentBytes
        } else {
            lastTotalWifiBytes = currentBytes
        }

        wasMatchingTarget = matches
        lastTickTimeMs = now
        store.isTrackingActive = matches
        store.lastSpeedBytesPerSec = speedBps

        store.statusLabel = when {
            !effectiveState.isWifiConnected -> "No Wi-Fi connected"
            target.isNotBlank() && effectiveState.ssid.isBlank() -> "Allow Location to verify Wi-Fi"
            target.isNotBlank() && !matches -> "Paused (on ${effectiveState.ssid})"
            matches && effectiveState.ssid.isNotBlank() -> "Tracking: ${effectiveState.ssid}"
            else -> "Tracking: Any Wi-Fi"
        }

        tickCount++
        refreshAllOutputs(forceWidget = tickCount % 3 == 0)
    }

    private fun refreshAllOutputs(forceWidget: Boolean) {
        updateFloatingContent()
        notificationManager.notify(NOTIFICATION_ID, buildNotification())
        if (forceWidget) {
            UsageWidgetProvider.updateAllWidgets(this)
        }
        sendBroadcast(Intent(ACTION_STATS_UPDATED).setPackage(packageName))
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.channel_description)
            setShowBadge(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIntent = Intent(this, MonitorService::class.java).apply {
            action = ACTION_TOGGLE_FLOATING
        }
        val togglePending = PendingIntent.getService(
            this,
            2,
            toggleIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val todayStr = UsageStore.formatBytes(store.todayBytes)
        val monthLeftStr = UsageStore.formatBytes(store.monthlyRemainingBytes)
        val toggleLabel = if (store.isFloatingEnabled && floatingView != null) "Hide Floating" else "Show Floating"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_wifi)
            .setContentTitle("Today: $todayStr  •  Left: $monthLeftStr")
            .setContentText(store.statusLabel)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPending)
            .addAction(0, toggleLabel, togglePending)
            .build()
    }

    @SuppressLint("ClickableViewAccessibility", "InflateParams")
    private fun updateFloatingVisibility() {
        val shouldShow = store.isFloatingEnabled && Settings.canDrawOverlays(this)
        if (!shouldShow) {
            removeFloatingView()
            return
        }
        if (floatingView != null) {
            updateFloatingContent()
            return
        }

        val view = LayoutInflater.from(this).inflate(R.layout.view_floating_overlay, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = store.overlayX
            y = store.overlayY
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 8 || abs(dy) > 8) {
                        moved = true
                    }
                    params.x = initialX + dx
                    params.y = initialY + dy
                    try {
                        windowManager.updateViewLayout(view, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) {
                        store.overlayX = params.x
                        store.overlayY = params.y
                    } else {
                        val openIntent = Intent(this, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        startActivity(openIntent)
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager.addView(view, params)
            floatingView = view
            floatingParams = params
            updateFloatingContent()
        } catch (_: Exception) {
            floatingView = null
            floatingParams = null
        }
    }

    private fun updateFloatingContent() {
        val view = floatingView ?: return
        val dot = view.findViewById<View>(R.id.floatingDot)
        val todayText = view.findViewById<TextView>(R.id.floatingTodayText)
        val leftText = view.findViewById<TextView>(R.id.floatingMonthLeftText)

        val dotRes = when {
            store.isMonthExceeded || store.isTodayExceeded -> R.drawable.dot_red
            store.isTrackingActive -> R.drawable.dot_green
            else -> R.drawable.dot_gray
        }
        dot.setBackgroundResource(dotRes)

        todayText.text = "T: ${UsageStore.formatBytesCompact(store.todayBytes)}"
        val monthLeft = store.monthlyRemainingBytes
        leftText.text = "L: ${UsageStore.formatBytesCompact(monthLeft)}"
        leftText.setTextColor(
            Color.parseColor(if (monthLeft >= 0) "#7DD3FC" else "#FCA5A5")
        )
    }

    private fun removeFloatingView() {
        floatingView?.let {
            try {
                windowManager.removeView(it)
            } catch (_: Exception) {
            }
        }
        floatingView = null
        floatingParams = null
    }

    companion object {
        const val CHANNEL_ID = "wifi_data_counter_monitor"
        const val NOTIFICATION_ID = 1001
        const val POLL_INTERVAL_MS = 2000L

        const val ACTION_STATS_UPDATED = "com.wifidatacounter.app.ACTION_STATS_UPDATED"
        const val ACTION_TOGGLE_FLOATING = "com.wifidatacounter.app.ACTION_TOGGLE_FLOATING"
        const val ACTION_SET_FLOATING = "com.wifidatacounter.app.ACTION_SET_FLOATING"
        const val ACTION_REFRESH = "com.wifidatacounter.app.ACTION_REFRESH"
        const val EXTRA_FLOATING_ENABLED = "extra_floating_enabled"

        fun ensureRunning(context: Context) {
            val intent = Intent(context, MonitorService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun setFloating(context: Context, enabled: Boolean) {
            val intent = Intent(context, MonitorService::class.java).apply {
                action = ACTION_SET_FLOATING
                putExtra(EXTRA_FLOATING_ENABLED, enabled)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun requestRefresh(context: Context) {
            val intent = Intent(context, MonitorService::class.java).apply {
                action = ACTION_REFRESH
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
