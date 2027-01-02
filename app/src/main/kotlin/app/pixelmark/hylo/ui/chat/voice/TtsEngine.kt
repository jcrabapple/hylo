package app.pixelmark.hylo.ui.chat.voice

import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.StateFlow

enum class VoiceBackend(val label: String) {
    ON_DEVICE("On this phone"),
    HERMES("Hermes"),
}

data class TtsUiState(
    val activeTurnKey: String? = null,
    val isInitializing: Boolean = false,
    val isSpeaking: Boolean = false,
    val isPaused: Boolean = false,
    val currentChunkIndex: Int = 0,
    val totalChunks: Int = 0,
    val activeTitle: String? = null,
    val errorMessage: String? = null,
    val backend: VoiceBackend = VoiceBackend.ON_DEVICE,
)

/**
 * App-scoped read-aloud engine provided by `MainActivity` so playback continues smoothly across
 * screen locks and navigation away from the active chat thread.
 */
val LocalHyloTtsEngine = staticCompositionLocalOf<TtsEngine?> { null }

/**
 * Abstraction for per-reply spoken playback so Hermes gateway `/api/audio/speak-stream` can plug
 * in as an alternate backend alongside Android's on-device `TextToSpeech`.
 */
interface TtsEngine {
    val state: StateFlow<TtsUiState>

    fun speak(
        turnKey: String,
        rawMarkdown: String,
        speechRate: Float = 1.0f,
        voiceName: String? = null,
    )

    fun speakWithTitle(
        turnKey: String,
        rawMarkdown: String,
        speechRate: Float = 1.0f,
        voiceName: String? = null,
        title: String? = null,
    ) {
        speak(turnKey, rawMarkdown, speechRate, voiceName)
    }

    fun pause() {}

    fun resume() {}

    fun skipNext() {}

    fun skipPrevious() {}

    fun stop()

    fun release()
}
