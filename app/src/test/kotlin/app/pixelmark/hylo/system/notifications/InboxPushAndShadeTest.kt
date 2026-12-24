package app.pixelmark.hylo.system.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.BuildConfig
import app.pixelmark.hylo.MainActivity
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.HermesInboxDao
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxPendingMutationEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.inbox.InboxPushPayloadDto
import app.pixelmark.hylo.core.network.inbox.InboxPushPayloadJobDto
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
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
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InboxPushAndShadeTest {

    private lateinit var context: Context
    private lateinit var database: HyloDatabase
    private lateinit var inboxDao: HermesInboxDao
    private lateinit var scope: CoroutineScope
    private val flushedMachineIds = mutableListOf<String>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        database = HyloDatabase.buildInMemory(context)
        inboxDao = database.hermesInboxDao()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        flushedMachineIds.clear()
        InboxSyncTrigger.onEnqueueMutationFlush = { _, machineId ->
            flushedMachineIds += machineId
        }
        InboxSyncTrigger.onEnqueueDeltaSync = null

        runBlocking {
            database.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = MACHINE_ID,
                    displayName = "Test Host",
                    baseUrl = "https://inbox.example.ts.net",
                    authKind = AuthKind.NATIVE_PKCE,
                    authProviderName = "nous",
                    allowPrivateCleartext = false,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_700_000_000_000L,
                ),
            )
        }
    }

    @After
    fun tearDown() {
        InboxSyncTrigger.onEnqueueMutationFlush = null
        InboxSyncTrigger.onEnqueueDeltaSync = null
        scope.cancel()
        database.close()
    }

    @Test
    fun unifiedPushAuthorization_validatesTokenAndDistributorPackage() {
        val expectedToken = "0123456789abcdef0123456789abcdef"
        val distributor = "io.heckel.ntfy"

        // Valid token + matching distributor package
        assertTrue(
            InboxUnifiedPushValidator.isAuthorizedBroadcast(
                expectedToken = expectedToken,
                expectedDistributor = distributor,
                receivedToken = expectedToken,
                senderPackage = distributor,
            ),
        )

        // Valid token + null senderPackage (API < 34)
        assertTrue(
            InboxUnifiedPushValidator.isAuthorizedBroadcast(
                expectedToken = expectedToken,
                expectedDistributor = distributor,
                receivedToken = expectedToken,
                senderPackage = null,
            ),
        )

        // Wrong token must be rejected
        assertFalse(
            InboxUnifiedPushValidator.isAuthorizedBroadcast(
                expectedToken = expectedToken,
                expectedDistributor = distributor,
                receivedToken = "ffffffffffffffffffffffffffffffff",
                senderPackage = distributor,
            ),
        )

        // Blank or null expected / received token must be rejected
        assertFalse(
            InboxUnifiedPushValidator.isAuthorizedBroadcast(
                expectedToken = "",
                expectedDistributor = distributor,
                receivedToken = expectedToken,
                senderPackage = distributor,
            ),
        )
        assertFalse(
            InboxUnifiedPushValidator.isAuthorizedBroadcast(
                expectedToken = expectedToken,
                expectedDistributor = distributor,
                receivedToken = "   ",
                senderPackage = distributor,
            ),
        )
        assertFalse(
            InboxUnifiedPushValidator.isAuthorizedBroadcast(
                expectedToken = null,
                expectedDistributor = distributor,
                receivedToken = null,
                senderPackage = distributor,
            ),
        )

        // Mismatched sentFromPackage must be rejected
        assertFalse(
            InboxUnifiedPushValidator.isAuthorizedBroadcast(
                expectedToken = expectedToken,
                expectedDistributor = distributor,
                receivedToken = expectedToken,
                senderPackage = "com.evil.spoofed.distributor",
            ),
        )
    }

    @Test
    fun unifiedPushEndpointValidator_enforcesStrictHttpsWithoutUserinfoOrFragments() {
        assertTrue(InboxUnifiedPushValidator.isValidHttpsEndpoint("https://ntfy.sh/up_topic_123?up=1"))
        assertTrue(InboxUnifiedPushValidator.isValidHttpsEndpoint("https://push.example.com:8443/v1/sub/abc"))

        // Non-HTTPS rejected
        assertFalse(InboxUnifiedPushValidator.isValidHttpsEndpoint("http://ntfy.sh/up_topic_123"))
        assertFalse(InboxUnifiedPushValidator.isValidHttpsEndpoint("ws://ntfy.sh/up_topic_123"))
        assertFalse(InboxUnifiedPushValidator.isValidHttpsEndpoint("javascript:alert(1)"))

        // Embedded userinfo rejected
        assertFalse(InboxUnifiedPushValidator.isValidHttpsEndpoint("https://user:pass@ntfy.sh/up_topic_123"))
        assertFalse(InboxUnifiedPushValidator.isValidHttpsEndpoint("https://user@ntfy.sh/up_topic_123"))
        assertFalse(InboxUnifiedPushValidator.isValidHttpsEndpoint("https://@ntfy.sh/up_topic_123"))

        // Fragments rejected (including trailing empty fragment)
        assertFalse(InboxUnifiedPushValidator.isValidHttpsEndpoint("https://ntfy.sh/up_topic_123#section"))
        assertFalse(InboxUnifiedPushValidator.isValidHttpsEndpoint("https://ntfy.sh/up_topic_123#"))

        // Oversized (>1000 chars), blank, or whitespace rejected
        assertFalse(InboxUnifiedPushValidator.isValidHttpsEndpoint(""))
        assertFalse(InboxUnifiedPushValidator.isValidHttpsEndpoint("https://ntfy.sh/bad path"))
        assertFalse(InboxUnifiedPushValidator.isValidHttpsEndpoint("https://ntfy.sh/" + "a".repeat(1000)))
    }

    @Test
    fun flavorManifestAndTransport_isolateUnifiedPushStrictlyToFoss() {
        val appDir = locateAppModuleDir()
        val mainManifest = File(appDir, "src/main/AndroidManifest.xml").readText()
        val fossManifest = File(appDir, "src/foss/AndroidManifest.xml").readText()
        val playManifest = File(appDir, "src/play/AndroidManifest.xml").readText()

        assertTrue(fossManifest.contains("org.unifiedpush.android.distributor.REGISTER"))
        assertTrue(fossManifest.contains("FossUnifiedPushReceiver"))
        assertTrue(fossManifest.contains("org.unifiedpush.android.connector.NEW_ENDPOINT"))
        assertTrue(fossManifest.contains("org.unifiedpush.android.connector.MESSAGE"))
        assertTrue(fossManifest.contains("org.unifiedpush.android.connector.UNREGISTERED"))
        assertTrue(fossManifest.contains("org.unifiedpush.android.connector.REGISTRATION_FAILED"))

        assertFalse(playManifest.contains("unifiedpush"))
        assertFalse(playManifest.contains("FossUnifiedPushReceiver"))
        assertFalse(mainManifest.contains("unifiedpush"))
        assertFalse(mainManifest.contains("FossUnifiedPushReceiver"))

        when (BuildConfig.FLAVOR) {
            "foss" -> {
                val transport = Class.forName(
                    "app.pixelmark.hylo.system.notifications.FossUnifiedPushTransport",
                ).getDeclaredConstructor().newInstance() as InboxPushTransport
                assertTrue(transport.isSupported)
            }

            "play" -> {
                val transport = Class.forName(
                    "app.pixelmark.hylo.system.notifications.PlayInboxPushTransport",
                ).getDeclaredConstructor().newInstance() as InboxPushTransport
                assertFalse(transport.isSupported)
                assertTrue(transport.findInstalledDistributors(context).isEmpty())
                assertNull(transport.readConfiguredDistributor(context))
                assertFalse(transport.registerDistributor(context, MACHINE_ID, "io.heckel.ntfy"))
            }
        }
    }

    @Test
    fun actionReceiver_rejectsMissingAndForgedInternalToken() = runBlocking {
        seedItem(remoteId = 101L)
        val receiver = createReceiver(fixedNowMs = 1_750_000_000_000L)

        // Missing internal token
        val missingTokenIntent = Intent(context, InboxNotificationActionReceiver::class.java).apply {
            action = InboxNotificationActionReceiver.ACTION_MARK_READ
            putExtra(InboxNotificationActionReceiver.EXTRA_MACHINE_ID, MACHINE_ID)
            putExtra(InboxNotificationActionReceiver.EXTRA_REMOTE_ITEM_ID, 101L)
        }
        assertFalse(receiver.handleAction(context, missingTokenIntent))

        // Forged internal token
        val forgedTokenIntent = InboxNotificationActionReceiver.createSignedActionIntent(
            context = context,
            action = InboxNotificationActionReceiver.ACTION_ARCHIVE,
            machineId = MACHINE_ID,
            remoteItemId = 101L,
        ).apply {
            putExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN, "forged-external-token")
        }
        assertFalse(receiver.handleAction(context, forgedTokenIntent))

        val untouched = inboxDao.getItemByRemoteId(MACHINE_ID, 101L)!!
        assertFalse(untouched.read)
        assertFalse(untouched.archived)
        assertTrue(inboxDao.getPendingMutations(MACHINE_ID).isEmpty())
        assertTrue(flushedMachineIds.isEmpty())
    }

    @Test
    fun actionReceiver_appliesSignedMarkReadArchiveSnoozeAndMuteJobIntoRoomAndOutbox() = runBlocking {
        seedItem(remoteId = 201L, starred = true)
        seedItem(remoteId = 202L)
        seedItem(remoteId = 203L)
        seedItem(remoteId = 204L)
        seedItem(remoteId = 205L)
        inboxDao.upsertJobRule(
            InboxJobRuleEntity(
                machineId = MACHINE_ID,
                profileName = "ops",
                jobId = "nightly-backup",
                jobName = "Nightly Backup",
            ),
        )

        val fixedNowMs = 1_750_000_000_000L
        val fixedNowSec = fixedNowMs / 1_000.0
        val receiver = createReceiver(fixedNowMs = fixedNowMs)

        // Post a real notification so we can confirm cancellation on action execution.
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)
        val payload = InboxPushPayloadDto(
            id = 77L,
            kind = "cron",
            ch = InboxNotificationPoster.CHANNEL_CRON_RESULTS,
            title = "Nightly Backup finished",
            text = "All snapshots verified",
            item = 201L,
            job = InboxPushPayloadJobDto(p = "ops", id = "nightly-backup", n = "Nightly Backup"),
        )
        assertTrue(InboxNotificationPoster.post(context, inboxDao, MACHINE_ID, payload, fixedNowMs))
        val notifTag = InboxNotificationPoster.tagForEvent(77L)
        val notifId = InboxNotificationPoster.notificationIdForEvent(77L)
        assertNotNull(shadowNm.getNotification(notifTag, notifId))

        // 1. ACTION_MARK_READ (single item) — preserves starred=true & cancels notification
        val markReadIntent = InboxNotificationActionReceiver.createSignedActionIntent(
            context = context,
            action = InboxNotificationActionReceiver.ACTION_MARK_READ,
            machineId = MACHINE_ID,
            remoteItemId = 201L,
            notificationId = notifId,
            notificationTag = notifTag,
        )
        assertTrue(receiver.handleAction(context, markReadIntent))
        val afterRead = inboxDao.getItemByRemoteId(MACHINE_ID, 201L)!!
        assertTrue(afterRead.read)
        assertTrue(afterRead.starred)
        assertFalse(afterRead.archived)
        assertNull(shadowNm.getNotification(notifTag, notifId))

        // 2. ACTION_ARCHIVE (single item)
        val archiveIntent = InboxNotificationActionReceiver.createSignedActionIntent(
            context = context,
            action = InboxNotificationActionReceiver.ACTION_ARCHIVE,
            machineId = MACHINE_ID,
            remoteItemId = 202L,
        )
        assertTrue(receiver.handleAction(context, archiveIntent))
        val afterArchive = inboxDao.getItemByRemoteId(MACHINE_ID, 202L)!!
        assertTrue(afterArchive.archived)

        // 3. ACTION_SNOOZE_1H
        val snoozeIntent = InboxNotificationActionReceiver.createSignedActionIntent(
            context = context,
            action = InboxNotificationActionReceiver.ACTION_SNOOZE_1H,
            machineId = MACHINE_ID,
            remoteItemId = 203L,
        )
        assertTrue(receiver.handleAction(context, snoozeIntent))
        val afterSnooze = inboxDao.getItemByRemoteId(MACHINE_ID, 203L)!!
        assertEquals(fixedNowSec + 3_600.0, afterSnooze.snoozedUntilEpochSec!!, 0.001)

        // 4. ACTION_MUTE_JOB_4H
        val muteIntent = InboxNotificationActionReceiver.createSignedActionIntent(
            context = context,
            action = InboxNotificationActionReceiver.ACTION_MUTE_JOB_4H,
            machineId = MACHINE_ID,
            profileName = "ops",
            jobId = "nightly-backup",
            jobName = "Nightly Backup",
        )
        assertTrue(receiver.handleAction(context, muteIntent))
        val mutedRule = inboxDao.getJobRule(MACHINE_ID, "ops", "nightly-backup")!!
        assertEquals(fixedNowSec + 14_400.0, mutedRule.mutedUntilEpochSec!!, 0.001)

        // 5. Digest bulk ACTION_MARK_READ via memberItemIds
        val bulkReadIntent = InboxNotificationActionReceiver.createSignedActionIntent(
            context = context,
            action = InboxNotificationActionReceiver.ACTION_MARK_READ,
            machineId = MACHINE_ID,
            memberItemIds = listOf(204L, 205L),
        )
        assertTrue(receiver.handleAction(context, bulkReadIntent))
        assertTrue(inboxDao.getItemByRemoteId(MACHINE_ID, 204L)!!.read)
        assertTrue(inboxDao.getItemByRemoteId(MACHINE_ID, 205L)!!.read)

        val mutations = inboxDao.getPendingMutations(MACHINE_ID)
        assertEquals(5, mutations.size)
        assertEquals(InboxPendingMutationEntity.KIND_ITEM_STATE, mutations[0].kind)
        assertEquals(201L, mutations[0].remoteItemId)
        assertTrue(mutations[0].payloadJson.contains("\"read\":true"))

        assertEquals(InboxPendingMutationEntity.KIND_ITEM_STATE, mutations[1].kind)
        assertEquals(202L, mutations[1].remoteItemId)
        assertTrue(mutations[1].payloadJson.contains("\"archived\":true"))

        assertEquals(InboxPendingMutationEntity.KIND_ITEM_STATE, mutations[2].kind)
        assertEquals(203L, mutations[2].remoteItemId)
        assertTrue(mutations[2].payloadJson.contains("\"snoozed_until\":"))

        assertEquals(InboxPendingMutationEntity.KIND_JOB_RULE, mutations[3].kind)
        assertTrue(mutations[3].payloadJson.contains("\"job_id\":\"nightly-backup\""))
        assertTrue(mutations[3].payloadJson.contains("\"mute_for\":14400"))

        assertEquals(InboxPendingMutationEntity.KIND_BULK_READ, mutations[4].kind)
        assertTrue(mutations[4].payloadJson.contains("\"action\":\"read\""))
        assertTrue(mutations[4].payloadJson.contains("204"))
        assertTrue(mutations[4].payloadJson.contains("205"))

        assertEquals(listOf(MACHINE_ID, MACHINE_ID, MACHINE_ID, MACHINE_ID, MACHINE_ID), flushedMachineIds)
    }

    @Test
    fun notificationPoster_deduplicatesEvent42EnforcesVisibilityPrivateAndAttachesSignedActions() = runBlocking {
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        val shadowNm = Shadows.shadowOf(notificationManager)

        val resultsPayload = InboxPushPayloadDto(
            id = 42L,
            kind = "cron",
            ch = InboxNotificationPoster.CHANNEL_CRON_RESULTS,
            title = "Daily digest compiled",
            text = "Sensitive report summary body",
            item = 9001L,
            job = InboxPushPayloadJobDto(p = "default", id = "daily-compile", n = "Daily Compile"),
        )

        // First post succeeds; duplicate evt-42 is suppressed
        assertTrue(InboxNotificationPoster.post(context, inboxDao, MACHINE_ID, resultsPayload, 1_750_000_000_000L))
        assertFalse(InboxNotificationPoster.post(context, inboxDao, MACHINE_ID, resultsPayload, 1_750_000_005_000L))

        val tag = InboxNotificationPoster.tagForEvent(42L)
        val notifId = InboxNotificationPoster.notificationIdForEvent(42L)
        assertEquals("evt-42", tag)
        assertEquals(1, shadowNm.allNotifications.size)

        val posted = shadowNm.getNotification(tag, notifId)
        assertNotNull(posted)
        assertEquals(Notification.VISIBILITY_PRIVATE, posted.visibility)
        assertTrue((posted.flags and Notification.FLAG_ONLY_ALERT_ONCE) != 0)
        assertNotNull(posted.publicVersion)
        assertEquals(
            InboxNotificationPoster.PUBLIC_LOCKSCREEN_TEXT,
            posted.publicVersion.extras.getString(Notification.EXTRA_TEXT),
        )

        // All 5 canonical channels created
        val createdChannelIds = shadowNm.notificationChannels
            .map { (it as NotificationChannel).id }
            .toSet()
        assertTrue(InboxNotificationPoster.CHANNEL_ALERTS_FAILURES in createdChannelIds)
        assertTrue(InboxNotificationPoster.CHANNEL_CRON_RESULTS in createdChannelIds)
        assertTrue(InboxNotificationPoster.CHANNEL_DIGESTS in createdChannelIds)
        assertTrue(InboxNotificationPoster.CHANNEL_ARTIFACTS_FILES in createdChannelIds)
        assertTrue(InboxNotificationPoster.CHANNEL_SYNC_HEALTH in createdChannelIds)

        // Tap intent launches MainActivity with signed deep-link extras
        val tapIntent = Shadows.shadowOf(posted.contentIntent!!).savedIntent
        assertEquals(MainActivity::class.java.name, tapIntent.component?.className)
        assertTrue(InboxNotificationActionReceiver.verifyInternalToken(context, tapIntent))
        assertEquals(MACHINE_ID, tapIntent.getStringExtra(InboxNotificationPoster.EXTRA_OPEN_INBOX_MACHINE_ID))
        assertEquals(9001L, tapIntent.getLongExtra(InboxNotificationPoster.EXTRA_OPEN_INBOX_ITEM_ID, -1L))
        assertEquals(InboxItemEntity.LANE_RESULTS, tapIntent.getStringExtra(InboxNotificationPoster.EXTRA_OPEN_INBOX_LANE))

        // Results channel has 3 signed actions: Mark Read, Archive, Mute 4h
        assertEquals(3, NotificationCompat.getActionCount(posted))
        assertEquals("Mark Read", NotificationCompat.getAction(posted, 0)?.title?.toString())
        assertEquals("Archive", NotificationCompat.getAction(posted, 1)?.title?.toString())
        assertEquals("Mute 4h", NotificationCompat.getAction(posted, 2)?.title?.toString())
        for (i in 0 until 3) {
            val actionIntent = Shadows.shadowOf(NotificationCompat.getAction(posted, i)!!.actionIntent!!).savedIntent
            assertTrue(InboxNotificationActionReceiver.verifyInternalToken(context, actionIntent))
            assertEquals(MACHINE_ID, actionIntent.getStringExtra(InboxNotificationActionReceiver.EXTRA_MACHINE_ID))
        }

        // Alerts channel has 3 actions: Mark Read, Snooze 1h, Mute 4h
        val alertNotif = InboxNotificationPoster.buildNotification(
            context = context,
            machineId = MACHINE_ID,
            payload = InboxPushPayloadDto(
                id = 43L,
                kind = "alert",
                ch = InboxNotificationPoster.CHANNEL_ALERTS_FAILURES,
                title = "Cron job failed",
                text = "Exit code 1",
                item = 9002L,
                job = InboxPushPayloadJobDto(p = "ops", id = "sync-job", n = "Sync Job"),
            ),
        )
        assertEquals(3, NotificationCompat.getActionCount(alertNotif))
        assertEquals("Mark Read", NotificationCompat.getAction(alertNotif, 0)?.title?.toString())
        assertEquals("Snooze 1h", NotificationCompat.getAction(alertNotif, 1)?.title?.toString())
        assertEquals("Mute 4h", NotificationCompat.getAction(alertNotif, 2)?.title?.toString())

        // Digests channel has 3 actions: Mark All Read, Archive All, Open Digest
        val digestNotif = InboxNotificationPoster.buildNotification(
            context = context,
            machineId = MACHINE_ID,
            payload = InboxPushPayloadDto(
                id = 44L,
                kind = "digest",
                ch = InboxNotificationPoster.CHANNEL_DIGESTS,
                title = "Morning Digest (2 items)",
                text = "Build passed; Backup completed",
                batch = 7L,
                memberItemIds = listOf(9003L, 9004L),
            ),
        )
        assertEquals(3, NotificationCompat.getActionCount(digestNotif))
        assertEquals("Mark All Read", NotificationCompat.getAction(digestNotif, 0)?.title?.toString())
        assertEquals("Archive All", NotificationCompat.getAction(digestNotif, 1)?.title?.toString())
        assertEquals("Open Digest", NotificationCompat.getAction(digestNotif, 2)?.title?.toString())
    }

    private fun createReceiver(fixedNowMs: Long): InboxNotificationActionReceiver =
        InboxNotificationActionReceiver().apply {
            hermesInboxDao = inboxDao
            engineScope = scope
            clockMs = { fixedNowMs }
        }

    private suspend fun seedItem(
        remoteId: Long,
        read: Boolean = false,
        starred: Boolean = false,
        archived: Boolean = false,
    ) {
        inboxDao.upsertItem(
            InboxItemEntity(
                machineId = MACHINE_ID,
                remoteId = remoteId,
                source = "cron",
                lane = InboxItemEntity.LANE_RESULTS,
                title = "Item $remoteId",
                summary = "Summary $remoteId",
                read = read,
                starred = starred,
                archived = archived,
                tsEpochSec = 1_750_000_000.0,
            ),
        )
    }

    private fun locateAppModuleDir(): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "app/src/main/AndroidManifest.xml")
            if (candidate.isFile) return File(dir, "app")
            if (File(dir, "src/main/AndroidManifest.xml").isFile && dir.name == "app") return dir
            dir = dir.parentFile
        }
        error("Could not locate :app module directory from user.dir=${System.getProperty("user.dir")}")
    }

    companion object {
        private const val MACHINE_ID: String = "machine-inbox-test-1"
    }
}
