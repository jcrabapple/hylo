package app.pixelmark.hylo.ui.chat

import android.content.Context
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.entity.SessionTranscriptCacheEntity
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.network.enforceCleartextEndpointSecurity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalSessionListRow
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HERMES_GATEWAY_SUBPROTOCOL
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.net.InetAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatsHubLocalSearchTest {

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var collectorScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private val viewModels = mutableListOf<ChatsHubViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder()
            .enforceCleartextEndpointSecurity(validator)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
            initialBackoffMs = 25L,
            maxBackoffMs = 50L,
            jitterFactorProvider = { 0.0 },
        )

        runBlocking {
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-offline",
                    displayName = "Offline Host",
                    baseUrl = "http://127.0.0.1:9",
                    authKind = AuthKind.NATIVE_PKCE,
                    authProviderName = "nous",
                    allowPrivateCleartext = true,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                ),
            )
            database.agentProfileDao().upsert(
                AgentProfileEntity(
                    machineId = "m-offline",
                    profileName = "default",
                    displayName = "Hermes",
                    description = "",
                    modelName = "",
                    providerName = "",
                    seedColorArgb = 0xFF6750A4.toInt(),
                    shapeId = "cookie",
                    isActiveOnHost = true,
                    updatedAtEpochMs = 1_000L,
                ),
            )
        }
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        collectorScope.cancel()
        sessionEngine.disconnect()
        engineScope.cancel()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        database.close()
    }

    private fun awaitCondition(description: String, timeoutMs: Long = 5_000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(25L))
            if (predicate()) return
            Thread.sleep(20L)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        if (!predicate()) {
            throw AssertionError("Timed out waiting for: $description")
        }
    }

    private fun createViewModel(): ChatsHubViewModel {
        val vm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
            sessionTranscriptCacheDao = database.sessionTranscriptCacheDao(),
        )
        viewModels += vm
        collectorScope.launch { vm.uiState.collect() }
        return vm
    }

    @Test
    fun offlineSearch_matchesArchivedSessionsAndCachedTranscriptSnippetsIncludingReasoningAndTools() = runBlocking {
        val activeSession = SessionSummaryEntity.fromCanonicalListRow(
            machineId = "m-offline",
            profileName = "default",
            row = CanonicalSessionListRow(
                sessionId = "sess-active",
                title = "Routine Check",
                preview = "General maintenance",
                lastReply = "Done",
                model = "claude-opus-4-7",
                messageCount = 4,
                running = false,
                pinned = false,
                lastActiveAt = 2_000.0,
            ),
            updatedAtEpochMs = 2_000_000L,
        )
        val archivedSession = SessionSummaryEntity.fromCanonicalListRow(
            machineId = "m-offline",
            profileName = "default",
            row = CanonicalSessionListRow(
                sessionId = "sess-archived",
                title = "Old Infra Thread",
                preview = "Wrap up notes",
                lastReply = "Archived",
                model = "claude-opus-4-7",
                messageCount = 6,
                running = false,
                pinned = false,
                lastActiveAt = 1_000.0,
            ),
            updatedAtEpochMs = 1_000_000L,
        ).copy(isArchived = true)

        database.sessionSummaryDao().upsertAll(listOf(activeSession, archivedSession))
        database.sessionTranscriptCacheDao().upsert(
            SessionTranscriptCacheEntity.fromRows(
                machineId = "m-offline",
                profileName = "default",
                sessionId = "sess-active",
                rows = listOf(
                    StoredTranscriptRow(
                        role = "assistant",
                        reasoning = "Checking the ephemeral_canary_token before rollout.",
                    ),
                    StoredTranscriptRow(
                        role = "tool",
                        name = "shell",
                        content = JsonObject(
                            mapOf(
                                "stdout" to JsonPrimitive("kubectl rollout status deployment/payments-api"),
                            ),
                        ),
                    ),
                ),
                cachedAtEpochMs = 2_000L,
            ),
        )
        database.sessionTranscriptCacheDao().upsert(
            SessionTranscriptCacheEntity.fromRows(
                machineId = "m-offline",
                profileName = "default",
                sessionId = "sess-archived",
                rows = listOf(
                    StoredTranscriptRow(
                        role = "user",
                        text = "Remember to rotate the wireguard_bastion certificate next quarter.",
                    ),
                ),
                cachedAtEpochMs = 1_000L,
            ),
        )

        val vm = createViewModel()

        // Empty query keeps active and archived separated when showArchivedSessions == false.
        awaitCondition("initial active roster excludes archived") {
            vm.uiState.value.sessions.map { it.sessionId } == listOf("sess-active")
        }

        // Offline search finds archived thread by cached message text and exposes local snippet.
        vm.onSearchQueryChanged("wireguard_bastion")
        awaitCondition("archived session matched offline with snippet") {
            val state = vm.uiState.value
            val key = chatsSessionCompositeKey("default", "sess-archived")
            state.sessions.map { it.sessionId } == listOf("sess-archived") &&
                state.searchSnippetsByKey[key]?.contains("wireguard_bastion") == true
        }

        // Offline search finds cached reasoning match.
        vm.onSearchQueryChanged("ephemeral_canary_token")
        awaitCondition("reasoning matched offline with snippet") {
            val state = vm.uiState.value
            val key = chatsSessionCompositeKey("default", "sess-active")
            state.sessions.map { it.sessionId } == listOf("sess-active") &&
                state.searchSnippetsByKey[key]?.contains("ephemeral_canary_token") == true
        }

        // Offline search finds cached tool output content match.
        vm.onSearchQueryChanged("payments-api")
        awaitCondition("tool output matched offline with snippet") {
            val state = vm.uiState.value
            val key = chatsSessionCompositeKey("default", "sess-active")
            state.sessions.map { it.sessionId } == listOf("sess-active") &&
                state.searchSnippetsByKey[key]?.contains("payments-api") == true
        }

        // Clearing search returns to active-only roster without archived sessions or snippets.
        vm.clearSearchQuery()
        awaitCondition("clearing query restores active-only roster") {
            val state = vm.uiState.value
            state.sessions.map { it.sessionId } == listOf("sess-active") &&
                state.searchSnippetsByKey.isEmpty()
        }
    }

    @Test
    fun extractLocalTranscriptSearchMatches_ignoresMalformedJsonAndJsonKeyNames() {
        val malformed = SessionTranscriptCacheEntity(
            machineId = "m-offline",
            profileName = "default",
            sessionId = "sess-bad",
            rowsJson = "{not valid json containing row_kind and secret_needle",
            cachedAtEpochMs = 1_000L,
            lastAccessedAtEpochMs = 1_000L,
        )
        val valid = SessionTranscriptCacheEntity.fromRows(
            machineId = "m-offline",
            profileName = "default",
            sessionId = "sess-good",
            rows = listOf(
                StoredTranscriptRow(
                    rowKind = "message",
                    role = "assistant",
                    content = JsonArray(
                        listOf(
                            JsonObject(
                                mapOf(
                                    "type" to JsonPrimitive("text"),
                                    "text" to JsonPrimitive("Actual body text with alpha_signal."),
                                ),
                            ),
                        ),
                    ),
                ),
            ),
            cachedAtEpochMs = 2_000L,
        )

        // JSON key name "row_kind" must NOT produce false positives.
        val (keyHits, keySnippets) = extractLocalTranscriptSearchMatches(listOf(malformed, valid), "row_kind")
        assertTrue(keyHits.isEmpty())
        assertTrue(keySnippets.isEmpty())

        // Malformed payload must NOT match even though raw rowsJson contains "secret_needle".
        val (badHits, _) = extractLocalTranscriptSearchMatches(listOf(malformed), "secret_needle")
        assertTrue(badHits.isEmpty())

        // Real decoded body text matches and produces a snippet.
        val (goodHits, goodSnippets) = extractLocalTranscriptSearchMatches(listOf(malformed, valid), "alpha_signal")
        val expectedKey = chatsSessionCompositeKey("default", "sess-good")
        assertEquals(setOf(expectedKey), goodHits)
        assertNotNull(goodSnippets[expectedKey])
        assertTrue(goodSnippets[expectedKey]!!.contains("alpha_signal"))
        assertFalse(goodHits.contains(chatsSessionCompositeKey("default", "sess-bad")))
    }

    @Test
    fun onlineSearch_includesArchivedRemoteHitsAndMergesRemoteAndLocalSnippets() {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val sockets = mutableListOf<WebSocket>()
        try {
            val wsListener = object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    sockets += webSocket
                    webSocket.send(
                        """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":false}}}""",
                    )
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val frame = HyloJson.parseToJsonElement(text).jsonObject
                    val id = frame["id"]?.jsonPrimitive?.content ?: return
                    when (frame["method"]?.jsonPrimitive?.content) {
                        GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                        )
                        GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"inst-s","profile_id":"default","authority_epoch":1,"capabilities":[]}}""",
                        )
                        GatewayMethods.PROFILES_LIST -> webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Hermes","is_default":true}]}}""",
                        )
                        GatewayMethods.SESSION_LIST -> webSocket.send(
                            """{"jsonrpc":"2.0","id":"$id","result":{"sessions":[]}}""",
                        )
                    }
                }
            }

            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = when {
                    request.path == "/api/auth/ws-ticket" -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody("""{"ticket":"wst_search","ttl_seconds":30}""")
                    request.path == "/api/ws" -> MockResponse()
                        .setHeader("Sec-WebSocket-Protocol", HERMES_GATEWAY_SUBPROTOCOL)
                        .withWebSocketUpgrade(wsListener)
                    request.path?.startsWith("/api/sessions/search") == true -> MockResponse()
                        .setResponseCode(200)
                        .setHeader("Content-Type", "application/json")
                        .setBody(
                            """
                            {
                              "results": [
                                {
                                  "session_id": "sess-remote-archived",
                                  "profile": "default",
                                  "title": "Archived Postmortem",
                                  "snippet": "Remote <b>nebula_token</b> snippet",
                                  "archived": true,
                                  "last_active": 1797281000.0
                                },
                                {
                                  "session_id": "sess-local-snippet",
                                  "profile": "default",
                                  "title": "Local Fallback Thread",
                                  "archived": false,
                                  "last_active": 1797280000.0
                                }
                              ]
                            }
                            """.trimIndent(),
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }

            val vault = InMemoryCredentialVault()
            val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
            val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
            val onlineRestClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
            val onlineEngine = GatewaySessionEngine(
                okHttpClient = okHttpClient,
                restClient = onlineRestClient,
                tokenRefreshCoordinator = refreshCoordinator,
                endpointSecurityValidator = validator,
                credentialVault = vault,
                machineDao = database.machineDao(),
                agentProfileDao = database.agentProfileDao(),
                scope = engineScope,
                initialBackoffMs = 25L,
                maxBackoffMs = 50L,
                jitterFactorProvider = { 0.0 },
            )
            try {
                runBlocking {
                    database.machineDao().upsertAsPrimary(
                        MachineEntity(
                            machineId = "m-online",
                            displayName = "Online Host",
                            baseUrl = "http://127.0.0.1:${server.port}",
                            authKind = AuthKind.NATIVE_PKCE,
                            authProviderName = "nous",
                            allowPrivateCleartext = true,
                            activeProfileName = "default",
                            isPrimary = true,
                            createdAtEpochMs = 2_000L,
                        ),
                    )
                    vault.saveNativeTokens("m-online", "at_s", "rt_s")
                    database.sessionTranscriptCacheDao().upsert(
                        SessionTranscriptCacheEntity.fromRows(
                            machineId = "m-online",
                            profileName = "default",
                            sessionId = "sess-local-snippet",
                            rows = listOf(
                                StoredTranscriptRow(
                                    role = "assistant",
                                    text = "Local cached body mentions nebula_token fallback.",
                                ),
                            ),
                            cachedAtEpochMs = 2_000L,
                        ),
                    )
                }

                onlineEngine.connect("m-online")
                awaitCondition("connected") {
                    onlineEngine.connectionState.value is ConnectionStatus.Connected
                }

                val vm = ChatsHubViewModel(
                    machineDao = database.machineDao(),
                    agentProfileDao = database.agentProfileDao(),
                    sessionSummaryDao = database.sessionSummaryDao(),
                    gatewaySessionEngine = onlineEngine,
                    genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
                    restClient = onlineRestClient,
                    sessionTranscriptCacheDao = database.sessionTranscriptCacheDao(),
                )
                viewModels += vm
                collectorScope.launch { vm.uiState.collect() }

                vm.onSearchQueryChanged("nebula_token")
                awaitCondition("archived remote hit and merged snippets visible") {
                    val state = vm.uiState.value
                    val ids = state.sessions.map { it.sessionId }.toSet()
                    val remoteKey = chatsSessionCompositeKey("default", "sess-remote-archived")
                    val localKey = chatsSessionCompositeKey("default", "sess-local-snippet")
                    "sess-remote-archived" in ids &&
                        "sess-local-snippet" in ids &&
                        state.searchSnippetsByKey[remoteKey] == "Remote nebula_token snippet" &&
                        state.searchSnippetsByKey[localKey]?.contains("nebula_token fallback") == true
                }
            } finally {
                onlineEngine.disconnect()
            }
        } finally {
            sockets.forEach { runCatching { it.close(1000, "test done") } }
            server.shutdown()
        }
    }
}
