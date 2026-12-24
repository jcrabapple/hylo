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
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.PendingSubmissionDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.dao.SessionTranscriptCacheDao
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.entity.SessionTranscriptCacheEntity
import kotlin.coroutines.CoroutineContext

@Database(
    entities = [
        MachineEntity::class,
        AgentProfileEntity::class,
        SessionSummaryEntity::class,
        PendingSubmissionEntity::class,
        SessionTranscriptCacheEntity::class,
    ],
    version = 6,
    exportSchema = true,
)
abstract class HyloDatabase : RoomDatabase() {

    abstract fun machineDao(): MachineDao

    abstract fun agentProfileDao(): AgentProfileDao

    abstract fun sessionSummaryDao(): SessionSummaryDao

    abstract fun pendingSubmissionDao(): PendingSubmissionDao

    abstract fun sessionTranscriptCacheDao(): SessionTranscriptCacheDao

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
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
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
            .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
            .setDriver(driver)
            .setQueryCoroutineContext(queryCoroutineContext)
            .build()
    }
}
