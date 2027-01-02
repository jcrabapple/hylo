package app.pixelmark.hylo.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import app.pixelmark.hylo.core.database.dao.HermesInboxDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.buildSafeFtsQuery
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxNotificationEventEntity
import app.pixelmark.hylo.core.database.entity.InboxPendingMutationEntity
import app.pixelmark.hylo.core.database.entity.InboxScheduleEntity
import app.pixelmark.hylo.core.database.entity.InboxSeenDeliveryEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.AuthKind
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HermesInboxDatabaseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: HyloDatabase
    private lateinit var machineDao: MachineDao
    private lateinit var inboxDao: HermesInboxDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = HyloDatabase.buildInMemory(context)
        machineDao = db.machineDao()
        inboxDao = db.hermesInboxDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun serverConfig_crudSyncCursorAndNotifySummary() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-a", isPrimary = true))

        inboxDao.observeServer("machine-a").test {
            assertNull(awaitItem())

            inboxDao.upsertServer(
                InboxServerEntity(
                    machineId = "machine-a",
                    serverUrl = "https://inbox.aurora.ts.net",
                    deviceId = "dev-1",
                    deviceName = "Pixel 9 Pro",
                    allowInsecureLanHttp = false,
                    hasCfAccess = true,
                    pushEnabled = true,
                    pushDistributor = "io.heckel.ntfy",
                ),
            )
            val inserted = awaitItem()
            assertNotNull(inserted)
            assertEquals("https://inbox.aurora.ts.net", inserted?.serverUrl)
            assertEquals(true, inserted?.hasCfAccess)
            assertEquals(0L, inserted?.lastSyncRev)

            inboxDao.updateSyncCursor(
                machineId = "machine-a",
                lastSyncRev = 42L,
                rulesVersion = 7,
                lastSyncedAtEpochMs = 1_798_000_000_000L,
                lastSyncError = null,
            )
            val synced = awaitItem()
            assertEquals(42L, synced?.lastSyncRev)
            assertEquals(7, synced?.rulesVersion)
            assertEquals(1_798_000_000_000L, synced?.lastSyncedAtEpochMs)

            inboxDao.updateNotifySummary(
                machineId = "machine-a",
                muteAllUntilEpochSec = 1_798_003_600.0,
                dndHard = true,
                quietBreakthrough = "none",
                heldQuietCount = 3,
                heldDigestCount = 5,
                nextDigestAtEpochSec = 1_798_020_000.0,
            )
            val updatedSummary = awaitItem()
            assertEquals(true, updatedSummary?.dndHard)
            assertEquals("none", updatedSummary?.quietBreakthrough)
            assertEquals(3, updatedSummary?.heldQuietCount)
            assertEquals(5, updatedSummary?.heldDigestCount)
            assertEquals(1_798_020_000.0, updatedSummary?.nextDigestAtEpochSec)

            inboxDao.deleteServer("machine-a")
            assertNull(awaitItem())

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun itemQueries_filterByLaneDigestAttentionSnoozeStarredArchiveAndUnreadCounts() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-a", isPrimary = true))
        machineDao.upsert(sampleMachine(id = "machine-b", isPrimary = false))

        val now = 1_798_000_000.0
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = "machine-a",
                    remoteId = 101L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "cron",
                    title = "Daily Repo Health",
                    summary = "All 42 checks passed",
                    tsEpochSec = now - 100.0,
                    rev = 1L,
                ),
                InboxItemEntity(
                    machineId = "machine-a",
                    remoteId = 102L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_ACTIVITY,
                    category = "cron",
                    title = "Session Cleanup",
                    summary = "Pruned 12 stale sessions",
                    tsEpochSec = now - 90.0,
                    rev = 2L,
                ),
                InboxItemEntity(
                    machineId = "machine-a",
                    remoteId = 103L,
                    source = "delivery",
                    lane = InboxItemEntity.LANE_DELIVERY,
                    category = "digest",
                    title = "Morning AI Briefing",
                    summary = "Top 5 releases overnight",
                    body = "<h1>Morning AI Briefing</h1>",
                    bodyContentType = InboxItemEntity.BODY_TYPE_HTML,
                    tsEpochSec = now - 50.0,
                    starred = true,
                    rev = 3L,
                    hasFullBody = true,
                ),
                InboxItemEntity(
                    machineId = "machine-a",
                    remoteId = 104L,
                    source = "note",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "alert",
                    title = "Backup Checksum Mismatch",
                    summary = "Snapshot verification failed on node-2",
                    attention = true,
                    tsEpochSec = now - 20.0,
                    rev = 4L,
                ),
                InboxItemEntity(
                    machineId = "machine-a",
                    remoteId = 105L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "report",
                    title = "Snoozed Quarterly Audit",
                    summary = "Review tomorrow",
                    snoozedUntilEpochSec = now + 3600.0,
                    tsEpochSec = now - 10.0,
                    rev = 5L,
                ),
                InboxItemEntity(
                    machineId = "machine-a",
                    remoteId = 106L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "cron",
                    title = "Archived Deploy Note",
                    summary = "Already handled",
                    archived = true,
                    starred = true,
                    tsEpochSec = now - 5.0,
                    rev = 6L,
                ),
                InboxItemEntity(
                    machineId = "machine-a",
                    remoteId = 107L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "cron",
                    title = "Noisy Heartbeat",
                    summary = "OK",
                    noise = true,
                    tsEpochSec = now - 2.0,
                    rev = 7L,
                ),
                // Sibling machine with same remoteId=101 must remain completely isolated
                InboxItemEntity(
                    machineId = "machine-b",
                    remoteId = 101L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    category = "cron",
                    title = "Host B Item",
                    summary = "Different host",
                    tsEpochSec = now,
                    rev = 1L,
                ),
            ),
        )

        val results = inboxDao.observeItemsByLane("machine-a", InboxItemEntity.LANE_RESULTS, now).first()
        assertEquals(listOf(107L, 104L, 101L), results.map { it.remoteId })

        val activity = inboxDao.observeItemsByLane("machine-a", InboxItemEntity.LANE_ACTIVITY, now).first()
        assertEquals(listOf(102L), activity.map { it.remoteId })

        val digests = inboxDao.observeDigests("machine-a", now).first()
        assertEquals(listOf(103L), digests.map { it.remoteId })

        val attention = inboxDao.observeAttentionItems("machine-a", now).first()
        assertEquals(listOf(104L), attention.map { it.remoteId })

        val starred = inboxDao.observeStarredItems("machine-a").first()
        assertEquals(listOf(106L, 103L), starred.map { it.remoteId })

        val snoozed = inboxDao.observeSnoozedItems("machine-a", now).first()
        assertEquals(listOf(105L), snoozed.map { it.remoteId })

        val archived = inboxDao.observeArchivedItems("machine-a").first()
        assertEquals(listOf(106L), archived.map { it.remoteId })

        // Unread explicit includes both results and delivery lanes, excludes activity, archived, and snoozed; prioritizes attention first.
        // Because item 107 was inserted directly with lane=results (bypassing classifyLane), list and count stay 1:1 consistent.
        val unreadExplicit = inboxDao.observeUnreadExplicitItems("machine-a", now, limit = 10).first()
        assertEquals(listOf(104L, 107L, 103L, 101L), unreadExplicit.map { it.remoteId })
        val counts = inboxDao.observeUnreadCounts("machine-a", now).first()
        assertEquals(4, counts.inboxUnread)
        assertEquals(1, counts.attentionUnread)
        assertEquals(4, inboxDao.observeUnreadInboxCount("machine-a", now).first())
        assertEquals(1, inboxDao.observeUnreadDigestsCount("machine-a", now).first())

        // After snooze expires, item 105 surfaces in results ONLY — never leaks into delivery-only observeDigests
        val afterSnooze = now + 7200.0
        assertTrue(inboxDao.observeSnoozedItems("machine-a", afterSnooze).first().isEmpty())
        assertEquals(listOf(103L), inboxDao.observeDigests("machine-a", afterSnooze).first().map { it.remoteId })
        assertTrue(inboxDao.observeItemsByLane("machine-a", InboxItemEntity.LANE_RESULTS, afterSnooze).first().any { it.remoteId == 105L })

        // Local state update + markAllReadInLane
        inboxDao.updateItemLocalState(
            machineId = "machine-a",
            remoteId = 104L,
            read = true,
            starred = true,
            archived = false,
            snoozedUntilEpochSec = null,
        )
        val updated104 = inboxDao.getItemByRemoteId("machine-a", 104L)
        assertEquals(true, updated104?.read)
        assertEquals(true, updated104?.starred)

        inboxDao.markAllReadInLane("machine-a", InboxItemEntity.LANE_RESULTS, now)
        assertEquals(true, inboxDao.getItemByRemoteId("machine-a", 101L)?.read)
        // Item 103 is in LANE_DELIVERY so still unread; Host B's item 101 is untouched
        assertEquals(false, inboxDao.getItemByRemoteId("machine-a", 103L)?.read)
        assertEquals(false, inboxDao.getItemByRemoteId("machine-b", 101L)?.read)

        // Delete by remoteIds
        inboxDao.deleteItemsByRemoteIds("machine-a", listOf(101L, 107L))
        assertNull(inboxDao.getItemByRemoteId("machine-a", 101L))
        assertNotNull(inboxDao.getItemByRemoteId("machine-b", 101L))
    }

    @Test
    fun fts4Search_matchesAcrossFieldsHandlesUpdatesAndSanitizesPunctuationSafely() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-a", isPrimary = true))
        machineDao.upsert(sampleMachine(id = "machine-b", isPrimary = false))

        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = "machine-a",
                    remoteId = 1L,
                    source = "cron",
                    title = "Linux Kernel 6.18 Release",
                    summary = "Checksum mismatch not found in release notes",
                    body = "Detailed review for kernel build pipeline",
                    groupLabel = "Kernel Watch",
                    profileName = "research",
                    tsEpochSec = 100.0,
                ),
                InboxItemEntity(
                    machineId = "machine-b",
                    remoteId = 1L,
                    source = "cron",
                    title = "Linux Kernel 6.18 on Host B",
                    summary = "Checksum verification passed",
                    groupLabel = "Kernel Watch",
                    profileName = "default",
                    tsEpochSec = 200.0,
                ),
            ),
        )

        // Machine-scoped FTS4 match across title, summary, body, groupLabel, profileName, source
        val hitsByBody = inboxDao.searchItemsFts("machine-a", buildSafeFtsQuery("pipeline"))
        assertEquals(listOf(1L), hitsByBody.map { it.remoteId })
        assertEquals("machine-a", hitsByBody.single().machineId)

        val hitsByProfile = inboxDao.searchItemsFts("machine-a", buildSafeFtsQuery("research"))
        assertEquals(listOf(1L), hitsByProfile.map { it.remoteId })

        // Punctuation, quotes, column syntax, and FTS4 boolean keywords must NEVER crash SQLite
        val nastyQueries = listOf(
            "\"unterminated quote",
            "title:nonexistent_col OR (NOT -checksum) *** :::",
            "NOT OR AND NEAR/3",
            "Kernel 6.18 (release-notes)!",
            "--- ::: () \"\" '' ***",
            "   ",
        )
        for (raw in nastyQueries) {
            val safe = buildSafeFtsQuery(raw)
            // Must execute without throwing SQLiteException
            inboxDao.searchItemsFts("machine-a", safe)
        }
        assertEquals("", buildSafeFtsQuery("--- ::: () \"\""))
        assertEquals(
            listOf(1L),
            inboxDao.searchItemsFts("machine-a", buildSafeFtsQuery("Kernel 6.18 (release-notes)!")).map { it.remoteId },
        )

        // Updating an existing item via upsertItems keeps localId stable and refreshes FTS4 index
        val originalLocalId = inboxDao.getItemByRemoteId("machine-a", 1L)!!.localId
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = "machine-a",
                    remoteId = 1L,
                    source = "cron",
                    title = "Quantum Compiler Benchmark",
                    summary = "Updated summary text",
                    body = "Fresh benchmark body",
                    groupLabel = "Compiler Lab",
                    profileName = "coder",
                    tsEpochSec = 150.0,
                ),
            ),
        )
        assertEquals(originalLocalId, inboxDao.getItemByRemoteId("machine-a", 1L)!!.localId)
        assertTrue(inboxDao.searchItemsFts("machine-a", buildSafeFtsQuery("pipeline")).isEmpty())
        assertEquals(
            listOf(1L),
            inboxDao.searchItemsFts("machine-a", buildSafeFtsQuery("Quantum benchmark")).map { it.remoteId },
        )
    }

    @Test
    fun rulesSchedulesEventsOutboxAndSeenDedup_workPerMachine() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-a", isPrimary = true))

        // Job rules replace & single upsert
        inboxDao.replaceJobRules(
            machineId = "machine-a",
            rules = listOf(
                InboxJobRuleEntity(
                    machineId = "machine-a",
                    profileName = "ops",
                    jobId = "job-z",
                    jobName = "Zebra Backup",
                    mode = InboxJobRuleEntity.MODE_FAILURES,
                ),
                InboxJobRuleEntity(
                    machineId = "machine-a",
                    profileName = "default",
                    jobId = "job-a",
                    jobName = "Alpha Digest",
                    mode = InboxJobRuleEntity.MODE_DIGEST,
                    runs24h = 4,
                    cost30dUsd = 1.25,
                ),
            ),
        )
        assertEquals(
            listOf("job-a", "job-z"),
            inboxDao.observeJobRules("machine-a").first().map { it.jobId },
        )
        inboxDao.upsertJobRule(
            InboxJobRuleEntity(
                machineId = "machine-a",
                profileName = "default",
                jobId = "job-a",
                jobName = "Alpha Digest",
                mode = InboxJobRuleEntity.MODE_IMMEDIATE,
                runs24h = 5,
            ),
        )
        assertEquals(
            InboxJobRuleEntity.MODE_IMMEDIATE,
            inboxDao.observeJobRule("machine-a", "default", "job-a").first()?.mode,
        )

        // Schedules replace
        inboxDao.replaceSchedules(
            machineId = "machine-a",
            schedules = listOf(
                InboxScheduleEntity(
                    machineId = "machine-a",
                    scheduleId = 1,
                    kind = InboxScheduleEntity.KIND_QUIET_HOURS,
                    label = "Overnight Quiet",
                    startMinute = 22 * 60,
                    endMinute = 7 * 60,
                    timezone = "America/Chicago",
                ),
                InboxScheduleEntity(
                    machineId = "machine-a",
                    scheduleId = 2,
                    kind = InboxScheduleEntity.KIND_DIGEST,
                    label = "Morning Digest",
                    startMinute = 8 * 60,
                    slotMinute = 8 * 60,
                    timezone = "America/Chicago",
                ),
            ),
        )
        assertEquals(2, inboxDao.observeSchedules("machine-a").first().size)

        // Notification events ordering & limit
        inboxDao.replaceNotificationEvents(
            machineId = "machine-a",
            events = listOf(
                InboxNotificationEventEntity(
                    machineId = "machine-a",
                    eventId = 10L,
                    itemId = 101L,
                    jobLabel = "Alpha Digest",
                    title = "Older event",
                    channel = "digest",
                    decision = InboxNotificationEventEntity.DECISION_HELD_DIGEST,
                    reason = "digest_slot",
                    createdAtEpochSec = 100.0,
                ),
                InboxNotificationEventEntity(
                    machineId = "machine-a",
                    eventId = 11L,
                    itemId = 104L,
                    jobLabel = "Backup",
                    title = "Newer event",
                    channel = "failures",
                    decision = InboxNotificationEventEntity.DECISION_PUSHED,
                    reason = "failure_immediate",
                    createdAtEpochSec = 200.0,
                ),
            ),
        )
        assertEquals(
            listOf(11L),
            inboxDao.observeNotificationEvents("machine-a", limit = 1).first().map { it.eventId },
        )

        // Outbox FIFO ordering, retry attempt tracking, count observation, and delete
        val m2Id = inboxDao.enqueueMutation(
            InboxPendingMutationEntity(
                machineId = "machine-a",
                remoteItemId = 104L,
                kind = InboxPendingMutationEntity.KIND_ITEM_STATE,
                payloadJson = """{"read":true}""",
                createdAtEpochMs = 2_000L,
            ),
        )
        val m1Id = inboxDao.enqueueMutation(
            InboxPendingMutationEntity(
                machineId = "machine-a",
                remoteItemId = null,
                kind = InboxPendingMutationEntity.KIND_MUTE_ALL,
                payloadJson = """{"until":1798003600}""",
                createdAtEpochMs = 1_000L,
            ),
        )
        assertEquals(2, inboxDao.observePendingMutationCount("machine-a").first())
        assertEquals(
            listOf(m1Id, m2Id),
            inboxDao.getPendingMutations("machine-a").map { it.mutationId },
        )

        inboxDao.markMutationAttempt(m1Id, "503 Service Unavailable")
        val retried = inboxDao.getPendingMutations("machine-a").first()
        assertEquals(1, retried.attemptCount)
        assertEquals("503 Service Unavailable", retried.lastError)

        inboxDao.deleteMutation(m1Id)
        assertEquals(1, inboxDao.observePendingMutationCount("machine-a").first())

        // Cross-transport delivery deduplication + pruning
        val firstRowId = inboxDao.markDeliverySeenIfNew(
            InboxSeenDeliveryEntity("machine-a", "evt:500", seenAtEpochMs = 1_000L),
        )
        assertTrue(firstRowId > 0L)
        val dupRowId = inboxDao.markDeliverySeenIfNew(
            InboxSeenDeliveryEntity("machine-a", "evt:500", seenAtEpochMs = 2_000L),
        )
        assertEquals(-1L, dupRowId)

        inboxDao.markDeliverySeenIfNew(
            InboxSeenDeliveryEntity("machine-a", "evt:501", seenAtEpochMs = 5_000L),
        )
        inboxDao.pruneOldSeenDeliveries(olderThanMs = 3_000L)
        // Old entry was pruned so re-inserting succeeds; recent entry still deduplicates
        assertTrue(
            inboxDao.markDeliverySeenIfNew(
                InboxSeenDeliveryEntity("machine-a", "evt:500", seenAtEpochMs = 6_000L),
            ) > 0L,
        )
        assertEquals(
            -1L,
            inboxDao.markDeliverySeenIfNew(
                InboxSeenDeliveryEntity("machine-a", "evt:501", seenAtEpochMs = 6_000L),
            ),
        )
    }

    @Test
    fun deletingMachine_cascadesAllInboxTablesWithoutAffectingSiblingMachine() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-a", isPrimary = true))
        machineDao.upsert(sampleMachine(id = "machine-b", isPrimary = false))

        for (machineId in listOf("machine-a", "machine-b")) {
            inboxDao.upsertServer(InboxServerEntity(machineId = machineId, serverUrl = "https://$machineId.ts.net"))
            inboxDao.upsertItems(
                listOf(
                    InboxItemEntity(
                        machineId = machineId,
                        remoteId = 1L,
                        source = "cron",
                        title = "Cascade Item $machineId",
                        summary = "Cascade search target",
                        tsEpochSec = 100.0,
                    ),
                ),
            )
            inboxDao.upsertJobRule(
                InboxJobRuleEntity(
                    machineId = machineId,
                    profileName = "default",
                    jobId = "j1",
                    jobName = "Job One",
                ),
            )
            inboxDao.replaceSchedules(
                machineId,
                listOf(
                    InboxScheduleEntity(
                        machineId = machineId,
                        scheduleId = 1,
                        kind = InboxScheduleEntity.KIND_DIGEST,
                        label = "Daily",
                    ),
                ),
            )
            inboxDao.replaceNotificationEvents(
                machineId,
                listOf(
                    InboxNotificationEventEntity(
                        machineId = machineId,
                        eventId = 1L,
                        decision = InboxNotificationEventEntity.DECISION_PUSHED,
                        createdAtEpochSec = 100.0,
                    ),
                ),
            )
            inboxDao.enqueueMutation(
                InboxPendingMutationEntity(
                    machineId = machineId,
                    kind = InboxPendingMutationEntity.KIND_BULK_READ,
                    payloadJson = "{}",
                    createdAtEpochMs = 1_000L,
                ),
            )
            inboxDao.markDeliverySeenIfNew(
                InboxSeenDeliveryEntity(machineId = machineId, dedupKey = "evt:1", seenAtEpochMs = 1_000L),
            )
        }

        machineDao.deleteById("machine-a")

        // All inbox tables for machine-a must be completely wiped by ON DELETE CASCADE
        assertNull(inboxDao.getServer("machine-a"))
        assertNull(inboxDao.getItemByRemoteId("machine-a", 1L))
        assertTrue(inboxDao.searchItemsFts("machine-a", buildSafeFtsQuery("Cascade")).isEmpty())
        assertTrue(inboxDao.observeJobRules("machine-a").first().isEmpty())
        assertTrue(inboxDao.observeSchedules("machine-a").first().isEmpty())
        assertTrue(inboxDao.observeNotificationEvents("machine-a").first().isEmpty())
        assertTrue(inboxDao.getPendingMutations("machine-a").isEmpty())

        // Sibling machine-b rows must remain intact
        assertNotNull(inboxDao.getServer("machine-b"))
        assertNotNull(inboxDao.getItemByRemoteId("machine-b", 1L))
        assertEquals(1, inboxDao.searchItemsFts("machine-b", buildSafeFtsQuery("Cascade")).size)
        assertEquals(1, inboxDao.observeJobRules("machine-b").first().size)
        assertEquals(1, inboxDao.observeSchedules("machine-b").first().size)
        assertEquals(1, inboxDao.observeNotificationEvents("machine-b").first().size)
        assertEquals(1, inboxDao.getPendingMutations("machine-b").size)
        assertEquals(
            -1L,
            inboxDao.markDeliverySeenIfNew(
                InboxSeenDeliveryEntity("machine-b", "evt:1", seenAtEpochMs = 2_000L),
            ),
        )
    }

    @Test
    fun migration5To6_createsAllInboxTablesAndFtsTriggersPreservingV5Rows() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.newFolder("room-migration-v5-v6"), "hylo-v5-upgrade.db")
        val driver = HyloDatabase.defaultDriver()

        driver.open(dbFile.absolutePath).use { conn ->
            conn.execSQL("PRAGMA foreign_keys = ON")
            conn.execSQL(
                "CREATE TABLE IF NOT EXISTS `machines` (`machineId` TEXT NOT NULL, `displayName` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, `authKind` TEXT NOT NULL, `authProviderName` TEXT NOT NULL, `allowPrivateCleartext` INTEGER NOT NULL, `activeProfileName` TEXT NOT NULL, `isPrimary` INTEGER NOT NULL, `lastConnectedAtEpochMs` INTEGER, `createdAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`machineId`))",
            )
            conn.execSQL(
                "CREATE TABLE IF NOT EXISTS `agent_profiles` (`machineId` TEXT NOT NULL, `profileName` TEXT NOT NULL, `displayName` TEXT NOT NULL, `description` TEXT NOT NULL, `modelName` TEXT NOT NULL, `providerName` TEXT NOT NULL, `seedColorArgb` INTEGER NOT NULL, `shapeId` TEXT NOT NULL, `isActiveOnHost` INTEGER NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`machineId`, `profileName`), FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            conn.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_agent_profiles_machineId` ON `agent_profiles` (`machineId`)",
            )
            HyloDatabase.MIGRATION_1_2.migrate(conn)
            HyloDatabase.MIGRATION_2_3.migrate(conn)
            HyloDatabase.MIGRATION_3_4.migrate(conn)
            HyloDatabase.MIGRATION_4_5.migrate(conn)
            conn.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            conn.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '9c5042e7d7ce75ae081bfd745cd4aa29')",
            )
            conn.execSQL(
                "INSERT INTO `machines` VALUES ('machine-v5', 'Aurora V5', 'https://aurora.snakepit.us', 'NATIVE_PKCE', 'nous', 0, 'default', 1, 1797500000000, 1797100000000)",
            )
            conn.execSQL("PRAGMA user_version = 5")
        }

        val migratedDb = HyloDatabase.build(
            context = context,
            databaseName = dbFile.absolutePath,
            driver = driver,
        )
        try {
            val machine = migratedDb.machineDao().getMachineById("machine-v5")
            assertNotNull("v5 machine must survive 5 -> 6 migration", machine)

            val dao = migratedDb.hermesInboxDao()
            dao.upsertServer(
                InboxServerEntity(
                    machineId = "machine-v5",
                    serverUrl = "https://inbox.aurora.snakepit.us",
                    deviceId = "dev-v5",
                ),
            )
            dao.upsertItems(
                listOf(
                    InboxItemEntity(
                        machineId = "machine-v5",
                        remoteId = 77L,
                        source = "delivery",
                        lane = InboxItemEntity.LANE_DELIVERY,
                        category = "digest",
                        title = "Migrated Morning Briefing",
                        summary = "FTS4 trigger verification",
                        tsEpochSec = 1_798_000_000.0,
                    ),
                ),
            )

            assertEquals(
                listOf(77L),
                dao.searchItemsFts("machine-v5", buildSafeFtsQuery("trigger verification")).map { it.remoteId },
            )
            migratedDb.machineDao().deleteById("machine-v5")
            assertNull(dao.getServer("machine-v5"))
            assertNull(dao.getItemByRemoteId("machine-v5", 77L))
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun upsertItems_batches200ItemPageInSingleTransactionPreservesLocalIdAndRefreshesFts4() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val recording = AtomicBoolean(false)
        val recordedSql = CopyOnWriteArrayList<String>()
        val queryDb = Room.inMemoryDatabaseBuilder(context, HyloDatabase::class.java)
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
                    if (recording.get()) {
                        recordedSql.add(sqlQuery)
                    }
                },
                Executor { it.run() },
            )
            .allowMainThreadQueries()
            .build()

        try {
            val dao = queryDb.hermesInboxDao()
            queryDb.machineDao().upsert(sampleMachine(id = "machine-batch", isPrimary = true))

            // Seed 100 existing items (remoteId 1..100).
            val initialItems = (1L..100L).map { id ->
                InboxItemEntity(
                    machineId = "machine-batch",
                    remoteId = id,
                    source = "cron",
                    title = "LegacyTitleToken$id",
                    summary = "Old summary $id",
                    body = "Original body $id",
                    tsEpochSec = 100.0 + id,
                )
            }
            dao.upsertItems(initialItems)
            val originalLocalIds = dao.getItemsByRemoteIds("machine-batch", (1L..100L).toList())
                .associate { it.remoteId to it.localId }
            assertEquals(100, originalLocalIds.size)

            // Upsert a 200-item page: 100 updates (1..100) + 100 inserts (101..200).
            val mixedPage = (1L..200L).map { id ->
                InboxItemEntity(
                    machineId = "machine-batch",
                    remoteId = id,
                    source = "cron",
                    title = if (id <= 100L) "RefreshedTitleToken$id" else "InsertedTitleToken$id",
                    summary = "Page summary $id",
                    body = "Page body $id",
                    tsEpochSec = 500.0 + id,
                )
            }

            recordedSql.clear()
            recording.set(true)
            dao.upsertItems(mixedPage)
            recording.set(false)

            val localIdSelects = recordedSql.filter {
                it.trimStart().startsWith("SELECT", ignoreCase = true) &&
                    it.contains("FROM inbox_items", ignoreCase = true)
            }
            assertEquals("Expected exactly 1 chunked SELECT for existing localIds", 1, localIdSelects.size)
            assertTrue(
                "Expected IN clause batch lookup, got: ${localIdSelects.single()}",
                localIdSelects.single().contains("remoteId IN (", ignoreCase = true),
            )

            // Outer @Transaction + at most 1 batch @Update + 1 batch @Insert (plus Room invalidation tracker),
            // compared to 201 nested transactions in the previous per-item loop.
            val beginCount = recordedSql.count {
                it.trimStart().startsWith("BEGIN", ignoreCase = true)
            }
            assertTrue("Expected <= 4 BEGIN callbacks (1 outer + 1 batch UPDATE + 1 batch INSERT), got $beginCount", beginCount in 1..4)

            // Verify every updated item preserved its exact localId.
            val updatedItems = dao.getItemsByRemoteIds("machine-batch", (1L..100L).toList())
            assertEquals(100, updatedItems.size)
            for (item in updatedItems) {
                assertEquals(
                    "localId must stay stable for remoteId=${item.remoteId}",
                    originalLocalIds[item.remoteId],
                    item.localId,
                )
            }

            // Verify FTS4 index refreshed cleanly: old token gone, updated and inserted tokens searchable.
            assertTrue(dao.searchItemsFts("machine-batch", buildSafeFtsQuery("LegacyTitleToken42")).isEmpty())
            assertEquals(
                listOf(42L),
                dao.searchItemsFts("machine-batch", buildSafeFtsQuery("RefreshedTitleToken42")).map { it.remoteId },
            )
            assertEquals(
                listOf(155L),
                dao.searchItemsFts("machine-batch", buildSafeFtsQuery("InsertedTitleToken155")).map { it.remoteId },
            )
        } finally {
            queryDb.close()
        }
    }

    @Test
    fun getItemsByRemoteIds_andUpsertItems_chunkOver500AndHandleDuplicateRemoteIds() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-chunk", isPrimary = true))

        // Empty list short-circuit
        assertTrue(inboxDao.getItemsByRemoteIds("machine-chunk", emptyList()).isEmpty())
        inboxDao.upsertItems(emptyList())

        // >500 items (620 items) plus duplicate remoteId within the same batch (last-write-wins)
        val batchWithDupes = (1L..620L).map { id ->
            InboxItemEntity(
                machineId = "machine-chunk",
                remoteId = id,
                source = "cron",
                title = "Item $id",
                tsEpochSec = id.toDouble(),
            )
        } + InboxItemEntity(
            machineId = "machine-chunk",
            remoteId = 10L,
            source = "cron",
            title = "Item 10 Final",
            tsEpochSec = 999.0,
        )

        inboxDao.upsertItems(batchWithDupes)

        val fetched = inboxDao.getItemsByRemoteIds("machine-chunk", (1L..620L).toList())
        assertEquals(620, fetched.size)
        assertEquals("Item 10 Final", fetched.first { it.remoteId == 10L }.title)
    }

    @Test
    fun hasPendingMutationOfKind_filtersByMachineAndKind() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-a", isPrimary = true))
        machineDao.upsert(sampleMachine(id = "machine-b", isPrimary = false))

        assertFalse(inboxDao.hasPendingMutationOfKind("machine-a", InboxPendingMutationEntity.KIND_MUTE_ALL))
        assertFalse(inboxDao.hasPendingMutationOfKind("machine-a", InboxPendingMutationEntity.KIND_JOB_RULE))

        val id = inboxDao.enqueueMutation(
            InboxPendingMutationEntity(
                machineId = "machine-a",
                kind = InboxPendingMutationEntity.KIND_MUTE_ALL,
                payloadJson = """{"for_seconds":3600}""",
                createdAtEpochMs = 1_000L,
            ),
        )

        assertTrue(inboxDao.hasPendingMutationOfKind("machine-a", InboxPendingMutationEntity.KIND_MUTE_ALL))
        assertFalse(inboxDao.hasPendingMutationOfKind("machine-a", InboxPendingMutationEntity.KIND_JOB_RULE))
        assertFalse(inboxDao.hasPendingMutationOfKind("machine-b", InboxPendingMutationEntity.KIND_MUTE_ALL))

        inboxDao.deleteMutation(id)
        assertFalse(inboxDao.hasPendingMutationOfKind("machine-a", InboxPendingMutationEntity.KIND_MUTE_ALL))
    }

    @Test
    fun migration8To9_addsWokeReadExemptAndServerColumnsPreservingRowsAndFts4() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.newFolder("room-migration-v8-v9"), "hylo-v8-upgrade.db")
        val driver = HyloDatabase.defaultDriver()

        driver.open(dbFile.absolutePath).use { conn ->
            conn.execSQL("PRAGMA foreign_keys = ON")
            conn.execSQL(
                "CREATE TABLE IF NOT EXISTS `machines` (`machineId` TEXT NOT NULL, `displayName` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, `authKind` TEXT NOT NULL, `authProviderName` TEXT NOT NULL, `allowPrivateCleartext` INTEGER NOT NULL, `activeProfileName` TEXT NOT NULL, `isPrimary` INTEGER NOT NULL, `lastConnectedAtEpochMs` INTEGER, `createdAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`machineId`))",
            )
            conn.execSQL(
                "CREATE TABLE IF NOT EXISTS `agent_profiles` (`machineId` TEXT NOT NULL, `profileName` TEXT NOT NULL, `displayName` TEXT NOT NULL, `description` TEXT NOT NULL, `modelName` TEXT NOT NULL, `providerName` TEXT NOT NULL, `seedColorArgb` INTEGER NOT NULL, `shapeId` TEXT NOT NULL, `isActiveOnHost` INTEGER NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`machineId`, `profileName`), FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            conn.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_agent_profiles_machineId` ON `agent_profiles` (`machineId`)",
            )
            HyloDatabase.MIGRATION_1_2.migrate(conn)
            HyloDatabase.MIGRATION_2_3.migrate(conn)
            HyloDatabase.MIGRATION_3_4.migrate(conn)
            HyloDatabase.MIGRATION_4_5.migrate(conn)
            HyloDatabase.MIGRATION_5_6.migrate(conn)
            HyloDatabase.MIGRATION_6_7.migrate(conn)
            HyloDatabase.MIGRATION_7_8.migrate(conn)
            conn.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            conn.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'bde2ce9c8bd8339c6ccdbd77fd6a5b00')",
            )
            conn.execSQL(
                "INSERT INTO `machines` VALUES ('machine-v8', 'Aurora V8', 'https://aurora.snakepit.us', 'NATIVE_PKCE', 'nous', 0, 'default', 1, 1797500000000, 1797100000000)",
            )
            conn.execSQL(
                "INSERT INTO `inbox_servers` (`machineId`, `serverUrl`, `deviceId`, `deviceName`, `allowInsecureLanHttp`, `hasCfAccess`, `lastSyncRev`, `rulesVersion`, `lastSyncedAtEpochMs`, `lastSyncError`, `pushEnabled`, `pushCryptoMode`, `pushDistributor`, `muteAllUntilEpochSec`, `dndHard`, `quietBreakthrough`, `heldQuietCount`, `heldDigestCount`, `nextDigestAtEpochSec`) " +
                    "VALUES ('machine-v8', 'https://inbox.aurora.snakepit.us', 'dev-v8', 'S26', 0, 0, 9, 1, 1798000000000, NULL, 0, 'aes128gcm', NULL, NULL, 0, 'critical', 0, 0, NULL)",
            )
            conn.execSQL(
                "INSERT INTO `inbox_items` (`machineId`, `remoteId`, `source`, `sourceRef`, `lane`, `category`, `title`, `summary`, `body`, `bodyContentType`, `status`, `attention`, `noise`, `groupKey`, `groupLabel`, `profileName`, `tsEpochSec`, `read`, `starred`, `archived`, `snoozedUntilEpochSec`, `model`, `costUsd`, `tokensIn`, `tokensOut`, `diffJson`, `extraJson`, `rev`, `touchAtEpochSec`, `hasFullBody`) " +
                    "VALUES ('machine-v8', 88, 'cron', 'job-88', 'results', 'routine', 'Preserved V8 Item', 'UniqueMigrationToken89', 'Body text', 'markdown', 'info', 0, 0, 'job-88', 'Morning Run', 'ops', 1798000000.0, 0, 0, 0, NULL, NULL, NULL, NULL, NULL, NULL, '{}', 9, 1798000000.0, 1)",
            )
            conn.execSQL("PRAGMA user_version = 8")
        }

        val migratedDb = HyloDatabase.build(
            context = context,
            databaseName = dbFile.absolutePath,
            driver = driver,
        )
        try {
            val server = migratedDb.hermesInboxDao().getServer("machine-v8")
            assertNotNull(server)
            assertNull(server?.autoArchiveDays)
            assertNull(server?.supportsBulkSnooze)

            val item = migratedDb.hermesInboxDao().getItemByRemoteId("machine-v8", 88L)
            assertNotNull(item)
            assertEquals("Preserved V8 Item", item?.title)
            assertNull(item?.wokeAtEpochSec)
            assertNull(item?.readAtEpochSec)
            assertFalse(item?.autoArchiveExempt ?: true)

            assertEquals(
                listOf(88L),
                migratedDb.hermesInboxDao().searchItems("machine-v8", "UniqueMigrationToken89").map { it.remoteId },
            )
        } finally {
            migratedDb.close()
        }

        // Also exercise the SupportSQLiteDatabase overload directly via public SupportSQLiteOpenHelper API.
        val supportFile = File(tempFolder.newFolder("room-migration-v8-v9-support"), "hylo-v8-support.db")
        val openHelper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(supportFile.absolutePath)
                .callback(
                    object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(9) {
                        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(
                            db: androidx.sqlite.db.SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    },
                )
                .build(),
        )
        try {
            val supportDb = openHelper.writableDatabase
            supportDb.execSQL(
                "CREATE TABLE IF NOT EXISTS `machines` (`machineId` TEXT NOT NULL, `displayName` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, `authKind` TEXT NOT NULL, `authProviderName` TEXT NOT NULL, `allowPrivateCleartext` INTEGER NOT NULL, `activeProfileName` TEXT NOT NULL, `isPrimary` INTEGER NOT NULL, `lastConnectedAtEpochMs` INTEGER, `createdAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`machineId`))",
            )
            supportDb.execSQL(
                "CREATE TABLE IF NOT EXISTS `agent_profiles` (`machineId` TEXT NOT NULL, `profileName` TEXT NOT NULL, `displayName` TEXT NOT NULL, `description` TEXT NOT NULL, `modelName` TEXT NOT NULL, `providerName` TEXT NOT NULL, `seedColorArgb` INTEGER NOT NULL, `shapeId` TEXT NOT NULL, `isActiveOnHost` INTEGER NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`machineId`, `profileName`), FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            HyloDatabase.MIGRATION_1_2.migrate(supportDb)
            HyloDatabase.MIGRATION_2_3.migrate(supportDb)
            HyloDatabase.MIGRATION_3_4.migrate(supportDb)
            HyloDatabase.MIGRATION_4_5.migrate(supportDb)
            HyloDatabase.MIGRATION_5_6.migrate(supportDb)
            HyloDatabase.MIGRATION_6_7.migrate(supportDb)
            HyloDatabase.MIGRATION_7_8.migrate(supportDb)
            HyloDatabase.MIGRATION_8_9.migrate(supportDb)

            val itemColumns = mutableSetOf<String>()
            supportDb.query("PRAGMA table_info(`inbox_items`)").use { c ->
                while (c.moveToNext()) itemColumns.add(c.getString(1))
            }
            assertTrue(itemColumns.containsAll(listOf("wokeAtEpochSec", "readAtEpochSec", "autoArchiveExempt")))

            val serverColumns = mutableSetOf<String>()
            supportDb.query("PRAGMA table_info(`inbox_servers`)").use { c ->
                while (c.moveToNext()) serverColumns.add(c.getString(1))
            }
            assertTrue(serverColumns.containsAll(listOf("autoArchiveDays", "supportsBulkSnooze")))
            assertFalse(serverColumns.contains("supportsWokeAt"))
        } finally {
            openHelper.close()
        }
    }

    @Test
    fun observeUnifiedInboxItems_ordersByMaxTsAndWokeAtEpochSec() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-rank", isPrimary = true))
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = "machine-rank",
                    remoteId = 1L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    title = "Old woken item",
                    tsEpochSec = 100.0,
                    wokeAtEpochSec = 500.0,
                ),
                InboxItemEntity(
                    machineId = "machine-rank",
                    remoteId = 2L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    title = "Newer unwoken item",
                    tsEpochSec = 300.0,
                ),
                InboxItemEntity(
                    machineId = "machine-rank",
                    remoteId = 3L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    title = "Oldest unwoken item",
                    tsEpochSec = 200.0,
                ),
            ),
        )

        val ordered = inboxDao.observeUnifiedInboxItems("machine-rank", nowSec = 1_000.0).first()
        assertEquals(listOf(1L, 2L, 3L), ordered.map { it.remoteId })
    }

    @Test
    fun observeUnreadCountsByProfile_groupsCaseInsensitivelyAndExcludesSnoozedAndArchived() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-prof", isPrimary = true))
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(machineId = "machine-prof", remoteId = 1L, source = "cron", lane = InboxItemEntity.LANE_RESULTS, title = "A", profileName = "ops", read = false),
                InboxItemEntity(machineId = "machine-prof", remoteId = 2L, source = "delivery", lane = InboxItemEntity.LANE_DELIVERY, title = "B", profileName = " OPS ", read = false),
                InboxItemEntity(machineId = "machine-prof", remoteId = 3L, source = "cron", lane = InboxItemEntity.LANE_RESULTS, title = "C", profileName = "ops", read = true),
                InboxItemEntity(machineId = "machine-prof", remoteId = 4L, source = "cron", lane = InboxItemEntity.LANE_RESULTS, title = "D", profileName = "ops", read = false, snoozedUntilEpochSec = 2_000.0),
                InboxItemEntity(machineId = "machine-prof", remoteId = 5L, source = "cron", lane = InboxItemEntity.LANE_RESULTS, title = "E", profileName = "ops", read = false, archived = true),
                InboxItemEntity(machineId = "machine-prof", remoteId = 6L, source = "cron", lane = InboxItemEntity.LANE_ACTIVITY, title = "F", profileName = "research", read = false),
                InboxItemEntity(machineId = "machine-prof", remoteId = 7L, source = "cron", lane = InboxItemEntity.LANE_RESULTS, title = "G", profileName = "design", read = false),
            ),
        )

        val counts = inboxDao.observeUnreadCountsByProfile("machine-prof", nowSec = 1_000.0).first()
        assertEquals(
            mapOf("design" to 1, "ops" to 2),
            counts.associate { it.profileName.lowercase() to it.unreadCount },
        )
    }

    @Test
    fun collectAllPendingItemIds_includesBulkReadAndBulkActionPayloads() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-pending", isPrimary = true))
        inboxDao.enqueueMutation(
            InboxPendingMutationEntity(
                machineId = "machine-pending",
                remoteItemId = 10L,
                kind = InboxPendingMutationEntity.KIND_ITEM_STATE,
                payloadJson = """{"read":true}""",
                createdAtEpochMs = 1_000L,
            ),
        )
        inboxDao.enqueueMutation(
            InboxPendingMutationEntity(
                machineId = "machine-pending",
                remoteItemId = null,
                kind = InboxPendingMutationEntity.KIND_BULK_READ,
                payloadJson = """{"action":"read","ids":[20,21]}""",
                createdAtEpochMs = 1_001L,
            ),
        )
        inboxDao.enqueueMutation(
            InboxPendingMutationEntity(
                machineId = "machine-pending",
                remoteItemId = null,
                kind = InboxPendingMutationEntity.KIND_BULK_ACTION,
                payloadJson = """{"action":"snooze","ids":[30,31],"snoozed_until":9999.0}""",
                createdAtEpochMs = 1_002L,
            ),
        )

        assertEquals(setOf(10L, 20L, 21L, 30L, 31L), inboxDao.collectAllPendingItemIds("machine-pending"))
    }

    @Test
    fun migration9To10_backfillsEffectiveSortSecDiffCountsAddsIndicesAndPreservesRowsAndFts4() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.newFolder("room-migration-v9-v10"), "hylo-v9.db")
        val driver = HyloDatabase.defaultDriver()

        driver.open(dbFile.absolutePath).use { conn ->
            conn.execSQL("PRAGMA foreign_keys = ON")
            conn.execSQL(
                "CREATE TABLE IF NOT EXISTS `machines` (`machineId` TEXT NOT NULL, `displayName` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, `authKind` TEXT NOT NULL, `authProviderName` TEXT NOT NULL, `allowPrivateCleartext` INTEGER NOT NULL, `activeProfileName` TEXT NOT NULL, `isPrimary` INTEGER NOT NULL, `lastConnectedAtEpochMs` INTEGER, `createdAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`machineId`))",
            )
            conn.execSQL(
                "CREATE TABLE IF NOT EXISTS `agent_profiles` (`machineId` TEXT NOT NULL, `profileName` TEXT NOT NULL, `displayName` TEXT NOT NULL, `description` TEXT NOT NULL, `modelName` TEXT NOT NULL, `providerName` TEXT NOT NULL, `seedColorArgb` INTEGER NOT NULL, `shapeId` TEXT NOT NULL, `isActiveOnHost` INTEGER NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`machineId`, `profileName`), FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            conn.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_agent_profiles_machineId` ON `agent_profiles` (`machineId`)",
            )
            HyloDatabase.MIGRATION_1_2.migrate(conn)
            HyloDatabase.MIGRATION_2_3.migrate(conn)
            HyloDatabase.MIGRATION_3_4.migrate(conn)
            HyloDatabase.MIGRATION_4_5.migrate(conn)
            HyloDatabase.MIGRATION_5_6.migrate(conn)
            HyloDatabase.MIGRATION_6_7.migrate(conn)
            HyloDatabase.MIGRATION_7_8.migrate(conn)
            HyloDatabase.MIGRATION_8_9.migrate(conn)
            conn.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            conn.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'b3954c1eb9d07d016098662a215e353c')",
            )
            conn.execSQL(
                "INSERT INTO `machines` VALUES ('machine-v9', 'Aurora V9', 'https://aurora.snakepit.us', 'NATIVE_PKCE', 'nous', 0, 'default', 1, 1797500000000, 1797100000000)",
            )
            conn.execSQL(
                "INSERT INTO `inbox_items` (`machineId`, `remoteId`, `source`, `sourceRef`, `lane`, `category`, `title`, `summary`, `body`, `bodyContentType`, `status`, `attention`, `noise`, `groupKey`, `groupLabel`, `profileName`, `tsEpochSec`, `read`, `starred`, `archived`, `snoozedUntilEpochSec`, `model`, `costUsd`, `tokensIn`, `tokensOut`, `diffJson`, `extraJson`, `rev`, `touchAtEpochSec`, `hasFullBody`, `wokeAtEpochSec`, `readAtEpochSec`, `autoArchiveExempt`) " +
                    "VALUES ('machine-v9', 91, 'cron', 'job-91', 'results', 'routine', 'Woken V9 Item', 'UniqueMigrationToken910', 'Preserved body payload', 'markdown', 'info', 0, 0, 'job-91', 'Nightly', 'ops', 100.0, 0, 0, 0, NULL, NULL, NULL, NULL, NULL, '{\"added_n\":14,\"removed_n\":3,\"hunks\":[]}', '{}', 10, 100.0, 1, 500.0, NULL, 0)",
            )
            conn.execSQL(
                "INSERT INTO `inbox_items` (`machineId`, `remoteId`, `source`, `sourceRef`, `lane`, `category`, `title`, `summary`, `body`, `bodyContentType`, `status`, `attention`, `noise`, `groupKey`, `groupLabel`, `profileName`, `tsEpochSec`, `read`, `starred`, `archived`, `snoozedUntilEpochSec`, `model`, `costUsd`, `tokensIn`, `tokensOut`, `diffJson`, `extraJson`, `rev`, `touchAtEpochSec`, `hasFullBody`, `wokeAtEpochSec`, `readAtEpochSec`, `autoArchiveExempt`) " +
                    "VALUES ('machine-v9', 92, 'delivery', 'job-92', 'delivery', 'digest', 'Unwoken V9 Digest', 'Digest summary', 'Digest body', 'markdown', 'info', 0, 0, 'job-92', 'Digest', 'default', 300.0, 0, 0, 0, NULL, NULL, NULL, NULL, NULL, NULL, '{}', 11, 300.0, 1, NULL, NULL, 0)",
            )
            conn.execSQL("PRAGMA user_version = 9")
        }

        val migratedDb = HyloDatabase.build(
            context = context,
            databaseName = dbFile.absolutePath,
            driver = driver,
        )
        try {
            val item91 = migratedDb.hermesInboxDao().getItemByRemoteId("machine-v9", 91L)
            val item92 = migratedDb.hermesInboxDao().getItemByRemoteId("machine-v9", 92L)
            assertNotNull(item91)
            assertNotNull(item92)
            assertEquals(500.0, item91!!.effectiveSortSec, 0.001)
            assertEquals(14, item91.diffAddedN)
            assertEquals(3, item91.diffRemovedN)
            assertEquals("Preserved body payload", item91.body)
            assertEquals(300.0, item92!!.effectiveSortSec, 0.001)
            assertNull(item92.diffAddedN)
            assertNull(item92.diffRemovedN)

            // List projection returns woken item first and carries diffAddedN/diffRemovedN.
            val listRows = migratedDb.hermesInboxDao().observeUnifiedInboxItems("machine-v9", nowSec = 1_000.0).first()
            assertEquals(listOf(91L, 92L), listRows.map { it.remoteId })
            assertEquals(14, listRows.first().diffAddedN)
            assertEquals(3, listRows.first().diffRemovedN)

            // FTS4 external-content rows remain intact after migration.
            assertEquals(
                listOf(91L),
                migratedDb.hermesInboxDao().searchItems("machine-v9", "UniqueMigrationToken910").map { it.remoteId },
            )
        } finally {
            migratedDb.close()
        }

        // Also exercise the SupportSQLiteDatabase overload directly.
        val supportFile = File(tempFolder.newFolder("room-migration-v9-v10-support"), "hylo-v9-support.db")
        val openHelper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(supportFile.absolutePath)
                .callback(
                    object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(10) {
                        override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) = Unit
                        override fun onUpgrade(
                            db: androidx.sqlite.db.SupportSQLiteDatabase,
                            oldVersion: Int,
                            newVersion: Int,
                        ) = Unit
                    },
                )
                .build(),
        )
        try {
            val supportDb = openHelper.writableDatabase
            supportDb.execSQL(
                "CREATE TABLE IF NOT EXISTS `machines` (`machineId` TEXT NOT NULL, `displayName` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, `authKind` TEXT NOT NULL, `authProviderName` TEXT NOT NULL, `allowPrivateCleartext` INTEGER NOT NULL, `activeProfileName` TEXT NOT NULL, `isPrimary` INTEGER NOT NULL, `lastConnectedAtEpochMs` INTEGER, `createdAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`machineId`))",
            )
            supportDb.execSQL(
                "CREATE TABLE IF NOT EXISTS `agent_profiles` (`machineId` TEXT NOT NULL, `profileName` TEXT NOT NULL, `displayName` TEXT NOT NULL, `description` TEXT NOT NULL, `modelName` TEXT NOT NULL, `providerName` TEXT NOT NULL, `seedColorArgb` INTEGER NOT NULL, `shapeId` TEXT NOT NULL, `isActiveOnHost` INTEGER NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`machineId`, `profileName`), FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            HyloDatabase.MIGRATION_1_2.migrate(supportDb)
            HyloDatabase.MIGRATION_2_3.migrate(supportDb)
            HyloDatabase.MIGRATION_3_4.migrate(supportDb)
            HyloDatabase.MIGRATION_4_5.migrate(supportDb)
            HyloDatabase.MIGRATION_5_6.migrate(supportDb)
            HyloDatabase.MIGRATION_6_7.migrate(supportDb)
            HyloDatabase.MIGRATION_7_8.migrate(supportDb)
            HyloDatabase.MIGRATION_8_9.migrate(supportDb)
            supportDb.execSQL(
                "INSERT INTO `machines` VALUES ('m-s', 'S', 'https://s', 'NATIVE_PKCE', 'nous', 0, 'default', 1, 1, 1)",
            )
            supportDb.execSQL(
                "INSERT INTO `inbox_items` (`machineId`, `remoteId`, `source`, `sourceRef`, `lane`, `category`, `title`, `summary`, `body`, `bodyContentType`, `status`, `attention`, `noise`, `groupKey`, `groupLabel`, `profileName`, `tsEpochSec`, `read`, `starred`, `archived`, `snoozedUntilEpochSec`, `model`, `costUsd`, `tokensIn`, `tokensOut`, `diffJson`, `extraJson`, `rev`, `touchAtEpochSec`, `hasFullBody`, `wokeAtEpochSec`, `readAtEpochSec`, `autoArchiveExempt`) " +
                    "VALUES ('m-s', 1, 'cron', '', 'results', 'cron', 'T', 'S', 'B', 'markdown', 'info', 0, 0, '', '', 'default', 250.0, 0, 0, 0, NULL, NULL, NULL, NULL, NULL, '{\"added_n\":7,\"removed_n\":2}', '{}', 1, 250.0, 1, 600.0, NULL, 0)",
            )
            HyloDatabase.MIGRATION_9_10.migrate(supportDb)

            supportDb.query("SELECT effectiveSortSec, diffAddedN, diffRemovedN FROM inbox_items WHERE remoteId = 1").use { c ->
                assertTrue(c.moveToNext())
                assertEquals(600.0, c.getDouble(0), 0.001)
                assertEquals(7, c.getInt(1))
                assertEquals(2, c.getInt(2))
            }

            val indexNames = mutableSetOf<String>()
            supportDb.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'inbox_items'").use { c ->
                while (c.moveToNext()) indexNames.add(c.getString(0))
            }
            assertTrue(indexNames.contains("index_inbox_items_machineId_archived_lane_effectiveSortSec_remoteId"))
            assertTrue(indexNames.contains("index_inbox_items_machineId_archived_effectiveSortSec_remoteId"))
            assertTrue(indexNames.contains("index_inbox_items_machineId_archived_snoozedUntilEpochSec_remoteId"))
        } finally {
            openHelper.close()
        }
    }

    @Test
    fun explainQueryPlan_primaryListQueriesUseEffectiveSortIndexWithoutTempBTree() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.newFolder("room-eqp"), "eqp.db")
        val diskDb = HyloDatabase.build(context = context, databaseName = dbFile.absolutePath)
        try {
            diskDb.machineDao().upsert(sampleMachine(id = "m-eqp", isPrimary = true))
            diskDb.hermesInboxDao().upsertItems(
                (1L..25L).map { id ->
                    InboxItemEntity(
                        machineId = "m-eqp",
                        remoteId = id,
                        source = if (id % 3L == 0L) "delivery" else "cron",
                        lane = if (id % 3L == 0L) InboxItemEntity.LANE_DELIVERY else InboxItemEntity.LANE_RESULTS,
                        category = if (id % 3L == 0L) "digest" else "cron",
                        title = "Item $id",
                        tsEpochSec = 1_000.0 + id,
                        snoozedUntilEpochSec = if (id == 25L) 9_999.0 else null,
                    )
                },
            )
        } finally {
            diskDb.close()
        }

        val queries = mapOf(
            "unified_inbox" to "SELECT localId FROM inbox_items WHERE machineId = 'm-eqp' AND archived = 0 AND lane IN ('results', 'delivery') AND (snoozedUntilEpochSec IS NULL OR snoozedUntilEpochSec <= 2000.0) ORDER BY effectiveSortSec DESC, remoteId DESC LIMIT 200",
            "single_lane_results" to "SELECT localId FROM inbox_items WHERE machineId = 'm-eqp' AND archived = 0 AND lane = 'results' AND (snoozedUntilEpochSec IS NULL OR snoozedUntilEpochSec <= 2000.0) ORDER BY effectiveSortSec DESC, remoteId DESC LIMIT 200",
            "digests_lane" to "SELECT localId FROM inbox_items WHERE machineId = 'm-eqp' AND archived = 0 AND lane = 'delivery' AND (snoozedUntilEpochSec IS NULL OR snoozedUntilEpochSec <= 2000.0) ORDER BY effectiveSortSec DESC, remoteId DESC LIMIT 200",
            "snoozed_items" to "SELECT localId FROM inbox_items WHERE machineId = 'm-eqp' AND archived = 0 AND snoozedUntilEpochSec IS NOT NULL AND snoozedUntilEpochSec > 2000.0 ORDER BY snoozedUntilEpochSec ASC, remoteId DESC LIMIT 200",
        )

        val sqliteDb = android.database.sqlite.SQLiteDatabase.openDatabase(
            dbFile.absolutePath,
            null,
            android.database.sqlite.SQLiteDatabase.OPEN_READONLY,
        )
        try {
            for ((name, sql) in queries) {
                val planLines = mutableListOf<String>()
                sqliteDb.rawQuery("EXPLAIN QUERY PLAN $sql", null).use { cursor ->
                    while (cursor.moveToNext()) {
                        planLines.add(cursor.getString(3))
                    }
                }
                val combinedPlan = planLines.joinToString(" | ")
                assertFalse(
                    "Query '$name' must not use TEMP B-TREE FOR ORDER BY, plan=$combinedPlan",
                    combinedPlan.contains("USE TEMP B-TREE FOR ORDER BY", ignoreCase = true),
                )
                assertTrue(
                    "Query '$name' must use an effectiveSortSec or snoozedUntilEpochSec index, plan=$combinedPlan",
                    combinedPlan.contains("effectiveSortSec", ignoreCase = true) ||
                        combinedPlan.contains("snoozedUntilEpochSec", ignoreCase = true),
                )
            }
        } finally {
            sqliteDb.close()
        }
    }

    @Test
    fun effectiveSortSec_staysSynchronizedAcrossUpsertReadArchiveAndSnooze() = runTest {
        machineDao.upsert(sampleMachine(id = "m-sync-sort", isPrimary = true))
        inboxDao.upsertItems(
            listOf(
                InboxItemEntity(
                    machineId = "m-sync-sort",
                    remoteId = 1L,
                    source = "cron",
                    lane = InboxItemEntity.LANE_RESULTS,
                    title = "Sort item",
                    tsEpochSec = 100.0,
                    wokeAtEpochSec = 400.0,
                    // Intentionally pass stale effectiveSortSec to confirm DAO normalizes it on upsert.
                    effectiveSortSec = 0.0,
                ),
            ),
        )
        assertEquals(400.0, inboxDao.getItemByRemoteId("m-sync-sort", 1L)!!.effectiveSortSec, 0.001)

        // Marking read clears wokeAtEpochSec and resets effectiveSortSec back to tsEpochSec.
        inboxDao.markItemsReadByRemoteIds("m-sync-sort", listOf(1L))
        assertEquals(100.0, inboxDao.getItemByRemoteId("m-sync-sort", 1L)!!.effectiveSortSec, 0.001)

        // Full local state update with new wokeAtEpochSec updates effectiveSortSec.
        inboxDao.updateItemLocalStateFull(
            machineId = "m-sync-sort",
            remoteId = 1L,
            read = false,
            starred = false,
            archived = false,
            snoozedUntilEpochSec = null,
            wokeAtEpochSec = 700.0,
            autoArchiveExempt = false,
        )
        assertEquals(700.0, inboxDao.getItemByRemoteId("m-sync-sort", 1L)!!.effectiveSortSec, 0.001)

        // Snoozing clears wokeAtEpochSec and resets effectiveSortSec to tsEpochSec.
        inboxDao.markItemsSnoozedByRemoteIds("m-sync-sort", listOf(1L), snoozedUntilEpochSec = 9_000.0)
        assertEquals(100.0, inboxDao.getItemByRemoteId("m-sync-sort", 1L)!!.effectiveSortSec, 0.001)

        // Archiving clears wokeAtEpochSec and keeps effectiveSortSec at tsEpochSec.
        inboxDao.updateItemLocalStateFull("m-sync-sort", 1L, false, false, false, null, 800.0, false)
        assertEquals(800.0, inboxDao.getItemByRemoteId("m-sync-sort", 1L)!!.effectiveSortSec, 0.001)
        inboxDao.markItemsArchivedByRemoteIds("m-sync-sort", listOf(1L))
        assertEquals(100.0, inboxDao.getItemByRemoteId("m-sync-sort", 1L)!!.effectiveSortSec, 0.001)
    }

    @Test
    fun listProjection_extractsDiffCountsOmitsBodyAndExtraJsonAndEnforcesLimit() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val recording = AtomicBoolean(false)
        val recordedSql = CopyOnWriteArrayList<String>()
        val inspectedDb = Room.inMemoryDatabaseBuilder(context, HyloDatabase::class.java)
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
            inspectedDb.machineDao().upsert(sampleMachine(id = "m-proj", isPrimary = true))
            val dao = inspectedDb.hermesInboxDao()
            dao.upsertItems(
                listOf(
                    InboxItemEntity(
                        machineId = "m-proj",
                        remoteId = 1L,
                        source = "cron",
                        lane = InboxItemEntity.LANE_RESULTS,
                        category = "cron",
                        title = "Projected Card",
                        summary = "Card summary",
                        body = "HUGE_BODY_PAYLOAD_SHOULD_NOT_BE_PROJECTED",
                        diffJson = """{"added_n":21,"removed_n":5,"hunks":["..."]}""",
                        extraJson = """{"secret_blob":"SHOULD_NOT_BE_PROJECTED"}""",
                        tsEpochSec = 500.0,
                        hasFullBody = true,
                    ),
                ),
            )

            recordedSql.clear()
            recording.set(true)
            val rows = dao.observeUnifiedInboxItems("m-proj", nowSec = 1_000.0, limit = 50).first()
            val filtered = dao.observeFilteredItems(
                machineId = "m-proj",
                lane = "inbox",
                filter = "all",
                profile = "default",
                searchQuery = "Projected",
                nowSec = 1_000.0,
                limit = 50,
            ).first()
            recording.set(false)

            assertEquals(1, rows.size)
            assertEquals(21, rows.first().diffAddedN)
            assertEquals(5, rows.first().diffRemovedN)
            assertEquals(listOf(1L), filtered.map { it.remoteId })

            val listSelects = recordedSql.filter {
                it.trimStart().startsWith("SELECT", ignoreCase = true) &&
                    it.contains("FROM inbox_items", ignoreCase = true)
            }
            assertTrue("Expected list SELECT statements to be recorded", listSelects.size >= 2)
            for (sql in listSelects) {
                val selectClause = sql.substringBefore("FROM inbox_items")
                assertFalse("List query must not select body: $sql", selectClause.contains("body", ignoreCase = true) && !selectClause.contains("hasFullBody", ignoreCase = true))
                assertFalse("List query must not select diffJson: $sql", selectClause.contains("diffJson", ignoreCase = true))
                assertFalse("List query must not select extraJson: $sql", selectClause.contains("extraJson", ignoreCase = true))
                assertFalse("List query must not use SELECT *: $sql", selectClause.contains("*"))
                assertTrue("List query must include LIMIT: $sql", sql.contains("LIMIT", ignoreCase = true))
            }
        } finally {
            inspectedDb.close()
        }
    }

    private fun sampleMachine(
        id: String,
        isPrimary: Boolean,
        createdAt: Long = 1_000L,
    ): MachineEntity = MachineEntity(
        machineId = id,
        displayName = "Host $id",
        baseUrl = "https://$id.snakepit.us",
        authKind = AuthKind.NATIVE_PKCE,
        authProviderName = "nous",
        allowPrivateCleartext = false,
        activeProfileName = "default",
        isPrimary = isPrimary,
        lastConnectedAtEpochMs = null,
        createdAtEpochMs = createdAt,
    )
}
