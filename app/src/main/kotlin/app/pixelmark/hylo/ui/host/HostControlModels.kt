package app.pixelmark.hylo.ui.host

import androidx.compose.runtime.Immutable
import java.text.NumberFormat
import java.util.Locale
import kotlinx.serialization.json.JsonObject
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.core.database.prefs.ReadingFontFamily
import app.pixelmark.hylo.core.database.prefs.ReadingLineSpacing
import app.pixelmark.hylo.core.database.prefs.ReadingParagraphSpacing
import app.pixelmark.hylo.core.database.prefs.RoutineAlertOverride
import app.pixelmark.hylo.core.database.prefs.RoutineNotificationMode
import app.pixelmark.hylo.core.protocol.AnalyticsUsageResponse
import app.pixelmark.hylo.core.protocol.BackgroundActionStatusResponse
import app.pixelmark.hylo.core.protocol.BrowserSessionDescriptor
import app.pixelmark.hylo.core.protocol.ConfigIssueItem
import app.pixelmark.hylo.core.protocol.ConfigSchemaField
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.CuratorStatusResponse
import app.pixelmark.hylo.core.protocol.DelegationStatusResult
import app.pixelmark.hylo.core.protocol.EnvVarEntry
import app.pixelmark.hylo.core.protocol.EventTriggerItem
import app.pixelmark.hylo.core.protocol.FsListEntry
import app.pixelmark.hylo.core.protocol.FsReadTextResponse
import app.pixelmark.hylo.core.protocol.GitBranchEntry
import app.pixelmark.hylo.core.protocol.GitPrListItem
import app.pixelmark.hylo.core.protocol.GitReviewFileItem
import app.pixelmark.hylo.core.protocol.GitShipInfoResponse
import app.pixelmark.hylo.core.protocol.GitStatusResponse
import app.pixelmark.hylo.core.protocol.GitWorktreeEntry
import app.pixelmark.hylo.core.protocol.HermesUpdateCheckResponse
import app.pixelmark.hylo.core.protocol.LearningGraphResponse
import app.pixelmark.hylo.core.protocol.LearningNodeReadResponse
import app.pixelmark.hylo.core.protocol.MemoryStatusResponse
import app.pixelmark.hylo.core.protocol.ProcessEntry
import app.pixelmark.hylo.core.protocol.SubagentRosterSession
import app.pixelmark.hylo.core.protocol.SubagentSnapshot
import app.pixelmark.hylo.core.protocol.SubagentTailResult
import app.pixelmark.hylo.ui.common.HubNotice

enum class HostControlTab(val label: String) {
    WORKSPACE("Workspace"),
    RUNTIME("Runtime"),
    CONFIG("Config"),
    OPS("Ops"),
}

enum class WorkspaceSubMode(val label: String) {
    FILES("Files"),
    GIT("Git"),
}

enum class RuntimeSubMode(val label: String) {
    SUBAGENTS("Subagents"),
    PROCESSES("Processes"),
    MEMORY("Memory"),
    BROWSERS("Browsers"),
}

enum class ConfigSubMode(val label: String) {
    SCHEMA("Settings"),
    RAW_YAML("YAML"),
    ENV(".env Secrets"),
}

enum class OpsSubMode(val label: String) {
    ANALYTICS("Analytics"),
    LOGS("Logs"),
    MAINTENANCE("Maintenance"),
}

sealed interface NotificationSettingsAction {
    data class SetChatRepliesEnabled(val enabled: Boolean) : NotificationSettingsAction
    data class SetChatApprovalsEnabled(val enabled: Boolean) : NotificationSettingsAction
    data class SetChatBubblesEnabled(val enabled: Boolean) : NotificationSettingsAction
    data class SetRoutineNotificationMode(val mode: RoutineNotificationMode) : NotificationSettingsAction
    data class SetRoutineApprovalsEnabled(val enabled: Boolean) : NotificationSettingsAction
    data class SetRoutineAlertOverride(
        val routineKey: String,
        val override: RoutineAlertOverride?,
    ) : NotificationSettingsAction
    data object ClearAllRoutineAlertOverrides : NotificationSettingsAction
}

sealed interface SystemReliabilityAction {
    data class SetKeepTeammateAlertsLive(val enabled: Boolean) : SystemReliabilityAction
    data class SetBackgroundPeriodicSyncEnabled(val enabled: Boolean) : SystemReliabilityAction
}

sealed interface ChatSettingsAction {
    data class SetChatStyle(val style: ChatStyle) : ChatSettingsAction
    data object OpenQuickPhrases : ChatSettingsAction
    data class SetResumeLastChat(val enabled: Boolean) : ChatSettingsAction
    data class SetDismissKeyboardOnSend(val enabled: Boolean) : ChatSettingsAction
    data class SetShowWorkspaceLocationInHeader(val enabled: Boolean) : ChatSettingsAction
    data class SetStreamReplies(val enabled: Boolean) : ChatSettingsAction
    data class SetDefaultShowToolCalls(val enabled: Boolean) : ChatSettingsAction
    data class SetDefaultShowThinking(val enabled: Boolean) : ChatSettingsAction
    data class SetDefaultFoldFinishedTurns(val enabled: Boolean) : ChatSettingsAction
    data class SetDefaultLinkPreviews(val enabled: Boolean) : ChatSettingsAction
    data class SetDefaultShowMemoryUpdates(val enabled: Boolean) : ChatSettingsAction
    data class SetOpenLinksInApp(val enabled: Boolean) : ChatSettingsAction
    data class SetShowRoomActivityEmoji(val enabled: Boolean) : ChatSettingsAction
    data class SetShowConversationMinimap(val enabled: Boolean) : ChatSettingsAction
    data class SetReadingFontFamily(val family: ReadingFontFamily) : ChatSettingsAction
    data class SetReadingTextScalePercent(val percent: Int) : ChatSettingsAction
    data class SetReadingLineSpacing(val spacing: ReadingLineSpacing) : ChatSettingsAction
    data class SetReadingParagraphSpacing(val spacing: ReadingParagraphSpacing) : ChatSettingsAction
    data class SetReadingCodeScalePercent(val percent: Int) : ChatSettingsAction
    data class SetReadingWrapCodeLines(val wrap: Boolean) : ChatSettingsAction
    data class SetReadingWideTextSpacing(val wide: Boolean) : ChatSettingsAction
    data object ResetReadingTypography : ChatSettingsAction
    data class SetTtsSpeechRate(val rate: Float) : ChatSettingsAction
    data class SetTtsVoiceName(val voiceName: String?) : ChatSettingsAction
    data class SetTtsAutoStopOnDictation(val enabled: Boolean) : ChatSettingsAction
    data class SetUserProfile(
        val displayName: String?,
        val avatarFilePath: String?,
    ) : ChatSettingsAction
}

internal fun formatHostInt(value: Int): String =
    NumberFormat.getIntegerInstance(Locale.US).format(value)

internal fun formatHostLong(value: Long): String =
    NumberFormat.getIntegerInstance(Locale.US).format(value)

internal fun formatHostByteSize(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}

@Immutable
data class OpenedMemoryFile(
    val filename: String,
    val path: String,
    val content: String,
)

data class HostControlUiState(
    val machine: MachineEntity? = null,
    val activeProfileName: String = "default",
    val selectedTab: HostControlTab = HostControlTab.WORKSPACE,
    val workspaceSubMode: WorkspaceSubMode = WorkspaceSubMode.FILES,
    val runtimeSubMode: RuntimeSubMode = RuntimeSubMode.SUBAGENTS,
    val configSubMode: ConfigSubMode = ConfigSubMode.SCHEMA,
    val opsSubMode: OpsSubMode = OpsSubMode.ANALYTICS,
    val isLoading: Boolean = false,
    val isBusy: Boolean = false,
    val notice: HubNotice? = null,
    // Workspace Files
    val currentPath: String = "",
    val defaultCwd: String = "",
    val directoryEntries: List<FsListEntry> = emptyList(),
    val directoryError: String? = null,
    val openFile: FsReadTextResponse? = null,
    // Git Manager
    val gitStatus: GitStatusResponse? = null,
    val gitReviewFiles: List<GitReviewFileItem> = emptyList(),
    val gitBranches: List<GitBranchEntry> = emptyList(),
    val gitWorktrees: List<GitWorktreeEntry> = emptyList(),
    val gitShipInfo: GitShipInfoResponse? = null,
    val gitPrs: List<GitPrListItem> = emptyList(),
    val activeDiffFile: String? = null,
    val activeDiffText: String? = null,
    // Runtime: Subagents & Background Processes
    val subagentRoster: List<SubagentRosterSession> = emptyList(),
    val delegationStatus: DelegationStatusResult? = null,
    val activeSubagentSnapshots: List<SubagentSnapshot> = emptyList(),
    val selectedSubagentTail: SubagentTailResult? = null,
    val selectedSubagentSessionId: String? = null,
    val backgroundProcesses: List<ProcessEntry> = emptyList(),
    val processOwnerSessions: Map<String, String> = emptyMap(),
    val liveProcessOutputs: Map<String, String> = emptyMap(),
    // Runtime: Memory & Learning Graph
    val memoryStatus: MemoryStatusResponse? = null,
    val learningGraph: LearningGraphResponse? = null,
    val curatorStatus: CuratorStatusResponse? = null,
    val learningSearchQuery: String = "",
    val openedLearningNode: LearningNodeReadResponse? = null,
    val openedMemoryFile: OpenedMemoryFile? = null,
    // Runtime: Live Browser Sessions
    val browserSessions: List<BrowserSessionDescriptor> = emptyList(),
    val browsersUnavailableReason: String? = null,
    // Config & .env
    val configSchemaFields: Map<String, ConfigSchemaField> = emptyMap(),
    val configCategoryOrder: List<String> = emptyList(),
    val selectedConfigCategory: String? = null,
    val configValues: JsonObject = JsonObject(emptyMap()),
    val configIssues: List<ConfigIssueItem> = emptyList(),
    val rawConfigYaml: String = "",
    val rawConfigPath: String = "",
    val envVars: Map<String, EnvVarEntry> = emptyMap(),
    val envSearchQuery: String = "",
    val revealedEnvValues: Map<String, String> = emptyMap(),
    // Notification routine picker cache
    val notificationCronJobs: List<CronJobItem> = emptyList(),
    val notificationEventTriggers: List<EventTriggerItem> = emptyList(),
    val isLoadingNotificationRoutines: Boolean = false,
    // Ops: Analytics, Logs & Maintenance
    val analyticsDays: Int = 30,
    val usageAnalytics: AnalyticsUsageResponse? = null,
    val selectedLogFile: String = "agent",
    val selectedLogLevel: String = "ALL",
    val logSearchQuery: String = "",
    val logLines: List<String> = emptyList(),
    val updateCheck: HermesUpdateCheckResponse? = null,
    val activeOpsAction: BackgroundActionStatusResponse? = null,
) {
    val errorMessage: String?
        get() = notice?.takeIf { it.isError }?.message

    val bannerMessage: String?
        get() = notice?.takeIf { !it.isError }?.message

    override fun toString(): String =
        "HostControlUiState(machineId=${machine?.machineId}, profile=$activeProfileName, tab=$selectedTab, " +
            "revealedEnvCount=${revealedEnvValues.size}, isLoading=$isLoading, isBusy=$isBusy)"
}

object HostControlTestTags {
    const val ROOT = "host_control_root"
    const val TAB_PREFIX = "host_tab_"
    const val SUBMODE_PREFIX = "host_submode_"
    const val REFRESH_BUTTON = "host_refresh_button"
    const val LOADING_INDICATOR = "host_loading_indicator"
    const val FILE_ROW_PREFIX = "host_file_row_"
    const val WORKSPACE_SHOW_HIDDEN_TOGGLE = "host_workspace_show_hidden"
    const val WORKSPACE_HOME_BUTTON = "host_workspace_home_button"
    const val FILE_EDITOR_INPUT = "host_file_editor_input"
    const val FILE_EDITOR_SAVE = "host_file_editor_save"
    const val GIT_COMMIT_INPUT = "host_git_commit_input"
    const val GIT_COMMIT_BUTTON = "host_git_commit_button"
    const val GIT_STAGE_ALL_BUTTON = "host_git_stage_all"
    const val GIT_PUSH_BUTTON = "host_git_push_button"
    const val SUBAGENT_CARD_PREFIX = "host_subagent_"
    const val PROCESS_CARD_PREFIX = "host_process_"
    const val MEMORY_NODE_PREFIX = "host_memory_node_"
    const val MEMORY_FILTER_PREFIX = "host_memory_filter_"
    const val MEMORY_ENTRY_PREFIX = "host_memory_entry_"
    const val BROWSER_SESSION_CARD_PREFIX = "host_browser_session_"
    const val CONFIG_RAW_INPUT = "host_config_raw_input"
    const val CONFIG_RAW_SAVE = "host_config_raw_save"
    const val CONFIG_SEARCH_INPUT = "host_config_search_input"
    const val CONFIG_MENU_LIST = "host_config_menu_list"
    const val CONFIG_ISSUES_BANNER = "host_config_issues_banner"
    const val CONFIG_CATEGORY_ROW_PREFIX = "host_config_category_"
    const val CONFIG_CATEGORY_BACK = "host_config_category_back"
    const val CONFIG_FIELD_ROW_PREFIX = "host_config_field_"
    const val CONFIG_EDIT_SHEET = "host_config_edit_sheet"
    const val CONFIG_EDIT_INPUT = "host_config_edit_input"
    const val CONFIG_EDIT_SAVE = "host_config_edit_save"
    const val APP_APPEARANCE_ROW = "host_app_appearance_row"
    const val APP_ANDROID16_ROW = "host_app_android16_row"
    const val APP_LIVE_UPDATES_ROW = "host_app_live_updates_row"
    const val APP_PIN_WIDGET_ROW = "host_app_pin_widget_row"
    const val APP_PIN_TEAMMATES_WIDGET_ROW = "host_app_pin_teammates_widget_row"
    const val APP_PIN_LIVING_BRIEF_WIDGET_ROW = "host_app_pin_living_brief_widget_row"
    const val APP_PIN_RECENT_CHATS_WIDGET_ROW = "host_app_pin_recent_chats_widget_row"
    const val APP_KEEP_ALERTS_LIVE_SWITCH = "host_app_keep_alerts_live_switch"
    const val APP_KEEP_ALERTS_LIVE_UNAVAILABLE_ROW = "host_app_keep_alerts_live_unavailable_row"
    const val APP_BACKGROUND_SYNC_SWITCH = "host_app_background_sync_switch"
    const val ANDROID16_SYSTEM_SCREEN = "host_android16_system_screen"
    const val APP_LINK_PREVIEWS_SWITCH = "host_app_link_previews_switch"
    const val APP_CRON_NOTIFICATIONS_SWITCH = "host_app_cron_notifications_switch"
    const val APP_NOTIFICATIONS_ROW = "host_app_notifications_row"
    const val NOTIFICATIONS_SETTINGS_SCREEN = "host_notifications_settings_screen"
    const val NOTIF_CHAT_REPLIES_SWITCH = "host_notif_chat_replies_switch"
    const val NOTIF_CHAT_APPROVALS_SWITCH = "host_notif_chat_approvals_switch"
    const val NOTIF_CHAT_BUBBLES_SWITCH = "host_notif_chat_bubbles_switch"
    const val NOTIF_CHAT_BUBBLES_SYSTEM_ROW = "host_notif_chat_bubbles_system_row"
    const val NOTIF_ROUTINE_APPROVALS_SWITCH = "host_notif_routine_approvals_switch"
    const val NOTIF_LOCAL_FALLBACK_TOGGLE = "host_notif_local_fallback_toggle"
    const val NOTIF_ROUTINE_MODE_PREFIX = "host_notif_routine_mode_"
    const val NOTIF_ROUTINE_ROW_PREFIX = "host_notif_routine_row_"
    const val NOTIF_ROUTINE_RESET_OVERRIDES = "host_notif_routine_reset_overrides"
    const val APP_BATTERY_OPTIMIZATION_ROW = "host_app_battery_optimization_row"
    const val APP_SYSTEM_BATTERY_OPTIMIZATION_ROW = "host_app_system_battery_optimization_row"
    const val APP_MODE_ROW = "host_app_mode_row"
    const val APP_MODE_SHEET = "host_app_mode_sheet"
    const val APP_MODE_CLASSIC_CARD = "host_app_mode_classic"
    const val APP_MODE_BOT_CARD = "host_app_mode_bot"
    const val APP_SHOW_INBOX_NAV_SWITCH = "app_show_inbox_nav_switch"
    const val APP_CHAT_SETTINGS_ROW = "host_app_chat_settings_row"
    const val APP_BACKUP_RESTORE_ROW = "host_app_backup_restore_row"
    const val BACKUP_RESTORE_SCREEN = "host_backup_restore_screen"
    const val BACKUP_STATUS_BANNER = "host_backup_status_banner"
    const val BACKUP_INCLUDED_DATA_CARD = "host_backup_included_data_card"
    const val BACKUP_INCLUDE_CREDENTIALS_SWITCH = "host_backup_include_credentials_switch"
    const val BACKUP_PASSPHRASE_INPUT = "host_backup_passphrase_input"
    const val BACKUP_CONFIRM_PASSPHRASE_INPUT = "host_backup_confirm_passphrase_input"
    const val BACKUP_VALIDATION_ERROR = "host_backup_validation_error"
    const val BACKUP_EXPORT_BUTTON = "host_backup_export_button"
    const val BACKUP_IMPORT_BUTTON = "host_backup_import_button"
    const val BACKUP_RESTORE_SHEET = "host_backup_restore_sheet"
    const val BACKUP_RESTORE_PASSPHRASE_INPUT = "host_backup_restore_passphrase_input"
    const val BACKUP_RESTORE_DECRYPT_BUTTON = "host_backup_restore_decrypt_button"
    const val BACKUP_RESTORE_ERROR = "host_backup_restore_error"
    const val BACKUP_RESTORE_PREVIEW_CARD = "host_backup_restore_preview_card"
    const val BACKUP_RESTORE_MODE_MERGE = "host_backup_restore_mode_merge"
    const val BACKUP_RESTORE_MODE_REPLACE = "host_backup_restore_mode_replace"
    const val BACKUP_RESTORE_CONFIRM_BUTTON = "host_backup_restore_confirm_button"
    const val APP_ABOUT_ROW = "host_app_about_row"
    const val ABOUT_HYLO_SCREEN = "host_about_hylo_screen"
    const val ABOUT_PRIVACY_POLICY_ROW = "host_about_privacy_policy_row"
    const val ABOUT_SOURCE_REPO_ROW = "host_about_source_repo_row"
    const val ABOUT_LICENSES_ROW = "host_about_licenses_row"
    const val ABOUT_LICENSES_SHEET = "host_about_licenses_sheet"
    const val CHAT_SETTINGS_SCREEN = "host_chat_settings_screen"
    const val CHAT_STYLE_STANDARD_CARD = "host_chat_style_standard_card"
    const val CHAT_STYLE_BUBBLES_CARD = "host_chat_style_bubbles_card"
    const val CHAT_QUICK_PHRASES_ROW = "host_chat_quick_phrases_row"
    const val CHAT_RESUME_LAST_CHAT_SWITCH = "host_chat_resume_last_chat_switch"
    const val CHAT_DISMISS_KEYBOARD_SWITCH = "host_chat_dismiss_keyboard_switch"
    const val CHAT_WORKSPACE_LOCATION_SWITCH = "host_chat_workspace_location_switch"
    const val CHAT_STREAM_REPLIES_SWITCH = "host_chat_stream_replies_switch"
    const val CHAT_DEFAULT_TOOLS_SWITCH = "host_chat_default_tools_switch"
    const val CHAT_DEFAULT_THINKING_SWITCH = "host_chat_default_thinking_switch"
    const val CHAT_DEFAULT_FOLD_SWITCH = "host_chat_default_fold_switch"
    const val CHAT_DEFAULT_LINKS_SWITCH = "host_chat_default_links_switch"
    const val CHAT_DEFAULT_MEMORY_SWITCH = "host_chat_default_memory_switch"
    const val CHAT_OPEN_LINKS_IN_APP_SWITCH = "host_chat_open_links_in_app_switch"
    const val CHAT_ROOM_ACTIVITY_EMOJI_SWITCH = "host_chat_room_activity_emoji_switch"
    const val CHAT_MINIMAP_SWITCH = "chat_minimap_switch"
    const val CHAT_READING_PREVIEW_CARD = "host_chat_reading_preview_card"
    const val CHAT_READING_FONT_PREFIX = "host_chat_reading_font_"
    const val CHAT_READING_TEXT_SCALE_SLIDER = "host_chat_reading_text_scale_slider"
    const val CHAT_READING_LINE_SPACING_PREFIX = "host_chat_reading_line_spacing_"
    const val CHAT_READING_PARAGRAPH_SPACING_PREFIX = "host_chat_reading_paragraph_spacing_"
    const val CHAT_READING_CODE_SIZE_PREFIX = "host_chat_reading_code_size_"
    const val CHAT_READING_WRAP_CODE_SWITCH = "host_chat_reading_wrap_code_switch"
    const val CHAT_READING_WIDE_SPACING_SWITCH = "host_chat_reading_wide_spacing_switch"
    const val CHAT_READING_RESET_BUTTON = "host_chat_reading_reset_button"
    const val CHAT_VOICE_RATE_PREFIX = "host_chat_voice_rate_"
    const val CHAT_VOICE_AUTO_STOP_SWITCH = "host_chat_voice_auto_stop_switch"
    const val ENV_ROW_PREFIX = "host_env_row_"
    const val ENV_ADD_BUTTON = "host_env_add_button"
    const val ENV_KEY_INPUT = "host_env_key_input"
    const val ENV_VALUE_INPUT = "host_env_value_input"
    const val ENV_SAVE_BUTTON = "host_env_save_button"
    const val LOG_LINES_BOX = "host_log_lines_box"
    const val OPS_DOCTOR_BUTTON = "host_ops_doctor_button"
    const val OPS_AUDIT_BUTTON = "host_ops_audit_button"
    const val OPS_UPDATE_CHECK_BUTTON = "host_ops_update_check"
    const val OPS_UPDATE_APPLY_BUTTON = "host_ops_update_apply"
    const val OPS_MANAGE_HOSTS_BUTTON = "host_ops_manage_hosts"
    const val OPS_TOP_TOOLS_TOGGLE = "host_ops_top_tools_toggle"
}
