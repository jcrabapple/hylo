package app.pixelmark.hylo.core.database

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.useReaderConnection
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.ChatOrganizationDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.PendingSubmissionDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.dao.SessionTranscriptCacheDao
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.ChatFolderEntity
import app.pixelmark.hylo.core.database.entity.ChatTagEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionStatus
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.entity.SessionTagCrossRefEntity
import app.pixelmark.hylo.core.database.entity.SessionTranscriptCacheEntity
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.ChatDisplayOverrides
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.core.database.prefs.EffectiveChatDisplaySettings
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.database.prefs.PaletteSourceMode
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationKey
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.database.prefs.ThemeMode
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.CanonicalSessionListRow
import app.pixelmark.hylo.core.protocol.ProfileCanonicalSession
import app.pixelmark.hylo.core.protocol.ProfileDescriptor
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
class HyloDatabaseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: HyloDatabase
    private lateinit var machineDao: MachineDao
    private lateinit var agentProfileDao: AgentProfileDao
    private lateinit var sessionSummaryDao: SessionSummaryDao
    private lateinit var pendingSubmissionDao: PendingSubmissionDao
    private lateinit var sessionTranscriptCacheDao: SessionTranscriptCacheDao
    private lateinit var chatOrganizationDao: ChatOrganizationDao

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = HyloDatabase.buildInMemory(context)
        machineDao = db.machineDao()
        agentProfileDao = db.agentProfileDao()
        sessionSummaryDao = db.sessionSummaryDao()
        pendingSubmissionDao = db.pendingSubmissionDao()
        sessionTranscriptCacheDao = db.sessionTranscriptCacheDao()
        chatOrganizationDao = db.chatOrganizationDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun schema_containsExactExpectedV2TablesAndZeroSecretColumns() = runTest {
        val userTables = mutableSetOf<String>()
        val machineColumns = mutableSetOf<String>()
        val profileColumns = mutableSetOf<String>()
        val sessionSummaryColumns = mutableSetOf<String>()
        val pendingSubmissionColumns = mutableSetOf<String>()
        val transcriptCacheColumns = mutableSetOf<String>()

        db.useReaderConnection { transactor ->
            transactor.usePrepared(
                "SELECT name FROM sqlite_master WHERE type = 'table' " +
                    "AND name NOT LIKE 'sqlite_%' " +
                    "AND name NOT LIKE 'room_%' " +
                    "AND name NOT LIKE 'android_%' " +
                    "AND name NOT LIKE '%_fts_%'",
            ) { stmt ->
                while (stmt.step()) {
                    userTables.add(stmt.getText(0))
                }
            }
            transactor.usePrepared("PRAGMA table_info(`machines`)") { stmt ->
                while (stmt.step()) {
                    machineColumns.add(stmt.getText(1))
                }
            }
            transactor.usePrepared("PRAGMA table_info(`agent_profiles`)") { stmt ->
                while (stmt.step()) {
                    profileColumns.add(stmt.getText(1))
                }
            }
            transactor.usePrepared("PRAGMA table_info(`session_summaries`)") { stmt ->
                while (stmt.step()) {
                    sessionSummaryColumns.add(stmt.getText(1))
                }
            }
            transactor.usePrepared("PRAGMA table_info(`pending_submissions`)") { stmt ->
                while (stmt.step()) {
                    pendingSubmissionColumns.add(stmt.getText(1))
                }
            }
            transactor.usePrepared("PRAGMA table_info(`session_transcript_cache`)") { stmt ->
                while (stmt.step()) {
                    transcriptCacheColumns.add(stmt.getText(1))
                }
            }
        }

        assertEquals(
            setOf(
                "machines",
                "agent_profiles",
                "session_summaries",
                "pending_submissions",
                "inbox_servers",
                "inbox_items",
                "inbox_items_fts",
                "inbox_job_rules",
                "inbox_schedules",
                "inbox_notification_events",
                "inbox_pending_mutations",
                "inbox_seen_deliveries",
                "session_transcript_cache",
                "chat_folders",
                "chat_tags",
                "session_tag_cross_ref",
            ),
            userTables,
        )
        assertEquals(
            setOf(
                "machineId",
                "displayName",
                "baseUrl",
                "authKind",
                "authProviderName",
                "allowPrivateCleartext",
                "activeProfileName",
                "isPrimary",
                "lastConnectedAtEpochMs",
                "createdAtEpochMs",
            ),
            machineColumns,
        )
        assertEquals(
            setOf(
                "machineId",
                "profileName",
                "displayName",
                "description",
                "modelName",
                "providerName",
                "seedColorArgb",
                "shapeId",
                "isActiveOnHost",
                "updatedAtEpochMs",
                "canonicalSessionId",
                "canonicalSessionTitle",
                "canonicalSessionLastActiveMs",
                "botTitle",
                "pinnedBoardId",
                "isPinned",
                "isHidden",
            ),
            profileColumns,
        )
        assertEquals(
            setOf(
                "machineId",
                "profileName",
                "sessionId",
                "title",
                "preview",
                "lastReply",
                "model",
                "source",
                "gitBranch",
                "cwd",
                "messageCount",
                "isRunning",
                "isPinned",
                "isArchived",
                "lastActiveAtEpochMs",
                "updatedAtEpochMs",
                "workspace",
                "lastReadAtEpochMs",
                "folderId",
                "projectId",
                "projectName",
            ),
            sessionSummaryColumns,
        )
        assertEquals(
            setOf(
                "submissionId",
                "machineId",
                "profileName",
                "sessionId",
                "text",
                "attachmentPathsJson",
                "queued",
                "status",
                "admissionId",
                "createdAtEpochMs",
            ),
            pendingSubmissionColumns,
        )

        assertEquals(
            setOf(
                "machineId",
                "profileName",
                "sessionId",
                "rowsJson",
                "nextCursor",
                "sessionTitle",
                "modelLabel",
                "cachedAtEpochMs",
                "lastAccessedAtEpochMs",
            ),
            transcriptCacheColumns,
        )

        val allColumnsLower = (
            machineColumns +
                profileColumns +
                sessionSummaryColumns +
                pendingSubmissionColumns +
                transcriptCacheColumns
            ).map { it.lowercase() }
        assertTrue(allColumnsLower.none { "token" in it || "secret" in it || "ticket" in it || "verifier" in it })
    }

    @Test
    fun migration1To2_preservesV1MachinesAndCustomProfilesAndEnablesSessionSummariesAndOutbox() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.newFolder("room-migration"), "hylo-v1-upgrade.db")
        val driver = HyloDatabase.defaultDriver()

        // 1. Bootstrap an exact Room v1 database file matching schemas/.../1.json and seed v1 rows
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
            conn.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            conn.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'c22e7561903561a57b53cd3df4a56316')",
            )
            conn.execSQL(
                "INSERT INTO `machines` VALUES ('machine-aurora', 'Aurora Studio', 'https://aurora.snakepit.us', 'NATIVE_PKCE', 'nous', 0, 'coder', 1, 1797200000000, 1797100000000)",
            )
            conn.execSQL(
                "INSERT INTO `agent_profiles` VALUES ('machine-aurora', 'coder', 'Software Engineer', 'Builder', 'gemini-4-carbon', 'google-ai-ultra', ${AgentIdentityDefaults.PLUM_EDITORIAL_ARGB}, 'GEM', 1, 1797200000000)",
            )
            conn.execSQL("PRAGMA user_version = 1")
        }

        // 2. Open with Room v2 HyloDatabase.build (runs MIGRATION_1_2 + Room v2 schema validation!)
        val migratedDb = HyloDatabase.build(
            context = context,
            databaseName = dbFile.absolutePath,
            driver = driver,
        )
        try {
            val machine = migratedDb.machineDao().getMachineById("machine-aurora")
            assertNotNull("v1 machine must survive 1 -> 2 migration", machine)
            assertEquals("Aurora Studio", machine?.displayName)
            assertEquals("coder", machine?.activeProfileName)

            val coderProfile = migratedDb.agentProfileDao().getProfile("machine-aurora", "coder")
            assertNotNull("v1 customized agent profile must survive 1 -> 2 migration", coderProfile)
            assertEquals(AgentIdentityDefaults.PLUM_EDITORIAL_ARGB, coderProfile?.seedColorArgb)
            assertEquals("GEM", coderProfile?.shapeId)

            migratedDb.sessionSummaryDao().upsert(
                SessionSummaryEntity(
                    machineId = "machine-aurora",
                    profileName = "coder",
                    sessionId = "sess-migrated-1",
                    title = "Wave 2 Migration Chat",
                    preview = "Verify Room v2",
                    lastReply = "Migration succeeded",
                    model = "gemini-4-carbon",
                    gitBranch = "main",
                    cwd = "/var/home/jason/projects/Hylo",
                    messageCount = 4,
                    isRunning = true,
                    isPinned = true,
                    isArchived = false,
                    lastActiveAtEpochMs = 1_797_270_000_000L,
                    updatedAtEpochMs = 1_797_270_001_000L,
                ),
            )
            migratedDb.pendingSubmissionDao().enqueueIdempotent(
                PendingSubmissionEntity(
                    submissionId = "sub-migrated-uuid-1",
                    machineId = "machine-aurora",
                    profileName = "coder",
                    sessionId = "sess-migrated-1",
                    text = "Ship Sub-Wave 2A",
                    createdAtEpochMs = 1_797_270_002_000L,
                ),
            )

            assertEquals(
                1,
                migratedDb.sessionSummaryDao().listForProfile("machine-aurora", "coder").size,
            )
            assertEquals(
                1,
                migratedDb.pendingSubmissionDao().listPendingForMachine("machine-aurora").size,
            )

            // Verify FK ON DELETE CASCADE applies cleanly on migrated tables too
            migratedDb.machineDao().deleteById("machine-aurora")
            assertTrue(migratedDb.sessionSummaryDao().listForProfile("machine-aurora", "coder").isEmpty())
            assertTrue(migratedDb.pendingSubmissionDao().listPendingForMachine("machine-aurora").isEmpty())
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migration2To3_addsSourceColumnPreservingExistingSummaries() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.newFolder("room-migration-v2"), "hylo-v2-upgrade.db")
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
            conn.execSQL(
                "INSERT INTO `machines` VALUES ('machine-v2', 'Aurora Bench', 'https://aurora.snakepit.us', 'NATIVE_PKCE', 'nous', 0, 'default', 1, 1797200000000, 1797100000000)",
            )
            conn.execSQL(
                "INSERT INTO `session_summaries` (`machineId`, `profileName`, `sessionId`, `title`, `preview`, `lastReply`, `model`, `gitBranch`, `cwd`, `messageCount`, `isRunning`, `isPinned`, `isArchived`, `lastActiveAtEpochMs`, `updatedAtEpochMs`) " +
                    "VALUES ('machine-v2', 'default', 'sess-v2-row', 'Existing V2 Chat', 'Hello', 'World', 'claude-opus-4-6', 'main', '/tmp', 2, 0, 1, 0, 1797250000000, 1797250000000)",
            )
            conn.execSQL("PRAGMA user_version = 2")
        }

        val migratedDb = HyloDatabase.build(
            context = context,
            databaseName = dbFile.absolutePath,
            driver = driver,
        )
        try {
            val row = migratedDb.sessionSummaryDao().getSession("machine-v2", "default", "sess-v2-row")
            assertNotNull("Existing v2 session summary must survive 2 -> 3 migration", row)
            assertEquals("Existing V2 Chat", row?.title)
            assertNull(row?.source)

            migratedDb.sessionSummaryDao().upsert(row!!.copy(source = "cron"))
            val updated = migratedDb.sessionSummaryDao().getSession("machine-v2", "default", "sess-v2-row")
            assertEquals("cron", updated?.source)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migration3To4_addsCanonicalTeammateAndPinnedBoardColumnsPreservingProfiles() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.newFolder("room-migration-v3"), "hylo-v3-upgrade.db")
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
            conn.execSQL(
                "INSERT INTO `machines` VALUES ('machine-v3', 'Aurora V3', 'https://aurora.snakepit.us', 'NATIVE_PKCE', 'nous', 0, 'research', 1, 1797200000000, 1797100000000)",
            )
            conn.execSQL(
                "INSERT INTO `agent_profiles` VALUES ('machine-v3', 'research', 'Research Lead', 'Deep dives', 'gemini-4-carbon', 'google', ${AgentIdentityDefaults.PETROL_TEAL_ARGB}, 'SUNNY', 1, 1797200000000)",
            )
            conn.execSQL("PRAGMA user_version = 3")
        }

        val migratedDb = HyloDatabase.build(
            context = context,
            databaseName = dbFile.absolutePath,
            driver = driver,
        )
        try {
            val profile = migratedDb.agentProfileDao().getProfile("machine-v3", "research")
            assertNotNull("Existing v3 profile must survive 3 -> 4 migration", profile)
            assertEquals("Research Lead", profile?.displayName)
            assertEquals(AgentIdentityDefaults.PETROL_TEAL_ARGB, profile?.seedColorArgb)
            assertEquals("SUNNY", profile?.shapeId)
            assertNull(profile?.canonicalSessionId)
            assertNull(profile?.pinnedBoardId)

            migratedDb.agentProfileDao().updateCanonicalSession(
                machineId = "machine-v3",
                profileName = "research",
                sessionId = "sess-canon-research",
                title = "Research DM",
                lastActiveMs = 1_797_300_000_000L,
            )
            migratedDb.agentProfileDao().updatePinnedBoard(
                machineId = "machine-v3",
                profileName = "research",
                pinnedBoardId = "7f3a09bc",
            )
            val updated = migratedDb.agentProfileDao().getProfile("machine-v3", "research")
            assertEquals("sess-canon-research", updated?.canonicalSessionId)
            assertEquals("Research DM", updated?.canonicalSessionTitle)
            assertEquals(1_797_300_000_000L, updated?.canonicalSessionLastActiveMs)
            assertEquals("7f3a09bc", updated?.pinnedBoardId)

            // Syncing descriptors without canonicalSession must preserve cached canonicalSessionId & pinnedBoardId
            migratedDb.agentProfileDao().syncDescriptorsForMachine(
                machineId = "machine-v3",
                descriptors = listOf(
                    ProfileDescriptor(
                        name = "research",
                        displayName = "Research Lead",
                        description = "Deep dives",
                        model = "gemini-4-carbon",
                        provider = "google",
                        gatewayRunning = true,
                        canonicalSession = null,
                    ),
                ),
            )
            val afterPartialSync = migratedDb.agentProfileDao().getProfile("machine-v3", "research")
            assertEquals("sess-canon-research", afterPartialSync?.canonicalSessionId)
            assertEquals("7f3a09bc", afterPartialSync?.pinnedBoardId)

            // Syncing descriptors with fresh canonicalSession updates canonicalSessionId while keeping pinnedBoardId
            migratedDb.agentProfileDao().syncDescriptorsForMachine(
                machineId = "machine-v3",
                descriptors = listOf(
                    ProfileDescriptor(
                        name = "research",
                        displayName = "Research Lead",
                        description = "Deep dives",
                        model = "gemini-4-carbon",
                        provider = "google",
                        gatewayRunning = true,
                        botTitle = "Research Desk",
                        canonicalSession = ProfileCanonicalSession(
                            id = "sess-canon-research-2",
                            title = "Research Desk",
                            lastActive = 1_797_400_000.0,
                        ),
                    ),
                ),
            )
            val afterFullSync = migratedDb.agentProfileDao().getProfile("machine-v3", "research")
            assertEquals("sess-canon-research-2", afterFullSync?.canonicalSessionId)
            assertEquals("Research Desk", afterFullSync?.botTitle)
            assertEquals("7f3a09bc", afterFullSync?.pinnedBoardId)
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migration4To5_addsBotPinHideAndSessionReadTrackingPreservingRows() = runTest {
        val dbFile = kotlin.io.path.createTempFile("hylo-mig-4-5-", ".db").toFile()
        dbFile.deleteOnExit()
        val sqliteDriver = androidx.sqlite.driver.AndroidSQLiteDriver()

        fun execSql(conn: androidx.sqlite.SQLiteConnection, sql: String) {
            conn.prepare(sql).use { stmt -> stmt.step() }
        }

        val rawConn = sqliteDriver.open(dbFile.absolutePath)
        try {
            execSql(
                rawConn,
                "CREATE TABLE IF NOT EXISTS `machines` (`machineId` TEXT NOT NULL, `displayName` TEXT NOT NULL, `baseUrl` TEXT NOT NULL, `authKind` TEXT NOT NULL, `authProviderName` TEXT NOT NULL, `allowPrivateCleartext` INTEGER NOT NULL, `activeProfileName` TEXT NOT NULL, `isPrimary` INTEGER NOT NULL, `lastConnectedAtEpochMs` INTEGER, `createdAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`machineId`))",
            )
            execSql(
                rawConn,
                "CREATE TABLE IF NOT EXISTS `agent_profiles` (`machineId` TEXT NOT NULL, `profileName` TEXT NOT NULL, `displayName` TEXT NOT NULL, `description` TEXT NOT NULL, `modelName` TEXT NOT NULL, `providerName` TEXT NOT NULL, `seedColorArgb` INTEGER NOT NULL, `shapeId` TEXT NOT NULL, `isActiveOnHost` INTEGER NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, `canonicalSessionId` TEXT, `canonicalSessionTitle` TEXT, `canonicalSessionLastActiveMs` INTEGER, `botTitle` TEXT, `pinnedBoardId` TEXT, PRIMARY KEY(`machineId`, `profileName`), FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            execSql(
                rawConn,
                "CREATE INDEX IF NOT EXISTS `index_agent_profiles_machineId` ON `agent_profiles` (`machineId`)",
            )
            execSql(
                rawConn,
                "CREATE TABLE IF NOT EXISTS `session_summaries` (`machineId` TEXT NOT NULL, `profileName` TEXT NOT NULL, `sessionId` TEXT NOT NULL, `title` TEXT NOT NULL, `preview` TEXT NOT NULL, `lastReply` TEXT NOT NULL, `model` TEXT NOT NULL, `source` TEXT, `gitBranch` TEXT, `cwd` TEXT, `messageCount` INTEGER NOT NULL, `isRunning` INTEGER NOT NULL, `isPinned` INTEGER NOT NULL, `isArchived` INTEGER NOT NULL, `lastActiveAtEpochMs` INTEGER NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`machineId`, `profileName`, `sessionId`), FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            execSql(
                rawConn,
                "CREATE INDEX IF NOT EXISTS `index_session_summaries_machineId` ON `session_summaries` (`machineId`)",
            )
            execSql(
                rawConn,
                "CREATE INDEX IF NOT EXISTS `index_session_summaries_machineId_profileName_isArchived` ON `session_summaries` (`machineId`, `profileName`, `isArchived`)",
            )
            execSql(
                rawConn,
                "CREATE TABLE IF NOT EXISTS `pending_submissions` (`submissionId` TEXT NOT NULL, `machineId` TEXT NOT NULL, `profileName` TEXT NOT NULL, `sessionId` TEXT NOT NULL, `text` TEXT NOT NULL, `attachmentPathsJson` TEXT NOT NULL, `queued` INTEGER NOT NULL, `status` TEXT NOT NULL, `admissionId` TEXT, `createdAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`submissionId`), FOREIGN KEY(`machineId`) REFERENCES `machines`(`machineId`) ON UPDATE NO ACTION ON DELETE CASCADE )",
            )
            execSql(
                rawConn,
                "CREATE INDEX IF NOT EXISTS `index_pending_submissions_machineId` ON `pending_submissions` (`machineId`)",
            )
            execSql(
                rawConn,
                "CREATE INDEX IF NOT EXISTS `index_pending_submissions_machineId_profileName_sessionId` ON `pending_submissions` (`machineId`, `profileName`, `sessionId`)",
            )
            execSql(
                rawConn,
                "CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)",
            )
            execSql(
                rawConn,
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'd473c169245136a53ad1768c17b16865')",
            )
            execSql(
                rawConn,
                """
                INSERT INTO machines (
                    machineId, displayName, baseUrl, authKind, authProviderName,
                    allowPrivateCleartext, activeProfileName, isPrimary, lastConnectedAtEpochMs, createdAtEpochMs
                ) VALUES (
                    'machine-mig45', 'Aurora Workstation', 'https://aurora.example.ts.net',
                    'BEARER_STATIC', 'tailscale', 0, 'coder', 1, 1797300000000, 1797000000000
                )
                """.trimIndent(),
            )
            execSql(
                rawConn,
                """
                INSERT INTO agent_profiles (
                    machineId, profileName, displayName, description, modelName, providerName,
                    seedColorArgb, shapeId, isActiveOnHost, updatedAtEpochMs,
                    canonicalSessionId, canonicalSessionTitle, canonicalSessionLastActiveMs, botTitle, pinnedBoardId
                ) VALUES (
                    'machine-mig45', 'coder', 'Coder', 'Software Engineer', 'gemini-4-carbon', 'google',
                    4284898809, 'SUNNY', 1, 1797300000000,
                    'sess-canonical-1', 'Repo triage', 1797300000000, 'Staff Engineer', 'board-1'
                )
                """.trimIndent(),
            )
            execSql(
                rawConn,
                """
                INSERT INTO session_summaries (
                    machineId, profileName, sessionId, title, preview, lastReply, model,
                    source, gitBranch, cwd, messageCount, isRunning, isPinned, isArchived,
                    lastActiveAtEpochMs, updatedAtEpochMs
                ) VALUES (
                    'machine-mig45', 'coder', 'sess-1', 'Fix Room Migration', 'Check v4 -> v5', 'Ready', 'gemini-4-carbon',
                    'cli', 'main', '/var/home/jason/projects/Hylo', 8, 0, 1, 0,
                    1797300000000, 1797300000000
                )
                """.trimIndent(),
            )
            execSql(rawConn, "PRAGMA user_version = 4")
        } finally {
            rawConn.close()
        }

        val appContext = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val migratedDb = HyloDatabase.build(appContext, dbFile.absolutePath, sqliteDriver)
        try {
            val migratedProfile = migratedDb.agentProfileDao().getProfile("machine-mig45", "coder")!!
            assertFalse(migratedProfile.isPinned)
            assertFalse(migratedProfile.isHidden)
            assertEquals("Staff Engineer", migratedProfile.botTitle)
            assertEquals("board-1", migratedProfile.pinnedBoardId)

            var migratedSession: SessionSummaryEntity? = null
            migratedDb.sessionSummaryDao().observeActiveRoster("machine-mig45", "coder").test {
                migratedSession = awaitItem().single()
                cancelAndIgnoreRemainingEvents()
            }
            assertEquals(null, migratedSession!!.workspace)
            assertEquals(1_797_300_000_000L, migratedSession!!.lastReadAtEpochMs)

            migratedDb.agentProfileDao().setPinned("machine-mig45", "coder", isPinned = true, updatedAtEpochMs = 1_797_300_100_000L)
            migratedDb.agentProfileDao().setHidden("machine-mig45", "coder", isHidden = true, updatedAtEpochMs = 1_797_300_100_000L)
            migratedDb.sessionSummaryDao().markRead("machine-mig45", "coder", "sess-1", readAtEpochMs = 1_797_300_200_000L)

            val pinnedAndHidden = migratedDb.agentProfileDao().getProfile("machine-mig45", "coder")!!
            assertTrue(pinnedAndHidden.isPinned)
            assertTrue(pinnedAndHidden.isHidden)

            migratedDb.agentProfileDao().syncDescriptorsForMachine(
                machineId = "machine-mig45",
                descriptors = listOf(
                    ProfileDescriptor(
                        name = "coder",
                        displayName = "Coder Updated",
                        description = "Updated description",
                        model = "gemini-4-hydrogen",
                        provider = "gemini",
                        gatewayRunning = true,
                    ),
                ),
                updatedAtEpochMs = 1_797_300_300_000L,
            )
            val afterSync = migratedDb.agentProfileDao().getProfile("machine-mig45", "coder")!!
            assertTrue("isPinned must survive host descriptor sync", afterSync.isPinned)
            assertTrue("isHidden must survive host descriptor sync", afterSync.isHidden)
            assertEquals("Coder Updated", afterSync.displayName)

            migratedDb.sessionSummaryDao().observeActiveRoster("machine-mig45", "coder").test {
                val readUpdated = awaitItem().single()
                assertEquals(1_797_300_200_000L, readUpdated.lastReadAtEpochMs)
                cancelAndIgnoreRemainingEvents()
            }
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migration6To7_addsSessionTranscriptCachePreservingExistingRowsAndCascadeDeletes() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.newFolder("room-migration-v6"), "hylo-v6-upgrade.db")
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
            conn.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            conn.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'bd96a2c74c2467b18b01ec8c6f47015e')",
            )
            conn.execSQL(
                "INSERT INTO `machines` VALUES ('machine-v6', 'Aurora V6', 'https://aurora.snakepit.us', 'NATIVE_PKCE', 'nous', 0, 'coder', 1, 1797400000000, 1797100000000)",
            )
            conn.execSQL(
                "INSERT INTO `agent_profiles` (`machineId`, `profileName`, `displayName`, `description`, `modelName`, `providerName`, `seedColorArgb`, `shapeId`, `isActiveOnHost`, `updatedAtEpochMs`, `isPinned`, `isHidden`) " +
                    "VALUES ('machine-v6', 'coder', 'Coder', 'Builder', 'gemini-4-carbon', 'google', ${AgentIdentityDefaults.PLUM_EDITORIAL_ARGB}, 'SUNNY', 1, 1797400000000, 1, 0)",
            )
            conn.execSQL(
                "INSERT INTO `session_summaries` (`machineId`, `profileName`, `sessionId`, `title`, `preview`, `lastReply`, `model`, `source`, `gitBranch`, `cwd`, `messageCount`, `isRunning`, `isPinned`, `isArchived`, `lastActiveAtEpochMs`, `updatedAtEpochMs`, `workspace`, `lastReadAtEpochMs`) " +
                    "VALUES ('machine-v6', 'coder', 'sess-v6-1', 'Existing V6 Chat', 'Hi', 'Hello', 'gemini-4-carbon', 'cli', 'main', '/repo', 4, 0, 1, 0, 1797400000000, 1797400000000, 'hylo', 1797400000000)",
            )
            conn.execSQL(
                "INSERT INTO `pending_submissions` VALUES ('sub-v6-1', 'machine-v6', 'coder', 'sess-v6-1', 'Queued message', '[]', 0, 'PENDING', NULL, 1797400000000)",
            )
            conn.execSQL("PRAGMA user_version = 6")
        }

        val migratedDb = HyloDatabase.build(
            context = context,
            databaseName = dbFile.absolutePath,
            driver = driver,
        )
        try {
            assertNotNull("v6 machine must survive 6 -> 7 migration", migratedDb.machineDao().getMachineById("machine-v6"))
            assertNotNull("v6 profile must survive 6 -> 7 migration", migratedDb.agentProfileDao().getProfile("machine-v6", "coder"))
            assertNotNull("v6 session summary must survive 6 -> 7 migration", migratedDb.sessionSummaryDao().getSession("machine-v6", "coder", "sess-v6-1"))
            assertNotNull("v6 pending submission must survive 6 -> 7 migration", migratedDb.pendingSubmissionDao().getById("sub-v6-1"))

            val sampleRows = listOf(
                StoredTranscriptRow(role = "user", text = "Hello offline", rowId = 1L),
                StoredTranscriptRow(role = "assistant", text = "Cached response", rowId = 2L),
            )
            migratedDb.sessionTranscriptCacheDao().upsertAndEvict(
                SessionTranscriptCacheEntity.fromRows(
                    machineId = "machine-v6",
                    profileName = "coder",
                    sessionId = "sess-v6-1",
                    rows = sampleRows,
                    sessionTitle = "Existing V6 Chat",
                    modelLabel = "gemini-4-carbon",
                    cachedAtEpochMs = 1_797_400_500_000L,
                ),
            )

            val cached = migratedDb.sessionTranscriptCacheDao().get("machine-v6", "coder", "sess-v6-1")
            assertNotNull(cached)
            assertEquals(2, cached!!.decodeRows().size)
            assertEquals("Cached response", cached.decodeRows()[1].text)

            // Deleting the parent machine must cascade-delete cached transcripts too
            migratedDb.machineDao().deleteById("machine-v6")
            assertEquals(0, migratedDb.sessionTranscriptCacheDao().countForMachine("machine-v6"))
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun migration7To8_addsFoldersTagsAndProjectColumnsPreservingExistingRows() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(tempFolder.newFolder("room-migration-v7"), "hylo-v7-upgrade.db")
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
            conn.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            conn.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '892282bfe27195cdaec50a7e2bb1ca5c')",
            )
            conn.execSQL(
                "INSERT INTO `machines` VALUES ('machine-v7', 'Aurora V7', 'https://aurora.snakepit.us', 'NATIVE_PKCE', 'nous', 0, 'coder', 1, 1797400000000, 1797100000000)",
            )
            conn.execSQL(
                "INSERT INTO `agent_profiles` (`machineId`, `profileName`, `displayName`, `description`, `modelName`, `providerName`, `seedColorArgb`, `shapeId`, `isActiveOnHost`, `updatedAtEpochMs`, `isPinned`, `isHidden`) " +
                    "VALUES ('machine-v7', 'coder', 'Coder', 'Builder', 'gemini-4-carbon', 'google', ${AgentIdentityDefaults.PLUM_EDITORIAL_ARGB}, 'SUNNY', 1, 1797400000000, 1, 0)",
            )
            conn.execSQL(
                "INSERT INTO `session_summaries` (`machineId`, `profileName`, `sessionId`, `title`, `preview`, `lastReply`, `model`, `source`, `gitBranch`, `cwd`, `messageCount`, `isRunning`, `isPinned`, `isArchived`, `lastActiveAtEpochMs`, `updatedAtEpochMs`, `workspace`, `lastReadAtEpochMs`) " +
                    "VALUES ('machine-v7', 'coder', 'sess-v7-1', 'Existing V7 Chat', 'Hi', 'Hello', 'gemini-4-carbon', 'cli', 'main', '/repo', 4, 0, 1, 0, 1797400000000, 1797400000000, 'hylo', 1797400000000)",
            )
            conn.execSQL("PRAGMA user_version = 7")
        }

        val migratedDb = HyloDatabase.build(
            context = context,
            databaseName = dbFile.absolutePath,
            driver = driver,
        )
        try {
            val preserved = migratedDb.sessionSummaryDao().getSession("machine-v7", "coder", "sess-v7-1")
            assertNotNull("v7 session summary must survive 7 -> 8 migration", preserved)
            assertEquals("Existing V7 Chat", preserved!!.title)
            assertNull(preserved.folderId)
            assertNull(preserved.projectId)
            assertNull(preserved.projectName)

            val orgDao = migratedDb.chatOrganizationDao()
            orgDao.upsertFolder(
                ChatFolderEntity(
                    folderId = "folder-rel",
                    machineId = "machine-v7",
                    name = "Release v2",
                    sortOrder = 0,
                    createdAtEpochMs = 1_000L,
                    updatedAtEpochMs = 1_000L,
                ),
            )
            orgDao.upsertTag(
                ChatTagEntity(
                    tagId = "tag-urgent",
                    machineId = "machine-v7",
                    name = "urgent",
                    createdAtEpochMs = 1_000L,
                    updatedAtEpochMs = 1_000L,
                ),
            )
            migratedDb.sessionSummaryDao().setFolder("machine-v7", "coder", "sess-v7-1", "folder-rel", 2_000L)
            migratedDb.sessionSummaryDao().updateProject("machine-v7", "coder", "sess-v7-1", "proj-1", "Hylo Android", 2_000L)
            orgDao.attachTag(SessionTagCrossRefEntity("machine-v7", "coder", "sess-v7-1", "tag-urgent"))

            val updated = migratedDb.sessionSummaryDao().getSession("machine-v7", "coder", "sess-v7-1")!!
            assertEquals("folder-rel", updated.folderId)
            assertEquals("proj-1", updated.projectId)
            assertEquals("Hylo Android", updated.projectName)
            assertEquals(listOf("tag-urgent"), orgDao.listTagIdsForSession("machine-v7", "coder", "sess-v7-1"))

            // Deleting the folder must clear folderId without deleting the session
            orgDao.deleteFolder("folder-rel")
            val afterFolderDelete = migratedDb.sessionSummaryDao().getSession("machine-v7", "coder", "sess-v7-1")
            assertNotNull("Session must NOT be deleted when its folder is deleted", afterFolderDelete)
            assertNull("folderId must be reset to null when folder is deleted", afterFolderDelete!!.folderId)

            // Deleting the machine must cascade-delete folders, tags, and session_tag_cross_ref
            migratedDb.machineDao().deleteById("machine-v7")
            assertTrue(orgDao.listFoldersForMachine("machine-v7").isEmpty())
            assertTrue(orgDao.listTagsForMachine("machine-v7").isEmpty())
            assertTrue(orgDao.listTagIdsForSession("machine-v7", "coder", "sess-v7-1").isEmpty())
        } finally {
            migratedDb.close()
        }
    }

    @Test
    fun sessionSummaryDao_upsertAllPreservesLocalFolderTagsAndProjectMetadata() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-sync", name = "Sync Host", isPrimary = true))
        chatOrganizationDao.upsertFolder(
            ChatFolderEntity(
                folderId = "folder-sprint",
                machineId = "machine-sync",
                name = "Sprint 4",
                sortOrder = 0,
                createdAtEpochMs = 1_000L,
                updatedAtEpochMs = 1_000L,
            ),
        )
        chatOrganizationDao.upsertTag(
            ChatTagEntity(
                tagId = "tag-followup",
                machineId = "machine-sync",
                name = "follow-up",
                createdAtEpochMs = 1_000L,
                updatedAtEpochMs = 1_000L,
            ),
        )
        sessionSummaryDao.upsert(
            SessionSummaryEntity(
                machineId = "machine-sync",
                profileName = "default",
                sessionId = "sess-1",
                title = "Initial title",
                preview = "old preview",
                lastReply = "old reply",
                model = "gemini-4-carbon",
                updatedAtEpochMs = 1_000L,
                folderId = "folder-sprint",
                projectId = "proj-hylo",
                projectName = "Hylo",
            ),
        )
        chatOrganizationDao.attachTag(
            SessionTagCrossRefEntity("machine-sync", "default", "sess-1", "tag-followup"),
        )

        // Simulate Gateway roster refresh with fresh entities that omit local folder/project columns
        sessionSummaryDao.upsertAll(
            listOf(
                SessionSummaryEntity(
                    machineId = "machine-sync",
                    profileName = "default",
                    sessionId = "sess-1",
                    title = "Updated title from Gateway",
                    preview = "new preview",
                    lastReply = "new reply",
                    model = "gemini-4-carbon",
                    updatedAtEpochMs = 5_000L,
                ),
            ),
        )

        val refreshed = sessionSummaryDao.getSession("machine-sync", "default", "sess-1")!!
        assertEquals("Updated title from Gateway", refreshed.title)
        assertEquals("folder-sprint", refreshed.folderId)
        assertEquals("proj-hylo", refreshed.projectId)
        assertEquals("Hylo", refreshed.projectName)
        assertEquals(
            listOf("tag-followup"),
            chatOrganizationDao.listTagIdsForSession("machine-sync", "default", "sess-1"),
        )
    }

    @Test
    fun sessionTranscriptCacheDao_evictsLeastRecentlyAccessedPerMachineAndUpdatesOnRead() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-a", name = "Machine A", isPrimary = true))
        machineDao.upsert(sampleMachine(id = "machine-b", name = "Machine B", isPrimary = false))

        fun entry(machineId: String, sessionId: String, ts: Long) = SessionTranscriptCacheEntity.fromRows(
            machineId = machineId,
            profileName = "default",
            sessionId = sessionId,
            rows = listOf(StoredTranscriptRow(role = "user", text = "Msg $sessionId", rowId = 1L)),
            cachedAtEpochMs = ts,
            lastAccessedAtEpochMs = ts,
        )

        // Insert 3 entries on machine-a and 1 entry on machine-b with cap = 3
        sessionTranscriptCacheDao.upsertAndEvict(entry("machine-a", "s1", 100L), maxEntriesPerMachine = 3)
        sessionTranscriptCacheDao.upsertAndEvict(entry("machine-a", "s2", 200L), maxEntriesPerMachine = 3)
        sessionTranscriptCacheDao.upsertAndEvict(entry("machine-a", "s3", 300L), maxEntriesPerMachine = 3)
        sessionTranscriptCacheDao.upsertAndEvict(entry("machine-b", "b1", 50L), maxEntriesPerMachine = 3)

        // Touch s1 so s2 becomes the least recently accessed entry on machine-a
        val touched = sessionTranscriptCacheDao.getAndTouch("machine-a", "default", "s1", accessedAtEpochMs = 400L)
        assertNotNull(touched)
        assertEquals(400L, touched!!.lastAccessedAtEpochMs)

        // Insert s4 on machine-a -> should evict s2 (oldest access = 200L), keeping s1, s3, s4 and machine-b's b1
        sessionTranscriptCacheDao.upsertAndEvict(entry("machine-a", "s4", 500L), maxEntriesPerMachine = 3)

        val remainingA = sessionTranscriptCacheDao.listForMachine("machine-a").map { it.sessionId }
        assertEquals(listOf("s4", "s1", "s3"), remainingA)
        assertNull(sessionTranscriptCacheDao.get("machine-a", "default", "s2"))
        assertNotNull("Eviction on machine-a must not affect machine-b", sessionTranscriptCacheDao.get("machine-b", "default", "b1"))
    }

    @Test
    fun agentProfileEntity_preservesAcronymCapitalization() {
        val qaEntity = AgentProfileEntity.fromProtocolDescriptor(
            machineId = "m1",
            descriptor = ProfileDescriptor(name = "qa", displayName = "Qa"),
        )
        assertEquals("QA", qaEntity.displayName)
        assertEquals("QA", qaEntity.displayLabel())

        val qaFromBlank = AgentProfileEntity.fromProtocolDescriptor(
            machineId = "m1",
            descriptor = ProfileDescriptor(name = "qa", displayName = ""),
        )
        assertEquals("QA", qaFromBlank.displayName)

        val archEntity = AgentProfileEntity.fromProtocolDescriptor(
            machineId = "m1",
            descriptor = ProfileDescriptor(name = "architect", displayName = ""),
        )
        assertEquals("Architect", archEntity.displayName)

        assertEquals("Idea Lab", AgentProfileEntity.formatDefaultProfileDisplayName("idea-lab"))
        assertEquals("Idea Lab", AgentProfileEntity.formatDefaultProfileDisplayName("idea-lab", "Idea-lab"))
        assertEquals("UX Research", AgentProfileEntity.formatDefaultProfileDisplayName("ux-research"))
        assertEquals("My Coder", AgentProfileEntity.formatDefaultProfileDisplayName("coder", "My Coder"))
    }

    @Test
    fun sessionSummaryDao_ordersPinnedRunningAndRecentSessionsAndSupportsSearchAndArchive() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-a", name = "Aurora Studio", isPrimary = true))

        val olderPinned = SessionSummaryEntity.fromCanonicalListRow(
            machineId = "machine-a",
            profileName = "default",
            row = CanonicalSessionListRow(
                sessionId = "sess-pinned",
                title = "Architecture Roadmap",
                preview = "Wave 2 plan",
                lastReply = "Approved",
                model = "gemini-4-carbon",
                gitBranch = "main",
                messageCount = 20,
                running = false,
                pinned = true,
                lastActiveAt = 1_000.0,
            ),
            updatedAtEpochMs = 1_000_000L,
        )
        val liveSession = SessionSummaryEntity.fromCanonicalListRow(
            machineId = "machine-a",
            profileName = "default",
            row = CanonicalSessionListRow(
                sessionId = "sess-live",
                title = "GenUI Dashboard Build",
                preview = "Draw KPI sparklines",
                lastReply = "::blocks{id=\"7f3a09bc\"}",
                model = "gemini-4-carbon",
                gitBranch = "feat/genui",
                messageCount = 6,
                running = true,
                pinned = false,
                lastActiveAt = 2_000.0,
            ),
            updatedAtEpochMs = 2_000_000L,
        )
        val recentIdle = SessionSummaryEntity.fromCanonicalListRow(
            machineId = "machine-a",
            profileName = "default",
            row = CanonicalSessionListRow(
                sessionId = "sess-recent",
                title = "Quick Note",
                preview = "Check tailscale",
                lastReply = "All healthy",
                model = "claude-opus-4-7",
                messageCount = 2,
                running = false,
                pinned = false,
                lastActiveAt = 3_000.0,
            ),
            updatedAtEpochMs = 3_000_000L,
        )
        sessionSummaryDao.upsertAll(listOf(recentIdle, liveSession, olderPinned))

        sessionSummaryDao.observeActiveRoster("machine-a", "default").test {
            val orderedIds = awaitItem().map { it.sessionId }
            assertEquals(listOf("sess-pinned", "sess-live", "sess-recent"), orderedIds)

            sessionSummaryDao.setArchived("machine-a", "default", "sess-recent", isArchived = true, updatedAtEpochMs = 4_000_000L)
            assertEquals(listOf("sess-pinned", "sess-live"), awaitItem().map { it.sessionId })
            cancelAndIgnoreRemainingEvents()
        }

        sessionSummaryDao.searchActiveRoster("machine-a", "default", "sparklines").test {
            val matches = awaitItem()
            assertEquals(listOf("sess-live"), matches.map { it.sessionId })
            cancelAndIgnoreRemainingEvents()
        }

        sessionSummaryDao.observeArchivedRoster("machine-a", "default").test {
            assertEquals(listOf("sess-recent"), awaitItem().map { it.sessionId })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun sessionSummaryDao_searchRosterIncludingArchivedEscapesLikeWildcardsAndIncludesArchived() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-search", name = "Search Host", isPrimary = true))

        val activePercent = SessionSummaryEntity.fromCanonicalListRow(
            machineId = "machine-search",
            profileName = "default",
            row = CanonicalSessionListRow(
                sessionId = "sess-percent",
                title = "CPU 100% spike",
                preview = "Investigated cpu_load_avg anomaly",
                lastReply = "Path C:\\logs\\app.log checked",
                model = "claude-opus-4-7",
                messageCount = 4,
                running = false,
                pinned = false,
                lastActiveAt = 2_000.0,
            ),
            updatedAtEpochMs = 2_000_000L,
        )
        val archivedTailscale = SessionSummaryEntity.fromCanonicalListRow(
            machineId = "machine-search",
            profileName = "default",
            row = CanonicalSessionListRow(
                sessionId = "sess-archived",
                title = "Archived Tailscale Audit",
                preview = "Checked tailscale exit node",
                lastReply = "All healthy",
                model = "claude-opus-4-7",
                messageCount = 2,
                running = false,
                pinned = false,
                lastActiveAt = 1_000.0,
            ),
            updatedAtEpochMs = 1_000_000L,
        ).copy(isArchived = true)
        val otherProfile = SessionSummaryEntity.fromCanonicalListRow(
            machineId = "machine-search",
            profileName = "coder",
            row = CanonicalSessionListRow(
                sessionId = "sess-coder",
                title = "Coder Tailscale Patch",
                preview = "Updated mesh config",
                lastReply = "Merged",
                model = "claude-opus-4-7",
                messageCount = 3,
                running = false,
                pinned = false,
                lastActiveAt = 3_000.0,
            ),
            updatedAtEpochMs = 3_000_000L,
        )
        sessionSummaryDao.upsertAll(listOf(activePercent, archivedTailscale, otherProfile))

        // Archived-inclusive search finds archived session even when searchActiveRoster excludes it.
        sessionSummaryDao.searchRosterIncludingArchived("machine-search", "default", "tailscale").test {
            assertEquals(listOf("sess-archived"), awaitItem().map { it.sessionId })
            cancelAndIgnoreRemainingEvents()
        }

        // Passing null profileName searches across all profiles including archived.
        sessionSummaryDao.searchRosterIncludingArchived("machine-search", null, "tailscale").test {
            assertEquals(listOf("sess-coder", "sess-archived"), awaitItem().map { it.sessionId })
            cancelAndIgnoreRemainingEvents()
        }

        // LIKE wildcard characters %, _, and \ must be treated as literals, not wildcards.
        sessionSummaryDao.searchRosterIncludingArchived("machine-search", "default", "100%").test {
            assertEquals(listOf("sess-percent"), awaitItem().map { it.sessionId })
            cancelAndIgnoreRemainingEvents()
        }
        sessionSummaryDao.searchRosterIncludingArchived("machine-search", "default", "cpu_load").test {
            assertEquals(listOf("sess-percent"), awaitItem().map { it.sessionId })
            cancelAndIgnoreRemainingEvents()
        }
        sessionSummaryDao.searchRosterIncludingArchived("machine-search", "default", "C:\\logs").test {
            assertEquals(listOf("sess-percent"), awaitItem().map { it.sessionId })
            cancelAndIgnoreRemainingEvents()
        }
        sessionSummaryDao.searchRosterIncludingArchived("machine-search", "default", "%").test {
            assertEquals(listOf("sess-percent"), awaitItem().map { it.sessionId })
            cancelAndIgnoreRemainingEvents()
        }
        sessionSummaryDao.searchRosterIncludingArchived("machine-search", "default", "_").test {
            assertEquals(listOf("sess-percent"), awaitItem().map { it.sessionId })
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun sessionTranscriptCacheDao_searchForMachineFindsCachedRowsAndEscapesWildcards() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-tc-search", name = "Transcript Host", isPrimary = true))

        val entry1 = SessionTranscriptCacheEntity.fromRows(
            machineId = "machine-tc-search",
            profileName = "default",
            sessionId = "sess-k8s",
            rows = listOf(
                app.pixelmark.hylo.core.protocol.StoredTranscriptRow(
                    role = "user",
                    text = "Check 50% pod eviction in kube_system namespace",
                ),
            ),
            cachedAtEpochMs = 1_000L,
            lastAccessedAtEpochMs = 2_000L,
        )
        val entry2 = SessionTranscriptCacheEntity.fromRows(
            machineId = "machine-tc-search",
            profileName = "coder",
            sessionId = "sess-rust",
            rows = listOf(
                app.pixelmark.hylo.core.protocol.StoredTranscriptRow(
                    role = "assistant",
                    text = "Compiled Cargo workspace cleanly",
                ),
            ),
            cachedAtEpochMs = 1_500L,
            lastAccessedAtEpochMs = 3_000L,
        )
        sessionTranscriptCacheDao.upsert(entry1)
        sessionTranscriptCacheDao.upsert(entry2)

        assertTrue(sessionTranscriptCacheDao.searchForMachine("machine-tc-search", "   ").isEmpty())

        val percentHits = sessionTranscriptCacheDao.searchForMachine("machine-tc-search", "50%")
        assertEquals(listOf("sess-k8s"), percentHits.map { it.sessionId })

        val underscoreHits = sessionTranscriptCacheDao.searchForMachine("machine-tc-search", "kube_system")
        assertEquals(listOf("sess-k8s"), underscoreHits.map { it.sessionId })

        val profileFiltered = sessionTranscriptCacheDao.searchForMachine(
            machineId = "machine-tc-search",
            query = "Cargo",
            profileName = "default",
        )
        assertTrue(profileFiltered.isEmpty())

        val allProfiles = sessionTranscriptCacheDao.searchForMachine(
            machineId = "machine-tc-search",
            query = "Cargo",
            profileName = null,
        )
        assertEquals(listOf("sess-rust"), allProfiles.map { it.sessionId })
    }

    @Test
    fun pendingSubmissionDao_enforcesIdempotentRetryInvariantWithoutResettingAdmittedTurns() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-a", name = "Aurora Studio", isPrimary = true))

        val initial = PendingSubmissionEntity(
            submissionId = "sub-fixed-uuid-42",
            machineId = "machine-a",
            profileName = "coder",
            sessionId = "sess-1",
            text = "Generate GenUI KPI board",
            attachmentPathsJson = """["/tmp/img1.jpg"]""",
            queued = false,
            status = PendingSubmissionStatus.PENDING,
            admissionId = null,
            createdAtEpochMs = 10_000L,
        )

        val enqueuedFirst = pendingSubmissionDao.enqueueIdempotent(initial)
        assertEquals("sub-fixed-uuid-42", enqueuedFirst.submissionId)
        assertEquals(PendingSubmissionStatus.PENDING, enqueuedFirst.status)

        // Network drop & reconnect retry reuses the EXACT submissionId: must not duplicate row
        val retryAttempt = initial.copy(createdAtEpochMs = 25_000L)
        val enqueuedRetry = pendingSubmissionDao.enqueueIdempotent(retryAttempt)
        assertEquals("sub-fixed-uuid-42", enqueuedRetry.submissionId)
        assertEquals("Original createdAtEpochMs must be preserved on retry", 10_000L, enqueuedRetry.createdAtEpochMs)
        assertEquals(1, pendingSubmissionDao.listForSession("machine-a", "coder", "sess-1").size)

        // Gateway admits prompt -> status transitions to ADMITTED with admissionId
        pendingSubmissionDao.markAdmitted(submissionId = "sub-fixed-uuid-42", admissionId = "adm-777")
        val admitted = pendingSubmissionDao.getById("sub-fixed-uuid-42")
        assertNotNull(admitted)
        assertEquals(PendingSubmissionStatus.ADMITTED, admitted?.status)
        assertEquals("adm-777", admitted?.admissionId)
        assertTrue(pendingSubmissionDao.listPendingForMachine("machine-a").isEmpty())

        // Duplicate enqueueIdempotent call after admission MUST NOT regress ADMITTED back to PENDING!
        val afterAdmittedRetry = pendingSubmissionDao.enqueueIdempotent(initial.copy(createdAtEpochMs = 30_000L))
        assertEquals(PendingSubmissionStatus.ADMITTED, afterAdmittedRetry.status)
        assertEquals("adm-777", afterAdmittedRetry.admissionId)

        // Second submission fails with non-admission error -> marked FAILED_NON_ADMITTED and deletable for draft restore
        val second = PendingSubmissionEntity(
            submissionId = "sub-fixed-uuid-43",
            machineId = "machine-a",
            profileName = "coder",
            sessionId = "sess-1",
            text = "Rejected prompt",
            createdAtEpochMs = 40_000L,
        )
        pendingSubmissionDao.enqueueIdempotent(second)
        pendingSubmissionDao.markFailedNonAdmitted("sub-fixed-uuid-43")
        assertEquals(PendingSubmissionStatus.FAILED_NON_ADMITTED, pendingSubmissionDao.getById("sub-fixed-uuid-43")?.status)

        pendingSubmissionDao.deleteById("sub-fixed-uuid-43")
        assertNull(pendingSubmissionDao.getById("sub-fixed-uuid-43"))

        pendingSubmissionDao.clearSettledForSession("machine-a", "coder", "sess-1")
        assertTrue(pendingSubmissionDao.listForSession("machine-a", "coder", "sess-1").isEmpty())
    }

    @Test
    fun primaryMachineSwitching_atomicallyDemotesPreviousPrimary() = runTest {
        val machineA = sampleMachine(id = "machine-a", name = "Aurora Studio", isPrimary = true, createdAt = 100L)
        val machineB = sampleMachine(id = "machine-b", name = "Cloud Relay", isPrimary = false, createdAt = 200L)

        machineDao.upsert(machineA)
        machineDao.upsert(machineB)

        machineDao.observePrimaryMachine().test {
            assertEquals("machine-a", awaitItem()?.machineId)

            machineDao.switchPrimaryMachine("machine-b")
            assertEquals("machine-b", awaitItem()?.machineId)

            cancelAndIgnoreRemainingEvents()
        }

        val all = machineDao.listMachines().associateBy { it.machineId }
        assertFalse(all.getValue("machine-a").isPrimary)
        assertTrue(all.getValue("machine-b").isPrimary)

        machineDao.updateActiveProfile("machine-b", "coder")
        assertEquals("coder", machineDao.getMachineById("machine-b")?.activeProfileName)
    }

    @Test
    fun replaceForMachine_preservesCustomSeedColorAndShapeAcrossHostRefreshes() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-a", name = "Aurora Studio", isPrimary = true))

        val initialHostRoster = listOf(
            ProfileDescriptor(
                name = "default",
                displayName = "Hermes",
                description = "Default assistant",
                model = "claude-opus-4-7",
                provider = "anthropic",
                gatewayRunning = true,
            ),
            ProfileDescriptor(
                name = "coder",
                displayName = "Software Engineer",
                description = "Initial builder",
                model = "claude-sonnet-4-6",
                provider = "anthropic",
                gatewayRunning = false,
            ),
            ProfileDescriptor(
                name = "legacy",
                displayName = "Old Bot",
                description = "To be deleted on host",
                model = "gpt-4o",
                provider = "openrouter",
            ),
        )
        agentProfileDao.syncDescriptorsForMachine(
            machineId = "machine-a",
            descriptors = initialHostRoster,
            updatedAtEpochMs = 1_000L,
        )

        val defaultInitial = agentProfileDao.getProfile("machine-a", "default")
        assertNotNull(defaultInitial)
        assertEquals(AgentIdentityDefaults.IRIS_RELAY_ARGB, defaultInitial?.seedColorArgb)
        assertEquals(AgentIdentityDefaults.DEFAULT_SHAPE_ID, defaultInitial?.shapeId)

        // User customizes "coder" to PlumEditorial + GEM
        val customColor = 0xFF9E2A6B.toInt()
        val customShape = "GEM"
        agentProfileDao.updateAppearance(
            machineId = "machine-a",
            profileName = "coder",
            seedColorArgb = customColor,
            shapeId = customShape,
            updatedAtEpochMs = 2_000L,
        )

        // Host refreshes: "coder" changed model & description, "legacy" removed, "researcher" added
        val refreshedHostRoster = listOf(
            ProfileDescriptor(
                name = "default",
                displayName = "Hermes",
                description = "Default assistant",
                model = "claude-opus-4-7",
                provider = "anthropic",
                gatewayRunning = true,
            ),
            ProfileDescriptor(
                name = "coder",
                displayName = "Software Engineer v2",
                description = "Updated builder description",
                model = "gemini-4-carbon",
                provider = "google-ai-ultra",
                gatewayRunning = true,
            ),
            ProfileDescriptor(
                name = "researcher",
                displayName = "Deep Researcher",
                description = "Citations & synthesis",
                model = "o3",
                provider = "openrouter",
                gatewayRunning = false,
            ),
        )
        agentProfileDao.syncDescriptorsForMachine(
            machineId = "machine-a",
            descriptors = refreshedHostRoster,
            updatedAtEpochMs = 3_000L,
        )

        val profiles = agentProfileDao.getProfilesForMachine("machine-a").associateBy { it.profileName }
        assertEquals(setOf("default", "coder", "researcher"), profiles.keys)

        val refreshedCoder = profiles.getValue("coder")
        assertEquals("Software Engineer v2", refreshedCoder.displayName)
        assertEquals("Updated builder description", refreshedCoder.description)
        assertEquals("gemini-4-carbon", refreshedCoder.modelName)
        assertEquals("google-ai-ultra", refreshedCoder.providerName)
        assertTrue(refreshedCoder.isActiveOnHost)
        assertEquals("Custom seedColorArgb must survive host sync", customColor, refreshedCoder.seedColorArgb)
        assertEquals("Custom shapeId must survive host sync", customShape, refreshedCoder.shapeId)

        // Empty host roster guard: must NOT wipe cached profiles or user customizations
        agentProfileDao.syncDescriptorsForMachine(
            machineId = "machine-a",
            descriptors = emptyList(),
            updatedAtEpochMs = 4_000L,
        )
        val afterEmptyRoster = agentProfileDao.getProfilesForMachine("machine-a").associateBy { it.profileName }
        assertEquals(setOf("default", "coder", "researcher"), afterEmptyRoster.keys)
        assertEquals(customColor, afterEmptyRoster.getValue("coder").seedColorArgb)
        assertEquals(customShape, afterEmptyRoster.getValue("coder").shapeId)
    }

    @Test
    fun deletingMachine_cascadesToProfilesSessionsAndOutboxWithoutTouchingSiblingMachines() = runTest {
        machineDao.upsert(sampleMachine(id = "machine-1", name = "Host One", isPrimary = true))
        machineDao.upsert(sampleMachine(id = "machine-2", name = "Host Two", isPrimary = false))

        agentProfileDao.upsertAll(
            listOf(
                sampleProfile(machineId = "machine-1", profileName = "default"),
                sampleProfile(machineId = "machine-1", profileName = "coder"),
                sampleProfile(machineId = "machine-2", profileName = "default"),
            ),
        )
        sessionSummaryDao.upsertAll(
            listOf(
                SessionSummaryEntity(
                    machineId = "machine-1",
                    profileName = "default",
                    sessionId = "s-1",
                    title = "Host 1 Chat",
                    preview = "hi",
                    lastReply = "hello",
                    model = "gemini-4-carbon",
                    updatedAtEpochMs = 1_000L,
                ),
                SessionSummaryEntity(
                    machineId = "machine-2",
                    profileName = "default",
                    sessionId = "s-2",
                    title = "Host 2 Chat",
                    preview = "hi",
                    lastReply = "hello",
                    model = "gemini-4-carbon",
                    updatedAtEpochMs = 1_000L,
                ),
            ),
        )
        pendingSubmissionDao.enqueueIdempotent(
            PendingSubmissionEntity(
                submissionId = "sub-1",
                machineId = "machine-1",
                profileName = "default",
                sessionId = "s-1",
                text = "pending",
                createdAtEpochMs = 1_000L,
            ),
        )
        pendingSubmissionDao.enqueueIdempotent(
            PendingSubmissionEntity(
                submissionId = "sub-2",
                machineId = "machine-2",
                profileName = "default",
                sessionId = "s-2",
                text = "pending",
                createdAtEpochMs = 1_000L,
            ),
        )

        machineDao.deleteById("machine-1")

        assertEquals(emptyList<AgentProfileEntity>(), agentProfileDao.getProfilesForMachine("machine-1"))
        assertEquals(1, agentProfileDao.getProfilesForMachine("machine-2").size)
        assertTrue(sessionSummaryDao.listForProfile("machine-1", "default").isEmpty())
        assertEquals(1, sessionSummaryDao.listForProfile("machine-2", "default").size)
        assertTrue(pendingSubmissionDao.listPendingForMachine("machine-1").isEmpty())
        assertEquals(1, pendingSubmissionDao.listPendingForMachine("machine-2").size)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun preferencesRepository_emitsDefaultsAndPersistsMutationsViaTurbine() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val dsFile = File(tempFolder.newFolder("datastore"), "test_prefs.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { dsFile },
        )
        val repository = HyloPreferencesRepository(dataStore)

        repository.preferences.test {
            assertEquals(
                UserPreferences(
                    themeMode = ThemeMode.SYSTEM,
                    paletteSource = PaletteSourceMode.AGENT_SEED,
                    amoledDark = false,
                    calmerMotion = false,
                    linkPreviewsEnabled = true,
                    cronNotificationsEnabled = true,
                    appMode = AppExperienceMode.CLASSIC,
                ),
                awaitItem(),
            )

            repository.setThemeMode(ThemeMode.DARK)
            assertEquals(ThemeMode.DARK, awaitItem().themeMode)

            repository.setPaletteSource(PaletteSourceMode.DYNAMIC_WALLPAPER)
            assertEquals(PaletteSourceMode.DYNAMIC_WALLPAPER, awaitItem().paletteSource)

            repository.setAmoledDark(true)
            assertTrue(awaitItem().amoledDark)

            repository.setCalmerMotion(true)
            assertTrue(awaitItem().calmerMotion)

            repository.setLinkPreviewsEnabled(false)
            assertFalse(awaitItem().linkPreviewsEnabled)

            repository.setCronNotificationsEnabled(false)
            val afterDisableCron = awaitItem()
            assertFalse(afterDisableCron.cronNotificationsEnabled)
            assertEquals(RoutineNotificationMode.OFF, afterDisableCron.routineNotificationMode)
            assertTrue(afterDisableCron.chatRepliesNotificationsEnabled)
            assertTrue(afterDisableCron.chatApprovalsNotificationsEnabled)
            assertTrue(afterDisableCron.routineApprovalsNotificationsEnabled)

            repository.setAppMode(AppExperienceMode.BOT_FIRST)
            assertEquals(AppExperienceMode.BOT_FIRST, awaitItem().appMode)

            repository.setChatStyle(ChatStyle.BUBBLES)
            assertEquals(ChatStyle.BUBBLES, awaitItem().chatStyle)

            repository.setDismissKeyboardOnSend(false)
            assertFalse(awaitItem().dismissKeyboardOnSend)

            repository.setShowWorkspaceLocationInHeader(false)
            assertFalse(awaitItem().showWorkspaceLocationInHeader)

            repository.setStreamReplies(false)
            assertFalse(awaitItem().streamReplies)

            repository.setDefaultShowToolCalls(false)
            assertFalse(awaitItem().defaultShowToolCalls)

            repository.setDefaultShowThinking(false)
            assertFalse(awaitItem().defaultShowThinking)

            repository.setDefaultFoldFinishedTurns(false)
            assertFalse(awaitItem().defaultFoldFinishedTurns)

            repository.setDefaultShowMemoryUpdates(true)
            assertTrue(awaitItem().defaultShowMemoryUpdates)

            repository.setOpenLinksInApp(false)
            assertFalse(awaitItem().openLinksInApp)

            repository.setShowRoomActivityEmoji(false)
            assertFalse(awaitItem().showRoomActivityEmoji)

            val customOverrides = ChatDisplayOverrides(
                showToolCalls = true,
                showMemoryUpdates = false,
            )
            repository.setChatDisplayOverrides("m1::default::sess-custom", customOverrides)
            val withOverride = awaitItem()
            assertEquals(customOverrides, withOverride.chatDisplayOverrides["m1::default::sess-custom"])
            assertEquals(
                EffectiveChatDisplaySettings(
                    showToolCalls = true,
                    showThinking = false,
                    foldFinishedTurns = false,
                    showLinkPreviews = false,
                    showMemoryUpdates = false,
                    hasCustomOverrides = true,
                ),
                withOverride.resolveChatDisplay("m1::default::sess-custom"),
            )
            assertEquals(
                EffectiveChatDisplaySettings(
                    showToolCalls = false,
                    showThinking = false,
                    foldFinishedTurns = false,
                    showLinkPreviews = false,
                    showMemoryUpdates = true,
                    hasCustomOverrides = false,
                ),
                withOverride.resolveChatDisplay("m1::default::sess-untouched"),
            )

            repository.clearChatDisplayOverrides("m1::default::sess-custom")
            val finalSnapshot = awaitItem()
            assertEquals(
                UserPreferences(
                    themeMode = ThemeMode.DARK,
                    paletteSource = PaletteSourceMode.DYNAMIC_WALLPAPER,
                    amoledDark = true,
                    calmerMotion = true,
                    linkPreviewsEnabled = false,
                    cronNotificationsEnabled = false,
                    chatRepliesNotificationsEnabled = true,
                    chatApprovalsNotificationsEnabled = true,
                    routineNotificationMode = RoutineNotificationMode.OFF,
                    routineApprovalsNotificationsEnabled = true,
                    routineAlertOverrides = emptyMap(),
                    appMode = AppExperienceMode.BOT_FIRST,
                    chatStyle = ChatStyle.BUBBLES,
                    dismissKeyboardOnSend = false,
                    showWorkspaceLocationInHeader = false,
                    streamReplies = false,
                    defaultShowToolCalls = false,
                    defaultShowThinking = false,
                    defaultFoldFinishedTurns = false,
                    defaultShowMemoryUpdates = true,
                    openLinksInApp = false,
                    showRoomActivityEmoji = false,
                    chatDisplayOverrides = emptyMap(),
                ),
                finalSnapshot,
            )

            cancelAndIgnoreRemainingEvents()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun notificationPreferences_separateChatVsRoutineAndEvaluateOverridesAccurately() = runTest {
        val dsScope = TestScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val dsFile = File(tempFolder.newFolder("datastore_notif"), "notif_prefs.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = dsScope,
            produceFile = { dsFile },
        )
        val repository = HyloPreferencesRepository(dataStore)
        val briefKey = RoutineNotificationKey.cron("ops", "job-brief")
        val cleanupKey = RoutineNotificationKey.cron("ops", "job-cleanup")

        repository.preferences.test {
            val initial = awaitItem()
            assertEquals(RoutineNotificationMode.SELECTED_ONLY, initial.routineNotificationMode)
            assertTrue(initial.chatRepliesNotificationsEnabled)
            assertTrue(initial.chatApprovalsNotificationsEnabled)
            assertTrue(initial.routineApprovalsNotificationsEnabled)
            // Silent by default in SELECTED_ONLY
            assertFalse(initial.shouldNotifyRoutine(briefKey, isFailure = false))
            assertFalse(initial.shouldNotifyRoutine(briefKey, isFailure = true))

            repository.setChatRepliesNotificationsEnabled(false)
            assertFalse(awaitItem().chatRepliesNotificationsEnabled)

            repository.setChatApprovalsNotificationsEnabled(false)
            val afterChatApprovalsOff = awaitItem()
            assertFalse(afterChatApprovalsOff.chatApprovalsNotificationsEnabled)
            assertTrue(afterChatApprovalsOff.routineApprovalsNotificationsEnabled)

            repository.setRoutineApprovalsNotificationsEnabled(false)
            assertFalse(awaitItem().routineApprovalsNotificationsEnabled)

            repository.setRoutineAlertOverride(briefKey, RoutineAlertOverride.ALWAYS)
            val withAlways = awaitItem()
            assertTrue(withAlways.shouldNotifyRoutine(briefKey, isFailure = false))
            assertTrue(withAlways.shouldNotifyRoutine(briefKey, isFailure = true))
            assertFalse(withAlways.shouldNotifyRoutine(cleanupKey, isFailure = false))

            repository.setRoutineAlertOverride(cleanupKey, RoutineAlertOverride.FAILURES_ONLY)
            val withFailures = awaitItem()
            assertFalse(withFailures.shouldNotifyRoutine(cleanupKey, isFailure = false))
            assertTrue(withFailures.shouldNotifyRoutine(cleanupKey, isFailure = true))

            repository.setRoutineNotificationMode(RoutineNotificationMode.ALL)
            val modeAll = awaitItem()
            assertTrue(modeAll.shouldNotifyRoutine(RoutineNotificationKey.cron("ops", "job-new"), isFailure = false))

            repository.setRoutineAlertOverride(cleanupKey, RoutineAlertOverride.SILENT)
            val withSilent = awaitItem()
            assertFalse(withSilent.shouldNotifyRoutine(cleanupKey, isFailure = false))
            assertFalse(withSilent.shouldNotifyRoutine(cleanupKey, isFailure = true))

            repository.setRoutineNotificationMode(RoutineNotificationMode.OFF)
            val modeOff = awaitItem()
            assertFalse(modeOff.shouldNotifyRoutine(briefKey, isFailure = true))

            repository.clearAllRoutineAlertOverrides()
            assertTrue(awaitItem().routineAlertOverrides.isEmpty())

            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun mergeProfileSync_scansSessionSummariesOnceAndPreservesFolderAndProjectMetadata() = runTest {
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
            countingDb.machineDao().upsert(sampleMachine("m-scan", "Aurora", isPrimary = true))
            val orgDao = countingDb.chatOrganizationDao()
            listOf("folder-work" to "Work", "folder-old" to "Old", "folder-new" to "New").forEachIndexed { idx, (id, name) ->
                orgDao.upsertFolder(
                    ChatFolderEntity(
                        folderId = id,
                        machineId = "m-scan",
                        name = name,
                        sortOrder = idx,
                        createdAtEpochMs = 1_000L,
                        updatedAtEpochMs = 1_000L,
                    ),
                )
            }
            val dao = countingDb.sessionSummaryDao()
            dao.upsertAllRaw(
                listOf(
                    SessionSummaryEntity(
                        machineId = "m-scan",
                        profileName = "default",
                        sessionId = "s-preserve",
                        title = "Old Title",
                        preview = "Old Preview",
                        lastReply = "Old Reply",
                        model = "gpt-5",
                        messageCount = 2,
                        isRunning = false,
                        isPinned = false,
                        isArchived = false,
                        lastActiveAtEpochMs = 10_000L,
                        updatedAtEpochMs = 10_000L,
                        folderId = "folder-work",
                        projectId = "proj-1",
                        projectName = "Hylo",
                    ),
                    SessionSummaryEntity(
                        machineId = "m-scan",
                        profileName = "default",
                        sessionId = "s-override",
                        title = "Override Me",
                        preview = "",
                        lastReply = "",
                        model = "gpt-5",
                        messageCount = 1,
                        isRunning = false,
                        isPinned = false,
                        isArchived = false,
                        lastActiveAtEpochMs = 9_000L,
                        updatedAtEpochMs = 9_000L,
                        folderId = "folder-old",
                        projectId = "proj-old",
                        projectName = "OldProj",
                    ),
                    SessionSummaryEntity(
                        machineId = "m-scan",
                        profileName = "default",
                        sessionId = "s-stale",
                        title = "Stale Unpinned",
                        preview = "",
                        lastReply = "",
                        model = "gpt-5",
                        messageCount = 1,
                        isRunning = false,
                        isPinned = false,
                        isArchived = false,
                        lastActiveAtEpochMs = 8_000L,
                        updatedAtEpochMs = 8_000L,
                    ),
                    SessionSummaryEntity(
                        machineId = "m-scan",
                        profileName = "default",
                        sessionId = "s-protected",
                        title = "Canonical Protected",
                        preview = "",
                        lastReply = "",
                        model = "gpt-5",
                        messageCount = 1,
                        isRunning = false,
                        isPinned = false,
                        isArchived = false,
                        lastActiveAtEpochMs = 7_000L,
                        updatedAtEpochMs = 7_000L,
                    ),
                ),
            )

            recordedSql.clear()
            recording.set(true)
            dao.mergeProfileSync(
                machineId = "m-scan",
                profileName = "default",
                pruneMissing = true,
                protectedSessionIds = setOf("s-protected"),
            ) { _ ->
                listOf(
                    SessionSummaryEntity(
                        machineId = "m-scan",
                        profileName = "default",
                        sessionId = "s-preserve",
                        title = "Updated Title",
                        preview = "Updated Preview",
                        lastReply = "Updated Reply",
                        model = "gpt-5",
                        messageCount = 5,
                        isRunning = false,
                        isPinned = false,
                        isArchived = false,
                        lastActiveAtEpochMs = 20_000L,
                        updatedAtEpochMs = 20_000L,
                        folderId = null,
                        projectId = null,
                        projectName = null,
                    ),
                    SessionSummaryEntity(
                        machineId = "m-scan",
                        profileName = "default",
                        sessionId = "s-override",
                        title = "Overridden",
                        preview = "",
                        lastReply = "",
                        model = "gpt-5",
                        messageCount = 2,
                        isRunning = false,
                        isPinned = false,
                        isArchived = false,
                        lastActiveAtEpochMs = 19_000L,
                        updatedAtEpochMs = 19_000L,
                        folderId = "folder-new",
                        projectId = "proj-new",
                        projectName = "NewProj",
                    ),
                )
            }
            recording.set(false)

            val sessionSelects = recordedSql.count { sql ->
                sql.trimStart().startsWith("SELECT", ignoreCase = true) &&
                    sql.contains("session_summaries", ignoreCase = true)
            }
            println("MERGE_PROFILE_SYNC_BENCHMARK: sessionSummariesSelects=$sessionSelects (before=2, after=1)")
            assertEquals("Expected exactly 1 SELECT on session_summaries inside mergeProfileSync", 1, sessionSelects)

            val preserved = dao.getSession("m-scan", "default", "s-preserve")
            assertNotNull(preserved)
            assertEquals("Updated Title", preserved?.title)
            assertEquals("folder-work", preserved?.folderId)
            assertEquals("proj-1", preserved?.projectId)
            assertEquals("Hylo", preserved?.projectName)

            val overridden = dao.getSession("m-scan", "default", "s-override")
            assertEquals("folder-new", overridden?.folderId)
            assertEquals("proj-new", overridden?.projectId)
            assertEquals("NewProj", overridden?.projectName)

            assertNull("Stale unpinned row should be pruned", dao.getSession("m-scan", "default", "s-stale"))
            assertNotNull("Protected row must survive pruning", dao.getSession("m-scan", "default", "s-protected"))
        } finally {
            countingDb.close()
        }
    }

    @Test
    fun setArchivedForSessions_batchesPerProfileAndChunksOver500Ids() = runTest {
        machineDao.upsert(sampleMachine(id = "m-batch", name = "Batch Host", isPrimary = true))
        val targetRows = (1..520).map { idx ->
            SessionSummaryEntity(
                machineId = "m-batch",
                profileName = "default",
                sessionId = "s-$idx",
                title = "Chat $idx",
                preview = "",
                lastReply = "",
                model = "gpt-5",
                isArchived = false,
                updatedAtEpochMs = 1_000L,
            )
        }
        val otherProfileRow = SessionSummaryEntity(
            machineId = "m-batch",
            profileName = "ops",
            sessionId = "s-1",
            title = "Ops Chat 1",
            preview = "",
            lastReply = "",
            model = "gpt-5",
            isArchived = false,
            updatedAtEpochMs = 1_000L,
        )
        sessionSummaryDao.upsertAll(targetRows + otherProfileRow)

        // Empty list is a safe no-op
        sessionSummaryDao.setArchivedForSessions(
            machineId = "m-batch",
            profileName = "default",
            sessionIds = emptyList(),
            isArchived = true,
            updatedAtEpochMs = 2_000L,
        )
        assertEquals(false, sessionSummaryDao.getSession("m-batch", "default", "s-1")?.isArchived)

        // Batch >500 IDs (with duplicates) archives all 520 target rows without touching other profiles
        sessionSummaryDao.setArchivedForSessions(
            machineId = "m-batch",
            profileName = "default",
            sessionIds = targetRows.map { it.sessionId } + listOf("s-1", "s-520"),
            isArchived = true,
            updatedAtEpochMs = 3_000L,
        )
        val defaultAfter = sessionSummaryDao.listForProfile("m-batch", "default", includeArchived = true)
        assertEquals(520, defaultAfter.size)
        assertTrue(defaultAfter.all { it.isArchived })
        assertEquals(false, sessionSummaryDao.getSession("m-batch", "ops", "s-1")?.isArchived)

        // Restore a subset
        sessionSummaryDao.setArchivedForSessions(
            machineId = "m-batch",
            profileName = "default",
            sessionIds = listOf("s-1", "s-520"),
            isArchived = false,
            updatedAtEpochMs = 4_000L,
        )
        assertEquals(false, sessionSummaryDao.getSession("m-batch", "default", "s-1")?.isArchived)
        assertEquals(false, sessionSummaryDao.getSession("m-batch", "default", "s-520")?.isArchived)
        assertEquals(true, sessionSummaryDao.getSession("m-batch", "default", "s-250")?.isArchived)
    }

    private fun sampleMachine(
        id: String,
        name: String,
        isPrimary: Boolean,
        createdAt: Long = 1_000L,
    ): MachineEntity = MachineEntity(
        machineId = id,
        displayName = name,
        baseUrl = "https://$id.snakepit.us",
        authKind = AuthKind.NATIVE_PKCE,
        authProviderName = "nous",
        allowPrivateCleartext = false,
        activeProfileName = "default",
        isPrimary = isPrimary,
        lastConnectedAtEpochMs = null,
        createdAtEpochMs = createdAt,
    )

    private fun sampleProfile(
        machineId: String,
        profileName: String,
    ): AgentProfileEntity = AgentProfileEntity(
        machineId = machineId,
        profileName = profileName,
        displayName = profileName.replaceFirstChar { it.uppercase() },
        description = "Profile $profileName",
        modelName = "claude-opus-4-7",
        providerName = "anthropic",
        seedColorArgb = AgentIdentityDefaults.defaultSeedArgbForProfile(profileName),
        shapeId = AgentIdentityDefaults.defaultShapeIdForProfile(profileName),
        isActiveOnHost = true,
        updatedAtEpochMs = 1_000L,
    )
}
