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
import app.pixelmark.hylo.ui.common.ProxyAuthFormReducer
import app.pixelmark.hylo.ui.common.ProxyAuthFormState
import app.pixelmark.hylo.ui.common.ProxyAuthPreset
import app.pixelmark.hylo.ui.common.ProxyAuthValidationResult
import app.pixelmark.hylo.ui.common.ProxyAuthValidator
import java.net.URI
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
    private var activeReauthHeadersJob: Job? = null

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
                    probeError = null,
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
        activeReauthHeadersJob?.cancel()
        activeReauthHeadersJob = null
        reauthExistingMachine = existingMachine
        if (existingMachine == null) {
            _uiState.value = OnboardingUiState()
        } else {
            _uiState.value = OnboardingUiState(
                reauthMachineId = existingMachine.machineId,
                urlInput = existingMachine.baseUrl,
                displayNameInput = existingMachine.displayName,
                allowPrivateCleartext = existingMachine.allowPrivateCleartext,
                advancedOptionsExpanded = existingMachine.allowPrivateCleartext,
            )
            activeReauthHeadersJob = viewModelScope.launch {
                val existingHeaders = runCatching {
                    credentialVault.getCredentials(existingMachine.machineId)?.customHeaders.orEmpty()
                }.getOrDefault(emptyMap())
                val prefilledProxyAuth = ProxyAuthFormState.fromHeaders(existingHeaders)
                _uiState.update { current ->
                    if (current.reauthMachineId != existingMachine.machineId) {
                        current
                    } else {
                        current.copy(
                            proxyAuth = prefilledProxyAuth,
                            advancedOptionsExpanded = current.advancedOptionsExpanded || existingHeaders.isNotEmpty(),
                        )
                    }
                }
            }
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
                        errorMessage = "Nous Portal login client is unavailable in this configuration.",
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
                    errorMessage = null,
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
                            errorMessage = null,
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
                            errorMessage = err.message ?: "Nous Portal sign-in failed.",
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
                    errorMessage = null,
                ),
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
                        errorMessage = null,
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
                        errorMessage = null,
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
                                    errorMessage = "${target.displayName} is still starting up. Try connecting again in a moment.",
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
                                    errorMessage = validation.message,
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
                                displayNameInput = target.displayName,
                                nousPortal = current.nousPortal.copy(
                                    connectingAgentId = null,
                                    errorMessage = "${passResult.message} Probing host for browser sign-in below.",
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
                            errorMessage = err.message ?: "Failed to connect to ${agent.displayName}.",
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
                    errorMessage = null,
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
                    errorMessage = null,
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
                                errorMessage = null,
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
                                errorMessage = null,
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
                        errorMessage = err.message ?: "Unable to discover Hermes Cloud agents.",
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
        _uiState.update { current ->
            current.copy(
                urlInput = newUrl,
                urlError = null,
                probeError = null,
                statusNotice = null,
                probedHost = if (current.probedHost?.normalizedBaseUrl != newUrl.trim().trimEnd('/')) {
                    null
                } else {
                    current.probedHost
                },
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
                probeError = null,
            )
        }
    }

    fun onProxyAuthPresetSelected(preset: ProxyAuthPreset) {
        _uiState.update { current ->
            current.copy(
                proxyAuth = ProxyAuthFormReducer.selectPreset(current.proxyAuth, preset),
                probeError = null,
            )
        }
    }

    fun onProxyCfClientIdChanged(value: String) {
        _uiState.update { current ->
            current.copy(
                proxyAuth = ProxyAuthFormReducer.updateCfClientId(current.proxyAuth, value),
                probeError = null,
            )
        }
    }

    fun onProxyCfClientSecretChanged(value: String) {
        _uiState.update { current ->
            current.copy(
                proxyAuth = ProxyAuthFormReducer.updateCfClientSecret(current.proxyAuth, value),
                probeError = null,
            )
        }
    }

    fun onToggleProxyCfSecretVisibility() {
        _uiState.update { current ->
            current.copy(
                proxyAuth = ProxyAuthFormReducer.toggleCfSecretVisibility(current.proxyAuth),
            )
        }
    }

    fun onProxyPangolinTokenIdChanged(value: String) {
        _uiState.update { current ->
            current.copy(
                proxyAuth = ProxyAuthFormReducer.updatePangolinTokenId(current.proxyAuth, value),
                probeError = null,
            )
        }
    }

    fun onProxyPangolinTokenChanged(value: String) {
        _uiState.update { current ->
            current.copy(
                proxyAuth = ProxyAuthFormReducer.updatePangolinToken(current.proxyAuth, value),
                probeError = null,
            )
        }
    }

    fun onToggleProxyPangolinTokenVisibility() {
        _uiState.update { current ->
            current.copy(
                proxyAuth = ProxyAuthFormReducer.togglePangolinTokenVisibility(current.proxyAuth),
            )
        }
    }

    fun onAddProxyCustomHeader() {
        _uiState.update { current ->
            current.copy(
                proxyAuth = ProxyAuthFormReducer.addCustomHeaderRow(current.proxyAuth),
                probeError = null,
            )
        }
    }

    fun onProxyCustomHeaderNameChanged(rowId: Long, name: String) {
        _uiState.update { current ->
            current.copy(
                proxyAuth = ProxyAuthFormReducer.updateCustomHeaderName(current.proxyAuth, rowId, name),
                probeError = null,
            )
        }
    }

    fun onProxyCustomHeaderValueChanged(rowId: Long, value: String) {
        _uiState.update { current ->
            current.copy(
                proxyAuth = ProxyAuthFormReducer.updateCustomHeaderValue(current.proxyAuth, rowId, value),
                probeError = null,
            )
        }
    }

    fun onToggleProxyCustomHeaderVisibility(rowId: Long) {
        _uiState.update { current ->
            current.copy(
                proxyAuth = ProxyAuthFormReducer.toggleCustomHeaderVisibility(current.proxyAuth, rowId),
            )
        }
    }

    fun onRemoveProxyCustomHeader(rowId: Long) {
        _uiState.update { current ->
            current.copy(
                proxyAuth = ProxyAuthFormReducer.removeCustomHeaderRow(current.proxyAuth, rowId),
                probeError = null,
            )
        }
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
                probeError = null,
                statusNotice = null,
                isProbing = true,
                isSessionTokenSheetOpen = false,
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
                                probeError = null,
                                probedHost = null,
                                isSessionTokenSheetOpen = false,
                                advancedOptionsExpanded = current.advancedOptionsExpanded || revealAdvanced,
                            )
                        }
                    }

                    is EndpointValidationResult.Valid -> {
                        val isHttps = ProxyAuthValidator.isHttpsUrl(validation.normalizedBaseUrl)
                        val proxyHeaders = when (
                            val proxyValidation = ProxyAuthValidator.validateAndBuild(
                                state = snapshot.proxyAuth,
                                isHttps = isHttps,
                            )
                        ) {
                            is ProxyAuthValidationResult.Invalid -> {
                                _uiState.update { current ->
                                    current.copy(
                                        isProbing = false,
                                        probedHost = null,
                                        proxyAuth = proxyValidation.updatedState,
                                        advancedOptionsExpanded = true,
                                    )
                                }
                                return@launch
                            }
                            is ProxyAuthValidationResult.Valid -> proxyValidation.headers
                        }

                        val probe = restClient.probeHost(
                            baseUrl = validation.normalizedBaseUrl,
                            allowPrivateCleartext = snapshot.allowPrivateCleartext,
                            customHeaders = proxyHeaders,
                        )
                        _uiState.update { current ->
                            current.copy(
                                isProbing = false,
                                probedHost = probe,
                                probeError = null,
                                proxyAuth = current.proxyAuth.clearErrors(),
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
                        probeError = if (endpointRejected == null) netEx.error.message else null,
                    )
                }
            } catch (unexpected: Throwable) {
                _uiState.update { current ->
                    current.copy(
                        isProbing = false,
                        probedHost = null,
                        probeError = unexpected.message ?: "Unable to reach Hermes Gateway host.",
                    )
                }
            }
        }
    }

    fun startInteractivePkce(provider: AuthProviderDescriptor) {
        val snapshot = _uiState.value
        val probe = snapshot.probedHost ?: return
        if (snapshot.isAuthenticating || snapshot.isProbing) return

        val isHttps = ProxyAuthValidator.isHttpsUrl(probe.normalizedBaseUrl)
        val proxyHeaders = when (
            val proxyValidation = ProxyAuthValidator.validateAndBuild(
                state = snapshot.proxyAuth,
                isHttps = isHttps,
            )
        ) {
            is ProxyAuthValidationResult.Invalid -> {
                _uiState.update { current ->
                    current.copy(
                        proxyAuth = proxyValidation.updatedState,
                        advancedOptionsExpanded = true,
                    )
                }
                return
            }
            is ProxyAuthValidationResult.Valid -> proxyValidation.headers
        }

        cancelActivePkceInternal(showNotice = false)

        _uiState.update { current ->
            current.copy(
                isAuthenticating = true,
                activeAuthProvider = provider,
                lastAttemptedProvider = provider,
                statusNotice = null,
                probeError = null,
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
                            probeError = startEx.message ?: "Failed to bind local 127.0.0.1 PKCE callback port.",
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
                            urlError = urlEx.message ?: "Invalid Gateway authorize URL.",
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
                            customHeaders = proxyHeaders,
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
                        credentialVault.saveCustomHeaders(
                            machineId = machineId,
                            customHeaders = proxyHeaders,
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
                        probeError = failure.message ?: "Native PKCE token exchange failed.",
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
        activeReauthHeadersJob?.cancel()
        activeReauthHeadersJob = null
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

        val isHttps = ProxyAuthValidator.isHttpsUrl(probe.normalizedBaseUrl)
        val proxyHeaders = when (
            val proxyValidation = ProxyAuthValidator.validateAndBuild(
                state = snapshot.proxyAuth,
                isHttps = isHttps,
            )
        ) {
            is ProxyAuthValidationResult.Invalid -> {
                _uiState.update { current ->
                    current.copy(
                        proxyAuth = proxyValidation.updatedState,
                        advancedOptionsExpanded = true,
                        isSessionTokenSheetOpen = false,
                    )
                }
                return
            }
            is ProxyAuthValidationResult.Valid -> proxyValidation.headers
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
                    customHeaders = proxyHeaders,
                )
                credentialVault.saveCustomHeaders(
                    machineId = candidateMachineId,
                    customHeaders = proxyHeaders,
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

    override fun onCleared() {
        activePkceSession?.close()
        activePkceSession = null
        activePkceJob?.cancel()
        activeProbeJob?.cancel()
        activeSessionTokenJob?.cancel()
        activeReauthHeadersJob?.cancel()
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
    }
}
