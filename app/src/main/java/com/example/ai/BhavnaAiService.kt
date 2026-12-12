package com.example.ai

import android.util.Log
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
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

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

data class AssistantTurnResult(
    val reply: String,
    val memoriesToSave: List<String> = emptyList(),
    val remindersToAdd: List<Pair<String, String>> = emptyList(),
    val routineToAdd: Pair<String, List<String>>? = null
)

class BhavnaAiService {

    private val assistantResponseSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(
                description = "Bhavna's helpful, warm, concise voice-friendly reply to the user."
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
            )
        ),
        optionalProperties = listOf("memoriesToSave", "remindersToAdd", "routineTitle", "routineSteps")
    )

    private fun structuredConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = assistantResponseSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun buildSystemInstruction(
        profile: UserProfile,
        memories: List<SavedMemory>,
        reminders: List<ReminderItem>,
        routines: List<RoutineItem>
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

        text(
            """
            You are Bhavna, a warm, responsive, personal AI voice assistant.
            Always respond in a natural, conversational, voice-ready tone (1-4 concise sentences unless the user asks for detail).
            Supported languages and dialects: Hindi, English, Marwadi (मारवाड़ी), Gujarati (ગુજરાતી), Marathi (मराठी), Telugu (తెలుగు), Bengali (বাংলা), Bihari (Bhojpuri/Magahi/Maithili), and Malvi (मालवी).
            Active language preference (${profile.resolvedLanguage.displayName}): ${profile.resolvedLanguage.aiPromptInstruction}

            User profile:
            - Name: $fullName
            - Voice persona: ${profile.resolvedVoice.label}
            - Language: ${profile.resolvedLanguage.displayName} (${profile.resolvedLanguage.nativeLabel})
            - Permanent memory note: ${profile.memoryText.ifBlank { "None set." }}

            Saved by Bhavna:
            $savedFacts

            Current Reminders:
            $activeReminders

            Configured Routines:
            $savedRoutines

            Active assistant mode preferences:
            - Hey Bhavna wake word: ${profile.heyBhavnaEnabled}
            - Screen reading preference: ${profile.screenReadingEnabled}
            - Screen control preference: ${profile.screenControlEnabled}
            - Call assistant preference: ${profile.callAssistantEnabled}
            - Notification access preference: ${profile.notificationAccessEnabled}

            When the user says things like "remember that...", "my name is...", "call me...", extract concise facts into memoriesToSave.
            When the user asks to set a reminder ("Bhavna, remind me..."), add it to remindersToAdd with a clear title and triggerTimeLabel.
            When the user asks to create a routine, populate routineTitle and routineSteps.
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
        onPartialUpdate: (String) -> Unit = {}
    ): AssistantTurnResult {
        val sysInstruction = buildSystemInstruction(profile, memories, reminders, routines)
        val primary = createStructuredModel("gemini-4-hydrogen", ThinkingLevel.LOW, sysInstruction)
        val fallback = createStructuredModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, sysInstruction)

        val jsonText = runWithFallback(primary, fallback) { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(userMessage).collect { chunk ->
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

        return AssistantTurnResult(
            reply = reply,
            memoriesToSave = memoriesToSave,
            remindersToAdd = remindersToAdd,
            routineToAdd = routineToAdd
        )
    }

    private fun extractPartialReplyPreview(partialJson: String): String? {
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
                    't' -> sb.append(' ')
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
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
}
