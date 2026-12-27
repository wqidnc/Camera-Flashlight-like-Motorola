package com.example.cameragesture.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.example.cameragesture.R
import com.example.cameragesture.data.PreferencesRepository
import com.example.cameragesture.service.GestureForegroundService

class MotoGestureWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_TOGGLE_SERVICE = "com.example.cameragesture.widget.TOGGLE_SERVICE"
        const val ACTION_TOGGLE_TORCH = "com.example.cameragesture.widget.TOGGLE_TORCH"

        fun updateAllWidgets(context: Context) {
            val intent = Intent(context, MotoGestureWidgetProvider::class.java).apply {
                action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            }
            val ids = AppWidgetManager.getInstance(context).getAppWidgetIds(
                ComponentName(context, MotoGestureWidgetProvider::class.java)
            )
            intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            context.sendBroadcast(intent)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            updateWidget(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TOGGLE_SERVICE -> {
                val prefs = PreferencesRepository(context)
                val newState = !prefs.isServiceEnabled()
                prefs.setServiceEnabled(newState)
                if (newState) {
                    GestureForegroundService.startService(context)
                } else {
                    GestureForegroundService.stopService(context)
                }
                updateAllWidgets(context)
            }
            ACTION_TOGGLE_TORCH -> {
                GestureForegroundService.toggleFlashlightDirect(context)
                updateAllWidgets(context)
            }
        }
    }

    private fun updateWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
        val prefs = PreferencesRepository(context)
        val isEnabled = prefs.isServiceEnabled()

        val views = RemoteViews(context.packageName, R.layout.widget_moto_gesture)
        views.setTextViewText(
            R.id.widget_status,
            if (isEnabled) "Estado: Activo" else "Estado: Desactivado"
        )

        val serviceIntent = Intent(context, MotoGestureWidgetProvider::class.java).apply {
            action = ACTION_TOGGLE_SERVICE
        }
        val servicePendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            serviceIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.btn_toggle_service, servicePendingIntent)

        val torchIntent = Intent(context, MotoGestureWidgetProvider::class.java).apply {
            action = ACTION_TOGGLE_TORCH
        }
        val torchPendingIntent = PendingIntent.getBroadcast(
            context,
            1,
            torchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        views.setOnClickPendingIntent(R.id.btn_toggle_torch, torchPendingIntent)

        appWidgetManager.updateAppWidget(appWidgetId, views)
    }
}
