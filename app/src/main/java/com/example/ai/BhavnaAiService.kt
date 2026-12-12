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
private const val PRIMARY_TIMEOUT_MS = 30_000L
private const val FALLBACK_TIMEOUT_MS = 40_000L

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
    val memoriesToSave: List<String> = emptyList(),
    val remindersToAdd: List<Pair<String, String>> = emptyList(),
    val routineToAdd: Pair<String, List<String>>? = null,
    val deviceAction: DeviceActionCommand = DeviceActionCommand()
)

class BhavnaAiService {

    private val assistantResponseSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(
                description = "Bhavna's helpful, warm, human-like response. In chat mode use clear markdown and code blocks when helpful; in voice mode keep it concise and conversational."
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
                description = "Optional Android device action to execute: NONE, OPEN_APP, NAVIGATE_BACK, NAVIGATE_HOME, OPEN_RECENTS, OPEN_NOTIFICATIONS, OPEN_QUICK_SETTINGS, SCROLL_DOWN, SCROLL_UP, TAP_TEXT, TYPE_TEXT, READ_SCREEN, TOGGLE_FLASHLIGHT, FLASHLIGHT_ON, FLASHLIGHT_OFF, VOLUME_UP, VOLUME_DOWN, VOLUME_MUTE, OPEN_WIFI_SETTINGS, OPEN_BLUETOOTH_SETTINGS, OPEN_DISPLAY_SETTINGS, OPEN_SETTINGS, or READ_NOTIFICATIONS."
            ),
            "deviceActionTarget" to Schema.string(
                description = "Optional target string for OPEN_APP (e.g. YouTube, WhatsApp, Chrome), TAP_TEXT (button/label text), or TYPE_TEXT (text to type). Empty otherwise."
            )
        ),
        optionalProperties = listOf(
            "memoriesToSave",
            "remindersToAdd",
            "routineTitle",
            "routineSteps",
            "deviceActionType",
            "deviceActionTarget"
        )
    )

    private fun structuredConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = assistantResponseSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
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
            """.trimIndent()
        }

        text(
            """
            You are Bhavna, a warm, intelligent personal AI assistant.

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

            Active Android device capabilities:
            - Screen reading enabled: ${profile.screenReadingEnabled}
            - Screen control enabled: ${profile.screenControlEnabled}
            - Call assistant enabled: ${profile.callAssistantEnabled}
            - Notification access enabled: ${profile.notificationAccessEnabled}

            ANDROID DEVICE ACTIONS:
            When the user asks to perform a phone action, set deviceActionType and deviceActionTarget accordingly (keep reply brief and helpful, e.g. "Opening YouTube..."):
            - Open an app ("YouTube kholo", "open WhatsApp", "launch Chrome") -> deviceActionType = "OPEN_APP", deviceActionTarget = "<App Name>"
            - Navigation ("go back", "piche jao") -> "NAVIGATE_BACK"
            - Home ("go home", "home screen pe jao") -> "NAVIGATE_HOME"
            - Recent apps -> "OPEN_RECENTS"
            - Notifications shade ("notification panel kholo") -> "OPEN_NOTIFICATIONS"
            - Quick settings -> "OPEN_QUICK_SETTINGS"
            - Scroll ("scroll down" / "niche scroll karo" -> "SCROLL_DOWN"; "scroll up" / "upar scroll karo" -> "SCROLL_UP")
            - Tap something on screen ("tap Settings", "Search pe click karo") -> "TAP_TEXT", deviceActionTarget = "<exact visible text>"
            - Type into focused input ("type hello") -> "TYPE_TEXT", deviceActionTarget = "<text>"
            - Read visible screen ("screen pe kya hai", "read my screen") -> "READ_SCREEN"
            - Flashlight ("torch on" -> "FLASHLIGHT_ON", "torch off" -> "FLASHLIGHT_OFF", "toggle flashlight" -> "TOGGLE_FLASHLIGHT")
            - Volume ("volume badhao" -> "VOLUME_UP", "volume kam karo" -> "VOLUME_DOWN", "mute volume" -> "VOLUME_MUTE")
            - Settings ("open wifi settings" -> "OPEN_WIFI_SETTINGS", "bluetooth settings" -> "OPEN_BLUETOOTH_SETTINGS", "display settings" -> "OPEN_DISPLAY_SETTINGS", "open settings" -> "OPEN_SETTINGS")
            - Read notifications ("meri notifications padho", "check notifications") -> "READ_NOTIFICATIONS"
            - Otherwise use "NONE" with empty target.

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
        level: ThinkingLevel,
        systemInstruction: Content
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = structuredConfig(level),
        systemInstruction = systemInstruction
    )

    private val primaryPingModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = generationConfig {
                maxOutputTokens = 256
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            }
        )
    }

    private val fallbackPingModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = generationConfig {
                maxOutputTokens = 256
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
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

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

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
                return AssistantTurnResult(reply = fixedReply)
            }
        }

        val sysInstruction = buildSystemInstruction(
            profile = profile,
            memories = memories,
            reminders = reminders,
            routines = routines,
            chatMode = chatMode
        )
        val primary = createStructuredModel("gemini-4-hydrogen", ThinkingLevel.LOW, sysInstruction)
        val fallback = createStructuredModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, sysInstruction)

        val effectiveText = userMessage.trim().ifBlank {
            if (imageBitmap != null) "Please analyze and explain this image clearly." else ""
        }
        val userContent = content("user") {
            if (imageBitmap != null) {
                image(imageBitmap)
            }
            text(effectiveText)
        }

        val jsonText = runWithFallback(primary, fallback) { model ->
            val chat = model.startChat(history = history)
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

        if (jsonText.isBlank()) {
            throw IllegalStateException("Bhavna received an empty response from Gemini.")
        }

        val json = JSONObject(jsonText)
        val reply = json.optString("reply").ifBlank {
            "I heard you, ${profile.firstName.ifBlank { "there" }}."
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

        val actionType = DeviceActionType.fromId(json.optString("deviceActionType"))
        val actionTarget = json.optString("deviceActionTarget").trim()

        return AssistantTurnResult(
            reply = reply,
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
        val response = runWithFallback(primaryPingModel, fallbackPingModel) { model ->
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
