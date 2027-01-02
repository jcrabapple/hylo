package app.pixelmark.hylo.core.network

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalResumeParams
import app.pixelmark.hylo.core.protocol.CanonicalSnapshot
import app.pixelmark.hylo.core.protocol.GatewayMethods
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.JsonRpcErrorCodes
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class GatewaySessionMutationsTest {

    private lateinit var server: MockWebServer
    private lateinit var db: HyloDatabase
    private lateinit var credentialVault: InMemoryCredentialVault
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var engine: GatewaySessionEngine
    private val trackedSockets = CopyOnWriteArrayList<WebSocket>()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = HyloDatabase.buildInMemory(context)
        credentialVault = InMemoryCredentialVault()
        okHttpClient = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
        val validator = EndpointSecurityValidator()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, credentialVault, validator)
        val restClient = HermesGatewayRestClient(okHttpClient, credentialVault, validator, refreshCoordinator)
        engine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = credentialVault,
            machineDao = db.machineDao(),
            agentProfileDao = db.agentProfileDao(),
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO),
        )
    }

    @After
    fun tearDown() {
        trackedSockets.forEach { runCatching { it.close(1000, "done") } }
        engine.disconnect()
        okHttpClient.connectionPool.evictAll()
        db.close()
        server.shutdown()
    }

    private suspend fun connectWithHandler(
        handler: (webSocket: WebSocket, id: String, method: String, params: JsonObject) -> Unit,
    ) {
        val baseUrl = "http://127.0.0.1:${server.port}"
        db.machineDao().upsert(
            MachineEntity(
                machineId = "m-mut",
                displayName = "Host",
                baseUrl = baseUrl,
                authKind = AuthKind.NATIVE_PKCE,
                authProviderName = "nous",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            ),
        )
        credentialVault.saveNativeTokens(
            machineId = "m-mut",
            accessToken = "at_live",
            refreshToken = "rt_live",
            provider = "nous",
            userId = "jason",
        )
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.startsWith("/api/auth/ws-ticket") == true) {
                    return MockResponse().setResponseCode(200).setBody("""{"ticket":"wst_1","ttl_seconds":30}""")
                }
                if (request.path?.startsWith("/api/ws") == true) {
                    return MockResponse().withWebSocketUpgrade(
                        object : WebSocketListener() {
                            override fun onOpen(webSocket: WebSocket, response: Response) {
                                trackedSockets.add(webSocket)
                                webSocket.send(
                                    """{"jsonrpc":"2.0","method":"event","params":{"type":"gateway.ready","payload":{"resumed_handshake":true,"session_authority":true,"replay_epoch":"ep-1"}}}""",
                                )
                            }

                            override fun onMessage(webSocket: WebSocket, text: String) {
                                val frame = HyloJson.parseToJsonElement(text).jsonObject
                                val id = frame["id"]?.jsonPrimitive?.content ?: return
                                val method = frame["method"]?.jsonPrimitive?.content ?: return
                                val params = frame["params"] as? JsonObject ?: JsonObject(emptyMap())
                                when (method) {
                                    GatewayMethods.CLIENT_HELLO -> webSocket.send(
                                        """{"jsonrpc":"2.0","id":"$id","result":{"capabilities_result":{"server_requests":[]},"skin_etag":"e","per_session_replay":[],"open_requests":[]}}""",
                                    )
                                    GatewayMethods.CLIENT_CAPABILITIES -> webSocket.send(
                                        """{"jsonrpc":"2.0","id":"$id","result":{"server_requests":[]}}""",
                                    )
                                    GatewayMethods.RUNTIME_DESCRIBE -> webSocket.send(
                                        """{"jsonrpc":"2.0","id":"$id","result":{"instance_id":"i1","profile_id":"default","authority_epoch":1,"capabilities":["sessions-v1"]}}""",
                                    )
                                    GatewayMethods.PROFILES_LIST -> webSocket.send(
                                        """{"jsonrpc":"2.0","id":"$id","result":{"profiles":[{"name":"default","display_name":"Default","is_default":true}],"bot_mode_protocol":true,"install_id":"i1"}}""",
                                    )
                                    else -> handler(webSocket, id, method, params)
                                }
                            }
                        },
                    )
                }
                return MockResponse().setResponseCode(404)
            }
        }
        engine.connect("m-mut", force = true)
        withTimeout(5_000L) {
            engine.connectionState.first { it is ConnectionStatus.Connected }
        }
    }

    @Test
    fun mutateSessionArchiveWithRetry_retriesThreeRevisionConflictsThenSucceeds() = runBlocking {
        val attempts = AtomicInteger(0)
        val seenRevisions = CopyOnWriteArrayList<Long>()
        val seenRequestIds = CopyOnWriteArrayList<String>()

        connectWithHandler { ws, id, method, params ->
            if (method == GatewayMethods.SESSION_MUTATE) {
                val n = attempts.incrementAndGet()
                seenRevisions.add(params["expected_revision"]?.jsonPrimitive?.longOrNull ?: -1L)
                seenRequestIds.add(params["request_id"]?.jsonPrimitive?.content.orEmpty())
                if (n <= 3) {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","error":{"code":4009,"message":"revision_conflict","data":{"reason":"revision_conflict","revision":$n}}}""",
                    )
                } else {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"s-1","operation":"archive","revision":4,"archived":true}}""",
                    )
                }
            }
        }

        val ok = engine.mutateSessionArchiveWithRetry("m-mut", "default", "s-1", archived = true, maxRetries = 3)
        assertTrue(ok)
        assertEquals(listOf(0L, 1L, 2L, 3L), seenRevisions)
        assertEquals(4, seenRequestIds.distinct().size)
    }

    @Test
    fun mutateSessionArchiveWithRetry_fallsBackToLegacyArchiveOnMethodNotFound() = runBlocking {
        val methods = CopyOnWriteArrayList<String>()
        connectWithHandler { ws, id, method, _ ->
            methods.add(method)
            when (method) {
                GatewayMethods.SESSION_MUTATE -> ws.send(
                    """{"jsonrpc":"2.0","id":"$id","error":{"code":${JsonRpcErrorCodes.METHOD_NOT_FOUND},"message":"Method not found"}}""",
                )
                GatewayMethods.SESSION_ARCHIVE -> ws.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"archived":true,"session_key":"s-2"}}""",
                )
            }
        }

        assertTrue(engine.mutateSessionArchiveWithRetry("m-mut", "default", "s-2", archived = true))
        assertEquals(listOf(GatewayMethods.SESSION_MUTATE, GatewayMethods.SESSION_ARCHIVE), methods)
    }

    @Test
    fun getSessionInfoWithFallback_stripsProfileOnExtraInputError() = runBlocking {
        val seenHasProfile = CopyOnWriteArrayList<Boolean>()
        connectWithHandler { ws, id, method, params ->
            if (method == GatewayMethods.SESSION_INFO) {
                val hasProfile = params.containsKey("profile")
                seenHasProfile.add(hasProfile)
                if (hasProfile) {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","error":{"code":4000,"message":"Extra inputs are not permitted"}}""",
                    )
                } else {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"s-3","archived":true,"title":"Old Cron"}}""",
                    )
                }
            }
        }

        val outcome = engine.getSessionInfoWithFallback("m-mut", "s-3", profile = "ops")
        assertTrue(outcome is SessionInfoProbeOutcome.Found)
        val found = outcome as SessionInfoProbeOutcome.Found
        assertTrue(found.profileRejected)
        assertEquals(true, found.result.archived)
        assertEquals(listOf(true, false), seenHasProfile)
    }

    @Test
    fun mutateSessionWithConflictRetry_usesCachedRevisionFromSnapshotAndMutateResultInSingleRoundTrip() = runBlocking {
        val seenRevisions = CopyOnWriteArrayList<Long>()
        val seenGenerations = CopyOnWriteArrayList<Long?>()
        val mutateCalls = AtomicInteger(0)

        connectWithHandler { ws, id, method, params ->
            when (method) {
                GatewayMethods.SESSION_RESUME -> ws.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"s-cached","revision":7,"execution_generation":3,"info":{"profile_name":"default"}}}""",
                )
                GatewayMethods.SESSION_MUTATE -> {
                    mutateCalls.incrementAndGet()
                    val expectedRev = params["expected_revision"]?.jsonPrimitive?.longOrNull ?: -1L
                    val expectedGen = params["expected_generation"]?.jsonPrimitive?.longOrNull
                    seenRevisions.add(expectedRev)
                    seenGenerations.add(expectedGen)
                    val nextRev = expectedRev + 1L
                    val nextGen = (expectedGen ?: 3L) + 1L
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"s-cached","operation":"${params["operation"]?.jsonPrimitive?.content}","revision":$nextRev,"execution_generation":$nextGen,"archived":true}}""",
                    )
                }
            }
        }

        val snapshot = engine.sendRpc<CanonicalResumeParams, CanonicalSnapshot>(
            machineId = "m-mut",
            method = GatewayMethods.SESSION_RESUME,
            params = CanonicalResumeParams(sessionId = "s-cached", profile = "default", omitMessages = true),
        )
        assertEquals(7L, snapshot.revision)
        assertEquals(7L, engine.getCachedSessionRevision("m-mut", "default", "s-cached")?.revision)
        assertEquals(3L, engine.getCachedSessionRevision("m-mut", "default", "s-cached")?.executionGeneration)

        // First mutation uses cached revision 7 & generation 3 -> completes in 1 RPC without conflict retry
        val firstResult = engine.mutateSessionWithConflictRetry(
            machineId = "m-mut",
            profileName = "default",
            sessionId = "s-cached",
            operation = "title",
            payload = JsonObject(mapOf("title" to JsonPrimitive("Updated"))),
            includeGeneration = true,
        )
        assertEquals(8L, firstResult.revision)
        assertEquals(1, mutateCalls.get())
        assertEquals(listOf(7L), seenRevisions)
        assertEquals(listOf<Long?>(3L), seenGenerations)
        assertEquals(8L, engine.getCachedSessionRevision("m-mut", "default", "s-cached")?.revision)
        assertEquals(4L, engine.getCachedSessionRevision("m-mut", "default", "s-cached")?.executionGeneration)

        // Second mutation (archive) with differently cased/padded profile hits normalized cache (rev 8) in 1 RPC
        val archivedOk = engine.mutateSessionArchiveWithRetry(
            machineId = "m-mut",
            profileName = " DEFAULT ",
            sessionId = "s-cached",
            archived = true,
        )
        assertTrue(archivedOk)
        assertEquals(2, mutateCalls.get())
        assertEquals(listOf(7L, 8L), seenRevisions)
        assertEquals(9L, engine.getCachedSessionRevision("m-mut", "default", "s-cached")?.revision)
    }

    @Test
    fun mutateSessionWithConflictRetry_acceptsCallerSuppliedInitialRevisionAndGeneration() = runBlocking {
        val seenRevisions = CopyOnWriteArrayList<Long>()
        val seenGenerations = CopyOnWriteArrayList<Long?>()

        connectWithHandler { ws, id, method, params ->
            if (method == GatewayMethods.SESSION_MUTATE) {
                seenRevisions.add(params["expected_revision"]?.jsonPrimitive?.longOrNull ?: -1L)
                seenGenerations.add(params["expected_generation"]?.jsonPrimitive?.longOrNull)
                ws.send(
                    """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"s-caller","operation":"pin","revision":13,"execution_generation":6,"pinned":true}}""",
                )
            }
        }

        val res = engine.mutateSessionWithConflictRetry(
            machineId = "m-mut",
            profileName = "ops",
            sessionId = "s-caller",
            operation = "pin",
            payload = JsonObject(mapOf("pinned" to JsonPrimitive(true))),
            includeGeneration = true,
            initialRevision = 12L,
            initialGeneration = 5L,
        )
        assertEquals(13L, res.revision)
        assertEquals(listOf(12L), seenRevisions)
        assertEquals(listOf<Long?>(5L), seenGenerations)
        assertEquals(13L, engine.getCachedSessionRevision("m-mut", "ops", "s-caller")?.revision)
    }

    @Test
    fun mutateSessionWithConflictRetry_staleCachedRevisionRecoversViaRetryAndUpdatesCache() = runBlocking {
        val seenRevisions = CopyOnWriteArrayList<Long>()

        connectWithHandler { ws, id, method, params ->
            if (method == GatewayMethods.SESSION_MUTATE) {
                val expectedRev = params["expected_revision"]?.jsonPrimitive?.longOrNull ?: -1L
                seenRevisions.add(expectedRev)
                if (expectedRev != 9L) {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","error":{"code":4009,"message":"revision_conflict","data":{"reason":"revision_conflict","revision":9,"execution_generation":2}}}""",
                    )
                } else {
                    ws.send(
                        """{"jsonrpc":"2.0","id":"$id","result":{"session_id":"s-stale","operation":"archive","revision":10,"execution_generation":2,"archived":true}}""",
                    )
                }
            }
        }

        // Seed stale revision 4 in cache
        engine.updateCachedSessionRevision("m-mut", "default", "s-stale", revision = 4L, executionGeneration = 1L)

        val ok = engine.mutateSessionArchiveWithRetry("m-mut", "default", "s-stale", archived = true)
        assertTrue(ok)
        assertEquals(listOf(4L, 9L), seenRevisions)
        assertEquals(10L, engine.getCachedSessionRevision("m-mut", "default", "s-stale")?.revision)
    }

    @Test
    fun sessionRevisionCache_clearsOnMachineRemovalAndDisconnect() = runBlocking {
        engine.updateCachedSessionRevision("m-mut", "default", "s-1", revision = 5L, executionGeneration = 1L)
        engine.updateCachedSessionRevision("m-other", "ops", "s-2", revision = 8L, executionGeneration = 2L)

        assertNotNull(engine.getCachedSessionRevision("m-mut", "default", "s-1"))
        assertNotNull(engine.getCachedSessionRevision("m-other", "ops", "s-2"))

        engine.clearMachineWatermarks("m-other")
        assertNull(engine.getCachedSessionRevision("m-other", "ops", "s-2"))
        assertNotNull(engine.getCachedSessionRevision("m-mut", "default", "s-1"))

        engine.disconnect()
        assertNull(engine.getCachedSessionRevision("m-mut", "default", "s-1"))
    }
}
