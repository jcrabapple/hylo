package app.pixelmark.hylo.ui.inbox

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiClient
import app.pixelmark.hylo.core.network.inbox.HermesInboxSseClient
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HermesInboxSyncBenchmarkTest {

    private lateinit var mockServer: MockWebServer
    private lateinit var baseOkHttp: OkHttpClient
    private val fakeClockMs = AtomicLong(1_798_000_000_000L)

    @Before
    fun setUp() {
        mockServer = MockWebServer()
        mockServer.start(InetAddress.getByName("127.0.0.1"), 0)

        baseOkHttp = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    @After
    fun tearDown() {
        mockServer.shutdown()
    }

    private fun configureBenchmarkDispatcher(metadataDelayMs: Long = 100L) {
        val pageBodies = (0 until 5).map { pageIndex ->
            val startId = pageIndex * 200L + 1L
            val endId = startId + 199L
            val itemsJson = (startId..endId).joinToString(separator = ",") { id ->
                """{"id":$id,"source":"cron","lane":"results","title":"Synced Item $id","summary":"Updated summary $id","status":"ok","attention":0,"noise":0,"group_key":"g-${id % 10}","group_label":"Group ${id % 10}","profile":"default","ts":${1798000000.0 + id},"read":0,"starred":0,"archived":0,"rev":${1000 + id},"touch_at":${1798000000.0 + id},"extra":{}}"""
            }
            val more = pageIndex < 4
            """{"items":[$itemsJson],"gone":[],"next_rev":${1000 + endId},"more":$more,"rules_version":3,"now":1798005000.0}"""
        }

        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/sync") -> {
                        val sinceRev = request.requestUrl?.queryParameter("since_rev")?.toLongOrNull() ?: 0L
                        val pageIdx = when (sinceRev) {
                            0L -> 0
                            1200L -> 1
                            1400L -> 2
                            1600L -> 3
                            1800L -> 4
                            else -> 4
                        }
                        MockResponse().setResponseCode(200).setBody(pageBodies[pageIdx])
                    }
                    path.startsWith("/api/summary") -> {
                        Thread.sleep(metadataDelayMs)
                        MockResponse().setResponseCode(200).setBody(
                            """{"views":{"inbox":1000,"results":1000,"activity":0,"attention":0,"attention_total":0,"starred":0,"snoozed":0,"archive":0},"notify":{"enabled":true,"dnd_active":false,"dnd_hard":false,"muted_all":false,"held":0,"held_quiet":1,"held_digest":2,"digest_next_at":1798010000.0}}""",
                        )
                    }
                    path.startsWith("/api/rules") -> {
                        Thread.sleep(metadataDelayMs)
                        MockResponse().setResponseCode(200).setBody(
                            """{"version":3,"global":{"enabled":true,"quiet_breakthrough":"critical"},"schedules":[],"sources":[],"jobs":[],"dnd":{"hard":false}}""",
                        )
                    }
                    path.startsWith("/api/jobs") -> {
                        Thread.sleep(metadataDelayMs)
                        MockResponse().setResponseCode(200).setBody("""{"jobs":[]}""")
                    }
                    path.startsWith("/api/notifications") -> {
                        Thread.sleep(metadataDelayMs)
                        MockResponse().setResponseCode(200).setBody("""{"events":[],"next_cursor":0,"now":1798005000.0}""")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
    }

    private suspend fun seed500ExistingItems(
        database: HyloDatabase,
        vault: InMemoryCredentialVault,
        machineId: String,
        baseUrl: String,
    ) {
        database.machineDao().upsertAsPrimary(
            MachineEntity(
                machineId = machineId,
                displayName = "Benchmark Host",
                baseUrl = baseUrl,
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "Session",
                allowPrivateCleartext = true,
                isPrimary = true,
                createdAtEpochMs = fakeClockMs.get(),
            ),
        )
        vault.saveInboxDeviceToken(machineId, "hi_bench_token")
        database.hermesInboxDao().upsertServer(
            InboxServerEntity(
                machineId = machineId,
                serverUrl = baseUrl,
                deviceId = "dev-bench",
                deviceName = "Bench Phone",
                allowInsecureLanHttp = true,
                lastSyncRev = 0L,
            ),
        )

        val seeded = (1L..500L).map { id ->
            InboxItemEntity(
                machineId = machineId,
                remoteId = id,
                source = "cron",
                lane = InboxItemEntity.LANE_RESULTS,
                category = "cron",
                title = "Seeded Item $id",
                summary = "Seeded summary $id",
                body = "Cached full body for $id",
                sourceRef = "ref-$id",
                tokensIn = 100L + id,
                tokensOut = 50L + id,
                diffJson = """{"added":1,"removed":0}""",
                tsEpochSec = 1_797_990_000.0 + id,
                rev = id,
                hasFullBody = true,
            )
        }
        database.hermesInboxDao().upsertItems(seeded)
    }

    @Test
    fun benchmark_fivePagesOf200ItemsWithHalfUpdatesAndFourMetadataEndpoints() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val baseUrl = mockServer.url("/").toString().trimEnd('/')
        configureBenchmarkDispatcher(metadataDelayMs = 100L)

        // 1. Measure wall-clock runtime using HyloDatabase.buildInMemory
        val wallDb = HyloDatabase.buildInMemory(context)
        val wallVault = InMemoryCredentialVault()
        val wallRepo = HermesInboxRepository(
            dao = wallDb.hermesInboxDao(),
            credentialVault = wallVault,
            apiClient = HermesInboxApiClient(baseOkHttpClient = baseOkHttp),
            sseClient = HermesInboxSseClient(baseOkHttpClient = baseOkHttp, readTimeoutMs = 5_000L),
            nowEpochMs = { fakeClockMs.get() },
        )
        val elapsedMs: Long
        try {
            seed500ExistingItems(wallDb, wallVault, "m-bench-wall", baseUrl)
            val startNs = System.nanoTime()
            val result = wallRepo.syncNow("m-bench-wall", includeRulesAndEvents = true)
            elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
            assertTrue("Expected syncNow to succeed, got: ${result.exceptionOrNull()}", result.isSuccess)

            val sampleUpdated = wallDb.hermesInboxDao().getItemByRemoteId("m-bench-wall", 250L)
            assertEquals("Cached full body for 250", sampleUpdated?.body)
            assertEquals("Updated summary 250", sampleUpdated?.summary)
            val sampleInserted = wallDb.hermesInboxDao().getItemByRemoteId("m-bench-wall", 750L)
            assertEquals("Synced Item 750", sampleInserted?.title)
        } finally {
            wallDb.close()
        }

        // 2. Measure exact SQLite query counts using Room QueryCallback on in-memory HyloDatabase
        val recording = AtomicBoolean(false)
        val recordedSql = CopyOnWriteArrayList<String>()
        val countingDb = Room.inMemoryDatabaseBuilder(context, HyloDatabase::class.java)
            .addMigrations(
                HyloDatabase.MIGRATION_1_2,
                HyloDatabase.MIGRATION_2_3,
                HyloDatabase.MIGRATION_3_4,
                HyloDatabase.MIGRATION_4_5,
                HyloDatabase.MIGRATION_5_6,
            )
            .setQueryCallback(
                RoomDatabase.QueryCallback { sqlQuery, _ ->
                    if (recording.get()) {
                        recordedSql.add(sqlQuery)
                    }
                },
                Executor { it.run() },
            )
            .allowMainThreadQueries()
            .build()
        val countVault = InMemoryCredentialVault()
        val countRepo = HermesInboxRepository(
            dao = countingDb.hermesInboxDao(),
            credentialVault = countVault,
            apiClient = HermesInboxApiClient(baseOkHttpClient = baseOkHttp),
            sseClient = HermesInboxSseClient(baseOkHttpClient = baseOkHttp, readTimeoutMs = 5_000L),
            nowEpochMs = { fakeClockMs.get() },
        )
        try {
            seed500ExistingItems(countingDb, countVault, "m-bench-count", baseUrl)
            recordedSql.clear()
            recording.set(true)
            val result = countRepo.syncNow("m-bench-count", includeRulesAndEvents = true)
            recording.set(false)
            assertTrue("Expected counting syncNow to succeed, got: ${result.exceptionOrNull()}", result.isSuccess)
        } finally {
            countingDb.close()
        }

        val itemSelects = recordedSql.count {
            it.contains("FROM inbox_items", ignoreCase = true) &&
                it.trimStart().startsWith("SELECT", ignoreCase = true)
        }
        val itemUpdates = recordedSql.count {
            it.contains("inbox_items", ignoreCase = true) &&
                it.trimStart().startsWith("UPDATE", ignoreCase = true)
        }
        val itemInserts = recordedSql.count {
            it.contains("inbox_items", ignoreCase = true) &&
                it.trimStart().startsWith("INSERT", ignoreCase = true)
        }

        println(
            "HERMES_SYNC_BENCHMARK: elapsedMs=$elapsedMs, totalSql=${recordedSql.size}, " +
                "inboxItemsSelects=$itemSelects, inboxItemsUpdates=$itemUpdates, inboxItemsInserts=$itemInserts",
        )

        // Before optimization: 2,000 inbox_items SELECTs (400/page), 7,599 total SQL callbacks, ~1,902 ms.
        // After optimization: 10 batch inbox_items SELECTs (2/page: 1 lookup + 1 localId fetch), concurrent metadata.
        assertEquals("Expected exactly 2 batch SELECTs per page across 5 pages", 10, itemSelects)
    }
}
