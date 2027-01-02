package app.pixelmark.hylo.core.database.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import app.pixelmark.hylo.core.protocol.HyloJson
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

@Serializable
enum class PaletteSourceMode {
    AGENT_SEED,
    DYNAMIC_WALLPAPER,
    HYLO_SIGNATURE,
}

@Serializable
enum class AppExperienceMode {
    CLASSIC,
    BOT_FIRST,
}

@Serializable
enum class ChatStyle {
    STANDARD,
    BUBBLES,
}

@Serializable
enum class InboxSortOrder(val label: String) {
    NEWEST("Newest"),
    OLDEST("Oldest"),
}

@Serializable
enum class ReadingFontFamily(val label: String) {
    SANS("Sans"),
    SERIF("Serif"),
    SYSTEM("System"),
}

@Serializable
enum class ReadingLineSpacing(
    val label: String,
    val multiplier: Float,
) {
    COMPACT("Compact", 1.40f),
    EDITORIAL("Editorial", 1.60f),
    AIRY("Airy", 1.80f),
}

@Serializable
enum class ReadingParagraphSpacing(
    val label: String,
    val em: Float,
) {
    TIGHT("Tight", 0.65f),
    BALANCED("Balanced", 0.95f),
    GENEROUS("Generous", 1.25f),
}

@Serializable
data class ChatReadingTypography(
    val fontFamily: ReadingFontFamily = ReadingFontFamily.SANS,
    val textScalePercent: Int = 100,
    val lineSpacing: ReadingLineSpacing = ReadingLineSpacing.EDITORIAL,
    val paragraphSpacing: ReadingParagraphSpacing = ReadingParagraphSpacing.BALANCED,
    val codeScalePercent: Int = 100,
    val wrapCodeLines: Boolean = false,
    val wideTextSpacing: Boolean = false,
) {
    val isDefault: Boolean
        get() = fontFamily == ReadingFontFamily.SANS &&
            clampTextScale(textScalePercent) == 100 &&
            lineSpacing == ReadingLineSpacing.EDITORIAL &&
            paragraphSpacing == ReadingParagraphSpacing.BALANCED &&
            clampCodeScale(codeScalePercent) == 100 &&
            !wrapCodeLines &&
            !wideTextSpacing

    companion object {
        const val MIN_TEXT_SCALE_PERCENT: Int = 85
        const val MAX_TEXT_SCALE_PERCENT: Int = 135
        const val MIN_CODE_SCALE_PERCENT: Int = 85
        const val MAX_CODE_SCALE_PERCENT: Int = 115
        val DEFAULT: ChatReadingTypography = ChatReadingTypography()

        fun clampTextScale(percent: Int): Int =
            percent.coerceIn(MIN_TEXT_SCALE_PERCENT, MAX_TEXT_SCALE_PERCENT)

        fun clampCodeScale(percent: Int): Int =
            percent.coerceIn(MIN_CODE_SCALE_PERCENT, MAX_CODE_SCALE_PERCENT)
    }
}

@Serializable
enum class RoutineNotificationMode {
    /** Disable all routine run completion & failure alerts. */
    OFF,

    /** Silent by default — only routines explicitly enabled (or set to Failures only) notify. */
    SELECTED_ONLY,

    /** Notify on failures for all routines (unless muted), plus completions for routines set to Always. */
    FAILURES_ONLY,

    /** Notify on every finished or failed routine run unless explicitly set to Silent. */
    ALL,
}

@Serializable
enum class RoutineAlertOverride {
    ALWAYS,
    FAILURES_ONLY,
    SILENT,
}

object RoutineNotificationKey {
    fun cron(profile: String, jobId: String): String =
        "cron:${normalizeProfile(profile)}:${jobId.trim()}"

    fun trigger(profile: String, triggerId: String): String =
        "trigger:${normalizeProfile(profile)}:${triggerId.trim()}"

    fun normalizeProfile(profile: String): String =
        profile.trim().lowercase().ifBlank { "default" }
}

@Serializable
data class ChatDisplayOverrides(
    val showToolCalls: Boolean? = null,
    val showThinking: Boolean? = null,
    val foldFinishedTurns: Boolean? = null,
    val showLinkPreviews: Boolean? = null,
    val showMemoryUpdates: Boolean? = null,
) {
    val hasAnyOverride: Boolean
        get() = showToolCalls != null ||
            showThinking != null ||
            foldFinishedTurns != null ||
            showLinkPreviews != null ||
            showMemoryUpdates != null
}

data class EffectiveChatDisplaySettings(
    val showToolCalls: Boolean = true,
    val showThinking: Boolean = true,
    val foldFinishedTurns: Boolean = true,
    val showLinkPreviews: Boolean = true,
    val showMemoryUpdates: Boolean = false,
    val hasCustomOverrides: Boolean = false,
)

@Serializable
data class LastActiveSessionRecord(
    val machineId: String,
    val profileName: String,
    val sessionId: String,
    val title: String = "",
    val model: String = "",
    val updatedAtEpochMs: Long = 0L,
)

data class UserProfile(
    val displayName: String? = null,
    val avatarFilePath: String? = null,
) {
    val resolvedDisplayName: String
        get() = normalizeDisplayName(displayName) ?: DEFAULT_DISPLAY_NAME

    val hasCustomDisplayName: Boolean
        get() = normalizeDisplayName(displayName) != null

    val hasCustomAvatar: Boolean
        get() = !avatarFilePath.isNullOrBlank()

    companion object {
        const val DEFAULT_DISPLAY_NAME: String = "You"
        const val MAX_DISPLAY_NAME_LENGTH: Int = 40
        val DEFAULT: UserProfile = UserProfile()

        fun normalizeDisplayName(raw: String?): String? {
            val collapsed = raw
                ?.replace(Regex("""[\r\n\t]+"""), " ")
                ?.trim()
                ?.take(MAX_DISPLAY_NAME_LENGTH)
                ?.trim()
            return collapsed?.takeIf { it.isNotEmpty() }
        }
    }
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val paletteSource: PaletteSourceMode = PaletteSourceMode.AGENT_SEED,
    val amoledDark: Boolean = false,
    val calmerMotion: Boolean = false,
    val linkPreviewsEnabled: Boolean = true,
    val cronNotificationsEnabled: Boolean = true,
    val chatRepliesNotificationsEnabled: Boolean = true,
    val chatApprovalsNotificationsEnabled: Boolean = true,
    val chatBubblesEnabled: Boolean = false,
    val routineNotificationMode: RoutineNotificationMode = RoutineNotificationMode.SELECTED_ONLY,
    val routineApprovalsNotificationsEnabled: Boolean = true,
    val routineAlertOverrides: Map<String, RoutineAlertOverride> = emptyMap(),
    val appMode: AppExperienceMode = AppExperienceMode.CLASSIC,
    val chatStyle: ChatStyle = ChatStyle.STANDARD,
    val dismissKeyboardOnSend: Boolean = true,
    val showWorkspaceLocationInHeader: Boolean = true,
    val streamReplies: Boolean = true,
    val defaultShowToolCalls: Boolean = true,
    val defaultShowThinking: Boolean = true,
    val defaultFoldFinishedTurns: Boolean = true,
    val defaultShowMemoryUpdates: Boolean = false,
    val openLinksInApp: Boolean = true,
    val showRoomActivityEmoji: Boolean = true,
    val resumeLastChatEnabled: Boolean = true,
    val lastActiveSession: LastActiveSessionRecord? = null,
    val readingTypography: ChatReadingTypography = ChatReadingTypography.DEFAULT,
    val chatDisplayOverrides: Map<String, ChatDisplayOverrides> = emptyMap(),
    val pinnedTodayBoardId: String? = null,
    val pinnedTodayBoardProfile: String? = null,
    val cachedLivingBriefJson: String? = null,
    val keepTeammateAlertsLiveEnabled: Boolean = false,
    val backgroundPeriodicSyncEnabled: Boolean = true,
    val starredModels: List<String> = emptyList(),
    val ttsSpeechRate: Float = 1.0f,
    val ttsVoiceName: String? = null,
    val ttsAutoStopOnDictation: Boolean = true,
    val postConnectionPermissionPromptPending: Boolean = false,
    val postConnectionPermissionPromptDismissed: Boolean = false,
    val userProfile: UserProfile = UserProfile.DEFAULT,
    val isDemoModeActive: Boolean = false,
    val inboxGroupByJob: Boolean = true,
    val inboxSortOrder: InboxSortOrder = InboxSortOrder.NEWEST,
    val showInboxTabInNav: Boolean = true,
    val showConversationMinimap: Boolean = true,
) {
    fun resolveChatDisplay(sessionKey: String?): EffectiveChatDisplaySettings {
        val ov = sessionKey?.let { chatDisplayOverrides[it] }
        return EffectiveChatDisplaySettings(
            showToolCalls = ov?.showToolCalls ?: defaultShowToolCalls,
            showThinking = ov?.showThinking ?: defaultShowThinking,
            foldFinishedTurns = ov?.foldFinishedTurns ?: defaultFoldFinishedTurns,
            showLinkPreviews = ov?.showLinkPreviews ?: linkPreviewsEnabled,
            showMemoryUpdates = ov?.showMemoryUpdates ?: defaultShowMemoryUpdates,
            hasCustomOverrides = ov?.hasAnyOverride == true,
        )
    }

    fun routineAlertOverrideFor(routineKey: String?): RoutineAlertOverride? {
        val key = routineKey?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return routineAlertOverrides[key]
    }

    /**
     * Resolves whether a finished or failed routine/trigger run should post a notification.
     *
     * Rules:
     * - [RoutineNotificationMode.OFF] suppresses all routine run notifications.
     * - Per-routine overrides take precedence over the global default mode:
     *   - [RoutineAlertOverride.SILENT] -> never notify
     *   - [RoutineAlertOverride.ALWAYS] -> notify on completion and failure
     *   - [RoutineAlertOverride.FAILURES_ONLY] -> notify only on failure
     * - Without an override, inherits [routineNotificationMode]:
     *   - [RoutineNotificationMode.SELECTED_ONLY] -> silent by default
     *   - [RoutineNotificationMode.FAILURES_ONLY] -> notify on failure
     *   - [RoutineNotificationMode.ALL] -> notify on completion and failure
     */
    fun shouldNotifyRoutine(
        routineKey: String?,
        isFailure: Boolean,
    ): Boolean {
        if (routineNotificationMode == RoutineNotificationMode.OFF) return false
        return when (routineAlertOverrideFor(routineKey)) {
            RoutineAlertOverride.SILENT -> false
            RoutineAlertOverride.ALWAYS -> true
            RoutineAlertOverride.FAILURES_ONLY -> isFailure
            null -> when (routineNotificationMode) {
                RoutineNotificationMode.OFF -> false
                RoutineNotificationMode.SELECTED_ONLY -> false
                RoutineNotificationMode.FAILURES_ONLY -> isFailure
                RoutineNotificationMode.ALL -> true
            }
        }
    }

    /**
     * Effective alert behavior for a specific routine when displaying badges in the UI.
     */
    fun effectiveRoutineBehavior(routineKey: String?): RoutineAlertOverride {
        if (routineNotificationMode == RoutineNotificationMode.OFF) return RoutineAlertOverride.SILENT
        return routineAlertOverrideFor(routineKey) ?: when (routineNotificationMode) {
            RoutineNotificationMode.OFF,
            RoutineNotificationMode.SELECTED_ONLY,
            -> RoutineAlertOverride.SILENT
            RoutineNotificationMode.FAILURES_ONLY -> RoutineAlertOverride.FAILURES_ONLY
            RoutineNotificationMode.ALL -> RoutineAlertOverride.ALWAYS
        }
    }
}

/**
 * Portable subset of [UserPreferences] safe for cross-device encrypted backups.
 * Explicitly excludes device-local or ephemeral fields (`userProfile.avatarFilePath`,
 * `lastActiveSession`, `cachedLivingBriefJson`, permission prompt flags, and `isDemoModeActive`).
 */
@Serializable
data class PortableUserPreferences(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val paletteSource: PaletteSourceMode = PaletteSourceMode.AGENT_SEED,
    val amoledDark: Boolean = false,
    val calmerMotion: Boolean = false,
    val linkPreviewsEnabled: Boolean = true,
    val chatRepliesNotificationsEnabled: Boolean = true,
    val chatApprovalsNotificationsEnabled: Boolean = true,
    val chatBubblesEnabled: Boolean = false,
    val routineNotificationMode: RoutineNotificationMode = RoutineNotificationMode.SELECTED_ONLY,
    val routineApprovalsNotificationsEnabled: Boolean = true,
    val routineAlertOverrides: Map<String, RoutineAlertOverride> = emptyMap(),
    val appMode: AppExperienceMode = AppExperienceMode.CLASSIC,
    val chatStyle: ChatStyle = ChatStyle.STANDARD,
    val dismissKeyboardOnSend: Boolean = true,
    val showWorkspaceLocationInHeader: Boolean = true,
    val streamReplies: Boolean = true,
    val defaultShowToolCalls: Boolean = true,
    val defaultShowThinking: Boolean = true,
    val defaultFoldFinishedTurns: Boolean = true,
    val defaultShowMemoryUpdates: Boolean = false,
    val openLinksInApp: Boolean = true,
    val showRoomActivityEmoji: Boolean = true,
    val resumeLastChatEnabled: Boolean = true,
    val readingTypography: ChatReadingTypography = ChatReadingTypography.DEFAULT,
    val chatDisplayOverrides: Map<String, ChatDisplayOverrides> = emptyMap(),
    val pinnedTodayBoardId: String? = null,
    val pinnedTodayBoardProfile: String? = null,
    val keepTeammateAlertsLiveEnabled: Boolean = false,
    val backgroundPeriodicSyncEnabled: Boolean = true,
    val starredModels: List<String> = emptyList(),
    val ttsSpeechRate: Float = 1.0f,
    val ttsVoiceName: String? = null,
    val ttsAutoStopOnDictation: Boolean = true,
    val userDisplayName: String? = null,
    val inboxGroupByJob: Boolean = true,
    val inboxSortOrder: InboxSortOrder = InboxSortOrder.NEWEST,
    val showInboxTabInNav: Boolean = true,
    val showConversationMinimap: Boolean = true,
)

fun UserPreferences.toPortable(): PortableUserPreferences = PortableUserPreferences(
    themeMode = themeMode,
    paletteSource = paletteSource,
    amoledDark = amoledDark,
    calmerMotion = calmerMotion,
    linkPreviewsEnabled = linkPreviewsEnabled,
    chatRepliesNotificationsEnabled = chatRepliesNotificationsEnabled,
    chatApprovalsNotificationsEnabled = chatApprovalsNotificationsEnabled,
    chatBubblesEnabled = chatBubblesEnabled,
    routineNotificationMode = routineNotificationMode,
    routineApprovalsNotificationsEnabled = routineApprovalsNotificationsEnabled,
    routineAlertOverrides = routineAlertOverrides,
    appMode = appMode,
    chatStyle = chatStyle,
    dismissKeyboardOnSend = dismissKeyboardOnSend,
    showWorkspaceLocationInHeader = showWorkspaceLocationInHeader,
    streamReplies = streamReplies,
    defaultShowToolCalls = defaultShowToolCalls,
    defaultShowThinking = defaultShowThinking,
    defaultFoldFinishedTurns = defaultFoldFinishedTurns,
    defaultShowMemoryUpdates = defaultShowMemoryUpdates,
    openLinksInApp = openLinksInApp,
    showRoomActivityEmoji = showRoomActivityEmoji,
    resumeLastChatEnabled = resumeLastChatEnabled,
    readingTypography = readingTypography,
    chatDisplayOverrides = chatDisplayOverrides,
    pinnedTodayBoardId = pinnedTodayBoardId,
    pinnedTodayBoardProfile = pinnedTodayBoardProfile,
    keepTeammateAlertsLiveEnabled = keepTeammateAlertsLiveEnabled,
    backgroundPeriodicSyncEnabled = backgroundPeriodicSyncEnabled,
    starredModels = starredModels,
    ttsSpeechRate = ttsSpeechRate,
    ttsVoiceName = ttsVoiceName,
    ttsAutoStopOnDictation = ttsAutoStopOnDictation,
    userDisplayName = UserProfile.normalizeDisplayName(userProfile.displayName),
    inboxGroupByJob = inboxGroupByJob,
    inboxSortOrder = inboxSortOrder,
    showInboxTabInNav = showInboxTabInNav,
    showConversationMinimap = showConversationMinimap,
)

@Singleton
class HyloPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val preferences: Flow<UserPreferences> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs ->
            val themeMode = prefs[KEY_THEME_MODE]
                ?.let { raw -> ThemeMode.entries.firstOrNull { it.name == raw } }
                ?: ThemeMode.SYSTEM
            val paletteSource = prefs[KEY_PALETTE_SOURCE]
                ?.let { raw -> PaletteSourceMode.entries.firstOrNull { it.name == raw } }
                ?: PaletteSourceMode.AGENT_SEED
            val amoledDark = prefs[KEY_AMOLED_DARK] ?: false
            val calmerMotion = prefs[KEY_CALMER_MOTION] ?: false
            val linkPreviewsEnabled = prefs[KEY_LINK_PREVIEWS_ENABLED] ?: true
            val legacyCronEnabled = prefs[KEY_CRON_NOTIFICATIONS_ENABLED]
            val routineNotificationMode = prefs[KEY_ROUTINE_NOTIFICATION_MODE]
                ?.let { raw -> RoutineNotificationMode.entries.firstOrNull { it.name == raw } }
                ?: if (legacyCronEnabled == false) {
                    RoutineNotificationMode.OFF
                } else {
                    RoutineNotificationMode.SELECTED_ONLY
                }
            val cronNotificationsEnabled = routineNotificationMode != RoutineNotificationMode.OFF
            val chatRepliesNotificationsEnabled = prefs[KEY_CHAT_REPLIES_NOTIFICATIONS_ENABLED] ?: true
            val chatApprovalsNotificationsEnabled = prefs[KEY_CHAT_APPROVALS_NOTIFICATIONS_ENABLED] ?: true
            val chatBubblesEnabled = prefs[KEY_CHAT_BUBBLES_ENABLED] ?: false
            val routineApprovalsNotificationsEnabled = prefs[KEY_ROUTINE_APPROVALS_NOTIFICATIONS_ENABLED] ?: true
            val routineAlertOverrides = decodeRoutineAlertOverrides(prefs[KEY_ROUTINE_ALERT_OVERRIDES_JSON])
            val appMode = prefs[KEY_APP_MODE]
                ?.let { raw -> AppExperienceMode.entries.firstOrNull { it.name == raw } }
                ?: AppExperienceMode.CLASSIC
            val chatStyle = prefs[KEY_CHAT_STYLE]
                ?.let { raw -> ChatStyle.entries.firstOrNull { it.name == raw } }
                ?: ChatStyle.STANDARD
            val dismissKeyboardOnSend = prefs[KEY_DISMISS_KEYBOARD_ON_SEND] ?: true
            val showWorkspaceLocationInHeader = prefs[KEY_SHOW_WORKSPACE_LOCATION_HEADER] ?: true
            val streamReplies = prefs[KEY_STREAM_REPLIES] ?: true
            val defaultShowToolCalls = prefs[KEY_DEFAULT_SHOW_TOOL_CALLS] ?: true
            val defaultShowThinking = prefs[KEY_DEFAULT_SHOW_THINKING] ?: true
            val defaultFoldFinishedTurns = prefs[KEY_DEFAULT_FOLD_FINISHED_TURNS] ?: true
            val defaultShowMemoryUpdates = prefs[KEY_DEFAULT_SHOW_MEMORY_UPDATES] ?: false
            val openLinksInApp = prefs[KEY_OPEN_LINKS_IN_APP] ?: true
            val showRoomActivityEmoji = prefs[KEY_SHOW_ROOM_ACTIVITY_EMOJI] ?: true
            val resumeLastChatEnabled = prefs[KEY_RESUME_LAST_CHAT_ENABLED] ?: true
            val lastActiveSession = decodeLastActiveSession(prefs[KEY_LAST_ACTIVE_SESSION_JSON])
            val readingFontFamily = prefs[KEY_READING_FONT_FAMILY]
                ?.let { raw -> ReadingFontFamily.entries.firstOrNull { it.name == raw } }
                ?: ReadingFontFamily.SANS
            val readingTextScalePercent = ChatReadingTypography.clampTextScale(
                prefs[KEY_READING_TEXT_SCALE_PERCENT] ?: 100,
            )
            val readingLineSpacing = prefs[KEY_READING_LINE_SPACING]
                ?.let { raw -> ReadingLineSpacing.entries.firstOrNull { it.name == raw } }
                ?: ReadingLineSpacing.EDITORIAL
            val readingParagraphSpacing = prefs[KEY_READING_PARAGRAPH_SPACING]
                ?.let { raw -> ReadingParagraphSpacing.entries.firstOrNull { it.name == raw } }
                ?: ReadingParagraphSpacing.BALANCED
            val readingCodeScalePercent = ChatReadingTypography.clampCodeScale(
                prefs[KEY_READING_CODE_SCALE_PERCENT] ?: 100,
            )
            val readingWrapCodeLines = prefs[KEY_READING_WRAP_CODE_LINES] ?: false
            val readingWideTextSpacing = prefs[KEY_READING_WIDE_TEXT_SPACING] ?: false
            val readingTypography = ChatReadingTypography(
                fontFamily = readingFontFamily,
                textScalePercent = readingTextScalePercent,
                lineSpacing = readingLineSpacing,
                paragraphSpacing = readingParagraphSpacing,
                codeScalePercent = readingCodeScalePercent,
                wrapCodeLines = readingWrapCodeLines,
                wideTextSpacing = readingWideTextSpacing,
            )
            val chatDisplayOverrides = decodeOverrides(prefs[KEY_CHAT_DISPLAY_OVERRIDES_JSON])
            val pinnedTodayBoardId = prefs[KEY_PINNED_TODAY_BOARD_ID]?.trim()?.takeIf { it.isNotEmpty() }
            val pinnedTodayBoardProfile = prefs[KEY_PINNED_TODAY_BOARD_PROFILE]?.trim()?.takeIf { it.isNotEmpty() }
            val cachedLivingBriefJson = prefs[KEY_CACHED_LIVING_BRIEF_JSON]?.takeIf { it.isNotBlank() }
            val keepTeammateAlertsLiveEnabled = prefs[KEY_KEEP_TEAMMATE_ALERTS_LIVE_ENABLED] ?: false
            val backgroundPeriodicSyncEnabled = prefs[KEY_BACKGROUND_PERIODIC_SYNC_ENABLED] ?: true
            val starredModels = decodeStarredModels(prefs[KEY_STARRED_MODELS_JSON])
            val ttsSpeechRate = clampTtsSpeechRate(prefs[KEY_TTS_SPEECH_RATE] ?: 1.0f)
            val ttsVoiceName = prefs[KEY_TTS_VOICE_NAME]?.trim()?.takeIf { it.isNotEmpty() }
            val ttsAutoStopOnDictation = prefs[KEY_TTS_AUTO_STOP_ON_DICTATION] ?: true
            val postConnectionPermissionPromptPending =
                prefs[KEY_POST_CONNECTION_PERMISSION_PROMPT_PENDING] ?: false
            val postConnectionPermissionPromptDismissed =
                prefs[KEY_POST_CONNECTION_PERMISSION_PROMPT_DISMISSED] ?: false
            val userProfile = UserProfile(
                displayName = UserProfile.normalizeDisplayName(prefs[KEY_USER_DISPLAY_NAME]),
                avatarFilePath = prefs[KEY_USER_AVATAR_FILE_PATH]?.trim()?.takeIf { it.isNotEmpty() },
            )
            val isDemoModeActive = prefs[KEY_DEMO_MODE_ACTIVE] ?: false
            val inboxGroupByJob = prefs[KEY_INBOX_GROUP_BY_JOB] ?: true
            val inboxSortOrder = prefs[KEY_INBOX_SORT_ORDER]
                ?.let { raw -> InboxSortOrder.entries.firstOrNull { it.name == raw } }
                ?: InboxSortOrder.NEWEST
            val showInboxTabInNav = prefs[KEY_SHOW_INBOX_TAB_IN_NAV] ?: true
            val showConversationMinimap = prefs[KEY_SHOW_CONVERSATION_MINIMAP] ?: true

            UserPreferences(
                themeMode = themeMode,
                paletteSource = paletteSource,
                amoledDark = amoledDark,
                calmerMotion = calmerMotion,
                linkPreviewsEnabled = linkPreviewsEnabled,
                cronNotificationsEnabled = cronNotificationsEnabled,
                chatRepliesNotificationsEnabled = chatRepliesNotificationsEnabled,
                chatApprovalsNotificationsEnabled = chatApprovalsNotificationsEnabled,
                chatBubblesEnabled = chatBubblesEnabled,
                routineNotificationMode = routineNotificationMode,
                routineApprovalsNotificationsEnabled = routineApprovalsNotificationsEnabled,
                routineAlertOverrides = routineAlertOverrides,
                appMode = appMode,
                chatStyle = chatStyle,
                dismissKeyboardOnSend = dismissKeyboardOnSend,
                showWorkspaceLocationInHeader = showWorkspaceLocationInHeader,
                streamReplies = streamReplies,
                defaultShowToolCalls = defaultShowToolCalls,
                defaultShowThinking = defaultShowThinking,
                defaultFoldFinishedTurns = defaultFoldFinishedTurns,
                defaultShowMemoryUpdates = defaultShowMemoryUpdates,
                openLinksInApp = openLinksInApp,
                showRoomActivityEmoji = showRoomActivityEmoji,
                resumeLastChatEnabled = resumeLastChatEnabled,
                lastActiveSession = lastActiveSession,
                readingTypography = readingTypography,
                chatDisplayOverrides = chatDisplayOverrides,
                pinnedTodayBoardId = pinnedTodayBoardId,
                pinnedTodayBoardProfile = pinnedTodayBoardProfile,
                cachedLivingBriefJson = cachedLivingBriefJson,
                keepTeammateAlertsLiveEnabled = keepTeammateAlertsLiveEnabled,
                backgroundPeriodicSyncEnabled = backgroundPeriodicSyncEnabled,
                starredModels = starredModels,
                ttsSpeechRate = ttsSpeechRate,
                ttsVoiceName = ttsVoiceName,
                ttsAutoStopOnDictation = ttsAutoStopOnDictation,
                postConnectionPermissionPromptPending = postConnectionPermissionPromptPending,
                postConnectionPermissionPromptDismissed = postConnectionPermissionPromptDismissed,
                userProfile = userProfile,
                isDemoModeActive = isDemoModeActive,
                inboxGroupByJob = inboxGroupByJob,
                inboxSortOrder = inboxSortOrder,
                showInboxTabInNav = showInboxTabInNav,
                showConversationMinimap = showConversationMinimap,
            )
        }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = mode.name
        }
    }

    suspend fun setPaletteSource(source: PaletteSourceMode) {
        dataStore.edit { prefs ->
            prefs[KEY_PALETTE_SOURCE] = source.name
        }
    }

    suspend fun setAmoledDark(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_AMOLED_DARK] = enabled
        }
    }

    suspend fun setCalmerMotion(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_CALMER_MOTION] = enabled
        }
    }

    suspend fun setLinkPreviewsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_LINK_PREVIEWS_ENABLED] = enabled
        }
    }

    suspend fun setCronNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_CRON_NOTIFICATIONS_ENABLED] = enabled
            prefs[KEY_ROUTINE_NOTIFICATION_MODE] = if (enabled) {
                RoutineNotificationMode.SELECTED_ONLY.name
            } else {
                RoutineNotificationMode.OFF.name
            }
        }
    }

    suspend fun setChatRepliesNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_CHAT_REPLIES_NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun setChatApprovalsNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_CHAT_APPROVALS_NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun setChatBubblesEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_CHAT_BUBBLES_ENABLED] = enabled
        }
    }

    suspend fun setRoutineNotificationMode(mode: RoutineNotificationMode) {
        dataStore.edit { prefs ->
            prefs[KEY_ROUTINE_NOTIFICATION_MODE] = mode.name
            prefs[KEY_CRON_NOTIFICATIONS_ENABLED] = mode != RoutineNotificationMode.OFF
        }
    }

    suspend fun setRoutineApprovalsNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_ROUTINE_APPROVALS_NOTIFICATIONS_ENABLED] = enabled
        }
    }

    suspend fun setRoutineAlertOverride(
        routineKey: String,
        override: RoutineAlertOverride?,
    ) {
        val trimmed = routineKey.trim()
        if (trimmed.isEmpty()) return
        dataStore.edit { prefs ->
            val updated = LinkedHashMap(decodeRoutineAlertOverrides(prefs[KEY_ROUTINE_ALERT_OVERRIDES_JSON]))
            updated.remove(trimmed)
            if (override != null) {
                updated[trimmed] = override
            }
            while (updated.size > MAX_ROUTINE_ALERT_OVERRIDE_ENTRIES) {
                val oldestKey = updated.keys.firstOrNull() ?: break
                updated.remove(oldestKey)
            }
            if (updated.isEmpty()) {
                prefs.remove(KEY_ROUTINE_ALERT_OVERRIDES_JSON)
            } else {
                prefs[KEY_ROUTINE_ALERT_OVERRIDES_JSON] = encodeRoutineAlertOverrides(updated)
            }
        }
    }

    suspend fun clearAllRoutineAlertOverrides() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_ROUTINE_ALERT_OVERRIDES_JSON)
        }
    }

    suspend fun clearAllChatDisplayOverrides() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_CHAT_DISPLAY_OVERRIDES_JSON)
        }
    }

    suspend fun setAppMode(mode: AppExperienceMode) {
        dataStore.edit { prefs ->
            prefs[KEY_APP_MODE] = mode.name
        }
    }

    suspend fun setChatStyle(style: ChatStyle) {
        dataStore.edit { prefs ->
            prefs[KEY_CHAT_STYLE] = style.name
        }
    }

    suspend fun setDismissKeyboardOnSend(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DISMISS_KEYBOARD_ON_SEND] = enabled
        }
    }

    suspend fun setShowWorkspaceLocationInHeader(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SHOW_WORKSPACE_LOCATION_HEADER] = enabled
        }
    }

    suspend fun setStreamReplies(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_STREAM_REPLIES] = enabled
        }
    }

    suspend fun setDefaultShowToolCalls(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_SHOW_TOOL_CALLS] = enabled
        }
    }

    suspend fun setDefaultShowThinking(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_SHOW_THINKING] = enabled
        }
    }

    suspend fun setDefaultFoldFinishedTurns(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_FOLD_FINISHED_TURNS] = enabled
        }
    }

    suspend fun setDefaultShowMemoryUpdates(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_DEFAULT_SHOW_MEMORY_UPDATES] = enabled
        }
    }

    suspend fun setOpenLinksInApp(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_OPEN_LINKS_IN_APP] = enabled
        }
    }

    suspend fun setShowRoomActivityEmoji(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SHOW_ROOM_ACTIVITY_EMOJI] = enabled
        }
    }

    suspend fun setResumeLastChatEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_RESUME_LAST_CHAT_ENABLED] = enabled
        }
    }

    suspend fun setLastActiveSession(record: LastActiveSessionRecord?) {
        val clean = record?.takeIf { it.machineId.isNotBlank() && it.sessionId.isNotBlank() }?.let {
            it.copy(
                machineId = it.machineId.trim(),
                profileName = it.profileName.trim().ifBlank { "default" },
                sessionId = it.sessionId.trim(),
            )
        }
        dataStore.edit { prefs ->
            if (clean == null) {
                prefs.remove(KEY_LAST_ACTIVE_SESSION_JSON)
            } else {
                prefs[KEY_LAST_ACTIVE_SESSION_JSON] = encodeLastActiveSession(clean)
            }
        }
    }

    suspend fun clearLastActiveSession(machineId: String? = null) {
        val filterMachine = machineId?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (filterMachine == null) {
                prefs.remove(KEY_LAST_ACTIVE_SESSION_JSON)
            } else {
                val existing = decodeLastActiveSession(prefs[KEY_LAST_ACTIVE_SESSION_JSON])
                if (existing?.machineId == filterMachine) {
                    prefs.remove(KEY_LAST_ACTIVE_SESSION_JSON)
                }
            }
        }
    }

    suspend fun setReadingFontFamily(family: ReadingFontFamily) {
        dataStore.edit { prefs ->
            prefs[KEY_READING_FONT_FAMILY] = family.name
        }
    }

    suspend fun setReadingTextScalePercent(percent: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_READING_TEXT_SCALE_PERCENT] = ChatReadingTypography.clampTextScale(percent)
        }
    }

    suspend fun setReadingLineSpacing(spacing: ReadingLineSpacing) {
        dataStore.edit { prefs ->
            prefs[KEY_READING_LINE_SPACING] = spacing.name
        }
    }

    suspend fun setReadingParagraphSpacing(spacing: ReadingParagraphSpacing) {
        dataStore.edit { prefs ->
            prefs[KEY_READING_PARAGRAPH_SPACING] = spacing.name
        }
    }

    suspend fun setReadingCodeScalePercent(percent: Int) {
        dataStore.edit { prefs ->
            prefs[KEY_READING_CODE_SCALE_PERCENT] = ChatReadingTypography.clampCodeScale(percent)
        }
    }

    suspend fun setReadingWrapCodeLines(wrap: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_READING_WRAP_CODE_LINES] = wrap
        }
    }

    suspend fun setReadingWideTextSpacing(wide: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_READING_WIDE_TEXT_SPACING] = wide
        }
    }

    suspend fun resetReadingTypography() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_READING_FONT_FAMILY)
            prefs.remove(KEY_READING_TEXT_SCALE_PERCENT)
            prefs.remove(KEY_READING_LINE_SPACING)
            prefs.remove(KEY_READING_PARAGRAPH_SPACING)
            prefs.remove(KEY_READING_CODE_SCALE_PERCENT)
            prefs.remove(KEY_READING_WRAP_CODE_LINES)
            prefs.remove(KEY_READING_WIDE_TEXT_SPACING)
        }
    }

    suspend fun setChatDisplayOverrides(sessionKey: String, overrides: ChatDisplayOverrides) {
        if (sessionKey.isBlank()) return
        dataStore.edit { prefs ->
            val updated = LinkedHashMap(decodeOverrides(prefs[KEY_CHAT_DISPLAY_OVERRIDES_JSON]))
            updated.remove(sessionKey)
            if (overrides.hasAnyOverride) {
                updated[sessionKey] = overrides
            }
            while (updated.size > MAX_CHAT_DISPLAY_OVERRIDE_ENTRIES) {
                val oldestKey = updated.keys.firstOrNull() ?: break
                updated.remove(oldestKey)
            }
            if (updated.isEmpty()) {
                prefs.remove(KEY_CHAT_DISPLAY_OVERRIDES_JSON)
            } else {
                prefs[KEY_CHAT_DISPLAY_OVERRIDES_JSON] = encodeOverrides(updated)
            }
        }
    }

    suspend fun clearChatDisplayOverrides(sessionKey: String) {
        if (sessionKey.isBlank()) return
        dataStore.edit { prefs ->
            val updated = LinkedHashMap(decodeOverrides(prefs[KEY_CHAT_DISPLAY_OVERRIDES_JSON]))
            if (updated.remove(sessionKey) != null) {
                if (updated.isEmpty()) {
                    prefs.remove(KEY_CHAT_DISPLAY_OVERRIDES_JSON)
                } else {
                    prefs[KEY_CHAT_DISPLAY_OVERRIDES_JSON] = encodeOverrides(updated)
                }
            }
        }
    }

    suspend fun setPinnedTodayBoard(
        boardId: String?,
        profileName: String?,
    ) {
        val cleanId = boardId?.trim()?.takeIf { it.isNotEmpty() }
        val cleanProfile = profileName?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (cleanId == null) {
                prefs.remove(KEY_PINNED_TODAY_BOARD_ID)
                prefs.remove(KEY_PINNED_TODAY_BOARD_PROFILE)
                prefs.remove(KEY_CACHED_LIVING_BRIEF_JSON)
            } else {
                prefs[KEY_PINNED_TODAY_BOARD_ID] = cleanId
                if (cleanProfile != null) {
                    prefs[KEY_PINNED_TODAY_BOARD_PROFILE] = cleanProfile
                } else {
                    prefs.remove(KEY_PINNED_TODAY_BOARD_PROFILE)
                }
            }
        }
    }

    suspend fun clearPinnedTodayBoard() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_PINNED_TODAY_BOARD_ID)
            prefs.remove(KEY_PINNED_TODAY_BOARD_PROFILE)
            prefs.remove(KEY_CACHED_LIVING_BRIEF_JSON)
        }
    }

    suspend fun setCachedLivingBriefJson(json: String?) {
        val clean = json?.takeIf { it.isNotBlank() }
        dataStore.edit { prefs ->
            if (clean == null) {
                prefs.remove(KEY_CACHED_LIVING_BRIEF_JSON)
            } else {
                prefs[KEY_CACHED_LIVING_BRIEF_JSON] = clean
            }
        }
    }

    suspend fun clearCachedLivingBriefJson() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_CACHED_LIVING_BRIEF_JSON)
        }
    }

    suspend fun setKeepTeammateAlertsLiveEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_KEEP_TEAMMATE_ALERTS_LIVE_ENABLED] = enabled
        }
    }

    suspend fun setBackgroundPeriodicSyncEnabled(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_BACKGROUND_PERIODIC_SYNC_ENABLED] = enabled
        }
    }

    suspend fun toggleStarredModel(starKey: String) {
        val normalized = starKey.trim()
        if (normalized.isEmpty()) return
        dataStore.edit { prefs ->
            val current = decodeStarredModels(prefs[KEY_STARRED_MODELS_JSON]).toMutableList()
            if (!current.remove(normalized)) {
                current.add(0, normalized)
            }
            val bounded = current.distinct().take(MAX_STARRED_MODELS)
            prefs[KEY_STARRED_MODELS_JSON] = encodeStarredModels(bounded)
        }
    }

    suspend fun setTtsSpeechRate(rate: Float) {
        dataStore.edit { prefs ->
            prefs[KEY_TTS_SPEECH_RATE] = clampTtsSpeechRate(rate)
        }
    }

    suspend fun setTtsVoiceName(voiceName: String?) {
        val clean = voiceName?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (clean == null) {
                prefs.remove(KEY_TTS_VOICE_NAME)
            } else {
                prefs[KEY_TTS_VOICE_NAME] = clean
            }
        }
    }

    suspend fun setTtsAutoStopOnDictation(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_TTS_AUTO_STOP_ON_DICTATION] = enabled
        }
    }

    suspend fun markPostConnectionPermissionPromptPending() {
        dataStore.edit { prefs ->
            if (prefs[KEY_POST_CONNECTION_PERMISSION_PROMPT_DISMISSED] != true) {
                prefs[KEY_POST_CONNECTION_PERMISSION_PROMPT_PENDING] = true
            }
        }
    }

    suspend fun clearPostConnectionPermissionPromptPending() {
        dataStore.edit { prefs ->
            prefs[KEY_POST_CONNECTION_PERMISSION_PROMPT_PENDING] = false
        }
    }

    suspend fun setPostConnectionPermissionPromptDismissed(dismissed: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_POST_CONNECTION_PERMISSION_PROMPT_DISMISSED] = dismissed
            if (dismissed) {
                prefs[KEY_POST_CONNECTION_PERMISSION_PROMPT_PENDING] = false
            }
        }
    }

    suspend fun setUserProfile(
        displayName: String?,
        avatarFilePath: String?,
    ) {
        val cleanName = UserProfile.normalizeDisplayName(displayName)
        val cleanAvatarPath = avatarFilePath?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (cleanName == null) {
                prefs.remove(KEY_USER_DISPLAY_NAME)
            } else {
                prefs[KEY_USER_DISPLAY_NAME] = cleanName
            }
            if (cleanAvatarPath == null) {
                prefs.remove(KEY_USER_AVATAR_FILE_PATH)
            } else {
                prefs[KEY_USER_AVATAR_FILE_PATH] = cleanAvatarPath
            }
        }
    }

    suspend fun setUserDisplayName(displayName: String?) {
        val cleanName = UserProfile.normalizeDisplayName(displayName)
        dataStore.edit { prefs ->
            if (cleanName == null) {
                prefs.remove(KEY_USER_DISPLAY_NAME)
            } else {
                prefs[KEY_USER_DISPLAY_NAME] = cleanName
            }
        }
    }

    suspend fun setUserAvatarFilePath(avatarFilePath: String?) {
        val cleanAvatarPath = avatarFilePath?.trim()?.takeIf { it.isNotEmpty() }
        dataStore.edit { prefs ->
            if (cleanAvatarPath == null) {
                prefs.remove(KEY_USER_AVATAR_FILE_PATH)
            } else {
                prefs[KEY_USER_AVATAR_FILE_PATH] = cleanAvatarPath
            }
        }
    }

    suspend fun setDemoModeActive(active: Boolean) {
        dataStore.edit { prefs ->
            if (active) {
                prefs[KEY_DEMO_MODE_ACTIVE] = true
            } else {
                prefs.remove(KEY_DEMO_MODE_ACTIVE)
            }
        }
    }

    suspend fun setInboxGroupByJob(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_INBOX_GROUP_BY_JOB] = enabled
        }
    }

    suspend fun setInboxSortOrder(order: InboxSortOrder) {
        dataStore.edit { prefs ->
            prefs[KEY_INBOX_SORT_ORDER] = order.name
        }
    }

    suspend fun setShowInboxTabInNav(show: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SHOW_INBOX_TAB_IN_NAV] = show
        }
    }

    suspend fun setShowConversationMinimap(show: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_SHOW_CONVERSATION_MINIMAP] = show
        }
    }

    suspend fun restorePortablePreferences(
        portable: PortableUserPreferences,
        replace: Boolean,
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_THEME_MODE] = portable.themeMode.name
            prefs[KEY_PALETTE_SOURCE] = portable.paletteSource.name
            prefs[KEY_AMOLED_DARK] = portable.amoledDark
            prefs[KEY_CALMER_MOTION] = portable.calmerMotion
            prefs[KEY_LINK_PREVIEWS_ENABLED] = portable.linkPreviewsEnabled
            prefs[KEY_ROUTINE_NOTIFICATION_MODE] = portable.routineNotificationMode.name
            prefs[KEY_CRON_NOTIFICATIONS_ENABLED] =
                portable.routineNotificationMode != RoutineNotificationMode.OFF
            prefs[KEY_CHAT_REPLIES_NOTIFICATIONS_ENABLED] = portable.chatRepliesNotificationsEnabled
            prefs[KEY_CHAT_APPROVALS_NOTIFICATIONS_ENABLED] = portable.chatApprovalsNotificationsEnabled
            prefs[KEY_CHAT_BUBBLES_ENABLED] = portable.chatBubblesEnabled
            prefs[KEY_ROUTINE_APPROVALS_NOTIFICATIONS_ENABLED] = portable.routineApprovalsNotificationsEnabled

            val mergedRoutineOverrides = if (replace) {
                portable.routineAlertOverrides
            } else {
                decodeRoutineAlertOverrides(prefs[KEY_ROUTINE_ALERT_OVERRIDES_JSON]) +
                    portable.routineAlertOverrides
            }.entries
                .filter { it.key.isNotBlank() }
                .take(MAX_ROUTINE_ALERT_OVERRIDE_ENTRIES)
                .associate { it.key.trim() to it.value }
            if (mergedRoutineOverrides.isEmpty()) {
                prefs.remove(KEY_ROUTINE_ALERT_OVERRIDES_JSON)
            } else {
                prefs[KEY_ROUTINE_ALERT_OVERRIDES_JSON] =
                    encodeRoutineAlertOverrides(mergedRoutineOverrides)
            }

            prefs[KEY_APP_MODE] = portable.appMode.name
            prefs[KEY_CHAT_STYLE] = portable.chatStyle.name
            prefs[KEY_DISMISS_KEYBOARD_ON_SEND] = portable.dismissKeyboardOnSend
            prefs[KEY_SHOW_WORKSPACE_LOCATION_HEADER] = portable.showWorkspaceLocationInHeader
            prefs[KEY_STREAM_REPLIES] = portable.streamReplies
            prefs[KEY_DEFAULT_SHOW_TOOL_CALLS] = portable.defaultShowToolCalls
            prefs[KEY_DEFAULT_SHOW_THINKING] = portable.defaultShowThinking
            prefs[KEY_DEFAULT_FOLD_FINISHED_TURNS] = portable.defaultFoldFinishedTurns
            prefs[KEY_DEFAULT_SHOW_MEMORY_UPDATES] = portable.defaultShowMemoryUpdates
            prefs[KEY_OPEN_LINKS_IN_APP] = portable.openLinksInApp
            prefs[KEY_SHOW_ROOM_ACTIVITY_EMOJI] = portable.showRoomActivityEmoji
            prefs[KEY_RESUME_LAST_CHAT_ENABLED] = portable.resumeLastChatEnabled

            val typo = portable.readingTypography
            prefs[KEY_READING_FONT_FAMILY] = typo.fontFamily.name
            prefs[KEY_READING_TEXT_SCALE_PERCENT] =
                ChatReadingTypography.clampTextScale(typo.textScalePercent)
            prefs[KEY_READING_LINE_SPACING] = typo.lineSpacing.name
            prefs[KEY_READING_PARAGRAPH_SPACING] = typo.paragraphSpacing.name
            prefs[KEY_READING_CODE_SCALE_PERCENT] =
                ChatReadingTypography.clampCodeScale(typo.codeScalePercent)
            prefs[KEY_READING_WRAP_CODE_LINES] = typo.wrapCodeLines
            prefs[KEY_READING_WIDE_TEXT_SPACING] = typo.wideTextSpacing

            val mergedChatOverrides = if (replace) {
                portable.chatDisplayOverrides
            } else {
                decodeOverrides(prefs[KEY_CHAT_DISPLAY_OVERRIDES_JSON]) +
                    portable.chatDisplayOverrides
            }.entries
                .filter { it.key.isNotBlank() && it.value.hasAnyOverride }
                .take(MAX_CHAT_DISPLAY_OVERRIDE_ENTRIES)
                .associate { it.key.trim() to it.value }
            if (mergedChatOverrides.isEmpty()) {
                prefs.remove(KEY_CHAT_DISPLAY_OVERRIDES_JSON)
            } else {
                prefs[KEY_CHAT_DISPLAY_OVERRIDES_JSON] = encodeOverrides(mergedChatOverrides)
            }

            val cleanBoardId = portable.pinnedTodayBoardId?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanBoardId == null) {
                prefs.remove(KEY_PINNED_TODAY_BOARD_ID)
                prefs.remove(KEY_PINNED_TODAY_BOARD_PROFILE)
            } else {
                prefs[KEY_PINNED_TODAY_BOARD_ID] = cleanBoardId
                val cleanBoardProfile = portable.pinnedTodayBoardProfile?.trim()?.takeIf { it.isNotEmpty() }
                if (cleanBoardProfile == null) {
                    prefs.remove(KEY_PINNED_TODAY_BOARD_PROFILE)
                } else {
                    prefs[KEY_PINNED_TODAY_BOARD_PROFILE] = cleanBoardProfile
                }
            }

            prefs[KEY_KEEP_TEAMMATE_ALERTS_LIVE_ENABLED] = portable.keepTeammateAlertsLiveEnabled
            prefs[KEY_BACKGROUND_PERIODIC_SYNC_ENABLED] = portable.backgroundPeriodicSyncEnabled

            val mergedStarredModels = if (replace) {
                portable.starredModels
            } else {
                portable.starredModels + decodeStarredModels(prefs[KEY_STARRED_MODELS_JSON])
            }.map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(MAX_STARRED_MODELS)
            if (mergedStarredModels.isEmpty()) {
                prefs.remove(KEY_STARRED_MODELS_JSON)
            } else {
                prefs[KEY_STARRED_MODELS_JSON] = encodeStarredModels(mergedStarredModels)
            }

            prefs[KEY_TTS_SPEECH_RATE] = clampTtsSpeechRate(portable.ttsSpeechRate)
            val cleanVoice = portable.ttsVoiceName?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanVoice == null) {
                prefs.remove(KEY_TTS_VOICE_NAME)
            } else {
                prefs[KEY_TTS_VOICE_NAME] = cleanVoice
            }
            prefs[KEY_TTS_AUTO_STOP_ON_DICTATION] = portable.ttsAutoStopOnDictation

            val cleanDisplayName = UserProfile.normalizeDisplayName(portable.userDisplayName)
            if (cleanDisplayName != null) {
                prefs[KEY_USER_DISPLAY_NAME] = cleanDisplayName
            } else if (replace) {
                prefs.remove(KEY_USER_DISPLAY_NAME)
            }

            prefs[KEY_INBOX_GROUP_BY_JOB] = portable.inboxGroupByJob
            prefs[KEY_INBOX_SORT_ORDER] = portable.inboxSortOrder.name
            prefs[KEY_SHOW_INBOX_TAB_IN_NAV] = portable.showInboxTabInNav
            prefs[KEY_SHOW_CONVERSATION_MINIMAP] = portable.showConversationMinimap
        }
    }

    companion object {
        const val MIN_TTS_SPEECH_RATE: Float = 0.75f
        const val MAX_TTS_SPEECH_RATE: Float = 1.75f

        fun clampTtsSpeechRate(rate: Float): Float =
            if (rate.isNaN() || rate.isInfinite()) 1.0f else rate.coerceIn(MIN_TTS_SPEECH_RATE, MAX_TTS_SPEECH_RATE)

        private const val MAX_CHAT_DISPLAY_OVERRIDE_ENTRIES = 200
        private const val MAX_ROUTINE_ALERT_OVERRIDE_ENTRIES = 500
        private const val MAX_STARRED_MODELS = 64
        private val STARRED_MODELS_SERIALIZER = ListSerializer(String.serializer())
        private val OVERRIDES_SERIALIZER = MapSerializer(
            String.serializer(),
            ChatDisplayOverrides.serializer(),
        )
        private val ROUTINE_ALERT_OVERRIDES_SERIALIZER = MapSerializer(
            String.serializer(),
            RoutineAlertOverride.serializer(),
        )

        private val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
        private val KEY_PALETTE_SOURCE = stringPreferencesKey("palette_source")
        private val KEY_AMOLED_DARK = booleanPreferencesKey("amoled_dark")
        private val KEY_CALMER_MOTION = booleanPreferencesKey("calmer_motion")
        private val KEY_LINK_PREVIEWS_ENABLED = booleanPreferencesKey("link_previews_enabled")
        private val KEY_CRON_NOTIFICATIONS_ENABLED = booleanPreferencesKey("cron_notifications_enabled")
        private val KEY_CHAT_REPLIES_NOTIFICATIONS_ENABLED = booleanPreferencesKey("chat_replies_notifications_enabled")
        private val KEY_CHAT_APPROVALS_NOTIFICATIONS_ENABLED = booleanPreferencesKey("chat_approvals_notifications_enabled")
        private val KEY_CHAT_BUBBLES_ENABLED = booleanPreferencesKey("chat_bubbles_enabled")
        private val KEY_ROUTINE_NOTIFICATION_MODE = stringPreferencesKey("routine_notification_mode")
        private val KEY_ROUTINE_APPROVALS_NOTIFICATIONS_ENABLED = booleanPreferencesKey("routine_approvals_notifications_enabled")
        private val KEY_ROUTINE_ALERT_OVERRIDES_JSON = stringPreferencesKey("routine_alert_overrides_json")
        private val KEY_APP_MODE = stringPreferencesKey("app_mode")
        private val KEY_CHAT_STYLE = stringPreferencesKey("chat_style")
        private val KEY_DISMISS_KEYBOARD_ON_SEND = booleanPreferencesKey("dismiss_keyboard_on_send")
        private val KEY_SHOW_WORKSPACE_LOCATION_HEADER = booleanPreferencesKey("show_workspace_location_header")
        private val KEY_STREAM_REPLIES = booleanPreferencesKey("stream_replies")
        private val KEY_DEFAULT_SHOW_TOOL_CALLS = booleanPreferencesKey("default_show_tool_calls")
        private val KEY_DEFAULT_SHOW_THINKING = booleanPreferencesKey("default_show_thinking")
        private val KEY_DEFAULT_FOLD_FINISHED_TURNS = booleanPreferencesKey("default_fold_finished_turns")
        private val KEY_DEFAULT_SHOW_MEMORY_UPDATES = booleanPreferencesKey("default_show_memory_updates")
        private val KEY_OPEN_LINKS_IN_APP = booleanPreferencesKey("open_links_in_app")
        private val KEY_SHOW_ROOM_ACTIVITY_EMOJI = booleanPreferencesKey("show_room_activity_emoji")
        private val KEY_RESUME_LAST_CHAT_ENABLED = booleanPreferencesKey("resume_last_chat_enabled")
        private val KEY_LAST_ACTIVE_SESSION_JSON = stringPreferencesKey("last_active_session_json")
        private val KEY_READING_FONT_FAMILY = stringPreferencesKey("reading_font_family")
        private val KEY_READING_TEXT_SCALE_PERCENT = intPreferencesKey("reading_text_scale_percent")
        private val KEY_READING_LINE_SPACING = stringPreferencesKey("reading_line_spacing")
        private val KEY_READING_PARAGRAPH_SPACING = stringPreferencesKey("reading_paragraph_spacing")
        private val KEY_READING_CODE_SCALE_PERCENT = intPreferencesKey("reading_code_scale_percent")
        private val KEY_READING_WRAP_CODE_LINES = booleanPreferencesKey("reading_wrap_code_lines")
        private val KEY_READING_WIDE_TEXT_SPACING = booleanPreferencesKey("reading_wide_text_spacing")
        private val KEY_CHAT_DISPLAY_OVERRIDES_JSON = stringPreferencesKey("chat_display_overrides_json")
        private val KEY_PINNED_TODAY_BOARD_ID = stringPreferencesKey("pinned_today_board_id")
        private val KEY_PINNED_TODAY_BOARD_PROFILE = stringPreferencesKey("pinned_today_board_profile")
        private val KEY_CACHED_LIVING_BRIEF_JSON = stringPreferencesKey("cached_living_brief_json")
        private val KEY_KEEP_TEAMMATE_ALERTS_LIVE_ENABLED = booleanPreferencesKey("keep_teammate_alerts_live_enabled")
        private val KEY_BACKGROUND_PERIODIC_SYNC_ENABLED = booleanPreferencesKey("background_periodic_sync_enabled")
        private val KEY_STARRED_MODELS_JSON = stringPreferencesKey("starred_models_json")
        private val KEY_TTS_SPEECH_RATE = floatPreferencesKey("tts_speech_rate")
        private val KEY_TTS_VOICE_NAME = stringPreferencesKey("tts_voice_name")
        private val KEY_TTS_AUTO_STOP_ON_DICTATION = booleanPreferencesKey("tts_auto_stop_on_dictation")
        private val KEY_POST_CONNECTION_PERMISSION_PROMPT_PENDING =
            booleanPreferencesKey("post_connection_permission_prompt_pending")
        private val KEY_POST_CONNECTION_PERMISSION_PROMPT_DISMISSED =
            booleanPreferencesKey("post_connection_permission_prompt_dismissed")
        private val KEY_USER_DISPLAY_NAME = stringPreferencesKey("user_display_name")
        private val KEY_USER_AVATAR_FILE_PATH = stringPreferencesKey("user_avatar_file_path")
        private val KEY_DEMO_MODE_ACTIVE = booleanPreferencesKey("demo_mode_active")
        private val KEY_INBOX_GROUP_BY_JOB = booleanPreferencesKey("inbox_group_by_job")
        private val KEY_INBOX_SORT_ORDER = stringPreferencesKey("inbox_sort_order")
        private val KEY_SHOW_INBOX_TAB_IN_NAV = booleanPreferencesKey("show_inbox_tab_in_nav")
        private val KEY_SHOW_CONVERSATION_MINIMAP = booleanPreferencesKey("show_conversation_minimap")

        private fun decodeOverrides(raw: String?): Map<String, ChatDisplayOverrides> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                HyloJson.decodeFromString(OVERRIDES_SERIALIZER, raw)
            }.getOrDefault(emptyMap())
        }

        private fun encodeOverrides(map: Map<String, ChatDisplayOverrides>): String =
            HyloJson.encodeToString(OVERRIDES_SERIALIZER, map)

        private fun decodeRoutineAlertOverrides(raw: String?): Map<String, RoutineAlertOverride> {
            if (raw.isNullOrBlank()) return emptyMap()
            return runCatching {
                HyloJson.decodeFromString(ROUTINE_ALERT_OVERRIDES_SERIALIZER, raw)
            }.getOrDefault(emptyMap())
        }

        private fun encodeRoutineAlertOverrides(map: Map<String, RoutineAlertOverride>): String =
            HyloJson.encodeToString(ROUTINE_ALERT_OVERRIDES_SERIALIZER, map)

        private fun decodeStarredModels(raw: String?): List<String> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                HyloJson.decodeFromString(STARRED_MODELS_SERIALIZER, raw)
            }.getOrDefault(emptyList())
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()
                .take(MAX_STARRED_MODELS)
        }

        private fun encodeStarredModels(list: List<String>): String =
            HyloJson.encodeToString(STARRED_MODELS_SERIALIZER, list)

        private fun decodeLastActiveSession(raw: String?): LastActiveSessionRecord? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                HyloJson.decodeFromString(LastActiveSessionRecord.serializer(), raw)
            }.getOrNull()?.takeIf { it.machineId.isNotBlank() && it.sessionId.isNotBlank() }
        }

        private fun encodeLastActiveSession(record: LastActiveSessionRecord): String =
            HyloJson.encodeToString(LastActiveSessionRecord.serializer(), record)
    }
}
