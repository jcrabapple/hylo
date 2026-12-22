package app.pixelmark.hylo.ui.chat.voice

import android.media.AudioManager
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class DictationMode {
    IDLE,
    LISTENING,
    PAUSED,
    LOCKED_LISTENING,
}

data class DictationUiState(
    val mode: DictationMode = DictationMode.IDLE,
    val committedSegments: List<String> = emptyList(),
    val livePartial: String = "",
    val rmsDb: Float = 0f,
    val isAvailable: Boolean = true,
    val errorMessage: String? = null,
    val backend: VoiceBackend = VoiceBackend.ON_DEVICE,
) {
    val combinedText: String
        get() = buildList {
            addAll(committedSegments.map { it.trim() }.filter { it.isNotEmpty() })
            livePartial.trim().takeIf { it.isNotEmpty() }?.let { add(it) }
        }.joinToString(" ")

    val isActive: Boolean
        get() = mode != DictationMode.IDLE

    val isListening: Boolean
        get() = mode == DictationMode.LISTENING || mode == DictationMode.LOCKED_LISTENING

    val canUndo: Boolean
        get() = livePartial.isNotBlank() || committedSegments.isNotEmpty()
}

/**
 * Abstraction for voice dictation so Hermes gateway `/api/audio/transcribe-stream` can plug in
 * alongside Android's on-device `SpeechRecognizer`.
 */
interface DictationEngine {
    val state: StateFlow<DictationUiState>

    fun startListening(locked: Boolean = false)

    fun setLocked(locked: Boolean)

    fun pause()

    fun resume()

    fun togglePauseResume()

    fun undoLast()

    fun cancel()

    fun finishAndTakeText(): String

    fun release()
}

interface SpeechRecognizerBackend {
    fun isAvailable(): Boolean
    fun startListening()
    fun stopListening()
    fun cancel()
    fun destroy()
}

interface AudioFocusBackend {
    fun requestFocus(onFocusChange: (Int) -> Unit): Boolean
    fun abandonFocus()
}

/**
 * Pure deterministic segmented dictation state machine separating Android platform threading from
 * pause/resume, undo, locked auto-restart, and audio-focus-loss invariants.
 */
class SegmentedDictationStateMachine(
    private val recognizer: SpeechRecognizerBackend,
    private val audioFocus: AudioFocusBackend,
    private val onListeningStarted: () -> Unit = {},
) : DictationEngine {

    private val _state = MutableStateFlow(
        DictationUiState(isAvailable = recognizer.isAvailable()),
    )
    override val state: StateFlow<DictationUiState> = _state.asStateFlow()

    private var resumeLocked: Boolean = false

    override fun startListening(locked: Boolean) {
        if (!recognizer.isAvailable()) {
            _state.update {
                it.copy(
                    mode = DictationMode.IDLE,
                    isAvailable = false,
                    errorMessage = UNAVAILABLE_MESSAGE,
                )
            }
            return
        }
        resumeLocked = locked
        val granted = audioFocus.requestFocus(::onAudioFocusChanged)
        if (!granted) {
            _state.update {
                it.copy(
                    mode = DictationMode.PAUSED,
                    errorMessage = "Audio focus unavailable. Tap Resume when ready.",
                )
            }
            return
        }
        onListeningStarted()
        _state.update {
            it.copy(
                mode = if (locked) DictationMode.LOCKED_LISTENING else DictationMode.LISTENING,
                isAvailable = true,
                errorMessage = null,
            )
        }
        recognizer.startListening()
    }

    override fun setLocked(locked: Boolean) {
        val current = _state.value
        if (!current.isActive) return
        resumeLocked = locked
        if (current.isListening) {
            _state.update {
                it.copy(
                    mode = if (locked) DictationMode.LOCKED_LISTENING else DictationMode.LISTENING,
                )
            }
        }
    }

    override fun pause() {
        val current = _state.value
        if (current.mode == DictationMode.IDLE || current.mode == DictationMode.PAUSED) return
        resumeLocked = current.mode == DictationMode.LOCKED_LISTENING
        recognizer.stopListening()
        audioFocus.abandonFocus()
        val committed = appendSegment(current.committedSegments, current.livePartial)
        _state.update {
            it.copy(
                mode = DictationMode.PAUSED,
                committedSegments = committed,
                livePartial = "",
                rmsDb = 0f,
            )
        }
    }

    override fun resume() {
        if (!recognizer.isAvailable()) {
            _state.update {
                it.copy(
                    mode = DictationMode.PAUSED,
                    isAvailable = false,
                    errorMessage = UNAVAILABLE_MESSAGE,
                )
            }
            return
        }
        val granted = audioFocus.requestFocus(::onAudioFocusChanged)
        if (!granted) {
            _state.update {
                it.copy(
                    mode = DictationMode.PAUSED,
                    errorMessage = "Audio focus unavailable. Tap Resume when ready.",
                )
            }
            return
        }
        onListeningStarted()
        _state.update {
            it.copy(
                mode = if (resumeLocked) DictationMode.LOCKED_LISTENING else DictationMode.LISTENING,
                isAvailable = true,
                errorMessage = null,
            )
        }
        recognizer.startListening()
    }

    override fun togglePauseResume() {
        when (_state.value.mode) {
            DictationMode.LISTENING, DictationMode.LOCKED_LISTENING -> pause()
            DictationMode.PAUSED -> resume()
            DictationMode.IDLE -> startListening(locked = false)
        }
    }

    override fun undoLast() {
        _state.update { current ->
            when {
                current.livePartial.isNotBlank() -> current.copy(livePartial = "", errorMessage = null)
                current.committedSegments.isNotEmpty() -> current.copy(
                    committedSegments = current.committedSegments.dropLast(1),
                    errorMessage = null,
                )
                else -> current
            }
        }
    }

    override fun cancel() {
        recognizer.cancel()
        audioFocus.abandonFocus()
        resumeLocked = false
        _state.value = DictationUiState(isAvailable = recognizer.isAvailable())
    }

    override fun finishAndTakeText(): String {
        val current = _state.value
        val result = current.combinedText
        recognizer.stopListening()
        audioFocus.abandonFocus()
        resumeLocked = false
        _state.value = DictationUiState(isAvailable = recognizer.isAvailable())
        return result
    }

    override fun release() {
        recognizer.cancel()
        recognizer.destroy()
        audioFocus.abandonFocus()
        resumeLocked = false
        _state.value = DictationUiState(isAvailable = recognizer.isAvailable())
    }

    fun onPartialResult(text: String) {
        val current = _state.value
        if (!current.isListening) return
        val clean = text.trim()
        if (clean.isNotEmpty()) {
            _state.update { it.copy(livePartial = clean, errorMessage = null) }
        }
    }

    fun onFinalResult(text: String) {
        val current = _state.value
        if (!current.isListening) return
        val candidate = text.trim().ifEmpty { current.livePartial.trim() }
        val updatedSegments = appendSegment(current.committedSegments, candidate)
        if (current.mode == DictationMode.LOCKED_LISTENING && recognizer.isAvailable()) {
            _state.update {
                it.copy(
                    committedSegments = updatedSegments,
                    livePartial = "",
                    rmsDb = 0f,
                    errorMessage = null,
                )
            }
            recognizer.startListening()
        } else {
            audioFocus.abandonFocus()
            _state.update {
                it.copy(
                    mode = DictationMode.PAUSED,
                    committedSegments = updatedSegments,
                    livePartial = "",
                    rmsDb = 0f,
                    errorMessage = null,
                )
            }
        }
    }

    fun onRmsChanged(rmsDb: Float) {
        if (!_state.value.isListening) return
        _state.update { it.copy(rmsDb = rmsDb.coerceAtLeast(0f)) }
    }

    fun onError(errorCode: Int, message: String? = null) {
        val current = _state.value
        if (!current.isListening) return
        val isSilenceError = errorCode == SpeechRecognizer.ERROR_NO_MATCH ||
            errorCode == SpeechRecognizer.ERROR_SPEECH_TIMEOUT
        if (current.mode == DictationMode.LOCKED_LISTENING && isSilenceError && recognizer.isAvailable()) {
            // Preserve any partial text before silently restarting the locked listening cycle.
            val committed = appendSegment(current.committedSegments, current.livePartial)
            _state.update {
                it.copy(
                    committedSegments = committed,
                    livePartial = "",
                    rmsDb = 0f,
                )
            }
            recognizer.startListening()
            return
        }
        audioFocus.abandonFocus()
        val committed = appendSegment(current.committedSegments, current.livePartial)
        val userMessage = message ?: when (errorCode) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
            -> "No speech detected. Tap Resume to keep dictating."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                "Microphone permission is required for dictation."
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            -> "Speech service could not reach the network."
            else -> "Dictation paused. Your text is safe."
        }
        _state.update {
            it.copy(
                mode = DictationMode.PAUSED,
                committedSegments = committed,
                livePartial = "",
                rmsDb = 0f,
                errorMessage = userMessage,
            )
        }
    }

    fun onAudioFocusChanged(focusChange: Int) {
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> {
                if (_state.value.isListening) {
                    pause()
                    _state.update {
                        it.copy(errorMessage = "Dictation paused for another audio app.")
                    }
                }
            }
        }
    }

    companion object {
        const val UNAVAILABLE_MESSAGE: String =
            "Speech recognition isn't available on this device."

        private fun appendSegment(
            existing: List<String>,
            raw: String,
        ): List<String> {
            val clean = raw.trim()
            return if (clean.isEmpty()) existing else existing + clean
        }
    }
}
