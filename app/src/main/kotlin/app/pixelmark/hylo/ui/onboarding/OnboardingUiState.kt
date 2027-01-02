package app.pixelmark.hylo.ui.onboarding

import androidx.compose.runtime.Immutable
import app.pixelmark.hylo.core.network.GatewayHostProbe
import app.pixelmark.hylo.core.protocol.AuthProviderDescriptor
import app.pixelmark.hylo.core.protocol.NousCloudAgent
import app.pixelmark.hylo.core.protocol.NousDeviceCodeResponse
import app.pixelmark.hylo.core.protocol.NousPortalOrg

object OnboardingTestTags {
    const val HERO_CARD = "onboarding_hero_card"
    const val HERO_LOADER = "onboarding_hero_loader"
    const val URL_INPUT = "gateway_url_input"
    const val URL_ERROR_TEXT = "gateway_url_error"
    const val DISPLAY_NAME_INPUT = "machine_display_name_input"
    const val ADVANCED_NETWORK_TOGGLE = "toggle_advanced_network_options"
    const val ALLOW_CLEARTEXT_SWITCH = "allow_private_cleartext_switch"
    const val CLIENT_CERT_PICKER_ROW = "onboarding_client_cert_picker_row"
    const val CLIENT_CERT_ALIAS_TEXT = "onboarding_client_cert_alias_text"
    const val CLIENT_CERT_CLEAR_BUTTON = "onboarding_client_cert_clear_button"
    const val CHECK_HOST_BUTTON = "check_host_button"
    const val BATTERY_OPTIMIZATION_CARD = "onboarding_battery_optimization_card"
    const val NOTIFICATION_PERMISSION_CARD = "onboarding_notification_permission_card"
    const val PROBE_ERROR_CARD = "onboarding_probe_error_card"
    const val PROVIDER_CARD_PREFIX = "provider_card_"
    const val CANCEL_PKCE_BUTTON = "cancel_pkce_button"
    const val OPEN_SESSION_TOKEN_SHEET_BUTTON = "open_session_token_sheet_button"
    const val SESSION_TOKEN_INPUT = "session_token_input"
    const val VERIFY_SESSION_TOKEN_BUTTON = "verify_session_token_button"
    const val DISMISS_SESSION_TOKEN_SHEET_BUTTON = "dismiss_session_token_sheet_button"
    const val PRIVACY_POLICY_LINK = "onboarding_privacy_policy_link"
    const val TRY_DEMO_BUTTON = "onboarding_try_demo_button"
    const val TRY_DEMO_SUPPORTING_TEXT = "onboarding_try_demo_supporting_text"

    // Nous Portal & Hermes Cloud Agents
    const val NOUS_PORTAL_CARD = "onboarding_nous_portal_card"
    const val NOUS_PORTAL_SIGN_IN_BUTTON = "onboarding_nous_portal_sign_in_button"
    const val NOUS_PORTAL_DEVICE_CODE_CARD = "onboarding_nous_portal_device_code_card"
    const val NOUS_PORTAL_USER_CODE_TEXT = "onboarding_nous_portal_user_code"
    const val NOUS_PORTAL_OPEN_BROWSER_BUTTON = "onboarding_nous_portal_open_browser_button"
    const val NOUS_PORTAL_CANCEL_LOGIN_BUTTON = "onboarding_nous_portal_cancel_login_button"
    const val NOUS_PORTAL_SIGN_OUT_BUTTON = "onboarding_nous_portal_sign_out_button"
    const val NOUS_PORTAL_REFRESH_AGENTS_BUTTON = "onboarding_nous_portal_refresh_agents_button"
    const val NOUS_PORTAL_ORG_CHIP_PREFIX = "onboarding_nous_portal_org_"
    const val NOUS_PORTAL_AGENT_ROW_PREFIX = "onboarding_nous_portal_agent_"
    const val NOUS_PORTAL_CONNECT_AGENT_PREFIX = "onboarding_nous_portal_connect_agent_"
}

@Immutable
data class NousPortalOnboardingState(
    val isSignedIn: Boolean = false,
    val accountLabel: String = "",
    val selectedOrgName: String? = null,
    val selectedOrgId: String? = null,
    val availableOrgs: List<NousPortalOrg> = emptyList(),
    val needsOrgSelection: Boolean = false,
    val isStartingLogin: Boolean = false,
    val activeDeviceCode: NousDeviceCodeResponse? = null,
    val isLoadingAgents: Boolean = false,
    val cloudAgents: List<NousCloudAgent> = emptyList(),
    val connectingAgentId: String? = null,
    val errorMessage: String? = null,
)

data class OnboardingProviderPresentation(
    val title: String,
    val subtitle: String,
)

fun AuthProviderDescriptor.toOnboardingPresentation(): OnboardingProviderPresentation {
    val normalized = name.trim().lowercase()
    return when {
        normalized == "nous" -> OnboardingProviderPresentation(
            title = "Nous Account",
            subtitle = "Sign in via Chrome Custom Tab (PKCE)",
        )
        normalized == "self-hosted" || normalized == "oidc" -> OnboardingProviderPresentation(
            title = "Self-hosted OIDC",
            subtitle = "Single sign-on via gateway identity provider",
        )
        normalized == "basic" || supportsPassword -> OnboardingProviderPresentation(
            title = "Gateway password",
            subtitle = "Brokered via native loopback PKCE",
        )
        else -> OnboardingProviderPresentation(
            title = displayName.ifBlank { name },
            subtitle = "Sign in via Chrome Custom Tab (PKCE)",
        )
    }
}

@Immutable
data class OnboardingStatusNotice(
    val message: String,
    val isRetryable: Boolean = false,
)

/**
 * Immutable UI state for Gateway Onboarding & Re-authentication (`D7`, `D8`, `D9`, `D11`, `D12`).
 *
 * Redacts [sessionTokenInput] in [toString] so typed or pasted credentials never enter logs.
 */
data class OnboardingUiState(
    val reauthMachineId: String? = null,
    val urlInput: String = "",
    val displayNameInput: String = "",
    val allowPrivateCleartext: Boolean = false,
    val clientCertAlias: String? = null,
    val advancedOptionsExpanded: Boolean = false,
    val urlError: String? = null,
    val isProbing: Boolean = false,
    val probeError: String? = null,
    val probedHost: GatewayHostProbe? = null,
    val isAuthenticating: Boolean = false,
    val activeAuthProvider: AuthProviderDescriptor? = null,
    val isSessionTokenSheetOpen: Boolean = false,
    val sessionTokenInput: String = "",
    val sessionTokenVisible: Boolean = false,
    val sessionTokenError: String? = null,
    val statusNotice: OnboardingStatusNotice? = null,
    val lastAttemptedProvider: AuthProviderDescriptor? = null,
    val completedMachineId: String? = null,
    val isEnteringDemo: Boolean = false,
    val nousPortal: NousPortalOnboardingState = NousPortalOnboardingState(),
) {
    override fun toString(): String =
        "OnboardingUiState(reauthMachineId=$reauthMachineId, urlInput=$urlInput, " +
            "displayNameInput=$displayNameInput, allowPrivateCleartext=$allowPrivateCleartext, " +
            "clientCertAlias=$clientCertAlias, advancedOptionsExpanded=$advancedOptionsExpanded, urlError=$urlError, " +
            "isProbing=$isProbing, probeError=$probeError, probedHost=$probedHost, " +
            "isAuthenticating=$isAuthenticating, activeAuthProvider=$activeAuthProvider, " +
            "isSessionTokenSheetOpen=$isSessionTokenSheetOpen, sessionTokenInput=[REDACTED], " +
            "sessionTokenVisible=$sessionTokenVisible, sessionTokenError=$sessionTokenError, " +
            "statusNotice=$statusNotice, completedMachineId=$completedMachineId)"
}
