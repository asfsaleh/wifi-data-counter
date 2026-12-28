package com.wifidatacounter.app

import android.Manifest
import android.app.AlertDialog
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.wifidatacounter.app.databinding.ActivityMainBinding
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var store: UsageStore
    private var suppressSwitchCallback = false

    private val statsReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            renderUi()
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        MonitorService.requestRefresh(this)
        renderUi()
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        MonitorService.ensureRunning(this)
    }

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (Settings.canDrawOverlays(this)) {
            MonitorService.setFloating(this, true)
            Toast.makeText(this, "Floating overlay turned ON", Toast.LENGTH_SHORT).show()
        } else {
            store.isFloatingEnabled = false
            Toast.makeText(this, "Overlay permission required for floating icon", Toast.LENGTH_SHORT).show()
        }
        renderUi()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        store = UsageStore(this)
        loadSettingsIntoInputs()
        setupListeners()
        requestNotificationPermissionIfNeeded()
        MonitorService.ensureRunning(this)
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(MonitorService.ACTION_STATS_UPDATED)
        ContextCompat.registerReceiver(
            this,
            statsReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        MonitorService.requestRefresh(this)
        renderUi()
    }

    override fun onPause() {
        super.onPause()
        try {
            unregisterReceiver(statsReceiver)
        } catch (_: Exception) {
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun loadSettingsIntoInputs() {
        binding.inputTargetSsid.setText(store.targetSsid)
        binding.inputDailyLimit.setText(formatNumberInput(store.dailyLimitMb))
        binding.inputMonthlyLimit.setText(formatNumberInput(store.monthlyLimitMb))
    }

    private fun formatNumberInput(value: Double): String {
        return if (value % 1.0 == 0.0) {
            value.toLong().toString()
        } else {
            String.format(Locale.US, "%.1f", value)
        }
    }

    private fun setupListeners() {
        binding.btnGrantLocation.setOnClickListener {
            val wifiState = WifiHelper.getCurrentWifiState(this)
            if (!wifiState.hasLocationPermission) {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            } else if (!wifiState.isLocationEnabled) {
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }
        }

        binding.switchFloating.setOnCheckedChangeListener { _, isChecked ->
            if (suppressSwitchCallback) return@setOnCheckedChangeListener
            if (isChecked) {
                if (Settings.canDrawOverlays(this)) {
                    MonitorService.setFloating(this, true)
                } else {
                    suppressSwitchCallback = true
                    binding.switchFloating.isChecked = false
                    suppressSwitchCallback = false
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    overlayPermissionLauncher.launch(intent)
                }
            } else {
                MonitorService.setFloating(this, false)
            }
        }

        binding.btnAddWidget.setOnClickListener {
            pinWidgetToHomeScreen()
        }

        binding.btnUseCurrentWifi.setOnClickListener {
            val wifiState = WifiHelper.getCurrentWifiState(this)
            if (!wifiState.hasLocationPermission) {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
                Toast.makeText(this, "Allow Location permission, then tap again", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!wifiState.isLocationEnabled) {
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                Toast.makeText(this, "Turn ON Location to read Wi-Fi name", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (wifiState.ssid.isBlank()) {
                Toast.makeText(this, "Connect to a Wi-Fi network first", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            binding.inputTargetSsid.setText(wifiState.ssid)
            store.targetSsid = wifiState.ssid
            MonitorService.requestRefresh(this)
            Toast.makeText(this, "Target set to: ${wifiState.ssid}", Toast.LENGTH_SHORT).show()
        }

        binding.btnSaveSettings.setOnClickListener {
            val ssid = binding.inputTargetSsid.text?.toString()?.trim() ?: ""
            val dailyMb = binding.inputDailyLimit.text?.toString()?.toDoubleOrNull()
            val monthlyMb = binding.inputMonthlyLimit.text?.toString()?.toDoubleOrNull()

            if (dailyMb == null || dailyMb <= 0.0) {
                binding.inputDailyLimit.error = "Enter valid MB"
                return@setOnClickListener
            }
            if (monthlyMb == null || monthlyMb <= 0.0) {
                binding.inputMonthlyLimit.error = "Enter valid MB"
                return@setOnClickListener
            }

            store.targetSsid = ssid
            store.dailyLimitMb = dailyMb
            store.monthlyLimitMb = monthlyMb
            MonitorService.requestRefresh(this)
            UsageWidgetProvider.updateAllWidgets(this)
            Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show()
            renderUi()
        }

        binding.btnAdjustUsage.setOnClickListener {
            showAdjustUsageDialog()
        }

        binding.btnResetToday.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Reset Today's Usage?")
                .setMessage("This sets today's counter back to 0 MB. Monthly total stays unchanged.")
                .setPositiveButton("Reset") { _, _ ->
                    store.resetToday()
                    MonitorService.requestRefresh(this)
                    UsageWidgetProvider.updateAllWidgets(this)
                    renderUi()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        binding.btnResetMonth.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Reset Monthly Usage?")
                .setMessage("This sets both Today and This Month counters back to 0 MB.")
                .setPositiveButton("Reset") { _, _ ->
                    store.resetMonth()
                    MonitorService.requestRefresh(this)
                    UsageWidgetProvider.updateAllWidgets(this)
                    renderUi()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }
    }

    private fun pinWidgetToHomeScreen() {
        val manager = AppWidgetManager.getInstance(this)
        val provider = ComponentName(this, UsageWidgetProvider::class.java)
        if (manager.isRequestPinAppWidgetSupported) {
            manager.requestPinAppWidget(provider, null, null)
        } else {
            AlertDialog.Builder(this)
                .setTitle("Add Widget")
                .setMessage("Long-press on your Home Screen → tap Widgets → find \"WiFi Data Counter\" and drag it onto your screen.")
                .setPositiveButton("OK", null)
                .show()
        }
    }

    private fun showAdjustUsageDialog() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 24, 56, 8)
        }

        val todayLabel = TextView(this).apply { text = "Today's used (MB):" }
        val todayInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(formatNumberInput(store.todayBytes.toDouble() / UsageStore.BYTES_PER_MB))
        }

        val monthLabel = TextView(this).apply {
            text = "Monthly used (MB):"
            setPadding(0, 24, 0, 0)
        }
        val monthInput = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(formatNumberInput(store.monthBytes.toDouble() / UsageStore.BYTES_PER_MB))
        }

        container.addView(todayLabel)
        container.addView(todayInput)
        container.addView(monthLabel)
        container.addView(monthInput)

        AlertDialog.Builder(this)
            .setTitle("Adjust Used Data (MB)")
            .setView(container)
            .setPositiveButton("Save") { _, _ ->
                val newTodayMb = todayInput.text.toString().toDoubleOrNull()
                val newMonthMb = monthInput.text.toString().toDoubleOrNull()
                if (newTodayMb != null && newTodayMb >= 0) {
                    store.todayBytes = (newTodayMb * UsageStore.BYTES_PER_MB).toLong()
                }
                if (newMonthMb != null && newMonthMb >= 0) {
                    store.monthBytes = (newMonthMb * UsageStore.BYTES_PER_MB).toLong()
                }
                MonitorService.requestRefresh(this)
                UsageWidgetProvider.updateAllWidgets(this)
                renderUi()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun renderUi() {
        store.ensurePeriodRollover()
        val wifiState = WifiHelper.getCurrentWifiState(this)

        // Status & speed
        val statusColorDot = when {
            store.isMonthExceeded || store.isTodayExceeded -> R.drawable.dot_red
            store.isTrackingActive -> R.drawable.dot_green
            else -> R.drawable.dot_gray
        }
        binding.statusDot.setBackgroundResource(statusColorDot)
        binding.statusText.text = store.statusLabel
        binding.speedBadge.text = UsageStore.formatSpeed(store.lastSpeedBytesPerSec)

        // Current Wi-Fi label
        binding.currentWifiInfo.text = when {
            !wifiState.isWifiConnected -> "Connected: Not on Wi-Fi"
            wifiState.ssid.isNotBlank() -> "Connected: ${wifiState.ssid}"
            else -> "Connected: Wi-Fi (name hidden — grant Location)"
        }

        // Location warning banner
        val needsLocation = !wifiState.hasLocationPermission || !wifiState.isLocationEnabled
        binding.locationBanner.visibility = if (needsLocation) View.VISIBLE else View.GONE
        if (needsLocation) {
            binding.locationBannerText.text = if (!wifiState.hasLocationPermission) {
                "Allow Location permission to detect a specific Wi-Fi name (SSID)."
            } else {
                "Turn ON Location (GPS) so Android allows reading your Wi-Fi name."
            }
            binding.btnGrantLocation.text = if (!wifiState.hasLocationPermission) "Allow" else "Open"
        }

        // Today card
        val todayUsed = store.todayBytes
        val todayLimit = store.dailyLimitBytes.coerceAtLeast(1L)
        val todayRemain = store.todayRemainingBytes
        val todayPct = ((todayUsed.toDouble() / todayLimit.toDouble()) * 100.0).toInt().coerceIn(0, 100)

        binding.todayLimitLabel.text = "Limit: ${UsageStore.formatBytes(todayLimit)}"
        binding.todayUsedValue.text = UsageStore.formatBytes(todayUsed)
        binding.todayRemainValue.text = if (todayRemain >= 0) {
            "Left: ${UsageStore.formatBytes(todayRemain)}"
        } else {
            "Over: ${UsageStore.formatBytes(-todayRemain)}"
        }
        val todayColor = progressColor(todayPct, todayRemain < 0)
        binding.todayRemainValue.setTextColor(todayColor)
        binding.todayProgress.progress = todayPct
        binding.todayProgress.progressTintList = ColorStateList.valueOf(todayColor)

        // Monthly card
        val monthUsed = store.monthBytes
        val monthLimit = store.monthlyLimitBytes.coerceAtLeast(1L)
        val monthRemain = store.monthlyRemainingBytes
        val monthPct = ((monthUsed.toDouble() / monthLimit.toDouble()) * 100.0).toInt().coerceIn(0, 100)

        binding.monthTitleLabel.text = store.currentMonthDisplayName()
        binding.monthLimitLabel.text = "Limit: ${UsageStore.formatBytes(monthLimit)}"
        binding.monthUsedValue.text = UsageStore.formatBytes(monthUsed)
        binding.monthRemainValue.text = if (monthRemain >= 0) {
            "Left: ${UsageStore.formatBytes(monthRemain)}"
        } else {
            "Over: ${UsageStore.formatBytes(-monthRemain)}"
        }
        val monthColor = progressColor(monthPct, monthRemain < 0)
        binding.monthRemainValue.setTextColor(monthColor)
        binding.monthProgress.progress = monthPct
        binding.monthProgress.progressTintList = ColorStateList.valueOf(monthColor)

        // Floating switch
        val activeFloating = store.isFloatingEnabled && Settings.canDrawOverlays(this)
        suppressSwitchCallback = true
        binding.switchFloating.isChecked = activeFloating
        suppressSwitchCallback = false
    }

    private fun progressColor(percent: Int, exceeded: Boolean): Int {
        return when {
            exceeded || percent >= 95 -> ContextCompat.getColor(this, R.color.accent_red)
            percent >= 75 -> ContextCompat.getColor(this, R.color.accent_amber)
            else -> ContextCompat.getColor(this, R.color.primary)
        }
    }
}
