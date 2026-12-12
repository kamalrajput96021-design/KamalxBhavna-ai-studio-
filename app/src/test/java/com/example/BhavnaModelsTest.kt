package com.example

import com.example.model.UserProfile
import com.example.model.VoiceOption
import com.example.ui.theme.OrbColorTheme
import org.junit.Assert.assertEquals
import org.junit.Test

class BhavnaModelsTest {

    @Test
    fun `orb theme resolves valid and fallback ids safely`() {
        assertEquals(OrbColorTheme.EMERALD_PULSE, OrbColorTheme.fromId(null))
        assertEquals(OrbColorTheme.EMERALD_PULSE, OrbColorTheme.fromId("UNKNOWN"))
        assertEquals(OrbColorTheme.CYBER_NEON, OrbColorTheme.fromId("CYBER_NEON"))
        assertEquals(OrbColorTheme.ULTRA_VIOLET, OrbColorTheme.fromId("ULTRA_VIOLET"))
        assertEquals(OrbColorTheme.CRIMSON_FIRE, OrbColorTheme.fromId("CRIMSON_FIRE"))
        assertEquals(OrbColorTheme.SUNSET_GOLD, OrbColorTheme.fromId("SUNSET_GOLD"))
        assertEquals(OrbColorTheme.STEALTH_ICE, OrbColorTheme.fromId("STEALTH_ICE"))
    }

    @Test
    fun `voice option resolves Puck and Kore safely`() {
        assertEquals(VoiceOption.PUCK, VoiceOption.fromId(null))
        assertEquals(VoiceOption.PUCK, VoiceOption.fromId("INVALID"))
        assertEquals(VoiceOption.PUCK, VoiceOption.fromId("PUCK"))
        assertEquals(VoiceOption.KORE, VoiceOption.fromId("KORE"))
    }

    @Test
    fun `user profile defaults match Emerald Pulse, Male Puck, and Auto language`() {
        val profile = UserProfile()
        assertEquals(OrbColorTheme.EMERALD_PULSE, profile.resolvedOrbTheme)
        assertEquals(VoiceOption.PUCK, profile.resolvedVoice)
        assertEquals(com.example.model.BhavnaLanguage.AUTO, profile.resolvedLanguage)
        assertEquals(true, profile.heyBhavnaEnabled)
        assertEquals(true, profile.bubbleOnHeyBhavnaEnabled)
    }

    @Test
    fun `all requested regional languages resolve cleanly`() {
        val expectedIds = listOf(
            "AUTO", "HINDI", "ENGLISH", "MARWADI", "GUJARATI",
            "MARATHI", "TELUGU", "BENGALI", "BIHARI", "MALVI"
        )
        assertEquals(expectedIds, com.example.model.BhavnaLanguage.entries.map { it.id })
        assertEquals(
            com.example.model.BhavnaLanguage.MARWADI,
            com.example.model.BhavnaLanguage.fromId("MARWADI")
        )
        assertEquals(
            com.example.model.BhavnaLanguage.MALVI,
            com.example.model.BhavnaLanguage.fromId("MALVI")
        )
        assertEquals(
            com.example.model.BhavnaLanguage.BIHARI,
            com.example.model.BhavnaLanguage.fromId("BIHARI")
        )
        assertEquals(
            com.example.model.BhavnaLanguage.AUTO,
            com.example.model.BhavnaLanguage.fromId("UNKNOWN_LANG")
        )
    }
}
