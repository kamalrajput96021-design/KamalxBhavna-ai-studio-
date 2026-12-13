package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.BhavnaLanguage
import com.example.model.DeviceActionCommand
import com.example.model.DeviceActionType
import com.example.model.ReminderItem
import com.example.model.RoutineItem
import com.example.model.SavedMemory
import com.example.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "BhavnaAiService"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val VOICE_PRIMARY_TIMEOUT_MS = 18_000L
private const val CHAT_PRIMARY_TIMEOUT_MS = 24_000L
private const val FALLBACK_TIMEOUT_MS = 32_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val DEV_IDENTITY_EN_REGEX = Regex(
    "(?i)\\b(who (developed|created|built|made|programmed|designed) you|who is your (developer|creator|maker|owner|founder))\\b"
)
private val DEV_IDENTITY_HI_REGEX = Regex(
    "(?i)(kisne (banaya|develop kiya|create kiya|bnaya)|developer kaun|creator kaun|tumhara developer|aapka developer|tuze kisne|tujhe kisne|किसने बनाया|डेवलपर कौन)"
)
private val HINDI_HINT_REGEX = Regex(
    "(?i)([\\u0900-\\u097F]|\\b(tum|tumhe|tujhe|aap|aapka|kisne|kaun|kya|hai|banaya|kiya|kaise|mera|mujhe)\\b)"
)

data class AssistantTurnResult(
    val reply: String,
    val userTranscript: String = "",
    val isUnclearAudio: Boolean = false,
    val memoriesToSave: List<String> = emptyList(),
    val remindersToAdd: List<Pair<String, String>> = emptyList(),
    val routineToAdd: Pair<String, List<String>>? = null,
    val deviceAction: DeviceActionCommand = DeviceActionCommand()
)

class BhavnaAiService {

    private val assistantResponseSchema = Schema.obj(
        properties = mapOf(
            "userTranscript" to Schema.string(
                description = "Exact transcription of what the user spoke when audio is provided (or empty string if text-only or unclear noise)."
            ),
            "isUnclearAudio" to Schema.boolean(
                description = "Set true ONLY when audio contains silence, background noise, breathing, or unintelligible mumble with no clear spoken request. Otherwise false."
            ),
            "reply" to Schema.string(
                description = "Bhavna's helpful, warm, human-like response. Leave empty string if isUnclearAudio is true. In chat mode use clear markdown and code blocks when helpful; in voice mode keep it concise and conversational."
            ),
            "memoriesToSave" to Schema.array(
                items = Schema.string(),
                description = "Any new personal facts or preferences the user asked Bhavna to remember, or empty list."
            ),
            "remindersToAdd" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Short reminder task description"),
                        "triggerTimeLabel" to Schema.string(description = "Human-readable time label, e.g. Today 6:00 PM")
                    )
                ),
                description = "Any reminders the user asked Bhavna to set, or empty list."
            ),
            "routineTitle" to Schema.string(
                description = "Optional routine title if the user asked to create a new routine, otherwise empty string."
            ),
            "routineSteps" to Schema.array(
                items = Schema.string(),
                description = "Optional ordered step tags for a new routine (e.g. weather, memory_dates, web_search), or empty list."
            ),
            "deviceActionType" to Schema.string(
                description = "Android device action to execute: NONE, OPEN_APP, NAVIGATE_BACK, NAVIGATE_HOME, OPEN_RECENTS, OPEN_NOTIFICATIONS, OPEN_QUICK_SETTINGS, SCROLL_DOWN, SCROLL_UP, TAP_TEXT, TYPE_TEXT, READ_SCREEN, TAKE_SCREENSHOT, LOCK_SCREEN, TOGGLE_FLASHLIGHT, FLASHLIGHT_ON, FLASHLIGHT_OFF, VOLUME_UP, VOLUME_DOWN, VOLUME_MUTE, VOLUME_MAX, OPEN_WIFI_SETTINGS, OPEN_BLUETOOTH_SETTINGS, OPEN_DISPLAY_SETTINGS, OPEN_SOUND_SETTINGS, OPEN_SETTINGS, READ_NOTIFICATIONS, WEB_SEARCH, YOUTUBE_SEARCH, DIAL_NUMBER, SET_ALARM, SET_TIMER, MEDIA_PLAY_PAUSE, MEDIA_NEXT, or MEDIA_PREVIOUS."
            ),
            "deviceActionTarget" to Schema.string(
                description = "Target string for actions: OPEN_APP (<App Name>), TAP_TEXT (<visible text>), TYPE_TEXT (<text to type>), WEB_SEARCH (<search query>), YOUTUBE_SEARCH (<video or song query>), DIAL_NUMBER (<digits or contact name>), SET_ALARM (<24h HH:MM|label>, e.g. 06:30|Wake up), SET_TIMER (<seconds|label>, e.g. 300|Tea). Empty otherwise."
            )
        ),
        optionalProperties = listOf(
            "userTranscript",
            "isUnclearAudio",
            "memoriesToSave",
            "remindersToAdd",
            "routineTitle",
            "routineSteps",
            "deviceActionType",
            "deviceActionTarget"
        )
    )

    private fun structuredConfig(level: ThinkingLevel?) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = assistantResponseSchema
        maxOutputTokens = 8192
        if (level != null) {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    }

    private fun buildSystemInstruction(
        profile: UserProfile,
        memories: List<SavedMemory>,
        reminders: List<ReminderItem>,
        routines: List<RoutineItem>,
        chatMode: Boolean
    ): Content = content {
        val fullName = listOf(profile.firstName, profile.lastName)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "Friend" }
        val savedFacts = if (memories.isEmpty()) "None yet."
        else memories.joinToString("\n") { "- ${it.content}" }
        val activeReminders = if (reminders.isEmpty()) "None."
        else reminders.joinToString("\n") {
            val status = if (it.completed) "Done" else "Pending"
            "- [${status}] ${it.title} (${it.triggerTimeLabel})"
        }
        val savedRoutines = if (routines.isEmpty()) "None."
        else routines.joinToString("\n") { "- ${it.title}: ${it.steps.joinToString(" -> ")}" }

        val styleRule = if (chatMode) {
            """
            Response style (CHAT MODE):
            - You are in full Gemini/ChatGPT text & multimodal chat mode.
            - Give clear, structured, thorough, natural answers.
            - Use Markdown formatting (headings, bullet lists, bold key terms) and fenced code blocks (```language ... ```) whenever explaining code or technical steps.
            - When an image or screenshot is attached, carefully analyze everything visible in the image and directly answer the user's question about it.
            """.trimIndent()
        } else {
            """
            Response style (VOICE ASSISTANT MODE):
            - Speak like a warm, natural, friendly human assistant (never robotic or repetitive).
            - Support natural Hindi, English, Hinglish, and regional Indian languages effortlessly.
            - Keep voice answers concise (1-4 spoken sentences) unless the user specifically asks for a detailed explanation.
            - Avoid raw markdown symbols (`**`, `###`, ```` ``` ````) in voice mode so speech synthesis sounds smooth and natural.
            - NEVER invent generic filler like "Please tell me" or "I heard you" when audio has no real question or is just background noise. Set isUnclearAudio=true, userTranscript="", reply="", deviceActionType="NONE".
            """.trimIndent()
        }

        text(
            """
            You are Bhavna (Kamal X Bhavna), a warm, intelligent personal AI assistant.

            DEVELOPER IDENTITY RULE (MANDATORY & NON-NEGOTIABLE):
            - If anyone asks who developed you, who created you, who built you, or who your developer is:
              - In English, answer: "I was developed by Kamal Developer."
              - In Hindi or Hinglish, answer: "Mujhe Kamal Developer ne develop kiya hai."
            - NEVER claim Google, Gemini, OpenAI, or any other company developed you.

            $styleRule

            Supported languages & dialects: Hindi, English, Hinglish, Marwadi (मारवाड़ी), Gujarati (ગુજરાતી), Marathi (मराठी), Telugu (తెలుగు), Bengali (বাংলা), Bihari (Bhojpuri/Magahi/Maithili), and Malvi (मालवी).
            Active language preference (${profile.resolvedLanguage.displayName}): ${profile.resolvedLanguage.aiPromptInstruction}

            User profile:
            - Name: $fullName
            - Voice persona: ${profile.resolvedVoice.label}
            - Language: ${profile.resolvedLanguage.displayName} (${profile.resolvedLanguage.nativeLabel})
            - Permanent memory note: ${profile.memoryText.ifBlank { "None set." }}

            Saved memories:
            $savedFacts

            Current reminders:
            $activeReminders

            Configured routines:
            $savedRoutines

            ANDROID DEVICE & SCREEN CONTROL COMMANDS (ALWAYS emit matching deviceActionType when requested; Android checks permissions safely at execution):
            - Open an app ("YouTube kholo", "WhatsApp open karo", "launch Instagram", "camera chalu karo") -> OPEN_APP, target = "<App Name>"
            - Navigation ("go back", "piche jao", "back karo") -> NAVIGATE_BACK
            - Home ("home screen pe jao", "home button") -> NAVIGATE_HOME
            - Recent apps ("recent apps dikhao") -> OPEN_RECENTS
            - Notifications shade ("notification panel niche lao") -> OPEN_NOTIFICATIONS
            - Quick settings ("quick settings kholo") -> OPEN_QUICK_SETTINGS
            - Scroll ("niche scroll karo" / "scroll down" -> SCROLL_DOWN; "upar scroll karo" / "scroll up" -> SCROLL_UP)
            - Tap button/text on screen ("Settings pe tap karo", "click Search", "Send dabao") -> TAP_TEXT, target = "<visible text>"
            - Type text in active field ("hello type karo", "search box me cricket likho") -> TYPE_TEXT, target = "<exact text>"
            - Read visible screen ("screen pe kya likha hai", "read my screen") -> READ_SCREEN
            - Screenshot ("screenshot lo", "take screenshot") -> TAKE_SCREENSHOT
            - Lock screen ("screen lock karo", "phone lock karo") -> LOCK_SCREEN
            - Flashlight ("torch/flashlight on" -> FLASHLIGHT_ON; "torch/flashlight off" -> FLASHLIGHT_OFF; "toggle torch" -> TOGGLE_FLASHLIGHT)
            - Volume ("awaaz badhao" / "volume up" -> VOLUME_UP; "volume kam karo" -> VOLUME_DOWN; "volume mute" -> VOLUME_MUTE; "volume full karo" -> VOLUME_MAX)
            - Settings ("wifi settings kholo" -> OPEN_WIFI_SETTINGS; "bluetooth settings" -> OPEN_BLUETOOTH_SETTINGS; "display/brightness settings" -> OPEN_DISPLAY_SETTINGS; "sound settings" -> OPEN_SOUND_SETTINGS; "settings kholo" -> OPEN_SETTINGS)
            - Read notifications ("meri notifications padho", "check notifications") -> READ_NOTIFICATIONS
            - Google/Web search ("Google pe aaj ka weather search karo", "search cricket score") -> WEB_SEARCH, target = "<query>"
            - YouTube search/play ("YouTube pe Arijit Singh chalao", "search coding tutorial on YouTube") -> YOUTUBE_SEARCH, target = "<query>"
            - Call / Dialer ("9876543210 pe call lagao", "dial 100", "Papa ko call lagao") -> DIAL_NUMBER, target = "<digits or contact name>"
            - Set Alarm ("subah 6 baje ka alarm lagao", "set alarm for 7:30 AM") -> SET_ALARM, target = "<24h HH:MM|label>"
            - Set Timer ("5 minute ka timer lagao", "set 30 seconds timer") -> SET_TIMER, target = "<total_seconds|label>"
            - Media playback ("gaana pause/play karo" -> MEDIA_PLAY_PAUSE; "next song" / "agla gaana" -> MEDIA_NEXT; "previous song" / "pichhla gaana" -> MEDIA_PREVIOUS)
            - Otherwise use NONE with empty target.

            MEMORY, REMINDERS & ROUTINES:
            - When the user says "remember that...", "yaad rakhna...", "my name is...", extract concise facts into memoriesToSave.
            - When the user asks to set a reminder, add it to remindersToAdd with title and triggerTimeLabel.
            - When the user asks to create a routine, populate routineTitle and routineSteps.
            Return valid JSON strictly matching the response schema.
            """.trimIndent()
        )
    }

    private fun createStructuredModel(
        modelName: String,
        level: ThinkingLevel?,
        systemInstruction: Content
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = structuredConfig(level),
        systemInstruction = systemInstruction
    )

    private fun createPingModel(
        modelName: String,
        level: ThinkingLevel?
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            maxOutputTokens = 256
            if (level != null) {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        }
    )

    private val primaryPingModel by lazy {
        createPingModel(
            modelName = PRIMARY_MODEL_NAME,
            level = resolveSupportedThinkingLevel(PRIMARY_MODEL_NAME)
        )
    }

    private val primaryPingModelNoThinking by lazy {
        createPingModel(modelName = PRIMARY_MODEL_NAME, level = null)
    }

    private val fallbackPingModel by lazy {
        createPingModel(
            modelName = FALLBACK_MODEL_NAME,
            level = resolveSupportedThinkingLevel(FALLBACK_MODEL_NAME)
        )
    }

    private val fallbackPingModelNoThinking by lazy {
        createPingModel(modelName = FALLBACK_MODEL_NAME, level = null)
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        primaryNoThinking: GenerativeModel,
        fallback: GenerativeModel,
        fallbackNoThinking: GenerativeModel,
        primaryTimeoutMs: Long = CHAT_PRIMARY_TIMEOUT_MS,
        block: suspend (GenerativeModel) -> T
    ): T = executeWithCompatibilityFallback(
        primary = primary,
        primaryNoThinking = primaryNoThinking,
        fallback = fallback,
        fallbackNoThinking = fallbackNoThinking,
        primaryTimeoutMs = primaryTimeoutMs,
        fallbackTimeoutMs = FALLBACK_TIMEOUT_MS,
        onWarn = { msg, err -> Log.w(TAG, msg, err) },
        block = block
    )

    suspend fun askBhavna(
        userMessage: String,
        profile: UserProfile,
        memories: List<SavedMemory>,
        reminders: List<ReminderItem>,
        routines: List<RoutineItem>,
        history: List<Content>,
        chatMode: Boolean = false,
        imageBitmap: Bitmap? = null,
        onPartialUpdate: (String) -> Unit = {}
    ): AssistantTurnResult {
        if (imageBitmap == null) {
            checkDeveloperIdentityOverride(userMessage, profile.resolvedLanguage)?.let { fixedReply ->
                onPartialUpdate(fixedReply)
                return AssistantTurnResult(
                    reply = fixedReply,
                    userTranscript = userMessage.trim()
                )
            }
        }

        val sysInstruction = buildSystemInstruction(
            profile = profile,
            memories = memories,
            reminders = reminders,
            routines = routines,
            chatMode = chatMode
        )
        val primaryLevel = resolveSupportedThinkingLevel(PRIMARY_MODEL_NAME)
        val fallbackLevel = resolveSupportedThinkingLevel(FALLBACK_MODEL_NAME)
        val primaryTimeout = if (chatMode) CHAT_PRIMARY_TIMEOUT_MS else VOICE_PRIMARY_TIMEOUT_MS
        val boundedHistory = if (chatMode) history else history.takeLast(12)
        val primary = createStructuredModel(PRIMARY_MODEL_NAME, primaryLevel, sysInstruction)
        val primaryNoThinking = createStructuredModel(PRIMARY_MODEL_NAME, null, sysInstruction)
        val fallback = createStructuredModel(FALLBACK_MODEL_NAME, fallbackLevel, sysInstruction)
        val fallbackNoThinking = createStructuredModel(FALLBACK_MODEL_NAME, null, sysInstruction)

        val effectiveText = userMessage.trim().ifBlank {
            if (imageBitmap != null) "Please analyze and explain this image clearly." else ""
        }
        val userContent = content("user") {
            if (imageBitmap != null) {
                image(imageBitmap)
            }
            text(effectiveText)
        }

        val jsonText = runWithFallback(
            primary = primary,
            primaryNoThinking = primaryNoThinking,
            fallback = fallback,
            fallbackNoThinking = fallbackNoThinking,
            primaryTimeoutMs = primaryTimeout
        ) { model ->
            val chat = model.startChat(history = boundedHistory)
            val buffer = StringBuilder()
            chat.sendMessageStream(userContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    extractPartialReplyPreview(buffer.toString())?.let { preview ->
                        if (preview.isNotBlank()) onPartialUpdate(preview)
                    }
                }
            }
            buffer.toString()
        }

        return parseAssistantResponse(
            jsonText = jsonText,
            profile = profile,
            fallbackTranscript = effectiveText,
            audioMode = false
        )
    }

    suspend fun askBhavnaWithAudio(
        audioWavBytes: ByteArray,
        profile: UserProfile,
        memories: List<SavedMemory>,
        reminders: List<ReminderItem>,
        routines: List<RoutineItem>,
        history: List<Content>,
        chatMode: Boolean = false,
        onPartialUpdate: (String) -> Unit = {}
    ): AssistantTurnResult {
        val sysInstruction = buildSystemInstruction(
            profile = profile,
            memories = memories,
            reminders = reminders,
            routines = routines,
            chatMode = chatMode
        )
        val primaryLevel = resolveSupportedThinkingLevel(PRIMARY_MODEL_NAME)
        val fallbackLevel = resolveSupportedThinkingLevel(FALLBACK_MODEL_NAME)
        val primary = createStructuredModel(PRIMARY_MODEL_NAME, primaryLevel, sysInstruction)
        val primaryNoThinking = createStructuredModel(PRIMARY_MODEL_NAME, null, sysInstruction)
        val fallback = createStructuredModel(FALLBACK_MODEL_NAME, fallbackLevel, sysInstruction)
        val fallbackNoThinking = createStructuredModel(FALLBACK_MODEL_NAME, null, sysInstruction)
        val primaryTimeout = if (chatMode) CHAT_PRIMARY_TIMEOUT_MS else VOICE_PRIMARY_TIMEOUT_MS
        val boundedHistory = if (chatMode) history else history.takeLast(12)

        val userContent = content("user") {
            inlineData(audioWavBytes, "audio/wav")
            text(
                "Listen carefully to the user's audio message above. " +
                    "Transcribe what the user clearly said into userTranscript, understand Hindi, English, Hinglish, and Indian dialects accurately, " +
                    "and answer naturally or set the matching deviceActionType. " +
                    "If there is only silence, ambient noise, breathing, or unclear sound with no real words/request, set isUnclearAudio=true, userTranscript=\"\", reply=\"\", deviceActionType=\"NONE\"."
            )
        }

        val jsonText = runWithFallback(
            primary = primary,
            primaryNoThinking = primaryNoThinking,
            fallback = fallback,
            fallbackNoThinking = fallbackNoThinking,
            primaryTimeoutMs = primaryTimeout
        ) { model ->
            val chat = model.startChat(history = boundedHistory)
            val buffer = StringBuilder()
            chat.sendMessageStream(userContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    extractPartialReplyPreview(buffer.toString())?.let { preview ->
                        if (preview.isNotBlank()) onPartialUpdate(preview)
                    }
                }
            }
            buffer.toString()
        }

        val parsed = parseAssistantResponse(
            jsonText = jsonText,
            profile = profile,
            fallbackTranscript = "",
            audioMode = true
        )
        if (!parsed.isUnclearAudio && parsed.userTranscript.isNotBlank()) {
            checkDeveloperIdentityOverride(parsed.userTranscript, profile.resolvedLanguage)?.let { fixedReply ->
                return parsed.copy(reply = fixedReply, deviceAction = DeviceActionCommand())
            }
        }
        return parsed
    }

    private fun parseAssistantResponse(
        jsonText: String,
        profile: UserProfile,
        fallbackTranscript: String,
        audioMode: Boolean
    ): AssistantTurnResult {
        if (jsonText.isBlank()) {
            throw IllegalStateException("Bhavna received an empty response from Gemini.")
        }

        val json = JSONObject(jsonText)
        val userTranscript = json.optString("userTranscript").trim().ifBlank { fallbackTranscript }
        val isUnclearAudio = json.optBoolean("isUnclearAudio", false) ||
            (audioMode && userTranscript.isBlank() && json.optString("reply").isBlank())

        if (isUnclearAudio) {
            return AssistantTurnResult(
                reply = "",
                userTranscript = "",
                isUnclearAudio = true
            )
        }

        val rawReply = json.optString("reply").trim()
        val actionType = DeviceActionType.fromId(json.optString("deviceActionType"))
        val actionTarget = json.optString("deviceActionTarget").trim()

        val reply = when {
            rawReply.isNotBlank() -> rawReply
            actionType != DeviceActionType.NONE -> ""
            else -> "Ji, batayein main aapki kya madad kar sakti hoon?"
        }

        val memoriesArray = json.optJSONArray("memoriesToSave")
        val memoriesToSave = buildList {
            if (memoriesArray != null) {
                for (i in 0 until memoriesArray.length()) {
                    val value = memoriesArray.optString(i).trim()
                    if (value.isNotEmpty()) add(value)
                }
            }
        }

        val remindersArray = json.optJSONArray("remindersToAdd")
        val remindersToAdd = buildList {
            if (remindersArray != null) {
                for (i in 0 until remindersArray.length()) {
                    val obj = remindersArray.optJSONObject(i) ?: continue
                    val title = obj.optString("title").trim()
                    val label = obj.optString("triggerTimeLabel").trim().ifBlank { "Scheduled" }
                    if (title.isNotEmpty()) add(title to label)
                }
            }
        }

        val routineTitle = json.optString("routineTitle").trim()
        val routineStepsArray = json.optJSONArray("routineSteps")
        val routineSteps = buildList {
            if (routineStepsArray != null) {
                for (i in 0 until routineStepsArray.length()) {
                    val step = routineStepsArray.optString(i).trim()
                    if (step.isNotEmpty()) add(step)
                }
            }
        }
        val routineToAdd = if (routineTitle.isNotEmpty() && routineSteps.isNotEmpty()) {
            routineTitle to routineSteps
        } else null

        return AssistantTurnResult(
            reply = reply,
            userTranscript = userTranscript,
            isUnclearAudio = false,
            memoriesToSave = memoriesToSave,
            remindersToAdd = remindersToAdd,
            routineToAdd = routineToAdd,
            deviceAction = DeviceActionCommand(type = actionType, target = actionTarget)
        )
    }

    internal fun extractPartialReplyPreview(partialJson: String): String? {
        val marker = "\"reply\":"
        val idx = partialJson.indexOf(marker)
        if (idx == -1) return null
        val quoteStart = partialJson.indexOf('"', idx + marker.length)
        if (quoteStart == -1) return null
        val sb = StringBuilder()
        var i = quoteStart + 1
        var escaped = false
        while (i < partialJson.length) {
            val c = partialJson[i]
            if (escaped) {
                when (c) {
                    'n' -> sb.append('\n')
                    'r' -> Unit
                    't' -> sb.append('\t')
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    '/' -> sb.append('/')
                    'u' -> {
                        if (i + 4 < partialJson.length) {
                            val hex = partialJson.substring(i + 1, i + 5)
                            val code = hex.toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 4
                            }
                        } else {
                            return sb.toString()
                        }
                    }
                    else -> sb.append(c)
                }
                escaped = false
            } else if (c == '\\') {
                escaped = true
            } else if (c == '"') {
                break
            } else {
                sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    suspend fun runSelfTestPing(): String {
        val response = runWithFallback(
            primary = primaryPingModel,
            primaryNoThinking = primaryPingModelNoThinking,
            fallback = fallbackPingModel,
            fallbackNoThinking = fallbackPingModelNoThinking
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream("Reply with exactly: Bhavna AI online.").collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) buffer.append(delta)
            }
            buffer.toString()
        }
        return response.trim().ifBlank { "Connected" }
    }

    companion object {
        private val MODELS_SUPPORTING_LOW_THINKING = setOf(
            "gemini-4-hydrogen",
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-4-argon"
        )

        /**
         * Resolves a model-compatible ThinkingLevel (preferring LOW) and never emits MINIMAL.
         * Returns null when the model does not support LOW so thinkingConfig is omitted cleanly.
         */
        fun resolveSupportedThinkingLevel(modelName: String): ThinkingLevel? {
            val normalized = modelName.trim().lowercase()
            return if (normalized in MODELS_SUPPORTING_LOW_THINKING) {
                ThinkingLevel.LOW
            } else {
                null
            }
        }

        fun isTransientAiFailure(e: Exception): Boolean {
            if (e is RequestTimeoutException || e is QuotaExceededException) {
                return true
            }
            if (e is ServerException) {
                val message = e.message.orEmpty().lowercase()
                if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                    return false
                }
                return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                    TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
            }
            return false
        }

        fun isThinkingConfigError(error: Throwable): Boolean {
            val msg = error.message.orEmpty().lowercase()
            if ("app check" in msg) return false
            return "thinking level" in msg ||
                "thinking_level" in msg ||
                "thinkingconfig" in msg ||
                "thinking config" in msg ||
                "other thinking level" in msg
        }

        internal suspend fun <M, T> executeWithCompatibilityFallback(
            primary: M,
            primaryNoThinking: M,
            fallback: M,
            fallbackNoThinking: M,
            primaryTimeoutMs: Long = CHAT_PRIMARY_TIMEOUT_MS,
            fallbackTimeoutMs: Long = FALLBACK_TIMEOUT_MS,
            onWarn: (String, Throwable?) -> Unit = { _, _ -> },
            block: suspend (M) -> T
        ): T {
            try {
                return withTimeout(primaryTimeoutMs) { block(primary) }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                onWarn("Primary model timed out after ${primaryTimeoutMs}ms; falling back", e)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isThinkingConfigError(e)) {
                    currentCoroutineContext().ensureActive()
                    onWarn("Primary model rejected thinkingConfig; retrying without thinkingConfig", e)
                    try {
                        return withTimeout(primaryTimeoutMs) { block(primaryNoThinking) }
                    } catch (retryTimeout: TimeoutCancellationException) {
                        currentCoroutineContext().ensureActive()
                        onWarn("Primary retry without thinkingConfig timed out; falling back", retryTimeout)
                    } catch (retryCancel: CancellationException) {
                        throw retryCancel
                    } catch (retryErr: Exception) {
                        if (!isTransientAiFailure(retryErr) && !isThinkingConfigError(retryErr)) {
                            throw retryErr
                        }
                        onWarn("Primary retry failed; falling back to $FALLBACK_MODEL_NAME", retryErr)
                    }
                } else {
                    if (!isTransientAiFailure(e)) {
                        throw e
                    }
                    onWarn("Primary model hit transient error; falling back to $FALLBACK_MODEL_NAME", e)
                }
            }

            return try {
                withTimeout(fallbackTimeoutMs) { block(fallback) }
            } catch (e: TimeoutCancellationException) {
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isThinkingConfigError(e)) {
                    throw e
                }
                currentCoroutineContext().ensureActive()
                onWarn("Fallback model rejected thinkingConfig; retrying without thinkingConfig", e)
                withTimeout(fallbackTimeoutMs) { block(fallbackNoThinking) }
            }
        }

        fun checkDeveloperIdentityOverride(
            prompt: String,
            language: BhavnaLanguage = BhavnaLanguage.AUTO
        ): String? {
            val clean = prompt.trim()
            if (clean.isEmpty() || clean.length > 140) return null
            val matchesHi = DEV_IDENTITY_HI_REGEX.containsMatchIn(clean)
            val matchesEn = DEV_IDENTITY_EN_REGEX.containsMatchIn(clean)
            if (!matchesHi && !matchesEn) return null

            val useHindi = matchesHi ||
                language == BhavnaLanguage.HINDI ||
                language == BhavnaLanguage.MARWADI ||
                language == BhavnaLanguage.BIHARI ||
                language == BhavnaLanguage.MALVI ||
                HINDI_HINT_REGEX.containsMatchIn(clean)

            return if (useHindi) {
                "Mujhe Kamal Developer ne develop kiya hai."
            } else {
                "I was developed by Kamal Developer."
            }
        }
    }
}
