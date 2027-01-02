package app.pixelmark.hylo.ui.agents

import androidx.compose.runtime.Immutable
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.protocol.AgentPluginHubItem
import app.pixelmark.hylo.core.protocol.ApprovalRuleItem
import app.pixelmark.hylo.core.protocol.ApprovalRuleSimulateResponse
import app.pixelmark.hylo.core.protocol.AuxiliaryTaskSlot
import app.pixelmark.hylo.core.protocol.CredentialPoolProvider
import app.pixelmark.hylo.core.protocol.DEFAULT_TIER0_PROTECTED_FLOOR
import app.pixelmark.hylo.core.protocol.InstalledSkillItem
import app.pixelmark.hylo.core.protocol.McpOAuthFlowSnapshot
import app.pixelmark.hylo.core.protocol.McpProbeTool
import app.pixelmark.hylo.core.protocol.McpServerConfigItem
import app.pixelmark.hylo.core.protocol.McpServerLiveStatusItem
import app.pixelmark.hylo.core.protocol.MoaConfigResponse
import app.pixelmark.hylo.core.protocol.ModelInfoResponse
import app.pixelmark.hylo.core.protocol.ModelOptionProvider
import app.pixelmark.hylo.core.protocol.ProfileCanonicalSession
import app.pixelmark.hylo.core.protocol.RoomContext
import app.pixelmark.hylo.core.protocol.RoomDescriptor
import app.pixelmark.hylo.core.protocol.RoomDriverStatus
import app.pixelmark.hylo.core.protocol.RoomEvent
import app.pixelmark.hylo.core.protocol.SkillHubMeta
import app.pixelmark.hylo.core.protocol.SkillHubUpdateEntry
import app.pixelmark.hylo.core.protocol.ToolsetSummaryItem
import app.pixelmark.hylo.ui.common.HubNotice
import app.pixelmark.hylo.core.protocol.UsageBarsResult

enum class AgentsStudioTab(val label: String) {
    AGENTS("Agents"),
    ROOMS("Rooms"),
    MODELS("Models"),
    CAPABILITIES("Tools"),
}

enum class CapabilitiesSubTab(val label: String) {
    SKILLS("Skills"),
    TOOLSETS("Toolsets"),
    PLUGINS("Plugins"),
    MCP("MCP"),
}

object AgentsStudioTestTags {
    const val STUDIO_ROOT = "agents_studio_root"
    const val TAB_PREFIX = "agents_studio_tab_"
    const val CAP_SUBTAB_PREFIX = "agents_cap_subtab_"

    // Pillar 1: Agents CRUD & Identity
    const val AGENT_HERO_CARD = "agent_hero_card"
    const val AGENT_ROW_PREFIX = "agent_row_"
    const val AGENT_CREATE_BUTTON = "agent_create_button"
    const val AGENT_IMPORT_BUTTON = "agent_import_button"
    const val AGENT_SOUL_BUTTON = "agent_soul_button"
    const val AGENT_IDENTITY_BUTTON = "agent_identity_button"
    const val AGENT_BOT_CHAT_BUTTON = "agent_bot_chat_button"
    const val AGENT_EXPORT_BUTTON = "agent_export_button"
    const val AGENT_RENAME_BUTTON = "agent_rename_button"
    const val AGENT_DELETE_BUTTON = "agent_delete_button"
    const val AGENT_SOUL_EDITOR_INPUT = "agent_soul_editor_input"
    const val AGENT_SOUL_SAVE_BUTTON = "agent_soul_save_button"
    const val AGENT_CREATE_NAME_INPUT = "agent_create_name_input"
    const val AGENT_CREATE_CONFIRM_BUTTON = "agent_create_confirm_button"
    const val AGENT_SHAPE_OPTION_PREFIX = "agent_shape_option_"
    const val AGENT_SEED_OPTION_PREFIX = "agent_seed_option_"

    // Pillar 2: Multi-Bot Group Rooms
    const val ROOMS_CREATE_BUTTON = "rooms_create_button"
    const val ROOM_ROW_PREFIX = "room_row_"
    const val ROOM_STAGE = "room_stage"
    const val ROOM_BACK_BUTTON = "room_back_button"
    const val ROOM_COMPOSER_INPUT = "room_composer_input"
    const val ROOM_SEND_BUTTON = "room_send_button"
    const val ROOM_STOP_BUTTON = "room_stop_button"
    const val ROOM_MEMBERS_BUTTON = "room_members_button"
    const val ROOM_APPROVE_ONCE_PREFIX = "room_approve_once_"
    const val ROOM_APPROVE_DENY_PREFIX = "room_approve_deny_"
    const val ROOM_CREATE_NAME_INPUT = "room_create_name_input"
    const val ROOM_CREATE_MEMBER_PREFIX = "room_create_member_"
    const val ROOM_CREATE_SUBMIT_BUTTON = "room_create_submit_button"
    const val ROOM_ACTIVITY_EMOJI = "agents_room_activity_emoji"

    // Pillar 3: Model & Routing Studio + Quota Rings
    const val QUOTA_RINGS_CARD = "quota_rings_card"
    const val QUOTA_RING_PREFIX = "quota_ring_"
    const val MODELS_MAIN_PICKER_BUTTON = "models_main_picker_button"
    const val MODELS_ADVANCED_TOGGLE = "models_advanced_toggle"
    const val MODELS_AUX_TOGGLE = "models_aux_toggle"
    const val MODELS_FALLBACK_TOGGLE = "models_fallback_toggle"
    const val MODELS_CRED_POOL_TOGGLE = "models_cred_pool_toggle"
    const val MODELS_MOA_TOGGLE = "models_moa_toggle"
    const val MODELS_MOA_AGGREGATOR_PICKER = "models_moa_aggregator_picker"
    const val MODELS_MOA_ADD_REF_BUTTON = "models_moa_add_ref_button"
    const val MODELS_MOA_REF_TOGGLE_PREFIX = "models_moa_ref_toggle_"
    const val MODELS_MOA_REF_REMOVE_PREFIX = "models_moa_ref_remove_"
    const val MODELS_MOA_POLICY_PREFIX = "models_moa_policy_"
    const val MODELS_MOA_SAVE_BUTTON = "models_moa_save_button"
    const val MODELS_CRED_POOL_ADD_BUTTON = "models_cred_pool_add_button"
    const val AGENT_EDIT_MODEL_PICKER = "agent_edit_model_picker"
    const val MODELS_NOUS_ACCOUNT_CARD = "models_nous_account_card"
    const val MODELS_NOUS_SIGN_IN_BUTTON = "models_nous_sign_in_button"
    const val MODELS_NOUS_DISCONNECT_BUTTON = "models_nous_disconnect_button"
    const val MODELS_NOUS_DISCONNECT_CONFIRM_BUTTON = "models_nous_disconnect_confirm_button"
    const val MODELS_NOUS_DEVICE_CODE_CARD = "models_nous_device_code_card"
    const val MODELS_NOUS_PHONE_CONTEXT_BANNER = "models_nous_phone_context_banner"

    // Pillar 4: Capabilities (Skills, Toolsets, Plugins, MCP)
    const val SKILLS_CAROUSEL = "skills_hub_carousel"
    const val SKILLS_SEARCH_INPUT = "skills_search_input"
    const val SKILLS_ROW_PREFIX = "skills_row_"
    const val SKILLS_TOGGLE_PREFIX = "skills_toggle_"
    const val SKILLS_EDITOR_INPUT = "skills_editor_input"
    const val SKILLS_EDITOR_SAVE_BUTTON = "skills_editor_save_button"
    const val TOOLSET_TOGGLE_PREFIX = "toolset_toggle_"
    const val PLUGIN_TOGGLE_PREFIX = "plugin_toggle_"
    const val MCP_ADD_BUTTON = "mcp_add_button"
    const val MCP_RELOAD_BUTTON = "mcp_reload_button"
    const val MCP_ROW_PREFIX = "mcp_row_"
    const val MCP_TEST_BUTTON_PREFIX = "mcp_test_button_"
    const val MCP_OAUTH_BUTTON_PREFIX = "mcp_oauth_button_"

    // Phase 4: Guardrails (approval_rules_v1)
    const val AGENT_GUARDRAILS_BUTTON = "agents_guardrails_button"
    const val GUARDRAILS_SHEET = "agents_guardrails_sheet"
    const val GUARDRAILS_TIER0_CARD = "agents_guardrails_tier0_card"
    const val GUARDRAILS_UNAVAILABLE_BANNER = "agents_guardrails_unavailable"
    const val GUARDRAILS_RULE_ROW_PREFIX = "agents_guardrails_rule_"
    const val GUARDRAILS_RULE_TOGGLE_PREFIX = "agents_guardrails_toggle_"
    const val GUARDRAILS_RULE_DELETE_PREFIX = "agents_guardrails_delete_"
    const val GUARDRAILS_COMPILE_INPUT = "agents_guardrails_compile_input"
    const val GUARDRAILS_COMPILE_BUTTON = "agents_guardrails_compile_button"
    const val GUARDRAILS_COMPILED_PREVIEW = "agents_guardrails_compiled_preview"
    const val GUARDRAILS_SAVE_COMPILED_PREFIX = "agents_guardrails_save_compiled_"
    const val GUARDRAILS_DISMISS_COMPILED_PREFIX = "agents_guardrails_dismiss_compiled_"
    const val GUARDRAILS_SIMULATE_TOGGLE = "agents_guardrails_simulate_toggle"
    const val GUARDRAILS_SIMULATE_INPUT = "agents_guardrails_simulate_input"
    const val GUARDRAILS_SIMULATE_BUTTON = "agents_guardrails_simulate_button"
    const val GUARDRAILS_SIMULATE_RESULT = "agents_guardrails_simulate_result"
}

@Immutable
data class SoulEditorState(
    val profileName: String,
    val displayName: String,
    val content: String = "",
    val existsOnHost: Boolean = false,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val machineId: String = "",
)

@Immutable
data class GuardrailsEditorState(
    val profileName: String,
    val displayName: String,
    val machineId: String = "",
    val isLoading: Boolean = true,
    val isMutating: Boolean = false,
    val unavailableReason: String? = null,
    val errorMessage: String? = null,
    val tier0Summary: List<String> = DEFAULT_TIER0_PROTECTED_FLOOR,
    val rules: List<ApprovalRuleItem> = emptyList(),
    val compileInput: String = "",
    val isCompiling: Boolean = false,
    val compiledProposals: List<ApprovalRuleItem> = emptyList(),
    val compileWarnings: List<String> = emptyList(),
    val compileRejectedTier0: List<String> = emptyList(),
    val isSimulating: Boolean = false,
    val simulationResult: ApprovalRuleSimulateResponse? = null,
)

@Immutable
data class SkillEditorState(
    val skillName: String,
    val content: String = "",
    val category: String = "",
    val isNew: Boolean = false,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val machineId: String = "",
    val profileName: String = "",
)

@Immutable
data class QuotaRingMetric(
    val id: String,
    val label: String,
    val valueLabel: String,
    val progress: Float,
    val subtitle: String = "",
    val isWarning: Boolean = false,
    val groupLabel: String = "",
    val resetLabel: String = "",
    val showProgressBar: Boolean = true,
    val isUnavailable: Boolean = false,
    val isUsedPercent: Boolean = false,
)

@Immutable
data class FallbackProviderEntry(
    val provider: String,
    val model: String,
)

@Immutable
data class MergedMcpServerEntry(
    val config: McpServerConfigItem,
    val liveStatus: McpServerLiveStatusItem? = null,
    val lastTestTools: List<McpProbeTool>? = null,
    val lastTestError: String? = null,
    val isTesting: Boolean = false,
) {
    val name: String get() = config.name
    val enabled: Boolean get() = config.enabled
    val statusLabel: String
        get() = when {
            !config.enabled || liveStatus?.disabled == true -> "disabled"
            liveStatus?.needsAuth == true -> "needs_auth"
            !liveStatus?.status.isNullOrBlank() -> liveStatus!!.status
            else -> "configured"
        }
    val toolCount: Int
        get() = lastTestTools?.size ?: liveStatus?.tools ?: 0
}

@Immutable
data class PendingRoutingModelConfirm(
    val scope: String,
    val provider: String,
    val model: String,
    val task: String,
    val message: String,
    val machineId: String = "",
    val profileName: String = "",
)

@Immutable
data class NousGatewayAccountState(
    val supported: Boolean = false,
    val loggedIn: Boolean = false,
    val accountEmail: String? = null,
    val planName: String? = null,
    val grantExpiresAt: String? = null,
    val grantExpiring: Boolean = false,
    val disconnectable: Boolean = false,
    val disconnectHint: String? = null,
    val isStartingLogin: Boolean = false,
    val activeSessionId: String? = null,
    val userCode: String? = null,
    val launchUrl: String? = null,
    val isDisconnecting: Boolean = false,
    val phoneAccountLabel: String? = null,
    val tokenPreview: String? = null,
    val sourceLabel: String? = null,
    val inheritedFromDefault: Boolean = false,
    val errorMessage: String? = null,
)

@Immutable
data class AgentsStudioUiState(
    val machineId: String = "",
    val machineDisplayName: String = "Hermes host",
    val activeProfileName: String = "default",
    val activeAgentDisplayName: String = "Default",
    val activeAgentShapeId: AgentShapeId = AgentShapeId.DEFAULT,
    val profiles: List<AgentProfileEntity> = emptyList(),
    val canonicalSessionsByProfile: Map<String, ProfileCanonicalSession> = emptyMap(),
    val selectedTab: AgentsStudioTab = AgentsStudioTab.AGENTS,
    val selectedCapabilitiesSubTab: CapabilitiesSubTab = CapabilitiesSubTab.SKILLS,
    val isLoadingProfiles: Boolean = false,
    val isMutatingProfile: Boolean = false,
    val soulEditor: SoulEditorState? = null,
    val guardrailsEditor: GuardrailsEditorState? = null,
    val lastExportedArchivePath: String? = null,

    // Pillar 2: Multi-Bot Group Rooms
    val rooms: List<RoomDescriptor> = emptyList(),
    val isLoadingRooms: Boolean = false,
    val isMutatingRoom: Boolean = false,
    val activeRoom: RoomDescriptor? = null,
    val activeRoomDriverStatus: RoomDriverStatus? = null,
    val activeRoomContext: RoomContext? = null,
    val activeRoomEvents: List<RoomEvent> = emptyList(),
    val activeRoomCursor: Long = 0L,
    val activeRoomThreadId: String = "main",
    val roomDraftText: String = "",
    val isSendingRoomMessage: Boolean = false,

    // Pillar 3: Model & Routing Studio + Live Quota Rings
    val isLoadingModels: Boolean = false,
    val isSavingModels: Boolean = false,
    val modelProviders: List<ModelOptionProvider> = emptyList(),
    val activeModelId: String = "",
    val activeProviderSlug: String = "",
    val modelInfo: ModelInfoResponse? = null,
    val auxiliaryTasks: List<AuxiliaryTaskSlot> = emptyList(),
    val moaConfig: MoaConfigResponse? = null,
    val fallbackProviders: List<FallbackProviderEntry> = emptyList(),
    val credentialPool: List<CredentialPoolProvider> = emptyList(),
    val usageBars: UsageBarsResult? = null,
    val quotaRings: List<QuotaRingMetric> = emptyList(),
    val pendingModelConfirm: PendingRoutingModelConfirm? = null,
    val nousGatewayAccount: NousGatewayAccountState = NousGatewayAccountState(),

    // Pillar 4: Capabilities Hub
    val isLoadingSkills: Boolean = false,
    val installedSkills: List<InstalledSkillItem> = emptyList(),
    val featuredHubSkills: List<SkillHubMeta> = emptyList(),
    val skillHubSearchQuery: String = "",
    val skillHubSearchResults: List<SkillHubMeta> = emptyList(),
    val isSearchingSkillHub: Boolean = false,
    val availableSkillUpdates: List<SkillHubUpdateEntry> = emptyList(),
    val skillEditor: SkillEditorState? = null,
    val activeBackgroundActionLabel: String? = null,

    val isLoadingToolsets: Boolean = false,
    val toolsets: List<ToolsetSummaryItem> = emptyList(),

    val isLoadingPlugins: Boolean = false,
    val plugins: List<AgentPluginHubItem> = emptyList(),

    val isLoadingMcp: Boolean = false,
    val mcpServers: List<MergedMcpServerEntry> = emptyList(),
    val activeMcpOAuthFlow: McpOAuthFlowSnapshot? = null,
    val isReloadingMcp: Boolean = false,

    val notice: HubNotice? = null,
    val pinnedBoardTarget: GenUiGatewayTarget? = null,
    val isPinnedBoardRefreshing: Boolean = false,
    val livingBoardExpandProfile: String? = null,
    val livingBoardExpandToken: Int = 0,
) {
    val activeProfile: AgentProfileEntity?
        get() = profiles.firstOrNull { it.profileName == activeProfileName } ?: profiles.firstOrNull()

    val statusNotice: String?
        get() = notice?.message

    val isErrorNotice: Boolean
        get() = notice?.isError ?: false
}
