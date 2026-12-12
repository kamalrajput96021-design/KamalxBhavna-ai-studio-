package com.example.model

import androidx.annotation.Keep
import com.example.ui.theme.OrbColorTheme
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class VoiceOption(
    val id: String,
    val label: String,
    val shortTitle: String,
    val ttsPitch: Float,
    val ttsRate: Float
) {
    PUCK(
        id = "PUCK",
        label = "Male (Puck)",
        shortTitle = "Voice: Male",
        ttsPitch = 0.90f,
        ttsRate = 1.00f
    ),
    KORE(
        id = "KORE",
        label = "Female (Kore)",
        shortTitle = "Voice: Female",
        ttsPitch = 1.08f,
        ttsRate = 1.02f
    );

    companion object {
        fun fromId(raw: String?): VoiceOption =
            entries.firstOrNull { it.id == raw || it.name == raw } ?: PUCK
    }
}

enum class BhavnaLanguage(
    val id: String,
    val displayName: String,
    val nativeLabel: String,
    val speechLocaleTag: String,
    val ttsLocaleTag: String,
    val aiPromptInstruction: String
) {
    AUTO(
        id = "AUTO",
        displayName = "Auto (Multi-language)",
        nativeLabel = "Auto",
        speechLocaleTag = "hi-IN",
        ttsLocaleTag = "hi-IN",
        aiPromptInstruction = "Respond naturally in the exact language or mix the user uses (Hindi, English, Hinglish, Marwadi, Gujarati, Marathi, Telugu, Bengali, Bihari/Bhojpuri, or Malvi)."
    ),
    HINDI(
        id = "HINDI",
        displayName = "Hindi",
        nativeLabel = "हिन्दी",
        speechLocaleTag = "hi-IN",
        ttsLocaleTag = "hi-IN",
        aiPromptInstruction = "Respond in warm, natural, everyday conversational Hindi (हिन्दी)."
    ),
    ENGLISH(
        id = "ENGLISH",
        displayName = "English",
        nativeLabel = "English",
        speechLocaleTag = "en-IN",
        ttsLocaleTag = "en-IN",
        aiPromptInstruction = "Respond in natural, clear, friendly conversational English."
    ),
    MARWADI(
        id = "MARWADI",
        displayName = "Marwadi",
        nativeLabel = "मारवाड़ी",
        speechLocaleTag = "hi-IN",
        ttsLocaleTag = "hi-IN",
        aiPromptInstruction = "Understand and respond naturally in Marwadi (मारवाड़ी / Rajasthani) dialect with a warm tone."
    ),
    GUJARATI(
        id = "GUJARATI",
        displayName = "Gujarati",
        nativeLabel = "ગુજરાતી",
        speechLocaleTag = "gu-IN",
        ttsLocaleTag = "gu-IN",
        aiPromptInstruction = "Respond in natural, warm conversational Gujarati (ગુજરાતી)."
    ),
    MARATHI(
        id = "MARATHI",
        displayName = "Marathi",
        nativeLabel = "मराठी",
        speechLocaleTag = "mr-IN",
        ttsLocaleTag = "mr-IN",
        aiPromptInstruction = "Respond in natural, warm conversational Marathi (मराठी)."
    ),
    TELUGU(
        id = "TELUGU",
        displayName = "Telugu",
        nativeLabel = "తెలుగు",
        speechLocaleTag = "te-IN",
        ttsLocaleTag = "te-IN",
        aiPromptInstruction = "Respond in natural, warm conversational Telugu (తెలుగు)."
    ),
    BENGALI(
        id = "BENGALI",
        displayName = "Bengali",
        nativeLabel = "বাংলা",
        speechLocaleTag = "bn-IN",
        ttsLocaleTag = "bn-IN",
        aiPromptInstruction = "Respond in natural, warm conversational Bengali (বাংলা)."
    ),
    BIHARI(
        id = "BIHARI",
        displayName = "Bihari",
        nativeLabel = "बिहारी / भोजपुरी",
        speechLocaleTag = "hi-IN",
        ttsLocaleTag = "hi-IN",
        aiPromptInstruction = "Understand and respond naturally in Bihari (Bhojpuri / Magahi / Maithili) dialect with a warm, respectful tone."
    ),
    MALVI(
        id = "MALVI",
        displayName = "Malvi",
        nativeLabel = "मालवी",
        speechLocaleTag = "hi-IN",
        ttsLocaleTag = "hi-IN",
        aiPromptInstruction = "Understand and respond naturally in Malvi (मालवी) dialect with a warm, friendly tone."
    );

    companion object {
        fun fromId(raw: String?): BhavnaLanguage =
            entries.firstOrNull { it.id == raw || it.name == raw } ?: AUTO
    }
}

enum class DeviceActionType(val id: String) {
    NONE("NONE"),
    OPEN_APP("OPEN_APP"),
    NAVIGATE_BACK("NAVIGATE_BACK"),
    NAVIGATE_HOME("NAVIGATE_HOME"),
    OPEN_RECENTS("OPEN_RECENTS"),
    OPEN_NOTIFICATIONS("OPEN_NOTIFICATIONS"),
    OPEN_QUICK_SETTINGS("OPEN_QUICK_SETTINGS"),
    SCROLL_DOWN("SCROLL_DOWN"),
    SCROLL_UP("SCROLL_UP"),
    TAP_TEXT("TAP_TEXT"),
    TYPE_TEXT("TYPE_TEXT"),
    READ_SCREEN("READ_SCREEN"),
    TAKE_SCREENSHOT("TAKE_SCREENSHOT"),
    LOCK_SCREEN("LOCK_SCREEN"),
    TOGGLE_FLASHLIGHT("TOGGLE_FLASHLIGHT"),
    FLASHLIGHT_ON("FLASHLIGHT_ON"),
    FLASHLIGHT_OFF("FLASHLIGHT_OFF"),
    VOLUME_UP("VOLUME_UP"),
    VOLUME_DOWN("VOLUME_DOWN"),
    VOLUME_MUTE("VOLUME_MUTE"),
    VOLUME_MAX("VOLUME_MAX"),
    OPEN_WIFI_SETTINGS("OPEN_WIFI_SETTINGS"),
    OPEN_BLUETOOTH_SETTINGS("OPEN_BLUETOOTH_SETTINGS"),
    OPEN_DISPLAY_SETTINGS("OPEN_DISPLAY_SETTINGS"),
    OPEN_SOUND_SETTINGS("OPEN_SOUND_SETTINGS"),
    OPEN_SETTINGS("OPEN_SETTINGS"),
    READ_NOTIFICATIONS("READ_NOTIFICATIONS"),
    WEB_SEARCH("WEB_SEARCH"),
    YOUTUBE_SEARCH("YOUTUBE_SEARCH"),
    DIAL_NUMBER("DIAL_NUMBER"),
    SET_ALARM("SET_ALARM"),
    SET_TIMER("SET_TIMER"),
    MEDIA_PLAY_PAUSE("MEDIA_PLAY_PAUSE"),
    MEDIA_NEXT("MEDIA_NEXT"),
    MEDIA_PREVIOUS("MEDIA_PREVIOUS");

    companion object {
        fun fromId(raw: String?): DeviceActionType =
            entries.firstOrNull { it.id.equals(raw?.trim(), ignoreCase = true) } ?: NONE
    }
}

data class DeviceActionCommand(
    val type: DeviceActionType = DeviceActionType.NONE,
    val target: String = ""
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val firstName: String = "",
    val lastName: String = "",
    val email: String = "",
    val voiceId: String = VoiceOption.PUCK.id,
    val orbColor: String = OrbColorTheme.EMERALD_PULSE.id,
    val languageId: String = BhavnaLanguage.AUTO.id,
    val memoryText: String = "",
    val avatarUri: String? = null,
    val screenReadingEnabled: Boolean = false,
    val screenControlEnabled: Boolean = false,
    val heyBhavnaEnabled: Boolean = true,
    val bubbleOnHeyBhavnaEnabled: Boolean = true,
    val callAssistantEnabled: Boolean = false,
    val notificationAccessEnabled: Boolean = false,
    val continuousListeningEnabled: Boolean = false,
    val floatingPanelEnabled: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val resolvedVoice: VoiceOption
        get() = VoiceOption.fromId(voiceId)

    val resolvedOrbTheme: OrbColorTheme
        get() = OrbColorTheme.fromId(orbColor)

    val resolvedLanguage: BhavnaLanguage
        get() = BhavnaLanguage.fromId(languageId)
}

@Keep
@IgnoreExtraProperties
data class SavedMemory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val content: String = "",
    val source: String = "assistant",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ReminderItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val triggerTimeLabel: String = "",
    val completed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class RoutineItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val steps: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "New Chat",
    val lastMessagePreview: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val chatId: String = "",
    val role: String = "user",
    val text: String = "",
    val imageUri: String? = null,
    val hasImage: Boolean = false,
    val deviceActionNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

sealed interface AssistantState {
    data object Idle : AssistantState
    data object Listening : AssistantState
    data object Thinking : AssistantState
    data class Streaming(val partialText: String) : AssistantState
    data class Speaking(val text: String) : AssistantState
    data class Error(val message: String) : AssistantState
}

data class ConversationTurn(
    val userPrompt: String,
    val assistantReply: String,
    val savedMemories: List<String> = emptyList(),
    val addedReminders: List<String> = emptyList(),
    val deviceActionNote: String = ""
)

data class DiagnosticCheck(
    val name: String,
    val passed: Boolean,
    val detail: String
)
