package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.data.BatteryDatabase
import com.example.data.BatteryEvent
import com.example.data.BatteryPreferences
import com.example.data.BatteryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class BatteryAlarmService : Service() {

    private val serviceJob = SupervisorJob()
    private val serviceScope = CoroutineScope(Dispatchers.IO + serviceJob)

    private lateinit var preferences: BatteryPreferences
    private lateinit var repository: BatteryRepository
    private val soundPlayer = BatterySoundPlayer()

    private var lastNotifiedLevel: Int = -1
    private var isLowAlertTriggered = false
    private var isHighAlertTriggered = false
    private var isCurrentlyCharging = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                handleBatteryChange(intent)
            }
        }
    }

    companion object {
        private const val TAG = "BatteryAlarmService"
        const val CHANNEL_MONITOR_ID = "battery_monitor_channel"
        const val CHANNEL_ALARM_ID = "battery_alarm_channel"
        const val MONITOR_NOTIFICATION_ID = 1001
        const val ALARM_NOTIFICATION_ID = 1002

        const val ACTION_DISMISS_ALARM = "com.example.ACTION_DISMISS_ALARM"
        const val ACTION_START_MONITOR = "com.example.ACTION_START_MONITOR"
        const val ACTION_STOP_MONITOR = "com.example.ACTION_STOP_MONITOR"
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Service onCreate")
        preferences = BatteryPreferences(applicationContext)
        val database = BatteryDatabase.getDatabase(applicationContext)
        repository = BatteryRepository(database.batteryEventDao())

        createNotificationChannels()
        registerBatteryReceiver()
        startForeground(MONITOR_NOTIFICATION_ID, createMonitorNotification(50, false))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "onStartCommand action: ${intent?.action}")
        when (intent?.action) {
            ACTION_DISMISS_ALARM -> {
                Log.d(TAG, "Dismiss alarm action received")
                soundPlayer.stopSound()
                dismissAlarmNotification()
            }
            ACTION_STOP_MONITOR -> {
                Log.d(TAG, "Stopping battery alarm service")
                preferences.isServiceRunning = false
                stopSelf()
            }
            ACTION_START_MONITOR -> {
                preferences.isServiceRunning = true
                updateForegroundNotification()
            }
            else -> {
                // Default start
                updateForegroundNotification()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        Log.d(TAG, "Service onDestroy")
        unregisterReceiver(batteryReceiver)
        soundPlayer.stopSound()
        serviceJob.cancel()
        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        Log.d(TAG, "onTrimMemory level: $level")
        if (preferences.isLowMemoryMode && level >= TRIM_MEMORY_RUNNING_LOW) {
            // Aggressive pruning of database log to save space in low memory mode
            serviceScope.launch {
                try {
                    repository.pruneOldEvents(1) // Keep only past 24h
                    Log.d(TAG, "Pruned database events due to low-memory trim")
                } catch (e: Exception) {
                    Log.e(TAG, "Error pruning old events: ${e.message}")
                }
            }
        }
    }

    private fun registerBatteryReceiver() {
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        registerReceiver(batteryReceiver, filter)
    }

    private fun handleBatteryChange(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        
        if (level == -1 || scale == -1) return

        val batteryPct = (level * 100 / scale.toFloat()).toInt()
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || 
                         status == BatteryManager.BATTERY_STATUS_FULL

        val chargingChanged = isCharging != isCurrentlyCharging
        isCurrentlyCharging = isCharging

        // Reset trigger states if battery returns to normal range
        val lowThreshold = preferences.lowThreshold
        val highThreshold = preferences.highThreshold

        // If plugged in and charging, reset low alarm so it can re-trigger when it drains later
        if (isCharging && batteryPct > lowThreshold) {
            isLowAlertTriggered = false
        }
        // If unplugged and draining, reset high alarm so it can re-trigger when it charges later
        if (!isCharging && batteryPct < highThreshold) {
            isHighAlertTriggered = false
        }

        // Log significant changes (e.g., plug/unplug, threshold breach, or level changes in 5% intervals)
        val shouldLog = chargingChanged || 
                         (batteryPct <= lowThreshold && !isLowAlertTriggered) || 
                         (batteryPct >= highThreshold && !isHighAlertTriggered) ||
                         (lastNotifiedLevel == -1 || Math.abs(batteryPct - lastNotifiedLevel) >= (if (preferences.isLowMemoryMode) 10 else 5))

        if (shouldLog) {
            lastNotifiedLevel = batteryPct
            val eventType = when {
                chargingChanged && isCharging -> "PLUGGED"
                chargingChanged && !isCharging -> "UNPLUGGED"
                batteryPct <= lowThreshold && !isLowAlertTriggered && preferences.isLowEnabled -> "LOW_ALERT"
                batteryPct >= highThreshold && !isHighAlertTriggered && preferences.isHighEnabled -> "FULL_ALERT"
                else -> "PERIODIC_LOG"
            }

            val info = if (chargingChanged) {
                if (isCharging) "Charger Connected" else "Charger Disconnected"
            } else if (eventType.endsWith("ALERT")) {
                "Threshold triggered at $batteryPct%"
            } else {
                "Battery at $batteryPct%"
            }

            serviceScope.launch {
                try {
                    repository.insert(
                        BatteryEvent(
                            batteryLevel = batteryPct,
                            eventType = eventType,
                            isCharging = isCharging,
                            additionalInfo = info
                        )
                    )
                    // Regular auto pruning to keep memory footprint small
                    val maxDays = if (preferences.isLowMemoryMode) 2 else 7
                    repository.pruneOldEvents(maxDays)
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to write event: ${e.message}")
                }
            }
        }

        // Check Low Battery Alert
        if (preferences.isLowEnabled && batteryPct <= lowThreshold && !isCharging && !isLowAlertTriggered) {
            isLowAlertTriggered = true
            triggerAlarmNotification(
                title = "Low Battery Alert!",
                message = "Battery has dropped to $batteryPct%. Please connect a charger.",
                isLow = true
            )
        }

        // Check Full/High Battery Alert
        if (preferences.isHighEnabled && batteryPct >= highThreshold && isCharging && !isHighAlertTriggered) {
            isHighAlertTriggered = true
            triggerAlarmNotification(
                title = "Battery Charged Alert!",
                message = "Battery has reached $batteryPct%. You can unplug the charger.",
                isLow = false
            )
        }

        // Update persistent status notification
        updateMonitorNotification(batteryPct, isCharging)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val monitorChannel = NotificationChannel(
                CHANNEL_MONITOR_ID,
                "Battery Monitor Active",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows the active battery status in the notification bar."
                setShowBadge(false)
            }

            val alarmChannel = NotificationChannel(
                CHANNEL_ALARM_ID,
                "Battery Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alert notifications when thresholds are reached."
                enableVibration(true)
                setBypassDnd(true) // Crucial to alert even if Do Not Disturb is on
            }

            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(monitorChannel)
            manager.createNotificationChannel(alarmChannel)
        }
    }

    private fun createMonitorNotification(level: Int, isCharging: Boolean): Notification {
        val chargeStatus = if (isCharging) "Charging" else "Discharging"
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, BatteryAlarmService::class.java).apply {
            action = ACTION_STOP_MONITOR
        }
        val stopPendingIntent = PendingIntent.getService(
            this, 1, stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_MONITOR_ID)
            .setContentTitle("Battery Monitoring: $level%")
            .setContentText("Status: $chargeStatus. Active in background.")
            .setSmallIcon(android.R.drawable.ic_lock_idle_low_battery)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop Service", stopPendingIntent)
            .build()
    }

    private fun updateMonitorNotification(level: Int, isCharging: Boolean) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(MONITOR_NOTIFICATION_ID, createMonitorNotification(level, isCharging))
    }

    private fun updateForegroundNotification() {
        // Read current battery level immediately to start with correct info
        val batteryStatus: Intent? = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: 50
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: 100
        val status = batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = (level * 100 / scale.toFloat()).toInt()
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL

        updateMonitorNotification(pct, isCharging)
    }

    private fun triggerAlarmNotification(title: String, message: String, isLow: Boolean) {
        Log.d(TAG, "Triggering alarm sound and notification")

        // Play Sound
        soundPlayer.playSound(preferences.alertSound)

        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 2, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Dismiss action
        val dismissIntent = Intent(this, BatteryAlarmService::class.java).apply {
            action = ACTION_DISMISS_ALARM
        }
        val dismissPendingIntent = PendingIntent.getService(
            this, 3, dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ALARM_ID)
            .setContentTitle(title)
            .setContentText(message)
            .setSmallIcon(if (isLow) android.R.drawable.ic_dialog_alert else android.R.drawable.ic_dialog_info)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_lock_silent_mode, "Mute & Dismiss", dismissPendingIntent)
            .build()

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(ALARM_NOTIFICATION_ID, notification)
    }

    private fun dismissAlarmNotification() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancel(ALARM_NOTIFICATION_ID)
    }
}
