package app.pixelmark.hylo.ui.chat.voice

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import java.util.Locale

class HyloLocalTtsController(
    context: Context,
) : TtsEngine {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(TtsUiState())
    override val state: StateFlow<TtsUiState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var isInitialized = false
    private var isReleased = false
    private var pendingRequest: PendingSpeechRequest? = null
    private var lastChunkUtteranceId: String? = null

    private data class PendingSpeechRequest(
        val turnKey: String,
        val chunks: List<String>,
        val speechRate: Float,
        val voiceName: String?,
    )

    override fun speak(
        turnKey: String,
        rawMarkdown: String,
        speechRate: Float,
        voiceName: String?,
    ) {
        val spokenText = SpeechMarkdownSanitizer.sanitizeForSpeech(rawMarkdown)
        val chunks = SpeechMarkdownSanitizer.chunkForTts(spokenText)
        if (chunks.isEmpty()) {
            _state.update {
                it.copy(
                    activeTurnKey = null,
                    isInitializing = false,
                    isSpeaking = false,
                    errorMessage = "Nothing to read aloud in this reply.",
                )
            }
            return
        }
        val request = PendingSpeechRequest(
            turnKey = turnKey,
            chunks = chunks,
            speechRate = HyloPreferencesRepository.clampTtsSpeechRate(speechRate),
            voiceName = voiceName?.trim()?.takeIf { it.isNotEmpty() },
        )
        runOnMain {
            if (isReleased) return@runOnMain
            if (tts == null) {
                pendingRequest = request
                _state.value = TtsUiState(
                    activeTurnKey = turnKey,
                    isInitializing = true,
                    isSpeaking = false,
                )
                initializeEngine()
            } else if (!isInitialized) {
                pendingRequest = request
                _state.value = TtsUiState(
                    activeTurnKey = turnKey,
                    isInitializing = true,
                    isSpeaking = false,
                )
            } else {
                dispatchSpeech(request)
            }
        }
    }

    override fun stop() {
        runOnMain {
            pendingRequest = null
            lastChunkUtteranceId = null
            runCatching { tts?.stop() }
            _state.update {
                it.copy(
                    activeTurnKey = null,
                    isInitializing = false,
                    isSpeaking = false,
                )
            }
        }
    }

    override fun release() {
        runOnMain {
            isReleased = true
            pendingRequest = null
            lastChunkUtteranceId = null
            isInitialized = false
            val engine = tts
            tts = null
            if (engine != null) {
                runCatching { engine.stop() }
                runCatching { engine.shutdown() }
            }
            _state.value = TtsUiState()
        }
    }

    private fun initializeEngine() {
        val initResult = runCatching {
            TextToSpeech(appContext) { status ->
                mainHandler.post {
                    if (isReleased) return@post
                    if (status == TextToSpeech.SUCCESS) {
                        isInitialized = true
                        val engine = tts
                        if (engine != null) {
                            configureListener(engine)
                            runCatching { engine.language = Locale.getDefault() }
                        }
                        val next = pendingRequest
                        pendingRequest = null
                        if (next != null) {
                            dispatchSpeech(next)
                        } else {
                            _state.update { it.copy(isInitializing = false) }
                        }
                    } else {
                        isInitialized = false
                        pendingRequest = null
                        _state.value = TtsUiState(
                            errorMessage = "Text-to-speech engine is unavailable on this device.",
                        )
                    }
                }
            }
        }
        val engine = initResult.getOrNull()
        if (engine == null) {
            pendingRequest = null
            _state.value = TtsUiState(
                errorMessage = "Text-to-speech engine is unavailable on this device.",
            )
            return
        }
        tts = engine
    }

    private fun configureListener(engine: TextToSpeech) {
        engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    runOnMain {
                        if (utteranceId == null || !utteranceId.startsWith(currentTurnPrefix())) return@runOnMain
                        _state.update { it.copy(isInitializing = false, isSpeaking = true, errorMessage = null) }
                    }
                }

                override fun onDone(utteranceId: String?) {
                    runOnMain {
                        if (utteranceId != null && utteranceId == lastChunkUtteranceId) {
                            lastChunkUtteranceId = null
                            _state.update {
                                it.copy(
                                    activeTurnKey = null,
                                    isInitializing = false,
                                    isSpeaking = false,
                                )
                            }
                        }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    handleUtteranceError()
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    handleUtteranceError()
                }
            },
        )
    }

    private fun handleUtteranceError() {
        runOnMain {
            lastChunkUtteranceId = null
            _state.update {
                it.copy(
                    activeTurnKey = null,
                    isInitializing = false,
                    isSpeaking = false,
                    errorMessage = "Could not play spoken reply.",
                )
            }
        }
    }

    private fun dispatchSpeech(request: PendingSpeechRequest) {
        val engine = tts ?: return
        runCatching { engine.setSpeechRate(request.speechRate) }
        if (request.voiceName != null) {
            runCatching {
                val match = engine.voices?.firstOrNull { it.name == request.voiceName }
                if (match != null) {
                    engine.voice = match
                }
            }
        }
        val prefix = "hylo_tts_${request.turnKey}_"
        var finalId: String? = null
        var hadFailure = false
        request.chunks.withIndex().let { indexedChunks ->
            for ((index, chunk) in indexedChunks) {
                val utteranceId = "$prefix$index"
                val queueMode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                val params = Bundle()
                val status = runCatching { engine.speak(chunk, queueMode, params, utteranceId) }
                    .getOrDefault(TextToSpeech.ERROR)
                if (status != TextToSpeech.SUCCESS) {
                    hadFailure = true
                    break
                }
                finalId = utteranceId
            }
        }
        if (hadFailure || finalId == null) {
            lastChunkUtteranceId = null
            runCatching { engine.stop() }
            _state.value = TtsUiState(
                activeTurnKey = null,
                isInitializing = false,
                isSpeaking = false,
                errorMessage = "Could not play spoken reply.",
            )
            return
        }
        lastChunkUtteranceId = finalId
        _state.value = TtsUiState(
            activeTurnKey = request.turnKey,
            isInitializing = false,
            isSpeaking = true,
            errorMessage = null,
        )
    }

    private fun currentTurnPrefix(): String {
        val activeKey = _state.value.activeTurnKey ?: return "__none__"
        return "hylo_tts_${activeKey}_"
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
