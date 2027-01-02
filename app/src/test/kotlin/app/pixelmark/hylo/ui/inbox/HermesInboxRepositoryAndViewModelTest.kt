package app.pixelmark.hylo.ui.inbox

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.HermesInboxDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxPendingMutationEntity
import app.pixelmark.hylo.core.database.entity.InboxScheduleEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiClient
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiException
import app.pixelmark.hylo.core.network.inbox.HermesInboxJson
import app.pixelmark.hylo.core.network.inbox.HermesInboxSseClient
import app.pixelmark.hylo.core.network.inbox.InboxJobRuleUpdateRequest
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.coroutines.CoroutineContext
import java.util.concurrent.Executors
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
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
import org.robolectric.annotation.Config
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class HermesInboxRepositoryAndViewModelTest {

    private val mainDispatcher = UnconfinedTestDispatcher()
    private lateinit var database: HyloDatabase
    private lateinit var machineDao: MachineDao
    private lateinit var inboxDao: HermesInboxDao
    private lateinit var vault: InMemoryCredentialVault
    private lateinit var mockServer: MockWebServer
    private lateinit var repository: HermesInboxRepository

    private val fakeClockMs = AtomicLong(1_798_000_000_000L)
    private val recordedRequests = CopyOnWriteArrayList<Pair<String, String>>()

    @Before
    fun setUp() {
        Dispatchers.setMain(mainDispatcher)
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = HyloDatabase.buildInMemory(context)
        machineDao = database.machineDao()
        inboxDao = database.hermesInboxDao()
        vault = InMemoryCredentialVault()

        mockServer = MockWebServer()
        mockServer.start(InetAddress.getByName("127.0.0.1"), 0)

        val baseOkHttp = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .build()

        repository = HermesInboxRepository(
            dao = inboxDao,
            credentialVault = vault,
            apiClient = HermesInboxApiClient(baseOkHttpClient = baseOkHttp),
            sseClient = HermesInboxSseClient(baseOkHttpClient = baseOkHttp, readTimeoutMs = 3_000L),
            nowEpochMs = { fakeClockMs.get() },
        )
    }

    @After
    fun tearDown() {
        mockServer.shutdown()
        database.close()
        Dispatchers.resetMain()
    }

    private fun serverBaseUrl(): String = mockServer.url("/").toString().trimEnd('/')

    private suspend fun seedPrimaryMachine(machineId: String = "m-inbox-1") {
        machineDao.upsertAsPrimary(
            MachineEntity(
                machineId = machineId,
                displayName = "Aurora Host",
                baseUrl = serverBaseUrl(),
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "Session",
                allowPrivateCleartext = true,
                isPrimary = true,
                createdAtEpochMs = fakeClockMs.get(),
            ),
        )
    }

    @Test
    fun pairServer_storesDeviceTokenInVaultAndPersistsServerRowInRoom() = runTest {
        seedPrimaryMachine("m-pair")
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                recordedRequests.add(path to body)
                return when {
                    path.startsWith("/api/devices/pair") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            {
                              "id": "dev-pixel-9",
                              "device_token": "hi_dev-pixel-9_secret_token_value",
                              "server_id": "srv-aurora",
                              "baseline_item_id": 0,
                              "push_crypto": "aes128gcm",
                              "latest_rev": 5
                            }
                            """.trimIndent(),
                        )
                    path.startsWith("/api/sync") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"items":[],"gone":[],"next_rev":5,"more":false,"rules_version":2,"now":1798000000.0}""")
                    path.startsWith("/api/summary") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            {
                              "views":{"inbox":0,"results":0,"activity":0,"attention":0,"attention_total":0,"starred":0,"snoozed":0,"archive":0},
                              "notify":{"enabled":true,"dnd_active":false,"dnd_hard":false,"muted_all":false,"held":0,"held_quiet":1,"held_digest":2,"digest_next_at":1798010000.0}
                            }
                            """.trimIndent(),
                        )
                    path.startsWith("/api/rules") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"version":2,"global":{"enabled":true,"quiet_breakthrough":"critical"},"schedules":[],"sources":[],"jobs":[],"dnd":{"hard":false}}""")
                    path.startsWith("/api/jobs") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"jobs":[]}""")
                    path.startsWith("/api/notifications") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"events":[],"next_cursor":0,"now":1798000000.0}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val result = repository.pairServer(
            machineId = "m-pair",
            serverUrl = serverBaseUrl(),
            pairCode = "hp_pair_code_123",
            deviceName = "Pixel 9 Pro",
            allowInsecureLanHttp = true,
            cfAccessId = "cf-id-abc",
            cfAccessSecret = "cf-secret-xyz",
        )

        assertTrue("Expected pairing to succeed, got: ${result.exceptionOrNull()}", result.isSuccess)
        val serverEntity = result.getOrThrow()
        assertEquals("m-pair", serverEntity.machineId)
        assertEquals("dev-pixel-9", serverEntity.deviceId)
        assertEquals("Pixel 9 Pro", serverEntity.deviceName)
        assertTrue(serverEntity.hasCfAccess)
        assertEquals(5L, serverEntity.lastSyncRev)
        assertEquals(2, serverEntity.rulesVersion)

        // Verify Room server row matches
        val storedRow = inboxDao.getServer("m-pair")
        assertNotNull(storedRow)
        assertEquals("dev-pixel-9", storedRow?.deviceId)
        assertEquals(1, storedRow?.heldQuietCount)
        assertEquals(2, storedRow?.heldDigestCount)

        // Verify vault holds device token and CF-Access secrets
        val vaultBundle = vault.getInboxCredentials("m-pair")
        assertNotNull(vaultBundle)
        assertEquals("hi_dev-pixel-9_secret_token_value", vaultBundle?.deviceToken)
        assertEquals("cf-id-abc", vaultBundle?.cfAccess?.clientId)
        assertEquals("cf-secret-xyz", vaultBundle?.cfAccess?.clientSecret)
        assertTrue(recordedRequests.any { (path, _) -> path.startsWith("/api/devices/pair") })
    }

    @Test
    fun unpairServer_wipesVaultAndRoomEvenWhenRemoteRevokeFailsOffline() = runTest {
        seedPrimaryMachine("m-unpair")
        vault.saveInboxDeviceToken("m-unpair", "hi_dev1_revoke_me")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-unpair",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-revoke",
                deviceName = "Offline Phone",
                allowInsecureLanHttp = true,
            ),
        )
        inboxDao.upsertItem(
            InboxItemEntity(
                machineId = "m-unpair",
                remoteId = 9001L,
                source = "cron",
                lane = InboxItemEntity.LANE_RESULTS,
                category = "cron",
                title = "Stale Item",
                summary = "Should be wiped on unpair",
                tsEpochSec = 1_798_000_000.0,
                rev = 1L,
            ),
        )
        inboxDao.markDeliverySeenIfNew(
            app.pixelmark.hylo.core.database.entity.InboxSeenDeliveryEntity(
                machineId = "m-unpair",
                dedupKey = "dedup-9001",
                seenAtEpochMs = 1_798_000_000_000L,
            ),
        )
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(503).setBody("""{"error":"offline"}""")
        }

        val unpairResult = repository.unpairServer("m-unpair")
        assertTrue(unpairResult.isSuccess)
        assertNull(inboxDao.getServer("m-unpair"))
        assertNull(vault.getInboxCredentials("m-unpair"))
        assertNull(inboxDao.getItemByRemoteId("m-unpair", 9001L))
        assertEquals(0, inboxDao.observeUnreadInboxCount("m-unpair", 1_798_000_001.0).first())
    }

    @Test
    fun deltaSync_classifiesLanesPreservesCachedBodyHandlesGoneAndUpdatesLastSyncRev() = runTest {
        seedPrimaryMachine("m-sync")
        vault.saveInboxDeviceToken("m-sync", "hi_dev1_sync_token")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-sync",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-1",
                deviceName = "Test Device",
                allowInsecureLanHttp = true,
                lastSyncRev = 0L,
            ),
        )
        // Seed an item that will be removed via `gone` AND an item whose cached body must survive sync.
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = "m-sync",
                    remoteId = 999L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "cron",
                    title = "Stale item to delete",
                    tsEpochSec = 1_797_999_000.0,
                    rev = 1L,
                ),
                InboxItemEntity(
                    machineId = "m-sync",
                    remoteId = 101L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "cron",
                    title = "Nightly Deploy Summary",
                    summary = "Old summary",
                    body = "# Cached Full Markdown Body",
                    bodyContentType = InboxItemEntity.BODY_TYPE_MARKDOWN,
                    tsEpochSec = 1_797_999_500.0,
                    rev = 2L,
                    hasFullBody = true,
                ),
            ),
        )

        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/sync?since_rev=0") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            {
                              "items": [
                                {
                                  "id": 101,
                                  "source": "cron",
                                  "title": "Nightly Deploy Summary",
                                  "summary": "All 14 services healthy",
                                  "status": "ok",
                                  "attention": 0,
                                  "noise": 0,
                                  "group_key": "deploy-nightly",
                                  "group_label": "Deploy Nightly",
                                  "profile": "ops",
                                  "ts": 1798000000.0,
                                  "read": 0,
                                  "starred": 1,
                                  "archived": 0,
                                  "rev": 10
                                },
                                {
                                  "id": 102,
                                  "source": "delivery",
                                  "title": "Morning AI Briefing",
                                  "summary": "5 key model releases overnight",
                                  "status": "info",
                                  "attention": 0,
                                  "noise": 0,
                                  "profile": "default",
                                  "ts": 1798000010.0,
                                  "read": 0,
                                  "extra": {"category": "briefing"},
                                  "rev": 11
                                }
                              ],
                              "gone": [],
                              "next_rev": 11,
                              "more": true,
                              "rules_version": 4,
                              "now": 1798000020.0
                            }
                            """.trimIndent(),
                        )
                    path.startsWith("/api/sync?since_rev=11") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """
                            {
                              "items": [
                                {
                                  "id": 103,
                                  "source": "cron",
                                  "title": "Cache Cleanup Heartbeat",
                                  "summary": "Removed 0 temp files",
                                  "status": "ok",
                                  "attention": 0,
                                  "noise": 1,
                                  "group_key": "cache-cleanup",
                                  "group_label": "Cache Cleanup",
                                  "profile": "ops",
                                  "ts": 1798000020.0,
                                  "read": 0,
                                  "rev": 12
                                }
                              ],
                              "gone": [999],
                              "next_rev": 12,
                              "more": false,
                              "rules_version": 4,
                              "now": 1798000030.0
                            }
                            """.trimIndent(),
                        )
                    path.startsWith("/api/summary") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"views":{"inbox":2,"results":1,"activity":1,"attention":0,"attention_total":0,"starred":1,"snoozed":0,"archive":0}}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val syncResult = repository.syncNow("m-sync", includeRulesAndEvents = false)
        assertTrue("Expected delta sync success, got: ${syncResult.exceptionOrNull()}", syncResult.isSuccess)

        // Verify `gone` deletion
        assertNull(inboxDao.getItemByRemoteId("m-sync", 999L))

        // Verify results lane + preserved cached body
        val resultsItem = inboxDao.getItemByRemoteId("m-sync", 101L)
        assertNotNull(resultsItem)
        assertEquals(InboxItemEntity.LANE_RESULTS, resultsItem?.lane)
        assertEquals("cron", resultsItem?.category)
        assertEquals("All 14 services healthy", resultsItem?.summary)
        assertEquals("# Cached Full Markdown Body", resultsItem?.body)
        assertTrue(resultsItem?.hasFullBody == true)
        assertTrue(resultsItem?.starred == true)

        // Verify delivery lane -> Digests + extra.category extraction
        val digestItem = inboxDao.getItemByRemoteId("m-sync", 102L)
        assertNotNull(digestItem)
        assertEquals(InboxItemEntity.LANE_DELIVERY, digestItem?.lane)
        assertEquals("briefing", digestItem?.category)

        // Verify noise=1 -> Activity lane
        val activityItem = inboxDao.getItemByRemoteId("m-sync", 103L)
        assertNotNull(activityItem)
        assertEquals(InboxItemEntity.LANE_ACTIVITY, activityItem?.lane)
        assertTrue(activityItem?.noise == true)

        // Verify lastSyncRev advanced across both pages
        val updatedServer = inboxDao.getServer("m-sync")
        assertEquals(12L, updatedServer?.lastSyncRev)
        assertEquals(4, updatedServer?.rulesVersion)
        assertNull(updatedServer?.lastSyncError)

        // Verify lane observation queries partition items accurately
        val inboxItems = repository.observeItems(
            machineId = "m-sync",
            lane = InboxItemEntity.LANE_RESULTS,
            nowSec = 1_798_000_050.0,
        ).first()
        assertEquals(listOf(102L, 101L), inboxItems.map { it.remoteId })

        val digestItems = repository.observeItems(
            machineId = "m-sync",
            lane = InboxItemEntity.LANE_DELIVERY,
            filter = HermesInboxRepository.FILTER_BRIEFINGS,
            nowSec = 1_798_000_050.0,
        ).first()
        assertEquals(listOf(102L), digestItems.map { it.remoteId })

        val activityItems = repository.observeItems(
            machineId = "m-sync",
            lane = InboxItemEntity.LANE_ACTIVITY,
            nowSec = 1_798_000_050.0,
        ).first()
        assertEquals(listOf(103L), activityItems.map { it.remoteId })
    }

    @Test
    fun offlineMutations_updateRoomImmediatelyAndReplayOutboxOnNextSync() = runTest {
        seedPrimaryMachine("m-offline")
        vault.saveInboxDeviceToken("m-offline", "hi_dev1_offline_token")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-offline",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-1",
                deviceName = "Offline Device",
                allowInsecureLanHttp = true,
                lastSyncRev = 20L,
            ),
        )
        inboxDao.upsertItem(
            InboxItemEntity(
                machineId = "m-offline",
                remoteId = 501L,
                source = "cron",
                lane = InboxItemEntity.LANE_RESULTS,
                category = "cron",
                title = "Billing Reconciliation",
                summary = "2 discrepancies found",
                tsEpochSec = 1_798_000_000.0,
                read = false,
                starred = false,
                archived = false,
                rev = 20L,
            ),
        )

        val serverOnline = AtomicBoolean(false)
        val replayedPayloads = CopyOnWriteArrayList<String>()

        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                if (!serverOnline.get()) {
                    return MockResponse().setResponseCode(503).setBody("""{"error":"offline"}""")
                }
                return when {
                    path == "/api/items/501" -> {
                        replayedPayloads.add(body)
                        MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                    }
                    path.startsWith("/api/sync") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"items":[],"gone":[],"next_rev":21,"more":false,"rules_version":1,"now":1798000100.0}""")
                    path.startsWith("/api/summary") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"views":{"inbox":0,"results":0,"activity":0,"attention":0,"attention_total":0,"starred":1,"snoozed":1,"archive":1}}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val snoozeTarget = 1_798_010_000.0
        assertTrue(repository.setItemRead("m-offline", 501L, read = true).isSuccess)
        assertTrue(repository.setItemStarred("m-offline", 501L, starred = true).isSuccess)
        assertTrue(repository.snoozeItem("m-offline", 501L, snoozedUntilEpochSec = snoozeTarget).isSuccess)
        assertEquals(snoozeTarget, inboxDao.getItemByRemoteId("m-offline", 501L)?.snoozedUntilEpochSec)
        assertTrue(repository.setItemArchived("m-offline", 501L, archived = true).isSuccess)

        // Room reflects all four mutations immediately while offline (archiving clears snooze per WIRE-CONTRACT §4).
        val localItem = inboxDao.getItemByRemoteId("m-offline", 501L)
        assertNotNull(localItem)
        assertTrue(localItem?.read == true)
        assertTrue(localItem?.starred == true)
        assertNull(localItem?.snoozedUntilEpochSec)
        assertTrue(localItem?.archived == true)

        // All four mutations remain durably queued in Room outbox
        assertEquals(4, repository.observePendingMutationCount("m-offline").first())
        assertTrue(replayedPayloads.isEmpty())

        // Bring server online and trigger syncNow: outbox replays in FIFO order before /api/sync
        serverOnline.set(true)
        val syncResult = repository.syncNow("m-offline", includeRulesAndEvents = false)
        assertTrue("Expected replay + sync success, got: ${syncResult.exceptionOrNull()}", syncResult.isSuccess)

        assertEquals(0, repository.observePendingMutationCount("m-offline").first())
        assertEquals(4, replayedPayloads.size)

        assertEquals(true, HermesInboxJson.parseToJsonElement(replayedPayloads[0]).jsonObject["read"]?.jsonPrimitive?.booleanOrNull)
        assertEquals(true, HermesInboxJson.parseToJsonElement(replayedPayloads[1]).jsonObject["starred"]?.jsonPrimitive?.booleanOrNull)
        assertEquals(snoozeTarget, HermesInboxJson.parseToJsonElement(replayedPayloads[2]).jsonObject["snoozed_until"]?.jsonPrimitive?.doubleOrNull)
        assertEquals(true, HermesInboxJson.parseToJsonElement(replayedPayloads[3]).jsonObject["archived"]?.jsonPrimitive?.booleanOrNull)
    }

    @Test
    fun fetchItemDetail_detectsHtmlAndCachesBodyAndTokenMetrics() = runTest {
        seedPrimaryMachine("m-detail")
        vault.saveInboxDeviceToken("m-detail", "hi_dev1_detail_token")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-detail",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-1",
                deviceName = "Detail Device",
                allowInsecureLanHttp = true,
            ),
        )

        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return if (request.path == "/api/items/77") {
                    MockResponse().setResponseCode(200).setBody(
                        """
                        {
                          "id": 77,
                          "source": "delivery",
                          "source_ref": "deliveries/77.html",
                          "title": "Weekly Executive Digest",
                          "summary": "Revenue up 12%",
                          "body": "<!DOCTYPE html><html><body><h1>Weekly Executive Digest</h1></body></html>",
                          "status": "info",
                          "attention": 0,
                          "noise": 0,
                          "profile": "default",
                          "ts": 1798000000.0,
                          "model": "claude-sonnet-4",
                          "cost_usd": 0.042,
                          "tokens_in": 4200,
                          "tokens_out": 850,
                          "extra": {"category": "digest"}
                        }
                        """.trimIndent(),
                    )
                } else {
                    MockResponse().setResponseCode(404)
                }
            }
        }

        val detailResult = repository.fetchItemDetail("m-detail", 77L)
        assertTrue(detailResult.isSuccess)
        val item = detailResult.getOrThrow()
        assertEquals(InboxItemEntity.BODY_TYPE_HTML, item.bodyContentType)
        assertTrue(item.hasFullBody)
        assertEquals(4200L, item.tokensIn)
        assertEquals(850L, item.tokensOut)
        assertEquals(0.042, item.costUsd ?: 0.0, 0.0001)
    }

    @Test
    fun viewModel_filtersLanesAndSupportsUndoOfArchive() = runTest {
        seedPrimaryMachine("m-vm")
        vault.saveInboxDeviceToken("m-vm", "hi_dev1_vm_token")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-vm",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-1",
                deviceName = "VM Device",
                allowInsecureLanHttp = true,
            ),
        )
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = "m-vm",
                    remoteId = 1L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "cron",
                    title = "Deploy Failure Alert",
                    summary = "API pod CrashLoopBackOff",
                    attention = true,
                    profileName = "ops",
                    tsEpochSec = 1_798_000_000.0,
                    rev = 1L,
                ),
                InboxItemEntity(
                    machineId = "m-vm",
                    remoteId = 2L,
                    source = "delivery",
                    lane = InboxItemEntity.LANE_DELIVERY,
                    category = "report",
                    title = "Q4 Security Audit Report",
                    summary = "Zero critical findings",
                    profileName = "sec",
                    tsEpochSec = 1_798_000_010.0,
                    rev = 2L,
                ),
            ),
        )
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
        }

        val viewModel = HermesInboxViewModel(
            machineDao = machineDao,
            repository = repository,
        )
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        // Advance until initial Room emissions arrive (One Door unified Inbox shows results + delivery together)
        val initialState = viewModel.uiState.first { it.isPaired && it.items.size == 2 }
        assertEquals("m-vm", initialState.machineId)
        assertEquals(2, initialState.unreadInboxCount)
        assertEquals(0, initialState.unreadDigestsCount)
        assertEquals(1, initialState.unreadAttentionCount)
        assertEquals(listOf(2L, 1L), initialState.items.map { it.remoteId })
        assertEquals(1L, initialState.latestUnreadExplicitItem?.remoteId)

        // Composable Type filter inside unified Inbox -> Reports
        viewModel.selectTypeFilter("report")
        val reportState = viewModel.uiState.first {
            it.selectedTypeFilter == "report" && it.items.map { item -> item.remoteId } == listOf(2L)
        }
        assertEquals("report", reportState.selectedTypeFilter)
        viewModel.selectTypeFilter(null)

        // Switch to Digests -> Reports (legacy deep-link compatibility)
        viewModel.selectLane(InboxWorkspaceLane.DIGESTS)
        viewModel.selectDigestFilter(DigestCategoryChip.REPORTS)
        val digestState = viewModel.uiState.first {
            it.selectedLane == InboxWorkspaceLane.DIGESTS && it.items.map { item -> item.remoteId } == listOf(2L)
        }
        assertEquals(DigestCategoryChip.REPORTS, digestState.digestFilter)

        // Switch back to unified Inbox, archive item 1, then undo
        viewModel.selectLane(InboxWorkspaceLane.INBOX)
        viewModel.selectInboxFilter(InboxFilterChip.ALL)
        viewModel.uiState.first { it.selectedLane == InboxWorkspaceLane.INBOX && it.items.size == 2 }

        viewModel.setItemArchived(1L, archived = true)
        viewModel.uiState.first { it.items.map { item -> item.remoteId } == listOf(2L) }

        viewModel.undoLastItemAction()
        val restoredState = viewModel.uiState.first { it.items.map { item -> item.remoteId } == listOf(2L, 1L) }
        assertFalse(restoredState.items.first { it.remoteId == 1L }.archived)

        collector.cancel()
    }

    @Test
    fun chatHandoffPromptHelpers_produceConciseContextRichPrompts() {
        val digestItem = InboxItemEntity(
            machineId = "m-1",
            remoteId = 42L,
            source = "delivery",
            lane = InboxItemEntity.LANE_DELIVERY,
            category = "report",
            title = "Weekly Infrastructure Cost Report",
            summary = "GPU cluster spend rose 18% week-over-week.",
            body = "<div><h2>Top Movers</h2><p>Training jobs accounted for 72% of total spend.</p></div>",
            bodyContentType = InboxItemEntity.BODY_TYPE_HTML,
            status = "warn",
            attention = true,
            groupLabel = "FinOps",
            profileName = "ops",
            hasFullBody = true,
        )

        val discussPrompt = HermesInboxRepository.buildDiscussInChatPrompt(digestItem)
        assertTrue(discussPrompt.contains("Weekly Infrastructure Cost Report"))
        assertTrue(discussPrompt.contains("FinOps"))
        assertTrue(discussPrompt.contains("GPU cluster spend rose 18%"))
        assertTrue(discussPrompt.contains("Training jobs accounted for 72%"))
        assertFalse("HTML tags should be stripped for clean chat prompts", discussPrompt.contains("<div>"))
        assertTrue(discussPrompt.contains("Needs attention"))

        val routinePrompt = HermesInboxRepository.buildInvestigateRoutinePrompt(
            jobName = "Nightly Postgres Backup",
            schedule = "0 3 * * *",
            errorText = "pg_dump: connection to server failed: timeout expired",
            lastOutput = "Starting backup for db_prod at 03:00 UTC...",
        )
        assertTrue(routinePrompt.contains("Nightly Postgres Backup"))
        assertTrue(routinePrompt.contains("0 3 * * *"))
        assertTrue(routinePrompt.contains("pg_dump: connection to server failed"))
        assertTrue(routinePrompt.contains("Starting backup for db_prod"))
        assertTrue(routinePrompt.contains("root cause"))
    }

    @Test
    fun syncNow_200ItemPageIssuesSingleBatchLookupAndPreservesCachedDetailFields() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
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

        try {
            val countingDao = countingDb.hermesInboxDao()
            val localVault = InMemoryCredentialVault()
            val baseOkHttp = OkHttpClient.Builder()
                .connectTimeout(3, TimeUnit.SECONDS)
                .readTimeout(3, TimeUnit.SECONDS)
                .writeTimeout(3, TimeUnit.SECONDS)
                .build()
            val localRepo = HermesInboxRepository(
                dao = countingDao,
                credentialVault = localVault,
                apiClient = HermesInboxApiClient(baseOkHttpClient = baseOkHttp),
                sseClient = HermesInboxSseClient(baseOkHttpClient = baseOkHttp, readTimeoutMs = 3_000L),
                nowEpochMs = { fakeClockMs.get() },
            )

            countingDb.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-batch-sync",
                    displayName = "Batch Host",
                    baseUrl = serverBaseUrl(),
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "Session",
                    allowPrivateCleartext = true,
                    isPrimary = true,
                    createdAtEpochMs = fakeClockMs.get(),
                ),
            )
            localVault.saveInboxDeviceToken("m-batch-sync", "hi_batch_token")
            countingDao.upsertServer(
                InboxServerEntity(
                    machineId = "m-batch-sync",
                    serverUrl = serverBaseUrl(),
                    deviceId = "dev-batch",
                    deviceName = "Batch Device",
                    allowInsecureLanHttp = true,
                    lastSyncRev = 0L,
                ),
            )

            // Pre-seed 100 items with cached detail fields that must survive delta sync.
            countingDao.upsertItems(
                (1L..100L).map { id ->
                    InboxItemEntity(
                        machineId = "m-batch-sync",
                        remoteId = id,
                        source = "cron",
                        sourceRef = "cron://job/$id",
                        lane = InboxItemEntity.LANE_RESULTS,
                        category = "cron",
                        title = "Cached Title $id",
                        summary = "Old summary $id",
                        body = "Detailed cached markdown body for item $id",
                        bodyContentType = InboxItemEntity.BODY_TYPE_MARKDOWN,
                        tokensIn = 1000L + id,
                        tokensOut = 200L + id,
                        diffJson = """{"added":$id,"removed":0}""",
                        tsEpochSec = 1_797_990_000.0 + id,
                        rev = id,
                        hasFullBody = true,
                    )
                },
            )
            val originalLocalIds = countingDao.getItemsByRemoteIds("m-batch-sync", (1L..100L).toList())
                .associate { it.remoteId to it.localId }

            val itemsJson = (1L..200L).joinToString(separator = ",") { id ->
                """{"id":$id,"source":"cron","lane":"results","title":"Synced Title $id","summary":"Fresh summary $id","status":"ok","attention":0,"noise":0,"group_key":"g1","group_label":"Group 1","profile":"default","ts":${1798000000.0 + id},"read":0,"starred":0,"archived":0,"rev":${500 + id},"touch_at":${1798000000.0 + id},"extra":{}}"""
            }
            mockServer.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path.startsWith("/api/sync") -> MockResponse().setResponseCode(200)
                            .setBody("""{"items":[$itemsJson],"gone":[],"next_rev":700,"more":false,"rules_version":1,"now":1798000500.0}""")
                        path.startsWith("/api/summary") -> MockResponse().setResponseCode(200)
                            .setBody("""{"views":{"inbox":200,"results":200,"activity":0,"attention":0,"attention_total":0,"starred":0,"snoozed":0,"archive":0},"notify":{"enabled":true,"dnd_active":false,"dnd_hard":false,"muted_all":false,"held":0,"held_quiet":0,"held_digest":0}}""")
                        else -> MockResponse().setResponseCode(404)
                    }
                }
            }

            recordedSql.clear()
            recording.set(true)
            val result = localRepo.syncNow("m-batch-sync", includeRulesAndEvents = false)
            recording.set(false)

            assertTrue("Expected syncNow to succeed, got: ${result.exceptionOrNull()}", result.isSuccess)

            val itemSelects = recordedSql.filter {
                it.trimStart().startsWith("SELECT", ignoreCase = true) &&
                    it.contains("FROM inbox_items", ignoreCase = true)
            }
            // Exactly 2 SELECTs on inbox_items: 1 batch SELECT * in syncNow + 1 batch SELECT remoteId, localId in upsertItems.
            assertEquals("Expected 2 batch SELECTs instead of 400 per-item SELECTs, got: $itemSelects", 2, itemSelects.size)
            assertTrue(itemSelects.all { it.contains("remoteId IN (", ignoreCase = true) })
            assertTrue(itemSelects.none { it.contains("LIMIT 1", ignoreCase = true) })

            // Verify cached detail fields and localId survived on updated rows.
            val updated42 = countingDao.getItemByRemoteId("m-batch-sync", 42L)
            assertNotNull(updated42)
            assertEquals(originalLocalIds[42L], updated42!!.localId)
            assertEquals("Synced Title 42", updated42.title)
            assertEquals("Fresh summary 42", updated42.summary)
            assertEquals("Detailed cached markdown body for item 42", updated42.body)
            assertEquals("""{"added":42,"removed":0}""", updated42.diffJson)
            assertEquals(1042L, updated42.tokensIn)
            assertEquals(242L, updated42.tokensOut)
            assertEquals("cron://job/42", updated42.sourceRef)
            assertTrue(updated42.hasFullBody)

            // Verify newly inserted rows exist.
            val inserted150 = countingDao.getItemByRemoteId("m-batch-sync", 150L)
            assertNotNull(inserted150)
            assertEquals("Synced Title 150", inserted150!!.title)
            assertFalse(inserted150.hasFullBody)
        } finally {
            countingDb.close()
        }
    }

    @Test
    fun syncNow_postDeltaMetadataFetchesOverlapConcurrentlyAndFinishUnder350ms() = runBlocking {
        seedPrimaryMachine("m-parallel")
        vault.saveInboxDeviceToken("m-parallel", "hi_parallel_token")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-parallel",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-parallel",
                deviceName = "Parallel Device",
                allowInsecureLanHttp = true,
                lastSyncRev = 0L,
            ),
        )

        val inFlight = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val endpointDelayMs = 150L

        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path.startsWith("/api/sync")) {
                    return MockResponse().setResponseCode(200)
                        .setBody("""{"items":[],"gone":[],"next_rev":1,"more":false,"rules_version":2,"now":1798000000.0}""")
                }
                val current = inFlight.incrementAndGet()
                maxConcurrent.accumulateAndGet(current, ::maxOf)
                try {
                    Thread.sleep(endpointDelayMs)
                    return when {
                        path.startsWith("/api/summary") -> MockResponse().setResponseCode(200).setBody(
                            """{"views":{"inbox":0,"results":0,"activity":0,"attention":0,"attention_total":0,"starred":0,"snoozed":0,"archive":0},"notify":{"enabled":true,"dnd_active":false,"dnd_hard":false,"muted_all":false,"held":0,"held_quiet":3,"held_digest":4,"digest_next_at":1798010000.0}}""",
                        )
                        path.startsWith("/api/rules") -> MockResponse().setResponseCode(200).setBody(
                            """{"version":2,"global":{"enabled":true,"quiet_breakthrough":"critical"},"schedules":[],"sources":[],"jobs":[{"profile":"default","job_id":"job-1","class_override":"critical","mode":"digest","always_push_failures":true,"collapse_repeat_alerts":true,"exclude_noise":true}],"dnd":{"hard":false}}""",
                        )
                        path.startsWith("/api/jobs") -> MockResponse().setResponseCode(200).setBody(
                            """{"jobs":[{"id":"job-1","name":"Nightly Check","profile":"default","schedule_display":"0 2 * * *","deliver_display":"inbox","inferred_class":"routine","mode":"failures","runs_24h":2,"failed_24h":0}]}""",
                        )
                        path.startsWith("/api/notifications") -> MockResponse().setResponseCode(200).setBody(
                            """{"events":[{"id":77,"item_id":10,"profile":"default","job_id":"job-1","source":"cron","kind":"item","severity":"info","title":"Check OK","channel":"push","decision":"pushed","reason":"ok","created_at":1798000000.0}],"next_cursor":77,"now":1798000000.0}""",
                        )
                        else -> MockResponse().setResponseCode(404)
                    }
                } finally {
                    inFlight.decrementAndGet()
                }
            }
        }

        val startNs = System.nanoTime()
        val result = repository.syncNow("m-parallel", includeRulesAndEvents = true)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L

        assertTrue("Expected syncNow to succeed, got: ${result.exceptionOrNull()}", result.isSuccess)
        assertEquals(
            "Expected all 4 metadata requests to overlap concurrently",
            4,
            maxConcurrent.get(),
        )
        assertTrue(
            "Expected concurrent metadata fetch to finish under 350 ms (was ${elapsedMs} ms)",
            elapsedMs < 350L,
        )

        // Verify deterministic persistence order preserved rulesByJobKey override and jobNamesByKey label.
        val jobRule = inboxDao.getJobRule("m-parallel", "default", "job-1")
        assertNotNull(jobRule)
        assertEquals("critical", jobRule!!.classOverride)
        val events = inboxDao.observeNotificationEvents("m-parallel").first()
        assertEquals(1, events.size)
        assertEquals("Nightly Check", events.single().jobLabel)
    }

    @Test
    fun syncNow_releasesSyncMutexDuringPostDeltaAndGuardsQueuedMuteAndJobRuleMutations() = runBlocking {
        val machineId = "m-concurrency"
        seedPrimaryMachine(machineId)
        vault.saveInboxDeviceToken(machineId, "hi_concurrency_token")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = machineId,
                serverUrl = serverBaseUrl(),
                deviceId = "dev-conc",
                deviceName = "Conc Device",
                allowInsecureLanHttp = true,
                lastSyncRev = 0L,
            ),
        )
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = machineId,
                    remoteId = 101L,
                    source = "cron",
                    title = "Concurrent Item",
                    tsEpochSec = 1_798_000_000.0,
                ),
            ),
        )
        inboxDao.replaceJobRules(
            machineId,
            listOf(
                InboxJobRuleEntity(
                    machineId = machineId,
                    profileName = "default",
                    jobId = "job-1",
                    jobName = "Nightly Job",
                    mode = InboxJobRuleEntity.MODE_FAILURES,
                ),
            ),
        )

        val metadataInFlightLatch = CountDownLatch(4)
        val releaseMetadataLatch = CountDownLatch(1)
        val itemPatchCompletedWhileMetadataInFlight = AtomicBoolean(false)

        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/sync") -> MockResponse().setResponseCode(200)
                        .setBody("""{"items":[],"gone":[],"next_rev":2,"more":false,"rules_version":1,"now":1798000000.0}""")
                    path.startsWith("/api/items/101") -> {
                        // Record that outbox flush acquired syncMutex and hit the server BEFORE metadata released!
                        if (releaseMetadataLatch.count > 0L) {
                            itemPatchCompletedWhileMetadataInFlight.set(true)
                        }
                        MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                    }
                    path.startsWith("/api/rules/mute-all") || path.startsWith("/api/rules/jobs") -> {
                        // Return 503 so KIND_MUTE_ALL and KIND_JOB_RULE remain queued in inbox_pending_mutations.
                        MockResponse().setResponseCode(503).setBody("""{"error":"transient_unavailable"}""")
                    }
                    path.startsWith("/api/summary") -> {
                        metadataInFlightLatch.countDown()
                        releaseMetadataLatch.await(5, TimeUnit.SECONDS)
                        // Stale response with mute_all_until = null
                        MockResponse().setResponseCode(200).setBody(
                            """{"views":{"inbox":1,"results":1,"activity":0,"attention":0,"attention_total":0,"starred":0,"snoozed":0,"archive":0},"notify":{"enabled":true,"dnd_active":false,"dnd_hard":false,"muted_all":false,"mute_all_until":null,"held":0,"held_quiet":5,"held_digest":1}}""",
                        )
                    }
                    path.startsWith("/api/rules") -> {
                        metadataInFlightLatch.countDown()
                        releaseMetadataLatch.await(5, TimeUnit.SECONDS)
                        // Stale response with mute_all_until = null and job-1 mode = "failures"
                        MockResponse().setResponseCode(200).setBody(
                            """{"version":1,"global":{"enabled":true,"quiet_breakthrough":"critical"},"schedules":[],"sources":[],"jobs":[{"profile":"default","job_id":"job-1","mode":"failures"}],"dnd":{"hard":false}}""",
                        )
                    }
                    path.startsWith("/api/jobs") -> {
                        metadataInFlightLatch.countDown()
                        releaseMetadataLatch.await(5, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"jobs":[{"id":"job-1","name":"Nightly Job","profile":"default","schedule_display":"0 2 * * *","deliver_display":"inbox","inferred_class":"routine","mode":"failures","runs_24h":3,"failed_24h":0}]}""",
                        )
                    }
                    path.startsWith("/api/notifications") -> {
                        metadataInFlightLatch.countDown()
                        releaseMetadataLatch.await(5, TimeUnit.SECONDS)
                        MockResponse().setResponseCode(200).setBody(
                            """{"events":[{"id":88,"item_id":101,"profile":"default","job_id":"job-1","source":"cron","kind":"item","severity":"info","title":"Nightly OK","channel":"push","decision":"pushed","reason":"ok","created_at":1798000000.0}],"next_cursor":88,"now":1798000000.0}""",
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val syncDeferred = async(Dispatchers.IO) {
            repository.syncNow(machineId, includeRulesAndEvents = true)
        }

        // Wait until all 4 post-delta HTTP calls are actively in flight.
        assertTrue(
            "Timed out waiting for post-delta metadata calls to start",
            metadataInFlightLatch.await(5, TimeUnit.SECONDS),
        )

        // 1. Verify tryFlushPendingMutations can acquire syncMutexFor(machineId) while metadata HTTP is in flight.
        val readResult = repository.setItemRead(machineId, 101L, true)
        assertTrue(readResult.isSuccess)
        assertTrue(
            "Expected tryFlushPendingMutations to replay PATCH /api/items/101 while metadata HTTP calls were in flight",
            itemPatchCompletedWhileMetadataInFlight.get(),
        )

        // 2. Enqueue KIND_MUTE_ALL and KIND_JOB_RULE (server returns 503 so they stay queued in Room).
        val muteResult = repository.muteAll(machineId, durationSeconds = 3600.0)
        assertTrue(muteResult.isSuccess)
        val expectedMuteUntil = inboxDao.getServer(machineId)?.muteAllUntilEpochSec
        assertNotNull("Expected optimistic muteAllUntilEpochSec to be set", expectedMuteUntil)

        val ruleResult = repository.updateJobRule(
            machineId = machineId,
            profileName = "default",
            jobId = "job-1",
            update = InboxJobRuleUpdateRequest(mode = InboxJobRuleEntity.MODE_QUIET),
        )
        assertTrue(ruleResult.isSuccess)

        // 3. Release the stale metadata HTTP responses and await syncNow completion.
        releaseMetadataLatch.countDown()
        val syncResult = syncDeferred.await()
        assertTrue("Expected syncNow to succeed, got: ${syncResult.exceptionOrNull()}", syncResult.isSuccess)

        // 4. Verify stale metadata responses did NOT overwrite queued local mute or job rule changes.
        val serverAfterSync = inboxDao.getServer(machineId)!!
        assertEquals(
            "Stale /api/summary and /api/rules must not overwrite queued KIND_MUTE_ALL",
            expectedMuteUntil,
            serverAfterSync.muteAllUntilEpochSec,
        )
        assertEquals("Non-conflicting summary fields should still update", 5, serverAfterSync.heldQuietCount)

        val jobRuleAfterSync = inboxDao.getJobRule(machineId, "default", "job-1")!!
        assertEquals(
            "Stale /api/jobs and /api/rules must not overwrite queued KIND_JOB_RULE",
            InboxJobRuleEntity.MODE_QUIET,
            jobRuleAfterSync.mode,
        )

        // 5. Verify notification events still received jobNamesByKey label even when job rules replacement was skipped.
        val events = inboxDao.observeNotificationEvents(machineId).first()
        assertEquals(1, events.size)
        assertEquals("Nightly Job", events.single().jobLabel)
    }

    @Test
    fun filterSettersAndResetCallbacks_preserveSelectedLaneInInboxAndActivity() = runTest {
        seedPrimaryMachine("m-reset")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-reset",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-reset",
                deviceName = "Pixel",
                allowInsecureLanHttp = true,
            ),
        )
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = "m-reset",
                    remoteId = 10L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    title = "Inbox Attention Item",
                    attention = true,
                    tsEpochSec = 1_798_000_000.0,
                    rev = 1L,
                ),
                InboxItemEntity(
                    machineId = "m-reset",
                    remoteId = 11L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_ACTIVITY,
                    title = "Activity Attention Item",
                    attention = true,
                    tsEpochSec = 1_798_000_010.0,
                    rev = 2L,
                ),
            ),
        )

        val viewModel = HermesInboxViewModel(
            machineDao = machineDao,
            repository = repository,
        )
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }
        val context = ApplicationProvider.getApplicationContext<Context>()

        viewModel.uiState.first { it.isPaired && it.selectedLane == InboxWorkspaceLane.INBOX }

        // Direct filter setters must not mutate selectedLane.
        viewModel.selectDigestFilter(DigestCategoryChip.REPORTS)
        viewModel.selectActivityFilter(ActivityFilterChip.STARRED)
        val stillInbox = viewModel.uiState.first {
            it.digestFilter == DigestCategoryChip.REPORTS && it.activityFilter == ActivityFilterChip.STARRED
        }
        assertEquals(InboxWorkspaceLane.INBOX, stillInbox.selectedLane)

        // Resetting from Inbox via bindings (same sequence as empty-state Clear filters / Reset chip) stays in Inbox.
        viewModel.selectInboxFilter(InboxFilterChip.ATTENTION)
        val inboxFiltered = viewModel.uiState.first { it.inboxFilter == InboxFilterChip.ATTENTION }
        val inboxBindings = buildInboxHubBindings(
            context = context,
            uiState = inboxFiltered,
            viewModel = viewModel,
            pushTransport = null,
        )
        inboxBindings.onSelectFilter(InboxWorkspaceFilter.ALL)
        inboxBindings.onSelectDigestCategory(null)
        val inboxAfterReset = viewModel.uiState.first {
            it.inboxFilter == InboxFilterChip.ALL && it.digestFilter == DigestCategoryChip.ALL
        }
        assertEquals(InboxWorkspaceLane.INBOX, inboxAfterReset.selectedLane)

        // Resetting from Activity via bindings stays in Activity and clears activityFilter.
        viewModel.selectLane(InboxWorkspaceLane.ACTIVITY)
        viewModel.selectActivityFilter(ActivityFilterChip.ATTENTION)
        viewModel.selectDigestFilter(DigestCategoryChip.DIGESTS)
        val activityFiltered = viewModel.uiState.first {
            it.selectedLane == InboxWorkspaceLane.ACTIVITY &&
                it.activityFilter == ActivityFilterChip.ATTENTION &&
                it.digestFilter == DigestCategoryChip.DIGESTS
        }
        val activityBindings = buildInboxHubBindings(
            context = context,
            uiState = activityFiltered,
            viewModel = viewModel,
            pushTransport = null,
        )
        activityBindings.onSelectFilter(InboxWorkspaceFilter.ALL)
        activityBindings.onSelectDigestCategory(null)
        val activityAfterReset = viewModel.uiState.first {
            it.activityFilter == ActivityFilterChip.ALL && it.digestFilter == DigestCategoryChip.ALL
        }
        assertEquals(InboxWorkspaceLane.ACTIVITY, activityAfterReset.selectedLane)

        collector.cancel()
    }

    @Test
    fun activityLane_supportsAttentionStarredArchiveAndIndependentLatestPerJob() = runTest {
        seedPrimaryMachine("m-act")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-act",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-act",
                deviceName = "Pixel",
                allowInsecureLanHttp = true,
            ),
        )
        inboxDao.upsertItems(
            listOf(
                // Non-activity items that must never leak into Activity lane filters.
                InboxItemEntity(
                    machineId = "m-act",
                    remoteId = 1L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    title = "Inbox Attention Starred",
                    attention = true,
                    starred = true,
                    tsEpochSec = 1_798_000_100.0,
                    rev = 1L,
                ),
                InboxItemEntity(
                    machineId = "m-act",
                    remoteId = 2L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    title = "Inbox Archived",
                    archived = true,
                    tsEpochSec = 1_798_000_090.0,
                    rev = 2L,
                ),
                // Two attention runs for the same Activity job to verify LATEST_PER_JOB collapsing.
                InboxItemEntity(
                    machineId = "m-act",
                    remoteId = 10L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_ACTIVITY,
                    groupKey = "nightly-sync",
                    profileName = "ops",
                    title = "Nightly Sync Run #2",
                    attention = true,
                    tsEpochSec = 1_798_000_080.0,
                    rev = 3L,
                ),
                InboxItemEntity(
                    machineId = "m-act",
                    remoteId = 11L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_ACTIVITY,
                    groupKey = "nightly-sync",
                    profileName = "ops",
                    title = "Nightly Sync Run #1",
                    attention = true,
                    tsEpochSec = 1_798_000_070.0,
                    rev = 4L,
                ),
                InboxItemEntity(
                    machineId = "m-act",
                    remoteId = 12L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_ACTIVITY,
                    groupKey = "cleanup",
                    profileName = "ops",
                    title = "Cleanup Starred Run",
                    starred = true,
                    tsEpochSec = 1_798_000_060.0,
                    rev = 5L,
                ),
                InboxItemEntity(
                    machineId = "m-act",
                    remoteId = 13L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_ACTIVITY,
                    groupKey = "legacy",
                    profileName = "ops",
                    title = "Legacy Archived Run",
                    archived = true,
                    tsEpochSec = 1_798_000_050.0,
                    rev = 6L,
                ),
            ),
        )

        // Repository-level check for FILTER_ATTENTION in LANE_ACTIVITY.
        val repoAttention = repository.observeItems(
            machineId = "m-act",
            lane = InboxItemEntity.LANE_ACTIVITY,
            filter = HermesInboxRepository.FILTER_ATTENTION,
            nowSec = 1_798_000_200.0,
        ).first()
        assertEquals(listOf(10L, 11L), repoAttention.map { it.remoteId })

        val viewModel = HermesInboxViewModel(
            machineDao = machineDao,
            repository = repository,
        )
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }
        val context = ApplicationProvider.getApplicationContext<Context>()

        viewModel.selectLane(InboxWorkspaceLane.ACTIVITY)
        val activityAllCollapsed = viewModel.uiState.first {
            it.selectedLane == InboxWorkspaceLane.ACTIVITY && it.items.map { item -> item.remoteId } == listOf(10L, 12L)
        }
        assertTrue(activityAllCollapsed.activityLatestPerJob)
        assertEquals(ActivityFilterChip.ALL, activityAllCollapsed.activityFilter)

        // Select ATTENTION via bindings -> stays in ACTIVITY, applies LATEST_PER_JOB collapse.
        buildInboxHubBindings(context, activityAllCollapsed, viewModel, pushTransport = null)
            .onSelectFilter(InboxWorkspaceFilter.ATTENTION)
        val attentionCollapsed = viewModel.uiState.first {
            it.activityFilter == ActivityFilterChip.ATTENTION && it.items.map { item -> item.remoteId } == listOf(10L)
        }
        assertEquals(InboxWorkspaceLane.ACTIVITY, attentionCollapsed.selectedLane)
        assertTrue(attentionCollapsed.activityLatestPerJob)

        val collapsedWorkspace = mapToWorkspaceState(
            uiState = attentionCollapsed,
            profiles = emptyList(),
            fallbackGatewayItems = emptyList(),
        )
        assertEquals(InboxWorkspaceFilter.ATTENTION, collapsedWorkspace.activeFilter)
        assertTrue(collapsedWorkspace.activityLatestPerJob)

        // Toggle LATEST_PER_JOB off while ATTENTION is active -> both runs appear, ATTENTION remains active.
        buildInboxHubBindings(context, attentionCollapsed, viewModel, pushTransport = null)
            .onSelectFilter(InboxWorkspaceFilter.LATEST_PER_JOB)
        val attentionExpanded = viewModel.uiState.first {
            !it.activityLatestPerJob && it.items.map { item -> item.remoteId } == listOf(10L, 11L)
        }
        assertEquals(InboxWorkspaceLane.ACTIVITY, attentionExpanded.selectedLane)
        assertEquals(ActivityFilterChip.ATTENTION, attentionExpanded.activityFilter)

        val expandedWorkspace = mapToWorkspaceState(
            uiState = attentionExpanded,
            profiles = emptyList(),
            fallbackGatewayItems = emptyList(),
        )
        assertEquals(InboxWorkspaceFilter.ATTENTION, expandedWorkspace.activeFilter)
        assertFalse(expandedWorkspace.activityLatestPerJob)

        // STARRED in Activity returns only Activity starred items and keeps activityLatestPerJob = false.
        buildInboxHubBindings(context, attentionExpanded, viewModel, pushTransport = null)
            .onSelectFilter(InboxWorkspaceFilter.STARRED)
        val starredState = viewModel.uiState.first {
            it.activityFilter == ActivityFilterChip.STARRED && it.items.map { item -> item.remoteId } == listOf(12L)
        }
        assertEquals(InboxWorkspaceLane.ACTIVITY, starredState.selectedLane)
        assertFalse(starredState.activityLatestPerJob)

        // ARCHIVE in Activity returns only Activity archived items and keeps activityLatestPerJob = false.
        buildInboxHubBindings(context, starredState, viewModel, pushTransport = null)
            .onSelectFilter(InboxWorkspaceFilter.ARCHIVE)
        val archivedState = viewModel.uiState.first {
            it.activityFilter == ActivityFilterChip.ARCHIVE && it.items.map { item -> item.remoteId } == listOf(13L)
        }
        assertEquals(InboxWorkspaceLane.ACTIVITY, archivedState.selectedLane)
        assertFalse(archivedState.activityLatestPerJob)

        collector.cancel()
    }

    @Test
    fun formatError_mapsHermesInboxApiExceptionsToPlainLanguageAndRedactsSecrets() {
        val viewModel = HermesInboxViewModel(
            machineDao = machineDao,
            repository = repository,
        )

        assertTrue(
            viewModel.formatError(HermesInboxApiException.Unauthorized())
                .contains("device token is no longer valid", ignoreCase = true),
        )
        assertTrue(
            viewModel.formatError(HermesInboxApiException.Forbidden())
                .contains("Access to Hermes Inbox was denied", ignoreCase = true),
        )
        assertTrue(
            viewModel.formatError(
                HermesInboxApiException.SecurityBlocked(
                    message = "CF redirect",
                    cloudflareAccessLocation = "https://team.cloudflareaccess.com/cdn-cgi/access/login",
                ),
            ).contains("Cloudflare Access blocked", ignoreCase = true),
        )
        assertTrue(
            viewModel.formatError(
                HermesInboxApiException.SecurityBlocked(message = "Cleartext rejected"),
            ).contains("security policy", ignoreCase = true),
        )
        assertTrue(
            viewModel.formatError(HermesInboxApiException.NetworkError("SocketTimeoutException"))
                .contains("Couldn't reach your Hermes Inbox server", ignoreCase = true),
        )
        assertTrue(
            viewModel.formatError(HermesInboxApiException.HttpError(502, "Bad Gateway"))
                .contains("HTTP 502"),
        )
        assertTrue(
            viewModel.formatError(HermesInboxApiException.HttpError(404, "Not Found"))
                .contains("HTTP 404"),
        )
        assertTrue(
            viewModel.formatError(HermesInboxApiException.HttpError(429, "Rate Limited"))
                .contains("HTTP 429"),
        )
        assertTrue(
            viewModel.formatError(HermesInboxApiException.HttpError(400, "Invalid payload"))
                .contains("HTTP 400"),
        )

        val fallback = viewModel.formatError(
            IllegalStateException("Authorization: Bearer super-secret-token-12345"),
        )
        assertFalse("Secrets must be redacted from fallback errors", fallback.contains("super-secret-token-12345"))
    }

    @Test
    fun viewModel_tracksCanUndoLastActionAcrossMutationsUndoDismissAndMarkAllRead() = runTest {
        seedPrimaryMachine("m-undo")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-undo",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-undo",
            ),
        )
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = "m-undo",
                    remoteId = 10L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    title = "Daily summary",
                    read = false,
                    starred = false,
                    archived = false,
                ),
            ),
        )
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
        }

        val viewModel = HermesInboxViewModel(
            machineDao = machineDao,
            repository = repository,
        )
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        val initial = viewModel.uiState.first { it.isPaired && it.items.size == 1 }
        assertFalse(initial.canUndoLastAction)
        assertNull(initial.statusMessage)

        // Item mutation enables undo
        viewModel.setItemArchived(10L, archived = true)
        val archivedState = viewModel.uiState.first { it.items.isEmpty() && it.canUndoLastAction }
        assertEquals("Archived", archivedState.statusMessage)
        assertTrue(archivedState.canUndoLastAction)

        // Undo reverts mutation and clears canUndoLastAction
        viewModel.undoLastItemAction()
        val undoneState = viewModel.uiState.first { it.items.size == 1 && it.statusMessage == "Undone" }
        assertFalse(undoneState.canUndoLastAction)
        assertFalse(undoneState.items.first().archived)

        // Dismissing status clears both statusMessage and canUndoLastAction
        viewModel.setItemStarred(10L, starred = true)
        val starredState = viewModel.uiState.first { it.items.firstOrNull()?.starred == true && it.canUndoLastAction }
        assertEquals("Starred", starredState.statusMessage)

        viewModel.dismissStatusMessage()
        val dismissedState = viewModel.uiState.first { it.statusMessage == null }
        assertFalse(dismissedState.canUndoLastAction)

        // Undo after dismiss is a no-op
        viewModel.undoLastItemAction()
        assertTrue(viewModel.uiState.value.items.first().starred)

        // markAllRead emits statusMessage without Undo
        viewModel.markAllRead(InboxWorkspaceLane.INBOX)
        val markedAllState = viewModel.uiState.first { it.statusMessage == "Marked all inbox items read" }
        assertFalse(markedAllState.canUndoLastAction)

        collector.cancel()
    }

    @Test
    fun oneDoorUnifiedInbox_enforcesSingleCountNoOverlapScopedBulkReadAndCleanLabels() = runTest {
        seedPrimaryMachine("m-onedoor")
        vault.saveInboxDeviceToken("m-onedoor", "hi_dev1_onedoor")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-onedoor",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-onedoor",
                deviceName = "S26",
                allowInsecureLanHttp = true,
            ),
        )
        val recordedBulkBodies = mutableListOf<String>()
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path?.startsWith("/api/bulk") == true) {
                    recordedBulkBodies.add(request.body.readUtf8())
                }
                return MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
            }
        }
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = "m-onedoor",
                    remoteId = 1L,
                    source = "kanban",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "kanban",
                    title = "Reviewed PR",
                    summary = "Approved",
                    profileName = "default",
                    read = true,
                    tsEpochSec = 1_798_000_010.0,
                    rev = 1L,
                ),
                InboxItemEntity(
                    machineId = "m-onedoor",
                    remoteId = 2L,
                    source = "delivery",
                    lane = InboxItemEntity.LANE_DELIVERY,
                    category = "digest",
                    title = "Weird & Quirky Web Digest",
                    summary = "8 oddities",
                    profileName = "default",
                    read = false,
                    tsEpochSec = 1_798_000_020.0,
                    rev = 2L,
                ),
                InboxItemEntity(
                    machineId = "m-onedoor",
                    remoteId = 3L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_ACTIVITY,
                    category = "digest",
                    title = "Quiet Activity Digest",
                    summary = "Background run",
                    profileName = "ops",
                    noise = true,
                    read = false,
                    tsEpochSec = 1_798_000_030.0,
                    rev = 3L,
                ),
                InboxItemEntity(
                    machineId = "m-onedoor",
                    remoteId = 4L,
                    source = "artifact",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "artifact",
                    title = "Generated Report PDF",
                    summary = "Saved to workspace",
                    profileName = "ops",
                    read = false,
                    tsEpochSec = 1_798_000_005.0,
                    rev = 4L,
                ),
            ),
        )

        val viewModel = HermesInboxViewModel(
            machineDao = machineDao,
            repository = repository,
        )
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        val state = viewModel.uiState.first { it.isPaired && it.items.size == 3 }
        // Exactly 2 distinct unread active inbox items (2L delivery digest + 4L artifact); activity 3L excluded
        assertEquals(2, state.unreadInboxCount)
        assertEquals(0, state.unreadDigestsCount)
        assertEquals(listOf(2L, 1L, 4L), state.items.map { it.remoteId })
        assertEquals(listOf("default", "ops"), state.availableProfiles)

        // Activity view only shows 3L (zero overlap with unified Inbox)
        viewModel.selectLane(InboxWorkspaceLane.ACTIVITY)
        val activityState = viewModel.uiState.first {
            it.selectedLane == InboxWorkspaceLane.ACTIVITY && it.items.map { item -> item.remoteId } == listOf(3L)
        }
        assertEquals(listOf("default", "ops"), activityState.availableProfiles)
        // Global latestUnreadExplicitItem stays populated even while viewing Activity
        assertNotNull(activityState.latestUnreadExplicitItem)
        assertEquals(2L, activityState.latestUnreadExplicitItem?.remoteId)

        // Back to Inbox: Files filter matches source="artifact"
        viewModel.selectLane(InboxWorkspaceLane.INBOX)
        viewModel.selectInboxFilter(InboxFilterChip.FILES)
        val filesState = viewModel.uiState.first {
            it.inboxFilter == InboxFilterChip.FILES && it.items.map { item -> item.remoteId } == listOf(4L)
        }
        assertEquals(listOf("default", "ops"), filesState.availableProfiles)

        // Selecting profile @ops keeps @default in availableProfiles
        viewModel.selectInboxFilter(InboxFilterChip.ALL)
        viewModel.selectProfile("ops")
        val opsState = viewModel.uiState.first {
            it.selectedProfile == "ops" && it.items.map { item -> item.remoteId } == listOf(4L)
        }
        assertEquals(listOf("default", "ops"), opsState.availableProfiles)

        // Scoped markAllRead while filtered to @ops marks ONLY 4L via explicit ids, leaving 2L unread!
        viewModel.markAllRead(InboxWorkspaceLane.INBOX)
        val afterScopedRead = viewModel.uiState.first { it.unreadInboxCount == 1 }
        assertEquals(1, afterScopedRead.unreadInboxCount)
        assertEquals(false, inboxDao.getItemByRemoteId("m-onedoor", 2L)?.read)
        assertEquals(true, inboxDao.getItemByRemoteId("m-onedoor", 4L)?.read)
        // Outbox flush runs right after optimistic local update; wait briefly for MockWebServer request
        val pendingAfter = inboxDao.getPendingMutations("m-onedoor")
        val payloadJson = if (recordedBulkBodies.isNotEmpty()) {
            recordedBulkBodies.last()
        } else {
            pendingAfter.lastOrNull()?.payloadJson.orEmpty()
        }
        assertTrue("Expected bulk read payload with ids=[4], got: '$payloadJson'", payloadJson.contains("\"ids\":[4]"))
        assertFalse(payloadJson.contains("\"filter\""))

        // Single content-kind label per card — never "Digest · Digest" or "Digest · Report"
        assertEquals("Digest", formatInboxSourceCategoryPill("delivery", "digest", ""))
        assertEquals("Report", formatInboxSourceCategoryPill("delivery", "report", ""))
        assertEquals("Briefing", formatInboxSourceCategoryPill("delivery", "briefing", ""))
        assertEquals("Digest", formatInboxSourceCategoryPill("delivery", "delivery", ""))
        assertEquals("Files", formatInboxSourceCategoryPill("artifact", "artifact", ""))
        assertEquals("Routine", formatInboxSourceCategoryPill("cron", "cron", ""))
        assertEquals("Kanban", formatInboxSourceCategoryPill("kanban", "kanban", ""))

        collector.cancel()
    }

    @Test
    fun outboxBulkSnooze_http400FallsBackPerItemAndSetsSupportsBulkSnoozeFalse_expiredSnoozeDrops() = runTest {
        seedPrimaryMachine("m-v27")
        vault.saveInboxDeviceToken("m-v27", "hi_dev_v27")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-v27",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-v27",
                deviceName = "Pixel",
                allowInsecureLanHttp = true,
                supportsBulkSnooze = null,
            ),
        )
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(machineId = "m-v27", remoteId = 10L, source = "cron", title = "A", tsEpochSec = 100.0),
                InboxItemEntity(machineId = "m-v27", remoteId = 11L, source = "cron", title = "B", tsEpochSec = 200.0),
            ),
        )
        val bulkCalls = mutableListOf<String>()
        val itemPostCalls = mutableListOf<String>()
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path.orEmpty()
                return when {
                    p.startsWith("/api/bulk") -> {
                        bulkCalls.add(request.body.readUtf8())
                        MockResponse().setResponseCode(400).setBody("""{"error":"bad action"}""")
                    }
                    p.startsWith("/api/items/") && request.method == "POST" -> {
                        itemPostCalls.add("$p:${request.body.readUtf8()}")
                        MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                    }
                    else -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                }
            }
        }

        val futureSec = (System.currentTimeMillis() / 1_000.0) + 3_600.0
        val res = repository.bulkMutateItems("m-v27", listOf(10L, 11L), "snooze", snoozedUntilEpochSec = futureSec)
        assertTrue(res.isSuccess)
        assertEquals(1, bulkCalls.size)
        assertEquals(2, itemPostCalls.size)
        assertEquals(false, inboxDao.getServer("m-v27")?.supportsBulkSnooze)
        assertTrue(inboxDao.getPendingMutations("m-v27").isEmpty())

        // Second bulk unsnooze skips /api/bulk directly because supportsBulkSnooze == false
        val unsnoozeRes = repository.bulkMutateItems("m-v27", listOf(10L), "unsnooze")
        assertTrue(unsnoozeRes.isSuccess)
        assertEquals(1, bulkCalls.size)
        assertEquals(3, itemPostCalls.size)
        assertTrue(itemPostCalls.last().contains("\"snoozed_until\":0"))

        // Expired snooze mutation queued while offline drops cleanly during syncNow without hitting server
        inboxDao.enqueueMutation(
            InboxPendingMutationEntity(
                machineId = "m-v27",
                remoteItemId = null,
                kind = InboxPendingMutationEntity.KIND_BULK_ACTION,
                payloadJson = """{"action":"snooze","ids":[10],"snoozed_until":1.0}""",
                createdAtEpochMs = System.currentTimeMillis(),
            ),
        )
        val syncBeforeCount = itemPostCalls.size
        repository.syncNow("m-v27", includeRulesAndEvents = false)
        assertEquals(syncBeforeCount, itemPostCalls.size)
        assertTrue(inboxDao.getPendingMutations("m-v27").isEmpty())
    }

    @Test
    fun syncNow_preservesLocalReadFlagFromConcurrentBulkActionOutbox() = runTest {
        seedPrimaryMachine("m-race")
        vault.saveInboxDeviceToken("m-race", "hi_dev_race")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-race",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-race",
                deviceName = "Pixel",
                allowInsecureLanHttp = true,
            ),
        )
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = "m-race",
                    remoteId = 50L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    title = "Concurrent Item",
                    read = false,
                    tsEpochSec = 1_000.0,
                ),
            ),
        )
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val p = request.path.orEmpty()
                return when {
                    p.startsWith("/api/bulk") ->
                        MockResponse().setResponseCode(500).setBody("""{"error":"transient"}""")
                    p.startsWith("/api/sync") -> {
                        // Simulate a concurrent offline bulk read enqueued while GET /api/sync is in flight!
                        kotlinx.coroutines.runBlocking {
                            inboxDao.applyBulkActionAndEnqueueMutation(
                                machineId = "m-race",
                                action = "read",
                                remoteIds = listOf(50L),
                                snoozedUntilEpochSec = null,
                                mutation = InboxPendingMutationEntity(
                                    machineId = "m-race",
                                    remoteItemId = null,
                                    kind = InboxPendingMutationEntity.KIND_BULK_ACTION,
                                    payloadJson = """{"action":"read","ids":[50]}""",
                                    createdAtEpochMs = System.currentTimeMillis(),
                                ),
                            )
                        }
                        MockResponse().setResponseCode(200).setBody(
                            """{"items":[{"id":50,"source":"cron","title":"Concurrent Item","read":0,"ts":1000.0,"rev":2}],"gone":[],"next_rev":2,"more":false,"rules_version":1,"now":1001.0}""",
                        )
                    }
                    else -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                }
            }
        }

        repository.syncNow("m-race", includeRulesAndEvents = false)
        assertEquals(
            "Per-page @Transaction re-read of collectAllPendingItemIds must protect bulk-read local flag",
            true,
            inboxDao.getItemByRemoteId("m-race", 50L)?.read,
        )
    }

    @Test
    fun groupCronItems_groupsOnlyCronAndSettleOlderGuardsSnoozedAndNewerRuns() = runTest {
        val nowSec = System.currentTimeMillis() / 1_000.0
        val cronNew = InboxItemEntity(machineId = "m", remoteId = 20L, source = "cron", groupKey = "g1", profileName = "ops", title = "Run 2", tsEpochSec = nowSec - 100.0)
        val cronOld = InboxItemEntity(machineId = "m", remoteId = 19L, source = "cron", groupKey = "g1", profileName = "ops", title = "Run 1", tsEpochSec = nowSec - 200.0)
        val deliveryA = InboxItemEntity(machineId = "m", remoteId = 30L, source = "delivery", groupKey = "reports", profileName = "ops", title = "Report A", tsEpochSec = nowSec - 50.0)
        val deliveryB = InboxItemEntity(machineId = "m", remoteId = 29L, source = "delivery", groupKey = "reports", profileName = "ops", title = "Report B", tsEpochSec = nowSec - 60.0)
        val kanbanA = InboxItemEntity(machineId = "m", remoteId = 40L, source = "kanban", groupKey = "sprint", profileName = "ops", title = "K1", tsEpochSec = nowSec - 40.0)
        val kanbanB = InboxItemEntity(machineId = "m", remoteId = 39L, source = "kanban", groupKey = "sprint", profileName = "ops", title = "K2", tsEpochSec = nowSec - 45.0)

        val grouped = groupCronItems(
            items = listOf(cronNew, cronOld, deliveryA, deliveryB, kanbanA, kanbanB),
            groupByJob = true,
            sortOrder = app.pixelmark.hylo.core.database.prefs.InboxSortOrder.NEWEST,
            expandedGroupIds = emptySet(),
        )
        assertEquals(1, grouped.count { it is InboxFeedRow.JobGroup })
        assertEquals(4, grouped.count { it is InboxFeedRow.Single })
        val oldestFirst = groupCronItems(
            items = listOf(cronNew, cronOld, deliveryA),
            groupByJob = false,
            sortOrder = app.pixelmark.hylo.core.database.prefs.InboxSortOrder.OLDEST,
            expandedGroupIds = emptySet(),
        )
        assertEquals(listOf(19L, 20L, 30L), oldestFirst.map { it.representativeItem.remoteId })

        // Verify settle-older-on-open marks ONLY strictly older un-snoozed cron runs and supports lossless Undo.
        seedPrimaryMachine("m-settle")
        inboxDao.upsertServer(InboxServerEntity(machineId = "m-settle", serverUrl = serverBaseUrl(), deviceId = "d-s"))
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(machineId = "m-settle", remoteId = 100L, source = "cron", groupKey = "job", profileName = "ops", title = "Newest", read = false, tsEpochSec = nowSec - 10.0),
                InboxItemEntity(machineId = "m-settle", remoteId = 99L, source = "cron", groupKey = "job", profileName = "ops", title = "Middle", read = false, tsEpochSec = nowSec - 20.0, hasFullBody = true),
                InboxItemEntity(machineId = "m-settle", remoteId = 98L, source = "cron", groupKey = "job", profileName = "ops", title = "Older", read = false, tsEpochSec = nowSec - 30.0),
                InboxItemEntity(machineId = "m-settle", remoteId = 97L, source = "cron", groupKey = "job", profileName = "ops", title = "Older Snoozed", read = false, tsEpochSec = nowSec - 40.0, snoozedUntilEpochSec = nowSec + 3_600.0),
            ),
        )
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
        }
        val viewModel = HermesInboxViewModel(machineDao = machineDao, repository = repository)
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }
        viewModel.uiState.first { it.isPaired && it.items.size == 3 }

        // Open middle item (99L): must mark 99L + 98L read, MUST NOT mark newer 100L or snoozed 97L!
        viewModel.openItem(99L)
        viewModel.uiState.first { it.statusMessage == "Settled 1 older run" && it.canUndoLastAction }
        assertEquals(false, inboxDao.getItemByRemoteId("m-settle", 100L)?.read)
        assertEquals(true, inboxDao.getItemByRemoteId("m-settle", 99L)?.read)
        assertEquals(true, inboxDao.getItemByRemoteId("m-settle", 98L)?.read)
        assertEquals(false, inboxDao.getItemByRemoteId("m-settle", 97L)?.read)

        // Undo restores 98L to unread
        viewModel.undoLastItemAction()
        viewModel.uiState.first { it.statusMessage == "Undone" }
        assertEquals(false, inboxDao.getItemByRemoteId("m-settle", 98L)?.read)

        // Multi-select bulk archive + Undo
        viewModel.enterSelectionMode(100L)
        viewModel.toggleItemSelection(98L)
        assertEquals(setOf(100L, 98L), viewModel.uiState.first { it.isSelectionMode }.selectedRemoteIds)
        viewModel.bulkSetArchived(true)
        viewModel.uiState.first { !it.isSelectionMode && it.statusMessage == "Archived 2" }
        assertEquals(true, inboxDao.getItemByRemoteId("m-settle", 100L)?.archived)
        assertEquals(true, inboxDao.getItemByRemoteId("m-settle", 98L)?.archived)
        viewModel.undoLastItemAction()
        viewModel.uiState.first { it.statusMessage == "Undone" }
        assertEquals(false, inboxDao.getItemByRemoteId("m-settle", 100L)?.archived)
        assertEquals(false, inboxDao.getItemByRemoteId("m-settle", 98L)?.archived)

        collector.cancel()
    }

    @Test
    fun observeItems_sqlFilteringAndSearchMatchExactLegacySemanticsAcrossAllLanesFiltersProfilesAndQueries() = runTest {
        seedPrimaryMachine("m-sql-eq")
        val now = fakeClockMs.get() / 1_000.0
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = "m-sql-eq",
                    remoteId = 1L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "cron",
                    title = "Nightly Backup Checksum",
                    summary = "Verified 120 shards",
                    body = "Detailed body containing unique_body_needle_alpha",
                    profileName = "ops",
                    tsEpochSec = now - 10.0,
                    read = false,
                    attention = true,
                ),
                InboxItemEntity(
                    machineId = "m-sql-eq",
                    remoteId = 2L,
                    source = "delivery",
                    lane = InboxItemEntity.LANE_DELIVERY,
                    category = "reports",
                    title = "Weekly Cost Report",
                    summary = "GPU spend stable",
                    body = "Report body text",
                    profileName = " OPS ",
                    tsEpochSec = now - 20.0,
                    read = true,
                    starred = true,
                ),
                InboxItemEntity(
                    machineId = "m-sql-eq",
                    remoteId = 3L,
                    source = "delivery",
                    lane = InboxItemEntity.LANE_DELIVERY,
                    category = "digest",
                    title = "Morning Digest",
                    summary = "3 updates",
                    profileName = "Design",
                    tsEpochSec = now - 30.0,
                    read = false,
                ),
                InboxItemEntity(
                    machineId = "m-sql-eq",
                    remoteId = 4L,
                    source = "delivery",
                    lane = InboxItemEntity.LANE_DELIVERY,
                    category = "",
                    title = "Fallback Delivery Digest",
                    summary = "Empty category on delivery source",
                    profileName = "default",
                    tsEpochSec = now - 40.0,
                    read = false,
                ),
                InboxItemEntity(
                    machineId = "m-sql-eq",
                    remoteId = 5L,
                    source = "delivery",
                    lane = InboxItemEntity.LANE_DELIVERY,
                    category = "briefings",
                    title = "Executive Briefing",
                    summary = "Q3 outlook",
                    profileName = "ops",
                    tsEpochSec = now - 50.0,
                    read = false,
                ),
                InboxItemEntity(
                    machineId = "m-sql-eq",
                    remoteId = 6L,
                    source = "kanban",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "kanban",
                    title = "Unblock Release Card",
                    summary = "Waiting on review",
                    profileName = "ops",
                    tsEpochSec = now - 60.0,
                    read = false,
                ),
                InboxItemEntity(
                    machineId = "m-sql-eq",
                    remoteId = 7L,
                    source = "artifacts",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "file",
                    title = "Exported CSV Bundle",
                    summary = "metrics_2027.csv",
                    profileName = "design",
                    tsEpochSec = now - 70.0,
                    read = false,
                ),
                InboxItemEntity(
                    machineId = "m-sql-eq",
                    remoteId = 8L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_ACTIVITY,
                    category = "routine",
                    title = "Heartbeat Cleanup",
                    summary = "Pruned 4 logs",
                    profileName = "ops",
                    tsEpochSec = now - 15.0,
                    read = false,
                ),
                InboxItemEntity(
                    machineId = "m-sql-eq",
                    remoteId = 9L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "cron",
                    title = "Snoozed Future Task",
                    summary = "Remind later",
                    profileName = "ops",
                    tsEpochSec = now - 5.0,
                    snoozedUntilEpochSec = now + 3_600.0,
                ),
                InboxItemEntity(
                    machineId = "m-sql-eq",
                    remoteId = 10L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "cron",
                    title = "Archived Old Run",
                    summary = "Done",
                    profileName = "ops",
                    tsEpochSec = now - 80.0,
                    archived = true,
                ),
            ),
        )

        // Unified inbox ALL excludes activity, snoozed, archived.
        assertEquals(
            listOf(1L, 2L, 3L, 4L, 5L, 6L, 7L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_ALL).first().map { it.remoteId },
        )
        // UNREAD excludes read item 2.
        assertEquals(
            listOf(1L, 3L, 4L, 5L, 6L, 7L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_UNREAD).first().map { it.remoteId },
        )
        // ATTENTION returns only item 1.
        assertEquals(
            listOf(1L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_ATTENTION).first().map { it.remoteId },
        )
        // KANBAN / FILES / STARRED / SNOOZED / ARCHIVE.
        assertEquals(
            listOf(6L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_KANBAN).first().map { it.remoteId },
        )
        assertEquals(
            listOf(7L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_FILES).first().map { it.remoteId },
        )
        assertEquals(
            listOf(2L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_STARRED).first().map { it.remoteId },
        )
        assertEquals(
            listOf(9L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_SNOOZED).first().map { it.remoteId },
        )
        assertEquals(
            listOf(10L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_ARCHIVE).first().map { it.remoteId },
        )
        // Content-type filters: digest (matches category=digest AND empty category on delivery source), report, briefing, routine.
        assertEquals(
            listOf(3L, 4L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_ALL, typeFilter = HermesInboxRepository.TYPE_DIGEST).first().map { it.remoteId },
        )
        assertEquals(
            listOf(2L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_ALL, typeFilter = HermesInboxRepository.TYPE_REPORT).first().map { it.remoteId },
        )
        assertEquals(
            listOf(5L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_ALL, typeFilter = HermesInboxRepository.TYPE_BRIEFING).first().map { it.remoteId },
        )
        assertEquals(
            listOf(1L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_ALL, typeFilter = HermesInboxRepository.TYPE_ROUTINE).first().map { it.remoteId },
        )
        // Digests lane category-only filters (isDigestCategoryOnly: does NOT include empty-category item 4).
        assertEquals(
            listOf(3L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_DELIVERY, HermesInboxRepository.FILTER_DIGESTS).first().map { it.remoteId },
        )
        assertEquals(
            listOf(2L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_DELIVERY, HermesInboxRepository.FILTER_REPORTS).first().map { it.remoteId },
        )
        assertEquals(
            listOf(5L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_DELIVERY, HermesInboxRepository.FILTER_BRIEFINGS).first().map { it.remoteId },
        )
        // Activity lane returns item 8.
        assertEquals(
            listOf(8L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_ACTIVITY, HermesInboxRepository.FILTER_ALL).first().map { it.remoteId },
        )
        // Case-insensitive + whitespace-trimmed profile filter matches both "ops" and " OPS ".
        assertEquals(
            listOf(1L, 2L, 5L, 6L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_ALL, profile = "  OpS ").first().map { it.remoteId },
        )
        // Search: FTS4 body match without loading body in list projection.
        assertEquals(
            listOf(1L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_ALL, searchQuery = "unique_body_needle_alpha").first().map { it.remoteId },
        )
        // Search: non-prefix substring match on metadata (title "Checksum" -> "hecksum").
        assertEquals(
            listOf(1L),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_ALL, searchQuery = "hecksum").first().map { it.remoteId },
        )
        // Search: punctuation-only query returns empty without SQL error.
        assertEquals(
            emptyList<Long>(),
            repository.observeItems("m-sql-eq", InboxItemEntity.LANE_RESULTS, HermesInboxRepository.FILTER_ALL, searchQuery = "---").first().map { it.remoteId },
        )
    }

    @Test
    fun viewModel_loadMoreWindowExpandsIncrementallyAndResetsOnFilterOrLaneChange() = runTest {
        seedPrimaryMachine("m-window")
        inboxDao.upsertServer(InboxServerEntity(machineId = "m-window", serverUrl = serverBaseUrl(), deviceId = "d-w"))
        val now = fakeClockMs.get() / 1_000.0
        inboxDao.upsertItems(
            (1L..250L).map { id ->
                InboxItemEntity(
                    machineId = "m-window",
                    remoteId = id,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "cron",
                    title = "Window Item $id",
                    tsEpochSec = now - (300 - id),
                )
            },
        )
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
        }

        val viewModel = HermesInboxViewModel(machineDao = machineDao, repository = repository)
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }

        val initial = viewModel.uiState.first { it.isPaired && it.items.size == 200 }
        assertTrue("Expected hasMoreItems=true when >200 items exist", initial.hasMoreItems)
        assertEquals(250L, initial.items.first().remoteId)

        viewModel.loadMoreItems()
        val expanded = viewModel.uiState.first { it.items.size == 250 }
        assertFalse("Expected hasMoreItems=false once all 250 items are loaded", expanded.hasMoreItems)

        // Switching filter resets the window back to the default 200-row page.
        viewModel.selectInboxFilter(InboxFilterChip.UNREAD)
        val reset = viewModel.uiState.first { it.inboxFilter == InboxFilterChip.UNREAD && it.items.size == 200 }
        assertTrue(reset.hasMoreItems)

        collector.cancel()
    }

    @Test
    fun syncNow_stalePageDoesNotOverwriteLocallyFlushedReadFlag() = runBlocking {
        val machineId = "m-stale-race"
        seedPrimaryMachine(machineId)
        vault.saveInboxDeviceToken(machineId, "hi_stale_race_token")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = machineId,
                serverUrl = serverBaseUrl(),
                deviceId = "dev-stale",
                deviceName = "Stale Test Device",
                allowInsecureLanHttp = true,
                lastSyncRev = 0L,
            ),
        )
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = machineId,
                    remoteId = 501L,
                    source = "cron",
                    title = "Race Item",
                    read = false,
                    tsEpochSec = 1_798_000_000.0,
                ),
            ),
        )

        val syncInFlightLatch = CountDownLatch(1)
        val releaseSyncPageLatch = CountDownLatch(1)

        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/sync") -> {
                        syncInFlightLatch.countDown()
                        releaseSyncPageLatch.await(5, TimeUnit.SECONDS)
                        // Return a stale page where item 501 still has read = 0.
                        MockResponse().setResponseCode(200).setBody(
                            """{"items":[{"id":501,"source":"cron","lane":"results","title":"Race Item","summary":"Updated","status":"ok","attention":0,"noise":0,"group_key":"g-1","group_label":"Group 1","profile":"default","ts":1798000000.0,"read":0,"starred":0,"archived":0,"rev":50,"touch_at":1798000000.0,"extra":{}}],"gone":[],"next_rev":50,"more":false,"rules_version":1,"now":1798005000.0}""",
                        )
                    }
                    path.startsWith("/api/items/501") -> MockResponse().setResponseCode(200).setBody("""{"ok":true}""")
                    path.startsWith("/api/summary") -> MockResponse().setResponseCode(200).setBody(
                        """{"views":{"inbox":1,"results":1,"activity":0,"attention":0,"attention_total":0,"starred":0,"snoozed":0,"archive":0}}""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val syncDeferred = async(Dispatchers.IO) {
            repository.syncNow(machineId, includeRulesAndEvents = false)
        }

        assertTrue(
            "Timed out waiting for GET /api/sync to be in flight",
            syncInFlightLatch.await(5, TimeUnit.SECONDS),
        )

        // Flush setItemRead while GET /api/sync is in flight; its outbox row is deleted immediately on 200 OK.
        val readResult = repository.setItemRead(machineId, 501L, true)
        assertTrue("Expected setItemRead to succeed, got: ${readResult.exceptionOrNull()}", readResult.isSuccess)
        assertTrue(
            "Expected outbox row to be flushed and deleted before stale page merges",
            inboxDao.getAllPendingMutationsForMachine(machineId).isEmpty(),
        )
        assertEquals(true, inboxDao.getItemByRemoteId(machineId, 501L)?.read)

        // Release the stale GET /api/sync page and wait for mergeSyncedItemsPage to complete.
        releaseSyncPageLatch.countDown()
        val syncResult = syncDeferred.await()
        assertTrue("Expected syncNow to succeed, got: ${syncResult.exceptionOrNull()}", syncResult.isSuccess)

        val itemAfterSync = inboxDao.getItemByRemoteId(machineId, 501L)
        assertNotNull(itemAfterSync)
        assertEquals(
            "Stale GET /api/sync page must not overwrite read flag flushed concurrently during delta pass",
            true,
            itemAfterSync!!.read,
        )
    }

    @Test
    fun startForegroundSse_viaViewModelScope_executesOnBackgroundDispatcher() = runTest {
        val machineId = "m-sse-bg-dispatcher"
        seedPrimaryMachine(machineId)
        vault.saveInboxDeviceToken(machineId, "hi_bg_sse_token")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = machineId,
                serverUrl = serverBaseUrl(),
                deviceId = "dev-bg",
                deviceName = "BG Device",
                allowInsecureLanHttp = true,
                lastSyncRev = 1L,
            ),
        )

        val syncTriggeredLatch = CountDownLatch(1)
        val sseCalls = AtomicInteger(0)
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/api/events") -> {
                        if (sseCalls.incrementAndGet() == 1) {
                            MockResponse()
                                .setResponseCode(200)
                                .setHeader("Content-Type", "text/event-stream")
                                .setBody("event: hello\ndata: {\"rules_version\":1,\"cursor\":10,\"rev\":5,\"now\":1798000000.0}\n\n")
                        } else {
                            MockResponse().setResponseCode(401).setBody("""{"error":"stop"}""")
                        }
                    }
                    path.startsWith("/api/sync") -> {
                        syncTriggeredLatch.countDown()
                        MockResponse().setResponseCode(200).setBody(
                            """{"items":[],"gone":[],"next_rev":5,"more":false,"rules_version":1,"now":1798000000.0}""",
                        )
                    }
                    path.startsWith("/api/summary") -> MockResponse().setResponseCode(200).setBody(
                        """{"views":{"inbox":0,"results":0,"activity":0,"attention":0,"attention_total":0,"starred":0,"snoozed":0,"archive":0}}""",
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val bgExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "test-inbox-sse-bg")
        }
        val bgDispatchCount = AtomicInteger(0)
        val dispatchedThreadNames = CopyOnWriteArrayList<String>()
        val trackingBgDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                bgDispatchCount.incrementAndGet()
                if (!bgExecutor.isShutdown) {
                    bgExecutor.execute {
                        dispatchedThreadNames.add(Thread.currentThread().name)
                        block.run()
                    }
                }
            }
        }

        val baseOkHttp = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .writeTimeout(3, TimeUnit.SECONDS)
            .build()
        val bgRepository = HermesInboxRepository(
            dao = inboxDao,
            credentialVault = vault,
            apiClient = HermesInboxApiClient(baseOkHttpClient = baseOkHttp),
            sseClient = HermesInboxSseClient(baseOkHttpClient = baseOkHttp, readTimeoutMs = 3_000L),
            nowEpochMs = { fakeClockMs.get() },
            backgroundDispatcher = trackingBgDispatcher,
        )

        val viewModel = HermesInboxViewModel(
            machineDao = machineDao,
            repository = bgRepository,
        )
        val collector = backgroundScope.launch { viewModel.uiState.collect {} }
        try {
            viewModel.uiState.first { it.isPaired }
            viewModel.onAppForegrounded()
            assertTrue(
                "Timed out waiting for Connected SSE event to trigger syncNow on background dispatcher",
                syncTriggeredLatch.await(5, TimeUnit.SECONDS),
            )
            assertTrue(
                "Expected startForegroundSse to dispatch onto backgroundDispatcher (count=${bgDispatchCount.get()})",
                bgDispatchCount.get() > 0,
            )
            assertTrue(
                "Expected SSE collection and sync triggers to execute on test-inbox-sse-bg thread, saw: $dispatchedThreadNames",
                dispatchedThreadNames.any { it == "test-inbox-sse-bg" },
            )
        } finally {
            viewModel.onAppBackgrounded()
            collector.cancel()
            bgExecutor.shutdownNow()
        }
    }

    @Test
    fun setHardDnd_postsToDndEndpointAndNeverGlobalRules() = runTest {
        seedPrimaryMachine("m-dnd")
        vault.saveInboxDeviceToken("m-dnd", "hi_dev_dnd")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-dnd",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-dnd",
                deviceName = "Pixel",
                allowInsecureLanHttp = true,
                dndHard = false,
            ),
        )
        val recordedPaths = mutableListOf<String>()
        val recordedBodies = mutableListOf<String>()
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                recordedPaths.add(request.path.orEmpty())
                recordedBodies.add(request.body.readUtf8())
                return MockResponse().setResponseCode(200).setBody("""{"ok":true,"version":2}""")
            }
        }

        val res = repository.setHardDnd("m-dnd", enabled = true)
        assertTrue(res.isSuccess)
        assertEquals(listOf("/api/rules/dnd"), recordedPaths)
        assertTrue(recordedBodies.single().contains("\"hard\":true"))
        assertEquals(true, inboxDao.getServer("m-dnd")?.dndHard)
    }

    @Test
    fun updateSchedules_postsChangedSchedulesAndRollsBackOnServerError() = runTest {
        seedPrimaryMachine("m-sched")
        vault.saveInboxDeviceToken("m-sched", "hi_dev_sched")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-sched",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-sched",
                deviceName = "Pixel",
                allowInsecureLanHttp = true,
            ),
        )
        val original = InboxScheduleEntity(
            machineId = "m-sched",
            scheduleId = 7,
            kind = InboxScheduleEntity.KIND_QUIET_HOURS,
            label = "Night Quiet",
            enabled = true,
            startMinute = 1320,
            endMinute = 420,
            weekdayMask = 31,
            timezone = "America/New_York",
        )
        inboxDao.replaceSchedules("m-sched", listOf(original))

        val hitPaths = mutableListOf<String>()
        var failNext = false
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                hitPaths.add(request.path.orEmpty())
                return if (failNext) {
                    MockResponse().setResponseCode(500).setBody("""{"error":"boom"}""")
                } else {
                    MockResponse().setResponseCode(200).setBody("""{"ok":true,"version":3}""")
                }
            }
        }

        val updated = original.copy(enabled = false)
        assertTrue(repository.updateSchedules("m-sched", listOf(updated)).isSuccess)
        assertEquals(listOf("/api/rules/schedules/7"), hitPaths)
        assertEquals(false, inboxDao.observeSchedules("m-sched").first().single().enabled)

        failNext = true
        val revertedAttempt = original.copy(enabled = true)
        assertTrue(repository.updateSchedules("m-sched", listOf(revertedAttempt)).isFailure)
        assertEquals(false, inboxDao.observeSchedules("m-sched").first().single().enabled)
    }

    @Test
    fun outboxBulkSnooze_clockSkew400DoesNotDisableBulkSnoozeSupport() = runTest {
        seedPrimaryMachine("m-skew")
        vault.saveInboxDeviceToken("m-skew", "hi_dev_skew")
        inboxDao.upsertServer(
            InboxServerEntity(
                machineId = "m-skew",
                serverUrl = serverBaseUrl(),
                deviceId = "dev-skew",
                deviceName = "Pixel",
                allowInsecureLanHttp = true,
                supportsBulkSnooze = null,
            ),
        )
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(machineId = "m-skew", remoteId = 21L, source = "cron", title = "A", tsEpochSec = 100.0),
            ),
        )
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(400).setBody("""{"error":"snoozed_until must be in the future"}""")
        }

        val futureSec = (System.currentTimeMillis() / 1_000.0) + 3_600.0
        repository.bulkMutateItems("m-skew", listOf(21L), "snooze", snoozedUntilEpochSec = futureSec)
        assertNull(inboxDao.getServer("m-skew")?.supportsBulkSnooze)
    }
}
