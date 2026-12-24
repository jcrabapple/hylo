package app.pixelmark.hylo.ui.inbox

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.HermesInboxDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiClient
import app.pixelmark.hylo.core.network.inbox.HermesInboxJson
import app.pixelmark.hylo.core.network.inbox.HermesInboxSseClient
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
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
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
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
        mockServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(503).setBody("""{"error":"offline"}""")
        }

        val unpairResult = repository.unpairServer("m-unpair")
        assertTrue(unpairResult.isSuccess)
        assertNull(inboxDao.getServer("m-unpair"))
        assertNull(vault.getInboxCredentials("m-unpair"))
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
        assertEquals(listOf(101L), inboxItems.map { it.remoteId })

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
        assertTrue(repository.setItemArchived("m-offline", 501L, archived = true).isSuccess)

        // Room reflects all four mutations immediately while offline
        val localItem = inboxDao.getItemByRemoteId("m-offline", 501L)
        assertNotNull(localItem)
        assertTrue(localItem?.read == true)
        assertTrue(localItem?.starred == true)
        assertEquals(snoozeTarget, localItem?.snoozedUntilEpochSec)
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

        // Advance until initial Room emissions arrive
        val initialState = viewModel.uiState.first { it.isPaired && it.items.isNotEmpty() }
        assertEquals("m-vm", initialState.machineId)
        assertEquals(1, initialState.unreadAttentionCount)
        assertEquals(listOf(1L), initialState.items.map { it.remoteId })

        // Switch to Digests -> Reports
        viewModel.selectDigestFilter(DigestCategoryChip.REPORTS)
        val digestState = viewModel.uiState.first {
            it.selectedLane == InboxWorkspaceLane.DIGESTS && it.items.map { item -> item.remoteId } == listOf(2L)
        }
        assertEquals(DigestCategoryChip.REPORTS, digestState.digestFilter)

        // Switch back to Inbox, archive item 1, then undo
        viewModel.selectInboxFilter(InboxFilterChip.ALL)
        viewModel.uiState.first { it.selectedLane == InboxWorkspaceLane.INBOX && it.items.size == 1 }

        viewModel.setItemArchived(1L, archived = true)
        viewModel.uiState.first { it.items.isEmpty() }

        viewModel.undoLastItemAction()
        val restoredState = viewModel.uiState.first { it.items.map { item -> item.remoteId } == listOf(1L) }
        assertFalse(restoredState.items.first().archived)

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
}
