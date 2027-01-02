@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.onboarding

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Password
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloContainedLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.shape.full
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.network.GatewayHostProbe
import app.pixelmark.hylo.core.protocol.AuthProviderDescriptor
import app.pixelmark.hylo.core.protocol.NousCloudAgent
import app.pixelmark.hylo.core.protocol.NousPortalOrg
import app.pixelmark.hylo.ui.chat.openSafeHyloUrl
import app.pixelmark.hylo.ui.common.HubNoticeBanner
import app.pixelmark.hylo.ui.common.NousDeviceCodeCard
import app.pixelmark.hylo.ui.common.EnforceWindowFlagSecure
import app.pixelmark.hylo.ui.settings.HYLO_PRIVACY_POLICY_URL
import kotlin.math.roundToInt

/**
 * Abstraction over RFC 8252 Chrome Custom Tabs launching (`D8`) so Robolectric UI tests can
 * intercept the loopback redirect URI deterministically without an installed browser package.
 */
fun interface NativeAuthTabLauncher {
    fun launch(context: Context, authorizeUrl: String)

    companion object {
        val ChromeCustomTab: NativeAuthTabLauncher = NativeAuthTabLauncher { context, authorizeUrl ->
            val uri = authorizeUrl.toUri()
            val scheme = uri.scheme?.lowercase()
            if (scheme != "https" && scheme != "http") {
                return@NativeAuthTabLauncher
            }
            val customTabsPackage = CustomTabsClient.getPackageName(context, null)
            val customTabsIntent = CustomTabsIntent.Builder()
                .setShowTitle(true)
                .build().apply {
                    if (!customTabsPackage.isNullOrBlank()) {
                        intent.setPackage(customTabsPackage)
                    }
                }
            if (context !is Activity) {
                customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            runCatching {
                customTabsIntent.launchUrl(context, uri)
            }.onFailure {
                val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    if (context !is Activity) {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                }
                runCatching { context.startActivity(fallback) }
            }
        }
    }
}

@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel,
    onOnboardingComplete: (String) -> Unit,
    modifier: Modifier = Modifier,
    onNavigateBack: (() -> Unit)? = null,
    authTabLauncher: NativeAuthTabLauncher = NativeAuthTabLauncher.ChromeCustomTab,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel, context, authTabLauncher) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is OnboardingEffect.LaunchAuthTab -> {
                    authTabLauncher.launch(context, effect.authorizeUrl)
                }

                is OnboardingEffect.Completed -> {
                    onOnboardingComplete(effect.machineId)
                }
            }
        }
    }

    LaunchedEffect(uiState.statusNotice) {
        val notice = uiState.statusNotice ?: return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            message = notice.message,
            actionLabel = if (notice.isRetryable) "Retry" else null,
            duration = SnackbarDuration.Short,
        )
        viewModel.dismissStatusNotice()
        if (notice.isRetryable && result == SnackbarResult.ActionPerformed) {
            viewModel.retryLastAuthAttempt()
        }
    }

    OnboardingContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onUrlChanged = viewModel::onUrlChanged,
        onApplyUrlScheme = viewModel::applyUrlSchemeQuickFix,
        onDisplayNameChanged = viewModel::onDisplayNameChanged,
        onToggleAdvancedOptions = viewModel::toggleAdvancedOptions,
        onAllowPrivateCleartextChanged = viewModel::onAllowPrivateCleartextChanged,
        onInlineAllowPrivateCleartextChanged = viewModel::onInlineAllowPrivateCleartextChanged,
        onCheckHost = viewModel::probeHost,
        onDismissProbeNotice = viewModel::dismissProbeNotice,
        onSelectProvider = viewModel::startInteractivePkce,
        onCancelPkce = viewModel::cancelActivePkce,
        onOpenSessionTokenSheet = viewModel::openSessionTokenSheet,
        onDismissSessionTokenSheet = viewModel::dismissSessionTokenSheet,
        onSessionTokenChanged = viewModel::onSessionTokenChanged,
        onToggleSessionTokenVisibility = viewModel::toggleSessionTokenVisibility,
        onVerifySessionToken = viewModel::verifyAndSaveSessionToken,
        modifier = modifier,
        onNavigateBack = onNavigateBack,
        nousPortalState = uiState.nousPortal,
        onStartNousPortalSignIn = viewModel::startNousPortalSignIn,
        onOpenNousPortalBrowser = viewModel::openNousPortalVerificationUrl,
        onCancelNousPortalSignIn = viewModel::cancelNousPortalSignIn,
        onDismissNousPortalNotice = viewModel::dismissNousPortalNotice,
        onSignOutNousPortal = viewModel::signOutNousPortal,
        onSelectNousPortalOrg = viewModel::selectNousPortalOrg,
        onRefreshNousCloudAgents = { viewModel.refreshNousCloudAgents() },
        onConnectNousCloudAgent = viewModel::connectNousCloudAgent,
        onTryDemo = viewModel::enterDemoMode,
    )
}

@Composable
internal fun OnboardingContent(
    uiState: OnboardingUiState,
    snackbarHostState: SnackbarHostState,
    onUrlChanged: (String) -> Unit,
    onDisplayNameChanged: (String) -> Unit,
    onToggleAdvancedOptions: () -> Unit,
    onAllowPrivateCleartextChanged: (Boolean) -> Unit,
    onCheckHost: () -> Unit,
    onSelectProvider: (AuthProviderDescriptor) -> Unit,
    onCancelPkce: () -> Unit,
    onOpenSessionTokenSheet: () -> Unit,
    onDismissSessionTokenSheet: () -> Unit,
    onSessionTokenChanged: (String) -> Unit,
    onToggleSessionTokenVisibility: () -> Unit,
    onVerifySessionToken: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateBack: (() -> Unit)? = null,
    onApplyUrlScheme: (String) -> Unit = {},
    onInlineAllowPrivateCleartextChanged: (Boolean) -> Unit = onAllowPrivateCleartextChanged,
    onDismissProbeNotice: () -> Unit = {},
    nousPortalState: NousPortalOnboardingState = uiState.nousPortal,
    onStartNousPortalSignIn: () -> Unit = {},
    onOpenNousPortalBrowser: () -> Unit = {},
    onCancelNousPortalSignIn: () -> Unit = {},
    onDismissNousPortalNotice: () -> Unit = {},
    onSignOutNousPortal: () -> Unit = {},
    onSelectNousPortalOrg: (NousPortalOrg) -> Unit = {},
    onRefreshNousCloudAgents: () -> Unit = {},
    onConnectNousCloudAgent: (NousCloudAgent) -> Unit = {},
    onCopyNousDeviceCode: (String) -> Unit = {},
    onTryDemo: () -> Unit = {},
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val calmerMotion = LocalHyloCalmerMotion.current
    var probeErrorTopPx by remember { mutableIntStateOf(-1) }
    var probedAuthTopPx by remember { mutableIntStateOf(-1) }

    LaunchedEffect(uiState.probeNotice, uiState.probedHost, probeErrorTopPx, probedAuthTopPx) {
        if (uiState.probeNotice == null) {
            probeErrorTopPx = -1
        }
        if (uiState.probedHost == null) {
            probedAuthTopPx = -1
        }
        if (uiState.probeNotice != null) {
            withFrameNanos { }
            if (probeErrorTopPx < 0) return@LaunchedEffect
            val targetScroll = probeErrorTopPx.coerceAtMost(scrollState.maxValue)
            if (targetScroll != scrollState.value) {
                if (calmerMotion) {
                    scrollState.scrollTo(targetScroll)
                } else {
                    scrollState.animateScrollTo(targetScroll)
                }
            }
        } else if (uiState.probedHost != null) {
            withFrameNanos { }
            if (probedAuthTopPx < 0) return@LaunchedEffect
            val targetScroll = probedAuthTopPx.coerceAtMost(scrollState.maxValue)
            if (targetScroll > scrollState.value) {
                if (calmerMotion) {
                    scrollState.scrollTo(targetScroll)
                } else {
                    scrollState.animateScrollTo(targetScroll)
                }
            }
        }
    }
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            if (onNavigateBack != null) {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = if (uiState.reauthMachineId != null) {
                                "Reconnect gateway"
                            } else {
                                "Add machine"
                            },
                            style = MaterialTheme.typography.titleLargeEmphasized,
                        )
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Studio Deck",
                            )
                        }
                    },
                    windowInsets = WindowInsets.statusBars,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ),
                )
            }
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        bottomBar = {
            if (onNavigateBack == null) {
                val isRealAuthBusy = uiState.isProbing ||
                    uiState.isAuthenticating ||
                    uiState.nousPortal.isStartingLogin ||
                    uiState.nousPortal.connectingAgentId != null
                OnboardingDemoDock(
                    isEnteringDemo = uiState.isEnteringDemo,
                    isRealAuthBusy = isRealAuthBusy,
                    onTryDemo = onTryDemo,
                )
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .then(if (onNavigateBack != null) Modifier.navigationBarsPadding() else Modifier)
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
        Column(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OnboardingHeroCard(
                isLoading = uiState.isProbing ||
                    uiState.isAuthenticating ||
                    uiState.isEnteringDemo ||
                    (nousPortalState.isStartingLogin && nousPortalState.activeDeviceCode == null) ||
                    nousPortalState.connectingAgentId != null,
            )

            NousPortalCard(
                state = nousPortalState,
                isBusy = uiState.isProbing || uiState.isAuthenticating || uiState.isEnteringDemo,
                onStartSignIn = onStartNousPortalSignIn,
                onOpenBrowser = onOpenNousPortalBrowser,
                onCancelSignIn = onCancelNousPortalSignIn,
                onDismissNotice = onDismissNousPortalNotice,
                onSignOut = onSignOutNousPortal,
                onSelectOrg = onSelectNousPortalOrg,
                onRefreshAgents = onRefreshNousCloudAgents,
                onConnectAgent = onConnectNousCloudAgent,
                onCopyDeviceCode = onCopyNousDeviceCode,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f))
                Text(
                    text = "OR SELF-HOSTED GATEWAY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider(modifier = Modifier.weight(1f))
            }

            GatewayEndpointFormCard(
                uiState = uiState,
                onUrlChanged = onUrlChanged,
                onApplyUrlScheme = onApplyUrlScheme,
                onDisplayNameChanged = onDisplayNameChanged,
                onToggleAdvancedOptions = onToggleAdvancedOptions,
                onAllowPrivateCleartextChanged = onAllowPrivateCleartextChanged,
                onInlineAllowPrivateCleartextChanged = onInlineAllowPrivateCleartextChanged,
                onCheckHost = onCheckHost,
            )

            val probeNotice = uiState.probeNotice
            if (probeNotice != null) {
                HubNoticeBanner(
                    notice = probeNotice,
                    onDismiss = onDismissProbeNotice,
                    onReconnect = onCheckHost,
                    onSignInAgain = onCheckHost,
                    onRetryFallback = onCheckHost,
                    dismissContentDescription = "Dismiss error",
                    modifier = Modifier
                        .onPlaced { coordinates ->
                            probeErrorTopPx = coordinates.positionInParent().y.roundToInt()
                        }
                        .testTag(OnboardingTestTags.PROBE_ERROR_CARD),
                )
            }

            val probedHost = uiState.probedHost
            if (probedHost != null) {
                ProbedAuthSection(
                    probedHost = probedHost,
                    isAuthenticating = uiState.isAuthenticating,
                    activeProvider = uiState.activeAuthProvider,
                    onSelectProvider = onSelectProvider,
                    onCancelPkce = onCancelPkce,
                    onOpenSessionTokenSheet = onOpenSessionTokenSheet,
                    modifier = Modifier.onPlaced { coordinates ->
                        probedAuthTopPx = coordinates.positionInParent().y.roundToInt()
                    },
                )
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                TextButton(
                    onClick = {
                        openSafeHyloUrl(
                            context = context,
                            rawUrl = HYLO_PRIVACY_POLICY_URL,
                            openInApp = true,
                        )
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(OnboardingTestTags.PRIVACY_POLICY_LINK),
                ) {
                    Text(
                        text = "Privacy Policy",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
        }
    }

    if (uiState.isSessionTokenSheetOpen) {
        SessionTokenSecureSheet(
            tokenInput = uiState.sessionTokenInput,
            tokenVisible = uiState.sessionTokenVisible,
            tokenError = uiState.sessionTokenError,
            isVerifying = uiState.isAuthenticating,
            normalizedBaseUrl = uiState.probedHost?.normalizedBaseUrl.orEmpty(),
            onTokenChanged = onSessionTokenChanged,
            onToggleVisibility = onToggleSessionTokenVisibility,
            onVerify = onVerifySessionToken,
            onDismiss = onDismissSessionTokenSheet,
        )
    }
}

@Composable
private fun OnboardingDemoDock(
    isEnteringDemo: Boolean,
    isRealAuthBusy: Boolean,
    onTryDemo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            HorizontalDivider(
                thickness = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "Explore a sample workspace offline. No account or gateway required.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(OnboardingTestTags.TRY_DEMO_SUPPORTING_TEXT),
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onTryDemo,
                    enabled = !isEnteringDemo && !isRealAuthBusy,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .semantics {
                            if (isEnteringDemo) {
                                liveRegion = LiveRegionMode.Polite
                                contentDescription = "Opening offline demo"
                            }
                        }
                        .testTag(OnboardingTestTags.TRY_DEMO_BUTTON),
                ) {
                    if (isEnteringDemo) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.primary,
                            contentDescription = "Opening offline demo",
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Opening demo...",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            maxLines = 1,
                        )
                    } else {
                        Text(
                            text = "Try demo",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingHeroCard(
    isLoading: Boolean,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(OnboardingTestTags.HERO_CARD),
        shape = MaterialTheme.shapes.extraLargeIncreased,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isLoading) {
                HyloContainedLoadingIndicator(
                    modifier = Modifier
                        .size(64.dp)
                        .testTag(OnboardingTestTags.HERO_LOADER),
                    containerColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.onPrimary,
                    contentDescription = "Probing gateway host",
                )
            } else {
                AgentPolygonAvatar(
                    shapeId = AgentShapeId.COOKIE_9,
                    contentDescription = "Hylo gateway emblem",
                    monogram = "H",
                    active = false,
                    visualSize = 64.dp,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }

            Text(
                text = "Link your gateway",
                style = MaterialTheme.typography.headlineLargeEmphasized,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 24.sp,
                    maxFontSize = 32.sp,
                    stepSize = 2.sp,
                ),
            )

            Text(
                text = "Connect Hylo to a Hermes Gateway host on your home network, Tailscale, or HTTPS tunnel.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GatewayEndpointFormCard(
    uiState: OnboardingUiState,
    onUrlChanged: (String) -> Unit,
    onApplyUrlScheme: (String) -> Unit,
    onDisplayNameChanged: (String) -> Unit,
    onToggleAdvancedOptions: () -> Unit,
    onAllowPrivateCleartextChanged: (Boolean) -> Unit,
    onInlineAllowPrivateCleartextChanged: (Boolean) -> Unit,
    onCheckHost: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val urlError = uiState.urlError
    val context = LocalContext.current
    val isBusy = uiState.isProbing || uiState.isAuthenticating
    val hints = uiState.urlHints
    val showInlineLocalHttpSwitch = hints.isPrivateHost &&
        (hints.isMissingScheme || hints.isExplicitHttp)
    val showContextualUrlCard = hints.isMissingScheme || showInlineLocalHttpSwitch

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = uiState.urlInput,
                onValueChange = onUrlChanged,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .semantics {
                        if (urlError != null) {
                            error(urlError)
                        }
                    }
                    .testTag(OnboardingTestTags.URL_INPUT),
                enabled = !uiState.isProbing && !uiState.isAuthenticating,
                label = { Text("Gateway URL") },
                placeholder = {
                    Text(
                        text = "https://hermes.example.com or http://100.x.y.z:9120",
                        fontFamily = HyloMonoFontFamily,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                trailingIcon = {
                    if (uiState.urlInput.isBlank()) {
                        IconButton(
                            onClick = {
                                val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val pasted = manager?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                                if (!pasted.isNullOrEmpty()) {
                                    onUrlChanged(pasted)
                                }
                            },
                            enabled = !uiState.isProbing && !uiState.isAuthenticating,
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = "Paste gateway URL",
                            )
                        }
                    } else {
                        IconButton(
                            onClick = { onUrlChanged("") },
                            enabled = !uiState.isProbing && !uiState.isAuthenticating,
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Clear gateway URL",
                            )
                        }
                    }
                },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                singleLine = true,
                isError = urlError != null,
                supportingText = urlError?.let { errText ->
                    {
                        Text(
                            text = errText,
                            modifier = Modifier.testTag(OnboardingTestTags.URL_ERROR_TEXT),
                        )
                    }
                },
                shape = MaterialTheme.shapes.small,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(
                    onGo = { onCheckHost() },
                ),
            )

            if (showContextualUrlCard) {
                ContextualUrlGuidanceCard(
                    hints = hints,
                    allowPrivateCleartext = uiState.allowPrivateCleartext,
                    showInlineLocalHttpSwitch = showInlineLocalHttpSwitch,
                    enabled = !isBusy,
                    onApplyUrlScheme = onApplyUrlScheme,
                    onAllowPrivateCleartextChanged = onInlineAllowPrivateCleartextChanged,
                )
            }

            TextButton(
                onClick = onToggleAdvancedOptions,
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(OnboardingTestTags.ADVANCED_NETWORK_TOGGLE),
            ) {
                Icon(
                    imageVector = if (uiState.advancedOptionsExpanded) {
                        Icons.Default.ExpandLess
                    } else {
                        Icons.Default.ExpandMore
                    },
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Advanced network options",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }

            if (uiState.advancedOptionsExpanded) {
                OutlinedTextField(
                    value = uiState.displayNameInput,
                    onValueChange = onDisplayNameChanged,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(OnboardingTestTags.DISPLAY_NAME_INPUT),
                    enabled = !uiState.isProbing && !uiState.isAuthenticating,
                    label = { Text("Machine label (optional)") },
                    placeholder = { Text("Studio workstation") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    shape = MaterialTheme.shapes.small,
                )

                SegmentedListItem(
                    checked = uiState.allowPrivateCleartext,
                    onCheckedChange = onAllowPrivateCleartextChanged,
                    shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(OnboardingTestTags.ALLOW_CLEARTEXT_SWITCH),
                    enabled = !uiState.isProbing && !uiState.isAuthenticating,
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    supportingContent = {
                        Text(
                            text = "Allows unencrypted http:// only on your home network, local device, or Tailscale.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = uiState.allowPrivateCleartext,
                            onCheckedChange = null,
                            enabled = !uiState.isProbing && !uiState.isAuthenticating,
                        )
                    },
                    content = {
                        Text(
                            text = "Allow private LAN or Tailscale HTTP",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                        )
                    },
                )
            }

            Button(
                onClick = onCheckHost,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(OnboardingTestTags.CHECK_HOST_BUTTON),
                enabled = !uiState.isProbing && !uiState.isAuthenticating,
                shape = MaterialTheme.shapes.full,
            ) {
                if (uiState.isProbing) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.onPrimary,
                        contentDescription = "Checking host",
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Checking...",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                } else {
                    Text(
                        text = "Check host",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContextualUrlGuidanceCard(
    hints: GatewayUrlHints,
    allowPrivateCleartext: Boolean,
    showInlineLocalHttpSwitch: Boolean,
    enabled: Boolean,
    onApplyUrlScheme: (String) -> Unit,
    onAllowPrivateCleartextChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val guidanceText = when {
        hints.isPrivateHost && hints.isMissingScheme ->
            "Private network address detected. Choose a protocol or allow local HTTP."
        hints.isPrivateHost && hints.isExplicitHttp ->
            "Private network address detected. Allow local HTTP to connect without HTTPS."
        else ->
            "Add a protocol to connect to this gateway."
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(OnboardingTestTags.CONTEXTUAL_URL_CARD),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Icon(
                    imageVector = if (hints.isPrivateHost) Icons.Rounded.Wifi else Icons.Rounded.Link,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(20.dp),
                )
                Text(
                    text = guidanceText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (hints.isMissingScheme) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (hints.isPrivateHost) {
                        AssistChip(
                            onClick = { onApplyUrlScheme("http") },
                            enabled = enabled,
                            label = {
                                Text(
                                    text = "Use http:// (local)",
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(OnboardingTestTags.USE_HTTP_CHIP),
                        )
                    }
                    AssistChip(
                        onClick = { onApplyUrlScheme("https") },
                        enabled = enabled,
                        label = {
                            Text(
                                text = "Use https://",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(OnboardingTestTags.USE_HTTPS_CHIP),
                    )
                }
            }

            if (showInlineLocalHttpSwitch) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .toggleable(
                            value = allowPrivateCleartext,
                            enabled = enabled,
                            role = Role.Switch,
                            onValueChange = onAllowPrivateCleartextChanged,
                        )
                        .padding(top = 2.dp)
                        .testTag(OnboardingTestTags.INLINE_ALLOW_CLEARTEXT_SWITCH),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "Allow local HTTP",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Home network, local device, or Tailscale only.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = allowPrivateCleartext,
                        onCheckedChange = null,
                        enabled = enabled,
                    )
                }
            }
        }
    }
}

@Composable
private fun ProbedAuthSection(
    probedHost: GatewayHostProbe,
    isAuthenticating: Boolean,
    activeProvider: AuthProviderDescriptor?,
    onSelectProvider: (AuthProviderDescriptor) -> Unit,
    onCancelPkce: () -> Unit,
    onOpenSessionTokenSheet: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (probedHost.providers.isNotEmpty()) {
                    "Sign-in methods"
                } else {
                    "Deployment Session Token"
                },
                style = MaterialTheme.typography.titleMediumEmphasized,
            )

            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                val versionLabel = probedHost.status.version.takeIf { it.isNotBlank() }?.let { "v$it" }
                    ?: probedHost.status.gatewayState.ifBlank { "ready" }
                Text(
                    text = versionLabel,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (probedHost.providers.isNotEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                probedHost.providers.forEachIndexed { index, provider ->
                    val presentation = provider.toOnboardingPresentation()
                    val isThisProviderActive = isAuthenticating && activeProvider?.name == provider.name

                    SegmentedListItem(
                        onClick = { onSelectProvider(provider) },
                        shapes = ListItemDefaults.segmentedShapes(
                            index = index,
                            count = probedHost.providers.size,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = 64.dp,
                            )
                            .testTag("${OnboardingTestTags.PROVIDER_CARD_PREFIX}${provider.name}"),
                        enabled = !isAuthenticating,
                        colors = ListItemDefaults.segmentedColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                        leadingContent = {
                            Icon(
                                imageVector = if (provider.supportsPassword || provider.name.equals("basic", ignoreCase = true)) {
                                    Icons.Default.Password
                                } else {
                                    Icons.Default.Lock
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        },
                        supportingContent = {
                            Text(
                                text = presentation.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        trailingContent = {
                            if (isThisProviderActive) {
                                HyloLoadingIndicator(
                                    modifier = Modifier.size(24.dp),
                                    contentDescription = "Awaiting browser callback",
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                )
                            }
                        },
                        content = {
                            Text(
                                text = presentation.title,
                                style = MaterialTheme.typography.titleMediumEmphasized,
                            )
                        },
                    )
                }
            }

            if (isAuthenticating) {
                OutlinedButton(
                    onClick = onCancelPkce,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(OnboardingTestTags.CANCEL_PKCE_BUTTON),
                ) {
                    Text(
                        text = "Cancel sign-in",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }

            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                TextButton(
                    onClick = onOpenSessionTokenSheet,
                    enabled = !isAuthenticating,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(OnboardingTestTags.OPEN_SESSION_TOKEN_SHEET_BUTTON),
                ) {
                    Text(
                        text = "Use a Deployment Session Token instead",
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        } else {
            SegmentedListItem(
                onClick = onOpenSessionTokenSheet,
                shapes = ListItemDefaults.segmentedShapes(index = 0, count = 1),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = 64.dp,
                    )
                    .testTag(OnboardingTestTags.OPEN_SESSION_TOKEN_SHEET_BUTTON),
                enabled = !isAuthenticating,
                colors = ListItemDefaults.segmentedColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
                leadingContent = {
                    Icon(
                        imageVector = Icons.Default.Key,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                },
                supportingContent = {
                    Text(
                        text = "Paste HERMES_DASHBOARD_SESSION_TOKEN inside a screenshot-protected sheet.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                trailingContent = {
                    Surface(
                        shape = MaterialTheme.shapes.full,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) {
                        Text(
                            text = "Enter token",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                },
                content = {
                    Text(
                        text = "Verify & connect with token",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                    )
                },
            )
        }
    }
}

@Composable
private fun SessionTokenSecureSheet(
    tokenInput: String,
    tokenVisible: Boolean,
    tokenError: String?,
    isVerifying: Boolean,
    normalizedBaseUrl: String,
    onTokenChanged: (String) -> Unit,
    onToggleVisibility: () -> Unit,
    onVerify: () -> Unit,
    onDismiss: () -> Unit,
) {
    val activityWindow = LocalContext.current.findActivity()?.window
    EnforceWindowFlagSecure(activityWindow)

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val secureFieldState = remember { TextFieldState(initialText = tokenInput) }
    LaunchedEffect(tokenInput) {
        if (secureFieldState.text.toString() != tokenInput) {
            secureFieldState.setTextAndPlaceCursorAtEnd(tokenInput)
        }
    }
    LaunchedEffect(secureFieldState) {
        snapshotFlow { secureFieldState.text.toString() }.collect { latest ->
            onTokenChanged(latest)
        }
    }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        secure = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Deployment Session Token",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )

            if (normalizedBaseUrl.isNotBlank()) {
                Text(
                    text = normalizedBaseUrl,
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            OutlinedSecureTextField(
                state = secureFieldState,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .semantics {
                        if (tokenError != null) {
                            error(tokenError)
                        }
                    }
                    .testTag(OnboardingTestTags.SESSION_TOKEN_INPUT),
                enabled = !isVerifying,
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = HyloMonoFontFamily),
                label = { Text("Session token") },
                placeholder = {
                    Text(
                        text = "HERMES_DASHBOARD_SESSION_TOKEN",
                        fontFamily = HyloMonoFontFamily,
                    )
                },
                trailingIcon = {
                    IconButton(
                        onClick = onToggleVisibility,
                        modifier = Modifier.defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        ),
                    ) {
                        Icon(
                            imageVector = if (tokenVisible) {
                                Icons.Default.VisibilityOff
                            } else {
                                Icons.Default.Visibility
                            },
                            contentDescription = if (tokenVisible) "Hide token" else "Show token",
                        )
                    }
                },
                supportingText = tokenError?.let { msg ->
                    { Text(text = msg) }
                },
                isError = tokenError != null,
                textObfuscationMode = if (tokenVisible) {
                    TextObfuscationMode.Visible
                } else {
                    TextObfuscationMode.Hidden
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = KeyboardType.Password,
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = KeyboardActionHandler {
                    onVerify()
                },
                shape = MaterialTheme.shapes.small,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isVerifying,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(OnboardingTestTags.DISMISS_SESSION_TOKEN_SHEET_BUTTON),
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }

                Button(
                    onClick = onVerify,
                    enabled = !isVerifying,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(OnboardingTestTags.VERIFY_SESSION_TOKEN_BUTTON),
                ) {
                    if (isVerifying) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(18.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            contentDescription = "Verifying token",
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    Text(
                        text = "Verify & connect",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun NousPortalCard(
    state: NousPortalOnboardingState,
    isBusy: Boolean,
    onStartSignIn: () -> Unit,
    onOpenBrowser: () -> Unit,
    onCancelSignIn: () -> Unit,
    onDismissNotice: () -> Unit,
    onSignOut: () -> Unit,
    onSelectOrg: (NousPortalOrg) -> Unit,
    onRefreshAgents: () -> Unit,
    onConnectAgent: (NousCloudAgent) -> Unit,
    onCopyDeviceCode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(OnboardingTestTags.NOUS_PORTAL_CARD),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column {
                        Text(
                            text = "Nous Portal & Hermes Cloud",
                            style = MaterialTheme.typography.titleMediumEmphasized,
                        )
                        Text(
                            text = if (state.isSignedIn) {
                                buildString {
                                    append("Signed in")
                                    if (state.accountLabel.isNotBlank()) {
                                        append(" · ")
                                        append(state.accountLabel)
                                    }
                                }
                            } else {
                                "Sign in with Nous Portal to discover and 1-tap connect Hermes Cloud agents"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (state.isSignedIn) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onRefreshAgents,
                            enabled = !state.isLoadingAgents && state.connectingAgentId == null,
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(OnboardingTestTags.NOUS_PORTAL_REFRESH_AGENTS_BUTTON),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh cloud agents",
                            )
                        }
                        TextButton(
                            onClick = onSignOut,
                            enabled = state.connectingAgentId == null,
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(OnboardingTestTags.NOUS_PORTAL_SIGN_OUT_BUTTON),
                        ) {
                            Text(
                                text = "Sign out",
                                style = MaterialTheme.typography.labelLargeEmphasized,
                            )
                        }
                    }
                }
            }

            val errorNotice = state.errorNotice
            if (errorNotice != null) {
                HubNoticeBanner(
                    notice = errorNotice,
                    onDismiss = onDismissNotice,
                    onReconnect = onRefreshAgents,
                    onSignInAgain = onStartSignIn,
                    onRetryFallback = if (state.isSignedIn) onRefreshAgents else onStartSignIn,
                    dismissContentDescription = "Dismiss Nous Portal notice",
                    modifier = Modifier.testTag(OnboardingTestTags.NOUS_PORTAL_ERROR_BANNER),
                )
            }

            val deviceCode = state.activeDeviceCode
            if (deviceCode != null) {
                NousDeviceCodeCard(
                    userCode = deviceCode.userCode,
                    title = "Approve sign-in in Nous Portal",
                    subtitle = "Enter this verification code at Nous Portal, or open the link directly:",
                    showLoadingIndicator = state.isStartingLogin,
                    loadingContentDescription = "Waiting for approval in Nous Portal",
                    onOpenBrowser = onOpenBrowser,
                    onCancel = onCancelSignIn,
                    onCodeCopied = onCopyDeviceCode,
                    shape = MaterialTheme.shapes.large,
                    contentPadding = PaddingValues(16.dp),
                    titleStyle = MaterialTheme.typography.titleSmallEmphasized,
                    buttonTextStyle = MaterialTheme.typography.labelLargeEmphasized,
                    userCodeTestTag = OnboardingTestTags.NOUS_PORTAL_USER_CODE_TEXT,
                    cancelButtonTestTag = OnboardingTestTags.NOUS_PORTAL_CANCEL_LOGIN_BUTTON,
                    openBrowserButtonTestTag = OnboardingTestTags.NOUS_PORTAL_OPEN_BROWSER_BUTTON,
                    modifier = Modifier.testTag(OnboardingTestTags.NOUS_PORTAL_DEVICE_CODE_CARD),
                )
            } else if (!state.isSignedIn) {
                FilledTonalButton(
                    onClick = onStartSignIn,
                    enabled = !isBusy && !state.isStartingLogin,
                    shape = MaterialTheme.shapes.full,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(OnboardingTestTags.NOUS_PORTAL_SIGN_IN_BUTTON),
                ) {
                    if (state.isStartingLogin) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(18.dp),
                            contentDescription = "Starting Nous Portal sign-in",
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Requesting code...",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Sign in with Nous Portal",
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    }
                }
            } else {
                if (state.availableOrgs.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = if (state.needsOrgSelection) {
                                "Choose a workspace"
                            } else {
                                "Workspace"
                            },
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.availableOrgs.forEach { org ->
                                val selected = org.id == state.selectedOrgId
                                FilterChip(
                                    selected = selected,
                                    onClick = { onSelectOrg(org) },
                                    label = {
                                        Text(
                                            text = org.displayTitle,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                        .testTag("${OnboardingTestTags.NOUS_PORTAL_ORG_CHIP_PREFIX}${org.id}"),
                                )
                            }
                        }
                    }
                } else if (!state.selectedOrgName.isNullOrBlank()) {
                    Text(
                        text = "Workspace: ${state.selectedOrgName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                HorizontalDivider()

                if (state.isLoadingAgents) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(20.dp),
                            contentDescription = "Loading cloud agents",
                        )
                        Text(
                            text = "Loading Hermes Cloud agents...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else if (state.cloudAgents.isEmpty()) {
                    Text(
                        text = if (state.needsOrgSelection) {
                            "Select an organization above to list Hermes Cloud agents."
                        } else {
                            "No Hermes Cloud agents found in this workspace. If you use a self-hosted Hermes server, add it below — you can authorize Nous models on that host in Agents > Models."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.cloudAgents.forEach { agent ->
                            val isConnecting = state.connectingAgentId == agent.id
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("${OnboardingTestTags.NOUS_PORTAL_AGENT_ROW_PREFIX}${agent.id}"),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainer,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = agent.displayName,
                                            style = MaterialTheme.typography.titleSmallEmphasized,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = buildString {
                                                append(agent.statusBadgeLabel())
                                                if (agent.health.isNotBlank() &&
                                                    !agent.health.equals("UNKNOWN", ignoreCase = true)
                                                ) {
                                                    append(" · ")
                                                    append(agent.health.lowercase().replaceFirstChar { it.uppercase() })
                                                }
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    FilledTonalButton(
                                        onClick = { onConnectAgent(agent) },
                                        enabled = state.connectingAgentId == null,
                                        modifier = Modifier
                                            .defaultMinSize(
                                                minWidth = HyloMotion.MinimumTouchTarget,
                                                minHeight = HyloMotion.MinimumTouchTarget,
                                            )
                                            .testTag("${OnboardingTestTags.NOUS_PORTAL_CONNECT_AGENT_PREFIX}${agent.id}"),
                                    ) {
                                        if (isConnecting) {
                                            HyloLoadingIndicator(
                                                modifier = Modifier.size(16.dp),
                                                contentDescription = "Connecting to ${agent.displayName}",
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = "Connecting...",
                                                style = MaterialTheme.typography.labelMediumEmphasized,
                                            )
                                        } else {
                                            Text(
                                                text = if (agent.isAsleep) "Wake & Connect" else "Connect",
                                                style = MaterialTheme.typography.labelMediumEmphasized,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
