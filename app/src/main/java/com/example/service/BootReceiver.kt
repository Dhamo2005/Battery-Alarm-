package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.BatteryPreferences

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.d("BootReceiver", "Received action: $action")
        
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val preferences = BatteryPreferences(context.applicationContext)
            if (preferences.isStartOnBoot && preferences.isServiceRunning) {
                Log.d("BootReceiver", "Starting BatteryAlarmService on boot/update")
                val serviceIntent = Intent(context, BatteryAlarmService::class.java).apply {
                    this.action = BatteryAlarmService.ACTION_START_MONITOR
                }
                try {
                    ContextCompat.startForegroundService(context, serviceIntent)
                } catch (e: Exception) {
                    Log.e("BootReceiver", "Failed to start service on boot: ${e.message}")
                }
            }
        }
    }
}
