package dev.eggmasonvalue.applibrary.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsStoreTest {
    @Test
    fun parsesCurrentLegacyAndFallbackProviders() {
        assertEquals(Provider.GEMINI_DECISION_2, parseProvider("gemini-decision-2"))
        assertEquals(Provider.GEMINI_DECISION_2, parseProvider("gemini-decision-1"))
        assertEquals(Provider.CLOUDFLARE_CLEF, parseProvider("clef"))
        assertEquals(Provider.CLOUDFLARE_CLEF_FLASH, parseProvider("clef-flash"))
        assertEquals(Provider.GEMINI_DECISION_2, parseProvider(null))
        assertEquals(Provider.GEMINI_DECISION_2, parseProvider(""))
        assertEquals(Provider.GEMINI_DECISION_2, parseProvider("unknown-provider"))
    }
}
