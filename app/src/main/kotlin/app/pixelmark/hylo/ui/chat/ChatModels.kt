package app.pixelmark.hylo.ui.chat

import androidx.compose.runtime.Immutable
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.ChatFolderEntity
import app.pixelmark.hylo.core.database.entity.ChatTagEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.database.prefs.AppExperienceMode
import app.pixelmark.hylo.core.database.prefs.QuickPhrase
import app.pixelmark.hylo.core.database.prefs.StarredMessageRecord
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import java.security.MessageDigest
import java.util.AbstractMap.SimpleImmutableEntry
import java.util.concurrent.atomic.AtomicLong
import app.pixelmark.hylo.core.genui.parser.GenUiDirectiveParser
import app.pixelmark.hylo.core.genui.parser.MessageSegment
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.genui.state.LivingBoardOccurrence
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.PendingConnectionOperation
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.protocol.CanonicalAttachment
import app.pixelmark.hylo.core.protocol.CanonicalPendingAdmission
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.core.protocol.ModelCapabilities
import app.pixelmark.hylo.core.protocol.ModelOptionProvider
import app.pixelmark.hylo.core.protocol.ReasoningEffortLadder
import app.pixelmark.hylo.core.protocol.RollbackListResult
import app.pixelmark.hylo.core.protocol.SessionContextBreakdownResult
import app.pixelmark.hylo.core.protocol.SessionExportResult
import app.pixelmark.hylo.core.protocol.SlashCompletionItem
import app.pixelmark.hylo.core.protocol.SubagentSnapshot
import app.pixelmark.hylo.ui.common.HubNotice

object ChatTestTags {
    const val CHATS_ROSTER_PANE = "chats_roster_pane"
    const val CHATS_STATUS_BANNER = "chats_status_banner"
    const val CHATS_SEARCH_INPUT = "chats_search_input"
    const val CHATS_SEARCH_CLEAR = "chats_search_clear"
    const val CHATS_FILTER_CRON = "chats_filter_cron"
    const val CHATS_FILTER_BOTS = "chats_filter_bots"
    const val CHATS_FILTER_CHANNELS = "chats_filter_channels"
    const val CHATS_CHANNEL_BADGE_PREFIX = "chats_channel_badge_"
    const val CHATS_FILTER_OTHER_PROFILES = "chats_filter_other_profiles"
    const val CHATS_FILTER_ARCHIVED = "chats_filter_archived"
    const val CHATS_FILTER_STARRED = "chats_filter_starred"
    const val CHATS_MANAGE_ORGANIZATION_CHIP = "chats_manage_organization_chip"
    const val CHATS_FILTER_FOLDER_PREFIX = "chats_filter_folder_"
    const val CHATS_FILTER_TAG_PREFIX = "chats_filter_tag_"
    const val CHATS_FILTER_PROJECT_PREFIX = "chats_filter_project_"
    const val CHATS_FILTER_CLEAR_ORG = "chats_filter_clear_org"
    const val CHATS_ORG_MANAGER_SHEET = "chats_org_manager_sheet"
    const val CHATS_SESSION_ORG_SHEET = "chats_session_org_sheet"
    const val CHATS_BATCH_ORGANIZE_BUTTON = "chats_batch_organize_button"
    const val CHATS_FOLDER_CREATE_INPUT = "chats_folder_create_input"
    const val CHATS_FOLDER_CREATE_BUTTON = "chats_folder_create_button"
    const val CHATS_TAG_CREATE_INPUT = "chats_tag_create_input"
    const val CHATS_TAG_CREATE_BUTTON = "chats_tag_create_button"
    const val BOT_MODE_STARRED_BUTTON = "bot_mode_starred_button"
    const val CHATS_PINNED_STRIP = "chats_pinned_strip"
    const val CHATS_TODAY_PILL = "chats_today_pill"
    const val BOT_MODE_TODAY_BUTTON = "bot_mode_today_button"
    const val CHATS_PINNED_CHIP_PREFIX = "chats_pinned_chip_"
    const val CHATS_TEAMMATES_STRIP = "chats_teammates_strip"
    const val CHATS_TEAMMATE_CHIP_PREFIX = "chats_teammate_chip_"
    const val CHATS_SESSION_ROW_PREFIX = "chats_session_row_"
    const val CHATS_SESSION_CONTEXT_MENU = "chats_session_context_menu"
    const val CHATS_LOAD_OLDER_BUTTON = "chats_load_older_button"
    const val CHATS_FAB_TOGGLE = "chats_fab_toggle"
    const val CHATS_FAB_NEW_CHAT = "chats_fab_new_chat"
    const val CHATS_FAB_NEW_CHAT_AGENT = "chats_fab_new_chat_agent"
    const val CHATS_AGENT_PICKER_ROW_PREFIX = "chats_agent_picker_row_"
    const val CHATS_DELETE_CONFIRM_BUTTON = "chats_delete_confirm_button"
    const val CHATS_RENAME_INPUT = "chats_rename_input"
    const val CHATS_RENAME_CONFIRM_BUTTON = "chats_rename_confirm_button"
    const val CHATS_TWO_PANE_EMPTY_STAGE = "chats_two_pane_empty_stage"
    const val CHATS_ATTENTION_STRIP = "chats_attention_strip"
    const val CHATS_ATTENTION_ITEM_PREFIX = "chats_attention_item_"
    const val CHATS_SELECTION_BAR = "chats_selection_bar"
    const val CHATS_BATCH_ARCHIVE_BUTTON = "chats_batch_archive_button"
    const val CHATS_BATCH_DELETE_BUTTON = "chats_batch_delete_button"
    const val CHATS_BATCH_CANCEL_BUTTON = "chats_batch_cancel_button"
    const val CHATS_PRUNE_EMPTY_CHIP = "chats_prune_empty_chip"
    const val CHATS_SEARCH_SNIPPET_PREFIX = "chats_search_snippet_"
    const val BOT_MODE_LIST = "bot_mode_list"
    const val BOT_MODE_FILTER_BUTTON = "bot_mode_filter_button"
    const val BOT_MODE_FILTER_SHEET = "bot_mode_filter_sheet"
    const val BOT_MODE_ROW_PREFIX = "bot_mode_row_"
    const val BOT_MODE_COLLAPSE_PREFIX = "bot_mode_collapse_"
    const val BOT_MODE_SESSION_PREFIX = "bot_mode_session_"
    const val BOT_MODE_MORE_SESSIONS_PREFIX = "bot_mode_more_sessions_"
    const val BOT_MODE_ACTION_SHEET = "bot_mode_action_sheet"
    const val BOT_MODE_DRILLDOWN_HEADER = "bot_mode_drilldown_header"
    const val BOT_MODE_DRILLDOWN_BACK = "bot_mode_drilldown_back"
    const val BOT_MODE_HIDDEN_FOOTER = "bot_mode_hidden_footer"
    const val BOT_MODE_NEW_CHAT_PICKER = "bot_mode_new_chat_picker"

    const val CHAT_THREAD_PANE = "chat_thread_pane"
    const val CHAT_BACK_BUTTON = "chat_back_button"
    const val CHAT_TITLE_BUTTON = "chat_title_button"
    const val CHAT_MODEL_PICKER_BUTTON = "chat_model_picker_button"
    const val CHAT_MODEL_PICKER_SHEET = "chat_model_picker_sheet"
    const val CHAT_MODEL_PICKER_SEARCH = "chat_model_picker_search"
    const val CHAT_MODEL_OPTION_PREFIX = "chat_model_option_"
    const val CHAT_MODEL_STEP_OPEN_MODELS = "chat_model_step_open_models"
    const val CHAT_MODEL_STEP_BACK = "chat_model_step_back"
    const val CHAT_MODEL_EFFORT_SLIDER = "chat_model_effort_slider"
    const val CHAT_MODEL_STAR_PREFIX = "chat_model_star_"
    const val CHAT_MODEL_PROVIDER_TOGGLE_PREFIX = "chat_model_provider_toggle_"
    const val CHAT_REASONING_SECTION = "chat_reasoning_section"
    const val CHAT_REASONING_PICKER_BUTTON = "chat_reasoning_picker_button"
    const val CHAT_REASONING_CHIP_PREFIX = "chat_reasoning_chip_"
    const val CHAT_REASONING_DETAILS_SHEET = "chat_reasoning_details_sheet"
    const val CHAT_REASONING_OPEN_DETAILS_PREFIX = "chat_reasoning_open_details_"
    const val CHAT_CONTEXT_BREAKDOWN_SHEET = "chat_context_breakdown_sheet"
    const val CHAT_COMPACT_BUTTON = "chat_compact_button"
    const val CHAT_CHECKPOINTS_SHEET = "chat_checkpoints_sheet"
    const val CHAT_SLASH_AUTOCOMPLETE_LIST = "chat_slash_autocomplete_list"
    const val CHAT_JUMP_TO_BOTTOM_BUTTON = "chat_jump_to_bottom_button"
    const val CHAT_COPY_MESSAGE_PREFIX = "chat_copy_message_"
    const val CHAT_STAR_MESSAGE_PREFIX = "chat_star_message_"
    const val CHAT_READ_ALOUD_PREFIX = "chat_read_aloud_"
    const val CHAT_TTS_CONTROLS_BAR = "chat_tts_controls_bar"
    const val CHAT_TTS_PAUSE_RESUME_BUTTON = "chat_tts_pause_resume_button"
    const val CHAT_TTS_PREV_BUTTON = "chat_tts_prev_button"
    const val CHAT_TTS_NEXT_BUTTON = "chat_tts_next_button"
    const val CHAT_TTS_STOP_BUTTON = "chat_tts_stop_button"
    const val CHAT_MENU_STARRED_MESSAGES = "chat_menu_starred_messages"
    const val CHAT_MENU_FIND_IN_CHAT = "chat_menu_find_in_chat"
    const val CHAT_FIND_BAR = "chat_find_bar"
    const val CHAT_FIND_INPUT = "chat_find_input"
    const val CHAT_FIND_COUNTER = "chat_find_counter"
    const val CHAT_FIND_PREV_BUTTON = "chat_find_prev_button"
    const val CHAT_FIND_NEXT_BUTTON = "chat_find_next_button"
    const val CHAT_FIND_CLOSE_BUTTON = "chat_find_close_button"
    const val CHAT_FIND_LOAD_OLDER_BUTTON = "chat_find_load_older_button"
    const val CHAT_STARRED_SHEET = "chat_starred_sheet"
    const val CHAT_STARRED_ITEM_PREFIX = "chat_starred_item_"
    const val CHAT_STARRED_VIEW_COPY_PREFIX = "chat_starred_view_copy_"
    const val CHAT_STARRED_OPEN_SESSION_PREFIX = "chat_starred_open_session_"
    const val CHAT_STARRED_UNSTAR_PREFIX = "chat_starred_unstar_"
    const val CHAT_REWIND_MESSAGE_PREFIX = "chat_rewind_message_"
    const val CHAT_REWIND_CONFIRM_DIALOG = "chat_rewind_confirm_dialog"
    const val CHAT_REWIND_CONFIRM_BUTTON = "chat_rewind_confirm_button"
    const val CHAT_REWIND_BRANCH_BUTTON = "chat_rewind_branch_button"
    const val CHAT_REWIND_CANCEL_BUTTON = "chat_rewind_cancel_button"
    const val CHAT_REGENERATE_BUTTON = "chat_regenerate_button"
    const val CHAT_VOICE_MIC_BUTTON = "chat_voice_mic_button"
    const val CHAT_VOICE_DICTATION_BAR = "chat_voice_dictation_bar"
    const val CHAT_VOICE_PAUSE_RESUME_BUTTON = "chat_voice_pause_resume_button"
    const val CHAT_VOICE_UNDO_BUTTON = "chat_voice_undo_button"
    const val CHAT_VOICE_CANCEL_BUTTON = "chat_voice_cancel_button"
    const val CHAT_VOICE_INSERT_BUTTON = "chat_voice_insert_button"
    const val CHAT_VOICE_SEND_BUTTON = "chat_voice_send_button"
    const val CHAT_USAGE_CHIP = "chat_usage_chip"
    const val CHAT_CONTEXT_WARNING_CHIP = "chat_context_warning_chip"
    const val CHAT_PROVIDER_BADGE = "chat_provider_badge"
    const val CHAT_TOPBAR_PROVIDER_BUTTON = "chat_topbar_provider_button"
    const val CHAT_AGENT_OVERFLOW_AVATAR = "chat_agent_overflow_avatar"
    const val CHAT_ROUTINE_DELIVERIES_STRIP = "chat_routine_deliveries_strip"
    const val CHAT_ROUTINE_DELIVERY_ITEM_PREFIX = "chat_routine_delivery_item_"
    const val CHAT_ROUTINE_DELIVERIES_MARK_ALL_READ = "chat_routine_deliveries_mark_all_read"
    const val CHAT_ROUTINE_PREVIEW_SHEET = "chat_routine_preview_sheet"

    const val CHAT_TIMELINE_LIST = "chat_timeline_list"
    const val CHAT_EMPTY_STAGE = "chat_empty_stage"
    const val CHAT_OFFLINE_CACHE_BANNER = "chat_offline_cache_banner"
    const val CHAT_TRANSCRIPT_ERROR_STATE = "chat_transcript_error_state"
    const val CHAT_TRANSCRIPT_RETRY_BUTTON = "chat_transcript_retry_button"
    const val CHAT_STARTER_CARD_PREFIX = "chat_starter_card_"
    const val CHAT_ASSISTANT_HEADER_PREFIX = "chat_assistant_header_"
    const val CHAT_USER_HEADER_PREFIX = "chat_user_header_"
    const val CHAT_LOAD_OLDER_TRANSCRIPT_BUTTON = "chat_load_older_transcript_button"
    const val CHAT_USER_CAPSULE_PREFIX = "chat_user_capsule_"
    const val CHAT_PENDING_CAPSULE_PREFIX = "chat_pending_capsule_"
    const val CHAT_ASSISTANT_TURN_PREFIX = "chat_assistant_turn_"
    const val CHAT_STREAMING_RAIL_PREFIX = "chat_streaming_rail_"
    const val CHAT_WAIT_STATUS_RAIL = "chat_wait_status_rail"
    const val CHAT_STALL_FALLBACK_BUTTON = "chat_stall_fallback_button"
    const val CHAT_STALL_SWITCH_MODEL_BUTTON = "chat_stall_switch_model_button"
    const val CHAT_QUEUED_SWITCH_CHIP = "chat_queued_switch_chip"
    const val CHAT_QUEUED_SWITCH_DISMISS = "chat_queued_switch_dismiss"
    const val CHAT_REASONING_TOGGLE_PREFIX = "chat_reasoning_toggle_"
    const val CHAT_TOOL_GROUP_PREFIX = "chat_tool_group_"
    const val CHAT_TOOL_RUNNING_PREVIEW_PREFIX = "chat_tool_running_preview_"
    const val CHAT_TOOL_TIMELINE_ROW_PREFIX = "chat_tool_timeline_row_"
    const val CHAT_TOOL_DETAILS_SHEET = "chat_tool_details_sheet"
    const val CHAT_TOOL_WAVY_BAR_PREFIX = "chat_tool_wavy_bar_"
    const val TOOL_LOAD_FULL_OUTPUT_PREFIX = "tool_load_full_output_"
    const val TOOL_OPEN_FULL_VIEWER_PREFIX = "tool_open_full_viewer_"
    const val TOOL_FULL_OUTPUT_SHEET = "tool_full_output_sheet"
    const val TOOL_FULL_OUTPUT_WRAP_TOGGLE = "tool_full_output_wrap_toggle"
    const val CHAT_SUBAGENT_GROUP_PREFIX = "chat_subagent_group_"
    const val CHAT_SUBAGENT_ROW_PREFIX = "chat_subagent_row_"
    const val CHAT_SUBAGENT_STOP_PREFIX = "chat_subagent_stop_"
    const val CHAT_SUBAGENT_INSPECTOR_SHEET = "chat_subagent_inspector_sheet"
    const val CHAT_NEW_REPLY_PILL = "chat_new_reply_pill"
    const val CHAT_MINIMAP_RAIL = "chat_minimap_rail"
    const val CHAT_MINIMAP_SCRUB_PILL = "chat_minimap_scrub_pill"
    const val CHAT_COMPACTION_DIVIDER_PREFIX = "chat_compaction_divider_"
    const val CHAT_CODE_COPY_PREFIX = "chat_code_copy_"
    const val CHAT_CODE_WRAP_PREFIX = "chat_code_wrap_"
    const val CHAT_TABLE_COPY_PREFIX = "chat_table_copy_"
    const val CHAT_MATH_COPY_PREFIX = "chat_math_copy_"
    const val CHAT_LINK_PREVIEW_PREFIX = "chat_link_preview_"

    const val CHAT_COMPOSER_BAR = "chat_composer_bar"
    const val CHAT_ATTACH_PHOTO_BUTTON = "chat_attach_photo_button"
    const val CHAT_SLASH_TRIGGER_BUTTON = "chat_slash_trigger_button"
    const val CHAT_ATTACH_SHEET = "chat_attach_sheet"
    const val CHAT_ATTACH_TAKE_PHOTO = "chat_attach_take_photo"
    const val CHAT_ATTACH_PHOTO_LIBRARY = "chat_attach_photo_library"
    const val CHAT_ATTACH_FILES = "chat_attach_files"
    const val CHAT_ATTACH_QUICK_PHRASES = "chat_attach_quick_phrases"
    const val CHAT_QUICK_PHRASES_SHEET = "chat_quick_phrases_sheet"
    const val CHAT_QUICK_PHRASE_ROW_PREFIX = "chat_quick_phrase_row_"
    const val CHAT_QUICK_PHRASE_ADD_BUTTON = "chat_quick_phrase_add_button"
    const val CHAT_QUICK_PHRASE_FILTER_PREFIX = "chat_quick_phrase_filter_"
    const val CHAT_QUICK_PHRASE_TITLE_INPUT = "chat_quick_phrase_title_input"
    const val CHAT_QUICK_PHRASE_CONTENT_INPUT = "chat_quick_phrase_content_input"
    const val CHAT_QUICK_PHRASE_SAVE_BUTTON = "chat_quick_phrase_save_button"
    const val CHAT_ARMED_INSTRUCTION_CHIP = "chat_armed_instruction_chip"
    const val CHAT_ARMED_INSTRUCTION_CLEAR = "chat_armed_instruction_clear"
    const val CHAT_ATTACHMENT_PILL_PREFIX = "chat_attachment_pill_"
    const val CHAT_ATTACHMENT_REMOVE_PREFIX = "chat_attachment_remove_"
    const val CHAT_MEDIA_IMAGE_PREFIX = "chat_media_image_"
    const val CHAT_MEDIA_GALLERY_PREFIX = "chat_media_gallery_"
    const val CHAT_MEDIA_SAVE_PREFIX = "chat_media_save_"
    const val CHAT_MEDIA_SHARE_PREFIX = "chat_media_share_"
    const val CHAT_MEDIA_TAP_TO_LOAD_PREFIX = "chat_media_tap_to_load_"
    const val CHAT_MEDIA_LIGHTBOX = "chat_media_lightbox"
    const val CHAT_MEDIA_LIGHTBOX_SAVE = "chat_media_lightbox_save"
    const val CHAT_MEDIA_LIGHTBOX_SHARE = "chat_media_lightbox_share"
    const val CHAT_MEDIA_LIGHTBOX_CLOSE = "chat_media_lightbox_close"
    const val CHAT_FILE_CARD_PREFIX = "chat_file_card_"
    const val CHAT_FILE_SAVE_PREFIX = "chat_file_save_"
    const val CHAT_FILE_SHARE_PREFIX = "chat_file_share_"
    const val CHAT_COMPOSER_INPUT = "chat_composer_input"
    const val CHAT_DEDICATED_STOP_BUTTON = "chat_dedicated_stop_button"
    const val CHAT_SPLIT_SEND_BUTTON = "chat_split_send_button"
    const val CHAT_MENU_QUEUE = "chat_menu_queue"
    const val CHAT_MENU_STEER = "chat_menu_steer"
    const val CHAT_MENU_UNDO = "chat_menu_undo"
    const val CHAT_MENU_STOP = "chat_menu_stop"
    const val CHAT_MENU_RESUME_QUEUE = "chat_menu_resume_queue"
    const val CHAT_HEADER_LOCATION_SUBTITLE = "chat_header_location_subtitle"
    const val CHAT_ASSISTANT_BUBBLE_PREFIX = "chat_assistant_bubble_"
    const val CHAT_BUFFERING_REPLY_PILL = "chat_buffering_reply_pill"
    const val CHAT_FOLDED_TURN_PREFIX = "chat_folded_turn_"
    const val CHAT_MEMORY_UPDATE_PREFIX = "chat_memory_update_"
    const val CHAT_MENU_DISPLAY_SETTINGS = "chat_menu_display_settings"
    const val CHAT_MENU_OPEN_AS_BUBBLE = "chat_menu_open_as_bubble"
    const val CHAT_MENU_SAVE_AS_ROUTINE = "chat_menu_save_as_routine"
    const val CHAT_DISPLAY_SETTINGS_SHEET = "chat_display_settings_sheet"
    const val CHAT_DISPLAY_TOGGLE_TOOLS = "chat_display_toggle_tools"
    const val CHAT_DISPLAY_TOGGLE_THINKING = "chat_display_toggle_thinking"
    const val CHAT_DISPLAY_TOGGLE_FOLD = "chat_display_toggle_fold"
    const val CHAT_DISPLAY_TOGGLE_LINKS = "chat_display_toggle_links"
    const val CHAT_DISPLAY_TOGGLE_MEMORY = "chat_display_toggle_memory"
    const val CHAT_DISPLAY_RESET_DEFAULTS = "chat_display_reset_defaults"

    const val CHAT_QUEUED_STRIP = "chat_queued_strip"
    const val CHAT_QUEUED_STEER_NOW = "chat_queued_steer_now"
    const val CHAT_QUEUED_EDIT = "chat_queued_edit"
    const val CHAT_QUEUED_RESUME = "chat_queued_resume"
    const val CHAT_QUEUED_EDIT_INPUT = "chat_queued_edit_input"
    const val CHAT_QUEUED_EDIT_SAVE = "chat_queued_edit_save"
    const val CHAT_SNACKBAR_HOST = "chat_snackbar_host"
    const val CHAT_SNACKBAR_ACTION = "chat_snackbar_action"

    const val SERVER_REQ_MINIMIZE_BUTTON = "server_req_minimize_button"
    const val SERVER_REQ_COLLAPSED_PILL = "server_req_collapsed_pill"

    const val SERVER_REQ_APPROVAL_CARD = "server_req_approval_card"
    const val APPROVAL_BTN_ONCE = "approval_btn_once"
    const val APPROVAL_BTN_SESSION = "approval_btn_session"
    const val APPROVAL_BTN_ALWAYS = "approval_btn_always"
    const val APPROVAL_BTN_DENY = "approval_btn_deny"
    const val APPROVAL_DENY_REASON_INPUT = "approval_deny_reason_input"
    const val APPROVAL_ALWAYS_SCOPE_PREVIEW = "chat_approval_always_scope_preview"
    const val CHAT_AGENT_PING_PILL_PREFIX = "chat_agent_ping_"

    const val SERVER_REQ_CLARIFY_CARD = "server_req_clarify_card"
    const val CLARIFY_CHIP_PREFIX = "clarify_chip_"
    const val CLARIFY_OTHER_INPUT = "clarify_other_input"
    const val CLARIFY_NEXT_SUBMIT_BUTTON = "clarify_next_submit_button"
    const val CLARIFY_BACK_BUTTON = "clarify_back_button"
    const val CLARIFY_CANCEL_BUTTON = "clarify_cancel_button"

    const val SECRET_VAULT_SHEET = "secret_vault_sheet"
    const val SECRET_VAULT_PRIMARY_INPUT = "secret_vault_primary_input"
    const val SECRET_VAULT_SECONDARY_INPUT = "secret_vault_secondary_input"
    const val SECRET_VAULT_SUBMIT_BUTTON = "secret_vault_submit_button"
    const val SECRET_VAULT_CANCEL_BUTTON = "secret_vault_cancel_button"

    const val SERVER_REQ_BROWSER_HANDOFF_CARD = "server_req_browser_handoff_card"
    const val BROWSER_HANDOFF_TAKE_CONTROL_BUTTON = "browser_handoff_take_control_button"
    const val BROWSER_HANDOFF_CANCEL_BUTTON = "browser_handoff_cancel_button"

    const val SERVER_REQ_UNSUPPORTED_CARD = "server_req_unsupported_card"
    const val SERVER_REQ_UNSUPPORTED_DECLINE_BUTTON = "server_req_unsupported_decline_button"

    const val SERVER_REQ_CONNECTION_CARD = "server_req_connection_card"
    const val CONNECTION_TARGET_ROW_PREFIX = "connection_target_row_"
    const val CONNECTION_TARGET_APPROVE_PREFIX = "connection_target_approve_"
    const val CONNECTION_TARGET_SKIP_PREFIX = "connection_target_skip_"
    const val CONNECTION_TARGET_OPEN_URL_PREFIX = "connection_target_open_url_"
    const val CONNECTION_ENV_INPUT_PREFIX = "connection_env_input_"
    const val CONNECTION_CONTINUE_BUTTON = "connection_continue_button"
    const val CONNECTION_REFRESH_BUTTON = "connection_refresh_button"

    const val LIVE_BROWSER_SHEET = "live_browser_sheet"
    const val LIVE_BROWSER_ORIGIN_BAR = "live_browser_origin_bar"
    const val LIVE_BROWSER_CANVAS = "live_browser_canvas"
    const val LIVE_BROWSER_KEYBOARD_TOGGLE = "live_browser_keyboard_toggle"
    const val LIVE_BROWSER_KEYBOARD_INPUT = "live_browser_keyboard_input"
    const val LIVE_BROWSER_HAND_BACK_BUTTON = "live_browser_hand_back_button"
    const val LIVE_BROWSER_HAND_BACK_CONFIRM_BUTTON = "live_browser_hand_back_confirm_button"
    const val LIVE_BROWSER_CANCEL_BUTTON = "live_browser_cancel_button"
    const val LIVE_BROWSER_FIT_TOGGLE = "live_browser_fit_toggle"
    const val LIVE_BROWSER_RECORD_TOGGLE = "live_browser_record_toggle"
    const val LIVE_BROWSER_RECORDING_BANNER = "live_browser_recording_banner"
    const val LIVE_BROWSER_RECORD_PAUSE_BUTTON = "live_browser_record_pause_button"
    const val LIVE_BROWSER_STOP_AND_DRAFT_BUTTON = "live_browser_stop_and_draft_button"
}

@Immutable
data class AttentionSessionItem(
    val requestId: String,
    val machineId: String,
    val profileName: String,
    val sessionId: String,
    val title: String,
    val badgeLabel: String,
    val summary: String,
    val isHighRisk: Boolean,
)

@Immutable
data class TeammateChipState(
    val profile: AgentProfileEntity,
    val isRunning: Boolean = false,
    val unreadInboxCount: Int = 0,
    val pendingAttentionCount: Int = 0,
    val isActiveProfile: Boolean = false,
) {
    val totalBadgeCount: Int
        get() = unreadInboxCount + pendingAttentionCount
}

@Immutable
data class BotRosterGroup(
    val profile: AgentProfileEntity,
    val recentSessions: List<SessionSummaryEntity>,
    val totalSessionCount: Int,
    val isRunning: Boolean = false,
    val hasUnread: Boolean = false,
    val unreadInboxCount: Int = 0,
    val pendingAttentionCount: Int = 0,
    val latestActivityMs: Long = 0L,
    val isCollapsed: Boolean = false,
) {
    val remainingSessionCount: Int
        get() = (totalSessionCount - recentSessions.size).coerceAtLeast(0)
}

@Immutable
data class CachedGatewayProject(
    val projectId: String,
    val projectName: String,
)

@Immutable
data class ChatsHubUiState(
    val machineId: String = "",
    val machineDisplayName: String = "Hermes host",
    val activeProfileName: String = "default",
    val activeAgentDisplayName: String = "Default",
    val activeAgentShapeId: AgentShapeId = AgentShapeId.DEFAULT,
    val appMode: AppExperienceMode = AppExperienceMode.CLASSIC,
    val profiles: List<AgentProfileEntity> = emptyList(),
    val teammates: List<TeammateChipState> = emptyList(),
    val botGroups: List<BotRosterGroup> = emptyList(),
    val hiddenBotCount: Int = 0,
    val showHiddenBots: Boolean = false,
    val showAttentionOnly: Boolean = false,
    val focusedBotProfile: String? = null,
    val focusedBotDisplayName: String? = null,
    val openingTeammateProfile: String? = null,
    val searchQuery: String = "",
    val showCronSessions: Boolean = false,
    val showBotSessions: Boolean = false,
    val showChannelsOnly: Boolean = false,
    val showOtherProfiles: Boolean = false,
    val showArchivedSessions: Boolean = false,
    val pinnedSessions: List<SessionSummaryEntity> = emptyList(),
    val sessions: List<SessionSummaryEntity> = emptyList(),
    val isLoading: Boolean = false,
    val isManualRefreshing: Boolean = false,
    val isLoadingOlder: Boolean = false,
    val nextCursor: String? = null,
    val isCreatingSession: Boolean = false,
    val notice: HubNotice? = null,
    val attentionItems: List<AttentionSessionItem> = emptyList(),
    val searchSnippetsByKey: Map<String, String> = emptyMap(),
    val isSearchingRemote: Boolean = false,
    val isSelectionMode: Boolean = false,
    val selectedSessionKeys: Set<String> = emptySet(),
    val isBulkOperating: Boolean = false,
    val emptySessionsCount: Int = 0,
    val pinnedTodayBoardId: String? = null,
    val pinnedTodayBoardProfile: String? = null,
    val pinnedTodayBoardTarget: GenUiGatewayTarget? = null,
    val isTodaySheetOpen: Boolean = false,
    val isTodayBoardRefreshing: Boolean = false,
    val todayBoardRefreshedThisSession: Boolean = false,
    val folders: List<ChatFolderEntity> = emptyList(),
    val tags: List<ChatTagEntity> = emptyList(),
    val tagIdsBySessionKey: Map<String, Set<String>> = emptyMap(),
    val availableProjects: List<CachedGatewayProject> = emptyList(),
    val selectedFolderId: String? = null,
    val selectedTagIds: Set<String> = emptySet(),
    val selectedProjectId: String? = null,
) {
    /** `P5-D3`: the `Today` entry collapses while searching or multi-selecting. */
    val showTodayEntry: Boolean
        get() = pinnedTodayBoardId != null && !isSelectionMode && searchQuery.isBlank()

    val hasActiveOrganizationFilter: Boolean
        get() = selectedFolderId != null || selectedTagIds.isNotEmpty() || selectedProjectId != null

    val hasMoreStoredSessions: Boolean
        get() = !nextCursor.isNullOrBlank()

    val statusNotice: String?
        get() = notice?.message
}

internal fun chatsSessionCompositeKey(profileName: String, sessionId: String): String =
    "$profileName::$sessionId"

internal fun extractTimelineItemMarkdown(item: TimelineItem): String = when (item) {
    is TimelineItem.UserMessage -> item.text.trim()
    is TimelineItem.AssistantTurn -> item.parts
        .filterIsInstance<AssistantTurnPart.ProseSegment>()
        .joinToString("\n\n") { it.rawText.trim() }
        .trim()
    is TimelineItem.CompactionDivider -> ""
}

internal fun computeTimelineItemBaseFingerprint(
    item: TimelineItem,
    digest: MessageDigest = MessageDigest.getInstance("SHA-256"),
): String? {
    val role = when (item) {
        is TimelineItem.UserMessage -> "user"
        is TimelineItem.AssistantTurn -> "assistant"
        is TimelineItem.CompactionDivider -> return null
    }
    val markdown = extractTimelineItemMarkdown(item)
    if (markdown.isEmpty()) return null
    digest.reset()
    val hashBytes = digest.digest("$role|$markdown".toByteArray(Charsets.UTF_8))
    val hex16 = buildString(16) {
        for (i in 0 until 8) {
            val b = hashBytes[i].toInt() and 0xFF
            append("0123456789abcdef"[b ushr 4])
            append("0123456789abcdef"[b and 0x0F])
        }
    }
    return "$role:$hex16"
}

/**
 * Deterministic content-fingerprint message IDs (`fp:<role>:<sha256_16>:<occ>`) that match
 * identically between live streaming turns (`turn_*`) and reloaded transcripts (`snap_*`/`tx_*`).
 */
internal fun computeTimelineMessageIds(timeline: List<TimelineItem>): Map<String, String> {
    if (timeline.isEmpty()) return emptyMap()
    val digest = MessageDigest.getInstance("SHA-256")
    val counts = HashMap<String, Int>()
    val result = HashMap<String, String>(timeline.size)
    for (item in timeline) {
        val base = computeTimelineItemBaseFingerprint(item, digest) ?: continue
        val occ = counts.getOrDefault(base, 0)
        counts[base] = occ + 1
        result[item.itemKey] = "fp:$base:$occ"
    }
    return result
}

internal class TailReplacedTimelineList(
    internal val backingPrefix: List<TimelineItem>,
    internal val prefixSize: Int,
    private val tail: TimelineItem,
) : AbstractList<TimelineItem>(), RandomAccess {
    override val size: Int = prefixSize + 1

    override fun get(index: Int): TimelineItem {
        if (index < 0 || index >= size) {
            throw IndexOutOfBoundsException("Index: $index, Size: $size")
        }
        return if (index == prefixSize) tail else backingPrefix[index]
    }
}

internal fun List<TimelineItem>.replaceTail(newTail: TimelineItem): List<TimelineItem> {
    if (isEmpty()) return listOf(newTail)
    return if (this is TailReplacedTimelineList) {
        TailReplacedTimelineList(
            backingPrefix = backingPrefix,
            prefixSize = prefixSize,
            tail = newTail,
        )
    } else {
        TailReplacedTimelineList(
            backingPrefix = this,
            prefixSize = size - 1,
            tail = newTail,
        )
    }
}

internal fun List<TimelineItem>.sharesPrefixWith(other: List<TimelineItem>): Boolean {
    if (this.size != other.size || this.isEmpty()) return false
    if (this is TailReplacedTimelineList && other is TailReplacedTimelineList) {
        return this.backingPrefix === other.backingPrefix && this.prefixSize == other.prefixSize
    }
    if (other is TailReplacedTimelineList && other.backingPrefix === this && other.prefixSize == this.size - 1) {
        return true
    }
    if (this is TailReplacedTimelineList && this.backingPrefix === other && this.prefixSize == other.size - 1) {
        return true
    }
    return false
}

internal fun isSingleTailReferenceUpdate(
    prev: List<TimelineItem>,
    next: List<TimelineItem>,
): Boolean {
    if (prev.size != next.size || prev.isEmpty()) return false
    val lastIdx = next.size - 1
    if (prev[lastIdx] === next[lastIdx]) return false
    if (prev.sharesPrefixWith(next)) return true
    for (i in 0 until lastIdx) {
        if (prev[i] !== next[i]) return false
    }
    return true
}

private class TailOverlayMap(
    private val prefix: Map<String, String>,
    private val tailKey: String,
    private val tailValue: String,
) : AbstractMap<String, String>() {
    override val size: Int
        get() = prefix.size + 1

    override fun containsKey(key: String): Boolean =
        key == tailKey || prefix.containsKey(key)

    override fun get(key: String): String? =
        if (key == tailKey) tailValue else prefix[key]

    override val entries: Set<Map.Entry<String, String>>
        get() = object : AbstractSet<Map.Entry<String, String>>() {
            override val size: Int
                get() = prefix.size + 1

            override fun iterator(): Iterator<Map.Entry<String, String>> =
                object : Iterator<Map.Entry<String, String>> {
                    private val prefixIterator = prefix.entries.iterator()
                    private var tailYielded = false

                    override fun hasNext(): Boolean = prefixIterator.hasNext() || !tailYielded

                    override fun next(): Map.Entry<String, String> {
                        if (prefixIterator.hasNext()) return prefixIterator.next()
                        if (!tailYielded) {
                            tailYielded = true
                            return SimpleImmutableEntry(tailKey, tailValue)
                        }
                        throw NoSuchElementException()
                    }
                }
        }
}

private class TailAppendedList<T>(
    private val prefix: List<T>,
    private val suffix: List<T>,
) : AbstractList<T>(), RandomAccess {
    override val size: Int = prefix.size + suffix.size

    override fun get(index: Int): T {
        if (index < 0 || index >= size) {
            throw IndexOutOfBoundsException("Index: $index, Size: $size")
        }
        return if (index < prefix.size) prefix[index] else suffix[index - prefix.size]
    }
}

/**
 * Incrementally maintains deterministic `fp:<role>:<sha256_16>:<occ>` message IDs for a timeline.
 *
 * Unchanged items that keep the exact same immutable [TimelineItem] instance reference at a given
 * `itemKey` reuse their cached base fingerprint without re-extracting markdown or running SHA-256.
 * Single-tail streaming updates take an O(1) prefix fast path without reallocating full-size maps
 * or rescanning unchanged turns. Occurrence suffixes (`<occ>`) are assigned in timeline order on
 * each changed timeline so prepended transcript pages and duplicate messages match
 * [computeTimelineMessageIds] identically, and keys no longer present in the timeline are evicted
 * immediately.
 */
internal class TimelineMessageIdCache(
    private val baseFingerprintComputer: ((TimelineItem) -> String?)? = null,
) {
    private class CacheEntry(
        val item: TimelineItem,
        val baseFingerprint: String?,
        var lastOcc: Int = -1,
        var lastMessageId: String? = null,
    )

    private val lock = Any()
    private var prefixEntries: Map<String, CacheEntry> = emptyMap()
    private var prefixCounts: Map<String, Int> = emptyMap()
    private var prefixResult: Map<String, String> = emptyMap()
    private var tailEntry: CacheEntry? = null
    private var canUseTailFastPath: Boolean = false
    private var lastTimeline: List<TimelineItem>? = null
    private var lastResult: Map<String, String> = emptyMap()
    private var reusableDigest: MessageDigest? = null
    private var tailFastPathCount: Int = 0

    fun resolve(timeline: List<TimelineItem>): Map<String, String> = synchronized(lock) {
        if (timeline === lastTimeline) return lastResult
        if (timeline.isEmpty()) {
            prefixEntries = emptyMap()
            prefixCounts = emptyMap()
            prefixResult = emptyMap()
            tailEntry = null
            canUseTailFastPath = false
            lastTimeline = timeline
            lastResult = emptyMap()
            return emptyMap()
        }

        val prevTimeline = lastTimeline
        if (canUseTailFastPath && prevTimeline != null && isSingleTailReferenceUpdate(prevTimeline, timeline)) {
            val newTail = timeline[timeline.size - 1]
            val tailKey = newTail.itemKey
            if (!prefixEntries.containsKey(tailKey)) {
                tailFastPathCount++
                val nextTailEntry = if (newTail is TimelineItem.CompactionDivider) {
                    null
                } else {
                    CacheEntry(item = newTail, baseFingerprint = computeBase(newTail))
                }
                val nextResult = buildTailResult(
                    prefixMap = prefixResult,
                    prefixBaseCounts = prefixCounts,
                    entry = nextTailEntry,
                )
                tailEntry = nextTailEntry
                lastTimeline = timeline
                lastResult = nextResult
                return nextResult
            }
        }

        val prevPrefixEntries = prefixEntries
        val prevTailEntry = tailEntry
        val prefixLen = timeline.size - 1
        val capacity = ((timeline.size * 4) / 3 + 1).coerceAtLeast(16)
        val nextPrefixEntries = HashMap<String, CacheEntry>(capacity)
        val nextPrefixCounts = HashMap<String, Int>(capacity)
        val nextPrefixResult = HashMap<String, String>(capacity)
        for (i in 0 until prefixLen) {
            val item = timeline[i]
            if (item is TimelineItem.CompactionDivider) continue
            val key = item.itemKey
            val cached = lookupPrevEntry(key, prevPrefixEntries, prevTailEntry)
            val entry = if (cached != null && cached.item === item) {
                cached
            } else {
                CacheEntry(item = item, baseFingerprint = computeBase(item))
            }
            nextPrefixEntries[key] = entry
            val base = entry.baseFingerprint ?: continue
            val occ = nextPrefixCounts.getOrDefault(base, 0)
            nextPrefixCounts[base] = occ + 1
            val messageId = if (entry.lastOcc == occ && entry.lastMessageId != null) {
                entry.lastMessageId!!
            } else {
                "fp:$base:$occ".also {
                    entry.lastOcc = occ
                    entry.lastMessageId = it
                }
            }
            nextPrefixResult[key] = messageId
        }

        val tailItem = timeline[prefixLen]
        val tailKey = tailItem.itemKey
        if (tailItem is TimelineItem.CompactionDivider) {
            prefixEntries = nextPrefixEntries
            prefixCounts = nextPrefixCounts
            prefixResult = nextPrefixResult
            tailEntry = null
            canUseTailFastPath = true
            lastTimeline = timeline
            lastResult = nextPrefixResult
            return nextPrefixResult
        }

        val cachedTail = lookupPrevEntry(tailKey, prevPrefixEntries, prevTailEntry)
        val nextTailEntry = if (cachedTail != null && cachedTail.item === tailItem) {
            cachedTail
        } else {
            CacheEntry(item = tailItem, baseFingerprint = computeBase(tailItem))
        }

        if (nextPrefixEntries.containsKey(tailKey)) {
            // Defensive fallback if duplicate itemKeys ever exist in a synthetic timeline.
            nextPrefixEntries[tailKey] = nextTailEntry
            val base = nextTailEntry.baseFingerprint
            if (base != null) {
                val occ = nextPrefixCounts.getOrDefault(base, 0)
                nextPrefixCounts[base] = occ + 1
                val messageId = if (nextTailEntry.lastOcc == occ && nextTailEntry.lastMessageId != null) {
                    nextTailEntry.lastMessageId!!
                } else {
                    "fp:$base:$occ".also {
                        nextTailEntry.lastOcc = occ
                        nextTailEntry.lastMessageId = it
                    }
                }
                nextPrefixResult[tailKey] = messageId
            }
            prefixEntries = nextPrefixEntries
            prefixCounts = nextPrefixCounts
            prefixResult = nextPrefixResult
            tailEntry = null
            canUseTailFastPath = false
            lastTimeline = timeline
            lastResult = nextPrefixResult
            return nextPrefixResult
        }

        val result = buildTailResult(
            prefixMap = nextPrefixResult,
            prefixBaseCounts = nextPrefixCounts,
            entry = nextTailEntry,
        )
        prefixEntries = nextPrefixEntries
        prefixCounts = nextPrefixCounts
        prefixResult = nextPrefixResult
        tailEntry = nextTailEntry
        canUseTailFastPath = true
        lastTimeline = timeline
        lastResult = result
        return result
    }

    private fun lookupPrevEntry(
        key: String,
        prevPrefix: Map<String, CacheEntry>,
        prevTail: CacheEntry?,
    ): CacheEntry? {
        if (prevTail != null && prevTail.item.itemKey == key) return prevTail
        return prevPrefix[key]
    }

    private fun buildTailResult(
        prefixMap: Map<String, String>,
        prefixBaseCounts: Map<String, Int>,
        entry: CacheEntry?,
    ): Map<String, String> {
        val base = entry?.baseFingerprint ?: return prefixMap
        val occ = prefixBaseCounts.getOrDefault(base, 0)
        val messageId = if (entry.lastOcc == occ && entry.lastMessageId != null) {
            entry.lastMessageId!!
        } else {
            "fp:$base:$occ".also {
                entry.lastOcc = occ
                entry.lastMessageId = it
            }
        }
        return TailOverlayMap(
            prefix = prefixMap,
            tailKey = entry.item.itemKey,
            tailValue = messageId,
        )
    }

    fun clear() = synchronized(lock) {
        prefixEntries = emptyMap()
        prefixCounts = emptyMap()
        prefixResult = emptyMap()
        tailEntry = null
        canUseTailFastPath = false
        lastTimeline = null
        lastResult = emptyMap()
    }

    internal fun cachedEntryCountForTesting(): Int = synchronized(lock) {
        prefixEntries.size + if (tailEntry != null) 1 else 0
    }

    internal fun tailFastPathCountForTesting(): Int = synchronized(lock) { tailFastPathCount }

    private fun computeBase(item: TimelineItem): String? {
        val custom = baseFingerprintComputer
        if (custom != null) return custom(item)
        val digest = reusableDigest ?: MessageDigest.getInstance("SHA-256").also { reusableDigest = it }
        return computeTimelineItemBaseFingerprint(item, digest)
    }
}

/**
 * Extracts every `::blocks{...}` and plugin board occurrence from a single [TimelineItem.AssistantTurn]
 * in part/segment reading order, preserving the exact occurrence keys and streaming flag semantics of
 * [collectBoardOccurrences].
 */
internal fun extractAssistantTurnBoardOccurrences(
    item: TimelineItem.AssistantTurn,
): List<LivingBoardOccurrence> {
    var occurrences: MutableList<LivingBoardOccurrence>? = null
    for (part in item.parts) {
        when (part) {
            is AssistantTurnPart.ProseSegment -> {
                if (!part.rawText.contains(GenUiDirectiveParser.DIRECTIVE_PREFIX)) continue
                val segments = GenUiDirectiveParser.parse(
                    text = part.rawText,
                    isStreaming = item.isTurnStreaming && !part.isSealed,
                )
                segments.forEachIndexed { segIdx, seg ->
                    if (seg is MessageSegment.GenUiBoard) {
                        val list = occurrences ?: ArrayList<LivingBoardOccurrence>().also { occurrences = it }
                        list.add(
                            LivingBoardOccurrence(
                                occurrenceKey = "${part.partId}_seg_${segIdx}_${seg.blockId}",
                                blockId = seg.blockId,
                            ),
                        )
                    }
                }
            }
            is AssistantTurnPart.PluginBoard -> {
                val list = occurrences ?: ArrayList<LivingBoardOccurrence>().also { occurrences = it }
                list.add(
                    LivingBoardOccurrence(
                        occurrenceKey = "${part.partId}_plugin_${part.blockId}",
                        blockId = part.blockId,
                    ),
                )
            }
            is AssistantTurnPart.ToolGroup -> Unit
        }
    }
    return occurrences ?: emptyList()
}

/**
 * Incrementally maintains ordered [LivingBoardOccurrence] entries for a timeline.
 *
 * Short-circuits in O(1) when given the exact same `timeline` list reference, takes an O(1) prefix
 * fast path when only the final streaming turn changes reference (scanning only newly appended prose
 * suffixes plus a `DIRECTIVE_PREFIX.length - 1` overlap window when no directive exists yet), and
 * reuses cached per-turn occurrences for unchanged [TimelineItem.AssistantTurn] references keyed by
 * `itemKey`. Transcript reading order is preserved across streaming updates and prepended transcript
 * pages, and keys removed from the timeline are evicted immediately.
 */
internal class TimelineBoardOccurrenceCache(
    private val turnOccurrenceExtractor: ((TimelineItem.AssistantTurn) -> List<LivingBoardOccurrence>)? = null,
) {
    private class PartCacheState(
        val part: AssistantTurnPart,
        val partId: String,
        val rawText: String?,
        val textLineageId: Long,
        val isSealed: Boolean,
        val hasDirectivePrefix: Boolean,
        val occurrences: List<LivingBoardOccurrence>,
    )

    private class CacheEntry(
        val item: TimelineItem.AssistantTurn,
        val occurrences: List<LivingBoardOccurrence>,
        val partStates: List<PartCacheState>? = null,
    )

    private val lock = Any()
    private var prefixEntries: Map<String, CacheEntry> = emptyMap()
    private var prefixOccurrences: List<LivingBoardOccurrence> = emptyList()
    private var tailEntry: CacheEntry? = null
    private var canUseTailFastPath: Boolean = false
    private var lastTimeline: List<TimelineItem>? = null
    private var lastResult: List<LivingBoardOccurrence> = emptyList()
    private var resolveCallCount: Int = 0
    private var turnExtractionCount: Int = 0
    private var tailFastPathCount: Int = 0
    private var directiveScanCount: Int = 0
    private var directiveScanCharCount: Long = 0L

    fun resolve(timeline: List<TimelineItem>): List<LivingBoardOccurrence> = synchronized(lock) {
        resolveCallCount++
        if (timeline === lastTimeline) return lastResult
        if (timeline.isEmpty()) {
            prefixEntries = emptyMap()
            prefixOccurrences = emptyList()
            tailEntry = null
            canUseTailFastPath = false
            lastTimeline = timeline
            lastResult = emptyList()
            return emptyList()
        }

        val prevTimeline = lastTimeline
        if (canUseTailFastPath && prevTimeline != null && isSingleTailReferenceUpdate(prevTimeline, timeline)) {
            val newTail = timeline[timeline.size - 1]
            if (newTail !is TimelineItem.AssistantTurn) {
                tailFastPathCount++
                tailEntry = null
                lastTimeline = timeline
                lastResult = prefixOccurrences
                return prefixOccurrences
            }
            val tailKey = newTail.itemKey
            if (!prefixEntries.containsKey(tailKey)) {
                tailFastPathCount++
                val prevTail = tailEntry?.takeIf { it.item.itemKey == tailKey }
                val nextTailEntry = extractTurnEntry(newTail, prevTail)
                val nextResult = combineOccurrences(
                    prefix = prefixOccurrences,
                    prevTailOccurrences = prevTail?.occurrences,
                    nextTailOccurrences = nextTailEntry.occurrences,
                    previousCombined = lastResult,
                )
                tailEntry = nextTailEntry
                lastTimeline = timeline
                lastResult = nextResult
                return nextResult
            }
        }

        val prevPrefixEntries = prefixEntries
        val prevTailEntry = tailEntry
        val prefixLen = timeline.size - 1
        val capacity = ((timeline.size * 4) / 3 + 1).coerceAtLeast(16)
        val nextPrefixEntries = HashMap<String, CacheEntry>(capacity)
        val nextPrefixOccurrences = ArrayList<LivingBoardOccurrence>()
        for (i in 0 until prefixLen) {
            val item = timeline[i]
            if (item !is TimelineItem.AssistantTurn) continue
            val key = item.itemKey
            val cached = lookupPrevEntry(key, prevPrefixEntries, prevTailEntry)
            val entry = if (cached != null && cached.item === item) {
                cached
            } else {
                extractTurnEntry(item, cached)
            }
            nextPrefixEntries[key] = entry
            if (entry.occurrences.isNotEmpty()) {
                nextPrefixOccurrences.addAll(entry.occurrences)
            }
        }

        val tailItem = timeline[prefixLen]
        if (tailItem !is TimelineItem.AssistantTurn) {
            prefixEntries = nextPrefixEntries
            prefixOccurrences = nextPrefixOccurrences
            tailEntry = null
            canUseTailFastPath = true
            lastTimeline = timeline
            lastResult = nextPrefixOccurrences
            return nextPrefixOccurrences
        }

        val tailKey = tailItem.itemKey
        val cachedTail = lookupPrevEntry(tailKey, prevPrefixEntries, prevTailEntry)
        val nextTailEntry = if (cachedTail != null && cachedTail.item === tailItem) {
            cachedTail
        } else {
            extractTurnEntry(tailItem, cachedTail)
        }

        if (nextPrefixEntries.containsKey(tailKey)) {
            nextPrefixEntries[tailKey] = nextTailEntry
            if (nextTailEntry.occurrences.isNotEmpty()) {
                nextPrefixOccurrences.addAll(nextTailEntry.occurrences)
            }
            prefixEntries = nextPrefixEntries
            prefixOccurrences = nextPrefixOccurrences
            tailEntry = null
            canUseTailFastPath = false
            lastTimeline = timeline
            lastResult = nextPrefixOccurrences
            return nextPrefixOccurrences
        }

        val result = combineOccurrences(
            prefix = nextPrefixOccurrences,
            prevTailOccurrences = null,
            nextTailOccurrences = nextTailEntry.occurrences,
            previousCombined = emptyList(),
        )
        prefixEntries = nextPrefixEntries
        prefixOccurrences = nextPrefixOccurrences
        tailEntry = nextTailEntry
        canUseTailFastPath = true
        lastTimeline = timeline
        lastResult = result
        return result
    }

    private fun lookupPrevEntry(
        key: String,
        prevPrefix: Map<String, CacheEntry>,
        prevTail: CacheEntry?,
    ): CacheEntry? {
        if (prevTail != null && prevTail.item.itemKey == key) return prevTail
        return prevPrefix[key]
    }

    private fun combineOccurrences(
        prefix: List<LivingBoardOccurrence>,
        prevTailOccurrences: List<LivingBoardOccurrence>?,
        nextTailOccurrences: List<LivingBoardOccurrence>,
        previousCombined: List<LivingBoardOccurrence>,
    ): List<LivingBoardOccurrence> {
        if (nextTailOccurrences.isEmpty()) return prefix
        if (prefix.isEmpty()) return nextTailOccurrences
        if (prevTailOccurrences != null && prevTailOccurrences == nextTailOccurrences) {
            return previousCombined
        }
        return TailAppendedList(prefix, nextTailOccurrences)
    }

    private fun extractTurnEntry(
        item: TimelineItem.AssistantTurn,
        prevEntry: CacheEntry?,
    ): CacheEntry {
        turnExtractionCount++
        val custom = turnOccurrenceExtractor
        if (custom != null) {
            return CacheEntry(item = item, occurrences = custom(item))
        }
        return extractTurnIncremental(item, prevEntry)
    }

    private fun extractTurnIncremental(
        item: TimelineItem.AssistantTurn,
        prevEntry: CacheEntry?,
    ): CacheEntry {
        val prevParts = prevEntry?.partStates
        val prevStreaming = prevEntry?.item?.isTurnStreaming ?: false
        val partStates = ArrayList<PartCacheState>(item.parts.size)
        var occurrences: MutableList<LivingBoardOccurrence>? = null
        val overlap = GenUiDirectiveParser.DIRECTIVE_PREFIX.length - 1

        for (i in item.parts.indices) {
            val part = item.parts[i]
            val prevState = prevParts?.getOrNull(i)?.takeIf { it.partId == part.partId }
            val state = when (part) {
                is AssistantTurnPart.ProseSegment -> {
                    if (prevState != null &&
                        prevState.part === part &&
                        prevStreaming == item.isTurnStreaming
                    ) {
                        prevState
                    } else if (prevState != null && !prevState.hasDirectivePrefix) {
                        val prevRaw = prevState.rawText.orEmpty()
                        val hasPrefix = when {
                            part.rawText === prevRaw -> false
                            part.appendedFromLineageId != 0L &&
                                part.appendedFromLineageId == prevState.textLineageId &&
                                part.appendedFromLength == prevRaw.length -> {
                                val startIdx = (prevRaw.length - overlap).coerceAtLeast(0)
                                directiveScanCount++
                                directiveScanCharCount += (part.rawText.length - startIdx).coerceAtLeast(0)
                                part.rawText.indexOf(GenUiDirectiveParser.DIRECTIVE_PREFIX, startIdx) >= 0
                            }
                            else -> {
                                directiveScanCount++
                                directiveScanCharCount += part.rawText.length
                                part.rawText.indexOf(GenUiDirectiveParser.DIRECTIVE_PREFIX, 0) >= 0
                            }
                        }
                        if (!hasPrefix) {
                            PartCacheState(
                                part = part,
                                partId = part.partId,
                                rawText = part.rawText,
                                textLineageId = part.textLineageId,
                                isSealed = part.isSealed,
                                hasDirectivePrefix = false,
                                occurrences = emptyList(),
                            )
                        } else {
                            PartCacheState(
                                part = part,
                                partId = part.partId,
                                rawText = part.rawText,
                                textLineageId = part.textLineageId,
                                isSealed = part.isSealed,
                                hasDirectivePrefix = true,
                                occurrences = parseProseOccurrences(part, item.isTurnStreaming),
                            )
                        }
                    } else {
                        val hasPrefix = if (prevState != null && prevState.hasDirectivePrefix &&
                            part.appendedFromLineageId != 0L &&
                            part.appendedFromLineageId == prevState.textLineageId
                        ) {
                            true
                        } else {
                            directiveScanCount++
                            directiveScanCharCount += part.rawText.length
                            part.rawText.indexOf(GenUiDirectiveParser.DIRECTIVE_PREFIX, 0) >= 0
                        }
                        val partOcc = if (hasPrefix) {
                            parseProseOccurrences(part, item.isTurnStreaming)
                        } else {
                            emptyList()
                        }
                        PartCacheState(
                            part = part,
                            partId = part.partId,
                            rawText = part.rawText,
                            textLineageId = part.textLineageId,
                            isSealed = part.isSealed,
                            hasDirectivePrefix = hasPrefix,
                            occurrences = partOcc,
                        )
                    }
                }
                is AssistantTurnPart.PluginBoard -> {
                    if (prevState != null && prevState.part === part) {
                        prevState
                    } else {
                        PartCacheState(
                            part = part,
                            partId = part.partId,
                            rawText = null,
                            textLineageId = 0L,
                            isSealed = true,
                            hasDirectivePrefix = false,
                            occurrences = listOf(
                                LivingBoardOccurrence(
                                    occurrenceKey = "${part.partId}_plugin_${part.blockId}",
                                    blockId = part.blockId,
                                ),
                            ),
                        )
                    }
                }
                is AssistantTurnPart.ToolGroup -> {
                    if (prevState != null && prevState.part === part) {
                        prevState
                    } else {
                        PartCacheState(
                            part = part,
                            partId = part.partId,
                            rawText = null,
                            textLineageId = 0L,
                            isSealed = true,
                            hasDirectivePrefix = false,
                            occurrences = emptyList(),
                        )
                    }
                }
            }
            partStates.add(state)
            if (state.occurrences.isNotEmpty()) {
                val list = occurrences ?: ArrayList<LivingBoardOccurrence>().also { occurrences = it }
                list.addAll(state.occurrences)
            }
        }
        return CacheEntry(
            item = item,
            occurrences = occurrences ?: emptyList(),
            partStates = partStates,
        )
    }

    private fun parseProseOccurrences(
        part: AssistantTurnPart.ProseSegment,
        isTurnStreaming: Boolean,
    ): List<LivingBoardOccurrence> {
        val segments = GenUiDirectiveParser.parse(
            text = part.rawText,
            isStreaming = isTurnStreaming && !part.isSealed,
        )
        var list: MutableList<LivingBoardOccurrence>? = null
        segments.forEachIndexed { segIdx, seg ->
            if (seg is MessageSegment.GenUiBoard) {
                val target = list ?: ArrayList<LivingBoardOccurrence>().also { list = it }
                target.add(
                    LivingBoardOccurrence(
                        occurrenceKey = "${part.partId}_seg_${segIdx}_${seg.blockId}",
                        blockId = seg.blockId,
                    ),
                )
            }
        }
        return list ?: emptyList()
    }

    fun resolveKeys(timeline: List<TimelineItem>): Set<String> =
        resolve(timeline).mapTo(LinkedHashSet()) { it.occurrenceKey }

    fun clear() = synchronized(lock) {
        prefixEntries = emptyMap()
        prefixOccurrences = emptyList()
        tailEntry = null
        canUseTailFastPath = false
        lastTimeline = null
        lastResult = emptyList()
    }

    internal fun cachedEntryCountForTesting(): Int = synchronized(lock) {
        prefixEntries.size + if (tailEntry != null) 1 else 0
    }

    internal fun resolveCallCountForTesting(): Int = synchronized(lock) { resolveCallCount }

    internal fun turnExtractionCountForTesting(): Int = synchronized(lock) { turnExtractionCount }

    internal fun tailFastPathCountForTesting(): Int = synchronized(lock) { tailFastPathCount }

    internal fun directiveScanCountForTesting(): Int = synchronized(lock) { directiveScanCount }

    internal fun directiveScanCharCountForTesting(): Long = synchronized(lock) { directiveScanCharCount }
}

@Immutable
data class DraftImageAttachment(
    val localId: String,
    val displayName: String,
    val mime: String,
    val previewUriString: String? = null,
    val isUploading: Boolean = false,
    val remoteAttachment: CanonicalAttachment? = null,
    val error: String? = null,
    val isFileAttachment: Boolean = false,
    val sizeBytes: Long? = null,
    val fileRefText: String? = null,
) {
    override fun toString(): String =
        "DraftImageAttachment(localId=$localId, displayName=$displayName, mime=$mime, " +
            "previewUriString=[REDACTED], isUploading=$isUploading, remotePath=${remoteAttachment?.path}, " +
            "isFileAttachment=$isFileAttachment, sizeBytes=$sizeBytes, hasFileRef=${!fileRefText.isNullOrBlank()})"
}

enum class ToolExecutionStatus {
    GENERATING,
    RUNNING,
    COMPLETED,
    FAILED,
}

internal fun isAgentPingToolName(name: String): Boolean {
    val normalized = name.trim().lowercase()
    return normalized == "agent.ping" || normalized == "agent_ping"
}

internal fun isDelegateTaskToolName(name: String): Boolean {
    val normalized = name.trim().lowercase()
    return normalized == "delegate_task" || normalized == "delegate.task"
}

@Immutable
data class DelegateSubtaskItem(
    val key: String,
    val goal: String,
    val subagentId: String? = null,
    val childSessionId: String? = null,
    val model: String? = null,
    val status: ToolExecutionStatus = ToolExecutionStatus.RUNNING,
    val summary: String? = null,
    val durationSeconds: Double? = null,
    val toolCount: Int? = null,
    val depth: Int = 0,
)

@Immutable
data class DelegateTaskMeta(
    val tasks: List<DelegateSubtaskItem> = emptyList(),
)

@Immutable
data class AgentPingToolMeta(
    val targetProfile: String,
    val question: String = "",
    val contextSummary: String? = null,
    val readOnly: Boolean = true,
    val callChain: List<String> = emptyList(),
    val pingSessionId: String? = null,
)

@Immutable
data class ToolCallItem(
    val id: String,
    val name: String,
    val argSummary: String = "",
    val status: ToolExecutionStatus = ToolExecutionStatus.RUNNING,
    val durationSeconds: Double? = null,
    val progressPercent: Int? = null,
    val outputPreview: String? = null,
    val pingMeta: AgentPingToolMeta? = null,
    val startedAtMs: Long? = null,
    val inputText: String? = null,
    val inlineDiff: String? = null,
    val delegateMeta: DelegateTaskMeta? = null,
    val rowId: Long? = null,
    val outputTruncated: Boolean = false,
    val fullOutput: String? = null,
    val isLoadingFullOutput: Boolean = false,
    val fullOutputError: String? = null,
) {
    val isRunning: Boolean
        get() = status == ToolExecutionStatus.GENERATING || status == ToolExecutionStatus.RUNNING

    val isAgentPing: Boolean
        get() = pingMeta != null || isAgentPingToolName(name)

    val isDelegateTask: Boolean
        get() = delegateMeta != null || isDelegateTaskToolName(name)

    val effectiveOutput: String?
        get() = fullOutput?.takeIf { it.isNotBlank() } ?: outputPreview

    val needsFullOutputFetch: Boolean
        get() = outputTruncated && fullOutput == null
}

@Immutable
sealed interface AssistantTurnPart {
    val partId: String

    @Immutable
    data class ProseSegment(
        override val partId: String,
        val segmentIndex: Int,
        val rawText: String,
        val isSealed: Boolean = false,
    ) : AssistantTurnPart {
        internal val textLineageId: Long = nextLineageId.incrementAndGet()
        internal var appendedFromLineageId: Long = 0L
            private set
        internal var appendedFromLength: Int = 0
            private set

        internal fun withAppendedDelta(delta: String): ProseSegment {
            if (delta.isEmpty()) return this
            val next = copy(rawText = rawText + delta)
            next.appendedFromLineageId = textLineageId
            next.appendedFromLength = rawText.length
            return next
        }

        private companion object {
            val nextLineageId = AtomicLong(0L)
        }
    }

    @Immutable
    data class ToolGroup(
        override val partId: String,
        val tools: List<ToolCallItem>,
    ) : AssistantTurnPart {
        val runningCount: Int
            get() = tools.count { it.isRunning }

        val completedCount: Int
            get() = tools.size - runningCount

        val hasFailed: Boolean
            get() = tools.any { it.status == ToolExecutionStatus.FAILED }

        val totalDurationSeconds: Double?
            get() {
                val durations = tools.mapNotNull { it.durationSeconds }
                return if (durations.isEmpty()) null else durations.sum()
            }

        val activeToolName: String
            get() = tools.lastOrNull { it.isRunning }?.name
                ?: tools.lastOrNull()?.name.orEmpty()
    }

    @Immutable
    data class PluginBoard(
        override val partId: String,
        val blockId: String,
    ) : AssistantTurnPart
}

@Immutable
sealed interface TimelineItem {
    val itemKey: String

    @Immutable
    data class CompactionDivider(
        override val itemKey: String,
        val compactedMessages: Int? = null,
    ) : TimelineItem

    @Immutable
    data class UserMessage(
        override val itemKey: String,
        val text: String,
        val attachments: List<CanonicalAttachment> = emptyList(),
        val rowId: Long? = null,
        val isSteer: Boolean = false,
        val submissionId: String? = null,
    ) : TimelineItem

    @Immutable
    data class AssistantTurn(
        override val itemKey: String,
        val turnId: String,
        val reasoning: String = "",
        val isReasoningStreaming: Boolean = false,
        val isTurnStreaming: Boolean = false,
        val parts: List<AssistantTurnPart> = emptyList(),
        val turnError: String? = null,
        val memoryUpdateNote: String? = null,
    ) : TimelineItem
}

@Immutable
data class ContextUsageSummary(
    val contextPercent: Int? = null,
    val contextUsedTokens: Long? = null,
    val contextMaxTokens: Long? = null,
    val promptTokens: Long = 0L,
    val completionTokens: Long = 0L,
    val model: String = "",
) {
    val resolvedPercent: Int?
        get() {
            if (contextPercent != null) return contextPercent.coerceIn(0, 100)
            val used = contextUsedTokens
            val max = contextMaxTokens
            if (used != null && max != null && max > 0L) {
                return ((used * 100L) / max).toInt().coerceIn(0, 100)
            }
            return null
        }

    val badgeLabel: String?
        get() {
            val pct = resolvedPercent
            val used = contextUsedTokens?.takeIf { it > 0L } ?: (promptTokens + completionTokens).takeIf { it > 0L }
            return when {
                used != null && pct != null -> "${formatCompactTokens(used)} · $pct%"
                pct != null -> "$pct%"
                used != null -> "${formatCompactTokens(used)} tok"
                else -> null
            }
        }

    companion object {
        fun formatCompactTokens(tokens: Long): String = when {
            tokens >= 1_000_000L -> String.format(java.util.Locale.US, "%.1fM", tokens / 1_000_000.0)
            tokens >= 1_000L -> "${(tokens + 500L) / 1_000L}k"
            else -> tokens.toString()
        }
    }
}

/**
 * Deep link `OpenBrowserHandoff` hand-off (`P5-5B`): the Active Chat opens `LiveBrowserSheet` for the
 * matching pending `browser.handoff` request once it appears, then consumes this marker.
 */
@Immutable
data class BrowserHandoffAutoOpen(
    val sessionId: String,
    val requestId: String,
    val browserSessionId: String,
)

@Immutable
data class ChatThreadUiState(
    val machineId: String = "",
    val activeMachine: MachineEntity? = null,
    val profileName: String = "default",
    val activeSessionId: String? = null,
    val storedSessionId: String? = null,
    val sessionTitle: String = "",
    val modelLabel: String = "",
    val agentDisplayName: String = "Default",
    val agentShapeId: AgentShapeId = AgentShapeId.DEFAULT,
    val genUiTarget: GenUiGatewayTarget? = null,
    val connectionStatus: ConnectionStatus = ConnectionStatus.Disconnected,
    val isCreatingSession: Boolean = false,
    val isLoadingTranscript: Boolean = false,
    val isShowingCachedTranscript: Boolean = false,
    val cachedTranscriptUpdatedAtEpochMs: Long? = null,
    val transcriptLoadError: String? = null,
    val isLoadingOlderTranscript: Boolean = false,
    val nextTranscriptCursor: String? = null,
    val isRunning: Boolean = false,
    val waitElapsedSeconds: Int? = null,
    val isTurnStalled: Boolean = false,
    val fallbackCandidates: List<FallbackModelCandidate> = emptyList(),
    val pendingDeferredSwitch: PendingDeferredSwitch? = null,
    val authorityEpoch: Long = 0L,
    val executionGeneration: Long = 0L,
    val queueHeld: Boolean? = null,
    val pendingAdmissions: List<CanonicalPendingAdmission> = emptyList(),
    val timeline: List<TimelineItem> = emptyList(),
    val messageIdsByItemKey: Map<String, String> = emptyMap(),
    val pendingOutbox: List<PendingSubmissionEntity> = emptyList(),
    val draftText: String = "",
    val draftAttachments: List<DraftImageAttachment> = emptyList(),
    val usageSummary: ContextUsageSummary = ContextUsageSummary(),
    val inlineServerRequests: List<PendingServerRequest> = emptyList(),
    val inlineConnectionOperations: List<PendingConnectionOperation> = emptyList(),
    val browserHandoffAutoOpen: BrowserHandoffAutoOpen? = null,
    val activeSecretRequest: PendingServerRequest? = null,
    val statusCaption: String? = null,
    val notice: HubNotice? = null,
    val modelProviders: List<ModelOptionProvider> = emptyList(),
    val activeProviderSlug: String = "",
    val reasoningEffort: String = "",
    val reasoningEffortWire: String = "",
    val isLoadingModels: Boolean = false,
    val isSwitchingModel: Boolean = false,
    val isSwitchingReasoning: Boolean = false,
    val pendingExpensiveModelConfirmation: PendingModelSwitchConfirmation? = null,
    val slashSuggestions: List<SlashCompletionItem> = emptyList(),
    val slashReplaceFrom: Int? = null,
    val contextBreakdown: SessionContextBreakdownResult? = null,
    val isLoadingContextBreakdown: Boolean = false,
    val isCompactingContext: Boolean = false,
    val rollbackState: RollbackListResult? = null,
    val isLoadingCheckpoints: Boolean = false,
    val isRestoringCheckpoint: Boolean = false,
    val exportedMarkdownEvent: SessionExportResult? = null,
    val isCanonicalTeammateThread: Boolean = false,
    val routineDeliveries: List<InboxItem> = emptyList(),
    val unreadRoutineCount: Int = 0,
    val sessionCwd: String? = null,
    val sessionWorkspace: String? = null,
    val sessionProjectName: String? = null,
    val availableProfiles: List<AgentProfileEntity> = emptyList(),
    val activeSubagents: List<SubagentSnapshot> = emptyList(),
    val quickPhrases: List<QuickPhrase> = emptyList(),
    val armedInstruction: QuickPhrase? = null,
    val starredMessageIds: Set<String> = emptySet(),
    val sessionStarredMessages: List<StarredMessageRecord> = emptyList(),
    val pendingScrollToMessageId: String? = null,
    val pendingScrollToRowId: Long? = null,
    val isFindBarOpen: Boolean = false,
    val findQuery: String = "",
    val findCommittedQuery: String = "",
    val findMatches: List<ChatFindMatch> = emptyList(),
    val findActiveMatchIndex: Int = -1,
    val findFocusPulseNonce: Int = 0,
    val isAutoSearchingOlderForFind: Boolean = false,
) {
    val findMatchCount: Int
        get() = findMatches.size

    val findActiveMatch: ChatFindMatch?
        get() = findMatches.getOrNull(findActiveMatchIndex)

    val findActiveMatchItemKey: String?
        get() = findActiveMatch?.itemKey

    val findCounterLabel: String
        get() = when {
            findCommittedQuery.isBlank() -> ""
            findMatches.isEmpty() -> "0 of 0"
            else -> "${(findActiveMatchIndex.coerceIn(0, findMatches.lastIndex)) + 1} of ${findMatches.size}"
        }
    val sessionSettingsKey: String?
        get() {
            val sid = storedSessionId?.takeIf { it.isNotBlank() }
                ?: activeSessionId?.takeIf { it.isNotBlank() }
                ?: return null
            val machine = machineId.takeIf { it.isNotBlank() } ?: return null
            return "$machine::$profileName::$sid"
        }

    fun formatHeaderLocation(showWorkspaceLocation: Boolean): String? =
        if (showWorkspaceLocation) {
            val raw = sessionCwd?.takeIf { it.isNotBlank() }
                ?: sessionWorkspace?.takeIf { it.isNotBlank() }
                ?: return null
            collapseHomePrefix(raw)
        } else {
            sessionProjectName?.takeIf { it.isNotBlank() }
        }

    val hasActiveSession: Boolean
        get() = !activeSessionId.isNullOrBlank() || isCreatingSession

    val canLoadOlderTranscript: Boolean
        get() = !nextTranscriptCursor.isNullOrBlank()

    val statusNotice: String?
        get() = notice?.message

    val statusNoticeIsError: Boolean
        get() = notice?.isError ?: true

    val readyAttachments: List<CanonicalAttachment>
        get() = draftAttachments.mapNotNull { it.remoteAttachment }

    val hasReadyAttachments: Boolean
        get() = draftAttachments.any {
            !it.isUploading && (it.remoteAttachment != null || !it.fileRefText.isNullOrBlank())
        }

    val hasUploadingAttachment: Boolean
        get() = draftAttachments.any { it.isUploading }

    val modelShortLabel: String
        get() = modelLabel.substringAfterLast('/').ifBlank { "default" }

    val nextFallbackCandidate: FallbackModelCandidate?
        get() {
            val currentFull = modelLabel.trim()
            val currentShort = currentFull.substringAfterLast('/')
            return fallbackCandidates.firstOrNull { candidate ->
                val cid = candidate.modelId.trim()
                val cShort = cid.substringAfterLast('/')
                cid.isNotEmpty() &&
                    !cid.equals(currentFull, ignoreCase = true) &&
                    (currentShort.isEmpty() || !cShort.equals(currentShort, ignoreCase = true))
            }
        }

    val currentModelCapabilities: ModelCapabilities?
        get() {
            val normalizedModel = modelLabel.trim()
            if (normalizedModel.isEmpty()) return null
            val preferredProvider = modelProviders.firstOrNull {
                activeProviderSlug.isNotBlank() && it.slug.equals(activeProviderSlug, ignoreCase = true)
            }
            val orderedProviders = if (preferredProvider != null) {
                listOf(preferredProvider) + modelProviders.filterNot { it === preferredProvider }
            } else {
                modelProviders
            }
            val bareModel = normalizedModel.substringAfterLast('/')
            for (provider in orderedProviders) {
                provider.capabilities[normalizedModel]?.let { return it }
                provider.capabilities[bareModel]?.let { return it }
                provider.capabilities.entries.firstOrNull { (key, _) ->
                    key.equals(normalizedModel, ignoreCase = true) ||
                        key.equals(bareModel, ignoreCase = true) ||
                        key.substringAfterLast('/').equals(bareModel, ignoreCase = true)
                }?.let { return it.value }
            }
            return null
        }

    val availableReasoningEfforts: List<String>?
        get() = ReasoningEffortLadder.availableLevelsFor(currentModelCapabilities)

    val reasoningBadgeLabel: String?
        get() {
            val norm = ReasoningEffortLadder.normalizeForDisplay(reasoningEffort)
            if (norm.isEmpty()) return null
            return ReasoningEffortLadder.badgeLabel(norm, reasoningEffortWire)
        }
}

@Immutable
data class FallbackModelCandidate(
    val modelId: String,
    val providerSlug: String? = null,
) {
    val shortLabel: String
        get() = modelId.substringAfterLast('/').ifBlank { modelId }
}

@Immutable
data class PendingDeferredSwitch(
    val modelId: String? = null,
    val providerSlug: String? = null,
    val reasoningEffort: String? = null,
    val hasReasoningOverride: Boolean = false,
) {
    val hasAny: Boolean
        get() = !modelId.isNullOrBlank() || hasReasoningOverride

    val summaryLabel: String
        get() = buildList {
            modelId?.trim()?.takeIf { it.isNotEmpty() }?.let { raw ->
                add(raw.substringAfterLast('/').ifBlank { raw })
            }
            if (hasReasoningOverride) {
                val norm = ReasoningEffortLadder.normalizeForDisplay(reasoningEffort)
                add(if (norm.isEmpty()) "Default thinking" else ReasoningEffortLadder.shortLabel(norm))
            }
        }.joinToString(" · ")
}

@Immutable
data class PendingModelSwitchConfirmation(
    val modelId: String,
    val providerSlug: String?,
    val message: String,
    val confirmToken: String? = null,
)

/**
 * Classifies cached [SessionSummaryEntity] rows so the Chats hub defaults strictly to interactive
 * user chats on the active profile while exposing explicit filter chips for cron runs and
 * external/messaging/automated sessions. Interactive 1-on-1 "Bot Chat" / canonical teammate
 * sessions remain visible in their bot's chat list while `"Group:"` rooms stay filtered out.
 */
object SessionCategoryClassifier {
    private val EXTERNAL_CHANNEL_LABELS: Map<String, String> = mapOf(
        "telegram" to "Telegram",
        "discord" to "Discord",
        "slack" to "Slack",
        "whatsapp" to "WhatsApp",
        "whatsapp_cloud" to "WhatsApp",
        "matrix" to "Matrix",
        "signal" to "Signal",
        "teams" to "Teams",
        "mattermost" to "Mattermost",
        "email" to "Email",
        "sms" to "SMS",
        "irc" to "IRC",
        "line" to "LINE",
        "simplex" to "SimpleX",
        "bluebubbles" to "iMessage",
        "googlechat" to "Google Chat",
        "google_chat" to "Google Chat",
        "weixin" to "WeChat",
        "wecom" to "WeCom",
        "qqbot" to "QQ",
        "yuanbao" to "Yuanbao",
        "dingtalk" to "DingTalk",
        "feishu" to "Feishu",
        "homeassistant" to "Home Assistant",
        "webhook" to "Webhook",
        "api_server" to "API",
        "ntfy" to "ntfy",
        "photon" to "Photon",
        "buzz" to "Buzz",
        "raft" to "Raft",
    )

    private val INTERNAL_AUTOMATED_SOURCES: Set<String> = setOf(
        "bot",
        "bot_room",
        "kanban",
        "oneshot",
        "subagent",
        "tool",
        "curator",
        "a2a",
    )

    fun externalChannelLabel(
        source: String?,
        sessionId: String = "",
    ): String? {
        val normalizedSource = source?.trim()?.lowercase().orEmpty()
        EXTERNAL_CHANNEL_LABELS[normalizedSource]?.let { return it }
        val normalizedId = sessionId.trim().lowercase()
        return when {
            normalizedId.startsWith("tg_") -> "Telegram"
            normalizedId.startsWith("discord_") -> "Discord"
            normalizedId.startsWith("slack_") -> "Slack"
            normalizedId.startsWith("wa_") -> "WhatsApp"
            normalizedId.startsWith("matrix_") -> "Matrix"
            normalizedId.startsWith("signal_") -> "Signal"
            normalizedId.startsWith("email_") -> "Email"
            normalizedId.startsWith("hook_") -> "Webhook"
            else -> null
        }
    }

    fun isExternalChannel(session: SessionSummaryEntity): Boolean =
        externalChannelLabel(session.source, session.sessionId) != null

    fun isInternalAutomated(session: SessionSummaryEntity): Boolean =
        isInternalAutomated(source = session.source, title = session.title)

    fun isInternalAutomated(source: String?, title: String): Boolean {
        val normalizedSource = source?.trim()?.lowercase().orEmpty()
        if (normalizedSource in INTERNAL_AUTOMATED_SOURCES) return true
        return title.trim().startsWith("Group:", ignoreCase = true)
    }

    fun isCron(session: SessionSummaryEntity): Boolean =
        isCron(source = session.source, sessionId = session.sessionId)

    fun isCron(source: String?, sessionId: String): Boolean {
        val normalizedSource = source?.trim()?.lowercase().orEmpty()
        return normalizedSource == "cron" || sessionId.startsWith("cron_", ignoreCase = true)
    }

    fun isBot(session: SessionSummaryEntity): Boolean =
        isBot(source = session.source, title = session.title)

    fun isBot(source: String?, title: String): Boolean {
        val normalizedSource = source?.trim()?.lowercase().orEmpty()
        if (normalizedSource in EXTERNAL_CHANNEL_LABELS || normalizedSource in INTERNAL_AUTOMATED_SOURCES) {
            return true
        }
        val trimmedTitle = title.trim()
        return trimmedTitle.startsWith("Group:", ignoreCase = true)
    }
}

private val HOME_PREFIX_REGEX = Regex("""^/(?:var/home|home|Users)/[^/]+(/.*)?$""")

private fun collapseHomePrefix(path: String): String {
    val trimmed = path.trim()
    val match = HOME_PREFIX_REGEX.matchEntire(trimmed) ?: return trimmed
    val suffix = match.groupValues[1]
    return if (suffix.isEmpty()) "~" else "~$suffix"
}
