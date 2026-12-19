package com.example.data.audio

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener as VoskRecognitionListener
import org.vosk.android.SpeechService
import android.speech.RecognitionListener as SystemRecognitionListener

sealed class OfflineSpeechState {
    object Idle : OfflineSpeechState()
    object ModelMissing : OfflineSpeechState()
    object LoadingModel : OfflineSpeechState()
    object Ready : OfflineSpeechState()
    data class Listening(val soundLevelRms: Float = 0f) : OfflineSpeechState()
    data class Success(val recognizedText: String) : OfflineSpeechState()
    data class Error(val message: String, val needsModelSetup: Boolean = false) : OfflineSpeechState()
}

object VoskJsonParser {

    fun parsePartial(json: String?): String = extractStringField(json, "partial")

    fun parseText(json: String?): String = extractStringField(json, "text")

    internal fun extractStringField(json: String?, field: String): String {
        if (json.isNullOrBlank()) return ""
        val keyToken = "\"$field\""
        val keyIdx = json.indexOf(keyToken)
        if (keyIdx < 0) return ""
        var i = keyIdx + keyToken.length
        while (i < json.length && (json[i].isWhitespace() || json[i] == ':')) {
            i++
        }
        if (i >= json.length || json[i] != '"') return ""
        i++ // skip opening quote
        val sb = StringBuilder()
        while (i < json.length) {
            val ch = json[i]
            if (ch == '\\' && i + 1 < json.length) {
                val next = json[i + 1]
                when (next) {
                    '"' -> { sb.append('"'); i += 2 }
                    '\\' -> { sb.append('\\'); i += 2 }
                    '/' -> { sb.append('/'); i += 2 }
                    'n' -> { sb.append('\n'); i += 2 }
                    'r' -> { sb.append('\r'); i += 2 }
                    't' -> { sb.append('\t'); i += 2 }
                    'u' -> {
                        if (i + 5 < json.length) {
                            val hex = json.substring(i + 2, i + 6)
                            val code = hex.toIntOrNull(16)
                            if (code != null) {
                                sb.append(code.toChar())
                                i += 6
                            } else {
                                sb.append(ch); i++
                            }
                        } else {
                            sb.append(ch); i++
                        }
                    }
                    else -> { sb.append(next); i += 2 }
                }
            } else if (ch == '"') {
                break
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString().trim()
    }

    fun combineTranscript(committed: String, currentSegment: String): String {
        val left = committed.trim()
        val right = currentSegment.trim()
        return when {
            left.isEmpty() -> right
            right.isEmpty() -> left
            else -> "$left $right"
        }
    }
}

class OfflineSpeechRecognizerEngine(
    private val context: Context,
    val modelManager: VoskModelManager = VoskModelManager(context)
) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var voskModel: Model? = null
    private var voskRecognizer: Recognizer? = null
    private var voskSpeechService: SpeechService? = null
    private var systemSpeechRecognizer: SpeechRecognizer? = null

    private var committedTranscript: String = ""
    private var activePartialText: String = ""

    private val _speechState = MutableStateFlow<OfflineSpeechState>(OfflineSpeechState.Idle)
    val speechState: StateFlow<OfflineSpeechState> = _speechState.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private var activeLocaleFallbackIndex = 0

    init {
        scope.launch {
            if (!modelManager.hasValidInstalledModel() && modelManager.hasBundledAssetModel()) {
                modelManager.autoInstallFromAssetsIfPresent()
            }
        }
    }

    fun isEmbeddedModelReady(): Boolean = modelManager.hasValidInstalledModel() || isSystemOfflineSpeechAvailable()

    fun isSystemOfflineSpeechAvailable(): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        ) {
            true
        } else {
            SpeechRecognizer.isRecognitionAvailable(context)
        }
    }.getOrDefault(false)

    /**
     * Starts seamless speech-to-text recognition using embedded Vosk assets when bundled,
     * or Android's built-in on-device recognizer automatically without requiring any downloads,
     * external files, or internet connection.
     */
    fun startListening(
        initialSeedText: String = "",
        onPartialResult: (String) -> Unit = {},
        onFinalResult: (String) -> Unit = {},
        onModelMissing: () -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        stopListeningInternal(notifyFinal = false)
        committedTranscript = initialSeedText.trim()
        activePartialText = ""
        activeLocaleFallbackIndex = 0

        if (!modelManager.hasValidInstalledModel()) {
            if (modelManager.hasBundledAssetModel()) {
                _speechState.value = OfflineSpeechState.LoadingModel
                scope.launch {
                    val unpacked = modelManager.autoInstallFromAssetsIfPresent().isSuccess
                    if (unpacked && modelManager.hasValidInstalledModel()) {
                        startVoskListeningInternal(
                            initialSeedText = initialSeedText,
                            onPartialResult = onPartialResult,
                            onFinalResult = onFinalResult,
                            onError = onError
                        )
                    } else {
                        onModelMissing()
                        startSystemOfflineFallback(
                            initialSeedText = initialSeedText,
                            onPartialResult = onPartialResult,
                            onFinalResult = onFinalResult,
                            onError = onError
                        )
                    }
                }
            } else {
                onModelMissing()
                startSystemOfflineFallback(
                    initialSeedText = initialSeedText,
                    onPartialResult = onPartialResult,
                    onFinalResult = onFinalResult,
                    onError = onError
                )
            }
            return
        }

        startVoskListeningInternal(
            initialSeedText = initialSeedText,
            onPartialResult = onPartialResult,
            onFinalResult = onFinalResult,
            onError = onError
        )
    }

    private fun startVoskListeningInternal(
        initialSeedText: String,
        onPartialResult: (String) -> Unit,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        _speechState.value = OfflineSpeechState.LoadingModel

        scope.launch {
            try {
                val model = ensureModelLoaded()
                val recognizer = withContext(Dispatchers.IO) {
                    Recognizer(model, SAMPLE_RATE_HZ)
                }
                val service = withContext(Dispatchers.IO) {
                    SpeechService(recognizer, SAMPLE_RATE_HZ)
                }

                voskRecognizer = recognizer
                voskSpeechService = service

                val started = service.startListening(object : VoskRecognitionListener {
                    override fun onPartialResult(hypothesis: String?) {
                        val partial = VoskJsonParser.parsePartial(hypothesis)
                        if (partial.isNotBlank()) {
                            activePartialText = partial
                            val combined = VoskJsonParser.combineTranscript(committedTranscript, partial)
                            mainHandler.post {
                                _partialText.value = combined
                                _speechState.value = OfflineSpeechState.Listening()
                                onPartialResult(combined)
                            }
                        }
                    }

                    override fun onResult(hypothesis: String?) {
                        val text = VoskJsonParser.parseText(hypothesis)
                        if (text.isNotBlank()) {
                            committedTranscript = VoskJsonParser.combineTranscript(committedTranscript, text)
                            activePartialText = ""
                            val updated = committedTranscript
                            mainHandler.post {
                                _partialText.value = updated
                                _speechState.value = OfflineSpeechState.Listening()
                                onPartialResult(updated)
                            }
                        }
                    }

                    override fun onFinalResult(hypothesis: String?) {
                        val tail = VoskJsonParser.parseText(hypothesis)
                        val candidate = if (tail.isNotBlank()) tail else activePartialText
                        val finalCombined = VoskJsonParser.combineTranscript(committedTranscript, candidate)
                        committedTranscript = finalCombined
                        activePartialText = ""
                        mainHandler.post {
                            cleanupVoskSession()
                            if (finalCombined.isNotBlank()) {
                                _partialText.value = finalCombined
                                _speechState.value = OfflineSpeechState.Success(finalCombined)
                                onFinalResult(finalCombined)
                            } else {
                                _speechState.value = OfflineSpeechState.Idle
                                onFinalResult(initialSeedText.trim())
                            }
                        }
                    }

                    override fun onError(exception: Exception?) {
                        Log.w(TAG, "Vosk listener error, routing cleanly to built-in recognizer", exception)
                        mainHandler.post {
                            cleanupVoskSession()
                            startSystemOfflineFallback(
                                initialSeedText = VoskJsonParser.combineTranscript(committedTranscript, activePartialText),
                                onPartialResult = onPartialResult,
                                onFinalResult = onFinalResult,
                                onError = onError
                            )
                        }
                    }

                    override fun onTimeout() {
                        val finalCombined = VoskJsonParser.combineTranscript(committedTranscript, activePartialText)
                        mainHandler.post {
                            cleanupVoskSession()
                            if (finalCombined.isNotBlank()) {
                                _speechState.value = OfflineSpeechState.Success(finalCombined)
                                onFinalResult(finalCombined)
                            } else {
                                _speechState.value = OfflineSpeechState.Idle
                                onFinalResult(initialSeedText.trim())
                            }
                        }
                    }
                })

                if (started) {
                    _speechState.value = OfflineSpeechState.Listening()
                } else {
                    cleanupVoskSession()
                    startSystemOfflineFallback(
                        initialSeedText = initialSeedText,
                        onPartialResult = onPartialResult,
                        onFinalResult = onFinalResult,
                        onError = onError
                    )
                }
            } catch (t: Throwable) {
                Log.w(TAG, "Vosk recognizer fallback to built-in engine", t)
                cleanupVoskSession()
                startSystemOfflineFallback(
                    initialSeedText = initialSeedText,
                    onPartialResult = onPartialResult,
                    onFinalResult = onFinalResult,
                    onError = onError
                )
            }
        }
    }

    /**
     * Built-in device speech recognizer with Arabic locale cascade and offline preference.
     */
    fun startSystemOfflineFallback(
        initialSeedText: String = "",
        onPartialResult: (String) -> Unit = {},
        onFinalResult: (String) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        stopListeningInternal(notifyFinal = false)
        committedTranscript = initialSeedText.trim()
        launchSystemRecognizerAttempt(
            localeIndex = 0,
            onPartialResult = onPartialResult,
            onFinalResult = onFinalResult,
            onError = onError
        )
    }

    private fun launchSystemRecognizerAttempt(
        localeIndex: Int,
        onPartialResult: (String) -> Unit,
        onFinalResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        activeLocaleFallbackIndex = localeIndex
        val recognizer = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        }.getOrNull()

        if (recognizer == null) {
            val msg = "الميكروفون غير متاح حالياً، تأكد من صلاحية الصوت وحاول مجدداً."
            _speechState.value = OfflineSpeechState.Error(msg, needsModelSetup = !modelManager.hasValidInstalledModel())
            onError(msg)
            return
        }

        systemSpeechRecognizer = recognizer

        recognizer.setRecognitionListener(object : SystemRecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _speechState.value = OfflineSpeechState.Listening()
            }

            override fun onBeginningOfSpeech() {
                _speechState.value = OfflineSpeechState.Listening()
            }

            override fun onRmsChanged(rmsdB: Float) {
                if (_speechState.value is OfflineSpeechState.Listening) {
                    _speechState.value = OfflineSpeechState.Listening(rmsdB)
                }
            }

            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit

            override fun onError(errorCode: Int) {
                cleanupSystemSession()
                val shouldRetryNextLocale = (errorCode == 12 || errorCode == 13) &&
                    localeIndex + 1 < ARABIC_LOCALE_CANDIDATES.size
                if (shouldRetryNextLocale) {
                    launchSystemRecognizerAttempt(
                        localeIndex = localeIndex + 1,
                        onPartialResult = onPartialResult,
                        onFinalResult = onFinalResult,
                        onError = onError
                    )
                    return
                }

                val partialCaptured = activePartialText.trim()
                if (partialCaptured.isNotBlank() &&
                    (errorCode == SpeechRecognizer.ERROR_NO_MATCH || errorCode == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                ) {
                    val combined = VoskJsonParser.combineTranscript(committedTranscript, partialCaptured)
                    activePartialText = ""
                    _speechState.value = OfflineSpeechState.Success(combined)
                    onFinalResult(combined)
                    return
                }

                val requiresOfflineModel = errorCode !in setOf(
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                    SpeechRecognizer.ERROR_AUDIO,
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY
                ) && !modelManager.hasValidInstalledModel()

                val msg = when (errorCode) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "لم يتم التقاط كلمات واضحة، تحدّث بالقرب من الميكروفون."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "انتهت مهلة التحدث."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "يرجى منح إذن الميكروفون."
                    SpeechRecognizer.ERROR_AUDIO -> "تعذر قراءة الصوت من الميكروفون، أعد المحاولة."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "الميكروفون قيد الاستخدام، أعد المحاولة بعد لحظة."
                    else -> "تعذر إكمال الالتقاط الصوتي دون اتصال، حاول مجدداً أو استخدم الكتابة الصوتية."
                }
                _speechState.value = OfflineSpeechState.Error(msg, needsModelSetup = requiresOfflineModel)
                onError(msg)
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull()?.trim().orEmpty()
                val finalCandidate = if (text.isNotBlank()) text else activePartialText
                val combined = VoskJsonParser.combineTranscript(committedTranscript, finalCandidate)
                activePartialText = ""
                cleanupSystemSession()
                if (combined.isNotBlank()) {
                    _partialText.value = combined
                    _speechState.value = OfflineSpeechState.Success(combined)
                    onFinalResult(combined)
                } else {
                    _speechState.value = OfflineSpeechState.Idle
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull()?.trim().orEmpty()
                if (text.isNotBlank()) {
                    activePartialText = text
                    val combined = VoskJsonParser.combineTranscript(committedTranscript, text)
                    _partialText.value = combined
                    onPartialResult(combined)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val localeTag = ARABIC_LOCALE_CANDIDATES.getOrElse(localeIndex) { "" }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            if (localeTag.isNotBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            }
            putExtra("android.speech.extra.EXTRA_ADDITIONAL_LANGUAGES", arrayOf("ar-SA", "ar-YE", "ar-EG", "ar"))
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2600L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        }

        _speechState.value = OfflineSpeechState.Listening()
        runCatching {
            recognizer.startListening(intent)
        }.onFailure {
            cleanupSystemSession()
            if (localeIndex + 1 < ARABIC_LOCALE_CANDIDATES.size) {
                launchSystemRecognizerAttempt(
                    localeIndex = localeIndex + 1,
                    onPartialResult = onPartialResult,
                    onFinalResult = onFinalResult,
                    onError = onError
                )
            } else {
                val msg = "تعذر تشغيل الميكروفون حالياً، يرجى إعادة المحاولة."
                _speechState.value = OfflineSpeechState.Error(msg, needsModelSetup = !modelManager.hasValidInstalledModel())
                onError(msg)
            }
        }
    }

    fun stopListening() {
        stopListeningInternal(notifyFinal = true)
    }

    fun invalidateCachedModel() {
        cleanupVoskSession()
        runCatching { voskModel?.close() }
        voskModel = null
        _speechState.value = OfflineSpeechState.Idle
    }

    fun release() {
        stopListeningInternal(notifyFinal = false)
        runCatching { voskModel?.close() }
        voskModel = null
        scope.cancel()
    }

    private fun stopListeningInternal(notifyFinal: Boolean) {
        val activeVosk = voskSpeechService
        if (activeVosk != null) {
            runCatching {
                // SpeechService.stop() flushes audio buffer and triggers onFinalResult if notifyFinal=true
                activeVosk.stop()
                if (!notifyFinal) {
                    activeVosk.shutdown()
                    voskRecognizer?.close()
                    voskSpeechService = null
                    voskRecognizer = null
                }
            }.onFailure {
                cleanupVoskSession()
            }
        }
        cleanupSystemSession()
        if (!notifyFinal && _speechState.value is OfflineSpeechState.Listening) {
            _speechState.value = OfflineSpeechState.Idle
        }
    }

    private fun cleanupVoskSession() {
        runCatching { voskSpeechService?.shutdown() }
        runCatching { voskRecognizer?.close() }
        voskSpeechService = null
        voskRecognizer = null
    }

    private fun cleanupSystemSession() {
        runCatching {
            systemSpeechRecognizer?.stopListening()
            systemSpeechRecognizer?.destroy()
        }
        systemSpeechRecognizer = null
    }

    private suspend fun ensureModelLoaded(): Model = withContext(Dispatchers.IO) {
        voskModel?.let { return@withContext it }
        LibVosk.setLogLevel(LogLevel.WARNINGS)
        val modelDir = modelManager.getModelDirectory()
        val resolvedRoot = VoskModelManager.resolveActualModelRoot(modelDir) ?: modelDir
        val loaded = Model(resolvedRoot.absolutePath)
        voskModel = loaded
        loaded
    }

    companion object {
        private const val TAG = "OfflineSpeechEngine"
        private const val SAMPLE_RATE_HZ = 16000.0f
        private val ARABIC_LOCALE_CANDIDATES = listOf("ar-YE", "ar-SA", "ar", "")

        fun openOfflineVoiceSettings(context: Context) {
            val intents = listOf(
                Intent("com.google.android.googlequicksearchbox.action.MANAGE_OFFLINE_VOICE_MODELS"),
                Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
                Intent(Settings.ACTION_LOCALE_SETTINGS)
            )
            for (intent in intents) {
                val ok = runCatching {
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(intent)
                    true
                }.getOrDefault(false)
                if (ok) return
            }
        }
    }
}
