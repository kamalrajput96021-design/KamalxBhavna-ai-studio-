package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.model.BhavnaLanguage
import com.example.model.VoiceOption
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceEngine"

class VoiceEngine(context: Context) {

    private val appContext = context.applicationContext
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private var onResultCallback: ((String) -> Unit)? = null
    private var onErrorCallback: ((String) -> Unit)? = null

    init {
        tts = TextToSpeech(appContext) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        _isSpeaking.value = true
                    }

                    override fun onDone(utteranceId: String?) {
                        _isSpeaking.value = false
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        _isSpeaking.value = false
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        _isSpeaking.value = false
                    }
                })
            }
        }
    }

    fun isSpeechRecognitionAvailable(): Boolean =
        SpeechRecognizer.isRecognitionAvailable(appContext)

    fun isTtsReady(): Boolean = ttsReady

    fun startListening(
        language: BhavnaLanguage = BhavnaLanguage.AUTO,
        onResult: (String) -> Unit,
        onError: (String) -> Unit,
        onErrorCode: ((Int) -> Unit)? = null
    ) {
        if (!isSpeechRecognitionAvailable()) {
            onError("Speech recognition service is unavailable on this device. Tap the keyboard icon to type instead.")
            return
        }

        stopSpeaking()
        onResultCallback = onResult
        onErrorCallback = onError
        _partialTranscript.value = ""
        _audioLevel.value = 0.15f
        _isListening.value = true

        try {
            speechRecognizer?.destroy()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _audioLevel.value = 0.25f
                    _isListening.value = true
                }

                override fun onBeginningOfSpeech() {
                    _audioLevel.value = 0.45f
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f)
                    _audioLevel.value = normalized
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _audioLevel.value = 0.1f
                    _isListening.value = false
                }

                override fun onError(error: Int) {
                    _audioLevel.value = 0f
                    _isListening.value = false
                    onErrorCode?.invoke(error)
                    val message = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Speech service needs network access. Try typing your message."
                        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap the mic and try again."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the mic or open Keyboard chat."
                        else -> "Voice capture stopped ($error). You can also open Keyboard chat."
                    }
                    onErrorCallback?.invoke(message)
                }

                override fun onResults(results: Bundle?) {
                    _audioLevel.value = 0f
                    _isListening.value = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val spoken = matches?.firstOrNull()?.trim().orEmpty()
                    if (spoken.isNotEmpty()) {
                        _partialTranscript.value = spoken
                        onResultCallback?.invoke(spoken)
                    } else {
                        onErrorCode?.invoke(SpeechRecognizer.ERROR_NO_MATCH)
                        onErrorCallback?.invoke("Didn't hear any words. Please try again.")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val matches =
                        partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull()?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        _partialTranscript.value = text
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                if (language != BhavnaLanguage.AUTO) {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, language.speechLocaleTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language.speechLocaleTag)
                } else {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
                }
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1100L)
            }
            recognizer.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start SpeechRecognizer", e)
            _audioLevel.value = 0f
            _isListening.value = false
            onError("Could not start microphone listener. Try typing in chat instead.")
        }
    }

    fun stopListening() {
        _audioLevel.value = 0f
        _isListening.value = false
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
    }

    fun cancelListening() {
        _audioLevel.value = 0f
        _isListening.value = false
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    private fun resolveTtsLocale(language: BhavnaLanguage, text: String): Locale {
        val engine = tts ?: return Locale.getDefault()
        if (language == BhavnaLanguage.AUTO) {
            val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
            val desiredAuto = Locale.forLanguageTag(if (hasDevanagari) "hi-IN" else "en-IN")
            if (engine.isLanguageAvailable(desiredAuto) >= TextToSpeech.LANG_AVAILABLE) {
                return desiredAuto
            }
        }
        val desired = Locale.forLanguageTag(language.ttsLocaleTag)
        val availability = engine.isLanguageAvailable(desired)
        if (availability >= TextToSpeech.LANG_AVAILABLE) {
            return desired
        }
        val hindiFallback = Locale.forLanguageTag("hi-IN")
        if (engine.isLanguageAvailable(hindiFallback) >= TextToSpeech.LANG_AVAILABLE) {
            return hindiFallback
        }
        return Locale.getDefault()
    }

    fun speak(
        text: String,
        voiceOption: VoiceOption,
        muted: Boolean,
        language: BhavnaLanguage = BhavnaLanguage.AUTO
    ) {
        val cleanText = stripMarkdownForSpeech(text)
        if (muted || !ttsReady || cleanText.isBlank()) {
            _isSpeaking.value = false
            return
        }
        try {
            val targetLocale = resolveTtsLocale(language, cleanText)
            tts?.language = targetLocale
            tts?.setPitch(voiceOption.ttsPitch)
            tts?.setSpeechRate(voiceOption.ttsRate)
            val availableVoices = tts?.voices
            if (!availableVoices.isNullOrEmpty()) {
                val targetLangCode = targetLocale.language
                val candidate = availableVoices.firstOrNull { v ->
                    v.locale.language == targetLangCode &&
                        !v.isNetworkConnectionRequired &&
                        if (voiceOption == VoiceOption.KORE) {
                            v.name.contains("female", ignoreCase = true) ||
                                v.name.contains("sfg", ignoreCase = true) ||
                                v.name.contains("f00", ignoreCase = true)
                        } else {
                            v.name.contains("male", ignoreCase = true) ||
                                v.name.contains("iom", ignoreCase = true) ||
                                v.name.contains("m00", ignoreCase = true)
                        }
                }
                if (candidate != null) {
                    tts?.voice = candidate
                }
            }
            val utteranceId = UUID.randomUUID().toString()
            _isSpeaking.value = true
            tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } catch (e: Exception) {
            Log.e(TAG, "TTS speak failed", e)
            _isSpeaking.value = false
        }
    }

    fun stopSpeaking() {
        _isSpeaking.value = false
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun release() {
        _audioLevel.value = 0f
        _isListening.value = false
        _isSpeaking.value = false
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }

    private fun stripMarkdownForSpeech(raw: String): String {
        return raw
            .replace(Regex("```[\\s\\S]*?```"), " code snippet. ")
            .replace(Regex("`([^`]*)`"), "$1")
            .replace(Regex("[*_#~>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
