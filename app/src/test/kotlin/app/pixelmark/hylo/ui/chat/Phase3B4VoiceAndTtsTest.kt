package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.media.AudioManager
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.theme.HyloExpressiveTheme
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.ui.chat.voice.AudioFocusBackend
import app.pixelmark.hylo.ui.chat.voice.DictationEngine
import app.pixelmark.hylo.ui.chat.voice.DictationMode
import app.pixelmark.hylo.ui.chat.voice.DictationUiState
import app.pixelmark.hylo.ui.chat.voice.SegmentedDictationStateMachine
import app.pixelmark.hylo.ui.chat.voice.SpeechMarkdownSanitizer
import app.pixelmark.hylo.ui.chat.voice.SpeechRecognizerBackend
import app.pixelmark.hylo.ui.chat.voice.TtsEngine
import app.pixelmark.hylo.ui.chat.voice.TtsUiState
import app.pixelmark.hylo.ui.host.ChatSettingsAction
import app.pixelmark.hylo.ui.settings.ChatSettingsSubScreen
import app.pixelmark.hylo.ui.host.HostControlTestTags
import java.io.File
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h800dp")
class Phase3B4VoiceAndTtsTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var engineScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder().enforceCleartextEndpointSecurity(validator).build()
        val refresh = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refresh)
    }

    @After
    fun tearDown() {
        engineScope.cancel()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        server.shutdown()
    }

    @Test
    fun speechMarkdownSanitizer_stripsCodeTablesUrlsFormattingAndLatex_andChunksLongText() {
        val raw = """
            ## Summary
            Check **this** [release guide](https://example.com/docs) and https://foo.bar/raw.
            ![Chart preview](https://example.com/chart.png)
            Inline code `gradlew test` and math ${'$'}E = mc^2${'$'} and ${'$'}${'$'}a + b${'$'}${'$'}.
            | Col A | Col B |
            | --- | --- |
            | 1 | 2 |
            ```kotlin
            println("skip me")
            ```
            MEDIA:/tmp/out.png
            ::blocks{id="deadbeef"}
        """.trimIndent()

        val spoken = SpeechMarkdownSanitizer.sanitizeForSpeech(raw)
        assertFalse(spoken.contains("println"))
        assertFalse(spoken.contains("https://"))
        assertFalse(spoken.contains("Col A"))
        assertFalse(spoken.contains("$$"))
        assertFalse(spoken.contains("MEDIA:"))
        assertFalse(spoken.contains("::blocks"))
        assertFalse(spoken.contains("**"))
        assertTrue(spoken.contains("Summary"))
        assertTrue(spoken.contains("release guide"))
        assertTrue(spoken.contains("Chart preview"))
        assertTrue(spoken.contains("gradlew test"))
        assertTrue(spoken.contains("E = mc^2"))

        assertEquals("Code block.", SpeechMarkdownSanitizer.sanitizeForSpeech("```sh\necho hi\n```"))

        val longSentence = "Sentence one. ".repeat(400)
        val chunks = SpeechMarkdownSanitizer.chunkForTts(longSentence, maxChunkChars = 500)
        assertTrue(chunks.size > 5)
        assertTrue(chunks.all { it.length <= 500 })
    }

    @Test
    fun segmentedDictationStateMachine_supportsPauseResumeUndoLockedRestartFocusLossAndErrors() {
        val recognizer = FakeRecognizerBackend(available = true)
        val focus = FakeAudioFocusBackend()
        val ttsStops = AtomicInteger(0)
        val sm = SegmentedDictationStateMachine(
            recognizer = recognizer,
            audioFocus = focus,
            onListeningStarted = { ttsStops.incrementAndGet() },
        )

        assertEquals(DictationMode.IDLE, sm.state.value.mode)
        sm.startListening(locked = false)
        assertEquals(DictationMode.LISTENING, sm.state.value.mode)
        assertEquals(1, ttsStops.get())
        assertEquals(1, recognizer.startCount)

        sm.onPartialResult("hello world")
        assertEquals("hello world", sm.state.value.combinedText)

        // Pause commits partial text into segment 1.
        sm.pause()
        assertEquals(DictationMode.PAUSED, sm.state.value.mode)
        assertEquals(listOf("hello world"), sm.state.value.committedSegments)
        assertEquals("", sm.state.value.livePartial)

        // Resume starts a fresh cycle preserving segment 1.
        sm.resume()
        assertEquals(DictationMode.LISTENING, sm.state.value.mode)
        assertEquals(2, ttsStops.get())
        sm.onFinalResult("second segment")
        assertEquals(DictationMode.PAUSED, sm.state.value.mode)
        assertEquals(listOf("hello world", "second segment"), sm.state.value.committedSegments)

        // Undo removes last segment cleanly.
        sm.undoLast()
        assertEquals(listOf("hello world"), sm.state.value.committedSegments)

        // Locked mode silently auto-restarts across silence / NO_MATCH errors.
        sm.startListening(locked = true)
        assertEquals(DictationMode.LOCKED_LISTENING, sm.state.value.mode)
        val startsBeforeSilence = recognizer.startCount
        sm.onError(SpeechRecognizer.ERROR_NO_MATCH)
        assertEquals(DictationMode.LOCKED_LISTENING, sm.state.value.mode)
        assertEquals(startsBeforeSilence + 1, recognizer.startCount)
        assertEquals(listOf("hello world"), sm.state.value.committedSegments)

        // Audio focus loss pauses without losing accumulated segments.
        sm.onAudioFocusChanged(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertEquals(DictationMode.PAUSED, sm.state.value.mode)
        assertEquals(listOf("hello world"), sm.state.value.committedSegments)

        // Network error keeps prior segments intact.
        sm.resume()
        sm.onError(SpeechRecognizer.ERROR_NETWORK)
        assertEquals(DictationMode.PAUSED, sm.state.value.mode)
        assertEquals(listOf("hello world"), sm.state.value.committedSegments)
        assertNotNull(sm.state.value.errorMessage)

        val result = sm.finishAndTakeText()
        assertEquals("hello world", result)
        assertEquals(DictationMode.IDLE, sm.state.value.mode)
    }

    @Test
    fun segmentedDictationStateMachine_degradesGracefullyWhenRecognitionServiceUnavailable() {
        val recognizer = FakeRecognizerBackend(available = false)
        val focus = FakeAudioFocusBackend()
        val sm = SegmentedDictationStateMachine(recognizer = recognizer, audioFocus = focus)

        sm.startListening(locked = false)
        assertFalse(sm.state.value.isAvailable)
        assertEquals(DictationMode.IDLE, sm.state.value.mode)
        assertNotNull(sm.state.value.errorMessage)
        assertEquals(0, recognizer.startCount)
    }

    @Test
    fun manifest_declaresRecordAudioAndQueriesForTtsAndRecognitionService() {
        val appDir = locateAppModuleDir()
        val mainManifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        assertTrue(mainManifest.contains("android.permission.RECORD_AUDIO"))
        assertTrue(mainManifest.contains("android.intent.action.TTS_SERVICE"))
        assertTrue(mainManifest.contains("android.speech.RecognitionService"))
        assertFalse(mainManifest.contains("FOREGROUND_SERVICE"))
    }

    @Test
    fun chatThread_readAloudAndVoiceDictationBarInsertPreservingExistingDraft_andStopsTts() {
        val fakeTts = FakeTtsEngine()
        val fakeRecognizer = FakeRecognizerBackend(available = true)
        val fakeFocus = FakeAudioFocusBackend()
        val fakeDictation = SegmentedDictationStateMachine(
            recognizer = fakeRecognizer,
            audioFocus = fakeFocus,
            onListeningStarted = { fakeTts.stop() },
        )
        val drafts = mutableListOf<String>()
        val genUiRepo = GenUiBoardRepository(restClient = restClient, scope = engineScope)
        val genUiRegistry = GenUiLivingBoardRegistry()

        composeTestRule.setContent {
            var draftText by remember { mutableStateOf("") }
            HyloExpressiveTheme {
                ChatThreadScreen(
                    uiState = ChatThreadUiState(
                        machineId = "m-1",
                        profileName = "coder",
                        activeSessionId = "sess-v1",
                        storedSessionId = "sess-v1",
                        sessionTitle = "Voice Test",
                        agentDisplayName = "Coder",
                        draftText = draftText,
                        timeline = listOf(
                            TimelineItem.AssistantTurn(
                                itemKey = "turn-1",
                                turnId = "t-1",
                                parts = listOf(
                                    AssistantTurnPart.ProseSegment(
                                        partId = "p-1",
                                        segmentIndex = 0,
                                        rawText = "Hello from Hylo voice!",
                                    ),
                                ),
                            ),
                        ),
                    ),
                    genUiRepository = genUiRepo,
                    genUiLivingRegistry = genUiRegistry,
                    isExpandedWidth = false,
                    showBackButton = true,
                    ttsEngineOverride = fakeTts,
                    dictationEngineOverride = fakeDictation,
                    onNavigateBack = {},
                    onDraftChanged = {
                        draftText = it
                        drafts += it
                    },
                    onSendPrompt = { _, _ -> },
                    onRetryOutbox = {},
                    onStopTurn = {},
                    onSteerTurn = {},
                    onUndoLastTurn = {},
                    onLoadOlderTranscript = {},
                    onSteerQueuedAdmission = {},
                    onReplaceQueuedAdmission = { _, _ -> },
                    onResumeHeldQueue = {},
                    onAttachPhotos = {},
                    onRemoveAttachment = {},
                    onRenameSession = {},
                    onArchiveSession = {},
                    onDeleteSession = {},
                    onOpenAgentSwitcher = {},
                    onRespondApproval = { _, _ -> },
                    onRespondClarify = { _, _ -> },
                    onRespondSecret = { _, _ -> },
                    onRejectSecret = {},
                )
            }
        }

        // Start read aloud on the completed assistant turn.
        composeTestRule.onNodeWithTag("${ChatTestTags.CHAT_READ_ALOUD_PREFIX}turn-1")
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, fakeTts.speakCalls)
        assertTrue(fakeTts.state.value.isSpeaking)

        // Tap mic trigger in the trailing slot -> stops TTS and opens dictation bar.
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_VOICE_MIC_BUTTON)
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        assertFalse("Dictation start must stop active TTS playback", fakeTts.state.value.isSpeaking)
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_VOICE_DICTATION_BAR).assertIsDisplayed()

        // Insert dictated segment into composer.
        fakeDictation.onFinalResult("dictated prompt")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(ChatTestTags.CHAT_VOICE_INSERT_BUTTON).performClick()
        composeTestRule.waitForIdle()
        assertTrue(drafts.contains("dictated prompt"))
    }

    @Test
    fun chatSettingsSubScreen_rendersAndDispatchesVoiceSettings() {
        val actions = mutableListOf<ChatSettingsAction>()
        composeTestRule.setContent {
            var rate by remember { mutableStateOf(1.0f) }
            var autoStop by remember { mutableStateOf(true) }
            HyloExpressiveTheme(animatePaletteTransition = false) {
                ChatSettingsSubScreen(
                    preferences = UserPreferences(
                        ttsSpeechRate = rate,
                        ttsAutoStopOnDictation = autoStop,
                    ),
                    onAction = { action ->
                        actions += action
                        when (action) {
                            is ChatSettingsAction.SetTtsSpeechRate -> rate = action.rate
                            is ChatSettingsAction.SetTtsAutoStopOnDictation -> autoStop = action.enabled
                            else -> Unit
                        }
                    },
                    onBack = {},
                    calmerMotion = true,
                    categoryBackEdge = 0,
                    categoryBackProgress = 0f,
                )
            }
        }

        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag("${HostControlTestTags.CHAT_VOICE_RATE_PREFIX}1.25x"))
        composeTestRule.onNodeWithTag("${HostControlTestTags.CHAT_VOICE_RATE_PREFIX}1.25x").performClick()
        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_SETTINGS_SCREEN)
            .performScrollToNode(hasTestTag(HostControlTestTags.CHAT_VOICE_AUTO_STOP_SWITCH))
        composeTestRule.onNodeWithTag(HostControlTestTags.CHAT_VOICE_AUTO_STOP_SWITCH).performClick()
        composeTestRule.waitForIdle()

        assertTrue(actions.contains(ChatSettingsAction.SetTtsSpeechRate(1.25f)))
        assertTrue(actions.contains(ChatSettingsAction.SetTtsAutoStopOnDictation(false)))
    }

    @Test
    fun speechMarkdownSanitizer_stripsBlocksDirectiveAndUsesIcuSafeBraces() {
        val raw = """
            Intro paragraph.
            ::blocks{id="chart-1"}
            Outro paragraph.
        """.trimIndent()
        assertEquals("Intro paragraph. Outro paragraph.", SpeechMarkdownSanitizer.sanitizeForSpeech(raw))

        val regexFields = SpeechMarkdownSanitizer::class.java.declaredFields.filter {
            Regex::class.java.isAssignableFrom(it.type)
        }
        assertTrue("Expected Regex fields on SpeechMarkdownSanitizer", regexFields.isNotEmpty())
        val quantifierPrefix = Regex("""^\{\d+(?:,\d*)?\}""")
        for (field in regexFields) {
            field.isAccessible = true
            val pattern = (field.get(SpeechMarkdownSanitizer) as Regex).pattern
            var i = 0
            var inCharClass = false
            while (i < pattern.length) {
                val c = pattern[i]
                if (c == '\\') {
                    i += 2
                    continue
                }
                if (inCharClass) {
                    if (c == ']') inCharClass = false
                    i++
                    continue
                }
                if (c == '[') {
                    inCharClass = true
                    i++
                    continue
                }
                if (c == '{') {
                    val match = quantifierPrefix.find(pattern.substring(i))
                    assertTrue(
                        "Unescaped '{' in SpeechMarkdownSanitizer.${field.name} at index $i: $pattern",
                        match != null,
                    )
                    i += match!!.value.length
                    continue
                }
                assertTrue(
                    "Unescaped '}' in SpeechMarkdownSanitizer.${field.name} at index $i: $pattern",
                    c != '}',
                )
                i++
            }
        }
    }

    private class FakeRecognizerBackend(private val available: Boolean) : SpeechRecognizerBackend {
        var startCount = 0
        override fun isAvailable(): Boolean = available
        override fun startListening() {
            startCount++
        }
        override fun stopListening() = Unit
        override fun cancel() = Unit
        override fun destroy() = Unit
    }

    private class FakeAudioFocusBackend : AudioFocusBackend {
        override fun requestFocus(onFocusChange: (Int) -> Unit): Boolean = true
        override fun abandonFocus() = Unit
    }

    private class FakeTtsEngine : TtsEngine {
        private val _state = MutableStateFlow(TtsUiState())
        override val state: StateFlow<TtsUiState> = _state.asStateFlow()
        var speakCalls = 0
        override fun speak(turnKey: String, rawMarkdown: String, speechRate: Float, voiceName: String?) {
            speakCalls++
            _state.value = TtsUiState(activeTurnKey = turnKey, isSpeaking = true)
        }
        override fun stop() {
            _state.value = TtsUiState()
        }
        override fun release() {
            _state.value = TtsUiState()
        }
    }

    @Test
    fun speechMarkdownSanitizer_summarizesTablesAndHumanizesLatex() {
        val md = """
            Intro line.
            | Region | p99 |
            | --- | --- |
            | us-east-1 | 36 ms |
            | eu-central-1 | 41 ms |
            Formula: ${'$'}\frac{a}{b} + \sqrt{x} \leq \pi${'$'}.
        """.trimIndent()
        val spoken = SpeechMarkdownSanitizer.sanitizeForSpeech(md)
        assertTrue("Expected table summary in: $spoken", spoken.contains("Table with 2 rows."))
        assertFalse(spoken.contains("us-east-1"))
        assertTrue("Expected humanized fraction in: $spoken", spoken.contains("a over b"))
        assertTrue("Expected humanized sqrt in: $spoken", spoken.contains("square root of x"))
        assertTrue("Expected humanized inequality in: $spoken", spoken.contains("less than or equal to"))
        assertTrue("Expected humanized Greek symbol in: $spoken", spoken.contains("pi"))
    }

    @Test
    fun localTtsController_supportsChunkPauseResumeSkipAndAudioFocusTransientPause() {
        val focusCallbacks = mutableListOf<(Int) -> Unit>()
        var focusRequests = 0
        var focusAbandons = 0
        val fakeFocus = object : AudioFocusBackend {
            override fun requestFocus(onFocusChange: (Int) -> Unit): Boolean {
                focusRequests++
                focusCallbacks += onFocusChange
                return true
            }
            override fun abandonFocus() {
                focusAbandons++
            }
        }
        var progressListener: android.speech.tts.UtteranceProgressListener? = null
        val spokenUtterances = mutableListOf<Pair<String, String>>()
        val fakeBackend = object : app.pixelmark.hylo.ui.chat.voice.LocalTtsBackend {
            override fun setSpeechRate(rate: Float) = Unit
            override fun selectVoiceByName(voiceName: String) = Unit
            override fun setLanguage(locale: java.util.Locale) = Unit
            override fun setListener(listener: android.speech.tts.UtteranceProgressListener) {
                progressListener = listener
            }
            override fun speak(text: String, queueMode: Int, utteranceId: String): Int {
                spokenUtterances += utteranceId to text
                return android.speech.tts.TextToSpeech.SUCCESS
            }
            override fun stop() = Unit
            override fun shutdown() = Unit
        }
        val controller = app.pixelmark.hylo.ui.chat.voice.HyloLocalTtsController(
            context = context,
            audioFocus = fakeFocus,
            enablePlatformMediaSession = false,
            backendFactory = { _, onInit ->
                onInit(android.speech.tts.TextToSpeech.SUCCESS)
                fakeBackend
            },
            runImmediatelyOnCaller = true,
        )
        val longText = buildString {
            repeat(120) { idx ->
                append("Sentence number $idx has enough words to span multiple speech chunks cleanly. ")
            }
        }
        controller.speakWithTitle("turn-42", longText, title = "Release Summary")
        assertTrue(controller.state.value.isSpeaking)
        assertTrue(controller.state.value.totalChunks >= 2)
        assertEquals(0, controller.state.value.currentChunkIndex)
        assertEquals(1, focusRequests)

        controller.skipNext()
        assertEquals(1, controller.state.value.currentChunkIndex)

        controller.pause()
        assertTrue(controller.state.value.isPaused)
        assertFalse(controller.state.value.isSpeaking)
        assertEquals(1, controller.state.value.currentChunkIndex)
        assertTrue(focusAbandons >= 1)

        controller.resume()
        assertTrue(controller.state.value.isSpeaking)
        assertFalse(controller.state.value.isPaused)
        assertEquals(1, controller.state.value.currentChunkIndex)

        // Transient audio focus loss pauses playback while keeping current chunk.
        focusCallbacks.last().invoke(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertTrue(controller.state.value.isPaused)
        assertEquals(1, controller.state.value.currentChunkIndex)

        controller.skipPrevious()
        assertEquals(0, controller.state.value.currentChunkIndex)

        controller.stop()
        assertFalse(controller.state.value.isSpeaking)
        assertFalse(controller.state.value.isPaused)
        assertEquals(null, controller.state.value.activeTurnKey)
    }

    private fun locateAppModuleDir(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            if (File(dir, "app/src/main/AndroidManifest.xml").isFile) return File(dir, "app")
            if (File(dir, "src/main/AndroidManifest.xml").isFile && dir.name == "app") return dir
            dir = dir.parentFile
        }
        error("Could not locate :app module directory")
    }
}
