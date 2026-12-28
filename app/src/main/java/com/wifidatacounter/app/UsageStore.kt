package com.wifidatacounter.app

import android.content.Context
import android.content.SharedPreferences
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

class UsageStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun ensurePeriodRollover(): Boolean {
        val now = Date()
        val todayKey = dayFormat.format(now)
        val monthKey = monthFormat.format(now)
        var changed = false

        val savedDay = prefs.getString(KEY_DAY_KEY, null)
        val savedMonth = prefs.getString(KEY_MONTH_KEY, null)

        val editor = prefs.edit()
        if (savedDay != todayKey) {
            editor.putString(KEY_DAY_KEY, todayKey)
            if (savedDay != null) {
                editor.putLong(KEY_TODAY_BYTES, 0L)
            }
            changed = true
        }
        if (savedMonth != monthKey) {
            editor.putString(KEY_MONTH_KEY, monthKey)
            if (savedMonth != null) {
                editor.putLong(KEY_MONTH_BYTES, 0L)
            }
            changed = true
        }
        if (changed) {
            editor.apply()
        }
        return changed
    }

    var targetSsid: String
        get() = prefs.getString(KEY_TARGET_SSID, "")?.trim() ?: ""
        set(value) = prefs.edit().putString(KEY_TARGET_SSID, cleanSsid(value)).apply()

    var dailyLimitMb: Double
        get() = prefs.getFloat(KEY_DAILY_LIMIT_MB, DEFAULT_DAILY_MB.toFloat()).toDouble()
            .coerceAtLeast(1.0)
        set(value) = prefs.edit().putFloat(KEY_DAILY_LIMIT_MB, value.coerceAtLeast(1.0).toFloat()).apply()

    var monthlyLimitMb: Double
        get() = prefs.getFloat(KEY_MONTHLY_LIMIT_MB, DEFAULT_MONTHLY_MB.toFloat()).toDouble()
            .coerceAtLeast(1.0)
        set(value) = prefs.edit().putFloat(KEY_MONTHLY_LIMIT_MB, value.coerceAtLeast(1.0).toFloat()).apply()

    var todayBytes: Long
        get() {
            ensurePeriodRollover()
            return prefs.getLong(KEY_TODAY_BYTES, 0L).coerceAtLeast(0L)
        }
        set(value) {
            ensurePeriodRollover()
            prefs.edit().putLong(KEY_TODAY_BYTES, value.coerceAtLeast(0L)).apply()
        }

    var monthBytes: Long
        get() {
            ensurePeriodRollover()
            return prefs.getLong(KEY_MONTH_BYTES, 0L).coerceAtLeast(0L)
        }
        set(value) {
            ensurePeriodRollover()
            prefs.edit().putLong(KEY_MONTH_BYTES, value.coerceAtLeast(0L)).apply()
        }

    @Synchronized
    fun addUsageBytes(delta: Long) {
        if (delta <= 0L) return
        ensurePeriodRollover()
        val newToday = prefs.getLong(KEY_TODAY_BYTES, 0L) + delta
        val newMonth = prefs.getLong(KEY_MONTH_BYTES, 0L) + delta
        prefs.edit()
            .putLong(KEY_TODAY_BYTES, newToday)
            .putLong(KEY_MONTH_BYTES, newMonth)
            .apply()
    }

    var isFloatingEnabled: Boolean
        get() = prefs.getBoolean(KEY_FLOATING_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_FLOATING_ENABLED, value).apply()

    var overlayX: Int
        get() = prefs.getInt(KEY_OVERLAY_X, 24)
        set(value) = prefs.edit().putInt(KEY_OVERLAY_X, value).apply()

    var overlayY: Int
        get() = prefs.getInt(KEY_OVERLAY_Y, 220)
        set(value) = prefs.edit().putInt(KEY_OVERLAY_Y, value).apply()

    var lastSpeedBytesPerSec: Long
        get() = prefs.getLong(KEY_LAST_SPEED, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SPEED, value.coerceAtLeast(0L)).apply()

    var lastDetectedSsid: String
        get() = prefs.getString(KEY_LAST_SSID, "") ?: ""
        set(value) = prefs.edit().putString(KEY_LAST_SSID, value).apply()

    var isTrackingActive: Boolean
        get() = prefs.getBoolean(KEY_IS_TRACKING, false)
        set(value) = prefs.edit().putBoolean(KEY_IS_TRACKING, value).apply()

    var statusLabel: String
        get() = prefs.getString(KEY_STATUS_LABEL, "Ready") ?: "Ready"
        set(value) = prefs.edit().putString(KEY_STATUS_LABEL, value).apply()

    fun resetToday() {
        ensurePeriodRollover()
        prefs.edit().putLong(KEY_TODAY_BYTES, 0L).apply()
    }

    fun resetMonth() {
        ensurePeriodRollover()
        prefs.edit()
            .putLong(KEY_TODAY_BYTES, 0L)
            .putLong(KEY_MONTH_BYTES, 0L)
            .apply()
    }

    val dailyLimitBytes: Long
        get() = (dailyLimitMb * BYTES_PER_MB).toLong()

    val monthlyLimitBytes: Long
        get() = (monthlyLimitMb * BYTES_PER_MB).toLong()

    val todayRemainingBytes: Long
        get() = dailyLimitBytes - todayBytes

    val monthlyRemainingBytes: Long
        get() = monthlyLimitBytes - monthBytes

    val isTodayExceeded: Boolean
        get() = todayBytes > dailyLimitBytes

    val isMonthExceeded: Boolean
        get() = monthBytes > monthlyLimitBytes

    fun currentMonthDisplayName(): String {
        return SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date()).uppercase(Locale.getDefault())
    }

    companion object {
        private const val PREFS_NAME = "wifi_data_counter_prefs"
        private const val KEY_DAY_KEY = "day_key"
        private const val KEY_MONTH_KEY = "month_key"
        private const val KEY_TARGET_SSID = "target_ssid"
        private const val KEY_DAILY_LIMIT_MB = "daily_limit_mb"
        private const val KEY_MONTHLY_LIMIT_MB = "monthly_limit_mb"
        private const val KEY_TODAY_BYTES = "today_bytes"
        private const val KEY_MONTH_BYTES = "month_bytes"
        private const val KEY_FLOATING_ENABLED = "floating_enabled"
        private const val KEY_OVERLAY_X = "overlay_x"
        private const val KEY_OVERLAY_Y = "overlay_y"
        private const val KEY_LAST_SPEED = "last_speed"
        private const val KEY_LAST_SSID = "last_ssid"
        private const val KEY_IS_TRACKING = "is_tracking"
        private const val KEY_STATUS_LABEL = "status_label"

        const val DEFAULT_DAILY_MB = 2048.0   // 2 GB
        const val DEFAULT_MONTHLY_MB = 51200.0 // 50 GB
        const val BYTES_PER_KB = 1024L
        const val BYTES_PER_MB = 1024L * 1024L
        const val BYTES_PER_GB = 1024L * 1024L * 1024L

        private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        private val monthFormat = SimpleDateFormat("yyyy-MM", Locale.US)

        fun cleanSsid(raw: String?): String {
            if (raw == null) return ""
            var s = raw.trim()
            if (s.length >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
                s = s.substring(1, s.length - 1)
            }
            if (s.equals("<unknown ssid>", ignoreCase = true)) return ""
            return s.trim()
        }

        fun formatBytes(bytes: Long): String {
            val sign = if (bytes < 0) "-" else ""
            val value = abs(bytes)
            return when {
                value >= BYTES_PER_GB -> String.format(Locale.US, "%s%.2f GB", sign, value.toDouble() / BYTES_PER_GB)
                value >= BYTES_PER_MB -> String.format(Locale.US, "%s%.1f MB", sign, value.toDouble() / BYTES_PER_MB)
                value >= BYTES_PER_KB -> String.format(Locale.US, "%s%.0f KB", sign, value.toDouble() / BYTES_PER_KB)
                else -> String.format(Locale.US, "%s%d B", sign, value)
            }
        }

        fun formatBytesCompact(bytes: Long): String {
            val sign = if (bytes < 0) "-" else ""
            val value = abs(bytes)
            return when {
                value >= BYTES_PER_GB -> String.format(Locale.US, "%s%.1f GB", sign, value.toDouble() / BYTES_PER_GB)
                value >= BYTES_PER_MB -> String.format(Locale.US, "%s%.0f MB", sign, value.toDouble() / BYTES_PER_MB)
                value >= BYTES_PER_KB -> String.format(Locale.US, "%s%.0f KB", sign, value.toDouble() / BYTES_PER_KB)
                else -> String.format(Locale.US, "%s0 MB", sign)
            }
        }

        fun formatSpeed(bytesPerSec: Long): String {
            val value = bytesPerSec.coerceAtLeast(0L)
            return when {
                value >= BYTES_PER_MB -> String.format(Locale.US, "%.1f MB/s", value.toDouble() / BYTES_PER_MB)
                else -> String.format(Locale.US, "%.0f KB/s", value.toDouble() / BYTES_PER_KB)
            }
        }
    }
}
