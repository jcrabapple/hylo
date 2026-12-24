@file:OptIn(ExperimentalMaterial3Api::class)

package app.pixelmark.hylo.ui.onboarding

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Refresh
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloContainedLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.full
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.network.GatewayHostProbe
import app.pixelmark.hylo.core.protocol.AuthProviderDescriptor
import app.pixelmark.hylo.core.protocol.NousCloudAgent
import app.pixelmark.hylo.core.protocol.NousPortalOrg
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.ui.chat.openSafeHyloUrl
import app.pixelmark.hylo.ui.common.EnforceWindowFlagSecure
import app.pixelmark.hylo.ui.settings.HYLO_PRIVACY_POLICY_URL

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
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    var isIgnoringBatteryOptimizations by remember(context) {
        mutableStateOf(HyloLiveUpdateManager.isIgnoringBatteryOptimizations(context))
    }
    var notificationsGranted by remember(context) {
        mutableStateOf(HyloLiveUpdateManager.canPostNotifications(context))
    }
    val notificationsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsGranted = granted || HyloLiveUpdateManager.canPostNotifications(context)
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isIgnoringBatteryOptimizations =
                    HyloLiveUpdateManager.isIgnoringBatteryOptimizations(context)
                notificationsGranted =
                    HyloLiveUpdateManager.canPostNotifications(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
            message = notice,
            actionLabel = "Retry",
            duration = SnackbarDuration.Short,
        )
        viewModel.dismissStatusNotice()
        if (result == SnackbarResult.ActionPerformed) {
            viewModel.retryLastAuthAttempt()
        }
    }

    OnboardingContent(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onUrlChanged = viewModel::onUrlChanged,
        onDisplayNameChanged = viewModel::onDisplayNameChanged,
        onToggleAdvancedOptions = viewModel::toggleAdvancedOptions,
        onAllowPrivateCleartextChanged = viewModel::onAllowPrivateCleartextChanged,
        onCheckHost = viewModel::probeHost,
        onSelectProvider = viewModel::startInteractivePkce,
        onCancelPkce = viewModel::cancelActivePkce,
        onOpenSessionTokenSheet = viewModel::openSessionTokenSheet,
        onDismissSessionTokenSheet = viewModel::dismissSessionTokenSheet,
        onSessionTokenChanged = viewModel::onSessionTokenChanged,
        onToggleSessionTokenVisibility = viewModel::toggleSessionTokenVisibility,
        onVerifySessionToken = viewModel::verifyAndSaveSessionToken,
        modifier = modifier,
        onNavigateBack = onNavigateBack,
        isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
        onOpenBatteryOptimizationSettings = {
            HyloLiveUpdateManager.openBatteryOptimizationSettings(context)
        },
        notificationsGranted = notificationsGranted,
        onRequestNotificationsPermission = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        },
        nousPortalState = uiState.nousPortal,
        onStartNousPortalSignIn = viewModel::startNousPortalSignIn,
        onOpenNousPortalBrowser = viewModel::openNousPortalVerificationUrl,
        onCancelNousPortalSignIn = viewModel::cancelNousPortalSignIn,
        onSignOutNousPortal = viewModel::signOutNousPortal,
        onSelectNousPortalOrg = viewModel::selectNousPortalOrg,
        onRefreshNousCloudAgents = { viewModel.refreshNousCloudAgents() },
        onConnectNousCloudAgent = viewModel::connectNousCloudAgent,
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
    isIgnoringBatteryOptimizations: Boolean = true,
    onOpenBatteryOptimizationSettings: () -> Unit = {},
    notificationsGranted: Boolean = true,
    onRequestNotificationsPermission: () -> Unit = {},
    nousPortalState: NousPortalOnboardingState = uiState.nousPortal,
    onStartNousPortalSignIn: () -> Unit = {},
    onOpenNousPortalBrowser: () -> Unit = {},
    onCancelNousPortalSignIn: () -> Unit = {},
    onSignOutNousPortal: () -> Unit = {},
    onSelectNousPortalOrg: (NousPortalOrg) -> Unit = {},
    onRefreshNousCloudAgents: () -> Unit = {},
    onConnectNousCloudAgent: (NousCloudAgent) -> Unit = {},
    onCopyNousDeviceCode: (String) -> Unit = {},
) {
    val context = LocalContext.current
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
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OnboardingHeroCard(
                isLoading = uiState.isProbing ||
                    uiState.isAuthenticating ||
                    (nousPortalState.isStartingLogin && nousPortalState.activeDeviceCode == null) ||
                    nousPortalState.connectingAgentId != null,
            )

            NousPortalCard(
                state = nousPortalState,
                isBusy = uiState.isProbing || uiState.isAuthenticating,
                onStartSignIn = onStartNousPortalSignIn,
                onOpenBrowser = onOpenNousPortalBrowser,
                onCancelSignIn = onCancelNousPortalSignIn,
                onSignOut = onSignOutNousPortal,
                onSelectOrg = onSelectNousPortalOrg,
                onRefreshAgents = onRefreshNousCloudAgents,
                onConnectAgent = onConnectNousCloudAgent,
                onCopyDeviceCode = onCopyNousDeviceCode,
            )

            GatewayEndpointFormCard(
                uiState = uiState,
                onUrlChanged = onUrlChanged,
                onDisplayNameChanged = onDisplayNameChanged,
                onToggleAdvancedOptions = onToggleAdvancedOptions,
                onAllowPrivateCleartextChanged = onAllowPrivateCleartextChanged,
                onCheckHost = onCheckHost,
            )

            if (onNavigateBack == null || !isIgnoringBatteryOptimizations) {
                BatteryOptimizationRecommendationCard(
                    isIgnoringBatteryOptimizations = isIgnoringBatteryOptimizations,
                    onOpenBatteryOptimizationSettings = onOpenBatteryOptimizationSettings,
                )
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationsGranted) {
                NotificationPermissionCard(
                    onRequestNotificationsPermission = onRequestNotificationsPermission,
                )
            }

            if (uiState.probeError != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(OnboardingTestTags.PROBE_ERROR_CARD),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) {
                    Text(
                        text = uiState.probeError,
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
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
private fun BatteryOptimizationRecommendationCard(
    isIgnoringBatteryOptimizations: Boolean,
    onOpenBatteryOptimizationSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isIgnoringBatteryOptimizations) {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .testTag(OnboardingTestTags.BATTERY_OPTIMIZATION_CARD),
            shape = MaterialTheme.shapes.largeIncreased,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Battery optimization disabled",
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Hylo can keep live gateway turns and alerts reliable in the background.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    } else {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .testTag(OnboardingTestTags.BATTERY_OPTIMIZATION_CARD),
            shape = MaterialTheme.shapes.largeIncreased,
            color = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatteryAlert,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                    Text(
                        text = "Disable battery optimization",
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = MaterialTheme.shapes.full,
                        color = MaterialTheme.colorScheme.tertiary,
                        contentColor = MaterialTheme.colorScheme.onTertiary,
                    ) {
                        Text(
                            text = "Strongly recommended",
                            style = MaterialTheme.typography.labelSmallEmphasized,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                Text(
                    text = "Android battery optimization can drop Hylo's live gateway connection and delay streaming replies, approval prompts, and routine alerts. Open App Info → App battery usage and select Unrestricted for the best experience.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = onOpenBatteryOptimizationSettings,
                    shape = MaterialTheme.shapes.full,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(OnboardingTestTags.BATTERY_OPTIMIZATION_BUTTON),
                ) {
                    Text(
                        text = "Open battery settings",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationPermissionCard(
    onRequestNotificationsPermission: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag(OnboardingTestTags.NOTIFICATION_PERMISSION_CARD),
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = "Enable notifications",
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.weight(1f),
                )
            }
            Text(
                text = "Allow notifications so Hylo can show live turn progress, approval prompts, and routine alerts.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                onClick = onRequestNotificationsPermission,
                shape = MaterialTheme.shapes.full,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(OnboardingTestTags.NOTIFICATION_PERMISSION_BUTTON),
            ) {
                Text(
                    text = "Allow notifications",
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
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
                text = "Connect Hylo to a Hermes Gateway Webapp host on your LAN, Tailscale, or HTTPS tunnel.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun GatewayEndpointFormCard(
    uiState: OnboardingUiState,
    onUrlChanged: (String) -> Unit,
    onDisplayNameChanged: (String) -> Unit,
    onToggleAdvancedOptions: () -> Unit,
    onAllowPrivateCleartextChanged: (Boolean) -> Unit,
    onCheckHost: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val urlError = uiState.urlError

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
                        text = "https://hermes.example.com",
                        fontFamily = HyloMonoFontFamily,
                    )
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
                            text = "Permits cleartext http:// only on loopback, RFC1918, ULA, or 100.64.0.0/10.",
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
    onSignOut: () -> Unit,
    onSelectOrg: (NousPortalOrg) -> Unit,
    onRefreshAgents: () -> Unit,
    onConnectAgent: (NousCloudAgent) -> Unit,
    onCopyDeviceCode: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var copiedCode by remember(state.activeDeviceCode?.userCode) { mutableStateOf(false) }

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

            if (!state.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                ) {
                    Text(
                        text = state.errorMessage,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            val deviceCode = state.activeDeviceCode
            if (deviceCode != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(OnboardingTestTags.NOUS_PORTAL_DEVICE_CODE_CARD),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Approve sign-in in Nous Portal",
                            style = MaterialTheme.typography.titleSmallEmphasized,
                        )
                        Text(
                            text = "Enter this verification code at Nous Portal, or open the link directly:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = deviceCode.userCode,
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag(OnboardingTestTags.NOUS_PORTAL_USER_CODE_TEXT),
                            )
                            IconButton(
                                onClick = {
                                    val clipboard =
                                        context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    clipboard?.setPrimaryClip(
                                        ClipData.newPlainText(
                                            "Nous verification code",
                                            deviceCode.userCode,
                                        ),
                                    )
                                    onCopyDeviceCode(deviceCode.userCode)
                                    copiedCode = true
                                },
                                modifier = Modifier.defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                ),
                            ) {
                                Icon(
                                    imageVector = if (copiedCode) {
                                        Icons.Rounded.CheckCircle
                                    } else {
                                        Icons.Rounded.ContentCopy
                                    },
                                    contentDescription = if (copiedCode) "Copied code" else "Copy verification code",
                                )
                            }
                        }

                        if (state.isStartingLogin) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                HyloLoadingIndicator(
                                    modifier = Modifier.size(16.dp),
                                    contentDescription = "Waiting for approval in Nous Portal",
                                )
                                Text(
                                    text = "Waiting for approval in Nous Portal...",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onCancelSignIn,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    )
                                    .testTag(OnboardingTestTags.NOUS_PORTAL_CANCEL_LOGIN_BUTTON),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Cancel",
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                )
                            }

                            Button(
                                onClick = onOpenBrowser,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    )
                                    .testTag(OnboardingTestTags.NOUS_PORTAL_OPEN_BROWSER_BUTTON),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Open browser",
                                    style = MaterialTheme.typography.labelLargeEmphasized,
                                )
                            }
                        }
                    }
                }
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
