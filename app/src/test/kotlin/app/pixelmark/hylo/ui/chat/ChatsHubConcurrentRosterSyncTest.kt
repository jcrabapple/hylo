package app.pixelmark.hylo.ui.chat

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalListParams
import app.pixelmark.hylo.core.protocol.CanonicalListResult
import app.pixelmark.hylo.core.protocol.CanonicalSessionListRow
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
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
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatsHubConcurrentRosterSyncTest {

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private val recordingSql = AtomicBoolean(false)
    private val recordedSql = CopyOnWriteArrayList<String>()
    private val viewModelsToClear = CopyOnWriteArrayList<ChatsHubViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, HyloDatabase::class.java)
            .addMigrations(
                HyloDatabase.MIGRATION_1_2,
                HyloDatabase.MIGRATION_2_3,
                HyloDatabase.MIGRATION_3_4,
                HyloDatabase.MIGRATION_4_5,
                HyloDatabase.MIGRATION_5_6,
                HyloDatabase.MIGRATION_6_7,
                HyloDatabase.MIGRATION_7_8,
                HyloDatabase.MIGRATION_8_9,
            )
            .setQueryCallback(
                RoomDatabase.QueryCallback { sqlQuery, _ ->
                    if (recordingSql.get()) {
                        recordedSql.add(sqlQuery)
                    }
                },
                Executor { it.run() },
            )
            .setQueryExecutor(Executor { it.run() })
            .setTransactionExecutor(Executor { it.run() })
            .allowMainThreadQueries()
            .build()

        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator { host -> listOf(InetAddress.getByName(host)) }
        okHttpClient = OkHttpClient.Builder().build()
        val refreshCoordinator = TokenRefreshCoordinator(okHttpClient, vault, validator)
        val restClient = HermesGatewayRestClient(okHttpClient, vault, validator, refreshCoordinator)
        sessionEngine = GatewaySessionEngine(
            okHttpClient = okHttpClient,
            restClient = restClient,
            tokenRefreshCoordinator = refreshCoordinator,
            endpointSecurityValidator = validator,
            credentialVault = vault,
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            scope = engineScope,
        )
    }

    @After
    fun tearDown() {
        for (vm in viewModelsToClear) {
            vm.viewModelScope.cancel()
        }
        viewModelsToClear.clear()
        engineScope.cancel()
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
        Dispatchers.resetMain()
    }

    private suspend fun seedMachineAndProfiles(
        machineId: String = "m-concurrent",
        profiles: List<String> = listOf("default", "ops", "radar", "writer"),
    ) {
        database.machineDao().upsertAsPrimary(
            MachineEntity(
                machineId = machineId,
                displayName = "Aurora",
                baseUrl = "https://aurora.example.test",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "token",
                allowPrivateCleartext = false,
                activeProfileName = profiles.first(),
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            ),
        )
        database.agentProfileDao().upsertAll(
            profiles.map { name ->
                AgentProfileEntity(
                    machineId = machineId,
                    profileName = name,
                    displayName = name.replaceFirstChar { it.uppercase() },
                    description = "",
                    modelName = "claude-opus-4-7",
                    providerName = "anthropic",
                    seedColorArgb = 0xFF6750A4.toInt(),
                    shapeId = "cookie",
                    isActiveOnHost = true,
                    updatedAtEpochMs = 1_000L,
                )
            },
        )
    }

    private fun TestScope.createViewModel(collectUiState: Boolean = true): ChatsHubViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val vm = ChatsHubViewModel(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            sessionSummaryDao = database.sessionSummaryDao(),
            gatewaySessionEngine = sessionEngine,
            genUiLivingBoardRegistry = GenUiLivingBoardRegistry(),
        ).also(viewModelsToClear::add)
        if (collectUiState) {
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect {}
            }
            runCurrent()
        }
        return vm
    }

    private fun cronRow(id: String) = CanonicalSessionListRow(
        id = id,
        title = "Cron $id",
        source = "cron",
        startedAt = 1_797_280_000.0,
        lastActiveAt = 1_797_280_000.0,
        messageCount = 1,
    )

    private fun interactiveRow(id: String, title: String = "Chat $id") = CanonicalSessionListRow(
        id = id,
        title = title,
        source = "webapp",
        startedAt = 1_797_280_000.0,
        lastActiveAt = 1_797_280_000.0,
        messageCount = 3,
    )

    @Test
    fun fetchAndMergeRoster_overlapsPrimaryBackfillAndSiblingProfiles() = runTest {
        seedMachineAndProfiles()
        val vm = createViewModel()

        val siblingStartTimes = ConcurrentHashMap<String, Long>()
        var primaryBackfillPage1CompletedAt = -1L

        vm.listSessionsOverride = { _, params ->
            val profile = params.profile ?: "default"
            if (params.scope == "live") {
                CanonicalListResult(sessions = emptyList(), scope = "live")
            } else if (profile == "default") {
                // Primary executes 1 initial page + 3 sequential backfill pages (4 * 100ms = 400ms).
                delay(100L)
                when (params.cursor) {
                    null -> CanonicalListResult(
                        sessions = listOf(cronRow("p-cron-0")),
                        nextCursor = "page-1",
                        scope = "stored",
                    )
                    "page-1" -> {
                        primaryBackfillPage1CompletedAt = currentTime
                        CanonicalListResult(
                            sessions = listOf(cronRow("p-cron-1")),
                            nextCursor = "page-2",
                            scope = "stored",
                        )
                    }
                    "page-2" -> CanonicalListResult(
                        sessions = listOf(cronRow("p-cron-2")),
                        nextCursor = "page-3",
                        scope = "stored",
                    )
                    else -> CanonicalListResult(
                        sessions = listOf(interactiveRow("p-chat-1")),
                        nextCursor = "page-4",
                        scope = "stored",
                    )
                }
            } else {
                siblingStartTimes.putIfAbsent(profile, currentTime)
                delay(150L)
                CanonicalListResult(
                    sessions = listOf(interactiveRow("sess-$profile")),
                    nextCursor = null,
                    scope = "stored",
                )
            }
        }

        val startMs = currentTime
        vm.fetchAndMergeRoster(
            machineId = "m-concurrent",
            profileName = "default",
            query = null,
            siblingProfiles = listOf("ops", "radar", "writer", "ops"),
        )
        val elapsedMs = currentTime - startMs

        assertEquals(
            "Total virtual sync time must equal max(primary=400ms, siblings=150ms)",
            400L,
            elapsedMs,
        )
        assertEquals(200L, primaryBackfillPage1CompletedAt)
        assertEquals(setOf("ops", "radar", "writer"), siblingStartTimes.keys)
        siblingStartTimes.forEach { (sibling, startedAt) ->
            assertTrue(
                "Sibling $sibling should start before primary backfill page 1 completes (startedAt=$startedAt, page1Done=$primaryBackfillPage1CompletedAt)",
                startedAt < primaryBackfillPage1CompletedAt,
            )
        }

        assertNotNull(database.sessionSummaryDao().getSession("m-concurrent", "default", "p-chat-1"))
        assertNotNull(database.sessionSummaryDao().getSession("m-concurrent", "ops", "sess-ops"))
        assertNotNull(database.sessionSummaryDao().getSession("m-concurrent", "radar", "sess-radar"))
        assertNotNull(database.sessionSummaryDao().getSession("m-concurrent", "writer", "sess-writer"))
        runCurrent()
        assertEquals("page-4", vm.uiState.value.nextCursor)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun fetchAndMergeRoster_boundsConcurrentSiblingFetches() = runTest {
        val siblings = (1..6).map { "sib-$it" }
        seedMachineAndProfiles(profiles = listOf("default") + siblings)
        val vm = createViewModel()

        val inFlightSiblings = AtomicInteger(0)
        val maxObservedInFlight = AtomicInteger(0)

        vm.listSessionsOverride = { _, params ->
            val profile = params.profile ?: "default"
            if (params.scope == "live") {
                CanonicalListResult(sessions = emptyList(), scope = "live")
            } else if (profile == "default") {
                delay(50L)
                CanonicalListResult(sessions = listOf(interactiveRow("p-1")), scope = "stored")
            } else {
                val active = inFlightSiblings.incrementAndGet()
                maxObservedInFlight.accumulateAndGet(active, ::maxOf)
                try {
                    delay(100L)
                    CanonicalListResult(sessions = listOf(interactiveRow("s-$profile")), scope = "stored")
                } finally {
                    inFlightSiblings.decrementAndGet()
                }
            }
        }

        val startMs = currentTime
        vm.fetchAndMergeRoster(
            machineId = "m-concurrent",
            profileName = "default",
            query = null,
            siblingProfiles = siblings,
        )
        val elapsedMs = currentTime - startMs

        assertEquals(
            "Concurrent sibling fetches must be bounded by MAX_CONCURRENT_SIBLING_FETCHES",
            ChatsHubViewModel.MAX_CONCURRENT_SIBLING_FETCHES,
            maxObservedInFlight.get(),
        )
        assertEquals(
            "6 siblings at 100ms each with concurrency limit 4 should complete in 2 waves (200ms)",
            200L,
            elapsedMs,
        )
        siblings.forEach { sibling ->
            assertNotNull(database.sessionSummaryDao().getSession("m-concurrent", sibling, "s-$sibling"))
        }
    }

    @Test
    fun fetchAndMergeRoster_isolatesSiblingFailuresWithoutFailingPrimary() = runTest {
        seedMachineAndProfiles()
        val vm = createViewModel()

        vm.listSessionsOverride = { _, params ->
            val profile = params.profile ?: "default"
            if (params.scope == "live") {
                CanonicalListResult(sessions = emptyList(), scope = "live")
            } else {
                delay(50L)
                if (profile == "ops") {
                    throw IllegalStateException("Sibling gateway timeout")
                }
                CanonicalListResult(
                    sessions = listOf(interactiveRow("sess-$profile")),
                    scope = "stored",
                )
            }
        }

        vm.fetchAndMergeRoster(
            machineId = "m-concurrent",
            profileName = "default",
            query = null,
            siblingProfiles = listOf("ops", "radar"),
        )

        assertNotNull(database.sessionSummaryDao().getSession("m-concurrent", "default", "sess-default"))
        assertNotNull(database.sessionSummaryDao().getSession("m-concurrent", "radar", "sess-radar"))
        assertNull(database.sessionSummaryDao().getSession("m-concurrent", "ops", "sess-ops"))
        runCurrent()
        assertNull("Sibling failure must not surface a blocking notice", vm.uiState.value.notice)
        assertNull("Sibling failure must not surface a blocking status notice", vm.uiState.value.statusNotice)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun fetchAndMergeRoster_primaryFailureCancelsSiblingsAndSurfacesRetryNotice() = runTest {
        seedMachineAndProfiles()
        val vm = createViewModel()

        val siblingStarted = AtomicBoolean(false)
        val siblingCancelled = AtomicBoolean(false)

        vm.listSessionsOverride = { _, params ->
            val profile = params.profile ?: "default"
            if (params.scope == "live") {
                CanonicalListResult(sessions = emptyList(), scope = "live")
            } else if (profile == "default") {
                delay(50L)
                throw IllegalStateException("Primary RPC failed")
            } else {
                siblingStarted.set(true)
                try {
                    delay(500L)
                    CanonicalListResult(sessions = listOf(interactiveRow("sess-$profile")), scope = "stored")
                } catch (cancelled: CancellationException) {
                    siblingCancelled.set(true)
                    throw cancelled
                }
            }
        }

        val startMs = currentTime
        vm.fetchAndMergeRoster(
            machineId = "m-concurrent",
            profileName = "default",
            query = null,
            siblingProfiles = listOf("ops"),
        )
        val elapsedMs = currentTime - startMs

        assertTrue("Sibling should have started concurrently with primary", siblingStarted.get())
        assertTrue("Primary failure must cancel in-flight sibling work", siblingCancelled.get())
        assertEquals("Primary failure should not wait for sibling timeout", 50L, elapsedMs)
        runCurrent()
        val notice = vm.uiState.value.notice
        assertNotNull("Primary failure must surface a GatewayErrorMapper notice", notice)
        assertTrue(notice!!.isError)
        assertNotNull("Primary failure notice should include a retry action", notice.retryAction)
        assertFalse(vm.uiState.value.isLoading)
    }

    @Test
    fun benchmark_concurrentMultiProfileSyncAndSingleScanRoomMerge() = runTest {
        seedMachineAndProfiles()
        val vm = createViewModel(collectUiState = false)

        vm.listSessionsOverride = { _, params ->
            val profile = params.profile ?: "default"
            if (params.scope == "live") {
                CanonicalListResult(sessions = emptyList(), scope = "live")
            } else if (profile == "default") {
                delay(100L)
                when (params.cursor) {
                    null -> CanonicalListResult(sessions = listOf(cronRow("b-cron-0")), nextCursor = "c1", scope = "stored")
                    "c1" -> CanonicalListResult(sessions = listOf(cronRow("b-cron-1")), nextCursor = "c2", scope = "stored")
                    "c2" -> CanonicalListResult(sessions = listOf(cronRow("b-cron-2")), nextCursor = "c3", scope = "stored")
                    else -> CanonicalListResult(sessions = listOf(interactiveRow("b-primary")), nextCursor = null, scope = "stored")
                }
            } else {
                delay(250L)
                CanonicalListResult(sessions = listOf(interactiveRow("b-$profile")), nextCursor = null, scope = "stored")
            }
        }

        recordedSql.clear()
        recordingSql.set(true)
        val startMs = currentTime
        vm.fetchAndMergeRoster(
            machineId = "m-concurrent",
            profileName = "default",
            query = null,
            siblingProfiles = listOf("ops", "radar", "writer"),
        )
        val elapsedMs = currentTime - startMs
        recordingSql.set(false)

        val sessionSelects = recordedSql.count { sql ->
            sql.trimStart().startsWith("SELECT", ignoreCase = true) &&
                sql.contains("session_summaries", ignoreCase = true)
        }
        println(
            "ROSTER_SYNC_BENCHMARK: virtualLatencyMs=$elapsedMs (before=650ms, after=400ms), " +
                "sessionSummariesSelects=$sessionSelects (before=8, after=4 across 4 profiles)",
        )

        assertEquals(400L, elapsedMs)
        assertEquals(4, sessionSelects)
    }
}
