package app.pixelmark.hylo.system

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.BrowserHandoffRequestParams
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import app.pixelmark.hylo.system.intent.HyloSystemAction
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.system.notifications.LiveTurnSnapshot
import app.pixelmark.hylo.system.notifications.LiveTurnStage
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncEntryPoint
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncScheduler
import app.pixelmark.hylo.system.sync.HyloBackgroundSyncWorker
import app.pixelmark.hylo.system.sync.HyloTeammateKeepAliveService
import app.pixelmark.hylo.system.widget.WidgetInboxCache
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase5CSystemReliabilityTest {

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var engineScope: CoroutineScope
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var restClient: HermesGatewayRestClient
    private lateinit var sessionEngine: GatewaySessionEngine
    private lateinit var liveUpdateManager: HyloLiveUpdateManager
    private lateinit var preferencesRepository: HyloPreferencesRepository
    private lateinit var prefsScope: CoroutineScope
    private lateinit var genUiBoardRepository: GenUiBoardRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        database = HyloDatabase.buildInMemory(context)
        engineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        okHttpClient = OkHttpClient()
        val vault = InMemoryCredentialVault()
        val validator = EndpointSecurityValidator()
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
        )
        liveUpdateManager = HyloLiveUpdateManager(
            context = context,
            machineDao = database.machineDao(),
            gatewaySessionEngine = sessionEngine,
            scope = engineScope,
        )
        prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dsFile = File(context.filesDir, "p5c_prefs_${System.nanoTime()}.preferences_pb")
        preferencesRepository = HyloPreferencesRepository(
            androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(
                scope = prefsScope,
                produceFile = { dsFile },
            ),
        )
        genUiBoardRepository = GenUiBoardRepository(restClient = restClient, scope = engineScope)
    }

    @After
    fun tearDown() {
        HyloBackgroundSyncWorker.entryPointOverride = null
        sessionEngine.disconnect()
        engineScope.cancel()
        prefsScope.cancel()
        database.close()
        okHttpClient.dispatcher.executorService.shutdown()
        okHttpClient.connectionPool.evictAll()
    }

    private fun browserHandoffRequest(
        requestId: String = "req-bh-1",
        sessionId: String = "sess-bh",
        profile: String = "research",
    ): PendingServerRequest = PendingServerRequest(
        id = requestId,
        rawId = JsonPrimitive(requestId),
        machineId = "m-1",
        sessionId = sessionId,
        method = "browser.handoff",
        payload = ServerRequestPayload.BrowserHandoff(
            BrowserHandoffRequestParams(
                sessionId = sessionId,
                browserSessionId = "profile-$profile",
                profile = profile,
                reason = "SSO sign-in required",
                origin = "https://portal.example.com",
                url = "https://portal.example.com/login",
            ),
        ),
        receivedAtEpochMs = 1_797_300_000_000L,
    )

    @Test
    fun browserHandoffNotification_hasZeroOneTapActionsAndSignedDirectDeepLink() {
        val request = browserHandoffRequest()
        val notification = liveUpdateManager.buildApprovalNotification(request)

        assertEquals(0, androidx.core.app.NotificationCompat.getActionCount(notification))
        assertEquals(HyloLiveUpdateManager.CHANNEL_APPROVALS, notification.channelId)
        assertTrue(
            notification.extras.getString(Notification.EXTRA_TITLE).orEmpty().contains("Browser takeover needed"),
        )

        val savedIntent = Shadows.shadowOf(notification.contentIntent).savedIntent
        assertTrue(HyloSystemIntents.hasValidInternalToken(context, savedIntent))
        assertEquals(HyloSystemIntents.ACTION_OPEN_BROWSER_HANDOFF, savedIntent.action)
        assertEquals(
            HyloSystemIntents.getOrCreateInternalToken(context),
            savedIntent.getStringExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN),
        )
        val parsed = HyloSystemIntents.parseSystemAction(context, savedIntent) as HyloSystemAction.OpenBrowserHandoff
        assertEquals("m-1", parsed.machineId)
        assertEquals("research", parsed.profileName)
        assertEquals("sess-bh", parsed.sessionId)
        assertEquals("req-bh-1", parsed.requestId)
        assertEquals("profile-research", parsed.browserSessionId)

        // Routine-owned browser handoffs still alert on CHANNEL_APPROVALS with zero one-tap actions.
        val routineRequest = browserHandoffRequest(
            requestId = "req-bh-routine",
            sessionId = "cron_backup_run_7",
        )
        val routineNotification = liveUpdateManager.buildApprovalNotification(routineRequest)
        assertEquals(0, androidx.core.app.NotificationCompat.getActionCount(routineNotification))
        assertEquals(HyloLiveUpdateManager.CHANNEL_APPROVALS, routineNotification.channelId)
    }

    @Test
    fun browserHandoff_reconcilesInFlightLiveUpdateStageAndRestoresPriorStage() {
        liveUpdateManager.setAppInForeground(true)
        liveUpdateManager.publishLiveUpdate(
            LiveTurnSnapshot(
                machineId = "m-1",
                profileName = "research",
                sessionId = "sess-bh",
                title = "@research · Working",
                stage = LiveTurnStage.THINKING,
                detail = "Thinking…",
                progress = LiveTurnStage.THINKING.defaultProgress,
            ),
        )
        assertEquals(LiveTurnStage.THINKING, liveUpdateManager.activeTurn.value?.stage)

        val request = browserHandoffRequest()
        liveUpdateManager.syncApprovalAlerts(listOf(request))
        assertEquals(LiveTurnStage.BROWSER_HANDOFF, liveUpdateManager.activeTurn.value?.stage)
        assertEquals("Handoff", liveUpdateManager.activeTurn.value?.shortChipText)
        assertTrue(liveUpdateManager.activeTurn.value?.detail.orEmpty().contains("portal.example.com"))

        liveUpdateManager.syncApprovalAlerts(emptyList())
        assertEquals(LiveTurnStage.THINKING, liveUpdateManager.activeTurn.value?.stage)
        assertEquals("Thinking…", liveUpdateManager.activeTurn.value?.detail)
    }

    @Test
    fun browserHandoff_incomingLiveUpdatePreservesHandoffStageUntilResolved() {
        liveUpdateManager.setAppInForeground(true)
        liveUpdateManager.publishLiveUpdate(
            LiveTurnSnapshot(
                machineId = "m-1",
                profileName = "research",
                sessionId = "sess-bh",
                title = "@research · Working",
                stage = LiveTurnStage.THINKING,
                detail = "Thinking…",
                progress = LiveTurnStage.THINKING.defaultProgress,
            ),
        )
        liveUpdateManager.syncApprovalAlerts(listOf(browserHandoffRequest()))
        assertEquals(LiveTurnStage.BROWSER_HANDOFF, liveUpdateManager.activeTurn.value?.stage)

        // Incoming live update during an active handoff must NOT overwrite BROWSER_HANDOFF.
        liveUpdateManager.publishLiveUpdate(
            LiveTurnSnapshot(
                machineId = "m-1",
                profileName = "research",
                sessionId = "sess-bh",
                title = "@research · Writing reply",
                stage = LiveTurnStage.STREAMING,
                detail = "Streaming reply…",
                progress = LiveTurnStage.STREAMING.defaultProgress,
            ),
        )
        assertEquals(LiveTurnStage.BROWSER_HANDOFF, liveUpdateManager.activeTurn.value?.stage)
        assertTrue(liveUpdateManager.activeTurn.value?.detail.orEmpty().contains("portal.example.com"))

        // Once the handoff resolves, the updated pre-handoff snapshot is restored.
        liveUpdateManager.syncApprovalAlerts(emptyList())
        assertEquals(LiveTurnStage.STREAMING, liveUpdateManager.activeTurn.value?.stage)
        assertEquals("Streaming reply…", liveUpdateManager.activeTurn.value?.detail)
    }

    @Test
    fun backgroundSyncWorker_offlineSyncPreservesExistingWidgetInboxUnreadCounts() = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        database.machineDao().upsertAsPrimary(
            MachineEntity(
                machineId = "m-offline",
                displayName = "Offline Host",
                baseUrl = "http://127.0.0.1:1",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1L,
            ),
        )
        WidgetInboxCache.updateCounts(
            context = context,
            machineId = "m-offline",
            counts = mapOf("ops" to 3, "coder" to 1),
        )
        assertEquals(mapOf("ops" to 3, "coder" to 1), WidgetInboxCache.readCounts(context, "m-offline"))

        HyloBackgroundSyncWorker.entryPointOverride = FakeSyncEntryPoint(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            genUiBoardRepository = genUiBoardRepository,
            gatewaySessionEngine = sessionEngine,
        )
        val worker = TestListenableWorkerBuilder.from(context, HyloBackgroundSyncWorker::class.java).build()
        val result = worker.doWork()
        assertTrue("Expected Result.Success but was $result", result is ListenableWorker.Result.Success)
        assertEquals(
            "Offline background sync must preserve cached unread counts",
            mapOf("ops" to 3, "coder" to 1),
            WidgetInboxCache.readCounts(context, "m-offline"),
        )
    }

    @Test
    fun backgroundSyncWorker_runsThroughWorkManagerFrameworkBuilderAndBoundsRetry() = runBlocking {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        database.machineDao().upsertAsPrimary(
            MachineEntity(
                machineId = "m-sync",
                displayName = "Sync Host",
                baseUrl = "http://127.0.0.1:1",
                authKind = AuthKind.SESSION_TOKEN,
                authProviderName = "",
                allowPrivateCleartext = true,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1L,
            ),
        )

        // 1. Success path through WorkManager's reflective constructor (TestListenableWorkerBuilder).
        HyloBackgroundSyncWorker.entryPointOverride = FakeSyncEntryPoint(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            genUiBoardRepository = genUiBoardRepository,
            gatewaySessionEngine = sessionEngine,
        )
        val worker = TestListenableWorkerBuilder.from(context, HyloBackgroundSyncWorker::class.java).build()
        val result = worker.doWork()
        assertTrue("Expected Result.Success but was $result", result is ListenableWorker.Result.Success)

        // 2. Bounded retry off-by-one: runAttemptCount + 1 < MAX_ATTEMPTS.
        HyloBackgroundSyncWorker.entryPointOverride = ThrowingGenUiEntryPoint(
            machineDao = database.machineDao(),
            agentProfileDao = database.agentProfileDao(),
            preferencesRepository = preferencesRepository,
            gatewaySessionEngine = sessionEngine,
        )
        val firstAttempt = TestListenableWorkerBuilder.from(context, HyloBackgroundSyncWorker::class.java)
            .setRunAttemptCount(0)
            .build()
        val firstResult = firstAttempt.doWork()
        assertTrue("Expected Result.Retry on attempt 0 but was $firstResult", firstResult is ListenableWorker.Result.Retry)

        val finalAttempt = TestListenableWorkerBuilder.from(context, HyloBackgroundSyncWorker::class.java)
            .setRunAttemptCount(HyloBackgroundSyncWorker.MAX_ATTEMPTS - 1)
            .build()
        val finalResult = finalAttempt.doWork()
        assertTrue(
            "Expected Result.Success on final bounded attempt but was $finalResult",
            finalResult is ListenableWorker.Result.Success,
        )
    }

    @Test
    fun backgroundSyncScheduler_enqueuesUniquePeriodicWorkWith15MinuteFloorAndCancelsCleanly() {
        assertEquals(15L * 60L * 1000L, HyloBackgroundSyncScheduler.PERIODIC_INTERVAL_MILLIS)
        WorkManagerTestInitHelper.initializeTestWorkManager(context)

        HyloBackgroundSyncScheduler.enqueue(context)
        val enqueued = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(HyloBackgroundSyncScheduler.UNIQUE_WORK_NAME)
            .get()
        assertEquals(1, enqueued.size)
        assertEquals(WorkInfo.State.ENQUEUED, enqueued.first().state)

        HyloBackgroundSyncScheduler.cancel(context)
        val cancelled = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(HyloBackgroundSyncScheduler.UNIQUE_WORK_NAME)
            .get()
        assertTrue(cancelled.none { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })
    }

    @Test
    fun keepAliveService_channelNotificationSignedSettingsIntentAndStartStopReconciliation() {
        HyloTeammateKeepAliveService.createKeepAliveChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java)
        val channel = nm.getNotificationChannel(HyloTeammateKeepAliveService.CHANNEL_KEEP_ALIVE)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_MIN, channel.importance)
        assertFalse(channel.canShowBadge())

        val notification = HyloTeammateKeepAliveService.buildKeepAliveNotification(context)
        assertEquals(
            "Keeping teammate alerts connected",
            notification.extras.getString(Notification.EXTRA_TITLE),
        )
        assertTrue((notification.flags and Notification.FLAG_ONGOING_EVENT) != 0)
        assertEquals(1, androidx.core.app.NotificationCompat.getActionCount(notification))
        val action = androidx.core.app.NotificationCompat.getAction(notification, 0)!!
        assertEquals("Turn off", action.title.toString())

        val contentIntent = Shadows.shadowOf(notification.contentIntent).savedIntent
        assertTrue(HyloSystemIntents.hasValidInternalToken(context, contentIntent))
        val parsed = HyloSystemIntents.parseSystemAction(context, contentIntent) as HyloSystemAction.SelectDestination
        assertEquals(TopLevelDestination.HOST, parsed.destination)
        assertEquals(HyloSystemIntents.ANDROID16_SYSTEM_CATEGORY_KEY, parsed.configCategory)

        val stopIntent = Shadows.shadowOf(action.actionIntent).savedIntent
        assertTrue(HyloSystemIntents.hasValidInternalToken(context, stopIntent))
        assertEquals(HyloSystemIntents.ACTION_STOP_KEEP_ALIVE, stopIntent.action)

        val app = context as Application
        if (BuildConfig.ENABLE_KEEP_ALIVE_FGS) {
            assertTrue(HyloTeammateKeepAliveService.start(context))
            val started = Shadows.shadowOf(app).nextStartedService
            assertNotNull(started)
            assertTrue(started.component!!.className.endsWith("HyloTeammateKeepAliveService"))

            assertTrue(HyloTeammateKeepAliveService.stop(context))
            val stopped = Shadows.shadowOf(app).nextStoppedService
            assertNotNull(stopped)
            assertTrue(stopped.component!!.className.endsWith("HyloTeammateKeepAliveService"))
        } else {
            assertFalse(HyloTeammateKeepAliveService.start(context))
            assertNull(Shadows.shadowOf(app).nextStartedService)
        }
    }

    @Test
    fun keepAliveService_onTimeout_stopsForegroundAndStopsSelf() {
        val controller = Robolectric.buildService(HyloTeammateKeepAliveService::class.java).create()
        val service = controller.get()
        service.onTimeout(1, ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING)
        assertTrue(Shadows.shadowOf(service).isStoppedBySelf)
    }

    private class FakeSyncEntryPoint(
        private val machineDao: MachineDao,
        private val agentProfileDao: AgentProfileDao,
        private val preferencesRepository: HyloPreferencesRepository,
        private val genUiBoardRepository: GenUiBoardRepository,
        private val gatewaySessionEngine: GatewaySessionEngine,
    ) : HyloBackgroundSyncEntryPoint {
        override fun machineDao(): MachineDao = machineDao
        override fun agentProfileDao(): AgentProfileDao = agentProfileDao
        override fun preferencesRepository(): HyloPreferencesRepository = preferencesRepository
        override fun genUiBoardRepository(): GenUiBoardRepository = genUiBoardRepository
        override fun gatewaySessionEngine(): GatewaySessionEngine = gatewaySessionEngine
    }

    private class ThrowingGenUiEntryPoint(
        private val machineDao: MachineDao,
        private val agentProfileDao: AgentProfileDao,
        private val preferencesRepository: HyloPreferencesRepository,
        private val gatewaySessionEngine: GatewaySessionEngine,
    ) : HyloBackgroundSyncEntryPoint {
        override fun machineDao(): MachineDao = machineDao
        override fun agentProfileDao(): AgentProfileDao = agentProfileDao
        override fun preferencesRepository(): HyloPreferencesRepository = preferencesRepository
        override fun genUiBoardRepository(): GenUiBoardRepository =
            throw IllegalStateException("simulated board repository failure")
        override fun gatewaySessionEngine(): GatewaySessionEngine = gatewaySessionEngine
    }
}
