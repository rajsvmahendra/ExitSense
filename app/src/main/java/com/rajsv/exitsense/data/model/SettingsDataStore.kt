package com.rajsv.exitsense.data.model

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.rajsv.exitsense.data.assistant.ai.AiApiConfig
import com.rajsv.exitsense.data.assistant.ai.AiConfigManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

// Extension to create DataStore
val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

object SettingsDataStore {

    // Base key names (when an account scope is active, writes and reads target "<name>__<scopeId>"
    // while leaving pre-isolation unscoped keys untouched)
    private const val DARK_MODE_NAME = "dark_mode"
    private const val NOTIFICATIONS_NAME = "notifications"
    private const val LOCATION_SERVICES_NAME = "location_services"
    private const val SMART_REMINDERS_NAME = "smart_reminders"
    private const val REMINDER_SENSITIVITY_NAME = "reminder_sensitivity"
    private const val LANGUAGE_NAME = "language"
    private const val APP_LOCK_NAME = "app_lock"

    // AI Gateway Base Key Names
    private const val AI_GATEWAY_URL_NAME = "ai_gateway_url"
    private const val AI_API_KEY_NAME = "ai_api_key"
    private const val AI_MODEL_NAME = "ai_model"
    private const val AI_TIMEOUT_SECONDS_NAME = "ai_timeout_seconds"
    private const val AI_ENABLED_NAME = "ai_enabled"

    private fun resolveKeyName(baseName: String, scopeId: String?): String {
        return AccountScope.scopedKeyName(baseName, scopeId) ?: baseName
    }

    private fun boolKey(baseName: String, scopeId: String?): Preferences.Key<Boolean> =
        booleanPreferencesKey(resolveKeyName(baseName, scopeId))

    private fun intKey(baseName: String, scopeId: String?): Preferences.Key<Int> =
        intPreferencesKey(resolveKeyName(baseName, scopeId))

    private fun longKey(baseName: String, scopeId: String?): Preferences.Key<Long> =
        longPreferencesKey(resolveKeyName(baseName, scopeId))

    private fun stringKey(baseName: String, scopeId: String?): Preferences.Key<String> =
        stringPreferencesKey(resolveKeyName(baseName, scopeId))

    // Get Dark Mode
    fun getDarkMode(context: Context): Flow<Boolean> {
        return combine(UserDataStore.getActiveScopeIdFlow(context), context.dataStore.data) { scopeId, preferences ->
            preferences[boolKey(DARK_MODE_NAME, scopeId)] ?: true // Default: true (dark mode on)
        }.distinctUntilChanged()
    }

    // Set Dark Mode
    suspend fun setDarkMode(context: Context, enabled: Boolean) {
        val scopeId = UserDataStore.getCurrentScopeId(context)
        context.dataStore.edit { preferences ->
            preferences[boolKey(DARK_MODE_NAME, scopeId)] = enabled
        }
    }

    // Get Notifications
    fun getNotifications(context: Context): Flow<Boolean> {
        return combine(UserDataStore.getActiveScopeIdFlow(context), context.dataStore.data) { scopeId, preferences ->
            preferences[boolKey(NOTIFICATIONS_NAME, scopeId)] ?: true // Default: true
        }.distinctUntilChanged()
    }

    // Set Notifications
    suspend fun setNotifications(context: Context, enabled: Boolean) {
        val scopeId = UserDataStore.getCurrentScopeId(context)
        context.dataStore.edit { preferences ->
            preferences[boolKey(NOTIFICATIONS_NAME, scopeId)] = enabled
        }
    }

    // Get Location Services
    fun getLocationServices(context: Context): Flow<Boolean> {
        return combine(UserDataStore.getActiveScopeIdFlow(context), context.dataStore.data) { scopeId, preferences ->
            preferences[boolKey(LOCATION_SERVICES_NAME, scopeId)] ?: true // Default: true
        }.distinctUntilChanged()
    }

    // Set Location Services
    suspend fun setLocationServices(context: Context, enabled: Boolean) {
        val scopeId = UserDataStore.getCurrentScopeId(context)
        context.dataStore.edit { preferences ->
            preferences[boolKey(LOCATION_SERVICES_NAME, scopeId)] = enabled
        }
    }

    // Get Smart Reminders
    fun getSmartReminders(context: Context): Flow<Boolean> {
        return combine(UserDataStore.getActiveScopeIdFlow(context), context.dataStore.data) { scopeId, preferences ->
            preferences[boolKey(SMART_REMINDERS_NAME, scopeId)] ?: true // Default: true
        }.distinctUntilChanged()
    }

    // Set Smart Reminders
    suspend fun setSmartReminders(context: Context, enabled: Boolean) {
        val scopeId = UserDataStore.getCurrentScopeId(context)
        context.dataStore.edit { preferences ->
            preferences[boolKey(SMART_REMINDERS_NAME, scopeId)] = enabled
        }
    }

    // Get Reminder Sensitivity (0 = Low, 1 = Medium, 2 = High)
    fun getReminderSensitivity(context: Context): Flow<Int> {
        return combine(UserDataStore.getActiveScopeIdFlow(context), context.dataStore.data) { scopeId, preferences ->
            preferences[intKey(REMINDER_SENSITIVITY_NAME, scopeId)] ?: 1 // Default: Medium
        }.distinctUntilChanged()
    }

    // Set Reminder Sensitivity
    suspend fun setReminderSensitivity(context: Context, level: Int) {
        val scopeId = UserDataStore.getCurrentScopeId(context)
        context.dataStore.edit { preferences ->
            preferences[intKey(REMINDER_SENSITIVITY_NAME, scopeId)] = level
        }
    }

    // Get Language
    fun getLanguage(context: Context): Flow<String> {
        return combine(UserDataStore.getActiveScopeIdFlow(context), context.dataStore.data) { scopeId, preferences ->
            preferences[stringKey(LANGUAGE_NAME, scopeId)] ?: "English" // Default: English
        }.distinctUntilChanged()
    }

    // Set Language
    suspend fun setLanguage(context: Context, language: String) {
        val scopeId = UserDataStore.getCurrentScopeId(context)
        context.dataStore.edit { preferences ->
            preferences[stringKey(LANGUAGE_NAME, scopeId)] = language
        }
    }

    // Get App Lock
    fun getAppLock(context: Context): Flow<Boolean> {
        return combine(UserDataStore.getActiveScopeIdFlow(context), context.dataStore.data) { scopeId, preferences ->
            preferences[boolKey(APP_LOCK_NAME, scopeId)] ?: false // Default: false
        }.distinctUntilChanged()
    }

    // Set App Lock
    suspend fun setAppLock(context: Context, enabled: Boolean) {
        val scopeId = UserDataStore.getCurrentScopeId(context)
        context.dataStore.edit { preferences ->
            preferences[boolKey(APP_LOCK_NAME, scopeId)] = enabled
        }
    }

    // Get AI Gateway Configuration
    fun getAiConfig(context: Context): Flow<AiApiConfig> {
        return combine(UserDataStore.getActiveScopeIdFlow(context), context.dataStore.data) { scopeId, preferences ->
            val config = AiApiConfig(
                baseUrl = preferences[stringKey(AI_GATEWAY_URL_NAME, scopeId)] ?: AiApiConfig.DEFAULT_BASE_URL,
                apiKey = preferences[stringKey(AI_API_KEY_NAME, scopeId)] ?: "",
                model = preferences[stringKey(AI_MODEL_NAME, scopeId)] ?: AiApiConfig.DEFAULT_MODEL,
                timeoutSeconds = preferences[longKey(AI_TIMEOUT_SECONDS_NAME, scopeId)] ?: AiApiConfig.DEFAULT_TIMEOUT_SECONDS,
                enabled = preferences[boolKey(AI_ENABLED_NAME, scopeId)] ?: false
            )
            // Synchronize active in-memory singleton
            AiConfigManager.updateConfig(config)
            config
        }.distinctUntilChanged()
    }

    // Set AI Gateway Configuration
    suspend fun setAiConfig(context: Context, config: AiApiConfig) {
        val scopeId = UserDataStore.getCurrentScopeId(context)
        context.dataStore.edit { preferences ->
            preferences[stringKey(AI_GATEWAY_URL_NAME, scopeId)] = config.baseUrl.trim()
            preferences[stringKey(AI_API_KEY_NAME, scopeId)] = config.apiKey.trim()
            preferences[stringKey(AI_MODEL_NAME, scopeId)] = config.model.trim()
            preferences[longKey(AI_TIMEOUT_SECONDS_NAME, scopeId)] = config.timeoutSeconds
            preferences[boolKey(AI_ENABLED_NAME, scopeId)] = config.enabled
        }
        AiConfigManager.updateConfig(config)
    }

    // Set AI Enabled state
    suspend fun setAiEnabled(context: Context, enabled: Boolean) {
        val scopeId = UserDataStore.getCurrentScopeId(context)
        context.dataStore.edit { preferences ->
            preferences[boolKey(AI_ENABLED_NAME, scopeId)] = enabled
        }
        AiConfigManager.setEnabled(enabled)
    }

    // Reset AI Configuration to defaults
    suspend fun resetAiConfig(context: Context) {
        val defaultConfig = AiApiConfig()
        setAiConfig(context, defaultConfig)
    }
}