package com.example.data

import kotlinx.coroutines.flow.Flow

class BatteryRepository(private val dao: BatteryEventDao) {
    val allEvents: Flow<List<BatteryEvent>> = dao.getAllEvents()

    fun getLatestEvents(limit: Int): Flow<List<BatteryEvent>> = dao.getLatestEvents(limit)

    suspend fun insert(event: BatteryEvent) {
        dao.insertEvent(event)
    }

    suspend fun clear() {
        dao.clearAllEvents()
    }

    suspend fun pruneOldEvents(daysCount: Int) {
        val cutoff = System.currentTimeMillis() - (daysCount * 24L * 60 * 60 * 1000)
        dao.deleteEventsBefore(cutoff)
    }
}
