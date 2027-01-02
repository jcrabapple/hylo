package app.pixelmark.hylo.ui.shell

import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.PaletteSourceMode
import app.pixelmark.hylo.core.database.prefs.ThemeMode
import app.pixelmark.hylo.core.database.prefs.UserPreferences
import app.pixelmark.hylo.core.designsystem.color.PaletteSource
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.ui.navigation.TopLevelDestination
import app.pixelmark.hylo.ui.settings.AppSettingsSubScreen

object StudioDeckTestTags {
    const val SHORT_NAV = "studio_short_nav"
    const val WIDE_RAIL = "studio_wide_rail"
    const val NAV_ITEM_PREFIX = "studio_nav_item_"
    const val RAIL_TOGGLE_BUTTON = "rail_toggle_button"
    const val RAIL_APPEARANCE_BUTTON = "rail_appearance_button"
    const val RAIL_SETTINGS_BUTTON = "rail_settings_button"
    const val MACHINE_CONNECTION_PILL = "machine_connection_pill"
    const val HUB_TITLE = "studio_hub_title"
    const val TOP_BAR_ACTIVE_AGENT_SUBTITLE = "top_bar_active_agent_subtitle"
    const val TOP_BAR_AVATAR = "top_bar_agent_avatar"
    const val TOP_BAR_APPEARANCE_BUTTON = "top_bar_appearance_button"
    const val TOP_BAR_SETTINGS_BUTTON = "top_bar_settings_button"
    const val TOP_BAR_MODE_GUIDE_BUTTON = "top_bar_mode_guide_button"
    const val MODE_GUIDE_SHEET = "chat_mode_guide_sheet"
    const val MODE_GUIDE_TAB_PREFIX = "chat_mode_guide_tab_"
    const val MODE_GUIDE_SWITCH_BUTTON = "chat_mode_guide_switch_button"
    const val CONNECTION_BANNER = "connection_status_banner"
    const val BANNER_RECONNECT_BUTTON = "banner_reconnect_button"
    const val BANNER_REAUTH_BUTTON = "banner_reauth_button"
    const val AGENT_SWITCHER_SHEET_HEADER = "agent_switcher_sheet_header"
    const val AGENT_ROW_PREFIX = "agent_row_"
    const val AGENT_ROW_DM_PREFIX = "agent_row_dm_"
    const val PALETTE_OPTION_PREFIX = "palette_source_option_"
    const val THEME_OPTION_PREFIX = "theme_mode_option_"
    const val AMOLED_SWITCH = "amoled_black_switch"
    const val CALMER_MOTION_SWITCH = "calmer_motion_switch"
    const val LINK_PREVIEWS_SWITCH = "link_previews_switch"
    const val HOST_APPEARANCE_ROW = "host_appearance_row"
    const val HOST_ADD_MACHINE_ROW = "host_add_machine_row"
    const val MACHINE_SHEET_NOUS_PORTAL_BUTTON = "machine_sheet_nous_portal_button"
    const val MACHINE_SHEET_CLIENT_CERT_ROW = "machine_sheet_client_cert_row"
    const val MACHINE_SHEET_CLIENT_CERT_ALIAS = "machine_sheet_client_cert_alias"
    const val MACHINE_SHEET_CLIENT_CERT_CLEAR_BUTTON = "machine_sheet_client_cert_clear_button"
    const val POST_CONNECTION_PERMISSION_PROMPT = "post_connection_permission_prompt"
    const val PERMISSION_PROMPT_BATTERY_BUTTON = "permission_prompt_battery_button"
    const val PERMISSION_PROMPT_NOTIFICATIONS_BUTTON = "permission_prompt_notifications_button"
    const val PERMISSION_PROMPT_DISMISS_BUTTON = "permission_prompt_dismiss_button"
    const val DEMO_MODE_INDICATOR = "studio_demo_mode_indicator"
    const val EXIT_DEMO_BUTTON = "studio_exit_demo_button"
    const val EXIT_DEMO_DIALOG = "studio_exit_demo_dialog"
    const val EXIT_DEMO_CONFIRM_BUTTON = "studio_exit_demo_confirm_button"
    const val EXIT_DEMO_CANCEL_BUTTON = "studio_exit_demo_cancel_button"
}

sealed interface OnboardingOverlayRequest {
    val requestId: Long

    data class AddNewMachine(override val requestId: Long) : OnboardingOverlayRequest

    data class ReauthMachine(
        override val requestId: Long,
        val machine: MachineEntity?,
    ) : OnboardingOverlayRequest
}

data class StudioDeckUiState(
    val isInitialLoadComplete: Boolean = false,
    val machines: List<MachineEntity> = emptyList(),
    val primaryMachine: MachineEntity? = null,
    val profiles: List<AgentProfileEntity> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val connectionStatus: ConnectionStatus = ConnectionStatus.Disconnected,
    val currentDestination: TopLevelDestination = TopLevelDestination.CHATS,
    val pendingAttentionCount: Int = 0,
    val isAgentSwitcherOpen: Boolean = false,
    val isAppearanceSheetOpen: Boolean = false,
    val isSettingsOpen: Boolean = false,
    val settingsSubScreen: AppSettingsSubScreen? = null,
    val settingsErrorMessage: String? = null,
    val isMachineSheetOpen: Boolean = false,
    val isQuickPhrasesSheetOpen: Boolean = false,
    val onboardingOverlay: OnboardingOverlayRequest? = null,
    val isExitDemoDialogOpen: Boolean = false,
    val isExitingDemo: Boolean = false,
    val exitDemoErrorMessage: String? = null,
) {
    val hasPairedMachine: Boolean
        get() = machines.isNotEmpty()

    val visibleDestinations: List<TopLevelDestination>
        get() = if (preferences.showInboxTabInNav) {
            TopLevelDestination.entries
        } else {
            TopLevelDestination.entries.filter { it != TopLevelDestination.INBOX }
        }

    val isDemoModeActive: Boolean
        get() = DemoModeConstants.isDemoMachineId(primaryMachine?.machineId) || preferences.isDemoModeActive

    val activeProfileName: String
        get() = primaryMachine?.activeProfileName?.ifBlank { MachineEntity.DEFAULT_PROFILE_NAME }
            ?: MachineEntity.DEFAULT_PROFILE_NAME

    val activeProfile: AgentProfileEntity?
        get() = profiles.firstOrNull { it.profileName == activeProfileName }
            ?: profiles.firstOrNull()

    val activeAgentDisplayName: String
        get() = activeProfile?.displayLabel()
            ?: AgentProfileEntity.formatDefaultProfileDisplayName(activeProfileName)

    val activeAgentModelLabel: String
        get() {
            val profile = activeProfile ?: return "hermes-gateway-v1"
            val provider = profile.providerName.trim()
            val model = profile.modelName.trim()
            return when {
                provider.isNotEmpty() && model.isNotEmpty() -> "$provider/$model"
                model.isNotEmpty() -> model
                provider.isNotEmpty() -> provider
                else -> "default"
            }
        }

    val activeAgentShapeId: AgentShapeId
        get() = AgentShapeId.fromIdOrDefault(
            activeProfile?.shapeId ?: AgentIdentityDefaults.defaultShapeIdForProfile(activeProfileName),
        )

    val activeAgentSeedArgb: Int
        get() = activeProfile?.seedColorArgb
            ?: AgentIdentityDefaults.defaultSeedArgbForProfile(activeProfileName)

    val resolvedPaletteSource: PaletteSource
        get() {
            if (!hasPairedMachine) {
                return when (preferences.paletteSource) {
                    PaletteSourceMode.DYNAMIC_WALLPAPER -> PaletteSource.Dynamic
                    else -> PaletteSource.Signature
                }
            }
            return when (preferences.paletteSource) {
                PaletteSourceMode.AGENT_SEED -> PaletteSource.AgentSeed(activeAgentSeedArgb)
                PaletteSourceMode.DYNAMIC_WALLPAPER -> PaletteSource.Dynamic
                PaletteSourceMode.HYLO_SIGNATURE -> PaletteSource.Signature
            }
        }

    fun resolveDarkTheme(systemDark: Boolean): Boolean = when (preferences.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val connectionStatusSummary: String
        get() = when (val status = connectionStatus) {
            is ConnectionStatus.Connected -> "connected"
            is ConnectionStatus.Connecting -> "connecting"
            is ConnectionStatus.Reconnecting -> "reconnecting (attempt ${status.attempt})"
            is ConnectionStatus.ReauthRequired -> "re-authentication required"
            ConnectionStatus.Disconnected -> "offline"
        }
}
