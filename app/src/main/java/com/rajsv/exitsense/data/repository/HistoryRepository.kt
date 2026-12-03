package com.rajsv.exitsense.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.rajsv.exitsense.data.model.AccountScope
import com.rajsv.exitsense.data.model.HistoryEntry
import com.rajsv.exitsense.data.model.HistoryStatus
import com.rajsv.exitsense.data.model.ItemIcon
import com.rajsv.exitsense.data.model.UserDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

val Context.historyDataStore: DataStore<Preferences> by preferencesDataStore(name = "history_data")

// Serializable version of HistoryEntry for DataStore
data class SerializableHistoryEntry(
    val id: String,
    val itemId: String,
    val itemName: String,
    val itemIconName: String,  // Store icon name as String
    val locationName: String?,
    val status: String,  // Store status as String
    val timestamp: Long,
    val date: String,
    val time: String
)

object HistoryRepository {

    private const val HISTORY_KEY_PREFIX = "history_entries"
    private val gson = Gson()

    private fun scopedHistoryKey(scopeId: String?): Preferences.Key<String>? {
        val keyName = AccountScope.scopedKeyName(HISTORY_KEY_PREFIX, scopeId) ?: return null
        return stringPreferencesKey(keyName)
    }

    // Get all history entries
    fun getHistoryEntries(context: Context): Flow<List<HistoryEntry>> {
        return combine(
            UserDataStore.getActiveScopeIdFlow(context),
            context.historyDataStore.data
        ) { scopeId, preferences ->
            val key = scopedHistoryKey(scopeId) ?: return@combine emptyList()
            val json = preferences[key] ?: "[]"
            val type = object : TypeToken<List<SerializableHistoryEntry>>() {}.type
            val serializableEntries: List<SerializableHistoryEntry> =
                gson.fromJson(json, type) ?: emptyList()

            serializableEntries.map { it.toHistoryEntry() }
                .sortedByDescending { it.timestamp }
        }.distinctUntilChanged()
    }

    // Add new history entry
    suspend fun addHistoryEntry(
        context: Context,
        itemId: String,
        itemName: String,
        itemIcon: ItemIcon,
        locationName: String?,
        status: HistoryStatus
    ) {
        val key = scopedHistoryKey(UserDataStore.getCurrentScopeId(context)) ?: return
        context.historyDataStore.edit { preferences ->
            val json = preferences[key] ?: "[]"
            val type = object : TypeToken<MutableList<SerializableHistoryEntry>>() {}.type
            val entries: MutableList<SerializableHistoryEntry> =
                gson.fromJson(json, type) ?: mutableListOf()

            val newEntry = SerializableHistoryEntry(
                id = UUID.randomUUID().toString(),
                itemId = itemId,
                itemName = itemName,
                itemIconName = itemIcon.name,  // Store enum name
                locationName = locationName,
                status = status.name,  // Store enum name
                timestamp = System.currentTimeMillis(),
                date = getCurrentDate(),
                time = getCurrentTime()
            )

            entries.add(0, newEntry)

            // Keep only last 100 entries
            if (entries.size > 100) {
                entries.removeAt(entries.size - 1)
            }

            preferences[key] = gson.toJson(entries)
        }
    }

    // Clear all history
    suspend fun clearHistory(context: Context) {
        val key = scopedHistoryKey(UserDataStore.getCurrentScopeId(context)) ?: return
        context.historyDataStore.edit { preferences ->
            preferences[key] = "[]"
        }
    }

    // Delete specific entry
    suspend fun deleteHistoryEntry(context: Context, entryId: String) {
        val key = scopedHistoryKey(UserDataStore.getCurrentScopeId(context)) ?: return
        context.historyDataStore.edit { preferences ->
            val json = preferences[key] ?: "[]"
            val type = object : TypeToken<MutableList<SerializableHistoryEntry>>() {}.type
            val entries: MutableList<SerializableHistoryEntry> =
                gson.fromJson(json, type) ?: mutableListOf()

            entries.removeAll { it.id == entryId }

            preferences[key] = gson.toJson(entries)
        }
    }

    // Get history for specific item
    fun getHistoryForItem(context: Context, itemId: String): Flow<List<HistoryEntry>> {
        return getHistoryEntries(context).map { entries ->
            entries.filter { it.itemId == itemId }
        }
    }

    // Get history statistics
    fun getHistoryStats(context: Context): Flow<HistoryStats> {
        return getHistoryEntries(context).map { entries ->
            HistoryStats(
                totalReminders = entries.size,
                acknowledged = entries.count { it.status == HistoryStatus.ACKNOWLEDGED },
                forgotten = entries.count { it.status == HistoryStatus.FORGOT },
                dismissed = entries.count { it.status == HistoryStatus.DISMISSED },
                streak = calculateStreak(entries)
            )
        }
    }

    private fun calculateStreak(entries: List<HistoryEntry>): Int {
        if (entries.isEmpty()) return 0
        
        try {
            val entriesByDate = entries.groupBy { it.date }
            val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
            val sortedDates = entriesByDate.keys.toList().sortedByDescending { 
                try { sdf.parse(it)?.time ?: 0L } catch (e: Exception) { 0L }
            }
            
            var streak = 0
            val calendar = Calendar.getInstance()
            
            // Start from today or yesterday
            val today = sdf.format(calendar.time)
            calendar.add(Calendar.DAY_OF_YEAR, -1)
            val yesterday = sdf.format(calendar.time)
            
            var expectedDate = if (entriesByDate.containsKey(today)) today else yesterday
            
            for (date in sortedDates) {
                if (date != expectedDate) break
                
                val dayEntries = entriesByDate[date] ?: emptyList()
                val hadForgotten = dayEntries.any { it.status == HistoryStatus.FORGOT }
                
                if (!hadForgotten) {
                    streak++
                    // Move to previous day
                    val d = try { sdf.parse(date) } catch (e: Exception) { null } ?: break
                    val cal = Calendar.getInstance()
                    cal.time = d
                    cal.add(Calendar.DAY_OF_YEAR, -1)
                    expectedDate = sdf.format(cal.time)
                } else {
                    break
                }
            }
            return streak
        } catch (e: Exception) {
            e.printStackTrace()
            return 0
        }
    }

    private fun getCurrentTime(): String {
        val dateFormat = SimpleDateFormat("hh:mm a", Locale.getDefault())
        return dateFormat.format(Date())
    }

    private fun getCurrentDate(): String {
        val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        return dateFormat.format(Date())
    }
}

data class HistoryStats(
    val totalReminders: Int,
    val acknowledged: Int,
    val forgotten: Int,
    val dismissed: Int,
    val streak: Int = 0
) {
    val successRate: Int
        get() = if (totalReminders > 0) {
            ((acknowledged.toFloat() / totalReminders) * 100).toInt()
        } else 0
}

// Extension function to convert SerializableHistoryEntry to HistoryEntry
private fun SerializableHistoryEntry.toHistoryEntry(): HistoryEntry {
    val itemIcon = try {
        ItemIcon.valueOf(this.itemIconName)
    } catch (e: Exception) {
        ItemIcon.OTHER  // Fallback icon
    }

    val historyStatus = try {
        HistoryStatus.valueOf(this.status)
    } catch (e: Exception) {
        HistoryStatus.REMINDED  // Fallback status
    }

    return HistoryEntry(
        id = this.id,
        itemId = this.itemId,
        itemName = this.itemName,
        itemIcon = itemIcon,
        locationName = this.locationName,
        status = historyStatus,
        timestamp = this.timestamp,
        date = this.date,
        time = this.time
    )
}