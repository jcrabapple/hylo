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
