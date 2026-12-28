package com.wifidatacounter.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat

data class WifiState(
    val isWifiConnected: Boolean,
    val ssid: String,
    val hasLocationPermission: Boolean,
    val isLocationEnabled: Boolean
)

object WifiHelper {

    fun hasLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isLocationEnabled(context: Context): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            @Suppress("DEPRECATION")
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }
    }

    fun getCurrentWifiState(context: Context): WifiState {
        val hasPerm = hasLocationPermission(context)
        val locEnabled = isLocationEnabled(context)

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return WifiState(false, "", hasPerm, locEnabled)

        val activeNetwork = cm.activeNetwork ?: return WifiState(false, "", hasPerm, locEnabled)
        val caps = cm.getNetworkCapabilities(activeNetwork)
            ?: return WifiState(false, "", hasPerm, locEnabled)

        val isWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        if (!isWifi) {
            return WifiState(false, "", hasPerm, locEnabled)
        }

        var ssid = ""
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val info = caps.transportInfo as? WifiInfo
            ssid = UsageStore.cleanSsid(info?.ssid)
        }

        if (ssid.isEmpty()) {
            try {
                val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                @Suppress("DEPRECATION")
                val info = wm?.connectionInfo
                ssid = UsageStore.cleanSsid(info?.ssid)
            } catch (_: SecurityException) {
                ssid = ""
            }
        }

        return WifiState(true, ssid, hasPerm, locEnabled)
    }

    fun matchesTarget(wifiState: WifiState, targetSsid: String): Boolean {
        if (!wifiState.isWifiConnected) return false
        if (targetSsid.isBlank()) return true
        if (wifiState.ssid.isBlank()) return false
        return wifiState.ssid.equals(targetSsid.trim(), ignoreCase = true)
    }
}
