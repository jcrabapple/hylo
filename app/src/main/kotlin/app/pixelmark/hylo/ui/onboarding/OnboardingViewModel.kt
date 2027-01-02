package app.pixelmark.hylo.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.core.network.GatewaySessionEngine
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.NousCloudDiscoveryResult
import app.pixelmark.hylo.core.network.NousCloudPassResult
import app.pixelmark.hylo.core.network.NousPortalAccountSession
import app.pixelmark.hylo.core.network.NousPortalClient
import app.pixelmark.hylo.core.network.demo.DemoActionCopy
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.network.demo.DemoModeState
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.AuthProviderDescriptor
import app.pixelmark.hylo.core.protocol.NousCloudAgent
import app.pixelmark.hylo.core.protocol.NousPortalDefaults
import app.pixelmark.hylo.core.protocol.NousPortalOrg
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.EndpointRejectionReason
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.EndpointValidationResult
import app.pixelmark.hylo.core.security.LoopbackCallbackResult
import app.pixelmark.hylo.core.security.LoopbackPkceClosedException
import app.pixelmark.hylo.core.security.LoopbackPkceServer
import app.pixelmark.hylo.core.security.LoopbackPkceSession
import app.pixelmark.hylo.core.security.LoopbackPkceTimeoutException
import app.pixelmark.hylo.demo.DemoModeController
import app.pixelmark.hylo.ui.common.GatewayErrorMapper
import app.pixelmark.hylo.ui.common.HubNotice
import app.pixelmark.hylo.ui.common.HubRecoveryAction
import java.net.URI
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

sealed interface OnboardingEffect {
    data class LaunchAuthTab(val authorizeUrl: String) : OnboardingEffect
    data class Completed(val machineId: String) : OnboardingEffect
}

private class PortalClientHolder(val client: NousPortalClient?)

@HiltViewModel
class OnboardingViewModel private constructor(
    private val restClient: HermesGatewayRestClient,
    private val endpointSecurityValidator: EndpointSecurityValidator,
    private val loopbackPkceServer: LoopbackPkceServer,
    private val credentialVault: CredentialVault,
    private val machineDao: MachineDao,
    private val gatewaySessionEngine: GatewaySessionEngine,
    portalClientHolder: PortalClientHolder,
    private val preferencesRepository: HyloPreferencesRepository? = null,
    private val demoModeController: DemoModeController? = null,
    private val demoModeState: DemoModeState? = null,
) : ViewModel() {

    private val nousPortalClient: NousPortalClient? = portalClientHolder.client

    @Inject
    constructor(
        restClient: HermesGatewayRestClient,
        endpointSecurityValidator: EndpointSecurityValidator,
        loopbackPkceServer: LoopbackPkceServer,
        credentialVault: CredentialVault,
        machineDao: MachineDao,
        gatewaySessionEngine: GatewaySessionEngine,
        nousPortalClient: NousPortalClient,
        preferencesRepository: HyloPreferencesRepository,
        demoModeController: DemoModeController,
        demoModeState: DemoModeState,
    ) : this(
        restClient = restClient,
        endpointSecurityValidator = endpointSecurityValidator,
        loopbackPkceServer = loopbackPkceServer,
        credentialVault = credentialVault,
        machineDao = machineDao,
        gatewaySessionEngine = gatewaySessionEngine,
        portalClientHolder = PortalClientHolder(nousPortalClient),
        preferencesRepository = preferencesRepository,
        demoModeController = demoModeController,
        demoModeState = demoModeState,
    )

    internal constructor(
        restClient: HermesGatewayRestClient,
        endpointSecurityValidator: EndpointSecurityValidator,
        loopbackPkceServer: LoopbackPkceServer,
        credentialVault: CredentialVault,
        machineDao: MachineDao,
        gatewaySessionEngine: GatewaySessionEngine,
        nousPortalClient: NousPortalClient,
    ) : this(
        restClient = restClient,
        endpointSecurityValidator = endpointSecurityValidator,
        loopbackPkceServer = loopbackPkceServer,
        credentialVault = credentialVault,
        machineDao = machineDao,
        gatewaySessionEngine = gatewaySessionEngine,
        portalClientHolder = PortalClientHolder(nousPortalClient),
        preferencesRepository = null,
    )

    internal constructor(
        restClient: HermesGatewayRestClient,
        endpointSecurityValidator: EndpointSecurityValidator,
        loopbackPkceServer: LoopbackPkceServer,
        credentialVault: CredentialVault,
        machineDao: MachineDao,
        gatewaySessionEngine: GatewaySessionEngine,
        preferencesRepository: HyloPreferencesRepository? = null,
    ) : this(
        restClient = restClient,
        endpointSecurityValidator = endpointSecurityValidator,
        loopbackPkceServer = loopbackPkceServer,
        credentialVault = credentialVault,
        machineDao = machineDao,
        gatewaySessionEngine = gatewaySessionEngine,
        portalClientHolder = PortalClientHolder(null),
        preferencesRepository = preferencesRepository,
    )

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    private val _effects = Channel<OnboardingEffect>(Channel.BUFFERED)
    val effects: Flow<OnboardingEffect> = _effects.receiveAsFlow()

    private var activePkceSession: LoopbackPkceSession? = null
    private var activePkceJob: Job? = null
    private var activeNousLoginJob: Job? = null
    private var activeCloudDiscoveryJob: Job? = null
    private var activeCloudConnectJob: Job? = null
    private var activeProbeJob: Job? = null
    private var activeSessionTokenJob: Job? = null
    private var activeDemoEntryJob: Job? = null

    fun enterDemoMode() {
        val controller = demoModeController ?: return
        if (_uiState.value.isEnteringDemo || _uiState.value.isProbing || _uiState.value.isAuthenticating) {
            return
        }
        activeProbeJob?.cancel()
        activeSessionTokenJob?.cancel()
        cancelActivePkceInternal(showNotice = false)
        cancelNousPortalJobsInternal()

        activeDemoEntryJob = viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    isEnteringDemo = true,
                    probeNotice = null,
                    statusNotice = null,
                )
            }
            try {
                controller.enterDemoMode()
                _uiState.update { current ->
                    current.copy(
                        isEnteringDemo = false,
                        completedMachineId = DemoModeConstants.DEMO_MACHINE_ID,
                    )
                }
                _effects.send(OnboardingEffect.Completed(DemoModeConstants.DEMO_MACHINE_ID))
            } catch (cancelled: CancellationException) {
                _uiState.update { it.copy(isEnteringDemo = false) }
                throw cancelled
            } catch (_: Throwable) {
                _uiState.update { current ->
                    current.copy(
                        isEnteringDemo = false,
                        statusNotice = OnboardingStatusNotice(
                            message = DemoActionCopy.ENTRY_FAILED,
                            isRetryable = false,
                        ),
                    )
                }
            }
        }
    }
    private var reauthExistingMachine: MachineEntity? = null
    private var appliedOverlayRequestId: Long? = null

    init {
        loadNousPortalAccountSnapshot()
    }

    /**
     * Applies an explicit overlay request from [app.pixelmark.hylo.ui.shell.StudioDeckViewModel]
     * at most once per [requestId], so Activity recreation (rotation, foldable posture change, or
     * `hylo://auth-complete` resume) never resets an in-flight PKCE callback listener or typed URL.
     */
    fun applyOverlayRequest(requestId: Long?, existingMachine: MachineEntity?) {
        if (appliedOverlayRequestId == requestId) return
        appliedOverlayRequestId = requestId
        while (_effects.tryReceive().isSuccess) {
            // Drain stale buffered effects so a prior first-run completion cannot auto-dismiss an overlay.
        }
        configureForMachine(existingMachine)
    }

    fun configureForMachine(existingMachine: MachineEntity?) {
        cancelActivePkceInternal(showNotice = false)
        cancelNousPortalJobsInternal()
        reauthExistingMachine = existingMachine
        if (existingMachine == null) {
            _uiState.value = OnboardingUiState()
        } else {
            _uiState.value = OnboardingUiState(
                reauthMachineId = existingMachine.machineId,
                urlInput = existingMachine.baseUrl,
                urlHints = analyzeGatewayUrlInput(existingMachine.baseUrl),
                displayNameInput = existingMachine.displayName,
                allowPrivateCleartext = existingMachine.allowPrivateCleartext,
                advancedOptionsExpanded = existingMachine.allowPrivateCleartext,
            )
        }
        loadNousPortalAccountSnapshot()
    }

    // ── Nous Portal OAuth Device Code & Cloud Agent Auto-Discovery ───────────────────────────────

    private fun loadNousPortalAccountSnapshot() {
        val portalClient = nousPortalClient ?: return
        viewModelScope.launch {
            val account = runCatching { portalClient.getSignedInAccount() }.getOrNull() ?: return@launch
            _uiState.update { current ->
                current.copy(
                    nousPortal = current.nousPortal.copy(
                        isSignedIn = true,
                        accountLabel = account.accountLabel,
                        selectedOrgId = account.orgId,
                        selectedOrgName = account.orgName,
                    ),
                )
            }
            refreshNousCloudAgents()
        }
    }

    fun startNousPortalSignIn() {
        val portalClient = nousPortalClient ?: run {
            _uiState.update { current ->
                current.copy(
                    nousPortal = current.nousPortal.copy(
                        errorNotice = HubNotice.error(
                            message = "Nous Portal sign-in isn't available in this configuration.",
                        ),
                    ),
                )
            }
            return
        }
        if (_uiState.value.nousPortal.isStartingLogin) return

        cancelNousPortalJobsInternal()
        _uiState.update { current ->
            current.copy(
                nousPortal = current.nousPortal.copy(
                    isStartingLogin = true,
                    activeDeviceCode = null,
                    errorNotice = null,
                ),
            )
        }

        activeNousLoginJob = viewModelScope.launch {
            try {
                val deviceCode = portalClient.requestDeviceCode()
                _uiState.update { current ->
                    current.copy(
                        nousPortal = current.nousPortal.copy(
                            isStartingLogin = true,
                            activeDeviceCode = deviceCode,
                            errorNotice = null,
                        ),
                    )
                }
                val launchUrl = deviceCode.verificationUriComplete.trim()
                    .ifBlank { deviceCode.verificationUri.trim() }
                if (launchUrl.isNotEmpty()) {
                    _effects.send(OnboardingEffect.LaunchAuthTab(launchUrl))
                }

                val session = portalClient.pollDeviceToken(deviceCode = deviceCode)
                applySignedInNousSession(session)
                refreshNousCloudAgentsInternal(portalClient = portalClient, orgIdOrSlug = session.orgId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _uiState.update { current ->
                    current.copy(
                        nousPortal = current.nousPortal.copy(
                            isStartingLogin = false,
                            activeDeviceCode = null,
                            errorNotice = mapOnboardingError(
                                throwable = err,
                                fallbackMessage = "Couldn't sign in with Nous Portal. Please try again.",
                                retryAction = ::startNousPortalSignIn,
                            ),
                        ),
                    )
                }
            }
        }
    }

    fun openNousPortalVerificationUrl() {
        val code = _uiState.value.nousPortal.activeDeviceCode ?: return
        val launchUrl = code.verificationUriComplete.trim().ifBlank { code.verificationUri.trim() }
        if (launchUrl.isNotEmpty()) {
            viewModelScope.launch {
                _effects.send(OnboardingEffect.LaunchAuthTab(launchUrl))
            }
        }
    }

    fun cancelNousPortalSignIn() {
        activeNousLoginJob?.cancel()
        activeNousLoginJob = null
        _uiState.update { current ->
            current.copy(
                nousPortal = current.nousPortal.copy(
                    isStartingLogin = false,
                    activeDeviceCode = null,
                    errorNotice = null,
                ),
            )
        }
    }

    fun dismissNousPortalNotice() {
        _uiState.update { current ->
            current.copy(
                nousPortal = current.nousPortal.copy(errorNotice = null),
            )
        }
    }

    fun signOutNousPortal() {
        val portalClient = nousPortalClient ?: return
        cancelNousPortalJobsInternal()
        viewModelScope.launch {
            runCatching { portalClient.signOut() }
            _uiState.update { it.copy(nousPortal = NousPortalOnboardingState()) }
        }
    }

    fun selectNousPortalOrg(org: NousPortalOrg) {
        val portalClient = nousPortalClient ?: return
        viewModelScope.launch {
            credentialVault.updateNousPortalOrg(orgId = org.id, orgName = org.displayTitle)
            _uiState.update { current ->
                current.copy(
                    nousPortal = current.nousPortal.copy(
                        selectedOrgId = org.id,
                        selectedOrgName = org.displayTitle,
                        needsOrgSelection = false,
                        errorNotice = null,
                    ),
                )
            }
            refreshNousCloudAgentsInternal(portalClient = portalClient, orgIdOrSlug = org.slug ?: org.id)
        }
    }

    fun refreshNousCloudAgents(orgIdOrSlug: String? = null) {
        val portalClient = nousPortalClient ?: return
        activeCloudDiscoveryJob?.cancel()
        activeCloudDiscoveryJob = viewModelScope.launch {
            val resolvedOrg = orgIdOrSlug ?: _uiState.value.nousPortal.selectedOrgId
            refreshNousCloudAgentsInternal(portalClient = portalClient, orgIdOrSlug = resolvedOrg)
        }
    }

    fun connectNousCloudAgent(agent: NousCloudAgent) {
        val portalClient = nousPortalClient ?: return
        if (_uiState.value.nousPortal.connectingAgentId != null) return

        activeCloudConnectJob?.cancel()
        activeCloudConnectJob = viewModelScope.launch {
            _uiState.update { current ->
                current.copy(
                    nousPortal = current.nousPortal.copy(
                        connectingAgentId = agent.id,
                        errorNotice = null,
                    ),
                )
            }
            try {
                var target = if (agent.isAsleep || !agent.hasDashboardUrl) {
                    portalClient.startCloudAgent(agent.id)
                } else {
                    agent
                }

                var attempts = 0
                while ((!target.hasDashboardUrl || !target.isRunning) && attempts < 6) {
                    attempts++
                    delay(1_200L)
                    target = portalClient.getCloudAgent(agent.id)
                }

                val rawDashboardUrl = target.dashboardUrl?.trim()?.takeIf { it.isNotEmpty() }
                    ?: run {
                        _uiState.update { current ->
                            current.copy(
                                nousPortal = current.nousPortal.copy(
                                    connectingAgentId = null,
                                    errorNotice = HubNotice.error(
                                        message = "${target.displayName} is still starting up. Try connecting again in a moment.",
                                        recoveryAction = HubRecoveryAction.RETRY,
                                        actionLabel = "Retry",
                                        retryAction = { connectNousCloudAgent(agent) },
                                    ),
                                ),
                            )
                        }
                        return@launch
                    }

                val validation = withContext(Dispatchers.IO) {
                    endpointSecurityValidator.validate(
                        rawDashboardUrl,
                        allowPrivateCleartext = _uiState.value.allowPrivateCleartext,
                    )
                }
                val validEndpoint = when (validation) {
                    is EndpointValidationResult.Valid -> validation
                    is EndpointValidationResult.Invalid -> {
                        _uiState.update { current ->
                            current.copy(
                                nousPortal = current.nousPortal.copy(
                                    connectingAgentId = null,
                                    errorNotice = HubNotice.error(
                                        message = validation.message,
                                        technicalDetails = "Endpoint rejected (${validation.reason.name})",
                                        recoveryAction = HubRecoveryAction.RETRY,
                                        actionLabel = "Retry",
                                        retryAction = { connectNousCloudAgent(agent) },
                                    ),
                                ),
                            )
                        }
                        return@launch
                    }
                }

                when (val passResult = portalClient.mintCloudAgentPass(target.id)) {
                    is NousCloudPassResult.Minted -> {
                        val account = portalClient.getSignedInAccount()
                        val machineId = "cloud_${target.id}"
                        credentialVault.saveCloudAgentPass(
                            machineId = machineId,
                            accessToken = passResult.accessToken,
                            expiresAtEpochSeconds = passResult.expiresAtEpochSeconds,
                            cloudAgentId = target.id,
                            portalBaseUrl = account?.portalBaseUrl ?: NousPortalDefaults.DEFAULT_PORTAL_URL,
                            userId = account?.userId,
                        )
                        if (_uiState.value.displayNameInput.isBlank()) {
                            _uiState.update { it.copy(displayNameInput = target.displayName) }
                        }
                        _uiState.update { current ->
                            current.copy(
                                nousPortal = current.nousPortal.copy(connectingAgentId = null),
                            )
                        }
                        persistMachineAndConnect(
                            machineId = machineId,
                            normalizedBaseUrl = validEndpoint.normalizedBaseUrl,
                            allowPrivateCleartext = _uiState.value.allowPrivateCleartext,
                            authKind = AuthKind.NOUS_CLOUD_PASS,
                            authProviderName = CredentialVault.NOUS_CLOUD_PASS_PROVIDER,
                        )
                    }

                    is NousCloudPassResult.ExchangeUnsupported -> {
                        _uiState.update { current ->
                            current.copy(
                                urlInput = validEndpoint.normalizedBaseUrl,
                                urlHints = analyzeGatewayUrlInput(validEndpoint.normalizedBaseUrl),
                                displayNameInput = target.displayName,
                                nousPortal = current.nousPortal.copy(
                                    connectingAgentId = null,
                                    errorNotice = HubNotice.info(
                                        message = "Direct cloud pass isn't supported for this host. Checking the host for browser sign-in below.",
                                        technicalDetails = GatewayErrorMapper.sanitizeTechnicalDetail(passResult.message),
                                    ),
                                ),
                            )
                        }
                        probeHost()
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (err: Throwable) {
                _uiState.update { current ->
                    current.copy(
                        nousPortal = current.nousPortal.copy(
                            connectingAgentId = null,
                            errorNotice = mapOnboardingError(
                                throwable = err,
                                fallbackMessage = "Couldn't connect to ${agent.displayName}. Please try again.",
                                retryAction = { connectNousCloudAgent(agent) },
                            ),
                        ),
                    )
                }
            }
        }
    }

    private fun applySignedInNousSession(session: NousPortalAccountSession) {
        _uiState.update { current ->
            current.copy(
                nousPortal = current.nousPortal.copy(
                    isSignedIn = true,
                    accountLabel = session.accountLabel,
                    selectedOrgId = session.orgId ?: current.nousPortal.selectedOrgId,
                    selectedOrgName = session.orgName ?: current.nousPortal.selectedOrgName,
                    isStartingLogin = false,
                    activeDeviceCode = null,
                    errorNotice = null,
                ),
            )
        }
    }

    private suspend fun refreshNousCloudAgentsInternal(
        portalClient: NousPortalClient,
        orgIdOrSlug: String? = null,
    ) {
        _uiState.update { current ->
            current.copy(
                nousPortal = current.nousPortal.copy(
                    isLoadingAgents = true,
                    errorNotice = null,
                ),
            )
        }
        try {
            when (val discovery = portalClient.discoverCloudAgents(orgIdOrSlug)) {
                is NousCloudDiscoveryResult.NeedsOrgSelection -> {
                    _uiState.update { current ->
                        current.copy(
                            nousPortal = current.nousPortal.copy(
                                isSignedIn = true,
                                accountLabel = discovery.account.accountLabel,
                                isLoadingAgents = false,
                                needsOrgSelection = true,
                                availableOrgs = discovery.orgs,
                                cloudAgents = emptyList(),
                                errorNotice = null,
                            ),
                        )
                    }
                }

                is NousCloudDiscoveryResult.Ready -> {
                    _uiState.update { current ->
                        current.copy(
                            nousPortal = current.nousPortal.copy(
                                isSignedIn = true,
                                accountLabel = discovery.account.accountLabel,
                                selectedOrgId = discovery.org?.id ?: discovery.account.orgId,
                                selectedOrgName = discovery.org?.displayTitle ?: discovery.account.orgName,
                                needsOrgSelection = false,
                                isLoadingAgents = false,
                                cloudAgents = discovery.agents,
                                errorNotice = null,
                            ),
                        )
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: Throwable) {
            val signedInAfter = portalClient.getSignedInAccount()
            _uiState.update { current ->
                current.copy(
                    nousPortal = current.nousPortal.copy(
                        isSignedIn = signedInAfter != null,
                        isLoadingAgents = false,
                        errorNotice = mapOnboardingError(
                            throwable = err,
                            fallbackMessage = "Unable to load Hermes Cloud agents. Please try again.",
                            retryAction = { refreshNousCloudAgents(orgIdOrSlug) },
                        ),
                    ),
                )
            }
        }
    }

    private fun cancelNousPortalJobsInternal() {
        activeNousLoginJob?.cancel()
        activeNousLoginJob = null
        activeCloudDiscoveryJob?.cancel()
        activeCloudDiscoveryJob = null
        activeCloudConnectJob?.cancel()
        activeCloudConnectJob = null
    }

    fun onUrlChanged(newUrl: String) {
        val hints = analyzeGatewayUrlInput(newUrl)
        val autoExpandAdvanced = looksLikeLanOrTailscaleUrl(newUrl)
        _uiState.update { current ->
            current.copy(
                urlInput = newUrl,
                urlHints = hints,
                urlError = null,
                probeNotice = null,
                statusNotice = null,
                advancedOptionsExpanded = current.advancedOptionsExpanded || autoExpandAdvanced,
                probedHost = if (current.probedHost?.normalizedBaseUrl != newUrl.trim().trimEnd('/')) {
                    null
                } else {
                    current.probedHost
                },
            )
        }
    }

    fun applyUrlSchemeQuickFix(scheme: String) {
        val normalizedScheme = scheme.trim().lowercase(Locale.ROOT)
        if (normalizedScheme != "http" && normalizedScheme != "https") return
        _uiState.update { current ->
            val trimmed = current.urlInput.trim()
            if (trimmed.isEmpty()) return@update current
            val withoutScheme = if ("://" in trimmed) {
                trimmed.substringAfter("://")
            } else {
                trimmed
            }
            val authority = withoutScheme.substringBefore('/')
            val pathSuffix = if ('/' in withoutScheme) "/${withoutScheme.substringAfter('/')}" else ""
            val formattedAuthority = if (
                !authority.startsWith("[") &&
                authority.count { it == ':' } > 1
            ) {
                "[$authority]"
            } else {
                authority
            }
            val updatedUrl = "$normalizedScheme://$formattedAuthority$pathSuffix"
            current.copy(
                urlInput = updatedUrl,
                urlHints = analyzeGatewayUrlInput(updatedUrl),
                urlError = null,
                probeNotice = null,
                statusNotice = null,
                probedHost = null,
            )
        }
    }

    fun onDisplayNameChanged(newDisplayName: String) {
        _uiState.update { it.copy(displayNameInput = newDisplayName) }
    }

    fun toggleAdvancedOptions() {
        _uiState.update { it.copy(advancedOptionsExpanded = !it.advancedOptionsExpanded) }
    }

    fun onAllowPrivateCleartextChanged(allowed: Boolean) {
        _uiState.update { current ->
            current.copy(
                allowPrivateCleartext = allowed,
                advancedOptionsExpanded = current.advancedOptionsExpanded || allowed,
                urlError = null,
                probeNotice = null,
            )
        }
    }

    fun onInlineAllowPrivateCleartextChanged(allowed: Boolean) {
        _uiState.update { current ->
            current.copy(
                allowPrivateCleartext = allowed,
                urlError = null,
                probeNotice = null,
            )
        }
    }

    fun dismissProbeNotice() {
        _uiState.update { it.copy(probeNotice = null) }
    }

    fun dismissStatusNotice() {
        _uiState.update { it.copy(statusNotice = null) }
    }

    fun probeHost() {
        val snapshot = _uiState.value
        if (snapshot.isProbing || snapshot.isAuthenticating) return

        cancelActivePkceInternal(showNotice = false)

        _uiState.update { current ->
            current.copy(
                urlError = null,
                probeNotice = null,
                statusNotice = null,
                isProbing = true,
                isSessionTokenSheetOpen = false,
                advancedOptionsExpanded = current.advancedOptionsExpanded ||
                    looksLikeLanOrTailscaleUrl(snapshot.urlInput),
            )
        }

        activeProbeJob?.cancel()
        activeProbeJob = viewModelScope.launch {
            try {
                val validation = withContext(Dispatchers.IO) {
                    endpointSecurityValidator.validate(snapshot.urlInput, snapshot.allowPrivateCleartext)
                }
                when (validation) {
                    is EndpointValidationResult.Invalid -> {
                        val revealAdvanced = validation.reason == EndpointRejectionReason.CLEARTEXT_NOT_OPTED_IN ||
                            validation.reason == EndpointRejectionReason.PUBLIC_CLEARTEXT_FORBIDDEN
                        _uiState.update { current ->
                            current.copy(
                                isProbing = false,
                                urlError = validation.message,
                                probeNotice = null,
                                probedHost = null,
                                isSessionTokenSheetOpen = false,
                                advancedOptionsExpanded = current.advancedOptionsExpanded || revealAdvanced,
                            )
                        }
                    }

                    is EndpointValidationResult.Valid -> {
                        val probe = restClient.probeHost(
                            baseUrl = validation.normalizedBaseUrl,
                            allowPrivateCleartext = snapshot.allowPrivateCleartext,
                        )
                        _uiState.update { current ->
                            current.copy(
                                isProbing = false,
                                probedHost = probe,
                                probeNotice = null,
                                isSessionTokenSheetOpen = probe.providers.isEmpty(),
                                sessionTokenInput = "",
                                sessionTokenError = null,
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                _uiState.update { current -> current.copy(isProbing = false) }
                throw cancelled
            } catch (netEx: GatewayNetworkException) {
                val endpointRejected = netEx.error as? GatewayNetworkError.EndpointRejected
                _uiState.update { current ->
                    current.copy(
                        isProbing = false,
                        probedHost = null,
                        urlError = endpointRejected?.message,
                        probeNotice = if (endpointRejected == null) {
                            mapOnboardingError(
                                throwable = netEx,
                                fallbackMessage = "Couldn't reach the Hermes Gateway host. Check the address and try again.",
                                retryAction = ::probeHost,
                            )
                        } else {
                            null
                        },
                    )
                }
            } catch (unexpected: Throwable) {
                _uiState.update { current ->
                    current.copy(
                        isProbing = false,
                        probedHost = null,
                        probeNotice = mapOnboardingError(
                            throwable = unexpected,
                            fallbackMessage = "Couldn't reach the Hermes Gateway host. Check the address and try again.",
                            retryAction = ::probeHost,
                        ),
                    )
                }
            }
        }
    }

    fun startInteractivePkce(provider: AuthProviderDescriptor) {
        val snapshot = _uiState.value
        val probe = snapshot.probedHost ?: return
        if (snapshot.isAuthenticating || snapshot.isProbing) return

        cancelActivePkceInternal(showNotice = false)

        _uiState.update { current ->
            current.copy(
                isAuthenticating = true,
                activeAuthProvider = provider,
                lastAttemptedProvider = provider,
                statusNotice = null,
                probeNotice = null,
            )
        }

        activePkceJob = viewModelScope.launch {
            var pkceSession: LoopbackPkceSession? = null
            try {
                pkceSession = try {
                    withContext(Dispatchers.IO) { loopbackPkceServer.start() }
                } catch (startEx: Throwable) {
                    _uiState.update {
                        it.copy(
                            isAuthenticating = false,
                            activeAuthProvider = null,
                            probeNotice = mapOnboardingError(
                                throwable = startEx,
                                fallbackMessage = "Couldn't start browser sign-in on this device. Please try again.",
                                retryAction = { startInteractivePkce(provider) },
                            ),
                        )
                    }
                    return@launch
                }
                activePkceSession = pkceSession

                val authorizeUrl = try {
                    restClient.buildNativeAuthorizeUrl(
                        baseUrl = probe.normalizedBaseUrl,
                        allowPrivateCleartext = snapshot.allowPrivateCleartext,
                        provider = provider.name,
                        codeChallenge = pkceSession.challenge.codeChallenge,
                        redirectUri = pkceSession.redirectUri,
                        state = pkceSession.challenge.state,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (urlEx: Throwable) {
                    _uiState.update {
                        it.copy(
                            isAuthenticating = false,
                            activeAuthProvider = null,
                            probeNotice = mapOnboardingError(
                                throwable = urlEx,
                                fallbackMessage = "Couldn't prepare the gateway sign-in link. Please try again.",
                                retryAction = { startInteractivePkce(provider) },
                            ),
                        )
                    }
                    return@launch
                }

                _effects.send(OnboardingEffect.LaunchAuthTab(authorizeUrl))
                when (val callback = pkceSession.awaitCallback()) {
                    is LoopbackCallbackResult.Authorized -> {
                        val tokenResponse = restClient.redeemNativeCode(
                            baseUrl = probe.normalizedBaseUrl,
                            allowPrivateCleartext = snapshot.allowPrivateCleartext,
                            code = callback.code,
                            codeVerifier = callback.codeVerifier,
                        )
                        val machineId = resolveTargetMachineId()
                        val resolvedProvider = tokenResponse.provider.ifBlank { provider.name }
                        credentialVault.saveNativeTokens(
                            machineId = machineId,
                            accessToken = tokenResponse.accessToken,
                            refreshToken = tokenResponse.refreshToken,
                            expiresAtEpochSeconds = tokenResponse.expiresAtEpochSeconds.takeIf { it > 0L },
                            provider = resolvedProvider,
                            userId = tokenResponse.userId.ifBlank { null },
                        )
                        persistMachineAndConnect(
                            machineId = machineId,
                            normalizedBaseUrl = probe.normalizedBaseUrl,
                            allowPrivateCleartext = snapshot.allowPrivateCleartext,
                            authKind = AuthKind.NATIVE_PKCE,
                            authProviderName = resolvedProvider,
                        )
                    }

                    is LoopbackCallbackResult.OAuthError -> {
                        _uiState.update { current ->
                            current.copy(
                                isAuthenticating = false,
                                activeAuthProvider = null,
                                statusNotice = OnboardingStatusNotice(
                                    message = formatOAuthErrorNotice(callback),
                                    isRetryable = true,
                                ),
                            )
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                pkceSession?.close()
                throw cancelled
            } catch (_: LoopbackPkceTimeoutException) {
                _uiState.update { current ->
                    current.copy(
                        isAuthenticating = false,
                        activeAuthProvider = null,
                        statusNotice = OnboardingStatusNotice(
                            message = SIGN_IN_CANCELLED_COPY,
                            isRetryable = true,
                        ),
                    )
                }
            } catch (_: LoopbackPkceClosedException) {
                if (activePkceSession === pkceSession) {
                    _uiState.update { current ->
                        current.copy(
                            isAuthenticating = false,
                            activeAuthProvider = null,
                            statusNotice = OnboardingStatusNotice(
                                message = SIGN_IN_CANCELLED_COPY,
                                isRetryable = false,
                            ),
                        )
                    }
                }
            } catch (failure: Throwable) {
                _uiState.update { current ->
                    current.copy(
                        isAuthenticating = false,
                        activeAuthProvider = null,
                        probeNotice = mapOnboardingError(
                            throwable = failure,
                            fallbackMessage = "Couldn't finish signing in with this gateway. Please try again.",
                            retryAction = { startInteractivePkce(provider) },
                        ),
                    )
                }
            } finally {
                pkceSession?.close()
                if (pkceSession != null && activePkceSession === pkceSession) {
                    activePkceSession = null
                }
            }
        }
    }

    fun cancelActivePkce() {
        cancelActivePkceInternal(showNotice = true)
    }

    /**
     * Cancels every in-flight onboarding flow when the Onboarding overlay is dismissed (APP-03):
     * active loopback PKCE listener, device-code polling / cloud discovery / cloud-agent wake,
     * host probe, and session-token verification.
     */
    fun abortOverlayFlows() {
        cancelActivePkceInternal(showNotice = false)
        cancelNousPortalJobsInternal()
        activeProbeJob?.cancel()
        activeProbeJob = null
        activeSessionTokenJob?.cancel()
        activeSessionTokenJob = null
        _uiState.update { current ->
            current.copy(
                isProbing = false,
                isAuthenticating = false,
                activeAuthProvider = null,
                isSessionTokenSheetOpen = false,
                sessionTokenInput = "",
                sessionTokenVisible = false,
                sessionTokenError = null,
            )
        }
    }

    fun retryLastAuthAttempt() {
        val lastProvider = _uiState.value.lastAttemptedProvider
        if (lastProvider != null) {
            startInteractivePkce(lastProvider)
        } else if (_uiState.value.probedHost?.providers?.isEmpty() == true) {
            openSessionTokenSheet()
        } else {
            probeHost()
        }
    }

    fun openSessionTokenSheet() {
        _uiState.update { current ->
            current.copy(
                isSessionTokenSheetOpen = true,
                sessionTokenError = null,
                statusNotice = null,
            )
        }
    }

    fun dismissSessionTokenSheet() {
        if (_uiState.value.isAuthenticating) return
        _uiState.update { current ->
            current.copy(
                isSessionTokenSheetOpen = false,
                sessionTokenInput = "",
                sessionTokenVisible = false,
                sessionTokenError = null,
            )
        }
    }

    fun onSessionTokenChanged(token: String) {
        _uiState.update { current ->
            current.copy(
                sessionTokenInput = token,
                sessionTokenError = null,
            )
        }
    }

    fun toggleSessionTokenVisibility() {
        _uiState.update { it.copy(sessionTokenVisible = !it.sessionTokenVisible) }
    }

    fun verifyAndSaveSessionToken() {
        val snapshot = _uiState.value
        val probe = snapshot.probedHost ?: return
        if (snapshot.isAuthenticating) return

        val trimmedToken = snapshot.sessionTokenInput.trim()
        if (trimmedToken.isEmpty()) {
            _uiState.update {
                it.copy(sessionTokenError = "Paste a Deployment Session Token to continue.")
            }
            return
        }

        val candidateMachineId = resolveTargetMachineId()
        _uiState.update { current ->
            current.copy(
                isAuthenticating = true,
                sessionTokenError = null,
            )
        }

        activeSessionTokenJob?.cancel()
        activeSessionTokenJob = viewModelScope.launch {
            try {
                restClient.verifySessionToken(
                    machineId = candidateMachineId,
                    baseUrl = probe.normalizedBaseUrl,
                    allowPrivateCleartext = snapshot.allowPrivateCleartext,
                    sessionToken = trimmedToken,
                )
                persistMachineAndConnect(
                    machineId = candidateMachineId,
                    normalizedBaseUrl = probe.normalizedBaseUrl,
                    allowPrivateCleartext = snapshot.allowPrivateCleartext,
                    authKind = AuthKind.SESSION_TOKEN,
                    authProviderName = SESSION_TOKEN_PROVIDER_NAME,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (netEx: GatewayNetworkException) {
                _uiState.update { current ->
                    current.copy(
                        isAuthenticating = false,
                        sessionTokenError = netEx.error.message,
                    )
                }
            } catch (unexpected: Throwable) {
                _uiState.update { current ->
                    current.copy(
                        isAuthenticating = false,
                        sessionTokenError = unexpected.message ?: "Session token verification failed.",
                    )
                }
            }
        }
    }

    private suspend fun persistMachineAndConnect(
        machineId: String,
        normalizedBaseUrl: String,
        allowPrivateCleartext: Boolean,
        authKind: AuthKind,
        authProviderName: String,
    ) {
        if (demoModeState?.isActive == true || machineDao.getMachineById(DemoModeConstants.DEMO_MACHINE_ID) != null) {
            demoModeController?.exitDemoMode()
        }
        val nowMs = System.currentTimeMillis()
        val existing = reauthExistingMachine ?: machineDao.getMachineById(machineId)
        val resolvedDisplayName = _uiState.value.displayNameInput.trim().ifBlank {
            existing?.displayName?.takeIf { it.isNotBlank() } ?: deriveDisplayName(normalizedBaseUrl)
        }
        val entity = MachineEntity(
            machineId = machineId,
            displayName = resolvedDisplayName,
            baseUrl = normalizedBaseUrl,
            authKind = authKind,
            authProviderName = authProviderName,
            allowPrivateCleartext = allowPrivateCleartext,
            activeProfileName = existing?.activeProfileName ?: MachineEntity.DEFAULT_PROFILE_NAME,
            isPrimary = true,
            lastConnectedAtEpochMs = existing?.lastConnectedAtEpochMs,
            createdAtEpochMs = existing?.createdAtEpochMs ?: nowMs,
        )
        preferencesRepository?.markPostConnectionPermissionPromptPending()
        machineDao.upsertAsPrimary(entity)
        gatewaySessionEngine.connect(machineId = machineId, force = true)

        _uiState.update { current ->
            current.copy(
                isAuthenticating = false,
                activeAuthProvider = null,
                isSessionTokenSheetOpen = false,
                sessionTokenInput = "",
                sessionTokenVisible = false,
                sessionTokenError = null,
                completedMachineId = machineId,
            )
        }
        _effects.send(OnboardingEffect.Completed(machineId))
    }

    private fun resolveTargetMachineId(): String =
        reauthExistingMachine?.machineId
            ?: _uiState.value.reauthMachineId
            ?: UUID.randomUUID().toString()

    private fun cancelActivePkceInternal(showNotice: Boolean) {
        val session = activePkceSession
        activePkceSession = null
        activePkceJob?.cancel()
        activePkceJob = null
        session?.close()
        _uiState.update { current ->
            current.copy(
                isAuthenticating = false,
                activeAuthProvider = null,
                statusNotice = if (showNotice) {
                    OnboardingStatusNotice(
                        message = SIGN_IN_CANCELLED_COPY,
                        isRetryable = false,
                    )
                } else {
                    current.statusNotice
                },
            )
        }
    }

    private fun mapOnboardingError(
        throwable: Throwable,
        fallbackMessage: String,
        retryAction: () -> Unit,
    ): HubNotice {
        val mapped = GatewayErrorMapper.map(
            throwable = throwable,
            fallbackMessage = fallbackMessage,
            retryAction = retryAction,
        )
        return mapped.copy(
            recoveryAction = HubRecoveryAction.RETRY,
            actionLabel = "Retry",
            retryAction = retryAction,
        )
    }

    override fun onCleared() {
        activePkceSession?.close()
        activePkceSession = null
        activePkceJob?.cancel()
        activeProbeJob?.cancel()
        activeSessionTokenJob?.cancel()
        cancelNousPortalJobsInternal()
        super.onCleared()
    }

    companion object {
        const val SIGN_IN_CANCELLED_COPY: String =
            "Sign-in cancelled. No credentials were saved."
        private const val SESSION_TOKEN_PROVIDER_NAME: String = "session-token"

        internal fun formatOAuthErrorNotice(callback: LoopbackCallbackResult.OAuthError): String {
            val errorCode = callback.error.trim().ifBlank { "oauth_error" }
            val description = callback.errorDescription
                ?.trim()
                ?.replace(Regex("\\s+"), " ")
                ?.take(120)
                ?.takeIf { it.isNotBlank() }
            return if (description != null) {
                "Sign-in declined: $errorCode ($description)"
            } else {
                "Sign-in declined: $errorCode"
            }
        }

        internal fun deriveDisplayName(normalizedBaseUrl: String): String {
            val host = runCatching { URI(normalizedBaseUrl).host }.getOrNull()
                ?.removeSurrounding("[", "]")
                ?.takeIf { it.isNotBlank() }
                ?: normalizedBaseUrl.substringAfter("://").substringBefore('/')
            return host
        }

        /**
         * Pure syntactic analyzer for Gateway URL input. Never performs DNS resolution or network I/O.
         *
         * Detects missing URL schemes and private/local host targets:
         * - Loopback (`localhost`, `*.localhost`, `127.0.0.0/8`, `::1`)
         * - RFC1918 IPv4 literals (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`)
         * - Tailscale CGNAT IPv4 literals (`100.64.0.0/10`)
         * - IPv6 Unique Local literals (`fc00::/7`)
         * - Local/Tailscale hostnames (`.local`, `.lan`, `.ts.net`)
         */
        internal fun analyzeGatewayUrlInput(rawUrl: String): GatewayUrlHints {
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) return GatewayUrlHints()
            if (trimmed.any { it.code <= 0x20 || it.code == 0x7F || it == '\\' }) {
                return GatewayUrlHints()
            }

            val lower = trimmed.lowercase(Locale.ROOT)
            val schemeDelimiter = lower.indexOf("://")
            val scheme: String?
            val authority: String
            val isMissingScheme: Boolean

            if (schemeDelimiter > 0) {
                scheme = lower.substring(0, schemeDelimiter)
                if (scheme != "http" && scheme != "https") {
                    return GatewayUrlHints()
                }
                authority = lower.substring(schemeDelimiter + 3)
                    .substringBefore('/')
                    .substringBefore('?')
                    .substringBefore('#')
                isMissingScheme = false
            } else {
                // Avoid flashing quick-fix chips while the user is still typing "http://" or "https://"
                if ("http://".startsWith(lower) || "https://".startsWith(lower)) {
                    return GatewayUrlHints()
                }
                val candidateAuthority = lower
                    .substringBefore('/')
                    .substringBefore('?')
                    .substringBefore('#')
                // Reject non-port colon schemes like "ftp:host" or "mailto:user"
                val colonCount = candidateAuthority.count { it == ':' }
                if (!candidateAuthority.startsWith("[") && colonCount == 1) {
                    val afterColon = candidateAuthority.substringAfter(':')
                    if (afterColon.isNotEmpty() && !afterColon.all { it.isDigit() }) {
                        return GatewayUrlHints()
                    }
                }
                scheme = null
                authority = candidateAuthority
                isMissingScheme = true
            }

            val host = extractHostSyntactically(authority) ?: return GatewayUrlHints()
            val isPrivate = isSyntacticallyPrivateHost(host)
            val looksLikeHost = isPrivate ||
                '.' in host ||
                ':' in host ||
                (!authority.startsWith("[") && authority.count { it == ':' } == 1 && authority.substringAfter(':').isNotEmpty())

            if (isMissingScheme && !looksLikeHost) {
                return GatewayUrlHints()
            }

            return GatewayUrlHints(
                isPrivateHost = isPrivate,
                isMissingScheme = isMissingScheme,
                isExplicitHttp = scheme == "http",
                isExplicitHttps = scheme == "https",
            )
        }

        private fun extractHostSyntactically(authority: String): String? {
            if (authority.isEmpty() || '@' in authority) return null
            val rawHost = if (authority.startsWith("[")) {
                val close = authority.indexOf(']')
                if (close <= 1) return null
                authority.substring(1, close)
            } else {
                val colonCount = authority.count { it == ':' }
                when {
                    colonCount == 0 -> authority
                    colonCount == 1 -> authority.substringBefore(':')
                    else -> authority // Bare IPv6 literal without brackets (e.g. ::1 or fd00::1)
                }
            }
            return rawHost.trimEnd('.').takeIf { it.isNotEmpty() }
        }

        internal fun isSyntacticallyPrivateHost(rawHost: String): Boolean {
            val host = rawHost.trim().lowercase(Locale.ROOT)
                .removeSurrounding("[", "]")
                .trimEnd('.')
            if (host.isEmpty()) return false

            if (host == "localhost" || host.endsWith(".localhost")) return true
            if (hasPrivateHostnameSuffix(host, ".local") ||
                hasPrivateHostnameSuffix(host, ".lan") ||
                hasPrivateHostnameSuffix(host, ".ts.net")
            ) {
                return true
            }
            if (isPrivateIpv4Literal(host)) return true
            if (isPrivateIpv6Literal(host)) return true
            return false
        }

        private fun hasPrivateHostnameSuffix(host: String, suffix: String): Boolean =
            host.length > suffix.length && host.endsWith(suffix)

        private fun isPrivateIpv4Literal(host: String): Boolean {
            val parts = host.split('.')
            if (parts.size != 4) return false
            val octets = IntArray(4)
            for (i in 0 until 4) {
                val part = parts[i]
                if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return false
                val value = part.toIntOrNull() ?: return false
                if (value !in 0..255) return false
                octets[i] = value
            }
            val b0 = octets[0]
            val b1 = octets[1]
            // Loopback: 127.0.0.0/8
            if (b0 == 127) return true
            // RFC1918: 10.0.0.0/8
            if (b0 == 10) return true
            // RFC1918: 172.16.0.0/12
            if (b0 == 172 && b1 in 16..31) return true
            // RFC1918: 192.168.0.0/16
            if (b0 == 192 && b1 == 168) return true
            // Tailscale / RFC 6598 CGNAT: 100.64.0.0/10
            if (b0 == 100 && b1 in 64..127) return true
            return false
        }

        private fun isPrivateIpv6Literal(host: String): Boolean {
            if (':' !in host) return false
            if (!host.all { it in '0'..'9' || it in 'a'..'f' || it == ':' }) return false
            if (host == "::1" || host == "0:0:0:0:0:0:0:1") return true
            val firstSegment = host.substringBefore(':')
            if (firstSegment.length == 4) {
                val firstValue = firstSegment.toIntOrNull(16) ?: return false
                // IPv6 ULA: fc00::/7 (fc00..fdff)
                if (firstValue in 0xFC00..0xFDFF) return true
            }
            return false
        }

        internal fun looksLikeLanOrTailscaleUrl(rawUrl: String): Boolean {
            val lower = rawUrl.trim().lowercase()
            if (lower.isEmpty()) return false
            if (lower.startsWith("http://")) return true
            val withoutScheme = lower.substringAfter("://").substringBefore('/')
            val hostPart = withoutScheme.removeSurrounding("[", "]").substringBefore(':')
            return hostPart == "localhost" ||
                hostPart.startsWith("127.") ||
                hostPart.startsWith("10.") ||
                hostPart.startsWith("192.168.") ||
                PRIVATE_172_REGEX.containsMatchIn(hostPart) ||
                TAILSCALE_CGNAT_REGEX.containsMatchIn(hostPart) ||
                hostPart.endsWith(".ts.net") ||
                hostPart.endsWith(".local") ||
                withoutScheme.contains(":9120")
        }

        private val PRIVATE_172_REGEX = Regex("""^172\.(1[6-9]|2\d|3[01])\.""")
        private val TAILSCALE_CGNAT_REGEX = Regex("""^100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.""")
    }
}
