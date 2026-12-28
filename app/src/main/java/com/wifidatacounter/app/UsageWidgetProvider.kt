package com.wifidatacounter.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews

class UsageWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateSingleWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH_WIDGET) {
            MonitorService.ensureRunning(context)
            updateAllWidgets(context)
        }
    }

    companion object {
        const val ACTION_REFRESH_WIDGET = "com.wifidatacounter.app.ACTION_REFRESH_WIDGET"

        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, UsageWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isEmpty()) return
            for (id in ids) {
                updateSingleWidget(context, manager, id)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val store = UsageStore(context)
            store.ensurePeriodRollover()

            val views = RemoteViews(context.packageName, R.layout.widget_usage)

            val label = when {
                store.targetSsid.isNotBlank() -> store.targetSsid
                store.lastDetectedSsid.isNotBlank() -> store.lastDetectedSsid
                else -> "Any Wi-Fi"
            }
            views.setTextViewText(R.id.widgetSsid, label)

            val dotRes = when {
                store.isMonthExceeded || store.isTodayExceeded -> R.drawable.dot_red
                store.isTrackingActive -> R.drawable.dot_green
                else -> R.drawable.dot_gray
            }
            views.setImageViewResource(R.id.widgetStatusDot, dotRes)

            val todayUsed = store.todayBytes
            val todayLeft = store.todayRemainingBytes
            val monthUsed = store.monthBytes
            val monthLeft = store.monthlyRemainingBytes
            val monthLimit = store.monthlyLimitBytes.coerceAtLeast(1L)

            views.setTextViewText(R.id.widgetTodayUsed, UsageStore.formatBytesCompact(todayUsed))
            views.setTextViewText(
                R.id.widgetTodayLeft,
                if (todayLeft >= 0) "Left: ${UsageStore.formatBytesCompact(todayLeft)}"
                else "Over: ${UsageStore.formatBytesCompact(-todayLeft)}"
            )
            views.setTextColor(
                R.id.widgetTodayLeft,
                Color.parseColor(if (todayLeft >= 0) "#86EFAC" else "#FCA5A5")
            )

            views.setTextViewText(R.id.widgetMonthLeft, UsageStore.formatBytesCompact(monthLeft))
            views.setTextColor(
                R.id.widgetMonthLeft,
                Color.parseColor(if (monthLeft >= 0) "#38BDF8" else "#FCA5A5")
            )
            views.setTextViewText(R.id.widgetMonthUsed, "Used: ${UsageStore.formatBytesCompact(monthUsed)}")

            val percent = ((monthUsed.toDouble() / monthLimit.toDouble()) * 100.0).toInt().coerceIn(0, 100)
            views.setProgressBar(R.id.widgetMonthProgress, 100, percent, false)

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                0,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetRoot, openPending)

            val refreshIntent = Intent(context, UsageWidgetProvider::class.java).apply {
                action = ACTION_REFRESH_WIDGET
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                1,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetRefreshBtn, refreshPending)

            manager.updateAppWidget(appWidgetId, views)
        }
    }
}
