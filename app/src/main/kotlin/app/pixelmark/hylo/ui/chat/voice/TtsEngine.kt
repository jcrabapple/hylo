package app.pixelmark.hylo.ui.chat.voice

import kotlinx.coroutines.flow.StateFlow

enum class VoiceBackend(val label: String) {
    ON_DEVICE("On this phone"),
    HERMES("Hermes"),
}

data class TtsUiState(
    val activeTurnKey: String? = null,
    val isInitializing: Boolean = false,
    val isSpeaking: Boolean = false,
    val errorMessage: String? = null,
    val backend: VoiceBackend = VoiceBackend.ON_DEVICE,
)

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

    fun stop()

    fun release()
}
