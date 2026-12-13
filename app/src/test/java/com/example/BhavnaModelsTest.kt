package com.example

import com.example.ai.BhavnaAiService
import com.example.model.BhavnaLanguage
import com.example.model.DeviceActionType
import com.example.model.UserProfile
import com.example.model.VoiceOption
import com.example.ui.theme.OrbColorTheme
import com.google.firebase.ai.type.ThinkingLevel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
    fun `voice option resolves Puck and Kore safely with 1_0x speech speed`() {
        assertEquals(VoiceOption.PUCK, VoiceOption.fromId(null))
        assertEquals(VoiceOption.PUCK, VoiceOption.fromId("INVALID"))
        assertEquals(VoiceOption.PUCK, VoiceOption.fromId("PUCK"))
        assertEquals(VoiceOption.KORE, VoiceOption.fromId("KORE"))
        assertEquals(1.00f, VoiceOption.PUCK.ttsRate, 0.001f)
        assertEquals(1.00f, VoiceOption.KORE.ttsRate, 0.001f)
    }

    @Test
    fun `tts gender classifier distinguishes male and female voices without substring collision`() {
        assertEquals(
            com.example.voice.VoiceEngine.TtsVoiceGender.FEMALE,
            com.example.voice.VoiceEngine.classifyVoiceGender("hi-in-female")
        )
        assertEquals(
            com.example.voice.VoiceEngine.TtsVoiceGender.FEMALE,
            com.example.voice.VoiceEngine.classifyVoiceGender("hi-in-x-hia-local")
        )
        assertEquals(
            com.example.voice.VoiceEngine.TtsVoiceGender.FEMALE,
            com.example.voice.VoiceEngine.classifyVoiceGender("en-in-x-ena-local")
        )
        assertEquals(
            com.example.voice.VoiceEngine.TtsVoiceGender.MALE,
            com.example.voice.VoiceEngine.classifyVoiceGender("hi-in-x-hid-local")
        )
        assertEquals(
            com.example.voice.VoiceEngine.TtsVoiceGender.MALE,
            com.example.voice.VoiceEngine.classifyVoiceGender("en-in-x-end-local")
        )
        assertEquals(
            com.example.voice.VoiceEngine.TtsVoiceGender.MALE,
            com.example.voice.VoiceEngine.classifyVoiceGender("en-us-x-iom-local")
        )
        assertEquals(
            com.example.voice.VoiceEngine.TtsVoiceGender.MALE,
            com.example.voice.VoiceEngine.classifyVoiceGender("hi-in-male")
        )
    }

    @Test
    fun `user profile defaults match Emerald Pulse, Male Puck, and Auto language`() {
        val profile = UserProfile()
        assertEquals(OrbColorTheme.EMERALD_PULSE, profile.resolvedOrbTheme)
        assertEquals(VoiceOption.PUCK, profile.resolvedVoice)
        assertEquals(BhavnaLanguage.AUTO, profile.resolvedLanguage)
        assertEquals(true, profile.heyBhavnaEnabled)
        assertEquals(true, profile.bubbleOnHeyBhavnaEnabled)
    }

    @Test
    fun `all requested regional languages resolve cleanly`() {
        val expectedIds = listOf(
            "AUTO", "HINDI", "ENGLISH", "MARWADI", "GUJARATI",
            "MARATHI", "TELUGU", "BENGALI", "BIHARI", "MALVI"
        )
        assertEquals(expectedIds, BhavnaLanguage.entries.map { it.id })
        assertEquals(BhavnaLanguage.MARWADI, BhavnaLanguage.fromId("MARWADI"))
        assertEquals(BhavnaLanguage.MALVI, BhavnaLanguage.fromId("MALVI"))
        assertEquals(BhavnaLanguage.BIHARI, BhavnaLanguage.fromId("BIHARI"))
        assertEquals(BhavnaLanguage.AUTO, BhavnaLanguage.fromId("UNKNOWN_LANG"))
    }

    @Test
    fun `device action type resolves commands and falls back to NONE`() {
        assertEquals(DeviceActionType.OPEN_APP, DeviceActionType.fromId("open_app"))
        assertEquals(DeviceActionType.SCROLL_DOWN, DeviceActionType.fromId("SCROLL_DOWN"))
        assertEquals(DeviceActionType.READ_SCREEN, DeviceActionType.fromId("READ_SCREEN"))
        assertEquals(DeviceActionType.SET_ALARM, DeviceActionType.fromId("SET_ALARM"))
        assertEquals(DeviceActionType.SET_TIMER, DeviceActionType.fromId("SET_TIMER"))
        assertEquals(DeviceActionType.YOUTUBE_SEARCH, DeviceActionType.fromId("YOUTUBE_SEARCH"))
        assertEquals(DeviceActionType.WEB_SEARCH, DeviceActionType.fromId("WEB_SEARCH"))
        assertEquals(DeviceActionType.DIAL_NUMBER, DeviceActionType.fromId("DIAL_NUMBER"))
        assertEquals(DeviceActionType.TAKE_SCREENSHOT, DeviceActionType.fromId("TAKE_SCREENSHOT"))
        assertEquals(DeviceActionType.LOCK_SCREEN, DeviceActionType.fromId("LOCK_SCREEN"))
        assertEquals(DeviceActionType.NONE, DeviceActionType.fromId("NOT_REAL"))
        assertEquals(DeviceActionType.NONE, DeviceActionType.fromId(null))
    }

    @Test
    fun `pcm to wav header encodes RIFF WAVE chunk sizes accurately`() {
        val pcm = ByteArray(640) { 1 }
        val wav = com.example.voice.VoiceEngine.encodePcm16ToWav(pcm, 16000)
        assertEquals(44 + pcm.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals("WAVE", String(wav, 8, 4))
        assertEquals("fmt ", String(wav, 12, 4))
        assertEquals("data", String(wav, 36, 4))
    }

    @Test
    fun `developer identity always resolves to Kamal Developer`() {
        assertEquals(
            "I was developed by Kamal Developer.",
            BhavnaAiService.checkDeveloperIdentityOverride("Who developed you?", BhavnaLanguage.AUTO)
        )
        assertEquals(
            "I was developed by Kamal Developer.",
            BhavnaAiService.checkDeveloperIdentityOverride("Who is your developer?", BhavnaLanguage.ENGLISH)
        )
        assertEquals(
            "Mujhe Kamal Developer ne develop kiya hai.",
            BhavnaAiService.checkDeveloperIdentityOverride("Tumhe kisne banaya hai?", BhavnaLanguage.AUTO)
        )
        assertEquals(
            "Mujhe Kamal Developer ne develop kiya hai.",
            BhavnaAiService.checkDeveloperIdentityOverride("Who created you?", BhavnaLanguage.HINDI)
        )
        assertNull(
            BhavnaAiService.checkDeveloperIdentityOverride("What is the weather in Jaipur?", BhavnaLanguage.AUTO)
        )
    }

    @Test
    fun `partial json preview decodes escapes cleanly`() {
        val service = BhavnaAiService()
        val decoded = service.extractPartialReplyPreview(
            """{"reply":"Line 1\n\"Quoted\"\u0021"""
        )
        assertEquals("Line 1\n\"Quoted\"!", decoded)
    }

    @Test
    fun `speech segmentation splits multi-sentence replies and merges tiny fragments`() {
        val single = com.example.voice.VoiceEngine.splitIntoSpeechSegments("Namaste, main Kamal X Bhavna hoon.")
        assertEquals(listOf("Namaste, main Kamal X Bhavna hoon."), single)

        val multi = com.example.voice.VoiceEngine.splitIntoSpeechSegments(
            "Maine YouTube khol diya hai. Aage aur kya madad karun?"
        )
        assertEquals(2, multi.size)
        assertEquals("Maine YouTube khol diya hai.", multi[0])
        assertEquals("Aage aur kya madad karun?", multi[1])

        val mergedTiny = com.example.voice.VoiceEngine.splitIntoSpeechSegments("Ok. Main abhi dekh raha hoon.")
        assertEquals(1, mergedTiny.size)
        assertEquals("Ok. Main abhi dekh raha hoon.", mergedTiny[0])

        val hindiDanda = com.example.voice.VoiceEngine.splitIntoSpeechSegments(
            "Kamera khol diya gaya hai। Aap photo le sakte hain।"
        )
        assertEquals(2, hindiDanda.size)
    }

    @Test
    fun `chat saved state handle keys are non-blank and distinct`() {
        val keys = listOf(
            com.example.viewmodel.BhavnaViewModel.KEY_IS_CHAT_OPEN,
            com.example.viewmodel.BhavnaViewModel.KEY_ACTIVE_CHAT_ID,
            com.example.viewmodel.BhavnaViewModel.KEY_CHAT_DRAFT_TEXT,
            com.example.viewmodel.BhavnaViewModel.KEY_PENDING_IMAGE_URI,
            com.example.viewmodel.BhavnaViewModel.KEY_PENDING_CAMERA_URI,
            com.example.viewmodel.BhavnaViewModel.KEY_AUTO_FOCUS_KEYBOARD
        )
        org.junit.Assert.assertTrue(keys.all { it.isNotBlank() })
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `thinking level resolves LOW for supported models and omits config when unsupported`() {
        assertEquals(
            ThinkingLevel.LOW,
            BhavnaAiService.resolveSupportedThinkingLevel("gemini-4-hydrogen")
        )
        assertEquals(
            ThinkingLevel.LOW,
            BhavnaAiService.resolveSupportedThinkingLevel("gemini-3.5-flash-lite")
        )
        assertEquals(
            ThinkingLevel.LOW,
            BhavnaAiService.resolveSupportedThinkingLevel("gemini-3.8-flash")
        )
        assertEquals(
            ThinkingLevel.LOW,
            BhavnaAiService.resolveSupportedThinkingLevel("gemini-4-argon")
        )
        // Models where LOW is unsupported omit thinkingConfig completely (null)
        assertNull(BhavnaAiService.resolveSupportedThinkingLevel("gemini-nano-banana-2.1"))
        assertNull(BhavnaAiService.resolveSupportedThinkingLevel("custom-legacy-model"))
    }

    @Test
    fun `thinking config error classifier detects model rejection without matching app check`() {
        assertTrue(
            BhavnaAiService.isThinkingConfigError(
                IllegalArgumentException(
                    "Thinking level MINIMAL is not supported for this model. Please retry with other thinking level."
                )
            )
        )
        assertFalse(
            BhavnaAiService.isThinkingConfigError(
                IllegalStateException("Firebase App Check token is invalid for thinking level check.")
            )
        )
        assertFalse(
            BhavnaAiService.isThinkingConfigError(IllegalStateException("Network unavailable"))
        )
    }

    @Test
    fun `hello chat recovers automatically if a model rejects thinking config`() = runBlocking {
        val attempts = mutableListOf<String>()
        val reply = BhavnaAiService.executeWithCompatibilityFallback(
            primary = "gemini-4-hydrogen:LOW",
            primaryNoThinking = "gemini-4-hydrogen:NONE",
            fallback = "gemini-3.5-flash-lite:LOW",
            fallbackNoThinking = "gemini-3.5-flash-lite:NONE"
        ) { target ->
            attempts += target
            if (target == "gemini-4-hydrogen:LOW") {
                throw IllegalArgumentException(
                    "Thinking level MINIMAL is not supported for this model. Please retry with other thinking level."
                )
            }
            "Hello! Main Bhavna hoon, bataiye main aapki kya madad kar sakti hoon?"
        }

        assertEquals(listOf("gemini-4-hydrogen:LOW", "gemini-4-hydrogen:NONE"), attempts)
        assertTrue(reply.startsWith("Hello!"))
    }

    @Test
    fun `fallback model also omits thinking config if primary and fallback reject it`() = runBlocking {
        val attempts = mutableListOf<String>()
        val reply = BhavnaAiService.executeWithCompatibilityFallback(
            primary = "primary:LOW",
            primaryNoThinking = "primary:NONE",
            fallback = "fallback:LOW",
            fallbackNoThinking = "fallback:NONE"
        ) { target ->
            attempts += target
            when (target) {
                "primary:LOW", "primary:NONE", "fallback:LOW" ->
                    throw IllegalArgumentException("Unsupported thinking_level for this model.")
                else -> "Namaste! Hello from Kamal X Bhavna."
            }
        }

        assertEquals(listOf("primary:LOW", "primary:NONE", "fallback:LOW", "fallback:NONE"), attempts)
        assertEquals("Namaste! Hello from Kamal X Bhavna.", reply)
    }
}
