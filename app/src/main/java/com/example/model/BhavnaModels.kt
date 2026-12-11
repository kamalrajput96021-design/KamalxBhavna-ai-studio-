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
        ttsPitch = 0.88f,
        ttsRate = 0.98f
    ),
    KORE(
        id = "KORE",
        label = "Female (Kore)",
        shortTitle = "Voice: Female",
        ttsPitch = 1.12f,
        ttsRate = 1.02f
    );

    companion object {
        fun fromId(raw: String?): VoiceOption =
            entries.firstOrNull { it.id == raw || it.name == raw } ?: PUCK
    }
}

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
    val memoryText: String = "",
    val avatarUri: String? = null,
    val screenReadingEnabled: Boolean = false,
    val screenControlEnabled: Boolean = false,
    val heyBhavnaEnabled: Boolean = true,
    val bubbleOnHeyBhavnaEnabled: Boolean = true,
    val callAssistantEnabled: Boolean = false,
    val notificationAccessEnabled: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val resolvedVoice: VoiceOption
        get() = VoiceOption.fromId(voiceId)

    val resolvedOrbTheme: OrbColorTheme
        get() = OrbColorTheme.fromId(orbColor)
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
    val addedReminders: List<String> = emptyList()
)

data class DiagnosticCheck(
    val name: String,
    val passed: Boolean,
    val detail: String
)
