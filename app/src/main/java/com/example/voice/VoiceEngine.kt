package com.example.voice

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.model.BhavnaLanguage
import com.example.model.VoiceOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.max
import kotlin.math.sqrt

private const val TAG = "VoiceEngine"
private const val SAMPLE_RATE = 16000
private const val FRAME_SAMPLES = 320 // 20ms at 16kHz
private const val PRE_ROLL_FRAMES = 16 // 320ms pre-roll
private const val SILENCE_END_FRAMES = 32 // 640ms crisp natural end-of-speech pause
private const val MIN_VOICED_FRAMES = 8 // 160ms minimum real speech
private const val MAX_CAPTURE_FRAMES = 1100 // 22s safety cap
private const val SENTENCE_PAUSE_MS = 160L

class VoiceEngine(context: Context) {

    private val appContext = context.applicationContext
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    private var audioCaptureJob: Job? = null
    @Volatile
    private var processingBusy = false
    @Volatile
    private var resumeCaptureAfterMs = 0L
    @Volatile
    private var activeFinalUtteranceId: String? = null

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
                        val expectedFinal = activeFinalUtteranceId
                        if (expectedFinal == null || utteranceId == expectedFinal) {
                            activeFinalUtteranceId = null
                            resumeCaptureAfterMs = System.currentTimeMillis() + 240L
                            _isSpeaking.value = false
                        }
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        val expectedFinal = activeFinalUtteranceId
                        if (expectedFinal == null || utteranceId == expectedFinal) {
                            activeFinalUtteranceId = null
                            resumeCaptureAfterMs = System.currentTimeMillis() + 220L
                            _isSpeaking.value = false
                        }
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        val expectedFinal = activeFinalUtteranceId
                        if (expectedFinal == null || utteranceId == expectedFinal) {
                            activeFinalUtteranceId = null
                            resumeCaptureAfterMs = System.currentTimeMillis() + 220L
                            _isSpeaking.value = false
                        }
                    }
                })
            }
        }
    }

    fun isSpeechRecognitionAvailable(): Boolean = true

    fun isTtsReady(): Boolean = ttsReady

    fun setProcessingBusy(busy: Boolean) {
        processingBusy = busy
        if (!busy && !_isSpeaking.value) {
            resumeCaptureAfterMs = System.currentTimeMillis() + 180L
        }
    }

    /**
     * Continuous zero-beep voice listener powered by AudioRecord + adaptive VAD.
     * Never plays Android's SpeechRecognizer chime ("khanan khanan") and automatically
     * pauses listening while Bhavna is thinking or speaking so she never echoes herself.
     */
    @SuppressLint("MissingPermission")
    fun startContinuousAudioCapture(
        singleShot: Boolean = false,
        onSpeechStarted: () -> Unit = {},
        onSpeechCaptured: (ByteArray) -> Unit,
        onError: (String) -> Unit
    ) {
        stopContinuousAudioCapture()
        stopSpeaking()
        processingBusy = false
        resumeCaptureAfterMs = 0L
        _partialTranscript.value = ""
        _isListening.value = true

        audioCaptureJob = engineScope.launch(Dispatchers.IO) {
            var recorder: AudioRecord? = null
            var echoCanceler: AcousticEchoCanceler? = null
            var noiseSuppressor: NoiseSuppressor? = null
            try {
                val minBuf = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
                if (minBuf <= 0) {
                    withContext(Dispatchers.Main) {
                        _isListening.value = false
                        onError("Microphone buffer could not initialize on this device.")
                    }
                    return@launch
                }
                val bufferBytes = max(minBuf, FRAME_SAMPLES * 2 * 8)

                var recoveryAttempts = 0
                var exitNormally = false
                while (isActive && !exitNormally) {
                    recorder = createAudioRecord(bufferBytes)
                    if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
                        recorder?.release()
                        recorder = null
                        if (!singleShot && recoveryAttempts < 2 && isActive) {
                            recoveryAttempts++
                            delay(350L)
                            continue
                        }
                        withContext(Dispatchers.Main) {
                            _isListening.value = false
                            onError("Microphone permission is required or mic is busy in another app.")
                        }
                        return@launch
                    }

                    val sessionId = recorder.audioSessionId
                    if (AcousticEchoCanceler.isAvailable()) {
                        echoCanceler = runCatching {
                            AcousticEchoCanceler.create(sessionId)?.apply { enabled = true }
                        }.getOrNull()
                    }
                    if (NoiseSuppressor.isAvailable()) {
                        noiseSuppressor = runCatching {
                            NoiseSuppressor.create(sessionId)?.apply { enabled = true }
                        }.getOrNull()
                    }

                    recorder.startRecording()
                    if (recorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                        runCatching { echoCanceler?.release() }
                        runCatching { noiseSuppressor?.release() }
                        runCatching { recorder.release() }
                        echoCanceler = null
                        noiseSuppressor = null
                        recorder = null
                        if (!singleShot && recoveryAttempts < 2 && isActive) {
                            recoveryAttempts++
                            delay(350L)
                            continue
                        }
                        withContext(Dispatchers.Main) {
                            _isListening.value = false
                            onError("Could not start microphone capture.")
                        }
                        return@launch
                    }

                    recoveryAttempts = 0
                    val frameShorts = ShortArray(FRAME_SAMPLES)
                    val preRoll = ArrayDeque<ByteArray>(PRE_ROLL_FRAMES + 2)
                    var pcmOut = ByteArrayOutputStream()
                    var capturing = false
                    var speechConfirmFrames = 0
                    var voicedFrames = 0
                    var totalCapturedFrames = 0
                    var silenceFrames = 0
                    var noiseFloor = 240.0
                    var calibrationFrames = 0
                    var recorderDied = false

                    while (isActive) {
                        val readCount = recorder.read(frameShorts, 0, FRAME_SAMPLES)
                        if (readCount <= 0) {
                            if (readCount == AudioRecord.ERROR_INVALID_OPERATION ||
                                readCount == AudioRecord.ERROR_DEAD_OBJECT
                            ) {
                                recorderDied = true
                                break
                            }
                            continue
                        }

                        val now = System.currentTimeMillis()
                        if (processingBusy || _isSpeaking.value || now < resumeCaptureAfterMs) {
                            if (capturing) {
                                capturing = false
                                pcmOut.reset()
                            }
                            speechConfirmFrames = 0
                            voicedFrames = 0
                            totalCapturedFrames = 0
                            silenceFrames = 0
                            preRoll.clear()
                            _audioLevel.value = 0f
                            continue
                        }

                        val rms = computeRms(frameShorts, readCount)
                        val levelNormalized = ((rms - 120.0) / 3200.0).toFloat().coerceIn(0.04f, 1f)
                        _audioLevel.value = if (capturing) max(levelNormalized, 0.18f) else levelNormalized * 0.45f

                        val frameBytes = shortsToLittleEndianBytes(frameShorts, readCount)

                        if (!capturing) {
                            if (calibrationFrames < 10) {
                                noiseFloor = (noiseFloor * 0.72) + (rms * 0.28)
                                calibrationFrames++
                            } else if (rms < noiseFloor * 2.0) {
                                noiseFloor = (noiseFloor * 0.96) + (rms * 0.04)
                            }

                            if (preRoll.size >= PRE_ROLL_FRAMES) {
                                preRoll.removeFirst()
                            }
                            preRoll.addLast(frameBytes)

                            val startThreshold = max(390.0, noiseFloor * 2.45)
                            if (rms >= startThreshold) {
                                speechConfirmFrames++
                                if (speechConfirmFrames >= 3) {
                                capturing = true
                                pcmOut = ByteArrayOutputStream()
                                for (p in preRoll) {
                                    pcmOut.write(p)
                                }
                                preRoll.clear()
                                voicedFrames = speechConfirmFrames
                                totalCapturedFrames = speechConfirmFrames
                                silenceFrames = 0
                                speechConfirmFrames = 0
                                withContext(Dispatchers.Main) {
                                    onSpeechStarted()
                                }
                            }
                        } else {
                            speechConfirmFrames = 0
                        }
                    } else {
                        pcmOut.write(frameBytes)
                        totalCapturedFrames++

                        val sustainThreshold = max(300.0, noiseFloor * 1.85)
                        if (rms >= sustainThreshold) {
                            voicedFrames++
                            silenceFrames = 0
                        } else {
                            silenceFrames++
                        }

                        if (silenceFrames >= SILENCE_END_FRAMES || totalCapturedFrames >= MAX_CAPTURE_FRAMES) {
                            val rawPcm = pcmOut.toByteArray()
                            val hadEnoughVoice = voicedFrames >= MIN_VOICED_FRAMES
                            capturing = false
                            pcmOut.reset()
                            speechConfirmFrames = 0
                            voicedFrames = 0
                            totalCapturedFrames = 0
                            silenceFrames = 0
                            _audioLevel.value = 0f

                            if (hadEnoughVoice && rawPcm.isNotEmpty()) {
                                val wavBytes = encodePcm16ToWav(rawPcm, SAMPLE_RATE)
                                withContext(Dispatchers.Main) {
                                    onSpeechCaptured(wavBytes)
                                }
                                if (singleShot) {
                                    exitNormally = true
                                    break
                                }
                            }
                        }
                    }
                }

                    runCatching { echoCanceler?.release() }
                    runCatching { noiseSuppressor?.release() }
                    runCatching {
                        if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                            recorder?.stop()
                        }
                    }
                    runCatching { recorder?.release() }
                    echoCanceler = null
                    noiseSuppressor = null
                    recorder = null

                    if (recorderDied && !singleShot && recoveryAttempts < 2 && isActive) {
                        recoveryAttempts++
                        delay(350L)
                    } else {
                        exitNormally = true
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Continuous AudioRecord loop error", e)
                withContext(Dispatchers.Main) {
                    onError("Microphone capture stopped: ${e.localizedMessage ?: "error"}")
                }
            } finally {
                _audioLevel.value = 0f
                _isListening.value = false
                runCatching { echoCanceler?.release() }
                runCatching { noiseSuppressor?.release() }
                runCatching {
                    if (recorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                        recorder.stop()
                    }
                }
                runCatching { recorder?.release() }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(bufferBytes: Int): AudioRecord? {
        val sources = listOf(
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
        )
        for (source in sources) {
            val candidate = runCatching {
                AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes
                )
            }.getOrNull()
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                return candidate
            }
            candidate?.release()
        }
        return null
    }

    fun stopContinuousAudioCapture() {
        audioCaptureJob?.cancel()
        audioCaptureJob = null
        processingBusy = false
        _audioLevel.value = 0f
        _isListening.value = false
    }

    /**
     * Kept for optional single-turn compatibility; delegates cleanly to SpeechRecognizer only when explicitly called.
     */
    fun startListening(
        language: BhavnaLanguage = BhavnaLanguage.AUTO,
        onResult: (String) -> Unit,
        onError: (String) -> Unit,
        onErrorCode: ((Int) -> Unit)? = null
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onError("Speech recognition service is unavailable on this device.")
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
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap the mic or type in chat."
                        else -> "Voice capture stopped ($error)."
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
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1400L)
            }
            recognizer.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start SpeechRecognizer", e)
            _audioLevel.value = 0f
            _isListening.value = false
            onError("Could not start microphone listener.")
        }
    }

    fun stopListening() {
        stopContinuousAudioCapture()
        _audioLevel.value = 0f
        _isListening.value = false
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
    }

    fun cancelListening() {
        stopContinuousAudioCapture()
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

            val availableVoices = tts?.voices?.toList().orEmpty()
            val wantMale = voiceOption == VoiceOption.PUCK
            val matchedVoice = selectBestVoice(
                voices = availableVoices,
                targetLocale = targetLocale,
                wantMale = wantMale
            )

            if (matchedVoice != null) {
                tts?.voice = matchedVoice
                tts?.setPitch(voiceOption.ttsPitch)
            } else {
                // Keep default locale voice; if its gender opposes the requested voice, apply clear pitch separation
                val currentGender = tts?.voice?.let { classifyVoiceGender(it.name, it.features) }
                    ?: TtsVoiceGender.UNKNOWN
                val fallbackPitch = when {
                    wantMale && currentGender != TtsVoiceGender.MALE -> 0.72f
                    !wantMale && currentGender == TtsVoiceGender.MALE -> 1.20f
                    else -> voiceOption.ttsPitch
                }
                tts?.setPitch(fallbackPitch)
            }
            tts?.setSpeechRate(voiceOption.ttsRate)

            val segments = splitIntoSpeechSegments(cleanText)
            val batchId = UUID.randomUUID().toString()
            val finalId = "${batchId}_${segments.lastIndex}"
            activeFinalUtteranceId = finalId
            _isSpeaking.value = true

            segments.forEachIndexed { index, segment ->
                val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                if (index > 0) {
                    tts?.playSilentUtterance(SENTENCE_PAUSE_MS, TextToSpeech.QUEUE_ADD, "${batchId}_pause_$index")
                }
                tts?.speak(segment, queueMode, null, "${batchId}_$index")
            }
        } catch (e: Exception) {
            Log.e(TAG, "TTS speak failed", e)
            activeFinalUtteranceId = null
            _isSpeaking.value = false
        }
    }

    private fun selectBestVoice(
        voices: List<android.speech.tts.Voice>,
        targetLocale: Locale,
        wantMale: Boolean
    ): android.speech.tts.Voice? {
        if (voices.isEmpty()) return null
        val desiredGender = if (wantMale) TtsVoiceGender.MALE else TtsVoiceGender.FEMALE
        val targetLang = targetLocale.language.lowercase()
        val targetCountry = targetLocale.country.lowercase()

        val sameLangVoices = voices.filter { v ->
            v.locale.language.lowercase() == targetLang
        }
        val pool = if (sameLangVoices.isNotEmpty() || targetLang != "en") {
            sameLangVoices
        } else {
            voices.filter { it.locale.language.lowercase() == "en" }
        }

        val genderMatches = pool.filter { v ->
            classifyVoiceGender(v.name, v.features) == desiredGender
        }
        if (genderMatches.isEmpty()) return null

        // Prefer offline + exact country match, then offline same-language, then online gender match
        return genderMatches.sortedWith(
            compareBy<android.speech.tts.Voice>(
                { it.isNetworkConnectionRequired },
                { it.locale.country.lowercase() != targetCountry },
                { it.name }
            )
        ).firstOrNull()
    }

    fun stopSpeaking() {
        activeFinalUtteranceId = null
        _isSpeaking.value = false
        resumeCaptureAfterMs = System.currentTimeMillis() + 180L
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun release() {
        stopContinuousAudioCapture()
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
        engineScope.cancel()
    }

    private fun stripMarkdownForSpeech(raw: String): String {
        return raw
            .replace(Regex("```[\\s\\S]*?```"), " code snippet. ")
            .replace(Regex("`([^`]*)`"), "$1")
            .replace(Regex("[*_#~>]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    enum class TtsVoiceGender {
        MALE,
        FEMALE,
        UNKNOWN
    }

    companion object {
        private val EXPLICIT_FEMALE_REGEX = Regex("(?i)(^|[^a-z])(female|woman|girl|sfg|iog|tpc|tpf|fis|f00)([^a-z]|$)")
        private val EXPLICIT_MALE_REGEX = Regex("(?i)(^|[^a-z])(male|man|boy|iom|tpd|rjs|gbd|m00)([^a-z]|$)")
        private val GOOGLE_FEMALE_CODE_REGEX = Regex("(?i)-x-[a-z]{2}[abc]-(?:local|network)")
        private val GOOGLE_MALE_CODE_REGEX = Regex("(?i)-x-[a-z]{2}[de]-(?:local|network)")

        fun classifyVoiceGender(voiceName: String, features: Set<String>? = null): TtsVoiceGender {
            val joinedFeatures = features?.joinToString(" ").orEmpty().lowercase()
            if (EXPLICIT_FEMALE_REGEX.containsMatchIn(voiceName) ||
                EXPLICIT_FEMALE_REGEX.containsMatchIn(joinedFeatures)
            ) {
                return TtsVoiceGender.FEMALE
            }
            if (EXPLICIT_MALE_REGEX.containsMatchIn(voiceName) ||
                EXPLICIT_MALE_REGEX.containsMatchIn(joinedFeatures)
            ) {
                return TtsVoiceGender.MALE
            }
            if (GOOGLE_MALE_CODE_REGEX.containsMatchIn(voiceName)) {
                return TtsVoiceGender.MALE
            }
            if (GOOGLE_FEMALE_CODE_REGEX.containsMatchIn(voiceName)) {
                return TtsVoiceGender.FEMALE
            }
            return TtsVoiceGender.UNKNOWN
        }

        fun splitIntoSpeechSegments(cleanText: String): List<String> {
            val trimmed = cleanText.trim()
            if (trimmed.isEmpty()) return emptyList()
            val rawParts = trimmed.split(Regex("(?<=[.!?।;\\n])\\s+"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (rawParts.size <= 1) return listOf(trimmed)

            val merged = mutableListOf<String>()
            for (part in rawParts) {
                val last = merged.lastOrNull()
                if (last != null && (last.length < 14 || part.length < 10) && (last.length + part.length + 1) <= 220) {
                    merged[merged.lastIndex] = "$last $part"
                } else {
                    merged.add(part)
                }
            }
            return merged
        }

        private fun computeRms(samples: ShortArray, count: Int): Double {
            if (count <= 0) return 0.0
            var sum = 0.0
            for (i in 0 until count) {
                val s = samples[i].toDouble()
                sum += s * s
            }
            return sqrt(sum / count)
        }

        private fun shortsToLittleEndianBytes(samples: ShortArray, count: Int): ByteArray {
            val out = ByteArray(count * 2)
            for (i in 0 until count) {
                val s = samples[i].toInt()
                out[i * 2] = (s and 0xFF).toByte()
                out[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
            }
            return out
        }

        fun encodePcm16ToWav(pcmData: ByteArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
            val totalDataLen = pcmData.size + 36
            val byteRate = sampleRate * 2 // 1 channel * 16 bit / 8
            val header = ByteArray(44)
            header[0] = 'R'.code.toByte()
            header[1] = 'I'.code.toByte()
            header[2] = 'F'.code.toByte()
            header[3] = 'F'.code.toByte()
            header[4] = (totalDataLen and 0xff).toByte()
            header[5] = ((totalDataLen shr 8) and 0xff).toByte()
            header[6] = ((totalDataLen shr 16) and 0xff).toByte()
            header[7] = ((totalDataLen shr 24) and 0xff).toByte()
            header[8] = 'W'.code.toByte()
            header[9] = 'A'.code.toByte()
            header[10] = 'V'.code.toByte()
            header[11] = 'E'.code.toByte()
            header[12] = 'f'.code.toByte()
            header[13] = 'm'.code.toByte()
            header[14] = 't'.code.toByte()
            header[15] = ' '.code.toByte()
            header[16] = 16
            header[17] = 0
            header[18] = 0
            header[19] = 0
            header[20] = 1 // PCM
            header[21] = 0
            header[22] = 1 // Mono
            header[23] = 0
            header[24] = (sampleRate and 0xff).toByte()
            header[25] = ((sampleRate shr 8) and 0xff).toByte()
            header[26] = ((sampleRate shr 16) and 0xff).toByte()
            header[27] = ((sampleRate shr 24) and 0xff).toByte()
            header[28] = (byteRate and 0xff).toByte()
            header[29] = ((byteRate shr 8) and 0xff).toByte()
            header[30] = ((byteRate shr 16) and 0xff).toByte()
            header[31] = ((byteRate shr 24) and 0xff).toByte()
            header[32] = 2 // block align
            header[33] = 0
            header[34] = 16 // bits per sample
            header[35] = 0
            header[36] = 'd'.code.toByte()
            header[37] = 'a'.code.toByte()
            header[38] = 't'.code.toByte()
            header[39] = 'a'.code.toByte()
            header[40] = (pcmData.size and 0xff).toByte()
            header[41] = ((pcmData.size shr 8) and 0xff).toByte()
            header[42] = ((pcmData.size shr 16) and 0xff).toByte()
            header[43] = ((pcmData.size shr 24) and 0xff).toByte()

            return header + pcmData
        }
    }
}
