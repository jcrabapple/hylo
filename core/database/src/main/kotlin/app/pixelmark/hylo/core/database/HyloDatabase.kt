package app.pixelmark.hylo.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.Dispatchers
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.ChatOrganizationDao
import app.pixelmark.hylo.core.database.dao.HermesInboxDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.PendingSubmissionDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.dao.SessionTranscriptCacheDao
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.ChatFolderEntity
import app.pixelmark.hylo.core.database.entity.ChatTagEntity
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxItemFtsEntity
import app.pixelmark.hylo.core.database.entity.InboxJobRuleEntity
import app.pixelmark.hylo.core.database.entity.InboxNotificationEventEntity
import app.pixelmark.hylo.core.database.entity.InboxPendingMutationEntity
import app.pixelmark.hylo.core.database.entity.InboxScheduleEntity
import app.pixelmark.hylo.core.database.entity.InboxSeenDeliveryEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.entity.SessionTagCrossRefEntity
import app.pixelmark.hylo.core.database.entity.SessionTranscriptCacheEntity
import kotlin.coroutines.CoroutineContext

@Database(
    entities = [
        MachineEntity::class,
        AgentProfileEntity::class,
        SessionSummaryEntity::class,
        PendingSubmissionEntity::class,
        InboxServerEntity::class,
        InboxItemEntity::class,
        InboxItemFtsEntity::class,
        InboxJobRuleEntity::class,
        InboxScheduleEntity::class,
        InboxNotificationEventEntity::class,
        InboxPendingMutationEntity::class,
        InboxSeenDeliveryEntity::class,
        SessionTranscriptCacheEntity::class,
        ChatFolderEntity::class,
        ChatTagEntity::class,
        SessionTagCrossRefEntity::class,
    ],
    version = 11,
    exportSchema = true,
)
abstract class HyloDatabase : RoomDatabase() {

    abstract fun machineDao(): MachineDao

    abstract fun agentProfileDao(): AgentProfileDao

    abstract fun sessionSummaryDao(): SessionSummaryDao

    abstract fun pendingSubmissionDao(): PendingSubmissionDao

    abstract fun hermesInboxDao(): HermesInboxDao

    abstract fun sessionTranscriptCacheDao(): SessionTranscriptCacheDao

    abstract fun chatOrganizationDao(): ChatOrganizationDao

    companion object {
        const val DATABASE_NAME: String = "hylo.db"

        private val MIGRATION_1_2_STATEMENTS: List<String> = listOf(
            "CREATE TABLE IF NOT EXISTS `session_summaries` (" +
                "`machineId` TEXT NOT NULL, " +
                "`profileName` TEXT NOT NULL, " +
                "`sessionId` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, " +
                "`preview` TEXT NOT NULL, " +
                "`lastReply` TEXT NOT NULL, " +
                "`model` TEXT NOT NULL, " +
                "`gitBranch` TEXT, " +
                "`cwd` TEXT, " +
                "`messageCount` INTEGER NOT NULL, " +
                "`isRunning` INTEGER NOT NULL, " +
                "`isPinned` INTEGER NOT NULL, " +
                "`isArchived` INTEGER NOT NULL, " +
                "`lastActiveAtEpochMs` INTEGER NOT NULL, " +
                "`updatedAtEpochMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`machineId`, `profileName`, `sessionId`), " +
                "FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE " +
                ")",
            "CREATE INDEX IF NOT EXISTS `index_session_summaries_machineId` " +
                "ON `session_summaries` (`machineId`)",
            "CREATE INDEX IF NOT EXISTS `index_session_summaries_machineId_profileName_isArchived` " +
                "ON `session_summaries` (`machineId`, `profileName`, `isArchived`)",
            "CREATE TABLE IF NOT EXISTS `pending_submissions` (" +
                "`submissionId` TEXT NOT NULL, " +
                "`machineId` TEXT NOT NULL, " +
                "`profileName` TEXT NOT NULL, " +
                "`sessionId` TEXT NOT NULL, " +
                "`text` TEXT NOT NULL, " +
                "`attachmentPathsJson` TEXT NOT NULL, " +
                "`queued` INTEGER NOT NULL, " +
                "`status` TEXT NOT NULL, " +
                "`admissionId` TEXT, " +
                "`createdAtEpochMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`submissionId`), " +
                "FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE " +
                ")",
            "CREATE INDEX IF NOT EXISTS `index_pending_submissions_machineId` " +
                "ON `pending_submissions` (`machineId`)",
            "CREATE INDEX IF NOT EXISTS `index_pending_submissions_machineId_profileName_sessionId` " +
                "ON `pending_submissions` (`machineId`, `profileName`, `sessionId`)",
        )

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                for (sql in MIGRATION_1_2_STATEMENTS) {
                    connection.execSQL(sql)
                }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                for (sql in MIGRATION_1_2_STATEMENTS) {
                    db.execSQL(sql)
                }
            }
        }

        private val MIGRATION_2_3_STATEMENTS: List<String> = listOf(
            "ALTER TABLE `session_summaries` ADD COLUMN `source` TEXT",
        )

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(connection: SQLiteConnection) {
                for (sql in MIGRATION_2_3_STATEMENTS) {
                    connection.execSQL(sql)
                }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                for (sql in MIGRATION_2_3_STATEMENTS) {
                    db.execSQL(sql)
                }
            }
        }

        private val MIGRATION_3_4_STATEMENTS: List<String> = listOf(
            "ALTER TABLE `agent_profiles` ADD COLUMN `canonicalSessionId` TEXT",
            "ALTER TABLE `agent_profiles` ADD COLUMN `canonicalSessionTitle` TEXT",
            "ALTER TABLE `agent_profiles` ADD COLUMN `canonicalSessionLastActiveMs` INTEGER",
            "ALTER TABLE `agent_profiles` ADD COLUMN `botTitle` TEXT",
            "ALTER TABLE `agent_profiles` ADD COLUMN `pinnedBoardId` TEXT",
        )

        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(connection: SQLiteConnection) {
                for (sql in MIGRATION_3_4_STATEMENTS) {
                    connection.execSQL(sql)
                }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                for (sql in MIGRATION_3_4_STATEMENTS) {
                    db.execSQL(sql)
                }
            }
        }

        private val MIGRATION_4_5_STATEMENTS: List<String> = listOf(
            "ALTER TABLE `agent_profiles` ADD COLUMN `isPinned` INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE `agent_profiles` ADD COLUMN `isHidden` INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE `session_summaries` ADD COLUMN `workspace` TEXT",
            "ALTER TABLE `session_summaries` ADD COLUMN `lastReadAtEpochMs` INTEGER NOT NULL DEFAULT 0",
            "UPDATE `session_summaries` SET `lastReadAtEpochMs` = `lastActiveAtEpochMs`",
        )

        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(connection: SQLiteConnection) {
                for (sql in MIGRATION_4_5_STATEMENTS) {
                    connection.execSQL(sql)
                }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                for (sql in MIGRATION_4_5_STATEMENTS) {
                    db.execSQL(sql)
                }
            }
        }

        private val MIGRATION_5_6_STATEMENTS: List<String> = listOf(
            "CREATE TABLE IF NOT EXISTS `inbox_servers` (" +
                "`machineId` TEXT NOT NULL, " +
                "`serverUrl` TEXT NOT NULL, " +
                "`deviceId` TEXT NOT NULL, " +
                "`deviceName` TEXT NOT NULL, " +
                "`allowInsecureLanHttp` INTEGER NOT NULL, " +
                "`hasCfAccess` INTEGER NOT NULL, " +
                "`lastSyncRev` INTEGER NOT NULL, " +
                "`rulesVersion` INTEGER NOT NULL, " +
                "`lastSyncedAtEpochMs` INTEGER NOT NULL, " +
                "`lastSyncError` TEXT, " +
                "`pushEnabled` INTEGER NOT NULL, " +
                "`pushCryptoMode` TEXT NOT NULL, " +
                "`pushDistributor` TEXT, " +
                "`muteAllUntilEpochSec` REAL, " +
                "`dndHard` INTEGER NOT NULL, " +
                "`quietBreakthrough` TEXT NOT NULL, " +
                "`heldQuietCount` INTEGER NOT NULL, " +
                "`heldDigestCount` INTEGER NOT NULL, " +
                "`nextDigestAtEpochSec` REAL, " +
                "PRIMARY KEY(`machineId`), " +
                "FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE " +
                ")",
            "CREATE TABLE IF NOT EXISTS `inbox_items` (" +
                "`localId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`machineId` TEXT NOT NULL, " +
                "`remoteId` INTEGER NOT NULL, " +
                "`source` TEXT NOT NULL, " +
                "`sourceRef` TEXT NOT NULL, " +
                "`lane` TEXT NOT NULL, " +
                "`category` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, " +
                "`summary` TEXT NOT NULL, " +
                "`body` TEXT, " +
                "`bodyContentType` TEXT NOT NULL, " +
                "`status` TEXT NOT NULL, " +
                "`attention` INTEGER NOT NULL, " +
                "`noise` INTEGER NOT NULL, " +
                "`groupKey` TEXT NOT NULL, " +
                "`groupLabel` TEXT NOT NULL, " +
                "`profileName` TEXT NOT NULL, " +
                "`tsEpochSec` REAL NOT NULL, " +
                "`read` INTEGER NOT NULL, " +
                "`starred` INTEGER NOT NULL, " +
                "`archived` INTEGER NOT NULL, " +
                "`snoozedUntilEpochSec` REAL, " +
                "`model` TEXT, " +
                "`costUsd` REAL, " +
                "`tokensIn` INTEGER, " +
                "`tokensOut` INTEGER, " +
                "`diffJson` TEXT, " +
                "`extraJson` TEXT NOT NULL, " +
                "`rev` INTEGER NOT NULL, " +
                "`touchAtEpochSec` REAL NOT NULL, " +
                "`hasFullBody` INTEGER NOT NULL, " +
                "FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE " +
                ")",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_inbox_items_machineId_remoteId` " +
                "ON `inbox_items` (`machineId`, `remoteId`)",
            "CREATE INDEX IF NOT EXISTS `index_inbox_items_machineId_lane_archived_tsEpochSec` " +
                "ON `inbox_items` (`machineId`, `lane`, `archived`, `tsEpochSec`)",
            "CREATE INDEX IF NOT EXISTS `index_inbox_items_machineId_category_archived_tsEpochSec` " +
                "ON `inbox_items` (`machineId`, `category`, `archived`, `tsEpochSec`)",
            "CREATE INDEX IF NOT EXISTS `index_inbox_items_machineId_rev` " +
                "ON `inbox_items` (`machineId`, `rev`)",
            "CREATE VIRTUAL TABLE IF NOT EXISTS `inbox_items_fts` USING FTS4(" +
                "`title` TEXT NOT NULL, " +
                "`summary` TEXT NOT NULL, " +
                "`body` TEXT, " +
                "`groupLabel` TEXT NOT NULL, " +
                "`profileName` TEXT NOT NULL, " +
                "`source` TEXT NOT NULL, " +
                "content=`inbox_items`)",
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_inbox_items_fts_BEFORE_UPDATE " +
                "BEFORE UPDATE ON `inbox_items` BEGIN DELETE FROM `inbox_items_fts` WHERE `docid`=OLD.`rowid`; END",
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_inbox_items_fts_BEFORE_DELETE " +
                "BEFORE DELETE ON `inbox_items` BEGIN DELETE FROM `inbox_items_fts` WHERE `docid`=OLD.`rowid`; END",
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_inbox_items_fts_AFTER_UPDATE " +
                "AFTER UPDATE ON `inbox_items` BEGIN INSERT INTO `inbox_items_fts`(`docid`, `title`, `summary`, `body`, `groupLabel`, `profileName`, `source`) " +
                "VALUES (NEW.`rowid`, NEW.`title`, NEW.`summary`, NEW.`body`, NEW.`groupLabel`, NEW.`profileName`, NEW.`source`); END",
            "CREATE TRIGGER IF NOT EXISTS room_fts_content_sync_inbox_items_fts_AFTER_INSERT " +
                "AFTER INSERT ON `inbox_items` BEGIN INSERT INTO `inbox_items_fts`(`docid`, `title`, `summary`, `body`, `groupLabel`, `profileName`, `source`) " +
                "VALUES (NEW.`rowid`, NEW.`title`, NEW.`summary`, NEW.`body`, NEW.`groupLabel`, NEW.`profileName`, NEW.`source`); END",
            "CREATE TABLE IF NOT EXISTS `inbox_job_rules` (" +
                "`machineId` TEXT NOT NULL, " +
                "`profileName` TEXT NOT NULL, " +
                "`jobId` TEXT NOT NULL, " +
                "`jobName` TEXT NOT NULL, " +
                "`scheduleDisplay` TEXT NOT NULL, " +
                "`deliverDisplay` TEXT NOT NULL, " +
                "`inferredClass` TEXT NOT NULL, " +
                "`classOverride` TEXT, " +
                "`classReason` TEXT NOT NULL, " +
                "`classConfidence` TEXT NOT NULL, " +
                "`mode` TEXT NOT NULL, " +
                "`mutedUntilEpochSec` REAL, " +
                "`alwaysPushFailures` INTEGER NOT NULL, " +
                "`collapseRepeatAlerts` INTEGER NOT NULL, " +
                "`excludeNoise` INTEGER NOT NULL, " +
                "`runs24h` INTEGER NOT NULL, " +
                "`failed24h` INTEGER NOT NULL, " +
                "`cost30dUsd` REAL, " +
                "`lastStatus` TEXT, " +
                "`failureStreak` INTEGER NOT NULL, " +
                "`updatedAtEpochMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`machineId`, `profileName`, `jobId`), " +
                "FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE " +
                ")",
            "CREATE INDEX IF NOT EXISTS `index_inbox_job_rules_machineId` " +
                "ON `inbox_job_rules` (`machineId`)",
            "CREATE TABLE IF NOT EXISTS `inbox_schedules` (" +
                "`machineId` TEXT NOT NULL, " +
                "`scheduleId` INTEGER NOT NULL, " +
                "`kind` TEXT NOT NULL, " +
                "`label` TEXT NOT NULL, " +
                "`enabled` INTEGER NOT NULL, " +
                "`startMinute` INTEGER NOT NULL, " +
                "`endMinute` INTEGER, " +
                "`weekdayMask` INTEGER NOT NULL, " +
                "`timezone` TEXT NOT NULL, " +
                "`slotMinute` INTEGER, " +
                "PRIMARY KEY(`machineId`, `scheduleId`), " +
                "FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE " +
                ")",
            "CREATE INDEX IF NOT EXISTS `index_inbox_schedules_machineId` " +
                "ON `inbox_schedules` (`machineId`)",
            "CREATE TABLE IF NOT EXISTS `inbox_notification_events` (" +
                "`machineId` TEXT NOT NULL, " +
                "`eventId` INTEGER NOT NULL, " +
                "`itemId` INTEGER, " +
                "`profileName` TEXT, " +
                "`jobId` TEXT, " +
                "`jobLabel` TEXT NOT NULL, " +
                "`title` TEXT NOT NULL, " +
                "`channel` TEXT NOT NULL, " +
                "`decision` TEXT NOT NULL, " +
                "`reason` TEXT NOT NULL, " +
                "`createdAtEpochSec` REAL NOT NULL, " +
                "PRIMARY KEY(`machineId`, `eventId`), " +
                "FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE " +
                ")",
            "CREATE INDEX IF NOT EXISTS `index_inbox_notification_events_machineId_createdAtEpochSec` " +
                "ON `inbox_notification_events` (`machineId`, `createdAtEpochSec`)",
            "CREATE INDEX IF NOT EXISTS `index_inbox_notification_events_machineId_itemId` " +
                "ON `inbox_notification_events` (`machineId`, `itemId`)",
            "CREATE TABLE IF NOT EXISTS `inbox_pending_mutations` (" +
                "`mutationId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`machineId` TEXT NOT NULL, " +
                "`remoteItemId` INTEGER, " +
                "`kind` TEXT NOT NULL, " +
                "`payloadJson` TEXT NOT NULL, " +
                "`createdAtEpochMs` INTEGER NOT NULL, " +
                "`attemptCount` INTEGER NOT NULL, " +
                "`lastError` TEXT, " +
                "FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE " +
                ")",
            "CREATE INDEX IF NOT EXISTS `index_inbox_pending_mutations_machineId_createdAtEpochMs` " +
                "ON `inbox_pending_mutations` (`machineId`, `createdAtEpochMs`)",
            "CREATE TABLE IF NOT EXISTS `inbox_seen_deliveries` (" +
                "`machineId` TEXT NOT NULL, " +
                "`dedupKey` TEXT NOT NULL, " +
                "`seenAtEpochMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`machineId`, `dedupKey`), " +
                "FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE " +
                ")",
            "CREATE INDEX IF NOT EXISTS `index_inbox_seen_deliveries_machineId` " +
                "ON `inbox_seen_deliveries` (`machineId`)",
            "CREATE INDEX IF NOT EXISTS `index_inbox_seen_deliveries_seenAtEpochMs` " +
                "ON `inbox_seen_deliveries` (`seenAtEpochMs`)",
        )

        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(connection: SQLiteConnection) {
                for (sql in MIGRATION_5_6_STATEMENTS) {
                    connection.execSQL(sql)
                }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                for (sql in MIGRATION_5_6_STATEMENTS) {
                    db.execSQL(sql)
                }
            }
        }

        private val MIGRATION_6_7_STATEMENTS: List<String> = listOf(
            "CREATE TABLE IF NOT EXISTS `session_transcript_cache` (" +
                "`machineId` TEXT NOT NULL, " +
                "`profileName` TEXT NOT NULL, " +
                "`sessionId` TEXT NOT NULL, " +
                "`rowsJson` TEXT NOT NULL, " +
                "`nextCursor` TEXT, " +
                "`sessionTitle` TEXT, " +
                "`modelLabel` TEXT, " +
                "`cachedAtEpochMs` INTEGER NOT NULL, " +
                "`lastAccessedAtEpochMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`machineId`, `profileName`, `sessionId`), " +
                "FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE " +
                ")",
            "CREATE INDEX IF NOT EXISTS `index_session_transcript_cache_machineId` " +
                "ON `session_transcript_cache` (`machineId`)",
            "CREATE INDEX IF NOT EXISTS `index_session_transcript_cache_machineId_lastAccessedAtEpochMs` " +
                "ON `session_transcript_cache` (`machineId`, `lastAccessedAtEpochMs`)",
        )

        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(connection: SQLiteConnection) {
                for (sql in MIGRATION_6_7_STATEMENTS) {
                    connection.execSQL(sql)
                }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                for (sql in MIGRATION_6_7_STATEMENTS) {
                    db.execSQL(sql)
                }
            }
        }

        private val MIGRATION_7_8_STATEMENTS: List<String> = listOf(
            "CREATE TABLE IF NOT EXISTS `chat_folders` (" +
                "`folderId` TEXT NOT NULL, " +
                "`machineId` TEXT NOT NULL, " +
                "`name` TEXT NOT NULL, " +
                "`parentFolderId` TEXT, " +
                "`sortOrder` INTEGER NOT NULL, " +
                "`createdAtEpochMs` INTEGER NOT NULL, " +
                "`updatedAtEpochMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`folderId`), " +
                "FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`parentFolderId`) REFERENCES `chat_folders`(`folderId`) ON UPDATE NO ACTION ON DELETE SET NULL " +
                ")",
            "CREATE INDEX IF NOT EXISTS `index_chat_folders_machineId` " +
                "ON `chat_folders` (`machineId`)",
            "CREATE INDEX IF NOT EXISTS `index_chat_folders_parentFolderId` " +
                "ON `chat_folders` (`parentFolderId`)",
            "CREATE INDEX IF NOT EXISTS `index_chat_folders_machineId_sortOrder` " +
                "ON `chat_folders` (`machineId`, `sortOrder`)",
            "CREATE TABLE IF NOT EXISTS `chat_tags` (" +
                "`tagId` TEXT NOT NULL, " +
                "`machineId` TEXT NOT NULL, " +
                "`name` TEXT NOT NULL, " +
                "`createdAtEpochMs` INTEGER NOT NULL, " +
                "`updatedAtEpochMs` INTEGER NOT NULL, " +
                "PRIMARY KEY(`tagId`), " +
                "FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE " +
                ")",
            "CREATE INDEX IF NOT EXISTS `index_chat_tags_machineId` " +
                "ON `chat_tags` (`machineId`)",
            "CREATE INDEX IF NOT EXISTS `index_chat_tags_machineId_name` " +
                "ON `chat_tags` (`machineId`, `name`)",
            "CREATE TABLE IF NOT EXISTS `session_tag_cross_ref` (" +
                "`machineId` TEXT NOT NULL, " +
                "`profileName` TEXT NOT NULL, " +
                "`sessionId` TEXT NOT NULL, " +
                "`tagId` TEXT NOT NULL, " +
                "PRIMARY KEY(`machineId`, `profileName`, `sessionId`, `tagId`), " +
                "FOREIGN KEY(`machineId`, `profileName`, `sessionId`) REFERENCES `session_summaries`(`machineId`, `profileName`, `sessionId`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                "FOREIGN KEY(`tagId`) REFERENCES `chat_tags`(`tagId`) ON UPDATE NO ACTION ON DELETE CASCADE " +
                ")",
            "CREATE INDEX IF NOT EXISTS `index_session_tag_cross_ref_machineId_profileName_sessionId` " +
                "ON `session_tag_cross_ref` (`machineId`, `profileName`, `sessionId`)",
            "CREATE INDEX IF NOT EXISTS `index_session_tag_cross_ref_tagId` " +
                "ON `session_tag_cross_ref` (`tagId`)",
            "CREATE INDEX IF NOT EXISTS `index_session_tag_cross_ref_machineId` " +
                "ON `session_tag_cross_ref` (`machineId`)",
            "ALTER TABLE `session_summaries` ADD COLUMN `folderId` TEXT REFERENCES `chat_folders`(`folderId`) ON UPDATE NO ACTION ON DELETE SET NULL",
            "ALTER TABLE `session_summaries` ADD COLUMN `projectId` TEXT",
            "ALTER TABLE `session_summaries` ADD COLUMN `projectName` TEXT",
            "CREATE INDEX IF NOT EXISTS `index_session_summaries_folderId` " +
                "ON `session_summaries` (`folderId`)",
        )

        val MIGRATION_7_8: Migration = object : Migration(7, 8) {
            override fun migrate(connection: SQLiteConnection) {
                for (sql in MIGRATION_7_8_STATEMENTS) {
                    connection.execSQL(sql)
                }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                for (sql in MIGRATION_7_8_STATEMENTS) {
                    db.execSQL(sql)
                }
            }
        }

        private val MIGRATION_8_9_STATEMENTS: List<String> = listOf(
            "ALTER TABLE `inbox_items` ADD COLUMN `wokeAtEpochSec` REAL",
            "ALTER TABLE `inbox_items` ADD COLUMN `readAtEpochSec` REAL",
            "ALTER TABLE `inbox_items` ADD COLUMN `autoArchiveExempt` INTEGER NOT NULL DEFAULT 0",
            "ALTER TABLE `inbox_servers` ADD COLUMN `autoArchiveDays` INTEGER",
            "ALTER TABLE `inbox_servers` ADD COLUMN `supportsBulkSnooze` INTEGER",
        )

        val MIGRATION_8_9: Migration = object : Migration(8, 9) {
            override fun migrate(connection: SQLiteConnection) {
                for (sql in MIGRATION_8_9_STATEMENTS) {
                    connection.execSQL(sql)
                }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                for (sql in MIGRATION_8_9_STATEMENTS) {
                    db.execSQL(sql)
                }
            }
        }

        private val MIGRATION_9_10_STATEMENTS: List<String> = listOf(
            "ALTER TABLE `inbox_items` ADD COLUMN `effectiveSortSec` REAL NOT NULL DEFAULT 0.0",
            "ALTER TABLE `inbox_items` ADD COLUMN `diffAddedN` INTEGER",
            "ALTER TABLE `inbox_items` ADD COLUMN `diffRemovedN` INTEGER",
            "UPDATE `inbox_items` SET `effectiveSortSec` = MAX(`tsEpochSec`, COALESCE(`wokeAtEpochSec`, 0.0))",
            "CREATE INDEX IF NOT EXISTS `index_inbox_items_machineId_archived_lane_effectiveSortSec_remoteId` " +
                "ON `inbox_items` (`machineId`, `archived`, `lane`, `effectiveSortSec` DESC, `remoteId` DESC)",
            "CREATE INDEX IF NOT EXISTS `index_inbox_items_machineId_archived_effectiveSortSec_remoteId` " +
                "ON `inbox_items` (`machineId`, `archived`, `effectiveSortSec` DESC, `remoteId` DESC)",
            "CREATE INDEX IF NOT EXISTS `index_inbox_items_machineId_archived_snoozedUntilEpochSec_remoteId` " +
                "ON `inbox_items` (`machineId`, `archived`, `snoozedUntilEpochSec`, `remoteId` DESC)",
        )

        val MIGRATION_9_10: Migration = object : Migration(9, 10) {
            override fun migrate(connection: SQLiteConnection) {
                for (sql in MIGRATION_9_10_STATEMENTS) {
                    connection.execSQL(sql)
                }
                val updates = mutableListOf<Triple<Long, Int?, Int?>>()
                connection.prepare("SELECT `localId`, `diffJson` FROM `inbox_items` WHERE `diffJson` IS NOT NULL AND `diffJson` != ''").use { stmt ->
                    while (stmt.step()) {
                        val localId = stmt.getLong(0)
                        val diffJson = stmt.getText(1)
                        val added = InboxItemEntity.extractDiffCountFromJson(diffJson, InboxItemEntity.DIFF_FIELD_ADDED_N)
                        val removed = InboxItemEntity.extractDiffCountFromJson(diffJson, InboxItemEntity.DIFF_FIELD_REMOVED_N)
                        if (added != null || removed != null) {
                            updates += Triple(localId, added, removed)
                        }
                    }
                }
                if (updates.isNotEmpty()) {
                    connection.prepare("UPDATE `inbox_items` SET `diffAddedN` = ?, `diffRemovedN` = ? WHERE `localId` = ?").use { stmt ->
                        for ((localId, added, removed) in updates) {
                            stmt.reset()
                            if (added != null) stmt.bindLong(1, added.toLong()) else stmt.bindNull(1)
                            if (removed != null) stmt.bindLong(2, removed.toLong()) else stmt.bindNull(2)
                            stmt.bindLong(3, localId)
                            stmt.step()
                        }
                    }
                }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                for (sql in MIGRATION_9_10_STATEMENTS) {
                    db.execSQL(sql)
                }
                val updates = mutableListOf<Triple<Long, Int?, Int?>>()
                db.query("SELECT `localId`, `diffJson` FROM `inbox_items` WHERE `diffJson` IS NOT NULL AND `diffJson` != ''").use { cursor ->
                    while (cursor.moveToNext()) {
                        val localId = cursor.getLong(0)
                        val diffJson = cursor.getString(1)
                        val added = InboxItemEntity.extractDiffCountFromJson(diffJson, InboxItemEntity.DIFF_FIELD_ADDED_N)
                        val removed = InboxItemEntity.extractDiffCountFromJson(diffJson, InboxItemEntity.DIFF_FIELD_REMOVED_N)
                        if (added != null || removed != null) {
                            updates += Triple(localId, added, removed)
                        }
                    }
                }
                for ((localId, added, removed) in updates) {
                    db.execSQL(
                        "UPDATE `inbox_items` SET `diffAddedN` = ?, `diffRemovedN` = ? WHERE `localId` = ?",
                        arrayOf<Any?>(added, removed, localId),
                    )
                }
            }
        }

        private val MIGRATION_10_11_STATEMENTS: List<String> = listOf(
            "ALTER TABLE `machines` ADD COLUMN `clientCertAlias` TEXT",
        )

        val MIGRATION_10_11: Migration = object : Migration(10, 11) {
            override fun migrate(connection: SQLiteConnection) {
                for (sql in MIGRATION_10_11_STATEMENTS) {
                    connection.execSQL(sql)
                }
            }

            override fun migrate(db: SupportSQLiteDatabase) {
                for (sql in MIGRATION_10_11_STATEMENTS) {
                    db.execSQL(sql)
                }
            }
        }

        private val isBundledSqliteJniLoadable: Boolean by lazy {
            try {
                System.loadLibrary("sqliteJni")
                true
            } catch (_: UnsatisfiedLinkError) {
                false
            }
        }

        /**
         * Returns [BundledSQLiteDriver] on Android devices/emulators (where `libsqliteJni.so` is packaged
         * from `sqlite-bundled-android`), falling back to [AndroidSQLiteDriver] under host-JVM Robolectric
         * unit tests where Bionic `.so` binaries are not on the Linux JVM `java.library.path`.
         */
        fun defaultDriver(): SQLiteDriver =
            if (isBundledSqliteJniLoadable) BundledSQLiteDriver() else AndroidSQLiteDriver()

        fun build(
            context: Context,
            databaseName: String = DATABASE_NAME,
            driver: SQLiteDriver = defaultDriver(),
            queryCoroutineContext: CoroutineContext = Dispatchers.IO,
        ): HyloDatabase = Room.databaseBuilder(
            context.applicationContext,
            HyloDatabase::class.java,
            databaseName,
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11)
            .setDriver(driver)
            .setQueryCoroutineContext(queryCoroutineContext)
            .build()

        fun buildInMemory(
            context: Context,
            driver: SQLiteDriver = defaultDriver(),
            queryCoroutineContext: CoroutineContext = Dispatchers.IO,
        ): HyloDatabase = Room.inMemoryDatabaseBuilder(
            context.applicationContext,
            HyloDatabase::class.java,
        )
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11)
            .setDriver(driver)
            .setQueryCoroutineContext(queryCoroutineContext)
            .build()
    }
}
