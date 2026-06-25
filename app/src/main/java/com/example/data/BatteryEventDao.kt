package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BatteryEventDao {
    @Query("SELECT * FROM battery_events ORDER BY timestamp DESC")
    fun getAllEvents(): Flow<List<BatteryEvent>>

    @Query("SELECT * FROM battery_events ORDER BY timestamp DESC LIMIT :limit")
    fun getLatestEvents(limit: Int): Flow<List<BatteryEvent>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: BatteryEvent)

    @Query("DELETE FROM battery_events")
    suspend fun clearAllEvents()

    @Query("DELETE FROM battery_events WHERE timestamp < :beforeTimestamp")
    suspend fun deleteEventsBefore(beforeTimestamp: Long)
}
