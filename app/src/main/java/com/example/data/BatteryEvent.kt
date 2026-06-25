package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "battery_events")
data class BatteryEvent(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val batteryLevel: Int,
    val eventType: String, // "LOW_ALERT", "FULL_ALERT", "PLUGGED", "UNPLUGGED", "PERIODIC_LOG"
    val isCharging: Boolean,
    val additionalInfo: String? = null
)
