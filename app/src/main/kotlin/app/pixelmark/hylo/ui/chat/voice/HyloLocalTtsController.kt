package app.pixelmark.hylo.ui.chat.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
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

internal interface LocalTtsBackend {
    fun setSpeechRate(rate: Float)
    fun selectVoiceByName(voiceName: String)
    fun setLanguage(locale: Locale)
    fun setListener(listener: UtteranceProgressListener)
    fun speak(text: String, queueMode: Int, utteranceId: String): Int
    fun stop()
    fun shutdown()
}

private class AndroidTextToSpeechBackend(
    private val engine: TextToSpeech,
) : LocalTtsBackend {
    override fun setSpeechRate(rate: Float) {
        runCatching { engine.setSpeechRate(rate) }
    }

    override fun selectVoiceByName(voiceName: String) {
        runCatching {
            val match = engine.voices?.firstOrNull { it.name == voiceName }
            if (match != null) {
                engine.voice = match
            }
        }
    }

    override fun setLanguage(locale: Locale) {
        runCatching { engine.language = locale }
    }

    override fun setListener(listener: UtteranceProgressListener) {
        engine.setOnUtteranceProgressListener(listener)
    }

    override fun speak(text: String, queueMode: Int, utteranceId: String): Int =
        runCatching { engine.speak(text, queueMode, Bundle(), utteranceId) }
            .getOrDefault(TextToSpeech.ERROR)

    override fun stop() {
        runCatching { engine.stop() }
    }

    override fun shutdown() {
        runCatching { engine.shutdown() }
    }
}

class HyloLocalTtsController internal constructor(
    context: Context,
    private val audioFocus: AudioFocusBackend? = null,
    private val enablePlatformMediaSession: Boolean = true,
    private val backendFactory: ((Context, (Int) -> Unit) -> LocalTtsBackend?)? = null,
    private val runImmediatelyOnCaller: Boolean = false,
) : TtsEngine {

    constructor(context: Context) : this(
        context = context,
        audioFocus = null,
        enablePlatformMediaSession = true,
        backendFactory = null,
        runImmediatelyOnCaller = false,
    )

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(TtsUiState())
    override val state: StateFlow<TtsUiState> = _state.asStateFlow()

    private val effectiveAudioFocus: AudioFocusBackend = audioFocus ?: PlatformTtsAudioFocus(appContext)

    private var tts: LocalTtsBackend? = null
    private var mediaSession: MediaSession? = null
    private var isInitialized = false
    private var isReleased = false
    private var pendingRequest: PendingSpeechRequest? = null
    private var activeRequest: PendingSpeechRequest? = null
    private var currentChunkIndex: Int = 0
    private var dispatchGeneration: Long = 0L
    private var lastChunkUtteranceId: String? = null

    internal data class PendingSpeechRequest(
        val turnKey: String,
        val chunks: List<String>,
        val speechRate: Float,
        val voiceName: String?,
        val title: String? = null,
        val startChunkIndex: Int = 0,
    )

    override fun speak(
        turnKey: String,
        rawMarkdown: String,
        speechRate: Float,
        voiceName: String?,
    ) {
        speakWithTitle(
            turnKey = turnKey,
            rawMarkdown = rawMarkdown,
            speechRate = speechRate,
            voiceName = voiceName,
            title = null,
        )
    }

    override fun speakWithTitle(
        turnKey: String,
        rawMarkdown: String,
        speechRate: Float,
        voiceName: String?,
        title: String?,
    ) {
        val spokenText = SpeechMarkdownSanitizer.sanitizeForSpeech(rawMarkdown)
        val chunks = SpeechMarkdownSanitizer.chunkForTts(spokenText)
        if (chunks.isEmpty()) {
            _state.update {
                it.copy(
                    activeTurnKey = null,
                    isInitializing = false,
                    isSpeaking = false,
                    isPaused = false,
                    currentChunkIndex = 0,
                    totalChunks = 0,
                    activeTitle = null,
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
            title = title?.trim()?.takeIf { it.isNotEmpty() },
            startChunkIndex = 0,
        )
        runOnMain {
            if (isReleased) return@runOnMain
            if (tts == null) {
                pendingRequest = request
                activeRequest = request
                currentChunkIndex = 0
                _state.value = TtsUiState(
                    activeTurnKey = turnKey,
                    isInitializing = true,
                    isSpeaking = false,
                    isPaused = false,
                    currentChunkIndex = 0,
                    totalChunks = chunks.size,
                    activeTitle = request.title,
                )
                initializeEngine()
            } else if (!isInitialized) {
                pendingRequest = request
                activeRequest = request
                currentChunkIndex = 0
                _state.value = TtsUiState(
                    activeTurnKey = turnKey,
                    isInitializing = true,
                    isSpeaking = false,
                    isPaused = false,
                    currentChunkIndex = 0,
                    totalChunks = chunks.size,
                    activeTitle = request.title,
                )
            } else {
                dispatchSpeech(request)
            }
        }
    }

    override fun pause() {
        runOnMain {
            val req = activeRequest ?: return@runOnMain
            if (!_state.value.isSpeaking && !_state.value.isInitializing) return@runOnMain
            dispatchGeneration++
            lastChunkUtteranceId = null
            tts?.stop()
            effectiveAudioFocus.abandonFocus()
            _state.update {
                it.copy(
                    activeTurnKey = req.turnKey,
                    isInitializing = false,
                    isSpeaking = false,
                    isPaused = true,
                    currentChunkIndex = currentChunkIndex.coerceIn(0, req.chunks.lastIndex),
                    totalChunks = req.chunks.size,
                    activeTitle = req.title,
                )
            }
            updateMediaSession(isPlaying = false, isPaused = true, title = req.title)
        }
    }

    override fun resume() {
        runOnMain {
            val req = activeRequest ?: return@runOnMain
            if (isReleased || !isInitialized) return@runOnMain
            val resumeIdx = currentChunkIndex.coerceIn(0, req.chunks.lastIndex)
            dispatchSpeech(req.copy(startChunkIndex = resumeIdx))
        }
    }

    override fun skipNext() {
        runOnMain {
            val req = activeRequest ?: return@runOnMain
            if (req.chunks.size <= 1) return@runOnMain
            val nextIdx = (currentChunkIndex + 1).coerceAtMost(req.chunks.lastIndex)
            if (nextIdx == currentChunkIndex && _state.value.isSpeaking) return@runOnMain
            currentChunkIndex = nextIdx
            if (_state.value.isPaused) {
                _state.update { it.copy(currentChunkIndex = nextIdx) }
                updateMediaSession(isPlaying = false, isPaused = true, title = req.title)
            } else if (isInitialized) {
                dispatchSpeech(req.copy(startChunkIndex = nextIdx))
            }
        }
    }

    override fun skipPrevious() {
        runOnMain {
            val req = activeRequest ?: return@runOnMain
            if (req.chunks.size <= 1) return@runOnMain
            val prevIdx = (currentChunkIndex - 1).coerceAtLeast(0)
            currentChunkIndex = prevIdx
            if (_state.value.isPaused) {
                _state.update { it.copy(currentChunkIndex = prevIdx) }
                updateMediaSession(isPlaying = false, isPaused = true, title = req.title)
            } else if (isInitialized) {
                dispatchSpeech(req.copy(startChunkIndex = prevIdx))
            }
        }
    }

    override fun stop() {
        runOnMain {
            dispatchGeneration++
            pendingRequest = null
            activeRequest = null
            currentChunkIndex = 0
            lastChunkUtteranceId = null
            tts?.stop()
            effectiveAudioFocus.abandonFocus()
            updateMediaSession(isPlaying = false, isPaused = false, title = null)
            _state.update {
                it.copy(
                    activeTurnKey = null,
                    isInitializing = false,
                    isSpeaking = false,
                    isPaused = false,
                    currentChunkIndex = 0,
                    totalChunks = 0,
                    activeTitle = null,
                )
            }
        }
    }

    override fun release() {
        runOnMain {
            isReleased = true
            dispatchGeneration++
            pendingRequest = null
            activeRequest = null
            currentChunkIndex = 0
            lastChunkUtteranceId = null
            isInitialized = false
            effectiveAudioFocus.abandonFocus()
            runCatching {
                mediaSession?.isActive = false
                mediaSession?.release()
            }
            mediaSession = null
            val engine = tts
            tts = null
            if (engine != null) {
                engine.stop()
                engine.shutdown()
            }
            _state.value = TtsUiState()
        }
    }

    private fun handleAudioFocusChanged(focusChange: Int) {
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> stop()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> pause()
        }
    }

    private fun ensureMediaSession() {
        if (!enablePlatformMediaSession || mediaSession != null) return
        mediaSession = runCatching {
            MediaSession(appContext, "HyloReadAloud").apply {
                setCallback(
                    object : MediaSession.Callback() {
                        override fun onPlay() = resume()
                        override fun onPause() = pause()
                        override fun onStop() = stop()
                        override fun onSkipToNext() = skipNext()
                        override fun onSkipToPrevious() = skipPrevious()
                    },
                    mainHandler,
                )
            }
        }.getOrNull()
    }

    private fun updateMediaSession(
        isPlaying: Boolean,
        isPaused: Boolean,
        title: String?,
    ) {
        val session = mediaSession ?: return
        runCatching {
            if (!isPlaying && !isPaused) {
                session.isActive = false
                session.setPlaybackState(
                    PlaybackState.Builder()
                        .setState(PlaybackState.STATE_STOPPED, 0L, 1.0f)
                        .build(),
                )
                return
            }
            val actions = PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_STOP or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS
            val stateCode = if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
            session.setMetadata(
                MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, title ?: "Hermes reply")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "Hylo Read Aloud")
                    .build(),
            )
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(actions)
                    .setState(stateCode, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1.0f)
                    .build(),
            )
            session.isActive = true
        }
    }

    private fun initializeEngine() {
        var engineAssigned = false
        var deferredInitStatus: Int? = null
        val onInit: (Int) -> Unit = initCallback@{ status ->
            if (!engineAssigned) {
                deferredInitStatus = status
                return@initCallback
            }
            runOnMain {
                if (isReleased) return@runOnMain
                if (status == TextToSpeech.SUCCESS) {
                    isInitialized = true
                    val engine = tts
                    if (engine != null) {
                        configureListener(engine)
                        engine.setLanguage(Locale.getDefault())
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
                    activeRequest = null
                    _state.value = TtsUiState(
                        errorMessage = "Text-to-speech engine is unavailable on this device.",
                    )
                }
            }
        }
        val factory = backendFactory
        val engine = if (factory != null) {
            runCatching { factory(appContext, onInit) }.getOrNull()
        } else {
            runCatching {
                AndroidTextToSpeechBackend(TextToSpeech(appContext) { status -> mainHandler.post { onInit(status) } })
            }.getOrNull()
        }
        if (engine == null) {
            pendingRequest = null
            activeRequest = null
            _state.value = TtsUiState(
                errorMessage = "Text-to-speech engine is unavailable on this device.",
            )
            return
        }
        tts = engine
        engineAssigned = true
        deferredInitStatus?.let(onInit)
    }

    private fun configureListener(engine: LocalTtsBackend) {
        engine.setListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    runOnMain {
                        val prefix = currentTurnPrefix()
                        if (utteranceId == null || !utteranceId.startsWith(prefix)) return@runOnMain
                        val parsedChunk = utteranceId.removePrefix(prefix).toIntOrNull()
                        if (parsedChunk != null) {
                            currentChunkIndex = parsedChunk
                        }
                        _state.update {
                            it.copy(
                                isInitializing = false,
                                isSpeaking = true,
                                isPaused = false,
                                currentChunkIndex = parsedChunk ?: it.currentChunkIndex,
                                errorMessage = null,
                            )
                        }
                    }
                }

                override fun onDone(utteranceId: String?) {
                    runOnMain {
                        if (utteranceId != null && utteranceId == lastChunkUtteranceId) {
                            lastChunkUtteranceId = null
                            activeRequest = null
                            currentChunkIndex = 0
                            effectiveAudioFocus.abandonFocus()
                            updateMediaSession(isPlaying = false, isPaused = false, title = null)
                            _state.update {
                                it.copy(
                                    activeTurnKey = null,
                                    isInitializing = false,
                                    isSpeaking = false,
                                    isPaused = false,
                                    currentChunkIndex = 0,
                                    totalChunks = 0,
                                    activeTitle = null,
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
            activeRequest = null
            currentChunkIndex = 0
            effectiveAudioFocus.abandonFocus()
            updateMediaSession(isPlaying = false, isPaused = false, title = null)
            _state.update {
                it.copy(
                    activeTurnKey = null,
                    isInitializing = false,
                    isSpeaking = false,
                    isPaused = false,
                    currentChunkIndex = 0,
                    totalChunks = 0,
                    activeTitle = null,
                    errorMessage = "Could not play spoken reply.",
                )
            }
        }
    }

    private fun dispatchSpeech(request: PendingSpeechRequest) {
        val engine = tts ?: return
        val startIdx = request.startChunkIndex.coerceIn(0, request.chunks.lastIndex)
        activeRequest = request
        currentChunkIndex = startIdx
        dispatchGeneration++
        val gen = dispatchGeneration

        effectiveAudioFocus.requestFocus { focusChange ->
            runOnMain {
                if (dispatchGeneration == gen) {
                    handleAudioFocusChanged(focusChange)
                }
            }
        }
        ensureMediaSession()

        engine.setSpeechRate(request.speechRate)
        if (request.voiceName != null) {
            engine.selectVoiceByName(request.voiceName)
        }
        val prefix = "hylo_tts_${request.turnKey}_g${gen}_"
        var finalId: String? = null
        var hadFailure = false
        for (index in startIdx..request.chunks.lastIndex) {
            val chunk = request.chunks[index]
            val utteranceId = "$prefix$index"
            val queueMode = if (index == startIdx) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val status = engine.speak(chunk, queueMode, utteranceId)
            if (status != TextToSpeech.SUCCESS) {
                hadFailure = true
                break
            }
            finalId = utteranceId
        }
        if (hadFailure || finalId == null) {
            lastChunkUtteranceId = null
            activeRequest = null
            currentChunkIndex = 0
            engine.stop()
            effectiveAudioFocus.abandonFocus()
            updateMediaSession(isPlaying = false, isPaused = false, title = null)
            _state.value = TtsUiState(
                errorMessage = "Could not play spoken reply.",
            )
            return
        }
        lastChunkUtteranceId = finalId
        _state.value = TtsUiState(
            activeTurnKey = request.turnKey,
            isInitializing = false,
            isSpeaking = true,
            isPaused = false,
            currentChunkIndex = startIdx,
            totalChunks = request.chunks.size,
            activeTitle = request.title,
            errorMessage = null,
        )
        updateMediaSession(isPlaying = true, isPaused = false, title = request.title)
    }

    private fun currentTurnPrefix(): String {
        val activeKey = _state.value.activeTurnKey ?: return "__none__"
        return "hylo_tts_${activeKey}_g${dispatchGeneration}_"
    }

    private fun runOnMain(block: () -> Unit) {
        if (runImmediatelyOnCaller || Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}

private class PlatformTtsAudioFocus(
    context: Context,
) : AudioFocusBackend {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var activeFocusRequest: AudioFocusRequest? = null

    override fun requestFocus(onFocusChange: (Int) -> Unit): Boolean {
        val am = audioManager ?: return false
        return runCatching {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(onFocusChange)
                .build()
            activeFocusRequest = req
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(false)
    }

    override fun abandonFocus() {
        val am = audioManager ?: return
        val req = activeFocusRequest
        activeFocusRequest = null
        if (req != null) {
            runCatching { am.abandonAudioFocusRequest(req) }
        }
    }
}
