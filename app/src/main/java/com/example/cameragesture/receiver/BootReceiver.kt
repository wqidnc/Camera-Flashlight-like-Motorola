package com.example.cameragesture.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.cameragesture.data.PreferencesRepository
import com.example.cameragesture.service.GestureForegroundService

class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val prefs = PreferencesRepository(context)
            if (prefs.isServiceEnabled()) {
                GestureForegroundService.startService(context)
            }
        }
    }
}
