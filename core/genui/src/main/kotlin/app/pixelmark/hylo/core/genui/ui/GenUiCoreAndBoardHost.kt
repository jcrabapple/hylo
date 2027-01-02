package app.pixelmark.hylo.core.genui.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.genui.model.GenUiAlign
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.GenUiNumberFormatter
import app.pixelmark.hylo.core.genui.model.GenUiTone
import app.pixelmark.hylo.core.genui.model.ParsedGenUiBoard
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import app.pixelmark.hylo.core.genui.state.GenUiBoardLoadState
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiBoardStateHolder
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.genui.state.LivingBoardRole
import app.pixelmark.hylo.core.genui.theme.GenUiColorPalette
import app.pixelmark.hylo.core.genui.theme.rememberGenUiColorPalette
import app.pixelmark.hylo.core.protocol.GenUiBoardLink
import app.pixelmark.hylo.core.protocol.GenUiFollowUp

/**
 * Subtle M3E placeholder pill rendered while a streaming turn is mid-way through emitting an
 * incomplete `::blocks{...` directive (`W2-D7`, `docs/creative/DIRECTION-wave2-chat.md` §4.A).
 */
@Composable
fun GenUiStreamingPlaceholderCard(
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 52.dp)
            .testTag("genui_streaming_placeholder"),
        shape = HyloShapeTokens.Large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HyloLoadingIndicator(
                modifier = Modifier.size(20.dp),
                contentDescription = "Drawing board",
            )
            Text(
                text = "Drawing board...",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Primary inline host for a `hermes-genui` `::blocks{id="<8hex>"}` board (`W2-D7`).
 *
 * - Enforces single-live-view Living Board ownership via [GenUiLivingBoardRegistry]: the first
 *   occurrence in [sessionId] owns the mounted interactive board, while subsequent occurrences
 *   refresh the owner in place and render a compact `"Updated above · vN"` jump pill.
 * - Frames the board inside Atelier Switchboard's `20.dp` `surfaceContainerLow` container with a
 *   `1.dp` `outlineVariant` seam, inheriting the active Agent's HCT palette.
 * - Provides a quiet **Expand** button opening a full-screen dialog backed by the exact same
 *   [GenUiBoardStateHolder] so checklist ticks, calculator sliders, active tabs, table filter/sort,
 *   and form drafts survive expand/collapse seamlessly.
 */
@Composable
fun GenUiBoardHost(
    blockId: String,
    sessionId: String,
    occurrenceKey: String,
    target: GenUiGatewayTarget,
    repository: GenUiBoardRepository,
    livingRegistry: GenUiLivingBoardRegistry,
    onSendPrompt: (String) -> Unit,
    modifier: Modifier = Modifier,
    onPrefillComposer: ((String) -> Unit)? = null,
    onJumpToOwner: ((ownerOccurrenceKey: String) -> Unit)? = null,
    onOpenUrl: ((String) -> Unit)? = null,
    onCopyMarkdown: ((String) -> Unit)? = null,
    isPinnedToTeammate: Boolean = false,
    isPinnedToToday: Boolean = false,
    pinnedTeammateLabel: String? = null,
    onPinToTeammate: (() -> Unit)? = null,
    onPinToToday: (() -> Unit)? = null,
    onUnpinFromTeammate: (() -> Unit)? = null,
    onUnpinFromToday: (() -> Unit)? = null,
    onUnpin: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    showPinnedIndicator: Boolean = true,
    shape: Shape = HyloShapeTokens.LargeIncreased,
) {
    val context = LocalContext.current
    val overflowSpec = remember(
        isPinnedToTeammate,
        isPinnedToToday,
        pinnedTeammateLabel,
        onPinToTeammate,
        onPinToToday,
        onUnpinFromTeammate,
        onUnpinFromToday,
        onUnpin,
        onRefresh,
    ) {
        GenUiBoardOverflowSpec(
            isPinnedToTeammate = isPinnedToTeammate,
            isPinnedToToday = isPinnedToToday,
            pinnedTeammateLabel = pinnedTeammateLabel,
            onPinToTeammate = onPinToTeammate,
            onPinToToday = onPinToToday,
            onUnpinFromTeammate = onUnpinFromTeammate,
            onUnpinFromToday = onUnpinFromToday,
            onUnpin = onUnpin,
            onRefresh = onRefresh,
        )
    }
    val resolvedUrlOpener: (String) -> Unit = remember(onOpenUrl, context) {
        onOpenUrl ?: { url ->
            val safe = GenUiSafetyFilter.sanitizeHttpUrl(url)
            if (safe != null) {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safe)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            }
        }
    }
    val resolvedCopyMarkdown: (String) -> Unit = remember(onCopyMarkdown, context) {
        onCopyMarkdown ?: { md ->
            copyTextToClipboard(context, "GenUI Board Markdown", md)
        }
    }

    // Ownership follows transcript order (GenUiLivingBoardRegistry.syncOrderedOccurrences), which
    // can demote or promote this occurrence after it composed; reading ownershipVersion subscribes
    // this composable to snapshot invalidation so role switches recompose reliably.
    val ownershipVersion by livingRegistry.observeOwnershipVersion(sessionId, blockId).collectAsState()
    val role = remember(sessionId, blockId, occurrenceKey, livingRegistry, ownershipVersion) {
        livingRegistry.registerOccurrence(
            sessionId = sessionId,
            blockId = blockId,
            occurrenceKey = occurrenceKey,
        )
    }

    when (role) {
        is LivingBoardRole.DuplicatePointer -> {
            val knownVersion by livingRegistry.observeKnownVersion(sessionId, blockId).collectAsState()
            GenUiLivingBoardJumpPill(
                blockId = blockId,
                version = knownVersion,
                onClick = { onJumpToOwner?.invoke(role.ownerOccurrenceKey) },
                modifier = modifier,
            )
        }

        LivingBoardRole.Owner -> {
            val stateHolder = remember(target, blockId, repository) {
                repository.stateHolderFor(target, blockId)
            }
            val loadState by stateHolder.loadState.collectAsState()
            val isExpandedFullScreen by stateHolder.isExpandedFullScreen.collectAsState()
            val refreshPulse by livingRegistry.observeRefreshPulse(sessionId, blockId).collectAsState()
            val coroutineScope = rememberCoroutineScope()
            var copyState by remember(blockId) { mutableStateOf(GenUiCopyMarkdownState.Idle) }

            LaunchedEffect(copyState) {
                if (copyState == GenUiCopyMarkdownState.Copied || copyState == GenUiCopyMarkdownState.Failed) {
                    delay(GENUI_COPY_FEEDBACK_DURATION_MS)
                    copyState = GenUiCopyMarkdownState.Idle
                }
            }

            LaunchedEffect(target, blockId) {
                repository.loadOrRefreshBoard(
                    target = target,
                    blockId = blockId,
                    forceRefresh = false,
                )
            }

            LaunchedEffect(refreshPulse) {
                if (refreshPulse > 0) {
                    repository.loadOrRefreshBoard(
                        target = target,
                        blockId = blockId,
                        forceRefresh = true,
                    )
                }
            }

            LaunchedEffect(loadState) {
                when (val s = loadState) {
                    is GenUiBoardLoadState.Ready ->
                        livingRegistry.recordKnownVersion(sessionId, blockId, s.latestVersion)
                    is GenUiBoardLoadState.MarkdownFallback ->
                        livingRegistry.recordKnownVersion(sessionId, blockId, s.version)
                    else -> Unit
                }
            }

            val palette = rememberGenUiColorPalette()

            Surface(
                modifier = modifier.fillMaxWidth(),
                shape = shape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("genui_board_container_$blockId"),
                ) {
                    val innerPadding = if (maxWidth >= 600.dp) 16.dp else 12.dp
                    val contentWidth = (maxWidth - innerPadding * 2).coerceAtLeast(160.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(innerPadding),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (showPinnedIndicator && (isPinnedToTeammate || isPinnedToToday)) {
                            GenUiPinnedStatusChip(
                                blockId = blockId,
                                teammateLabel = pinnedTeammateLabel,
                                pinnedToTeammate = isPinnedToTeammate,
                                pinnedToToday = isPinnedToToday,
                            )
                        }
                        GenUiBoardLoadStateBody(
                            blockId = blockId,
                            loadState = loadState,
                            stateHolder = stateHolder,
                            target = target,
                            repository = repository,
                            availableWidth = contentWidth,
                            isExpanded = false,
                            overflowSpec = overflowSpec,
                            palette = palette,
                            onSendPrompt = onSendPrompt,
                            onPrefillComposer = onPrefillComposer,
                            onOpenUrl = resolvedUrlOpener,
                            onRetry = {
                                coroutineScope.launch {
                                    repository.loadOrRefreshBoard(target, blockId, forceRefresh = true)
                                }
                            },
                            onSelectVersion = { ver ->
                                coroutineScope.launch {
                                    repository.loadOrRefreshBoard(
                                        target = target,
                                        blockId = blockId,
                                        forceRefresh = true,
                                        version = ver,
                                    )
                                }
                            },
                            onRequestCopyMarkdown = { ver ->
                                if (copyState != GenUiCopyMarkdownState.Copying) {
                                    copyState = GenUiCopyMarkdownState.Copying
                                    coroutineScope.launch {
                                        val md = repository.fetchMarkdownForExport(target, blockId, ver)
                                        copyState = if (!md.isNullOrBlank() && runCatching { resolvedCopyMarkdown(md) }.isSuccess) {
                                            GenUiCopyMarkdownState.Copied
                                        } else {
                                            GenUiCopyMarkdownState.Failed
                                        }
                                    }
                                }
                            },
                            copyState = copyState,
                            onRequestExpand = { stateHolder.setExpandedFullScreen(true) },
                        )
                    }
                }
            }

            if (isExpandedFullScreen) {
                GenUiFullScreenExpandDialog(
                    blockId = blockId,
                    loadState = loadState,
                    stateHolder = stateHolder,
                    target = target,
                    repository = repository,
                    palette = palette,
                    overflowSpec = overflowSpec,
                    onSendPrompt = onSendPrompt,
                    onPrefillComposer = onPrefillComposer,
                    onOpenUrl = resolvedUrlOpener,
                    onCopyMarkdown = resolvedCopyMarkdown,
                    onDismiss = { stateHolder.setExpandedFullScreen(false) },
                )
            }
        }
    }
}

@Composable
fun GenUiLivingBoardJumpPill(
    blockId: String,
    version: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = HyloShapeTokens.Full,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = modifier
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .testTag("genui_jump_pill_$blockId"),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.ArrowUpward,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "Updated above · v$version",
                style = MaterialTheme.typography.labelMediumEmphasized,
            )
        }
    }
}

@Composable
private fun GenUiBoardLoadStateBody(
    blockId: String,
    loadState: GenUiBoardLoadState,
    stateHolder: GenUiBoardStateHolder,
    target: GenUiGatewayTarget,
    repository: GenUiBoardRepository,
    availableWidth: Dp,
    isExpanded: Boolean,
    overflowSpec: GenUiBoardOverflowSpec?,
    palette: GenUiColorPalette,
    onSendPrompt: (String) -> Unit,
    onPrefillComposer: ((String) -> Unit)?,
    onOpenUrl: ((String) -> Unit)?,
    onRetry: () -> Unit,
    onSelectVersion: (Int?) -> Unit,
    onRequestCopyMarkdown: (Int?) -> Unit,
    copyState: GenUiCopyMarkdownState,
    onRequestExpand: (() -> Unit)?,
) {
    when (loadState) {
        GenUiBoardLoadState.Loading -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HyloLoadingIndicator(
                    modifier = Modifier.size(20.dp),
                    contentDescription = "Loading board",
                )
                Text(
                    text = "Drawing board...",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        is GenUiBoardLoadState.Unavailable -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = loadState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(
                    onClick = onRetry,
                    enabled = !loadState.isRetrying,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("genui_retry_$blockId"),
                ) {
                    if (loadState.isRetrying) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(16.dp),
                            color = LocalContentColor.current,
                            contentDescription = "Retrying board load",
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retrying...", style = MaterialTheme.typography.labelMediumEmphasized)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry", style = MaterialTheme.typography.labelMediumEmphasized)
                    }
                }
            }
        }

        is GenUiBoardLoadState.MarkdownFallback -> {
            GenUiMarkdownFallbackView(
                markdown = loadState.markdown,
                onOpenUrl = onOpenUrl,
                modifier = Modifier.testTag("genui_markdown_fallback_$blockId"),
            )
            GenUiQuietBoardFooter(
                blockId = blockId,
                displayedVersion = loadState.viewingVersion ?: loadState.version,
                latestVersion = loadState.version,
                viewingVersion = loadState.viewingVersion,
                availableVersionNumbers = loadState.availableVersions.map { it.version },
                isUpdatedInPlace = loadState.version > 1,
                isRefreshing = loadState.isRefreshing,
                copyState = copyState,
                onSelectVersion = onSelectVersion,
                onCopyMarkdown = { onRequestCopyMarkdown(loadState.viewingVersion ?: loadState.version) },
                onExpand = onRequestExpand,
                availableWidth = availableWidth,
                overflowSpec = overflowSpec,
            )
        }

        is GenUiBoardLoadState.Ready -> {
            GenUiRenderedBlocksTree(
                board = loadState.board,
                stateHolder = stateHolder,
                target = target,
                repository = repository,
                availableWidth = availableWidth,
                isExpanded = isExpanded,
                palette = palette,
                onSendPrompt = onSendPrompt,
                onPrefillComposer = onPrefillComposer,
                onOpenUrl = onOpenUrl,
            )

            val versionOptions = remember(loadState.latestVersion, loadState.availableVersions) {
                val fromApi = loadState.availableVersions.map { it.version }
                val synthesized = (1..loadState.latestVersion).toList()
                (fromApi + synthesized).distinct().sortedDescending()
            }

            GenUiQuietBoardFooter(
                blockId = blockId,
                displayedVersion = loadState.displayedVersion,
                latestVersion = loadState.latestVersion,
                viewingVersion = loadState.viewingVersion,
                availableVersionNumbers = versionOptions,
                isUpdatedInPlace = loadState.isUpdatedInPlace,
                isRefreshing = loadState.isRefreshing,
                copyState = copyState,
                onSelectVersion = onSelectVersion,
                onCopyMarkdown = { onRequestCopyMarkdown(loadState.displayedVersion) },
                onExpand = onRequestExpand,
                availableWidth = availableWidth,
                overflowSpec = overflowSpec,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenUiRenderedBlocksTree(
    board: ParsedGenUiBoard,
    stateHolder: GenUiBoardStateHolder,
    target: GenUiGatewayTarget,
    repository: GenUiBoardRepository,
    availableWidth: Dp,
    isExpanded: Boolean,
    palette: GenUiColorPalette,
    onSendPrompt: (String) -> Unit,
    onPrefillComposer: ((String) -> Unit)?,
    onOpenUrl: ((String) -> Unit)?,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        for (block in board.supportedBlocks) {
            GenUiSingleBlockRenderer(
                block = block,
                allBlocksOnBoard = board.supportedBlocks,
                stateHolder = stateHolder,
                availableWidth = availableWidth,
                isExpanded = isExpanded,
                palette = palette,
                onSendPrompt = onSendPrompt,
                onPrefillComposer = onPrefillComposer,
                onOpenUrl = onOpenUrl,
            )
        }

        if (board.followUps.isNotEmpty()) {
            GenUiFollowUpsStrip(
                followUps = board.followUps,
                onSendPrompt = onSendPrompt,
            )
        }

        if (board.links.isNotEmpty()) {
            GenUiBoardLinksRow(
                links = board.links,
                target = target,
                repository = repository,
                availableWidth = availableWidth,
                isExpanded = isExpanded,
                palette = palette,
                onSendPrompt = onSendPrompt,
                onPrefillComposer = onPrefillComposer,
                onOpenUrl = onOpenUrl,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenUiFollowUpsStrip(
    followUps: List<GenUiFollowUp>,
    onSendPrompt: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        followUps.forEachIndexed { idx, followUp ->
            Surface(
                onClick = {
                    GenUiSafetyFilter.sanitizePromptToRun(followUp.run)?.let(onSendPrompt)
                },
                shape = HyloShapeTokens.Full,
                color = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag("genui_followup_chip_$idx"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = followUp.label,
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        softWrap = true,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GenUiBoardLinksRow(
    links: List<GenUiBoardLink>,
    target: GenUiGatewayTarget,
    repository: GenUiBoardRepository,
    availableWidth: Dp,
    isExpanded: Boolean,
    palette: GenUiColorPalette,
    onSendPrompt: (String) -> Unit,
    onPrefillComposer: ((String) -> Unit)?,
    onOpenUrl: ((String) -> Unit)?,
) {
    var openedLinkId by remember { mutableStateOf<String?>(null) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (link in links) {
                FilterChip(
                    selected = openedLinkId == link.id,
                    onClick = {
                        openedLinkId = if (openedLinkId == link.id) null else link.id
                    },
                    label = {
                        Text(link.note ?: "#${link.id}")
                    },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                )
            }
        }

        val activeId = openedLinkId
        if (activeId != null) {
            val linkedHolder = remember(target, activeId, repository) {
                repository.stateHolderFor(target, activeId)
            }
            val linkedState by linkedHolder.loadState.collectAsState()
            LaunchedEffect(target, activeId) {
                repository.loadOrRefreshBoard(target, activeId)
            }
            if (linkedState is GenUiBoardLoadState.Ready) {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        GenUiRenderedBlocksTree(
                            board = (linkedState as GenUiBoardLoadState.Ready).board,
                            stateHolder = linkedHolder,
                            target = target,
                            repository = repository,
                            availableWidth = (availableWidth - 20.dp).coerceAtLeast(140.dp),
                            isExpanded = isExpanded,
                            palette = palette,
                            onSendPrompt = onSendPrompt,
                            onPrefillComposer = onPrefillComposer,
                            onOpenUrl = onOpenUrl,
                        )
                    }
                }
            }
        }
    }
}

private enum class GenUiCopyMarkdownState {
    Idle,
    Copying,
    Copied,
    Failed,
}

private const val GENUI_COPY_FEEDBACK_DURATION_MS: Long = 2_000L

@Composable
private fun GenUiQuietBoardFooter(
    blockId: String,
    displayedVersion: Int,
    latestVersion: Int,
    viewingVersion: Int?,
    availableVersionNumbers: List<Int>,
    isUpdatedInPlace: Boolean,
    isRefreshing: Boolean = false,
    copyState: GenUiCopyMarkdownState = GenUiCopyMarkdownState.Idle,
    onSelectVersion: (Int?) -> Unit,
    onCopyMarkdown: () -> Unit,
    onExpand: (() -> Unit)?,
    availableWidth: Dp = Dp.Unspecified,
    overflowSpec: GenUiBoardOverflowSpec? = null,
) {
    var versionMenuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(isRefreshing) {
        if (isRefreshing) {
            versionMenuOpen = false
        }
    }
    val hasOverflow = overflowSpec?.hasAnyAction == true
    val compact = availableWidth != Dp.Unspecified && availableWidth < GENUI_FOOTER_WIDE_BREAKPOINT
    // P5-D1: on `< 420.dp` fold Copy into the overflow menu so the footer keeps `vN` + `Live` readable.
    val copyInline = !hasOverflow || !compact

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (latestVersion > 1 || availableVersionNumbers.size > 1 || viewingVersion != null) {
                Box {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = HyloMotion.MinimumTouchTarget, minHeight = HyloMotion.MinimumTouchTarget)
                            .clickable(enabled = !isRefreshing, role = Role.Button) { versionMenuOpen = true }
                            .testTag("genui_version_badge_$blockId"),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Surface(
                            shape = HyloShapeTokens.ExtraSmall,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.height(26.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            ) {
                                Text(
                                    text = if (viewingVersion != null && viewingVersion != latestVersion) {
                                        "v$viewingVersion (history)"
                                    } else {
                                        "v$displayedVersion"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                    color = if (isRefreshing) {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }

                    HyloSegmentedDropdownMenu(
                        expanded = versionMenuOpen && !isRefreshing,
                        onDismissRequest = { versionMenuOpen = false },
                    ) {
                        HyloSegmentedMenuItem(
                            text = "Current (v$latestVersion)",
                            onClick = {
                                versionMenuOpen = false
                                onSelectVersion(null)
                            },
                        )
                        for (ver in availableVersionNumbers) {
                            if (ver != latestVersion) {
                                HyloSegmentedMenuItem(
                                    text = "v$ver",
                                    onClick = {
                                        versionMenuOpen = false
                                        onSelectVersion(ver)
                                    },
                                )
                            }
                        }
                    }
                }
            }

            if (isRefreshing) {
                HyloLoadingIndicator(
                    modifier = Modifier
                        .size(14.dp)
                        .testTag("genui_refreshing_$blockId"),
                    contentDescription = "Refreshing board",
                )
            }

            if (isUpdatedInPlace) {
                Row(
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary),
                    )
                    Text(
                        text = "Live",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        when (copyState) {
            GenUiCopyMarkdownState.Copied -> {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .testTag("genui_copy_status_$blockId")
                        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = "Copied",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            GenUiCopyMarkdownState.Failed -> {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 6.dp)
                        .testTag("genui_copy_status_$blockId")
                        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Copy failed",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }

            GenUiCopyMarkdownState.Copying -> {
                Box(
                    modifier = Modifier
                        .size(if (copyInline) HyloMotion.MinimumTouchTarget else 24.dp)
                        .testTag("genui_copy_status_$blockId"),
                    contentAlignment = Alignment.Center,
                ) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(16.dp),
                        contentDescription = "Copying Markdown",
                    )
                }
            }

            GenUiCopyMarkdownState.Idle -> {
                if (copyInline) {
                    IconButton(
                        onClick = onCopyMarkdown,
                        modifier = Modifier
                            .size(HyloMotion.MinimumTouchTarget)
                            .testTag("genui_copy_markdown_$blockId"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy board as Markdown",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        if (onExpand != null) {
            TextButton(
                onClick = onExpand,
                contentPadding = PaddingValues(horizontal = 10.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag("genui_expand_$blockId")
                    .semantics { this.contentDescription = "Expand board" },
            ) {
                Icon(
                    imageVector = Icons.Rounded.OpenInFull,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Expand",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }

        if (hasOverflow && overflowSpec != null) {
            GenUiBoardOverflowButton(
                blockId = blockId,
                spec = overflowSpec,
                includeCopy = !copyInline,
                onCopyMarkdown = onCopyMarkdown,
            )
        }
    }
}

/** Width at which the footer keeps Copy inline instead of folding it into overflow (`P5-D1`). */
private val GENUI_FOOTER_WIDE_BREAKPOINT = 420.dp

/**
 * Pin, unpin and refresh affordances for a [GenUiBoardHost]. All callbacks default to null so
 * existing callers keep the legacy footer.
 */
@Immutable
internal class GenUiBoardOverflowSpec(
    val isPinnedToTeammate: Boolean,
    val isPinnedToToday: Boolean,
    val pinnedTeammateLabel: String?,
    val onPinToTeammate: (() -> Unit)?,
    val onPinToToday: (() -> Unit)?,
    val onUnpinFromTeammate: (() -> Unit)?,
    val onUnpinFromToday: (() -> Unit)?,
    val onUnpin: (() -> Unit)?,
    val onRefresh: (() -> Unit)?,
) {
    val canPinToTeammate: Boolean get() = onPinToTeammate != null && !isPinnedToTeammate
    val canPinToToday: Boolean get() = onPinToToday != null && !isPinnedToToday

    /** Embedded pinned surfaces expose one generic `Unpin`. */
    val showSingleUnpin: Boolean get() = onUnpin != null

    val canUnpinFromTeammate: Boolean
        get() = !showSingleUnpin && isPinnedToTeammate && onUnpinFromTeammate != null
    val canUnpinFromToday: Boolean
        get() = !showSingleUnpin && isPinnedToToday && onUnpinFromToday != null

    val hasAnyAction: Boolean
        get() = canPinToTeammate || canPinToToday || showSingleUnpin ||
            canUnpinFromTeammate || canUnpinFromToday || onRefresh != null

    val stateSummary: String?
        get() = when {
            isPinnedToTeammate && isPinnedToToday -> "Pinned to teammate and Today"
            isPinnedToTeammate -> "Pinned to teammate"
            isPinnedToToday -> "Pinned to Today"
            else -> null
        }
}

@Composable
private fun GenUiBoardOverflowButton(
    blockId: String,
    spec: GenUiBoardOverflowSpec,
    includeCopy: Boolean,
    onCopyMarkdown: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val teammate = spec.pinnedTeammateLabel?.trim()?.takeIf { it.isNotEmpty() }
    Box {
        IconButton(
            onClick = { menuOpen = true },
            modifier = Modifier
                .size(HyloMotion.MinimumTouchTarget)
                .testTag("genui_more_$blockId")
                .semantics {
                    contentDescription = "Board options"
                    spec.stateSummary?.let { stateDescription = it }
                },
        ) {
            Icon(
                imageVector = Icons.Rounded.MoreVert,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        HyloSegmentedDropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false },
        ) {
            if (spec.canPinToTeammate) {
                HyloSegmentedMenuItem(
                    text = "Pin to Teammate",
                    icon = Icons.Rounded.PushPin,
                    modifier = Modifier
                        .testTag("genui_menu_pin_teammate_$blockId")
                        .semantics {
                            role = Role.Button
                            contentDescription = if (teammate != null) {
                                "Pin board to teammate @$teammate"
                            } else {
                                "Pin board to teammate"
                            }
                        },
                    onClick = {
                        menuOpen = false
                        spec.onPinToTeammate?.invoke()
                    },
                )
            }
            if (spec.canPinToToday) {
                HyloSegmentedMenuItem(
                    text = "Pin to Today",
                    icon = Icons.Rounded.Dashboard,
                    modifier = Modifier
                        .testTag("genui_menu_pin_today_$blockId")
                        .semantics {
                            role = Role.Button
                            contentDescription = "Pin board to Today"
                        },
                    onClick = {
                        menuOpen = false
                        spec.onPinToToday?.invoke()
                    },
                )
            }
            if (spec.showSingleUnpin) {
                HyloSegmentedMenuItem(
                    text = "Unpin",
                    icon = Icons.Rounded.Close,
                    modifier = Modifier
                        .testTag("genui_menu_unpin_$blockId")
                        .semantics {
                            role = Role.Button
                            contentDescription = "Unpin board"
                        },
                    onClick = {
                        menuOpen = false
                        spec.onUnpin?.invoke()
                    },
                )
            }
            if (spec.canUnpinFromTeammate) {
                HyloSegmentedMenuItem(
                    text = "Unpin from Teammate",
                    icon = Icons.Rounded.Close,
                    modifier = Modifier
                        .testTag("genui_menu_unpin_teammate_$blockId")
                        .semantics {
                            role = Role.Button
                            contentDescription = if (teammate != null) {
                                "Unpin board from teammate @$teammate"
                            } else {
                                "Unpin board from teammate"
                            }
                        },
                    onClick = {
                        menuOpen = false
                        spec.onUnpinFromTeammate?.invoke()
                    },
                )
            }
            if (spec.canUnpinFromToday) {
                HyloSegmentedMenuItem(
                    text = "Unpin from Today",
                    icon = Icons.Rounded.Close,
                    modifier = Modifier
                        .testTag("genui_menu_unpin_today_$blockId")
                        .semantics {
                            role = Role.Button
                            contentDescription = "Unpin board from Today"
                        },
                    onClick = {
                        menuOpen = false
                        spec.onUnpinFromToday?.invoke()
                    },
                )
            }
            spec.onRefresh?.let { refresh ->
                HyloSegmentedMenuItem(
                    text = "Refresh",
                    icon = Icons.Rounded.Refresh,
                    modifier = Modifier.testTag("genui_menu_refresh_$blockId"),
                    onClick = {
                        menuOpen = false
                        refresh()
                    },
                )
            }
            if (includeCopy) {
                HyloSegmentedMenuItem(
                    text = "Copy Markdown",
                    icon = Icons.Rounded.ContentCopy,
                    modifier = Modifier.testTag("genui_copy_markdown_$blockId"),
                    onClick = {
                        menuOpen = false
                        onCopyMarkdown()
                    },
                )
            }
        }
    }
}

/** Non-interactive pinned-status pill rendered above the first block (`P5-D1`). */
@Composable
private fun GenUiPinnedStatusChip(
    blockId: String,
    teammateLabel: String?,
    pinnedToTeammate: Boolean,
    pinnedToToday: Boolean,
) {
    val teammate = teammateLabel?.trim()?.takeIf { it.isNotEmpty() }
    val label = buildString {
        append("Pinned")
        if (pinnedToTeammate) {
            append(" \u00B7 ")
            append(if (teammate != null) "@$teammate" else "Teammate")
        }
        if (pinnedToToday) append(" \u00B7 Today")
    }
    Row(
        modifier = Modifier
            .padding(bottom = 2.dp)
            .testTag("genui_pinned_chip_$blockId")
            .semantics(mergeDescendants = true) { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = HyloShapeTokens.Small,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun GenUiFullScreenExpandDialog(
    blockId: String,
    loadState: GenUiBoardLoadState,
    stateHolder: GenUiBoardStateHolder,
    target: GenUiGatewayTarget,
    repository: GenUiBoardRepository,
    palette: GenUiColorPalette,
    overflowSpec: GenUiBoardOverflowSpec?,
    onSendPrompt: (String) -> Unit,
    onPrefillComposer: ((String) -> Unit)?,
    onOpenUrl: ((String) -> Unit)?,
    onCopyMarkdown: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    var copyState by remember(blockId) { mutableStateOf(GenUiCopyMarkdownState.Idle) }

    LaunchedEffect(copyState) {
        if (copyState == GenUiCopyMarkdownState.Copied || copyState == GenUiCopyMarkdownState.Failed) {
            delay(GENUI_COPY_FEEDBACK_DURATION_MS)
            copyState = GenUiCopyMarkdownState.Idle
        }
    }

    val requestCopyMarkdown: (Int?) -> Unit = { ver ->
        if (copyState != GenUiCopyMarkdownState.Copying) {
            copyState = GenUiCopyMarkdownState.Copying
            coroutineScope.launch {
                val md = repository.fetchMarkdownForExport(target, blockId, ver)
                copyState = if (!md.isNullOrBlank() && runCatching { onCopyMarkdown(md) }.isSuccess) {
                    GenUiCopyMarkdownState.Copied
                } else {
                    GenUiCopyMarkdownState.Failed
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("genui_fullscreen_dialog_$blockId"),
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 56.dp)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Board #$blockId",
                        style = MaterialTheme.typography.titleMediumEmphasized.copy(
                            fontFamily = HyloMonoFontFamily,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (overflowSpec?.hasAnyAction == true) {
                            GenUiBoardOverflowButton(
                                blockId = blockId,
                                spec = overflowSpec,
                                includeCopy = true,
                                onCopyMarkdown = {
                                    val version = when (loadState) {
                                        is GenUiBoardLoadState.Ready -> loadState.displayedVersion
                                        is GenUiBoardLoadState.MarkdownFallback -> loadState.viewingVersion ?: loadState.version
                                        else -> null
                                    }
                                    requestCopyMarkdown(version)
                                },
                            )
                        }
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag("genui_collapse_$blockId")
                                .semantics { this.contentDescription = "Collapse board" },
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloseFullscreen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Collapse", style = MaterialTheme.typography.labelLargeEmphasized)
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    val dialogContentWidth = (maxWidth - 32.dp).coerceAtLeast(240.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GenUiBoardLoadStateBody(
                            blockId = blockId,
                            loadState = loadState,
                            stateHolder = stateHolder,
                            target = target,
                            repository = repository,
                            availableWidth = dialogContentWidth,
                            isExpanded = true,
                            overflowSpec = null,
                            palette = palette,
                            onSendPrompt = onSendPrompt,
                            onPrefillComposer = onPrefillComposer,
                            onOpenUrl = onOpenUrl,
                            onRetry = {
                                coroutineScope.launch {
                                    repository.loadOrRefreshBoard(target, blockId, forceRefresh = true)
                                }
                            },
                            onSelectVersion = { ver ->
                                coroutineScope.launch {
                                    repository.loadOrRefreshBoard(target, blockId, forceRefresh = true, version = ver)
                                }
                            },
                            onRequestCopyMarkdown = requestCopyMarkdown,
                            copyState = copyState,
                            onRequestExpand = null,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GenUiSingleBlockRenderer(
    block: GenUiBlock,
    allBlocksOnBoard: List<GenUiBlock>,
    stateHolder: GenUiBoardStateHolder,
    availableWidth: Dp,
    isExpanded: Boolean,
    palette: GenUiColorPalette,
    onSendPrompt: (String) -> Unit,
    onPrefillComposer: ((String) -> Unit)?,
    onOpenUrl: ((String) -> Unit)?,
) {
    val blockAlignment = when (block.align) {
        GenUiAlign.CENTER -> Alignment.CenterHorizontally
        GenUiAlign.RIGHT -> Alignment.End
        else -> Alignment.Start
    }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = blockAlignment,
    ) {
        when (block) {
            is GenUiBlock.Heading -> {
                val style = when (block.level) {
                    1 -> MaterialTheme.typography.titleLargeEmphasized
                    2 -> MaterialTheme.typography.titleMediumEmphasized
                    else -> MaterialTheme.typography.titleSmallEmphasized
                }
                GenUiInlineText(
                    text = block.text,
                    style = style,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = block.textAlign.toComposeTextAlign(),
                    onOpenUrl = onOpenUrl,
                    modifier = Modifier.semantics { heading() },
                )
            }

            is GenUiBlock.Text -> {
                GenUiInlineText(
                    text = block.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (block.muted) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    textAlign = block.textAlign.toComposeTextAlign(),
                    onOpenUrl = onOpenUrl,
                )
            }

            is GenUiBlock.Callout -> {
                val (bg, fg) = block.tone.resolveContainerAndContent(palette)
                val icon = when (block.tone) {
                    GenUiTone.WARN, GenUiTone.BAD -> Icons.Rounded.Warning
                    GenUiTone.TIP -> Icons.Rounded.Lightbulb
                    else -> Icons.Rounded.Info
                }
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = bg,
                    contentColor = fg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (!block.title.isNullOrBlank()) {
                                Text(
                                    text = block.title,
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = fg,
                                )
                            }
                            GenUiInlineText(
                                text = block.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = fg,
                                onOpenUrl = onOpenUrl,
                            )
                        }
                    }
                }
            }

            is GenUiBlock.Divider -> {
                if (block.label.isNullOrBlank()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        )
                        Text(
                            text = block.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        HorizontalDivider(
                            modifier = Modifier.weight(1f),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        )
                    }
                }
            }

            is GenUiBlock.Badge -> {
                val (bg, fg) = block.tone.resolveContainerAndContent(palette)
                Surface(shape = HyloShapeTokens.Small, color = bg, contentColor = fg) {
                    Text(
                        text = block.text,
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            is GenUiBlock.Stat -> GenUiStatBlockView(stat = block, palette = palette)

            is GenUiBlock.Bar -> {
                val frac = if (block.value != null && block.max > 0.0) {
                    (block.value / block.max).toFloat().coerceIn(0f, 1f)
                } else {
                    0f
                }
                val valText = block.value?.let {
                    GenUiNumberFormatter.formatWithUnit(GenUiNumberFormatter.formatNumber(it), block.unit)
                } ?: "no data"
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(text = block.label, style = MaterialTheme.typography.labelMedium)
                        Text(
                            text = valText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { frac },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(HyloShapeTokens.ExtraSmall),
                        color = block.tone.resolveInk(palette),
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    )
                }
            }

            is GenUiBlock.Link -> {
                Row(
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .clip(HyloShapeTokens.Small)
                        .clickable(role = Role.Button) { onOpenUrl?.invoke(block.url) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = block.label,
                        style = MaterialTheme.typography.bodyMediumEmphasized.copy(
                            textDecoration = TextDecoration.Underline,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            is GenUiBlock.Button -> {
                FilledTonalButton(
                    onClick = {
                        val safeRun = GenUiSafetyFilter.sanitizePromptToRun(block.run)
                        if (safeRun != null) {
                            onSendPrompt(safeRun)
                        } else if (block.url != null) {
                            onOpenUrl?.invoke(block.url)
                        }
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(
                        text = block.label,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        softWrap = true,
                    )
                }
            }

            is GenUiBlock.Image -> {
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        if (block.url != null) {
                            AsyncImage(
                                model = block.url,
                                contentDescription = block.alt ?: block.caption ?: "Image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(168.dp),
                            )
                        }
                        if (!block.caption.isNullOrBlank()) {
                            Text(
                                text = block.caption,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(8.dp),
                            )
                        }
                    }
                }
            }

            is GenUiBlock.Section -> {
                val open = stateHolder.isSectionExpanded(block)
                val rotation by animateFloatAsState(
                    targetValue = if (open) 180f else 0f,
                    animationSpec = HyloMotion.spatialFast(),
                    label = "genui_section_chevron",
                )
                Surface(
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .clickable(role = Role.Button) { stateHolder.toggleSection(block) }
                                .semantics {
                                    stateDescription = if (open) "Expanded" else "Collapsed"
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = block.title,
                                    style = MaterialTheme.typography.titleSmallEmphasized,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                if (!block.subtitle.isNullOrBlank()) {
                                    Text(
                                        text = block.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.rotate(rotation),
                            )
                        }
                        AnimatedVisibility(
                            visible = open,
                            enter = expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                                fadeIn(animationSpec = HyloMotion.effectsFast()),
                            exit = shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                                fadeOut(animationSpec = HyloMotion.effectsFast()),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                for (child in block.children) {
                                    GenUiSingleBlockRenderer(
                                        block = child,
                                        allBlocksOnBoard = allBlocksOnBoard,
                                        stateHolder = stateHolder,
                                        availableWidth = (availableWidth - 24.dp).coerceAtLeast(140.dp),
                                        isExpanded = isExpanded,
                                        palette = palette,
                                        onSendPrompt = onSendPrompt,
                                        onPrefillComposer = onPrefillComposer,
                                        onOpenUrl = onOpenUrl,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is GenUiBlock.Tabs -> {
                val activeIdx = stateHolder.activeTabIndex(block)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        block.tabs.forEachIndexed { idx, tab ->
                            val selected = idx == activeIdx
                            FilterChip(
                                selected = selected,
                                onClick = { stateHolder.selectTab(block, idx) },
                                label = {
                                    val badgeSuffix = tab.badge?.let { " ($it)" }.orEmpty()
                                    Text(
                                        text = tab.label + badgeSuffix,
                                        style = if (selected) {
                                            MaterialTheme.typography.labelLargeEmphasized
                                        } else {
                                            MaterialTheme.typography.labelLarge
                                        },
                                    )
                                },
                                modifier = Modifier
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag("genui_tab_${block.path}_$idx"),
                            )
                        }
                    }

                    val activeTab = block.tabs.getOrNull(activeIdx)
                    if (activeTab != null) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (child in activeTab.children) {
                                GenUiSingleBlockRenderer(
                                    block = child,
                                    allBlocksOnBoard = allBlocksOnBoard,
                                    stateHolder = stateHolder,
                                    availableWidth = availableWidth,
                                    isExpanded = isExpanded,
                                    palette = palette,
                                    onSendPrompt = onSendPrompt,
                                    onPrefillComposer = onPrefillComposer,
                                    onOpenUrl = onOpenUrl,
                                )
                            }
                        }
                    }
                }
            }

            is GenUiBlock.Row, is GenUiBlock.Columns -> {
                val children = when (block) {
                    is GenUiBlock.Row -> block.children
                    is GenUiBlock.Columns -> block.children
                }
                if (availableWidth < 460.dp) {
                    // Narrow phone (< 460.dp) stacking rule (`DIRECTION-wave2-chat.md` §4.C)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (child in children) {
                            GenUiSingleBlockRenderer(
                                block = child,
                                allBlocksOnBoard = allBlocksOnBoard,
                                stateHolder = stateHolder,
                                availableWidth = availableWidth,
                                isExpanded = isExpanded,
                                palette = palette,
                                onSendPrompt = onSendPrompt,
                                onPrefillComposer = onPrefillComposer,
                                onOpenUrl = onOpenUrl,
                            )
                        }
                    }
                } else {
                    val colWidth = (availableWidth / children.size.coerceAtLeast(1)) - 10.dp
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        for (child in children) {
                            Box(modifier = Modifier.weight(1f)) {
                                GenUiSingleBlockRenderer(
                                    block = child,
                                    allBlocksOnBoard = allBlocksOnBoard,
                                    stateHolder = stateHolder,
                                    availableWidth = colWidth.coerceAtLeast(120.dp),
                                    isExpanded = isExpanded,
                                    palette = palette,
                                    onSendPrompt = onSendPrompt,
                                    onPrefillComposer = onPrefillComposer,
                                    onOpenUrl = onOpenUrl,
                                )
                            }
                        }
                    }
                }
            }

            is GenUiBlock.Grid -> {
                val cols = when {
                    availableWidth < 360.dp -> minOf(2, block.requestedColumns ?: 2)
                    availableWidth >= 600.dp -> block.requestedColumns ?: 3
                    else -> minOf(2, block.requestedColumns ?: 2)
                }.coerceAtLeast(1)
                val cellWidth = (availableWidth / cols) - 8.dp
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (rowChildren in block.children.chunked(cols)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (child in rowChildren) {
                                Box(modifier = Modifier.weight(1f)) {
                                    GenUiSingleBlockRenderer(
                                        block = child,
                                        allBlocksOnBoard = allBlocksOnBoard,
                                        stateHolder = stateHolder,
                                        availableWidth = cellWidth.coerceAtLeast(120.dp),
                                        isExpanded = isExpanded,
                                        palette = palette,
                                        onSendPrompt = onSendPrompt,
                                        onPrefillComposer = onPrefillComposer,
                                        onOpenUrl = onOpenUrl,
                                    )
                                }
                            }
                            if (rowChildren.size < cols) {
                                repeat(cols - rowChildren.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            is GenUiBlock.Source -> {
                if (block.items.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (item in block.items) {
                            val label = buildString {
                                append(item.label)
                                if (!item.kind.isNullOrBlank()) append(" [${item.kind}]")
                                if (!item.accessedDate.isNullOrBlank()) append(" · ${item.accessedDate}")
                            }
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    textDecoration = if (item.url != null) TextDecoration.Underline else TextDecoration.None,
                                ),
                                color = if (item.url != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = if (item.url != null && onOpenUrl != null) {
                                    Modifier
                                        .defaultMinSize(
                                            minWidth = HyloMotion.MinimumTouchTarget,
                                            minHeight = HyloMotion.MinimumTouchTarget,
                                        )
                                        .clickable(role = Role.Button, onClickLabel = "Open link") { onOpenUrl(item.url) }
                                        .padding(vertical = 12.dp)
                                } else {
                                    Modifier
                                },
                            )
                        }
                    }
                } else if (!block.text.isNullOrBlank()) {
                    Text(
                        text = "Source: ${block.text}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            textDecoration = if (block.url != null) TextDecoration.Underline else TextDecoration.None,
                        ),
                        color = if (block.url != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = if (block.url != null && onOpenUrl != null) {
                            Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .clickable(role = Role.Button, onClickLabel = "Open link") { onOpenUrl(block.url) }
                                .padding(vertical = 12.dp)
                        } else {
                            Modifier
                        },
                    )
                }
            }

            is GenUiBlock.Kpis -> GenUiKpisBlockView(kpis = block, availableWidth = availableWidth, palette = palette)
            is GenUiBlock.ListBlock -> GenUiListBlockView(
                listBlock = block,
                onSendPrompt = onSendPrompt,
                onOpenUrl = onOpenUrl,
            )
            is GenUiBlock.LegacyTable -> GenUiLegacyTableView(table = block, stateHolder = stateHolder)
            is GenUiBlock.StructuredTable -> GenUiStructuredTableView(
                table = block,
                stateHolder = stateHolder,
                onSendPrompt = onSendPrompt,
                onOpenUrl = onOpenUrl,
                palette = palette,
            )
            is GenUiBlock.Chart -> GenUiChartBlockView(
                chart = block,
                isExpanded = isExpanded,
                palette = palette,
            )
            is GenUiBlock.Heatmap -> GenUiHeatmapBlockView(heatmap = block, palette = palette)
            is GenUiBlock.Progress -> GenUiProgressBlockView(progress = block, palette = palette)
            is GenUiBlock.Streak -> GenUiStreakBlockView(streak = block, palette = palette)
            is GenUiBlock.Timeline -> GenUiTimelineBlockView(timeline = block)
            is GenUiBlock.Calendar -> GenUiCalendarBlockView(calendar = block, onSendPrompt = onSendPrompt)
            is GenUiBlock.UpNext -> GenUiUpNextBlockView(upNext = block, onSendPrompt = onSendPrompt)
            is GenUiBlock.Weather -> GenUiWeatherBlockView(weather = block)
            is GenUiBlock.Flow -> GenUiFlowBlockView(
                flow = block,
                allBlocksOnBoard = allBlocksOnBoard,
                stateHolder = stateHolder,
            )
            is GenUiBlock.Steps -> GenUiStepsBlockView(steps = block, stateHolder = stateHolder)
            is GenUiBlock.Layers -> GenUiLayersBlockView(layers = block, stateHolder = stateHolder)
            is GenUiBlock.Flip -> GenUiFlipBlockView(flip = block, stateHolder = stateHolder)
            is GenUiBlock.Images -> GenUiImagesBlockView(imagesBlock = block)
            is GenUiBlock.Checklist -> GenUiChecklistBlockView(
                checklist = block,
                stateHolder = stateHolder,
                palette = palette,
            )
            is GenUiBlock.Actions -> GenUiActionsBlockView(actions = block, onSendPrompt = onSendPrompt)
            is GenUiBlock.Tiles -> GenUiTilesBlockView(
                tiles = block,
                availableWidth = availableWidth,
                onSendPrompt = onSendPrompt,
                onPrefillComposer = onPrefillComposer,
                onOpenUrl = onOpenUrl,
            )
            is GenUiBlock.Form -> GenUiFormBlockView(
                form = block,
                stateHolder = stateHolder,
                onSendPrompt = onSendPrompt,
            )
            is GenUiBlock.Calculator -> GenUiCalculatorBlockView(
                calculator = block,
                stateHolder = stateHolder,
                isExpanded = isExpanded,
                palette = palette,
            )
            is GenUiBlock.Simulate -> GenUiSimulateBlockView(
                simulate = block,
                stateHolder = stateHolder,
                isExpanded = isExpanded,
                palette = palette,
            )
            is GenUiBlock.Include, is GenUiBlock.Unsupported -> Unit
        }
    }
}

private fun copyTextToClipboard(
    context: Context,
    label: String,
    text: String,
) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}
