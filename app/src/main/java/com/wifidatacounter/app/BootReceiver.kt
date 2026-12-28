package com.wifidatacounter.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED ||
            intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            try {
                MonitorService.ensureRunning(context)
            } catch (_: Exception) {
                // On strict OEM background restrictions, service starts next time user opens app.
            }
            UsageWidgetProvider.updateAllWidgets(context)
        }
    }
}
