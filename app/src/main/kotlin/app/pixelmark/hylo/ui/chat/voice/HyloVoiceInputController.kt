package app.pixelmark.hylo.ui.chat.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Main-thread Android `SpeechRecognizer` implementation of [DictationEngine] with explicit
 * `AudioFocusRequest` handling and graceful degradation on devices lacking a `RecognitionService`.
 */
class HyloVoiceInputController(
    context: Context,
    private val onListeningStarted: () -> Unit = {},
) : DictationEngine {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager: AudioManager? =
        appContext.getSystemService(AudioManager::class.java)

    private var speechRecognizer: SpeechRecognizer? = null
    private var activeFocusRequest: AudioFocusRequest? = null
    private var isReleased = false

    private val recognizerBackend: SpeechRecognizerBackend = object : SpeechRecognizerBackend {
        override fun isAvailable(): Boolean = runCatching {
            SpeechRecognizer.isRecognitionAvailable(appContext)
        }.getOrDefault(false)

        override fun startListening() {
            if (isReleased) return
            val recognizer = ensureRecognizer() ?: run {
                stateMachine.onError(
                    SpeechRecognizer.ERROR_CLIENT,
                    SegmentedDictationStateMachine.UNAVAILABLE_MESSAGE,
                )
                return
            }
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            runCatching { recognizer.startListening(intent) }
                .onFailure {
                    stateMachine.onError(
                        SpeechRecognizer.ERROR_CLIENT,
                        "Unable to start speech recognition.",
                    )
                }
        }

        override fun stopListening() {
            runCatching { speechRecognizer?.stopListening() }
        }

        override fun cancel() {
            runCatching { speechRecognizer?.cancel() }
        }

        override fun destroy() {
            val instance = speechRecognizer
            speechRecognizer = null
            runCatching { instance?.destroy() }
        }
    }

    private val audioFocusBackend: AudioFocusBackend = object : AudioFocusBackend {
        override fun requestFocus(onFocusChange: (Int) -> Unit): Boolean {
            val am = audioManager ?: return true
            abandonFocus()
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener(
                    { change -> runOnMain { onFocusChange(change) } },
                    mainHandler,
                )
                .build()
            activeFocusRequest = req
            return runCatching {
                am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }.getOrDefault(false)
        }

        override fun abandonFocus() {
            val req = activeFocusRequest ?: return
            activeFocusRequest = null
            runCatching { audioManager?.abandonAudioFocusRequest(req) }
        }
    }

    private val stateMachine: SegmentedDictationStateMachine = SegmentedDictationStateMachine(
        recognizer = recognizerBackend,
        audioFocus = audioFocusBackend,
        onListeningStarted = onListeningStarted,
    )

    override val state: StateFlow<DictationUiState> = stateMachine.state

    override fun startListening(locked: Boolean) = runOnMain {
        if (!isReleased) stateMachine.startListening(locked)
    }

    override fun setLocked(locked: Boolean) = runOnMain {
        if (!isReleased) stateMachine.setLocked(locked)
    }

    override fun pause() = runOnMain {
        if (!isReleased) stateMachine.pause()
    }

    override fun resume() = runOnMain {
        if (!isReleased) stateMachine.resume()
    }

    override fun togglePauseResume() = runOnMain {
        if (!isReleased) stateMachine.togglePauseResume()
    }

    override fun undoLast() = runOnMain {
        if (!isReleased) stateMachine.undoLast()
    }

    override fun cancel() = runOnMain {
        stateMachine.cancel()
    }

    override fun finishAndTakeText(): String = stateMachine.finishAndTakeText()

    override fun release() = runOnMain {
        isReleased = true
        stateMachine.release()
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        speechRecognizer?.let { return it }
        if (!recognizerBackend.isAvailable()) return null
        val created = runCatching {
            SpeechRecognizer.createSpeechRecognizer(appContext)
        }.getOrNull() ?: return null
        created.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) {
                    runOnMain { stateMachine.onRmsChanged(rmsdB) }
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onError(error: Int) {
                    runOnMain { stateMachine.onError(error) }
                }

                override fun onResults(results: Bundle?) {
                    val best = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    runOnMain { stateMachine.onFinalResult(best) }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val best = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    runOnMain { stateMachine.onPartialResult(best) }
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            },
        )
        speechRecognizer = created
        return created
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
