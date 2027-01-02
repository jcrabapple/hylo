package app.pixelmark.hylo.system.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.dao.AgentProfileDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.dao.SessionSummaryDao
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.genui.state.LivingBriefWidgetSnapshot
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import java.util.Locale

@EntryPoint
@InstallIn(SingletonComponent::class)
interface HyloWidgetEntryPoint {
    fun machineDao(): MachineDao
    fun sessionSummaryDao(): SessionSummaryDao
    fun agentProfileDao(): AgentProfileDao
    fun preferencesRepository(): HyloPreferencesRepository
    fun gatewaySessionEngine(): GatewaySessionEngine
}

/** Small SharedPreferences cache of per-profile `inbox.list` unread counts refreshed by Tier 5A sync. */
internal object WidgetInboxCache {
    private const val PREFS_NAME = "hylo_widget_inbox_cache"
    private const val KEY_PREFIX = "unread_"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun key(machineId: String, profile: String): String = "${KEY_PREFIX}${machineId}:${profile}"

    fun updateCounts(context: Context, machineId: String, counts: Map<String, Int>) {
        if (machineId.isBlank()) return
        val prefs = prefs(context)
        val editor = prefs.edit()
        val prefix = "${KEY_PREFIX}${machineId}:"
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        counts.forEach { (profile, count) ->
            if (count > 0) editor.putInt(key(machineId, profile), count)
        }
        editor.apply()
    }

    fun readCounts(context: Context, machineId: String): Map<String, Int> {
        if (machineId.isBlank()) return emptyMap()
        val prefs = prefs(context)
        val prefix = "${KEY_PREFIX}${machineId}:"
        return prefs.all.entries
            .filter { it.key.startsWith(prefix) && it.value is Int }
            .associate { it.key.removePrefix(prefix) to (it.value as Int) }
    }

    fun clearMachine(context: Context, machineId: String) {
        if (machineId.isBlank()) return
        val prefs = prefs(context)
        val prefix = "${KEY_PREFIX}${machineId}:"
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith(prefix) }.forEach { editor.remove(it) }
        editor.apply()
    }
}

data class WidgetSnapshot(
    val hostDisplayName: String = "Hylo",
    val activeProfileName: String = MachineEntity.DEFAULT_PROFILE_NAME,
    val machineId: String = "",
    val recentSessions: List<SessionSummaryEntity> = emptyList(),
    val profiles: List<AgentProfileEntity> = emptyList(),
    val runningProfiles: Set<String> = emptySet(),
    val unreadByProfile: Map<String, Int> = emptyMap(),
    val pendingAttentionByProfile: Map<String, Int> = emptyMap(),
    val livingBrief: LivingBriefWidgetSnapshot? = null,
    val isConnected: Boolean = false,
)

object HyloWidgetUpdater {
    private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private const val WIDGET_REFRESH_DEBOUNCE_MS = 1_500L

    @Volatile
    private var pendingRefreshJob: Job? = null

    fun refreshAllWidgetsAsync(context: Context) {
        val appContext = context.applicationContext
        synchronized(this) {
            pendingRefreshJob?.cancel()
            pendingRefreshJob = widgetScope.launch {
                delay(WIDGET_REFRESH_DEBOUNCE_MS)
                refreshAllWidgetsNow(appContext)
            }
        }
    }

    suspend fun refreshAllWidgetsNow(context: Context) {
        val appWidgetManager = AppWidgetManager.getInstance(context) ?: return
        val quickIds = appWidgetManager.getAppWidgetIds(
            ComponentName(context, HyloQuickLauncherWidgetProvider::class.java),
        )
        val recentIds = appWidgetManager.getAppWidgetIds(
            ComponentName(context, HyloRecentChatsWidgetProvider::class.java),
        )
        val teammatesIds = appWidgetManager.getAppWidgetIds(
            ComponentName(context, HyloTeammatesWidgetProvider::class.java),
        )
        val livingBriefIds = appWidgetManager.getAppWidgetIds(
            ComponentName(context, HyloLivingBriefWidgetProvider::class.java),
        )
        if (quickIds.isEmpty() && recentIds.isEmpty() && teammatesIds.isEmpty() && livingBriefIds.isEmpty()) return

        val snapshot = loadSnapshot(context)
        if (quickIds.isNotEmpty()) {
            val views = buildQuickLauncherViews(context, snapshot)
            quickIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
        }
        if (recentIds.isNotEmpty()) {
            val views = buildRecentChatsViews(context, snapshot)
            recentIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
        }
        if (teammatesIds.isNotEmpty()) {
            val views = buildTeammatesWidgetViews(context, snapshot)
            teammatesIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
        }
        if (livingBriefIds.isNotEmpty()) {
            livingBriefIds.forEach { id ->
                val minHeightDp = appWidgetManager.getAppWidgetOptions(id)
                    ?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                    ?.takeIf { it > 0 }
                val views = buildLivingBriefWidgetViews(context, snapshot, minHeightDp = minHeightDp)
                appWidgetManager.updateAppWidget(id, views)
            }
        }
    }

    suspend fun loadSnapshot(context: Context): WidgetSnapshot {
        val entryPoint = runCatching {
            EntryPointAccessors.fromApplication(context.applicationContext, HyloWidgetEntryPoint::class.java)
        }.getOrNull() ?: return WidgetSnapshot()
        return loadSnapshot(context, entryPoint)
    }

    internal suspend fun loadSnapshot(
        context: Context,
        entryPoint: HyloWidgetEntryPoint,
    ): WidgetSnapshot {
        val primary = runCatching {
            entryPoint.machineDao().observePrimaryMachine().firstOrNull()
        }.getOrNull() ?: return WidgetSnapshot()

        val profile = primary.activeProfileName.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
        val allSessions = runCatching {
            entryPoint.sessionSummaryDao().observeActiveRosterAllProfiles(primary.machineId).firstOrNull()
        }.getOrNull().orEmpty()

        val sessions = allSessions
            .asSequence()
            .filter { it.profileName == profile }
            .filterNot { it.source.equals("cron", ignoreCase = true) || it.source.equals("cron_output", ignoreCase = true) }
            .take(3)
            .toList()

        val profiles = runCatching {
            entryPoint.agentProfileDao().getProfilesForMachine(primary.machineId)
        }.getOrDefault(emptyList())

        val engine = runCatching { entryPoint.gatewaySessionEngine() }.getOrNull()
        val runningProfiles = buildSet {
            addAll(allSessions.filter { it.isRunning }.map { it.profileName })
            profiles.forEach { p ->
                val canonical = p.canonicalSessionId?.takeIf { it.isNotBlank() } ?: return@forEach
                if (allSessions.any { it.sessionId == canonical && it.isRunning }) add(p.profileName)
            }
        }

        val pendingByProfile = LinkedHashMap<String, Int>()
        engine?.pendingServerRequests?.value.orEmpty().forEach { req ->
            val resolvedProfile = runCatching {
                engine?.getSessionWatermark(primary.machineId, req.sessionId)?.profileName
            }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: (req.payload as? ServerRequestPayload.BrowserHandoff)
                    ?.params
                    ?.profile
                    ?.takeIf { it.isNotBlank() }
                ?: profile
            pendingByProfile[resolvedProfile] = (pendingByProfile[resolvedProfile] ?: 0) + 1
        }

        val prefs = runCatching {
            entryPoint.preferencesRepository().preferences.firstOrNull()
        }.getOrNull()
        val livingBrief = prefs?.cachedLivingBriefJson?.let { json ->
            runCatching {
                Json.decodeFromString(LivingBriefWidgetSnapshot.serializer(), json)
            }.getOrNull()
        }

        return WidgetSnapshot(
            hostDisplayName = primary.displayName.ifBlank { "Hylo" },
            activeProfileName = profile,
            machineId = primary.machineId,
            recentSessions = sessions,
            profiles = profiles,
            runningProfiles = runningProfiles,
            unreadByProfile = WidgetInboxCache.readCounts(context, primary.machineId),
            pendingAttentionByProfile = pendingByProfile,
            livingBrief = livingBrief,
            isConnected = engine?.connectionState?.value is ConnectionStatus.Connected,
        )
    }

    fun buildQuickLauncherViews(
        context: Context,
        snapshot: WidgetSnapshot,
    ): RemoteViews = RemoteViews(context.packageName, R.layout.widget_hylo_quick_launcher).apply {
        setTextViewText(R.id.widget_host_title, snapshot.hostDisplayName)
        setTextViewText(R.id.widget_profile_subtitle, "@${snapshot.activeProfileName}")
        setContentDescription(
            R.id.widget_root,
            "${snapshot.hostDisplayName}, active teammate @${snapshot.activeProfileName} quick launcher",
        )
        setContentDescription(
            R.id.widget_profile_subtitle,
            "Active teammate @${snapshot.activeProfileName}",
        )
        setContentDescription(
            R.id.widget_btn_new_chat,
            "Start new chat with @${snapshot.activeProfileName}",
        )
        setContentDescription(R.id.widget_btn_agents, "Open Agents")
        setContentDescription(R.id.widget_btn_routines, "Open Routines")
        setContentDescription(R.id.widget_btn_host, "Open Host")

        setOnClickPendingIntent(
            R.id.widget_btn_new_chat,
            HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_QUICK_NEW_CHAT,
                intent = HyloSystemIntents.newChatIntent(context, profileOverride = snapshot.activeProfileName),
            ),
        )
        setOnClickPendingIntent(
            R.id.widget_btn_agents,
            HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_QUICK_AGENTS,
                intent = HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.AGENTS),
            ),
        )
        setOnClickPendingIntent(
            R.id.widget_btn_routines,
            HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_QUICK_ROUTINES,
                intent = HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.ROUTINES),
            ),
        )
        setOnClickPendingIntent(
            R.id.widget_btn_host,
            HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_QUICK_HOST,
                intent = HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.HOST),
            ),
        )
    }

    fun buildRecentChatsViews(
        context: Context,
        snapshot: WidgetSnapshot,
    ): RemoteViews = RemoteViews(context.packageName, R.layout.widget_hylo_recent_chats).apply {
        setTextViewText(R.id.widget_recents_host, snapshot.hostDisplayName)
        setTextViewText(R.id.widget_recents_profile, "@${snapshot.activeProfileName} · Recent chats")
        setContentDescription(
            R.id.widget_recents_profile,
            "Active teammate @${snapshot.activeProfileName}, Recent chats",
        )
        setContentDescription(
            R.id.widget_recents_btn_new,
            "Start new chat with @${snapshot.activeProfileName}",
        )
        setOnClickPendingIntent(
            R.id.widget_recents_btn_new,
            HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_RECENTS_NEW_CHAT,
                intent = HyloSystemIntents.newChatIntent(context, profileOverride = snapshot.activeProfileName),
            ),
        )

        val rowIds = listOf(
            R.id.widget_recents_row_1,
            R.id.widget_recents_row_2,
            R.id.widget_recents_row_3,
        )
        if (snapshot.recentSessions.isEmpty()) {
            setViewVisibility(R.id.widget_recents_empty, View.VISIBLE)
            setContentDescription(
                R.id.widget_recents_empty,
                "No recent chats yet. Activate New to start.",
            )
            rowIds.forEach { setViewVisibility(it, View.GONE) }
        } else {
            setViewVisibility(R.id.widget_recents_empty, View.GONE)
            rowIds.forEachIndexed { idx, viewId ->
                val session = snapshot.recentSessions.getOrNull(idx)
                if (session == null) {
                    setViewVisibility(viewId, View.GONE)
                    setContentDescription(viewId, null)
                } else {
                    setViewVisibility(viewId, View.VISIBLE)
                    val title = session.title.ifBlank { session.preview.ifBlank { session.sessionId } }
                    val prefix = if (session.isRunning) "● " else ""
                    setTextViewText(viewId, "$prefix$title")
                    setContentDescription(
                        viewId,
                        if (session.isRunning) "Open running chat: $title" else "Open chat: $title",
                    )
                    setOnClickPendingIntent(
                        viewId,
                        HyloSystemIntents.activityPendingIntent(
                            context = context,
                            requestCode = REQ_RECENTS_ROW_BASE + idx,
                            intent = HyloSystemIntents.openSessionIntent(
                                context = context,
                                machineId = session.machineId,
                                profileName = session.profileName,
                                sessionId = session.sessionId,
                                title = title,
                                model = session.model,
                            ),
                        ),
                    )
                }
            }
        }
    }

    fun selectTeammatesForWidget(snapshot: WidgetSnapshot): List<AgentProfileEntity> = snapshot.profiles
        .filterNot { it.isHidden }
        .sortedWith(
            compareBy<AgentProfileEntity>(
                { !it.isPinned },
                { it.profileName != snapshot.activeProfileName },
                { it.canonicalSessionId.isNullOrBlank() },
                { it.displayLabel().lowercase(Locale.ROOT) },
            ),
        )
        .take(MAX_TEAMMATES_WIDGET_TILES)

    fun buildTeammatesWidgetViews(
        context: Context,
        snapshot: WidgetSnapshot,
    ): RemoteViews = RemoteViews(context.packageName, R.layout.widget_hylo_teammates).apply {
        val teammates = selectTeammatesForWidget(snapshot)
        val host = snapshot.hostDisplayName.ifBlank { "Hylo" }
        val subtitle = when {
            snapshot.machineId.isBlank() -> "Connect a host"
            !snapshot.isConnected && teammates.isNotEmpty() -> "$host · cached"
            !snapshot.isConnected -> "$host · offline"
            else -> host
        }
        setTextViewText(R.id.widget_teammates_title, context.getString(R.string.widget_teammates_header))
        setTextViewText(R.id.widget_teammates_subtitle, subtitle)

        val headerButtonId = R.id.widget_teammates_btn_chats
        val empty = teammates.isEmpty()
        setTextViewText(
            headerButtonId,
            context.getString(
                if (empty) R.string.widget_teammates_open_hylo else R.string.widget_teammates_chats,
            ),
        )
        setContentDescription(
            headerButtonId,
            if (empty) "Open Hylo Agents" else "Open Chats",
        )
        setOnClickPendingIntent(
            headerButtonId,
            HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_TEAMMATE_HEADER,
                intent = HyloSystemIntents.openDestinationIntent(
                    context,
                    if (empty) TopLevelDestination.AGENTS else TopLevelDestination.CHATS,
                ),
            ),
        )

        val tileIds = intArrayOf(
            R.id.widget_teammates_tile_1,
            R.id.widget_teammates_tile_2,
            R.id.widget_teammates_tile_3,
            R.id.widget_teammates_tile_4,
        )
        val dotIds = intArrayOf(
            R.id.widget_teammates_dot_1,
            R.id.widget_teammates_dot_2,
            R.id.widget_teammates_dot_3,
            R.id.widget_teammates_dot_4,
        )
        val nameIds = intArrayOf(
            R.id.widget_teammates_name_1,
            R.id.widget_teammates_name_2,
            R.id.widget_teammates_name_3,
            R.id.widget_teammates_name_4,
        )
        val badgeIds = intArrayOf(
            R.id.widget_teammates_badge_1,
            R.id.widget_teammates_badge_2,
            R.id.widget_teammates_badge_3,
            R.id.widget_teammates_badge_4,
        )

        if (empty) {
            setViewVisibility(R.id.widget_teammates_empty, View.VISIBLE)
            setViewVisibility(R.id.widget_teammates_row_1, View.GONE)
            setViewVisibility(R.id.widget_teammates_row_2, View.GONE)
        } else {
            setViewVisibility(R.id.widget_teammates_empty, View.GONE)
            setViewVisibility(R.id.widget_teammates_row_1, View.VISIBLE)
            setViewVisibility(
                R.id.widget_teammates_row_2,
                if (teammates.size > 2) View.VISIBLE else View.GONE,
            )
            tileIds.forEachIndexed { idx, tileId ->
                val profile = teammates.getOrNull(idx)
                if (profile == null) {
                    val keepSymmetricSlot = (teammates.size == 1 && idx == 1) ||
                        (teammates.size == 3 && idx == 3)
                    setViewVisibility(tileId, if (keepSymmetricSlot) View.INVISIBLE else View.GONE)
                    setContentDescription(tileId, null)
                } else {
                    setViewVisibility(tileId, View.VISIBLE)
                    val label = profile.displayLabel()
                    setTextViewText(nameIds[idx], label)
                    val running = profile.profileName in snapshot.runningProfiles
                    setViewVisibility(dotIds[idx], if (running) View.VISIBLE else View.GONE)
                    setContentDescription(dotIds[idx], if (running) "Running" else "")

                    val pendingAttention = snapshot.pendingAttentionByProfile[profile.profileName] ?: 0
                    val unread = snapshot.unreadByProfile[profile.profileName] ?: 0
                    val total = pendingAttention + unread
                    val badgeDesc = when {
                        pendingAttention > 0 && unread > 0 ->
                            "$pendingAttention pending ${if (pendingAttention == 1) "approval" else "approvals"}, $unread unread"
                        pendingAttention > 0 ->
                            "$pendingAttention pending ${if (pendingAttention == 1) "approval" else "approvals"}"
                        unread > 0 ->
                            "$unread unread ${if (unread == 1) "message" else "messages"}"
                        else -> ""
                    }
                    if (total > 0) {
                        setViewVisibility(badgeIds[idx], View.VISIBLE)
                        setTextViewText(badgeIds[idx], if (total > 9) "9+" else total.toString())
                        setContentDescription(badgeIds[idx], badgeDesc)
                        if (pendingAttention > 0) {
                            setInt(badgeIds[idx], "setBackgroundResource", R.drawable.widget_m3e_error_pill)
                            setTextColor(badgeIds[idx], ContextCompat.getColor(context, R.color.widget_on_error))
                        } else {
                            setInt(badgeIds[idx], "setBackgroundResource", R.drawable.widget_m3e_primary_pill)
                            setTextColor(badgeIds[idx], ContextCompat.getColor(context, R.color.widget_on_primary))
                        }
                    } else {
                        setViewVisibility(badgeIds[idx], View.GONE)
                        setContentDescription(badgeIds[idx], null)
                    }

                    val tileDescription = buildString {
                        append("Open teammate ")
                        append(label)
                        if (running) append(", running")
                        if (badgeDesc.isNotEmpty()) {
                            append(", ")
                            append(badgeDesc)
                        }
                    }
                    setContentDescription(tileId, tileDescription)

                    setOnClickPendingIntent(
                        tileId,
                        HyloSystemIntents.activityPendingIntent(
                            context = context,
                            requestCode = REQ_TEAMMATE_TILE_BASE + idx,
                            intent = HyloSystemIntents.openTeammateIntent(
                                context = context,
                                machineId = snapshot.machineId,
                                profileName = profile.profileName,
                                canonicalSessionId = profile.canonicalSessionId,
                            ),
                        ),
                    )
                }
            }
        }
    }

    fun buildLivingBriefWidgetViews(
        context: Context,
        snapshot: WidgetSnapshot,
        minHeightDp: Int? = null,
    ): RemoteViews = RemoteViews(context.packageName, R.layout.widget_hylo_living_brief).apply {
        val brief = snapshot.livingBrief
        val kpiRowId = R.id.widget_brief_kpi_row
        val kpiCardIds = intArrayOf(
            R.id.widget_brief_kpi_1,
            R.id.widget_brief_kpi_2,
            R.id.widget_brief_kpi_3,
        )
        val kpiValueIds = intArrayOf(
            R.id.widget_brief_kpi_value_1,
            R.id.widget_brief_kpi_value_2,
            R.id.widget_brief_kpi_value_3,
        )
        val kpiLabelIds = intArrayOf(
            R.id.widget_brief_kpi_label_1,
            R.id.widget_brief_kpi_label_2,
            R.id.widget_brief_kpi_label_3,
        )
        val kpiChangeIds = intArrayOf(
            R.id.widget_brief_kpi_change_1,
            R.id.widget_brief_kpi_change_2,
            R.id.widget_brief_kpi_change_3,
        )
        val lineIds = intArrayOf(
            R.id.widget_brief_line_1,
            R.id.widget_brief_line_2,
            R.id.widget_brief_line_3,
        )

        if (brief == null) {
            val subtitle = if (snapshot.machineId.isBlank()) {
                "Connect a host"
            } else {
                "@${snapshot.activeProfileName}"
            }
            setTextViewText(R.id.widget_brief_title, "Living Brief")
            setTextViewText(R.id.widget_brief_subtitle, subtitle)
            setTextViewText(R.id.widget_brief_btn_open, context.getString(R.string.widget_living_brief_chats))
            setContentDescription(R.id.widget_brief_root, "Living Brief, no board pinned. Open Chats")
            setContentDescription(R.id.widget_brief_header, "Living Brief, $subtitle")
            setContentDescription(R.id.widget_brief_btn_open, "Open Chats")
            val chatsPendingIntent = HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_LIVING_BRIEF_BODY,
                intent = HyloSystemIntents.openDestinationIntent(context, TopLevelDestination.CHATS),
            )
            setOnClickPendingIntent(R.id.widget_brief_root, chatsPendingIntent)
            setOnClickPendingIntent(R.id.widget_brief_header, chatsPendingIntent)
            setOnClickPendingIntent(R.id.widget_brief_btn_open, chatsPendingIntent)
            setViewVisibility(R.id.widget_brief_empty_title, View.VISIBLE)
            setViewVisibility(R.id.widget_brief_empty_body, View.VISIBLE)
            setViewVisibility(kpiRowId, View.GONE)
            lineIds.forEach {
                setViewVisibility(it, View.GONE)
                setContentDescription(it, null)
            }
        } else {
            val age = relativeAge(brief.updatedAtEpochMs)
            val subtitle = buildString {
                append("@${brief.profileName} · $age")
                if (!snapshot.isConnected) append(" · cached")
            }
            setTextViewText(R.id.widget_brief_title, brief.title)
            setTextViewText(R.id.widget_brief_subtitle, subtitle)
            setTextViewText(R.id.widget_brief_btn_open, context.getString(R.string.widget_living_brief_open))
            setContentDescription(R.id.widget_brief_root, "Open Living Brief: ${brief.title}")
            setContentDescription(R.id.widget_brief_header, "Living Brief: ${brief.title}, $subtitle")
            setContentDescription(R.id.widget_brief_btn_open, "Open Living Brief: ${brief.title}")
            val openBoardIntent = HyloSystemIntents.openBoardIntent(
                context = context,
                machineId = snapshot.machineId,
                profileName = brief.profileName,
                blockId = brief.blockId,
                isTodayBoard = brief.isTodayBoard,
            )
            val boardPendingIntent = HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_LIVING_BRIEF_BODY,
                intent = openBoardIntent,
            )
            val actionPendingIntent = HyloSystemIntents.activityPendingIntent(
                context = context,
                requestCode = REQ_LIVING_BRIEF_ACTION,
                intent = openBoardIntent,
            )
            setOnClickPendingIntent(R.id.widget_brief_root, boardPendingIntent)
            setOnClickPendingIntent(R.id.widget_brief_header, boardPendingIntent)
            setOnClickPendingIntent(R.id.widget_brief_btn_open, actionPendingIntent)
            setViewVisibility(R.id.widget_brief_empty_title, View.GONE)
            setViewVisibility(R.id.widget_brief_empty_body, View.GONE)

            if (brief.kpis.isEmpty()) {
                setViewVisibility(kpiRowId, View.GONE)
            } else {
                setViewVisibility(kpiRowId, View.VISIBLE)
                kpiCardIds.forEachIndexed { idx, cardId ->
                    val kpi = brief.kpis.getOrNull(idx)
                    if (kpi == null) {
                        setViewVisibility(cardId, View.GONE)
                        setContentDescription(cardId, null)
                    } else {
                        setViewVisibility(cardId, View.VISIBLE)
                        val formattedVal = kpi.formattedValue()
                        setTextViewText(kpiValueIds[idx], formattedVal)
                        setTextViewText(kpiLabelIds[idx], kpi.label)
                        val change = kpi.change?.takeIf { it.isNotBlank() }
                        if (change != null) {
                            setViewVisibility(kpiChangeIds[idx], View.VISIBLE)
                            setTextViewText(kpiChangeIds[idx], change)
                        } else {
                            setViewVisibility(kpiChangeIds[idx], View.GONE)
                        }
                        val kpiDesc = buildString {
                            append(kpi.label)
                            append(": ")
                            append(formattedVal)
                            if (change != null) {
                                append(", ")
                                append(change)
                            }
                        }
                        setContentDescription(cardId, kpiDesc)
                    }
                }
            }

            val maxLinesForHeight = when {
                minHeightDp == null -> LivingBriefWidgetSnapshot.MAX_LINES
                minHeightDp < 195 && brief.kpis.isNotEmpty() -> 1
                minHeightDp < 195 -> 2
                minHeightDp < 215 && brief.kpis.isNotEmpty() -> 2
                else -> LivingBriefWidgetSnapshot.MAX_LINES
            }
            val onSurface = ContextCompat.getColor(context, R.color.widget_on_surface)
            val onSurfaceVariant = ContextCompat.getColor(context, R.color.widget_on_surface_variant)
            lineIds.forEachIndexed { idx, lineId ->
                val line = if (idx < maxLinesForHeight) brief.lines.getOrNull(idx) else null
                if (line == null) {
                    setViewVisibility(lineId, View.GONE)
                    setContentDescription(lineId, null)
                } else {
                    setViewVisibility(lineId, View.VISIBLE)
                    val prefix = when (line.checked) {
                        true -> "☑ "
                        false -> "☐ "
                        null -> "• "
                    }
                    setTextViewText(lineId, prefix + line.text)
                    setContentDescription(
                        lineId,
                        when (line.checked) {
                            true -> "Completed: ${line.text}"
                            false -> "Not completed: ${line.text}"
                            null -> line.text
                        },
                    )
                    setTextColor(lineId, if (line.checked == true) onSurfaceVariant else onSurface)
                }
            }
        }
    }

    private fun relativeAge(updatedAtEpochMs: Long): String {
        if (updatedAtEpochMs <= 0L) return "just now"
        val deltaMs = (System.currentTimeMillis() - updatedAtEpochMs).coerceAtLeast(0L)
        val minutes = deltaMs / 60_000L
        return when {
            minutes < 1L -> "just now"
            minutes < 60L -> "${minutes}m ago"
            minutes < 24L * 60L -> "${minutes / 60L}h ago"
            else -> "${minutes / (24L * 60L)}d ago"
        }
    }

    fun requestPinQuickWidget(context: Context): Boolean =
        requestPinWidget(context, HyloQuickLauncherWidgetProvider::class.java)

    fun requestPinRecentChatsWidget(context: Context): Boolean =
        requestPinWidget(context, HyloRecentChatsWidgetProvider::class.java)

    fun requestPinTeammatesWidget(context: Context): Boolean =
        requestPinWidget(context, HyloTeammatesWidgetProvider::class.java)

    fun requestPinLivingBriefWidget(context: Context): Boolean =
        requestPinWidget(context, HyloLivingBriefWidgetProvider::class.java)

    private fun requestPinWidget(context: Context, providerClass: Class<*>): Boolean {
        val manager = AppWidgetManager.getInstance(context) ?: return false
        if (!manager.isRequestPinAppWidgetSupported) return false
        val provider = ComponentName(context, providerClass)
        return manager.requestPinAppWidget(provider, null, null)
    }

    internal const val MAX_TEAMMATES_WIDGET_TILES: Int = 4

    internal const val REQ_QUICK_NEW_CHAT = 5501
    internal const val REQ_QUICK_AGENTS = 5502
    internal const val REQ_QUICK_ROUTINES = 5503
    internal const val REQ_QUICK_HOST = 5504
    internal const val REQ_RECENTS_NEW_CHAT = 5505
    internal const val REQ_RECENTS_ROW_BASE = 5510
    internal const val REQ_TEAMMATE_TILE_BASE = 5600
    internal const val REQ_TEAMMATE_HEADER = 5610
    internal const val REQ_LIVING_BRIEF_BODY = 5620
    internal const val REQ_LIVING_BRIEF_HEADER = 5621
    internal const val REQ_LIVING_BRIEF_ACTION = 5622
}

class HyloQuickLauncherWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val snapshot = HyloWidgetUpdater.loadSnapshot(context)
                val views = HyloWidgetUpdater.buildQuickLauncherViews(context, snapshot)
                appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class HyloRecentChatsWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val snapshot = HyloWidgetUpdater.loadSnapshot(context)
                val views = HyloWidgetUpdater.buildRecentChatsViews(context, snapshot)
                appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class HyloTeammatesWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val snapshot = HyloWidgetUpdater.loadSnapshot(context)
                val views = HyloWidgetUpdater.buildTeammatesWidgetViews(context, snapshot)
                appWidgetIds.forEach { id -> appWidgetManager.updateAppWidget(id, views) }
            } finally {
                pendingResult.finish()
            }
        }
    }
}

class HyloLivingBriefWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val snapshot = HyloWidgetUpdater.loadSnapshot(context)
                appWidgetIds.forEach { id ->
                    val minHeightDp = appWidgetManager.getAppWidgetOptions(id)
                        ?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                        ?.takeIf { it > 0 }
                    val views = HyloWidgetUpdater.buildLivingBriefWidgetViews(context, snapshot, minHeightDp = minHeightDp)
                    appWidgetManager.updateAppWidget(id, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle?,
    ) {
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val snapshot = HyloWidgetUpdater.loadSnapshot(context)
                val minHeightDp = newOptions
                    ?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
                    ?.takeIf { it > 0 }
                val views = HyloWidgetUpdater.buildLivingBriefWidgetViews(context, snapshot, minHeightDp = minHeightDp)
                appWidgetManager.updateAppWidget(appWidgetId, views)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
