package com.rajsv.exitsense

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rajsv.exitsense.data.assistant.ai.AiApiConfig
import com.rajsv.exitsense.data.model.SettingsDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Phase 3H instrumented check verifying that clearing AI Gateway configuration on account deletion
 * wipes custom AI credentials and URLs while preserving unrelated global app preferences.
 */
@RunWith(AndroidJUnit4::class)
class RecoveryPhase3HTest {

    @Test
    fun resetAiConfig_clearsGatewayCredentialsAndDisablesAi_whilePreservingGlobalPreferences() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val originalDark = SettingsDataStore.getDarkMode(context).first()
        val originalLanguage = SettingsDataStore.getLanguage(context).first()

        try {
            SettingsDataStore.setDarkMode(context, true)
            SettingsDataStore.setLanguage(context, "Spanish")
            SettingsDataStore.setAiConfig(
                context,
                AiApiConfig(
                    baseUrl = "https://private-gateway.example.com",
                    apiKey = "sk-secret-test-key-1234",
                    model = "custom-model",
                    timeoutSeconds = 45L,
                    enabled = true
                )
            )

            val savedConfig = SettingsDataStore.getAiConfig(context).first()
            assertEquals("sk-secret-test-key-1234", savedConfig.apiKey)
            assertTrue(savedConfig.enabled)

            SettingsDataStore.resetAiConfig(context)

            val clearedConfig = SettingsDataStore.getAiConfig(context).first()
            assertEquals("", clearedConfig.apiKey)
            assertEquals(AiApiConfig.DEFAULT_BASE_URL, clearedConfig.baseUrl)
            assertEquals(AiApiConfig.DEFAULT_MODEL, clearedConfig.model)
            assertFalse(clearedConfig.enabled)

            // Global UI preferences remain intact cleanly
            assertTrue(SettingsDataStore.getDarkMode(context).first())
            assertEquals("Spanish", SettingsDataStore.getLanguage(context).first())
        } finally {
            SettingsDataStore.resetAiConfig(context)
            SettingsDataStore.setDarkMode(context, originalDark)
            SettingsDataStore.setLanguage(context, originalLanguage)
        }
    }
}
