package app.pixelmark.hylo.system

import android.Manifest
import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.genui.state.LivingBriefKpiSnapshot
import app.pixelmark.hylo.core.genui.state.LivingBriefLineSnapshot
import app.pixelmark.hylo.core.genui.state.LivingBriefWidgetSnapshot
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.widget.HyloWidgetEntryPoint
import app.pixelmark.hylo.system.widget.HyloWidgetUpdater
import app.pixelmark.hylo.system.widget.WidgetSnapshot
import android.widget.RemoteViews
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase5CWidgetsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun profile(
        name: String,
        display: String,
        pinned: Boolean = false,
        canonical: String? = "canon-$name",
    ) = AgentProfileEntity(
        machineId = "m-1",
        profileName = name,
        displayName = display,
        description = "",
        modelName = "model",
        providerName = "provider",
        seedColorArgb = 0,
        shapeId = "COOKIE_9",
        isActiveOnHost = true,
        updatedAtEpochMs = 1L,
        canonicalSessionId = canonical,
        isPinned = pinned,
    )

    private fun populatedSnapshot(): WidgetSnapshot = WidgetSnapshot(
        hostDisplayName = "Snakepit Host",
        activeProfileName = "default",
        machineId = "m-1",
        profiles = listOf(
            profile("default", "Default", pinned = true),
            profile("ops", "Ops"),
            profile("radar", "Radar"),
            profile("writer", "Writer"),
            profile("hidden", "Hidden").copy(isHidden = true),
        ),
        runningProfiles = setOf("ops"),
        unreadByProfile = mapOf("ops" to 2, "radar" to 12),
        pendingAttentionByProfile = mapOf("radar" to 1),
        livingBrief = LivingBriefWidgetSnapshot(
            title = "Morning Brief",
            blockId = "7f3a09bc",
            profileName = "coder",
            updatedAtEpochMs = System.currentTimeMillis() - 5L * 60_000L,
            kpis = listOf(
                LivingBriefKpiSnapshot(label = "PRs merged", value = "3"),
                LivingBriefKpiSnapshot(label = "Build", value = "99", unit = "%", change = "+2%"),
                LivingBriefKpiSnapshot(label = "Inbox", value = "12"),
            ),
            lines = listOf(
                LivingBriefLineSnapshot(text = "Ship release", checked = true),
                LivingBriefLineSnapshot(text = "Review PR", checked = false),
                LivingBriefLineSnapshot(text = "All good", checked = null),
            ),
        ),
        isConnected = true,
    )

    private fun inflate(views: RemoteViews): View = views.apply(context, FrameLayout(context))

    private fun extractClickPendingIntents(views: RemoteViews): List<PendingIntent> {
        val actionsField = RemoteViews::class.java.getDeclaredField("mActions").apply { isAccessible = true }
        val actions = actionsField.get(views) as? List<*> ?: return emptyList()
        val result = mutableListOf<PendingIntent>()
        for (action in actions) {
            if (action == null) continue
            val cls = action.javaClass
            val response = runCatching {
                cls.getDeclaredField("mResponse").apply { isAccessible = true }.get(action)
            }.getOrNull()
            if (response != null) {
                val pi = runCatching {
                    response.javaClass.getDeclaredField("mPendingIntent")
                        .apply { isAccessible = true }
                        .get(response) as? PendingIntent
                }.getOrNull()
                if (pi != null) result += pi
                continue
            }
            val methodName = runCatching {
                cls.superclass.getDeclaredField("mMethodName").apply { isAccessible = true }.get(action) as? String
            }.getOrNull()
            if (methodName == "setOnClickPendingIntent") {
                val value = runCatching {
                    cls.getDeclaredField("mValue").apply { isAccessible = true }.get(action)
                }.getOrNull()
                if (value is PendingIntent) result += value
            }
        }
        return result
    }

    private fun assertAllPendingIntentsSigned(views: RemoteViews) {
        val intents = extractClickPendingIntents(views)
        assertTrue("Expected at least one click PendingIntent", intents.isNotEmpty())
        intents.forEach { pi ->
            val saved = Shadows.shadowOf(pi).savedIntent
            assertTrue(
                "PendingIntent missing/invalid EXTRA_INTERNAL_TOKEN: action=${saved.action}",
                HyloSystemIntents.hasValidInternalToken(context, saved),
            )
            assertEquals(
                HyloSystemIntents.getOrCreateInternalToken(context),
                saved.getStringExtra(HyloSystemIntents.EXTRA_INTERNAL_TOKEN),
            )
        }
    }

    @Test
    fun widgetXml_allFourWidgetsExposeAtLeast48dpClickTargets() {
        assertLayoutClickTargetsAtLeast48dp(
            layoutResId = R.layout.widget_hylo_quick_launcher,
            clickableIds = listOf(
                R.id.widget_btn_new_chat,
                R.id.widget_btn_agents,
                R.id.widget_btn_routines,
                R.id.widget_btn_host,
            ),
        )
        assertLayoutClickTargetsAtLeast48dp(
            layoutResId = R.layout.widget_hylo_recent_chats,
            clickableIds = listOf(
                R.id.widget_recents_btn_new,
                R.id.widget_recents_row_1,
                R.id.widget_recents_row_2,
                R.id.widget_recents_row_3,
            ),
        )
        assertLayoutClickTargetsAtLeast48dp(
            layoutResId = R.layout.widget_hylo_teammates,
            clickableIds = listOf(
                R.id.widget_teammates_btn_chats,
                R.id.widget_teammates_tile_1,
                R.id.widget_teammates_tile_2,
                R.id.widget_teammates_tile_3,
                R.id.widget_teammates_tile_4,
            ),
        )
        assertLayoutClickTargetsAtLeast48dp(
            layoutResId = R.layout.widget_hylo_living_brief,
            clickableIds = listOf(
                R.id.widget_brief_root,
                R.id.widget_brief_header,
                R.id.widget_brief_btn_open,
            ),
        )
    }

    @Test
    fun teammatesWidget_renders2x2TilesStatusDotsBadgesAndSignedIntents() {
        val views = HyloWidgetUpdater.buildTeammatesWidgetViews(context, populatedSnapshot())
        val inflated = inflate(views)

        assertEquals("Teammates", inflated.findViewById<TextView>(R.id.widget_teammates_title).text.toString())
        assertEquals("Snakepit Host", inflated.findViewById<TextView>(R.id.widget_teammates_subtitle).text.toString())
        assertEquals("Chats", inflated.findViewById<TextView>(R.id.widget_teammates_btn_chats).text.toString())
        assertEquals(View.GONE, inflated.findViewById<View>(R.id.widget_teammates_empty).visibility)
        assertEquals(View.VISIBLE, inflated.findViewById<View>(R.id.widget_teammates_row_1).visibility)
        assertEquals(View.VISIBLE, inflated.findViewById<View>(R.id.widget_teammates_row_2).visibility)

        // Sorted: pinned Default, then Ops, Radar, Writer; hidden profile omitted.
        assertEquals("Default", inflated.findViewById<TextView>(R.id.widget_teammates_name_1).text.toString())
        assertEquals("OPS", inflated.findViewById<TextView>(R.id.widget_teammates_name_2).text.toString())
        assertEquals("Radar", inflated.findViewById<TextView>(R.id.widget_teammates_name_3).text.toString())
        assertEquals("Writer", inflated.findViewById<TextView>(R.id.widget_teammates_name_4).text.toString())

        // Running dot only on Ops.
        assertEquals(View.GONE, inflated.findViewById<View>(R.id.widget_teammates_dot_1).visibility)
        assertEquals(View.VISIBLE, inflated.findViewById<View>(R.id.widget_teammates_dot_2).visibility)
        assertEquals(View.GONE, inflated.findViewById<View>(R.id.widget_teammates_dot_3).visibility)

        // Unread badge on Ops (2) and attention+unread on Radar (9+ cap).
        assertEquals(View.VISIBLE, inflated.findViewById<View>(R.id.widget_teammates_badge_2).visibility)
        assertEquals("2", inflated.findViewById<TextView>(R.id.widget_teammates_badge_2).text.toString())
        assertEquals(View.VISIBLE, inflated.findViewById<View>(R.id.widget_teammates_badge_3).visibility)
        assertEquals("9+", inflated.findViewById<TextView>(R.id.widget_teammates_badge_3).text.toString())

        val tile1 = inflated.findViewById<View>(R.id.widget_teammates_tile_1)
        val tile2 = inflated.findViewById<View>(R.id.widget_teammates_tile_2)
        val tile3 = inflated.findViewById<View>(R.id.widget_teammates_tile_3)
        val tile4 = inflated.findViewById<View>(R.id.widget_teammates_tile_4)
        assertTrue(tile1.hasOnClickListeners())
        assertTrue(tile2.hasOnClickListeners())
        assertTrue(tile3.hasOnClickListeners())
        assertTrue(tile4.hasOnClickListeners())
        assertTrue(inflated.findViewById<View>(R.id.widget_teammates_btn_chats).hasOnClickListeners())
        assertAllPendingIntentsSigned(views)
    }

    @Test
    fun livingBriefWidget_rendersKpisLinesAndSignedTapThroughIntents() {
        val views = HyloWidgetUpdater.buildLivingBriefWidgetViews(context, populatedSnapshot())
        val inflated = inflate(views)

        assertEquals("Morning Brief", inflated.findViewById<TextView>(R.id.widget_brief_title).text.toString())
        assertTrue(
            inflated.findViewById<TextView>(R.id.widget_brief_subtitle).text.toString().startsWith("@coder · 5m ago"),
        )
        assertEquals("Open", inflated.findViewById<TextView>(R.id.widget_brief_btn_open).text.toString())
        assertEquals(View.GONE, inflated.findViewById<View>(R.id.widget_brief_empty_title).visibility)
        assertEquals(View.VISIBLE, inflated.findViewById<View>(R.id.widget_brief_kpi_row).visibility)

        assertEquals("3", inflated.findViewById<TextView>(R.id.widget_brief_kpi_value_1).text.toString())
        assertEquals("PRs merged", inflated.findViewById<TextView>(R.id.widget_brief_kpi_label_1).text.toString())
        assertEquals("99%", inflated.findViewById<TextView>(R.id.widget_brief_kpi_value_2).text.toString())
        assertEquals(View.VISIBLE, inflated.findViewById<View>(R.id.widget_brief_kpi_change_2).visibility)
        assertEquals("+2%", inflated.findViewById<TextView>(R.id.widget_brief_kpi_change_2).text.toString())
        assertEquals("12", inflated.findViewById<TextView>(R.id.widget_brief_kpi_value_3).text.toString())

        assertEquals("☑ Ship release", inflated.findViewById<TextView>(R.id.widget_brief_line_1).text.toString())
        assertEquals("☐ Review PR", inflated.findViewById<TextView>(R.id.widget_brief_line_2).text.toString())
        assertEquals("• All good", inflated.findViewById<TextView>(R.id.widget_brief_line_3).text.toString())

        assertTrue(inflated.findViewById<View>(R.id.widget_brief_root).hasOnClickListeners())
        assertTrue(inflated.findViewById<View>(R.id.widget_brief_header).hasOnClickListeners())
        assertTrue(inflated.findViewById<View>(R.id.widget_brief_btn_open).hasOnClickListeners())
        assertAllPendingIntentsSigned(views)

        val boardIntents = extractClickPendingIntents(views).map { Shadows.shadowOf(it).savedIntent }
        assertTrue(boardIntents.any { it.action == HyloSystemIntents.ACTION_OPEN_BOARD })
        val openBoard = boardIntents.first { it.action == HyloSystemIntents.ACTION_OPEN_BOARD }
        assertEquals("7f3a09bc", openBoard.getStringExtra(HyloSystemIntents.EXTRA_BLOCK_ID))
        assertTrue(openBoard.getBooleanExtra(HyloSystemIntents.EXTRA_IS_TODAY_BOARD, false))
    }

    @Test
    fun teammatesAndLivingBriefWidgets_renderGracefulEmptyStatesWithSignedIntents() {
        val empty = WidgetSnapshot()

        val teammatesViews = HyloWidgetUpdater.buildTeammatesWidgetViews(context, empty)
        val teammatesInflated = inflate(teammatesViews)
        assertEquals("Open Hylo", teammatesInflated.findViewById<TextView>(R.id.widget_teammates_btn_chats).text.toString())
        assertEquals(View.VISIBLE, teammatesInflated.findViewById<View>(R.id.widget_teammates_empty).visibility)
        assertEquals(View.GONE, teammatesInflated.findViewById<View>(R.id.widget_teammates_row_1).visibility)
        assertEquals(View.GONE, teammatesInflated.findViewById<View>(R.id.widget_teammates_row_2).visibility)
        assertAllPendingIntentsSigned(teammatesViews)

        val briefViews = HyloWidgetUpdater.buildLivingBriefWidgetViews(context, empty)
        val briefInflated = inflate(briefViews)
        assertEquals("Living Brief", briefInflated.findViewById<TextView>(R.id.widget_brief_title).text.toString())
        assertEquals("Chats", briefInflated.findViewById<TextView>(R.id.widget_brief_btn_open).text.toString())
        assertEquals(View.VISIBLE, briefInflated.findViewById<View>(R.id.widget_brief_empty_title).visibility)
        assertEquals(View.VISIBLE, briefInflated.findViewById<View>(R.id.widget_brief_empty_body).visibility)
        assertEquals(View.GONE, briefInflated.findViewById<View>(R.id.widget_brief_kpi_row).visibility)
        assertEquals(View.GONE, briefInflated.findViewById<View>(R.id.widget_brief_line_1).visibility)
        assertAllPendingIntentsSigned(briefViews)
        val chatIntents = extractClickPendingIntents(briefViews).map { Shadows.shadowOf(it).savedIntent }
        assertTrue(chatIntents.all { it.action == HyloSystemIntents.ACTION_OPEN_DESTINATION })
    }

    @Test
    fun quickLauncherAndRecentChatsWidgets_alsoSignEveryPendingIntent() {
        val snapshot = populatedSnapshot().copy(
            recentSessions = listOf(
                app.pixelmark.hylo.core.database.entity.SessionSummaryEntity(
                    machineId = "m-1",
                    profileName = "default",
                    sessionId = "s-1",
                    title = "Design Wave 5",
                    preview = "",
                    lastReply = "",
                    model = "model",
                    cwd = "/tmp",
                    source = "webapp",
                    messageCount = 1,
                    isRunning = true,
                    isPinned = false,
                    isArchived = false,
                    lastActiveAtEpochMs = 1L,
                    updatedAtEpochMs = 1L,
                ),
            ),
        )
        val quickViews = HyloWidgetUpdater.buildQuickLauncherViews(context, snapshot)
        assertAllPendingIntentsSigned(quickViews)
        val recentsViews = HyloWidgetUpdater.buildRecentChatsViews(context, snapshot)
        assertAllPendingIntentsSigned(recentsViews)
    }

    @Test
    fun teammatesWidget_oddTeammateCountsKeepSymmetricInvisibleSlotWithNoClickListener() {
        val oneTeammate = populatedSnapshot().copy(
            profiles = listOf(profile("default", "Default", pinned = true)),
        )
        val oneInflated = inflate(HyloWidgetUpdater.buildTeammatesWidgetViews(context, oneTeammate))
        assertEquals(View.VISIBLE, oneInflated.findViewById<View>(R.id.widget_teammates_row_1).visibility)
        assertEquals(View.GONE, oneInflated.findViewById<View>(R.id.widget_teammates_row_2).visibility)
        assertEquals(View.VISIBLE, oneInflated.findViewById<View>(R.id.widget_teammates_tile_1).visibility)
        assertTrue(oneInflated.findViewById<View>(R.id.widget_teammates_tile_1).hasOnClickListeners())
        assertEquals(View.INVISIBLE, oneInflated.findViewById<View>(R.id.widget_teammates_tile_2).visibility)
        assertFalse(oneInflated.findViewById<View>(R.id.widget_teammates_tile_2).hasOnClickListeners())

        val threeTeammates = populatedSnapshot().copy(
            profiles = listOf(
                profile("default", "Default", pinned = true),
                profile("ops", "Ops"),
                profile("radar", "Radar"),
            ),
        )
        val threeInflated = inflate(HyloWidgetUpdater.buildTeammatesWidgetViews(context, threeTeammates))
        assertEquals(View.VISIBLE, threeInflated.findViewById<View>(R.id.widget_teammates_row_1).visibility)
        assertEquals(View.VISIBLE, threeInflated.findViewById<View>(R.id.widget_teammates_row_2).visibility)
        assertEquals(View.VISIBLE, threeInflated.findViewById<View>(R.id.widget_teammates_tile_3).visibility)
        assertTrue(threeInflated.findViewById<View>(R.id.widget_teammates_tile_3).hasOnClickListeners())
        assertEquals(View.INVISIBLE, threeInflated.findViewById<View>(R.id.widget_teammates_tile_4).visibility)
        assertFalse(threeInflated.findViewById<View>(R.id.widget_teammates_tile_4).hasOnClickListeners())
    }

    @Test
    fun livingBriefWidget_adaptsLineCountOnCompactHeightAndFallbackSnapshotEmitsIsTodayFalse() {
        val fallbackSnapshot = populatedSnapshot().copy(
            livingBrief = populatedSnapshot().livingBrief!!.copy(
                profileName = "researcher",
                isTodayBoard = false,
            ),
        )
        val compactViews = HyloWidgetUpdater.buildLivingBriefWidgetViews(context, fallbackSnapshot, minHeightDp = 180)
        val compactInflated = inflate(compactViews)
        assertEquals(View.VISIBLE, compactInflated.findViewById<View>(R.id.widget_brief_line_1).visibility)
        assertEquals(View.GONE, compactInflated.findViewById<View>(R.id.widget_brief_line_2).visibility)
        assertEquals(View.GONE, compactInflated.findViewById<View>(R.id.widget_brief_line_3).visibility)

        val boardIntent = extractClickPendingIntents(compactViews)
            .map { Shadows.shadowOf(it).savedIntent }
            .first { it.action == HyloSystemIntents.ACTION_OPEN_BOARD }
        assertFalse(boardIntent.getBooleanExtra(HyloSystemIntents.EXTRA_IS_TODAY_BOARD, true))
        val parsed = HyloSystemIntents.parseSystemAction(context, boardIntent)
            as app.pixelmark.hylo.system.intent.HyloSystemAction.OpenLivingBoard
        assertFalse(parsed.isTodayBoard)
        assertEquals("researcher", parsed.profileName)

        // Verify provider info XML minimum dimensions prevent vertical clipping.
        val teammatesInfo = readProviderAttr(R.xml.widget_hylo_teammates_info)
        assertTrue((parseDp(teammatesInfo["minHeight"]) ?: 0) >= 190)
        assertTrue((parseDp(teammatesInfo["minResizeHeight"]) ?: 0) >= 180)
        val briefInfo = readProviderAttr(R.xml.widget_hylo_living_brief_info)
        assertTrue((parseDp(briefInfo["minHeight"]) ?: 0) >= 210)
        assertTrue((parseDp(briefInfo["minResizeHeight"]) ?: 0) >= 180)
    }

    @Test
    fun loadSnapshot_executesSingleSessionSummariesQueryAndReturnsExpectedRecentsAndRunningProfiles() = runBlocking {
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
        val prefsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val prefsFile = File(context.cacheDir, "widget-snapshot-test-${System.nanoTime()}.preferences_pb")
        val prefsRepo = HyloPreferencesRepository(
            PreferenceDataStoreFactory.create(scope = prefsScope) { prefsFile },
        )
        try {
            countingDb.machineDao().upsertAsPrimary(
                MachineEntity(
                    machineId = "m-widget",
                    displayName = "Widget Host",
                    baseUrl = "https://widget.example.test",
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = "token",
                    allowPrivateCleartext = false,
                    activeProfileName = "default",
                    isPrimary = true,
                    createdAtEpochMs = 1_000L,
                ),
            )
            countingDb.agentProfileDao().upsertAll(
                listOf(
                    profile("default", "Default", pinned = true, canonical = "canon-default").copy(machineId = "m-widget"),
                    profile("ops", "Ops", canonical = "canon-ops").copy(machineId = "m-widget"),
                    profile("radar", "Radar", canonical = "shared-canon-running").copy(machineId = "m-widget"),
                ),
            )
            fun session(
                profileName: String,
                id: String,
                source: String? = "webapp",
                isPinned: Boolean = false,
                isRunning: Boolean = false,
                isArchived: Boolean = false,
                lastActiveAt: Long,
            ) = SessionSummaryEntity(
                machineId = "m-widget",
                profileName = profileName,
                sessionId = id,
                title = "Title $id",
                preview = "",
                lastReply = "",
                model = "model",
                source = source,
                messageCount = 1,
                isRunning = isRunning,
                isPinned = isPinned,
                isArchived = isArchived,
                lastActiveAtEpochMs = lastActiveAt,
                updatedAtEpochMs = lastActiveAt,
            )
            countingDb.sessionSummaryDao().upsertAllRaw(
                listOf(
                    session("default", "s-pinned", isPinned = true, lastActiveAt = 100L),
                    session("default", "s-running", isRunning = true, lastActiveAt = 200L),
                    session("default", "s-cron", source = "CRON", isPinned = true, lastActiveAt = 900L),
                    session("default", "s-cron-out", source = "Cron_Output", isRunning = true, lastActiveAt = 850L),
                    session("default", "s-archived", isPinned = true, isArchived = true, lastActiveAt = 999L),
                    session("default", "s-newest", lastActiveAt = 500L),
                    session("default", "s-older", lastActiveAt = 400L),
                    session("ops", "s-ops-running", isRunning = true, lastActiveAt = 600L),
                    session("ops", "shared-canon-running", isRunning = true, lastActiveAt = 550L),
                ),
            )

            val entryPoint = object : HyloWidgetEntryPoint {
                override fun machineDao(): MachineDao = countingDb.machineDao()
                override fun sessionSummaryDao(): SessionSummaryDao = countingDb.sessionSummaryDao()
                override fun agentProfileDao(): AgentProfileDao = countingDb.agentProfileDao()
                override fun preferencesRepository(): HyloPreferencesRepository = prefsRepo
                override fun gatewaySessionEngine(): GatewaySessionEngine =
                    error("gatewaySessionEngine not needed for DB snapshot test")
            }

            recordedSql.clear()
            recording.set(true)
            val snapshot = HyloWidgetUpdater.loadSnapshot(context, entryPoint)
            recording.set(false)

            val sessionSelects = recordedSql.count { sql ->
                sql.trimStart().startsWith("SELECT", ignoreCase = true) &&
                    sql.contains("session_summaries", ignoreCase = true)
            }
            println("WIDGET_LOAD_SNAPSHOT_BENCHMARK: sessionSummariesSelects=$sessionSelects (before=2, after=1)")
            assertEquals("Expected exactly 1 SELECT on session_summaries in loadSnapshot", 1, sessionSelects)

            assertEquals("Widget Host", snapshot.hostDisplayName)
            assertEquals("default", snapshot.activeProfileName)
            assertEquals(
                listOf("s-pinned", "s-running", "s-newest"),
                snapshot.recentSessions.map { it.sessionId },
            )
            assertEquals(setOf("default", "ops", "radar"), snapshot.runningProfiles)
        } finally {
            prefsScope.cancel()
            prefsFile.delete()
            countingDb.close()
        }
    }

    private fun readProviderAttr(xmlResId: Int): Map<String, String> {
        val out = mutableMapOf<String, String>()
        context.resources.getXml(xmlResId).use { parser ->
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG && parser.name == "appwidget-provider") {
                    parser.getAttributeValue(ANDROID_NS, "minHeight")?.let { out["minHeight"] = it }
                    parser.getAttributeValue(ANDROID_NS, "minResizeHeight")?.let { out["minResizeHeight"] = it }
                }
                event = parser.next()
            }
        }
        return out
    }

    private fun assertLayoutClickTargetsAtLeast48dp(layoutResId: Int, clickableIds: List<Int>) {
        val parser = context.resources.getLayout(layoutResId)
        val found = mutableMapOf<Int, Pair<String?, String?>>()
        parser.use { xml ->
            var event = xml.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                if (event == XmlPullParser.START_TAG) {
                    val id = xml.getAttributeResourceValue(ANDROID_NS, "id", 0)
                    if (id in clickableIds) {
                        val height = xml.getAttributeValue(ANDROID_NS, "layout_height")
                        val minHeight = xml.getAttributeValue(ANDROID_NS, "minHeight")
                        found[id] = height to minHeight
                    }
                }
                event = xml.next()
            }
        }
        for (id in clickableIds) {
            val pair = found[id]
            assertNotNull("Missing clickable view id=$id in layout=$layoutResId", pair)
            val (height, minHeight) = pair!!
            val heightDp = parseDp(height)
            val minHeightDp = parseDp(minHeight)
            assertTrue(
                "View id=$id must be >= 48dp tall (layout_height=$height, minHeight=$minHeight)",
                (heightDp != null && heightDp >= 48) || (minHeightDp != null && minHeightDp >= 48),
            )
        }
    }

    private fun parseDp(raw: String?): Int? = raw
        ?.trim()
        ?.removeSuffix("dip")
        ?.removeSuffix("dp")
        ?.toFloatOrNull()
        ?.toInt()

    companion object {
        private const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
    }
}
