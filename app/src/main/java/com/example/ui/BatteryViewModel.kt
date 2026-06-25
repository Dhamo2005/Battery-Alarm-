package com.example.ui

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BatteryDatabase
import com.example.data.BatteryEvent
import com.example.data.BatteryPreferences
import com.example.data.BatteryRepository
import com.example.service.BatteryAlarmService
import com.example.service.BatterySoundPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BatteryViewModel(application: Application) : AndroidViewModel(application) {

    private val database = BatteryDatabase.getDatabase(application)
    private val repository = BatteryRepository(database.batteryEventDao())
    val preferences = BatteryPreferences(application)
    private val testSoundPlayer = BatterySoundPlayer()

    val allEvents: StateFlow<List<BatteryEvent>> = repository.allEvents
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    var currentBatteryPct by mutableIntStateOf(50)
        private set

    var isCurrentlyCharging by mutableStateOf(false)
        private set

    var isServiceRunningState by mutableStateOf(preferences.isServiceRunning)
        private set

    var lowThresholdState by mutableIntStateOf(preferences.lowThreshold)
    var isLowEnabledState by mutableStateOf(preferences.isLowEnabled)
    var highThresholdState by mutableIntStateOf(preferences.highThreshold)
    var isHighEnabledState by mutableStateOf(preferences.isHighEnabled)
    var isStartOnBootState by mutableStateOf(preferences.isStartOnBoot)
    var isLowMemoryState by mutableStateOf(preferences.isLowMemoryMode)
    var selectedSoundState by mutableStateOf(preferences.alertSound)

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_BATTERY_CHANGED) {
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                if (level != -1 && scale != -1) {
                    currentBatteryPct = (level * 100 / scale.toFloat()).toInt()
                }
                isCurrentlyCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || 
                                      status == BatteryManager.BATTERY_STATUS_FULL
            }
        }
    }

    init {
        // Register local battery receiver to display current battery state in real-time inside the UI
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        application.registerReceiver(batteryReceiver, filter)
        
        // Ensure background service state matches preferences
        if (preferences.isServiceRunning) {
            startBatteryService()
        }
    }

    override fun onCleared() {
        super.onCleared()
        try {
            getApplication<Application>().unregisterReceiver(batteryReceiver)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        testSoundPlayer.stopSound()
    }

    fun toggleService(enable: Boolean) {
        preferences.isServiceRunning = enable
        isServiceRunningState = enable
        if (enable) {
            startBatteryService()
        } else {
            stopBatteryService()
        }
    }

    private fun startBatteryService() {
        val intent = Intent(getApplication(), BatteryAlarmService::class.java).apply {
            action = BatteryAlarmService.ACTION_START_MONITOR
        }
        try {
            ContextCompat.startForegroundService(getApplication(), intent)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun stopBatteryService() {
        val intent = Intent(getApplication(), BatteryAlarmService::class.java)
        getApplication<Application>().stopService(intent)
    }

    fun saveLowThreshold(value: Int) {
        preferences.lowThreshold = value
        lowThresholdState = value
    }

    fun toggleLowAlert(enable: Boolean) {
        preferences.isLowEnabled = enable
        isLowEnabledState = enable
    }

    fun saveHighThreshold(value: Int) {
        preferences.highThreshold = value
        highThresholdState = value
    }

    fun toggleHighAlert(enable: Boolean) {
        preferences.isHighEnabled = enable
        isHighEnabledState = enable
    }

    fun toggleStartOnBoot(enable: Boolean) {
        preferences.isStartOnBoot = enable
        isStartOnBootState = enable
    }

    fun toggleLowMemoryMode(enable: Boolean) {
        preferences.isLowMemoryMode = enable
        isLowMemoryState = enable
    }

    fun saveAlertSound(sound: String) {
        preferences.alertSound = sound
        selectedSoundState = sound
    }

    fun playSoundPreview(sound: String) {
        testSoundPlayer.playSound(sound)
    }

    fun stopSoundPreview() {
        testSoundPlayer.stopSound()
    }

    fun clearHistory() {
        viewModelScope.launch {
            repository.clear()
        }
    }

    fun exportHistoryCsv(context: Context) {
        viewModelScope.launch {
            val eventsList = allEvents.value
            if (eventsList.isEmpty()) return@launch

            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
            val csvBuilder = StringBuilder()
            csvBuilder.append("ID,Timestamp,Battery Level,Event Type,Charging Status,Details\n")
            
            for (event in eventsList) {
                val dateStr = sdf.format(Date(event.timestamp))
                val isChargingStr = if (event.isCharging) "Charging" else "Discharging"
                val escapedInfo = (event.additionalInfo ?: "").replace("\"", "\"\"")
                csvBuilder.append("${event.id},\"$dateStr\",${event.batteryLevel}%,${event.eventType},$isChargingStr,\"$escapedInfo\"\n")
            }

            // Share the CSV
            val csvContent = csvBuilder.toString()
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_SUBJECT, "Battery Alarm Event Log Export")
                putExtra(Intent.EXTRA_TEXT, csvContent)
            }
            val chooser = Intent.createChooser(shareIntent, "Export Battery History Data")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        }
    }
}
