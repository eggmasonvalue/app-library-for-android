package dev.eggmasonvalue.applibrary.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStoreTest {
    @Test
    fun reportsConfigurationAndHidesApiKeyInToString() {
        assertFalse(Settings().isConfigured())
        assertFalse(Settings("   ").isConfigured())
        val configured = Settings("secret-gemini-key")
        assertTrue(configured.isConfigured())
        assertFalse(configured.toString().contains("secret-gemini-key"))
    }
}
