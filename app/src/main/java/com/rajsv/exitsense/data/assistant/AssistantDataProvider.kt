package com.rajsv.exitsense.data.assistant

import android.content.Context
import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.Location
import com.rajsv.exitsense.data.model.ReminderItem
import com.rajsv.exitsense.data.model.safety.SafetyZone
import com.rajsv.exitsense.data.repository.HistoryRepository
import com.rajsv.exitsense.data.repository.HistoryStats
import com.rajsv.exitsense.data.repository.ItemsRepository
import com.rajsv.exitsense.data.repository.LocationsRepository
import com.rajsv.exitsense.data.repository.safety.SafetyZonesRepository
import kotlinx.coroutines.flow.first

/**
 * Contract for read-only data access required by the ExitSense Assistant.
 * Ensures that the Assistant queries data exclusively through repository layers.
 */
interface AssistantDataProvider {
    suspend fun getItems(): List<ReminderItem>
    suspend fun getLocations(): List<Location>
    suspend fun getHistoryEntries(): List<HistoryEntry>
    suspend fun getHistoryStats(): HistoryStats
    suspend fun getSafetyZones(): List<SafetyZone> = emptyList()
}

/**
 * Standard implementation delegating to the existing protected repositories.
 */
class RepositoryAssistantDataProvider(
    private val context: Context
) : AssistantDataProvider {

    override suspend fun getItems(): List<ReminderItem> {
        return ItemsRepository.getItems(context).first()
    }

    override suspend fun getLocations(): List<Location> {
        return LocationsRepository.getLocations(context).first()
    }

    override suspend fun getHistoryEntries(): List<HistoryEntry> {
        return HistoryRepository.getHistoryEntries(context).first()
    }

    override suspend fun getHistoryStats(): HistoryStats {
        return HistoryRepository.getHistoryStats(context).first()
    }

    override suspend fun getSafetyZones(): List<SafetyZone> {
        return SafetyZonesRepository.getAllSafetyZones(context).first()
    }
}
