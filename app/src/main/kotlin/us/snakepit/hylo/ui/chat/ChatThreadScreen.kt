@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package us.snakepit.hylo.ui.chat

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Queue
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import kotlinx.coroutines.launch
import us.snakepit.hylo.core.database.entity.AgentIdentityDefaults
import us.snakepit.hylo.core.database.entity.AgentProfileEntity
import us.snakepit.hylo.core.database.entity.PendingSubmissionEntity
import us.snakepit.hylo.core.database.prefs.ChatDisplayOverrides
import us.snakepit.hylo.core.database.prefs.ChatStyle
import us.snakepit.hylo.core.database.prefs.EffectiveChatDisplaySettings
import us.snakepit.hylo.core.designsystem.component.AgentPolygonAvatar
import us.snakepit.hylo.core.designsystem.component.AgentShapeId
import us.snakepit.hylo.core.designsystem.component.HyloBackdropState
import us.snakepit.hylo.core.designsystem.component.HyloBottomSheet
import us.snakepit.hylo.core.designsystem.component.HyloFloatingComposerBar
import us.snakepit.hylo.core.designsystem.component.HyloLoadingIndicator
import us.snakepit.hylo.core.designsystem.component.HyloSegmentedCardGroup
import us.snakepit.hylo.core.designsystem.component.HyloSegmentedCardItem
import us.snakepit.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import us.snakepit.hylo.core.designsystem.component.HyloSegmentedMenuItem
import us.snakepit.hylo.core.designsystem.component.HyloSplitSendButton
import us.snakepit.hylo.core.designsystem.component.HyloSplitSendMode
import us.snakepit.hylo.core.designsystem.component.HyloWavyProgressBar
import us.snakepit.hylo.core.designsystem.component.hyloBackdropSource
import us.snakepit.hylo.core.designsystem.component.hyloFrostedGlass
import us.snakepit.hylo.core.designsystem.component.hyloMarquee
import us.snakepit.hylo.core.designsystem.component.rememberHyloBackdropState
import us.snakepit.hylo.core.designsystem.motion.HyloHapticEvent
import us.snakepit.hylo.core.designsystem.motion.HyloMotion
import us.snakepit.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import us.snakepit.hylo.core.designsystem.motion.rememberHyloHaptics
import us.snakepit.hylo.core.designsystem.shape.HyloShapeTokens
import us.snakepit.hylo.core.designsystem.type.HyloMonoFontFamily
import us.snakepit.hylo.core.genui.parser.GenUiDirectiveParser
import us.snakepit.hylo.core.genui.parser.MessageSegment
import us.snakepit.hylo.core.genui.safety.GenUiSafetyFilter
import us.snakepit.hylo.core.genui.state.GenUiBoardRepository
import us.snakepit.hylo.core.genui.state.GenUiGatewayTarget
import us.snakepit.hylo.core.genui.state.GenUiLivingBoardRegistry
import us.snakepit.hylo.core.genui.ui.GenUiBoardHost
import us.snakepit.hylo.core.genui.ui.GenUiStreamingPlaceholderCard
import us.snakepit.hylo.core.network.BrowserStreamClientFactory
import us.snakepit.hylo.core.network.ConnectionStatus
import us.snakepit.hylo.core.network.PendingServerRequest
import us.snakepit.hylo.core.protocol.ApprovalResult
import us.snakepit.hylo.core.protocol.BrowserHandoffRequestParams
import us.snakepit.hylo.core.protocol.BrowserHandoffResult
import us.snakepit.hylo.core.protocol.CanonicalPendingAdmission
import us.snakepit.hylo.core.protocol.ClarifyResult
import us.snakepit.hylo.core.protocol.InboxItem
import us.snakepit.hylo.core.protocol.ModelCapabilities
import us.snakepit.hylo.core.protocol.ModelOptionProvider
import us.snakepit.hylo.core.protocol.ReasoningEffortLadder
import us.snakepit.hylo.core.protocol.RollbackListResult
import us.snakepit.hylo.core.protocol.ServerRequestPayload
import us.snakepit.hylo.core.protocol.SessionContextBreakdownResult
import us.snakepit.hylo.core.protocol.SlashCompletionItem
import us.snakepit.hylo.core.protocol.ValueResult
import us.snakepit.hylo.system.intent.isSafeExternalImageUri
import java.io.File
import java.util.Locale

/**
 * Wave 2 Atelier Switchboard Active Chat Thread (`W2-D6`, `W2-D7`, `W2-D8`, `W2-D9`,
 * `docs/creative/DIRECTION-wave2-chat.md` §2-§5).
 *
 * - Borderless assistant prose (`MarkdownContent`) interleaved natively with inline
 *   `GenUiBoardHost` for every `::blocks{id="<8hex>"}` directive and `plugin.card` blocks payload.
 * - Right-aligned `20.dp`/`4.dp`-tail user capsules + crash-durable pending outbox capsules.
 * - Coalesced tool-call pills running `HyloWavyProgressBar` strictly while active and settling to
 *   a quiet check + count when finished.
 * - Layered console dock (`ServerRequestDeck` + `QueuedAdmissionsStrip` +
 *   `HyloFloatingComposerBar` / `HyloSplitSendButton`) + `FLAG_SECURE` `SecretVaultSheet`.
 */
@Composable
fun ChatThreadScreen(
    uiState: ChatThreadUiState,
    genUiRepository: GenUiBoardRepository,
    genUiLivingRegistry: GenUiLivingBoardRegistry,
    isExpandedWidth: Boolean,
    showBackButton: Boolean,
    onNavigateBack: () -> Unit,
    onDraftChanged: (String) -> Unit,
    onSendPrompt: (textOverride: String?, queued: Boolean) -> Unit,
    onRetryOutbox: () -> Unit,
    onStopTurn: () -> Unit,
    onSteerTurn: () -> Unit,
    onUndoLastTurn: () -> Unit,
    onLoadOlderTranscript: () -> Unit,
    onSteerQueuedAdmission: (String) -> Unit,
    onReplaceQueuedAdmission: (admissionId: String, updatedText: String) -> Unit,
    onResumeHeldQueue: () -> Unit,
    onAttachPhotos: (List<android.net.Uri>) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onRenameSession: (String) -> Unit,
    onArchiveSession: () -> Unit,
    onDeleteSession: () -> Unit,
    onOpenAgentSwitcher: () -> Unit,
    onRespondApproval: (String, ApprovalResult) -> Unit,
    onRespondClarify: (String, ClarifyResult) -> Unit,
    onRespondSecret: (String, ValueResult) -> Unit,
    onRejectSecret: (String) -> Unit,
    modifier: Modifier = Modifier,
    onLoadModelOptions: () -> Unit = {},
    onRefreshModelOptions: () -> Unit = {},
    onSelectSessionModel: (modelId: String, providerSlug: String?) -> Unit = { _, _ -> },
    onSelectReasoningEffort: (String?) -> Unit = {},
    onApplySlashSuggestion: (SlashCompletionItem) -> Unit = {},
    onRewindToUserMessage: (rowId: Long, prefillText: String?) -> Unit = { _, _ -> },
    onRegenerateLastTurn: () -> Unit = {},
    onLoadContextBreakdown: () -> Unit = {},
    onCompactContext: (String?) -> Unit = {},
    onBranchSession: () -> Unit = {},
    onLoadCheckpoints: () -> Unit = {},
    onRestoreCheckpoint: (hash: String, includeUserEdits: Boolean) -> Unit = { _, _ -> },
    onExportMarkdown: () -> Unit = {},
    onConsumeExportedMarkdown: () -> Unit = {},
    onDismissStatusNotice: () -> Unit = {},
    onConfirmExpensiveModelSwitch: () -> Unit = {},
    onDismissExpensiveModelSwitch: () -> Unit = {},
    onAttachCameraPhoto: (File) -> Unit = {},
    onAttachFiles: (List<Uri>) -> Unit = {},
    onOpenRoutineDeliverySession: (sessionId: String, title: String) -> Unit = { _, _ -> },
    onMarkRoutineDeliveryRead: (sessionId: String) -> Unit = {},
    onMarkAllRoutineDeliveriesRead: () -> Unit = {},
    onRespondBrowserHandoff: (String, BrowserHandoffResult) -> Unit = { _, _ -> },
    browserStreamClientFactory: BrowserStreamClientFactory? = null,
    pinnedBoards: PinnedBoardsChatBindings? = null,
    onConsumeBrowserHandoffAutoOpen: () -> Unit = {},
    linkPreviewsEnabled: Boolean = true,
    chatStyle: ChatStyle = ChatStyle.STANDARD,
    dismissKeyboardOnSend: Boolean = true,
    showWorkspaceLocationInHeader: Boolean = true,
    streamReplies: Boolean = true,
    displaySettings: EffectiveChatDisplaySettings? = null,
    currentDisplayOverrides: ChatDisplayOverrides = ChatDisplayOverrides(),
    onUpdateDisplayOverrides: (ChatDisplayOverrides) -> Unit = {},
    onResetDisplayOverrides: () -> Unit = {},
    connectionBannerContent: (@Composable () -> Unit)? = null,
) {
    val effectiveDisplay = displaySettings ?: EffectiveChatDisplaySettings(
        showLinkPreviews = linkPreviewsEnabled,
    )
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val density = LocalDensity.current

    var showRenameDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showUndoConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var showUsageSheet by rememberSaveable { mutableStateOf(false) }
    var showCheckpointsSheet by rememberSaveable { mutableStateOf(false) }
    var showModelPickerSheet by rememberSaveable { mutableStateOf(false) }
    var showDisplaySettingsSheet by rememberSaveable(uiState.activeSessionId) { mutableStateOf(false) }
    var showAttachSheet by rememberSaveable { mutableStateOf(false) }
    var pendingCameraCapturePath by rememberSaveable { mutableStateOf<String?>(null) }
    var editingQueuedAdmission by remember { mutableStateOf<CanonicalPendingAdmission?>(null) }
    var routineDeliveriesExpanded by rememberSaveable(uiState.activeSessionId) { mutableStateOf(false) }
    var previewingRoutineDelivery by remember { mutableStateOf<InboxItem?>(null) }
    var activeBrowserHandoffId by rememberSaveable(uiState.activeSessionId) { mutableStateOf<String?>(null) }
    var dockHeightPx by remember { mutableIntStateOf(0) }
    var topHeaderHeightPx by remember { mutableIntStateOf(0) }
    val chatBackdropState = rememberHyloBackdropState()
    val topHeaderPadding = if (topHeaderHeightPx > 0) {
        with(density) { topHeaderHeightPx.toDp() }
    } else {
        64.dp
    }

    LaunchedEffect(listState, chatBackdropState) {
        snapshotFlow {
            listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
        }.collect {
            chatBackdropState.invalidate()
        }
    }
    LaunchedEffect(listState, chatBackdropState) {
        var previousAfterPadding = 0
        snapshotFlow { listState.layoutInfo.afterContentPadding }.collect { currentAfterPadding ->
            val delta = currentAfterPadding - previousAfterPadding
            val hadPriorLayout = previousAfterPadding > 0
            previousAfterPadding = currentAfterPadding
            if (hadPriorLayout && delta > 0) {
                val layoutInfo = listState.layoutInfo
                val totalItems = layoutInfo.totalItemsCount
                val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                val nearBottom = totalItems > 0 && lastVisibleIndex >= (totalItems - 2).coerceAtLeast(0)
                if (nearBottom) {
                    listState.scrollBy(delta.toFloat())
                }
            }
            chatBackdropState.invalidate()
        }
    }
    LaunchedEffect(
        uiState.activeSessionId,
        uiState.timeline.size,
        uiState.pendingOutbox.size,
        uiState.isRunning,
    ) {
        chatBackdropState.invalidate()
    }

    val exportedMarkdown = uiState.exportedMarkdownEvent
    LaunchedEffect(exportedMarkdown) {
        if (exportedMarkdown != null) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/markdown"
                putExtra(Intent.EXTRA_SUBJECT, exportedMarkdown.filename.ifBlank { "conversation.md" })
                putExtra(Intent.EXTRA_TEXT, exportedMarkdown.content)
            }
            runCatching {
                context.startActivity(Intent.createChooser(sendIntent, "Export conversation"))
            }
            onConsumeExportedMarkdown()
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAttachPhotos(uris)
        }
    }
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAttachFiles(uris)
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val path = pendingCameraCapturePath
        pendingCameraCapturePath = null
        if (path != null) {
            val file = File(path)
            if (success && file.isFile && file.length() > 0L) {
                onAttachCameraPhoto(file)
            } else {
                CameraCaptureStorage.deleteIfInsideCameraCaptureDir(context, path)
            }
        }
    }

    val effectivePinnedBoards = remember(
        pinnedBoards,
        coroutineScope,
        snackbarHostState,
        uiState.profileName,
    ) {
        pinnedBoards?.let { bindings ->
            PinnedBoardsChatBindings(
                pinnedTodayBoardId = bindings.pinnedTodayBoardId,
                pinnedTeammateBoardId = bindings.pinnedTeammateBoardId,
                teammateLabel = bindings.teammateLabel,
                onPinToTeammate = { blockId ->
                    bindings.onPinToTeammate(blockId)
                    val label = bindings.teammateLabel?.takeIf { it.isNotBlank() } ?: uiState.profileName
                    coroutineScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val result = snackbarHostState.showSnackbar(
                            message = "Pinned to @$label",
                            actionLabel = "Open",
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            bindings.onOpenTeammateLivingBoard()
                        }
                    }
                },
                onPinToToday = { blockId ->
                    bindings.onPinToToday(blockId)
                    coroutineScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val result = snackbarHostState.showSnackbar(
                            message = "Pinned to Today",
                            actionLabel = "Open",
                            duration = SnackbarDuration.Short,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            bindings.onOpenTodayBoard()
                        }
                    }
                },
                onUnpinFromTeammate = bindings.onUnpinFromTeammate,
                onUnpinFromToday = bindings.onUnpinFromToday,
                onOpenTodayBoard = bindings.onOpenTodayBoard,
                onOpenTeammateLivingBoard = bindings.onOpenTeammateLivingBoard,
            )
        }
    }
    // rebuilds a HashMap or invalidates historical AssistantTurnBlock lambdas on every frame.
    val headerOffset = if (uiState.canLoadOlderTranscript) 1 else 0
    val latestTimeline by rememberUpdatedState(uiState.timeline)
    val latestHeaderOffset by rememberUpdatedState(headerOffset)
    val onJumpToOwner: (String) -> Unit = remember(coroutineScope, listState) {
        { ownerKey ->
            var targetIndex: Int? = null
            val timeline = latestTimeline
            val offset = latestHeaderOffset
            outer@ for (itemIdx in timeline.indices) {
                val item = timeline[itemIdx] as? TimelineItem.AssistantTurn ?: continue
                for (part in item.parts) {
                    when (part) {
                        is AssistantTurnPart.ProseSegment -> {
                            val segments = GenUiDirectiveParser.parse(
                                text = part.rawText,
                                isStreaming = item.isTurnStreaming && !part.isSealed,
                            )
                            for (segIdx in segments.indices) {
                                val seg = segments[segIdx]
                                if (seg is MessageSegment.GenUiBoard &&
                                    "${part.partId}_seg_${segIdx}_${seg.blockId}" == ownerKey
                                ) {
                                    targetIndex = offset + itemIdx
                                    break@outer
                                }
                            }
                        }
                        is AssistantTurnPart.PluginBoard -> {
                            if ("${part.partId}_plugin_${part.blockId}" == ownerKey) {
                                targetIndex = offset + itemIdx
                                break@outer
                            }
                        }
                        is AssistantTurnPart.ToolGroup -> Unit
                    }
                }
            }
            if (targetIndex != null) {
                coroutineScope.launch {
                    listState.animateScrollToItem(targetIndex)
                }
            }
        }
    }

    val totalTimelineCount = headerOffset + uiState.timeline.size + uiState.pendingOutbox.size
    val tailItemKey = uiState.pendingOutbox.lastOrNull()?.let { "outbox_${it.submissionId}" }
        ?: uiState.timeline.lastOrNull()?.itemKey

    suspend fun scrollToTimelineBottom(animated: Boolean) {
        if (totalTimelineCount <= 0) return
        val lastIdx = totalTimelineCount - 1
        if (animated) {
            listState.animateScrollToItem(lastIdx)
        } else {
            listState.scrollToItem(lastIdx)
        }
        val layoutInfo = listState.layoutInfo
        val lastInfo = layoutInfo.visibleItemsInfo.lastOrNull()
        if (lastInfo != null && lastInfo.index == lastIdx) {
            val visibleBottom = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
            val overflow = (lastInfo.offset + lastInfo.size) - visibleBottom
            if (overflow > 1) {
                listState.scrollBy(overflow.toFloat())
            }
        }
    }

    LaunchedEffect(uiState.activeSessionId, tailItemKey) {
        if (totalTimelineCount > 0 && tailItemKey != null && !uiState.isLoadingOlderTranscript) {
            scrollToTimelineBottom(animated = true)
        }
    }

    LaunchedEffect(uiState.isRunning, listState) {
        if (!uiState.isRunning) return@LaunchedEffect
        var wasPinnedToBottom = !listState.canScrollForward
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val lastInfo = layoutInfo.visibleItemsInfo.lastOrNull()
            val totalCount = layoutInfo.totalItemsCount
            val lastBottom = if (lastInfo != null && totalCount > 0 && lastInfo.index == totalCount - 1) {
                lastInfo.offset + lastInfo.size
            } else {
                null
            }
            val visibleBottom = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
            Triple(
                listState.isScrollInProgress to listState.canScrollForward,
                totalCount to lastBottom,
                visibleBottom,
            )
        }.collect { (scrollState, countAndBottom, visibleBottom) ->
            val (inProgress, canScrollFwd) = scrollState
            val (totalCount, lastBottom) = countAndBottom
            if (inProgress && canScrollFwd) {
                wasPinnedToBottom = false
            } else if (!canScrollFwd) {
                wasPinnedToBottom = true
            }
            if (!inProgress && wasPinnedToBottom && totalCount > 0) {
                if (lastBottom != null) {
                    val overflow = lastBottom - visibleBottom
                    if (overflow > 1) {
                        listState.scrollBy(overflow.toFloat())
                    }
                } else {
                    scrollToTimelineBottom(animated = false)
                }
            }
        }
    }

    val horizontalGutter: Dp = if (isExpandedWidth) 24.dp else 16.dp
    val bottomSystemInsetPx = WindowInsets.navigationBars.union(WindowInsets.ime).getBottom(density)
    val bottomSystemInsetDp = with(density) { bottomSystemInsetPx.toDp() }
    LaunchedEffect(bottomSystemInsetPx, dockHeightPx, chatBackdropState) {
        chatBackdropState.invalidate()
    }
    val dockSpaceDp: Dp = with(density) {
        if (dockHeightPx > 0) {
            maxOf(108.dp, dockHeightPx.toDp() + 24.dp)
        } else {
            144.dp
        }
    }
    val dynamicBottomPadding: Dp = bottomSystemInsetDp + dockSpaceDp
    val lastAssistantTurnKey = remember(uiState.timeline) {
        uiState.timeline.lastOrNull { it is TimelineItem.AssistantTurn }?.itemKey
    }
    val hasRegeneratableUserRow = remember(uiState.timeline) {
        val lastUser = uiState.timeline.lastOrNull { it is TimelineItem.UserMessage } as? TimelineItem.UserMessage
        lastUser?.rowId != null && lastUser.text.isNotBlank()
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag(ChatTestTags.CHAT_THREAD_PANE),
        color = MaterialTheme.colorScheme.surface,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .hyloBackdropSource(
                        state = chatBackdropState,
                        contentKey = uiState.timeline.size,
                    ),
            ) {
                if (uiState.isLoadingTranscript && uiState.timeline.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = topHeaderPadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(36.dp),
                            contentDescription = "Loading conversation",
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(ChatTestTags.CHAT_TIMELINE_LIST),
                        contentPadding = PaddingValues(
                            top = topHeaderPadding + 12.dp,
                            bottom = dynamicBottomPadding,
                        ),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        if (uiState.canLoadOlderTranscript) {
                            item(key = "load_older_transcript") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalGutter),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    OutlinedButton(
                                        onClick = onLoadOlderTranscript,
                                        enabled = !uiState.isLoadingOlderTranscript,
                                        shape = HyloShapeTokens.Full,
                                        modifier = Modifier
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag(ChatTestTags.CHAT_LOAD_OLDER_TRANSCRIPT_BUTTON),
                                    ) {
                                        if (uiState.isLoadingOlderTranscript) {
                                            HyloLoadingIndicator(
                                                modifier = Modifier.size(16.dp),
                                                contentDescription = "Loading older messages",
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                        }
                                        Text(
                                            text = "Load older",
                                            style = MaterialTheme.typography.labelLargeEmphasized,
                                        )
                                    }
                                }
                            }
                        }

                        items(
                            items = uiState.timeline,
                            key = { it.itemKey },
                        ) { item ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalGutter),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = 720.dp)
                                        .fillMaxWidth(),
                                ) {
                                    when (item) {
                                        is TimelineItem.CompactionDivider -> {
                                            CompactionDividerRow(item = item)
                                        }

                                        is TimelineItem.UserMessage -> {
                                            UserPromptCapsule(
                                                item = item,
                                                isExpandedWidth = isExpandedWidth,
                                                canRewind = !uiState.isRunning && item.rowId != null,
                                                linkPreviewsEnabled = effectiveDisplay.showLinkPreviews,
                                                onCopy = {
                                                    clipboard.setText(AnnotatedString(item.text))
                                                },
                                                onEditAndRewind = { rowId ->
                                                    onRewindToUserMessage(rowId, item.text)
                                                },
                                            )
                                        }

                                        is TimelineItem.AssistantTurn -> {
                                            AssistantTurnBlock(
                                                turn = item,
                                                sessionId = uiState.activeSessionId.orEmpty(),
                                                genUiTarget = uiState.genUiTarget,
                                                genUiRepository = genUiRepository,
                                                genUiLivingRegistry = genUiLivingRegistry,
                                                availableProfiles = uiState.availableProfiles,
                                                isExpandedWidth = isExpandedWidth,
                                                canRegenerate = !uiState.isRunning &&
                                                    hasRegeneratableUserRow &&
                                                    item.itemKey == lastAssistantTurnKey,
                                                chatStyle = chatStyle,
                                                streamReplies = streamReplies,
                                                displaySettings = effectiveDisplay,
                                                onCopyTurn = { text ->
                                                    clipboard.setText(AnnotatedString(text))
                                                },
                                                onRegenerate = onRegenerateLastTurn,
                                                onSendGenUiPrompt = { prompt ->
                                                    GenUiSafetyFilter.sanitizePromptToRun(prompt)?.let { safePrompt ->
                                                        onSendPrompt(safePrompt, false)
                                                    }
                                                },
                                                onPrefillComposer = onDraftChanged,
                                                onJumpToOwner = onJumpToOwner,
                                                pinnedBoards = effectivePinnedBoards,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        items(
                            items = uiState.pendingOutbox,
                            key = { "pending_outbox_${it.submissionId}" },
                        ) { pending ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalGutter),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = 720.dp)
                                        .fillMaxWidth(),
                                ) {
                                    PendingOutboxCapsule(
                                        entity = pending,
                                        isConnected = uiState.connectionStatus is ConnectionStatus.Connected,
                                        isExpandedWidth = isExpandedWidth,
                                        onRetry = onRetryOutbox,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .onSizeChanged { topHeaderHeightPx = it.height }
                    .hyloFrostedGlass(
                        backdropState = chatBackdropState,
                        shape = RectangleShape,
                        blurRadius = 22.dp,
                        showBorder = false,
                        specularHighlight = false,
                    ),
            ) {
                ActiveChatTopBar(
                    uiState = uiState,
                    showBackButton = showBackButton,
                    isExpandedWidth = isExpandedWidth,
                    showWorkspaceLocationInHeader = showWorkspaceLocationInHeader,
                    onBack = onNavigateBack,
                    onOpenRename = { showRenameDialog = true },
                    onOpenModelPicker = {
                        showModelPickerSheet = true
                        onLoadModelOptions()
                    },
                    onOpenDisplaySettings = { showDisplaySettingsSheet = true },
                    onOpenUsageDetails = {
                        showUsageSheet = true
                        onLoadContextBreakdown()
                    },
                    onOpenCheckpoints = {
                        showCheckpointsSheet = true
                        onLoadCheckpoints()
                    },
                    onBranchSession = onBranchSession,
                    onExportMarkdown = onExportMarkdown,
                    onOpenAgentSwitcher = onOpenAgentSwitcher,
                    onRequestUndo = { showUndoConfirmDialog = true },
                    onArchiveSession = onArchiveSession,
                    onRequestDelete = { showDeleteDialog = true },
                )

                if (connectionBannerContent != null) {
                    connectionBannerContent()
                }

                if (uiState.isCanonicalTeammateThread && uiState.routineDeliveries.isNotEmpty()) {
                    RoutineDeliveriesHeaderStrip(
                        deliveries = uiState.routineDeliveries,
                        unreadCount = uiState.unreadRoutineCount,
                        expanded = routineDeliveriesExpanded,
                        onToggleExpanded = { routineDeliveriesExpanded = !routineDeliveriesExpanded },
                        onOpenDelivery = { item ->
                            if (item.unread) {
                                onMarkRoutineDeliveryRead(item.sessionId)
                            }
                            val canOpenChat = item.sessionId.isNotBlank() &&
                                !item.sessionId.startsWith("cron_output:", ignoreCase = true)
                            if (canOpenChat) {
                                onOpenRoutineDeliverySession(
                                    item.sessionId,
                                    item.jobName.ifBlank { "Routine run" },
                                )
                            } else {
                                previewingRoutineDelivery = item
                            }
                        },
                        onMarkAllRead = onMarkAllRoutineDeliveriesRead,
                    )
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                )
            }

            if (listState.canScrollForward && totalTimelineCount > 0) {
                val jumpBottomOffset = with(density) { dockHeightPx.toDp() + 18.dp }.coerceAtLeast(96.dp)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                        .padding(end = 16.dp, bottom = jumpBottomOffset)
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .shadow(
                            elevation = 6.dp,
                            shape = CircleShape,
                            clip = false,
                            ambientColor = Color.Black.copy(alpha = 0.16f),
                            spotColor = Color.Black.copy(alpha = 0.18f),
                        )
                        .hyloFrostedGlass(
                            backdropState = chatBackdropState,
                            shape = CircleShape,
                            blurRadius = 18.dp,
                            tintColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                            fallbackColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.94f),
                        )
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            coroutineScope.launch {
                                scrollToTimelineBottom(animated = true)
                            }
                        }
                        .testTag(ChatTestTags.CHAT_JUMP_TO_BOTTOM_BUTTON),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowDownward,
                        contentDescription = "Jump to latest message",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Layered Floating Bottom Console Dock (`DIRECTION-wave2-chat.md` §3)
            val dockBackdropSurface = MaterialTheme.colorScheme.surface
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.Transparent,
                                0.45f to dockBackdropSurface.copy(alpha = 0.14f),
                                1.0f to dockBackdropSurface.copy(alpha = 0.28f),
                            ),
                        ),
                    )
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 12.dp)
                    .onSizeChanged { dockHeightPx = it.height },
                contentAlignment = Alignment.BottomCenter,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 744.dp)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!uiState.statusNotice.isNullOrBlank()) {
                        Surface(
                            shape = HyloShapeTokens.Medium,
                            color = if (uiState.statusNoticeIsError) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                            contentColor = if (uiState.statusNoticeIsError) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = uiState.statusNotice,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = onDismissStatusNotice,
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = HyloMotion.MinimumTouchTarget,
                                        minHeight = HyloMotion.MinimumTouchTarget,
                                    ),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Dismiss notice",
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }

                    ServerRequestDeck(
                        inlineRequests = uiState.inlineServerRequests,
                        onRespondApproval = onRespondApproval,
                        onRespondClarify = onRespondClarify,
                        profileName = uiState.profileName,
                        onTakeBrowserControl = { req, _ ->
                            activeBrowserHandoffId = req.id
                        },
                        onCancelBrowserHandoff = { reqId ->
                            onRespondBrowserHandoff(
                                reqId,
                                BrowserHandoffResult(outcome = BrowserHandoffResult.OUTCOME_CANCELLED),
                            )
                        },
                    )

                    if (uiState.pendingAdmissions.isNotEmpty() || uiState.queueHeld == true) {
                        QueuedAdmissionsStrip(
                            pendingAdmissions = uiState.pendingAdmissions,
                            queueHeld = uiState.queueHeld == true,
                            onSteerNow = onSteerQueuedAdmission,
                            onRequestEdit = { admission -> editingQueuedAdmission = admission },
                            onResumeQueue = onResumeHeldQueue,
                        )
                    }

                    if (uiState.slashSuggestions.isNotEmpty()) {
                        SlashAutocompleteCard(
                            suggestions = uiState.slashSuggestions,
                            onSelectSuggestion = onApplySlashSuggestion,
                        )
                    }

                    FloatingComposerDock(
                        uiState = uiState,
                        backdropState = chatBackdropState,
                        dismissKeyboardOnSend = dismissKeyboardOnSend,
                        onDraftChanged = onDraftChanged,
                        onLaunchPhotoPicker = { showAttachSheet = true },
                        onAttachPhotos = onAttachPhotos,
                        onRemoveAttachment = onRemoveAttachment,
                        onSendPrompt = { queued -> onSendPrompt(null, queued) },
                        onSteerTurn = onSteerTurn,
                        onStopTurn = onStopTurn,
                        onRequestUndo = { showUndoConfirmDialog = true },
                        onResumeHeldQueue = onResumeHeldQueue,
                    )
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = with(density) { dockHeightPx.toDp() + 12.dp }.coerceAtLeast(96.dp),
                    )
                    .testTag(ChatTestTags.CHAT_SNACKBAR_HOST),
                snackbar = { snackbarData ->
                    val actionLabel = snackbarData.visuals.actionLabel
                    Snackbar(
                        modifier = Modifier.padding(horizontal = 4.dp),
                        action = if (actionLabel != null) {
                            {
                                TextButton(
                                    onClick = { snackbarData.performAction() },
                                    colors = ButtonDefaults.textButtonColors(
                                        contentColor = SnackbarDefaults.actionColor,
                                    ),
                                    modifier = Modifier
                                        .defaultMinSize(
                                            minWidth = HyloMotion.MinimumTouchTarget,
                                            minHeight = HyloMotion.MinimumTouchTarget,
                                        )
                                        .testTag(ChatTestTags.CHAT_SNACKBAR_ACTION),
                                ) {
                                    Text(actionLabel)
                                }
                            }
                        } else {
                            null
                        },
                    ) {
                        Text(snackbarData.visuals.message)
                    }
                },
            )
        }
    }

    // Screenshot-protected FLAG_SECURE Secret/Vault sheet (`W2-D8`)
    val activeSecretReq = uiState.activeSecretRequest
    if (activeSecretReq != null) {
        SecretVaultSheet(
            request = activeSecretReq,
            onSubmitValue = onRespondSecret,
            onCancelRequest = onRejectSecret,
        )
    }

    val previewItem = previewingRoutineDelivery
    if (previewItem != null) {
        RoutineDeliveryPreviewSheet(
            item = previewItem,
            onDismiss = { previewingRoutineDelivery = null },
        )
    }

    val openHandoffRequest: PendingServerRequest? = activeBrowserHandoffId?.let { handoffId ->
        uiState.inlineServerRequests.firstOrNull { it.id == handoffId }
    }
    LaunchedEffect(activeBrowserHandoffId, openHandoffRequest) {
        if (activeBrowserHandoffId != null && openHandoffRequest == null) {
            activeBrowserHandoffId = null
        }
    }

    // Deep link `OpenBrowserHandoff`: open the sheet for the matching still-pending request (`P5-5B`).
    val autoOpen = uiState.browserHandoffAutoOpen
    LaunchedEffect(autoOpen, uiState.inlineServerRequests, uiState.activeSessionId) {
        if (autoOpen == null) return@LaunchedEffect
        val sessionMatches = autoOpen.sessionId == uiState.activeSessionId ||
            autoOpen.sessionId == uiState.storedSessionId
        if (!sessionMatches) return@LaunchedEffect
        val match = uiState.inlineServerRequests.firstOrNull { req ->
            val handoff = req.payload as? ServerRequestPayload.BrowserHandoff
            handoff != null && (
                (autoOpen.requestId.isNotBlank() && req.id == autoOpen.requestId) ||
                    (autoOpen.browserSessionId.isNotBlank() &&
                        handoff.params.browserSessionId == autoOpen.browserSessionId)
                )
        }
        if (match != null) {
            activeBrowserHandoffId = match.id
            onConsumeBrowserHandoffAutoOpen()
        } else {
            // Request already resolved or not delivered: give the socket a moment, then drop the marker.
            kotlinx.coroutines.delay(BROWSER_HANDOFF_AUTO_OPEN_GRACE_MS)
            onConsumeBrowserHandoffAutoOpen()
        }
    }
    val handoffPayload = openHandoffRequest?.payload as? ServerRequestPayload.BrowserHandoff
    val handoffMachine = uiState.activeMachine
    if (openHandoffRequest != null && handoffPayload != null && handoffMachine != null) {
        val params: BrowserHandoffRequestParams = handoffPayload.params
        LiveBrowserSheet(
            machine = handoffMachine,
            browserSessionId = params.browserSessionId,
            initialOrigin = params.displayOrigin,
            initialReason = params.reason.takeIf { it.isNotBlank() },
            initialInteractive = true,
            expiresAtEpochSeconds = params.expiresAtEpochSeconds,
            streamClientFactory = browserStreamClientFactory,
            profileName = params.profile?.takeIf { it.isNotBlank() },
            onHandBackToBot = {
                activeBrowserHandoffId = null
                onRespondBrowserHandoff(
                    openHandoffRequest.id,
                    BrowserHandoffResult(outcome = BrowserHandoffResult.OUTCOME_COMPLETED),
                )
            },
            onCancelHandoff = {
                activeBrowserHandoffId = null
                onRespondBrowserHandoff(
                    openHandoffRequest.id,
                    BrowserHandoffResult(outcome = BrowserHandoffResult.OUTCOME_CANCELLED),
                )
            },
            onDismiss = { activeBrowserHandoffId = null },
        )
    }

    if (showAttachSheet) {
        ChatAttachOptionsSheet(
            onTakePhoto = {
                showAttachSheet = false
                try {
                    val (file, contentUri) = CameraCaptureStorage.createTempPhotoCapture(context)
                    pendingCameraCapturePath = file.absolutePath
                    cameraLauncher.launch(contentUri)
                } catch (_: ActivityNotFoundException) {
                    CameraCaptureStorage.deleteIfInsideCameraCaptureDir(context, pendingCameraCapturePath)
                    pendingCameraCapturePath = null
                } catch (_: Throwable) {
                    CameraCaptureStorage.deleteIfInsideCameraCaptureDir(context, pendingCameraCapturePath)
                    pendingCameraCapturePath = null
                }
            },
            onPickPhotos = {
                showAttachSheet = false
                try {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                } catch (_: ActivityNotFoundException) {
                    // Ignore when no photo picker activity is installed.
                }
            },
            onPickFiles = {
                showAttachSheet = false
                try {
                    filePickerLauncher.launch(arrayOf("*/*"))
                } catch (_: ActivityNotFoundException) {
                    // Ignore when no document picker activity is installed.
                }
            },
            onDismiss = { showAttachSheet = false },
        )
    }

    if (showRenameDialog) {
        RenameSessionDialog(
            initialTitle = uiState.sessionTitle,
            onConfirm = { newTitle ->
                showRenameDialog = false
                onRenameSession(newTitle)
            },
            onDismiss = { showRenameDialog = false },
        )
    }

    if (showDeleteDialog) {
        DeleteSessionConfirmDialog(
            sessionTitle = uiState.sessionTitle,
            onConfirmDelete = {
                showDeleteDialog = false
                onDeleteSession()
            },
            onDismiss = { showDeleteDialog = false },
        )
    }

    if (showUsageSheet) {
        ContextBreakdownSheet(
            usage = uiState.usageSummary,
            breakdown = uiState.contextBreakdown,
            isLoading = uiState.isLoadingContextBreakdown,
            isCompacting = uiState.isCompactingContext,
            isRunning = uiState.isRunning,
            onCompactContext = { onCompactContext(null) },
            onDismiss = { showUsageSheet = false },
        )
    }

    if (showCheckpointsSheet) {
        CheckpointsSheet(
            rollbackState = uiState.rollbackState,
            isLoading = uiState.isLoadingCheckpoints,
            isRestoring = uiState.isRestoringCheckpoint,
            isRunning = uiState.isRunning,
            onRestoreCheckpoint = onRestoreCheckpoint,
            onDismiss = { showCheckpointsSheet = false },
        )
    }

    if (showUndoConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showUndoConfirmDialog = false },
            title = {
                Text(
                    text = "Undo last turn?",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = "This removes the last user message and the assistant's reply from this chat.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUndoConfirmDialog = false
                        onUndoLastTurn()
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Undo turn")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showUndoConfirmDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    if (showDisplaySettingsSheet) {
        ChatDisplaySettingsSheet(
            effective = effectiveDisplay,
            overrides = currentDisplayOverrides,
            onUpdateOverrides = onUpdateDisplayOverrides,
            onResetDefaults = onResetDisplayOverrides,
            onDismiss = { showDisplaySettingsSheet = false },
        )
    }

    if (showModelPickerSheet) {
        SessionModelPickerSheet(
            profileName = uiState.profileName,
            currentModel = uiState.modelLabel,
            activeProviderSlug = uiState.activeProviderSlug,
            currentModelCapabilities = uiState.currentModelCapabilities,
            currentReasoningEffort = uiState.reasoningEffort,
            currentReasoningWire = uiState.reasoningEffortWire,
            availableReasoningEfforts = uiState.availableReasoningEfforts,
            isSwitchingReasoning = uiState.isSwitchingReasoning,
            providers = uiState.modelProviders,
            isLoading = uiState.isLoadingModels,
            isSwitching = uiState.isSwitchingModel,
            onRefresh = onRefreshModelOptions,
            onSelectModel = { modelId, providerSlug ->
                showModelPickerSheet = false
                onSelectSessionModel(modelId, providerSlug)
            },
            onSelectReasoningEffort = onSelectReasoningEffort,
            onDismiss = { showModelPickerSheet = false },
        )
    }

    val pendingExpensiveConfirm = uiState.pendingExpensiveModelConfirmation
    if (pendingExpensiveConfirm != null) {
        AlertDialog(
            onDismissRequest = onDismissExpensiveModelSwitch,
            title = {
                Text(
                    text = "Confirm model switch",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = pendingExpensiveConfirm.message,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmExpensiveModelSwitch,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Switch for this chat")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissExpensiveModelSwitch,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }

    val editingQueued = editingQueuedAdmission
    if (editingQueued != null) {
        EditQueuedAdmissionDialog(
            admission = editingQueued,
            onConfirm = { updatedText ->
                editingQueuedAdmission = null
                onReplaceQueuedAdmission(editingQueued.admissionId, updatedText)
            },
            onDismiss = { editingQueuedAdmission = null },
        )
    }
}

@Composable
private fun ActiveChatTopBar(
    uiState: ChatThreadUiState,
    showBackButton: Boolean,
    isExpandedWidth: Boolean,
    showWorkspaceLocationInHeader: Boolean,
    onBack: () -> Unit,
    onOpenRename: () -> Unit,
    onOpenModelPicker: () -> Unit,
    onOpenDisplaySettings: () -> Unit,
    onOpenUsageDetails: () -> Unit,
    onOpenCheckpoints: () -> Unit,
    onBranchSession: () -> Unit,
    onExportMarkdown: () -> Unit,
    onOpenAgentSwitcher: () -> Unit,
    onRequestUndo: () -> Unit,
    onArchiveSession: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    var actionsMenuOpen by remember { mutableStateOf(false) }
    val usageLabel = uiState.usageSummary.badgeLabel
    val trailingInset = if (usageLabel != null) 108.dp else 56.dp
    val leadingInset = if (showBackButton) 56.dp else 8.dp
    val symmetricCenterPadding = maxOf(leadingInset, trailingInset)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .padding(
                horizontal = if (isExpandedWidth) 16.dp else 8.dp,
                vertical = if (isExpandedWidth) 8.dp else 4.dp,
            ),
    ) {
        if (showBackButton) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(ChatTestTags.CHAT_BACK_BUTTON),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to chats",
                )
            }
        }

        val calmerMotion = LocalHyloCalmerMotion.current
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = symmetricCenterPadding)
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val displayedTitle = uiState.sessionTitle.ifBlank { "New chat" }
            AnimatedContent(
                targetState = displayedTitle,
                transitionSpec = {
                    if (calmerMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (fadeIn(tween(durationMillis = 220)) + slideInVertically(tween(durationMillis = 220)) { it / 3 })
                            .togetherWith(fadeOut(tween(durationMillis = 140)))
                    }
                },
                label = "chatHeaderTitle",
            ) { titleText ->
                Text(
                    text = titleText,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .clip(HyloShapeTokens.Small)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = "Rename thread",
                            onClick = onOpenRename,
                        )
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                        .then(
                            if (titleText == displayedTitle) {
                                Modifier.testTag(ChatTestTags.CHAT_TITLE_BUTTON)
                            } else {
                                Modifier
                            },
                        ),
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .clip(HyloShapeTokens.Full)
                    .clickable(
                        role = Role.Button,
                        onClickLabel = "Change model and thinking level",
                        onClick = onOpenModelPicker,
                    )
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                    .testTag(ChatTestTags.CHAT_MODEL_PICKER_BUTTON),
            ) {
                val thinkingSuffix = uiState.reasoningBadgeLabel?.let { " · $it" }.orEmpty()
                Text(
                    text = "@${uiState.profileName} · ${uiState.modelShortLabel}$thinkingSuffix",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = HyloMonoFontFamily,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .hyloMarquee(),
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = "Change model and thinking level for this chat",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp),
                )
            }
            val locationSubtitle = uiState.formatHeaderLocation(showWorkspaceLocationInHeader)
            if (!locationSubtitle.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .padding(horizontal = 8.dp, vertical = 1.dp)
                        .testTag(ChatTestTags.CHAT_HEADER_LOCATION_SUBTITLE),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(
                        text = locationSubtitle,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = HyloMonoFontFamily,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (usageLabel != null) {
                ContextUsageMeterChip(
                    usage = uiState.usageSummary,
                    label = usageLabel,
                    onClick = onOpenUsageDetails,
                )
            }

            Box {
                AgentPolygonAvatar(
                    shapeId = uiState.agentShapeId,
                    contentDescription = "Session actions for ${uiState.agentDisplayName}",
                    monogram = uiState.agentDisplayName.take(1).uppercase(),
                    active = uiState.isRunning,
                    visualSize = 36.dp,
                    onClick = { actionsMenuOpen = true },
                    modifier = Modifier.testTag(ChatTestTags.CHAT_AGENT_OVERFLOW_AVATAR),
                )

                HyloSegmentedDropdownMenu(
                    expanded = actionsMenuOpen,
                    onDismissRequest = { actionsMenuOpen = false },
                ) {
                    HyloSegmentedMenuItem(
                        text = "Model & thinking",
                        icon = Icons.Rounded.Tune,
                        onClick = {
                            actionsMenuOpen = false
                            onOpenModelPicker()
                        },
                    )
                    HyloSegmentedMenuItem(
                        text = "Chat display",
                        icon = Icons.Rounded.Visibility,
                        modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_DISPLAY_SETTINGS),
                        onClick = {
                            actionsMenuOpen = false
                            onOpenDisplaySettings()
                        },
                    )
                    HyloSegmentedMenuItem(
                        text = "Context breakdown",
                        icon = Icons.Rounded.DataUsage,
                        onClick = {
                            actionsMenuOpen = false
                            onOpenUsageDetails()
                        },
                    )
                    HyloSegmentedMenuItem(
                        text = "Checkpoints",
                        icon = Icons.Rounded.History,
                        onClick = {
                            actionsMenuOpen = false
                            onOpenCheckpoints()
                        },
                    )
                    HyloSegmentedMenuItem(
                        text = "Branch chat",
                        icon = Icons.AutoMirrored.Rounded.CallSplit,
                        enabled = uiState.timeline.isNotEmpty(),
                        onClick = {
                            actionsMenuOpen = false
                            onBranchSession()
                        },
                    )
                    HyloSegmentedMenuItem(
                        text = "Export Markdown",
                        icon = Icons.Rounded.Share,
                        enabled = uiState.timeline.isNotEmpty(),
                        onClick = {
                            actionsMenuOpen = false
                            onExportMarkdown()
                        },
                    )
                    HyloSegmentedMenuItem(
                        text = "Switch agent",
                        icon = Icons.Rounded.SmartToy,
                        onClick = {
                            actionsMenuOpen = false
                            onOpenAgentSwitcher()
                        },
                    )
                    HyloSegmentedMenuItem(
                        text = "Rename thread",
                        icon = Icons.Rounded.Edit,
                        onClick = {
                            actionsMenuOpen = false
                            onOpenRename()
                        },
                    )
                    HyloSegmentedMenuItem(
                        text = "Undo last turn",
                        icon = Icons.AutoMirrored.Rounded.Undo,
                        enabled = !uiState.isRunning && uiState.timeline.isNotEmpty(),
                        onClick = {
                            actionsMenuOpen = false
                            onRequestUndo()
                        },
                    )
                    HyloSegmentedMenuItem(
                        text = "Archive",
                        icon = Icons.Rounded.Archive,
                        onClick = {
                            actionsMenuOpen = false
                            onArchiveSession()
                        },
                    )
                    HyloSegmentedMenuItem(
                        text = "Delete",
                        icon = Icons.Rounded.DeleteOutline,
                        isDestructive = true,
                        onClick = {
                            actionsMenuOpen = false
                            onRequestDelete()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ContextUsageMeterChip(
    usage: ContextUsageSummary,
    label: String,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val pct = usage.resolvedPercent ?: 0
    val (containerColor, inkColor, barColor) = when {
        pct >= 92 -> Triple(colorScheme.errorContainer, colorScheme.onErrorContainer, colorScheme.error)
        pct >= 80 -> Triple(colorScheme.tertiaryContainer, colorScheme.onTertiaryContainer, colorScheme.tertiary)
        else -> Triple(colorScheme.surfaceContainerHigh, colorScheme.onSurface, colorScheme.primary)
    }
    val barFraction = (pct / 100f).coerceIn(0.08f, 1f)

    Box(
        modifier = Modifier
            .defaultMinSize(
                minWidth = HyloMotion.MinimumTouchTarget,
                minHeight = HyloMotion.MinimumTouchTarget,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "Context window usage $label"
            }
            .testTag(ChatTestTags.CHAT_USAGE_CHIP),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = HyloShapeTokens.Full,
            color = containerColor,
            contentColor = inkColor,
            modifier = Modifier.height(32.dp),
        ) {
            Column(
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .padding(horizontal = 10.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = HyloMonoFontFamily,
                    ),
                    color = inkColor,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .clip(HyloShapeTokens.Full)
                        .background(inkColor.copy(alpha = 0.18f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(barFraction)
                            .height(2.dp)
                            .background(barColor),
                    )
                }
            }
        }
    }
}

@Composable
private fun UserPromptCapsule(
    item: TimelineItem.UserMessage,
    isExpandedWidth: Boolean,
    canRewind: Boolean = false,
    linkPreviewsEnabled: Boolean = true,
    onCopy: () -> Unit = {},
    onEditAndRewind: (Long) -> Unit = {},
) {
    val maxCapsuleWidth = if (isExpandedWidth) 440.dp else 304.dp
    val capsuleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = 20.dp,
        bottomEnd = 4.dp,
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (item.attachments.isNotEmpty()) {
            val mediaLoader = LocalGatewayMediaLoader.current
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (att in item.attachments) {
                    val fileName = att.path.substringAfterLast('/').ifBlank { "attachment" }
                    val isImage = att.mime.startsWith("image/", ignoreCase = true) ||
                        fileName.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf(
                            "png", "jpg", "jpeg", "webp", "gif", "bmp",
                        )
                    val isPdf = att.mime.equals("application/pdf", ignoreCase = true) ||
                        fileName.endsWith(".pdf", ignoreCase = true)

                    var loadedMedia by remember(att.path, mediaLoader) {
                        mutableStateOf<DecodedGatewayMedia?>(null)
                    }
                    var showLightbox by remember(att.path) { mutableStateOf(false) }

                    if (isImage && mediaLoader != null) {
                        LaunchedEffect(att.path, mediaLoader) {
                            loadedMedia = mediaLoader.loadMedia(att.path)
                        }
                    }

                    val media = loadedMedia
                    if (media != null) {
                        Surface(
                            shape = HyloShapeTokens.Medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .size(64.dp)
                                .clip(HyloShapeTokens.Medium)
                                .clickable(role = Role.Button) { showLightbox = true },
                        ) {
                            Image(
                                bitmap = media.bitmap,
                                contentDescription = fileName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        if (showLightbox) {
                            ChatMediaLightboxDialog(
                                media = media,
                                title = fileName,
                                onDismiss = { showLightbox = false },
                            )
                        }
                    } else {
                        Surface(
                            shape = HyloShapeTokens.Medium,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = when {
                                        isImage -> Icons.Rounded.Image
                                        isPdf -> Icons.Rounded.PictureAsPdf
                                        else -> Icons.Rounded.Description
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = fileName.take(24),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        Surface(
            modifier = Modifier
                .widthIn(max = maxCapsuleWidth)
                .testTag("${ChatTestTags.CHAT_USER_CAPSULE_PREFIX}${item.itemKey}"),
            shape = capsuleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            SelectionContainer {
                Text(
                    text = item.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }

        ChatLinkPreviewStrip(
            text = item.text,
            enabled = linkPreviewsEnabled,
            modifier = Modifier.widthIn(max = maxCapsuleWidth),
        )

        if (item.text.isNotBlank()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onCopy,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag("${ChatTestTags.CHAT_COPY_MESSAGE_PREFIX}${item.itemKey}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy prompt",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
                val rowId = item.rowId
                if (canRewind && rowId != null) {
                    IconButton(
                        onClick = { onEditAndRewind(rowId) },
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag("${ChatTestTags.CHAT_REWIND_MESSAGE_PREFIX}${item.itemKey}"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Rewind and edit prompt",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingOutboxCapsule(
    entity: PendingSubmissionEntity,
    isConnected: Boolean,
    isExpandedWidth: Boolean,
    onRetry: () -> Unit,
) {
    val maxCapsuleWidth = if (isExpandedWidth) 440.dp else 304.dp
    val capsuleShape = RoundedCornerShape(
        topStart = 20.dp,
        topEnd = 20.dp,
        bottomStart = 20.dp,
        bottomEnd = 4.dp,
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = 0.78f }
            .testTag("${ChatTestTags.CHAT_PENDING_CAPSULE_PREFIX}${entity.submissionId}"),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(
            onClick = onRetry,
            modifier = Modifier.widthIn(max = maxCapsuleWidth),
            shape = capsuleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Text(
                text = entity.text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
        Text(
            text = if (isConnected) "Sending..." else "Waiting to reconnect",
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = HyloMonoFontFamily,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun AssistantTurnBlock(
    turn: TimelineItem.AssistantTurn,
    sessionId: String,
    genUiTarget: GenUiGatewayTarget?,
    genUiRepository: GenUiBoardRepository,
    genUiLivingRegistry: GenUiLivingBoardRegistry,
    availableProfiles: List<AgentProfileEntity> = emptyList(),
    isExpandedWidth: Boolean = false,
    canRegenerate: Boolean = false,
    chatStyle: ChatStyle = ChatStyle.STANDARD,
    streamReplies: Boolean = true,
    displaySettings: EffectiveChatDisplaySettings = EffectiveChatDisplaySettings(),
    onCopyTurn: (String) -> Unit = {},
    onRegenerate: () -> Unit = {},
    onSendGenUiPrompt: (String) -> Unit,
    onPrefillComposer: (String) -> Unit,
    onJumpToOwner: (String) -> Unit,
    pinnedBoards: PinnedBoardsChatBindings? = null,
) {
    val hasVisibleReasoning = displaySettings.showThinking &&
        (turn.reasoning.isNotBlank() || turn.isReasoningStreaming)
    val toolGroups = remember(turn.parts) {
        turn.parts.filterIsInstance<AssistantTurnPart.ToolGroup>()
    }
    val visibleToolGroups = if (displaySettings.showToolCalls) toolGroups else emptyList()
    val proseSegments = remember(turn.parts) {
        turn.parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
    }
    val hasAnswerContent = proseSegments.any { it.rawText.isNotBlank() } ||
        turn.parts.any { it is AssistantTurnPart.PluginBoard }
    val shouldBufferReply = !streamReplies && turn.isTurnStreaming
    val shouldFoldFinishedActivity = displaySettings.foldFinishedTurns &&
        !turn.isTurnStreaming &&
        hasAnswerContent &&
        (hasVisibleReasoning || visibleToolGroups.isNotEmpty())

    // Borderless assistant container directly on `surface` (`DIRECTION-wave2-chat.md` §2.B),
    // or clean left-aligned bubble cards when `ChatStyle.BUBBLES` is selected.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${ChatTestTags.CHAT_ASSISTANT_TURN_PREFIX}${turn.itemKey}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (shouldFoldFinishedActivity) {
            FoldedTurnActivityRow(
                turnKey = turn.itemKey,
                reasoningText = if (displaySettings.showThinking) turn.reasoning else "",
                toolGroups = visibleToolGroups,
            )
        } else if (hasVisibleReasoning) {
            CollapsibleReasoningDisclosure(
                turnKey = turn.itemKey,
                reasoningText = turn.reasoning,
                isStreaming = turn.isReasoningStreaming,
            )
        }

        var bufferedPillShown = false
        for (part in turn.parts) {
            when (part) {
                is AssistantTurnPart.ProseSegment -> {
                    if (shouldBufferReply) {
                        if (!bufferedPillShown) {
                            bufferedPillShown = true
                            BufferingReplyPill()
                        }
                        continue
                    }
                    val isActivelyStreamingProse = turn.isTurnStreaming && !part.isSealed
                    val segments = remember(part.rawText, isActivelyStreamingProse) {
                        GenUiDirectiveParser.parse(
                            text = part.rawText,
                            isStreaming = isActivelyStreamingProse,
                        )
                    }

                    segments.forEachIndexed { segIdx, segment ->
                        when (segment) {
                            is MessageSegment.Markdown -> {
                                StreamingProseRailWrapper(
                                    isStreaming = isActivelyStreamingProse && segIdx == segments.lastIndex,
                                    railTag = "${ChatTestTags.CHAT_STREAMING_RAIL_PREFIX}${part.partId}_$segIdx",
                                ) {
                                    if (chatStyle == ChatStyle.BUBBLES) {
                                        Surface(
                                            shape = RoundedCornerShape(
                                                topStart = 20.dp,
                                                topEnd = 20.dp,
                                                bottomStart = 4.dp,
                                                bottomEnd = 20.dp,
                                            ),
                                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                                            contentColor = MaterialTheme.colorScheme.onSurface,
                                            border = BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                                            ),
                                            modifier = Modifier
                                                .widthIn(max = if (isExpandedWidth) 620.dp else 332.dp)
                                                .testTag("${ChatTestTags.CHAT_ASSISTANT_BUBBLE_PREFIX}${part.partId}_$segIdx"),
                                        ) {
                                            SelectionContainer(
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                            ) {
                                                MarkdownContent(
                                                    markdown = segment.text,
                                                    keyPrefix = "${part.partId}_md_$segIdx",
                                                )
                                            }
                                        }
                                    } else {
                                        SelectionContainer {
                                            MarkdownContent(
                                                markdown = segment.text,
                                                keyPrefix = "${part.partId}_md_$segIdx",
                                            )
                                        }
                                    }
                                }
                            }

                            is MessageSegment.GenUiStreamingPlaceholder -> {
                                GenUiStreamingPlaceholderCard()
                            }

                            is MessageSegment.GenUiBoard -> {
                                val target = genUiTarget ?: GenUiGatewayTarget(
                                    machineId = "local",
                                    baseUrl = "https://localhost",
                                    allowPrivateCleartext = false,
                                )
                                GenUiBoardHost(
                                    blockId = segment.blockId,
                                    sessionId = sessionId,
                                    occurrenceKey = "${part.partId}_seg_${segIdx}_${segment.blockId}",
                                    target = target,
                                    repository = genUiRepository,
                                    livingRegistry = genUiLivingRegistry,
                                    onSendPrompt = onSendGenUiPrompt,
                                    onPrefillComposer = onPrefillComposer,
                                    onJumpToOwner = onJumpToOwner,
                                    isPinnedToTeammate = pinnedBoards.isTeammatePinned(segment.blockId),
                                    isPinnedToToday = pinnedBoards.isTodayPinned(segment.blockId),
                                    pinnedTeammateLabel = pinnedBoards?.teammateLabel,
                                    onPinToTeammate = pinnedBoards?.let { b -> { b.onPinToTeammate(segment.blockId) } },
                                    onPinToToday = pinnedBoards?.let { b -> { b.onPinToToday(segment.blockId) } },
                                    onUnpinFromTeammate = pinnedBoards?.onUnpinFromTeammate,
                                    onUnpinFromToday = pinnedBoards?.onUnpinFromToday,
                                )
                            }
                        }
                    }
                }

                is AssistantTurnPart.PluginBoard -> {
                    val target = genUiTarget ?: GenUiGatewayTarget(
                        machineId = "local",
                        baseUrl = "https://localhost",
                        allowPrivateCleartext = false,
                    )
                    GenUiBoardHost(
                        blockId = part.blockId,
                        sessionId = sessionId,
                        occurrenceKey = "${part.partId}_plugin_${part.blockId}",
                        target = target,
                        repository = genUiRepository,
                        livingRegistry = genUiLivingRegistry,
                        onSendPrompt = onSendGenUiPrompt,
                        onPrefillComposer = onPrefillComposer,
                        onJumpToOwner = onJumpToOwner,
                        isPinnedToTeammate = pinnedBoards.isTeammatePinned(part.blockId),
                        isPinnedToToday = pinnedBoards.isTodayPinned(part.blockId),
                        pinnedTeammateLabel = pinnedBoards?.teammateLabel,
                        onPinToTeammate = pinnedBoards?.let { b -> { b.onPinToTeammate(part.blockId) } },
                        onPinToToday = pinnedBoards?.let { b -> { b.onPinToToday(part.blockId) } },
                        onUnpinFromTeammate = pinnedBoards?.onUnpinFromTeammate,
                        onUnpinFromToday = pinnedBoards?.onUnpinFromToday,
                    )
                }

                is AssistantTurnPart.ToolGroup -> {
                    if (!shouldFoldFinishedActivity && displaySettings.showToolCalls) {
                        val toolChunks = remember(part.tools) { splitToolGroupChunks(part.tools) }
                        toolChunks.forEachIndexed { chunkIdx, chunk ->
                            when (chunk) {
                                is ToolGroupChunk.Ping -> {
                                    AgentPingToolPill(
                                        tool = chunk.tool,
                                        availableProfiles = availableProfiles,
                                    )
                                }

                                is ToolGroupChunk.Regular -> {
                                    val chunkPartId = if (toolChunks.size == 1) {
                                        part.partId
                                    } else {
                                        "${part.partId}_c$chunkIdx"
                                    }
                                    GroupedToolCallsPill(
                                        group = AssistantTurnPart.ToolGroup(
                                            partId = chunkPartId,
                                            tools = chunk.tools,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (shouldBufferReply && !bufferedPillShown && !hasVisibleReasoning && visibleToolGroups.isEmpty()) {
            BufferingReplyPill()
        } else if (turn.isTurnStreaming && turn.parts.isEmpty() && !turn.isReasoningStreaming) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HyloLoadingIndicator(
                    modifier = Modifier.size(18.dp),
                    contentDescription = "Generating response",
                )
            }
        }

        if (!turn.turnError.isNullOrBlank()) {
            Surface(
                shape = HyloShapeTokens.Small,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Text(
                    text = turn.turnError,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }

        val copyableText = remember(turn.parts) {
            turn.parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
                .joinToString("\n\n") { it.rawText.trim() }
                .trim()
        }
        if (!turn.isTurnStreaming && copyableText.isNotEmpty()) {
            ChatLinkPreviewStrip(
                text = copyableText,
                enabled = displaySettings.showLinkPreviews,
            )
        }
        if (displaySettings.showMemoryUpdates && !turn.isTurnStreaming && !turn.memoryUpdateNote.isNullOrBlank()) {
            MemoryUpdateNoteRow(
                note = turn.memoryUpdateNote,
                modifier = Modifier.testTag("${ChatTestTags.CHAT_MEMORY_UPDATE_PREFIX}${turn.itemKey}"),
            )
        }
        if (!turn.isTurnStreaming && copyableText.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = { onCopyTurn(copyableText) },
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag("${ChatTestTags.CHAT_COPY_MESSAGE_PREFIX}${turn.itemKey}"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy response",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (canRegenerate) {
                    IconButton(
                        onClick = onRegenerate,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(ChatTestTags.CHAT_REGENERATE_BUTTON),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Regenerate reply",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamingProseRailWrapper(
    isStreaming: Boolean,
    railTag: String,
    content: @Composable () -> Unit,
) {
    val railAlpha by animateFloatAsState(
        targetValue = if (isStreaming) 0.45f else 0f,
        animationSpec = HyloMotion.effectsFast(),
        label = "streaming_prose_rail_alpha",
    )

    if (isStreaming || railAlpha > 0.02f) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .fillMaxHeight()
                    .clip(HyloShapeTokens.ExtraSmall)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = railAlpha))
                    .testTag(railTag),
            )
            Box(modifier = Modifier.weight(1f)) {
                content()
            }
        }
    } else {
        content()
    }
}

@Composable
private fun CollapsibleReasoningDisclosure(
    turnKey: String,
    reasoningText: String,
    isStreaming: Boolean,
) {
    var expanded by rememberSaveable(turnKey) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HyloMotion.spatialDefault(),
        label = "reasoning_chevron",
    )
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        shape = HyloShapeTokens.Medium,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    }
                    .padding(horizontal = 12.dp)
                    .testTag("${ChatTestTags.CHAT_REASONING_TOGGLE_PREFIX}$turnKey"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isStreaming) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(16.dp),
                        contentDescription = "Thinking",
                    )
                    Text(
                        text = "Thinking...",
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Thought process",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded && reasoningText.isNotBlank(),
                enter = expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeIn(animationSpec = HyloMotion.effectsFast()),
                exit = shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeOut(animationSpec = HyloMotion.effectsFast()),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(colorScheme.outlineVariant),
                    )
                    Text(
                        text = reasoningText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
        }
    }
}

@Composable
private fun GroupedToolCallsPill(
    group: AssistantTurnPart.ToolGroup,
) {
    var expanded by rememberSaveable(group.partId) { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HyloMotion.spatialFast(),
        label = "tool_group_chevron",
    )
    val colorScheme = MaterialTheme.colorScheme
    val isActive = group.runningCount > 0

    Surface(
        shape = HyloShapeTokens.Large,
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${ChatTestTags.CHAT_TOOL_GROUP_PREFIX}${group.partId}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isActive) {
                    val activeHeadline = if (group.runningCount > 1) {
                        "Running ${group.runningCount} tools"
                    } else {
                        "Running ${group.activeToolName}"
                    }
                    Text(
                        text = activeHeadline,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = HyloShapeTokens.ExtraSmall,
                        color = colorScheme.surfaceContainerHigh,
                    ) {
                        Text(
                            text = "${group.completedCount}/${group.tools.size}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                } else {
                    Icon(
                        imageVector = if (group.hasFailed) {
                            Icons.Rounded.Error
                        } else {
                            Icons.Rounded.CheckCircle
                        },
                        contentDescription = null,
                        tint = if (group.hasFailed) colorScheme.error else colorScheme.tertiary,
                        modifier = Modifier.size(18.dp),
                    )
                    val total = group.tools.size
                    Text(
                        text = "Used $total ${if (total == 1) "tool" else "tools"}",
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    val duration = group.totalDurationSeconds
                    if (duration != null) {
                        Text(
                            text = String.format(Locale.US, "%.1fs", duration),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevronRotation),
                )
            }

            // Strictly active-only wavy bar (`DIRECTION-wave2-chat.md` §2.E & Anti-Pattern #3)
            if (isActive) {
                HyloWavyProgressBar(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                        .testTag("${ChatTestTags.CHAT_TOOL_WAVY_BAR_PREFIX}${group.partId}"),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeIn(animationSpec = HyloMotion.effectsFast()),
                exit = shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeOut(animationSpec = HyloMotion.effectsFast()),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    group.tools.forEachIndexed { idx, tool ->
                        if (idx > 0) {
                            HorizontalDivider(
                                color = colorScheme.outlineVariant.copy(alpha = 0.35f),
                            )
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = tool.name,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    color = colorScheme.onSurface,
                                )
                                val badge = when (tool.status) {
                                    ToolExecutionStatus.GENERATING -> "generating"
                                    ToolExecutionStatus.RUNNING ->
                                        tool.progressPercent?.let { "$it%" } ?: "running"
                                    ToolExecutionStatus.COMPLETED ->
                                        tool.durationSeconds?.let { String.format(Locale.US, "%.1fs", it) } ?: "done"
                                    ToolExecutionStatus.FAILED -> "failed"
                                }
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    color = if (tool.status == ToolExecutionStatus.FAILED) {
                                        colorScheme.error
                                    } else {
                                        colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                            if (tool.argSummary.isNotBlank()) {
                                Text(
                                    text = tool.argSummary,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (!tool.outputPreview.isNullOrBlank()) {
                                Surface(
                                    shape = HyloShapeTokens.Small,
                                    color = colorScheme.surfaceContainerLowest,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = tool.outputPreview,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = HyloMonoFontFamily,
                                        ),
                                        color = colorScheme.onSurfaceVariant,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(8.dp),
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

private sealed interface ToolGroupChunk {
    data class Ping(val tool: ToolCallItem) : ToolGroupChunk
    data class Regular(val tools: List<ToolCallItem>) : ToolGroupChunk
}

private fun splitToolGroupChunks(tools: List<ToolCallItem>): List<ToolGroupChunk> {
    if (tools.none { it.isAgentPing }) {
        return listOf(ToolGroupChunk.Regular(tools))
    }
    val chunks = mutableListOf<ToolGroupChunk>()
    val regularRun = mutableListOf<ToolCallItem>()
    for (tool in tools) {
        if (tool.isAgentPing) {
            if (regularRun.isNotEmpty()) {
                chunks += ToolGroupChunk.Regular(regularRun.toList())
                regularRun.clear()
            }
            chunks += ToolGroupChunk.Ping(tool)
        } else {
            regularRun += tool
        }
    }
    if (regularRun.isNotEmpty()) {
        chunks += ToolGroupChunk.Regular(regularRun.toList())
    }
    return chunks
}

@Composable
internal fun AgentPingToolPill(
    tool: ToolCallItem,
    availableProfiles: List<AgentProfileEntity> = emptyList(),
) {
    val meta = tool.pingMeta ?: AgentPingToolMeta(
        targetProfile = "teammate",
        question = tool.argSummary,
    )
    val matchedProfile = availableProfiles.firstOrNull {
        it.profileName.equals(meta.targetProfile, ignoreCase = true)
    }
    val cleanHandle = matchedProfile?.profileName
        ?: meta.targetProfile.trim().removePrefix("@").ifBlank { "teammate" }
    val targetDisplayName = matchedProfile?.displayLabel()
        ?: AgentProfileEntity.formatDefaultProfileDisplayName(cleanHandle)
    val targetShapeId = AgentShapeId.fromIdOrDefault(
        matchedProfile?.shapeId ?: AgentIdentityDefaults.defaultShapeIdForProfile(cleanHandle),
    )
    val targetSeedColor = Color(
        matchedProfile?.seedColorArgb ?: AgentIdentityDefaults.defaultSeedArgbForProfile(cleanHandle),
    )

    var expanded by rememberSaveable("ping_${tool.id}") { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HyloMotion.spatialFast(),
        label = "agent_ping_chevron",
    )
    val colorScheme = MaterialTheme.colorScheme
    val isActive = tool.isRunning
    val isFailed = tool.status == ToolExecutionStatus.FAILED
    val borderColor = if (isFailed) {
        colorScheme.error.copy(alpha = 0.55f)
    } else {
        targetSeedColor.copy(alpha = 0.48f)
    }

    Surface(
        shape = HyloShapeTokens.Large,
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${ChatTestTags.CHAT_AGENT_PING_PILL_PREFIX}${tool.id}"),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AgentPolygonAvatar(
                    shapeId = targetShapeId,
                    contentDescription = null,
                    monogram = targetDisplayName.take(1).uppercase(),
                    active = isActive,
                    visualSize = 32.dp,
                    containerColor = targetSeedColor.copy(alpha = 0.24f),
                    contentColor = colorScheme.onSurface,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = when {
                                isActive -> "Asking $targetDisplayName…"
                                isFailed -> "Couldn't reach $targetDisplayName"
                                else -> "Asked $targetDisplayName"
                            },
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = if (isFailed) colorScheme.error else colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            shape = HyloShapeTokens.ExtraSmall,
                            color = targetSeedColor.copy(alpha = 0.18f),
                        ) {
                            Text(
                                text = "@$cleanHandle",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = HyloMonoFontFamily,
                                ),
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                        if (meta.readOnly) {
                            Surface(
                                shape = HyloShapeTokens.ExtraSmall,
                                color = colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    text = "Read-only",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                        }
                    }

                    val previewQuestion = meta.question.ifBlank { tool.argSummary }
                    if (previewQuestion.isNotBlank()) {
                        Text(
                            text = previewQuestion,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                            maxLines = if (expanded) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                val duration = tool.durationSeconds
                if (duration != null && !isActive) {
                    Text(
                        text = String.format(Locale.US, "%.1fs", duration),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = HyloMonoFontFamily,
                        ),
                        color = colorScheme.onSurfaceVariant,
                    )
                }

                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevronRotation),
                )
            }

            if (isActive) {
                HyloWavyProgressBar(
                    color = targetSeedColor,
                    trackColor = targetSeedColor.copy(alpha = 0.2f),
                    contentDescription = "Waiting for @$cleanHandle",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                        .testTag("${ChatTestTags.CHAT_TOOL_WAVY_BAR_PREFIX}${tool.id}"),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeIn(animationSpec = HyloMotion.effectsFast()),
                exit = shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                    fadeOut(animationSpec = HyloMotion.effectsFast()),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (meta.callChain.isNotEmpty()) {
                        Text(
                            text = "Chain: ${meta.callChain.joinToString(" → ") { "@${it.removePrefix("@")}" }}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!meta.contextSummary.isNullOrBlank()) {
                        Text(
                            text = "Context: ${meta.contextSummary}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                    val replyBody = tool.outputPreview?.takeIf { it.isNotBlank() }
                        ?: if (isActive) {
                            "Waiting for @$cleanHandle to reply…"
                        } else {
                            "No reply text returned."
                        }
                    Surface(
                        shape = HyloShapeTokens.Small,
                        color = colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = replyBody,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isFailed) colorScheme.error else colorScheme.onSurface,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactionDividerRow(
    item: TimelineItem.CompactionDivider,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("${ChatTestTags.CHAT_COMPACTION_DIVIDER_PREFIX}${item.itemKey}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = colorScheme.outlineVariant.copy(alpha = 0.6f),
        )
        Surface(
            shape = HyloShapeTokens.Full,
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
        ) {
            Text(
                text = "Context compacted",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = HyloMonoFontFamily,
                ),
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = colorScheme.outlineVariant.copy(alpha = 0.6f),
        )
    }
}

@Composable
private fun QueuedAdmissionsStrip(
    pendingAdmissions: List<CanonicalPendingAdmission>,
    queueHeld: Boolean,
    onSteerNow: (String) -> Unit,
    onRequestEdit: (CanonicalPendingAdmission) -> Unit,
    onResumeQueue: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val firstAdmission = pendingAdmissions.firstOrNull()

    Surface(
        shape = HyloShapeTokens.Large,
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.CHAT_QUEUED_STRIP),
    ) {
        // Header stacked above the actions: on a 320-360dp phone a single row starved the preview
        // whenever both a queued prompt and the held-queue control were present.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val label = if (queueHeld && pendingAdmissions.isEmpty()) {
                    "Queue paused"
                } else {
                    "Queued (${pendingAdmissions.size})"
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = colorScheme.primary,
                )
                if (firstAdmission != null && firstAdmission.text.isNotBlank()) {
                    Text(
                        text = firstAdmission.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (firstAdmission != null || queueHeld) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (firstAdmission != null) {
                        Surface(
                            onClick = { onSteerNow(firstAdmission.admissionId) },
                            shape = HyloShapeTokens.Full,
                            color = colorScheme.primaryContainer,
                            contentColor = colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(ChatTestTags.CHAT_QUEUED_STEER_NOW),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            ) {
                                Text(
                                    text = "Steer now",
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                )
                            }
                        }

                        IconButton(
                            onClick = { onRequestEdit(firstAdmission) },
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .testTag(ChatTestTags.CHAT_QUEUED_EDIT),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit queued prompt",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    if (queueHeld) {
                        Surface(
                            onClick = onResumeQueue,
                            shape = HyloShapeTokens.Full,
                            color = colorScheme.tertiaryContainer,
                            contentColor = colorScheme.onTertiaryContainer,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(ChatTestTags.CHAT_QUEUED_RESUME),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            ) {
                                Text(
                                    text = "Resume queue",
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


@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingComposerDock(
    uiState: ChatThreadUiState,
    backdropState: HyloBackdropState,
    dismissKeyboardOnSend: Boolean = true,
    onDraftChanged: (String) -> Unit,
    onLaunchPhotoPicker: () -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onSendPrompt: (queued: Boolean) -> Unit,
    onSteerTurn: () -> Unit,
    onStopTurn: () -> Unit,
    onRequestUndo: () -> Unit,
    onResumeHeldQueue: () -> Unit,
    onAttachPhotos: (List<Uri>) -> Unit = {},
) {
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var splitMenuExpanded by remember { mutableStateOf(false) }
    val composerFieldState = remember(uiState.activeSessionId) {
        TextFieldState(initialText = uiState.draftText)
    }
    var lastExternalDraft by remember(uiState.activeSessionId) {
        mutableStateOf(uiState.draftText)
    }
    val pendingEchoedDrafts = remember(uiState.activeSessionId) {
        ArrayDeque<String>()
    }
    val latestOnDraftChanged by rememberUpdatedState(onDraftChanged)
    val latestOnAttachPhotos by rememberUpdatedState(onAttachPhotos)
    LaunchedEffect(uiState.activeSessionId, uiState.draftText) {
        val echoIdx = pendingEchoedDrafts.indexOf(uiState.draftText)
        if (echoIdx >= 0) {
            repeat(echoIdx + 1) { pendingEchoedDrafts.removeFirst() }
            lastExternalDraft = uiState.draftText
            return@LaunchedEffect
        }
        lastExternalDraft = uiState.draftText
        if (composerFieldState.text.toString() != uiState.draftText) {
            pendingEchoedDrafts.clear()
            composerFieldState.setTextAndPlaceCursorAtEnd(uiState.draftText)
        }
    }
    LaunchedEffect(uiState.activeSessionId, composerFieldState) {
        snapshotFlow { composerFieldState.text.toString() }.collect { latest ->
            if (latest != lastExternalDraft || pendingEchoedDrafts.isNotEmpty()) {
                while (pendingEchoedDrafts.size >= 64) {
                    pendingEchoedDrafts.removeFirst()
                }
                pendingEchoedDrafts.addLast(latest)
            }
            latestOnDraftChanged(latest)
        }
    }

    val receiveContentListener = remember(context) {
        ReceiveContentListener { transferableContent ->
            if (!transferableContent.hasMediaType(MediaType.Image)) {
                return@ReceiveContentListener transferableContent
            }
            val acceptedUris = mutableListOf<Uri>()
            val remaining = transferableContent.consume { item ->
                val uri = item.uri
                if (uri != null && isSafeExternalImageUri(context, uri)) {
                    acceptedUris += uri
                    true
                } else {
                    false
                }
            }
            if (acceptedUris.isNotEmpty()) {
                latestOnAttachPhotos(acceptedUris)
            }
            remaining
        }
    }

    val dockHaptics = rememberHyloHaptics()
    val currentDraftText = composerFieldState.text.toString()
    val hasDraftContent = currentDraftText.isNotBlank() || uiState.hasReadyAttachments
    val splitMode = when {
        !uiState.isRunning -> HyloSplitSendMode.SEND
        currentDraftText.isBlank() -> HyloSplitSendMode.STOP
        else -> HyloSplitSendMode.STEER
    }
    val leadEnabled = when (splitMode) {
        HyloSplitSendMode.SEND -> hasDraftContent && !uiState.hasUploadingAttachment
        HyloSplitSendMode.STOP -> true
        HyloSplitSendMode.STEER -> currentDraftText.isNotBlank() && !uiState.hasUploadingAttachment
    }
    val syncDraftBeforeDispatch: () -> Unit = {
        val latest = composerFieldState.text.toString()
        if (latest != uiState.draftText) {
            onDraftChanged(latest)
        }
    }
    val maybeDismissKeyboard: () -> Unit = {
        if (dismissKeyboardOnSend) {
            keyboardController?.hide()
            focusManager.clearFocus(force = true)
        }
    }

    HyloFloatingComposerBar(
        modifier = Modifier.testTag(ChatTestTags.CHAT_COMPOSER_BAR),
        backdropState = backdropState,
        topContent = if (uiState.draftAttachments.isNotEmpty()) {
            {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, start = 8.dp, end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(
                        items = uiState.draftAttachments,
                        key = { it.localId },
                    ) { attachment ->
                        DraftAttachmentThumbnailPill(
                            attachment = attachment,
                            onRemove = { onRemoveAttachment(attachment.localId) },
                        )
                    }
                }
            }
        } else {
            null
        },
    ) {
        IconButton(
            onClick = onLaunchPhotoPicker,
            modifier = Modifier
                .defaultMinSize(
                    minWidth = HyloMotion.MinimumTouchTarget,
                    minHeight = HyloMotion.MinimumTouchTarget,
                )
                .testTag(ChatTestTags.CHAT_ATTACH_PHOTO_BUTTON),
        ) {
            Icon(
                imageVector = Icons.Rounded.AddPhotoAlternate,
                contentDescription = "Attach media or files",
                tint = colorScheme.onSurfaceVariant,
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 44.dp)
                .padding(vertical = 10.dp, horizontal = 4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (uiState.draftText.isEmpty()) {
                val placeholder = if (uiState.isRunning) {
                    "Steer or queue..."
                } else {
                    "Ask ${uiState.agentDisplayName}..."
                }
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            BasicTextField(
                state = composerFieldState,
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(colorScheme.primary),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Default,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .contentReceiver(receiveContentListener)
                    .semantics {
                        contentDescription = if (uiState.isRunning) {
                            "Steer or queue message for ${uiState.agentDisplayName}"
                        } else {
                            "Message ${uiState.agentDisplayName}"
                        }
                    }
                    .testTag(ChatTestTags.CHAT_COMPOSER_INPUT),
            )
        }

        // Dedicated Stop pill ONLY when isRunning && draftText.isNotBlank() (`DIRECTION-wave2-chat.md` §3.3)
        if (uiState.isRunning && uiState.draftText.isNotBlank()) {
            Box(
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .clip(CircleShape)
                    .clickable(role = Role.Button) {
                        dockHaptics(HyloHapticEvent.REJECT)
                        onStopTurn()
                    }
                    .semantics { contentDescription = "Stop turn" }
                    .testTag(ChatTestTags.CHAT_DEDICATED_STOP_BUTTON),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = HyloShapeTokens.Full,
                    color = colorScheme.errorContainer,
                    contentColor = colorScheme.onErrorContainer,
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        HyloSplitSendButton(
            mode = splitMode,
            enabled = leadEnabled,
            expanded = splitMenuExpanded,
            onLeadClick = {
                when (splitMode) {
                    HyloSplitSendMode.SEND -> {
                        syncDraftBeforeDispatch()
                        maybeDismissKeyboard()
                        onSendPrompt(false)
                    }
                    HyloSplitSendMode.STEER -> {
                        syncDraftBeforeDispatch()
                        maybeDismissKeyboard()
                        onSteerTurn()
                    }
                    HyloSplitSendMode.STOP -> onStopTurn()
                }
            },
            onExpandToggle = { splitMenuExpanded = it },
            modifier = Modifier.testTag(ChatTestTags.CHAT_SPLIT_SEND_BUTTON),
        ) {
            HyloSegmentedMenuItem(
                text = "Queue prompt",
                icon = Icons.Rounded.Queue,
                enabled = hasDraftContent && !uiState.hasUploadingAttachment,
                modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_QUEUE),
                onClick = {
                    splitMenuExpanded = false
                    syncDraftBeforeDispatch()
                    maybeDismissKeyboard()
                    onSendPrompt(true)
                },
            )

            HyloSegmentedMenuItem(
                text = "Steer mid-turn",
                icon = Icons.Rounded.Bolt,
                enabled = uiState.isRunning && currentDraftText.isNotBlank(),
                modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_STEER),
                onClick = {
                    splitMenuExpanded = false
                    syncDraftBeforeDispatch()
                    maybeDismissKeyboard()
                    onSteerTurn()
                },
            )

            if (uiState.isRunning) {
                HyloSegmentedMenuItem(
                    text = "Stop turn",
                    icon = Icons.Rounded.Stop,
                    modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_STOP),
                    onClick = {
                        splitMenuExpanded = false
                        onStopTurn()
                    },
                )
            }

            if (uiState.queueHeld == true) {
                HyloSegmentedMenuItem(
                    text = "Resume queue",
                    icon = Icons.Rounded.PlayArrow,
                    modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_RESUME_QUEUE),
                    onClick = {
                        splitMenuExpanded = false
                        onResumeHeldQueue()
                    },
                )
            }

            HyloSegmentedMenuItem(
                text = "Undo last turn",
                icon = Icons.AutoMirrored.Rounded.Undo,
                enabled = !uiState.isRunning && uiState.timeline.isNotEmpty(),
                modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_UNDO),
                onClick = {
                    splitMenuExpanded = false
                    onRequestUndo()
                },
            )
        }
    }
}

@Composable
private fun DraftAttachmentThumbnailPill(
    attachment: DraftImageAttachment,
    onRemove: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isPdf = attachment.mime.equals("application/pdf", ignoreCase = true) ||
        attachment.displayName.endsWith(".pdf", ignoreCase = true)
    Box(
        modifier = Modifier
            .then(
                if (attachment.isFileAttachment) {
                    Modifier
                        .widthIn(min = 136.dp, max = 196.dp)
                        .height(64.dp)
                } else {
                    Modifier.size(64.dp)
                },
            )
            .testTag("${ChatTestTags.CHAT_ATTACHMENT_PILL_PREFIX}${attachment.localId}"),
    ) {
        Surface(
            shape = HyloShapeTokens.Medium,
            color = colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, colorScheme.outlineVariant),
            modifier = Modifier
                .then(
                    if (attachment.isFileAttachment) {
                        Modifier
                            .widthIn(min = 128.dp, max = 188.dp)
                            .height(56.dp)
                    } else {
                        Modifier.size(56.dp)
                    },
                )
                .align(Alignment.BottomStart),
        ) {
            if (attachment.isFileAttachment) {
                Box(contentAlignment = Alignment.CenterStart) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 20.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = if (isPdf) Icons.Rounded.PictureAsPdf else Icons.Rounded.Description,
                            contentDescription = attachment.displayName,
                            tint = if (isPdf) colorScheme.error else colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = attachment.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sizeLabel = attachment.sizeBytes?.let(::formatAttachmentByteSize)
                            if (sizeLabel != null) {
                                Text(
                                    text = sizeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    if (attachment.isUploading) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colorScheme.scrim.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            HyloLoadingIndicator(
                                modifier = Modifier.size(20.dp),
                                color = colorScheme.inverseOnSurface,
                                contentDescription = "Uploading file",
                            )
                        }
                    }
                }
            } else {
                Box(contentAlignment = Alignment.Center) {
                    if (!attachment.previewUriString.isNullOrBlank()) {
                        AsyncImage(
                            model = attachment.previewUriString,
                            contentDescription = attachment.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = attachment.displayName,
                            tint = colorScheme.onSurfaceVariant,
                        )
                    }
                    if (attachment.isUploading) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(colorScheme.scrim.copy(alpha = 0.45f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            HyloLoadingIndicator(
                                modifier = Modifier.size(20.dp),
                                color = colorScheme.inverseOnSurface,
                                contentDescription = "Uploading image",
                            )
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .size(HyloMotion.MinimumTouchTarget)
                .align(Alignment.TopEnd)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onRemove)
                .semantics { contentDescription = "Remove ${attachment.displayName}" }
                .testTag("${ChatTestTags.CHAT_ATTACHMENT_REMOVE_PREFIX}${attachment.localId}"),
            contentAlignment = Alignment.TopEnd,
        ) {
            Surface(
                shape = CircleShape,
                color = colorScheme.inverseSurface,
                contentColor = colorScheme.inverseOnSurface,
                modifier = Modifier.size(22.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SlashAutocompleteCard(
    suggestions: List<SlashCompletionItem>,
    onSelectSuggestion: (SlashCompletionItem) -> Unit,
) {
    Surface(
        shape = HyloShapeTokens.Large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.CHAT_SLASH_AUTOCOMPLETE_LIST),
    ) {
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            suggestions.take(5).forEachIndexed { idx, item ->
                if (idx > 0) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .clickable(role = Role.Button) { onSelectSuggestion(item) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = item.display.ifBlank { item.text },
                        style = MaterialTheme.typography.labelLargeEmphasized.copy(
                            fontFamily = HyloMonoFontFamily,
                        ),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                    if (item.meta.isNotBlank()) {
                        Text(
                            text = item.meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextBreakdownSheet(
    usage: ContextUsageSummary,
    breakdown: SessionContextBreakdownResult?,
    isLoading: Boolean,
    isCompacting: Boolean,
    isRunning: Boolean,
    onCompactContext: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var showCompactConfirm by rememberSaveable { mutableStateOf(false) }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag(ChatTestTags.CHAT_CONTEXT_BREAKDOWN_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Context window",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            val used = breakdown?.contextUsed ?: usage.contextUsedTokens ?: usage.promptTokens
            val cap = breakdown?.contextMax?.takeIf { it > 0L } ?: usage.contextMaxTokens
            val pct = breakdown?.contextPercent ?: usage.resolvedPercent ?: 0
            Surface(
                shape = HyloShapeTokens.Large,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val activeModel = breakdown?.model?.takeIf { it.isNotBlank() } ?: usage.model
                    if (activeModel.isNotBlank()) {
                        Text(
                            text = activeModel,
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = if (cap != null && cap > 0L) {
                            "$used / $cap tokens ($pct%)"
                        } else {
                            "$used tokens used"
                        },
                        style = MaterialTheme.typography.titleSmallEmphasized.copy(fontFamily = HyloMonoFontFamily),
                    )
                    if (cap != null && cap > 0L) {
                        LinearProgressIndicator(
                            progress = { (pct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Text(
                        text = "Prompt: ${usage.promptTokens} · Completion: ${usage.completionTokens}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (isLoading && breakdown == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(28.dp),
                        contentDescription = "Loading context breakdown",
                    )
                }
            } else if (breakdown != null) {
                if (breakdown.categories.isNotEmpty()) {
                    Text(
                        text = "ALLOCATION BY CATEGORY",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (cat in breakdown.categories) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = cat.label.ifBlank { cat.id },
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = "${cat.tokens} tok",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (breakdown.contextFiles.isNotEmpty()) {
                    Text(
                        text = "CONTEXT FILES",
                        style = MaterialTheme.typography.labelSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (file in breakdown.contextFiles.take(12)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = file.label.ifBlank { file.path },
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "~${file.estTokens} tok",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = { showCompactConfirm = true },
                    enabled = !isRunning && !isCompacting,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CHAT_COMPACT_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Compress,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isCompacting) "Compacting..." else "Compact context")
                }
                OutlinedButton(
                    onClick = onDismiss,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Close")
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    if (showCompactConfirm) {
        AlertDialog(
            onDismissRequest = { showCompactConfirm = false },
            title = {
                Text(
                    text = "Compact conversation context?",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = "Earlier messages will be summarized into a handoff checkpoint to free context window space.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCompactConfirm = false
                        onCompactContext()
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Compact")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCompactConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun CheckpointsSheet(
    rollbackState: RollbackListResult?,
    isLoading: Boolean,
    isRestoring: Boolean,
    isRunning: Boolean,
    onRestoreCheckpoint: (hash: String, includeUserEdits: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var pendingRestoreHash by remember { mutableStateOf<String?>(null) }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag(ChatTestTags.CHAT_CHECKPOINTS_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Filesystem checkpoints",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                modifier = Modifier.semantics { heading() },
            )
            if (isLoading && rollbackState == null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(28.dp),
                        contentDescription = "Loading checkpoints",
                    )
                }
            } else if (rollbackState == null || !rollbackState.enabled) {
                Text(
                    text = "Checkpointing is not enabled for this workspace or session.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (rollbackState.checkpoints.isEmpty()) {
                Text(
                    text = "No checkpoints recorded in this session yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    rollbackState.checkpoints.forEachIndexed { idx, cp ->
                        SegmentedListItem(
                            onClick = { pendingRestoreHash = cp.hash },
                            enabled = !isRunning && !isRestoring,
                            shapes = ListItemDefaults.segmentedShapes(
                                index = idx,
                                count = rollbackState.checkpoints.size,
                            ),
                            colors = ListItemDefaults.segmentedColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            supportingContent = if (cp.timestamp.isNotBlank()) {
                                {
                                    Text(
                                        text = "${cp.hash.take(8)} · ${cp.timestamp}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                null
                            },
                            trailingContent = {
                                TextButton(
                                    onClick = { pendingRestoreHash = cp.hash },
                                    enabled = !isRunning && !isRestoring,
                                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                ) {
                                    Text("Restore")
                                }
                            },
                        ) {
                            Text(
                                text = cp.message.ifBlank { cp.hash.take(8) },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }

    val confirmHash = pendingRestoreHash
    if (confirmHash != null) {
        AlertDialog(
            onDismissRequest = { pendingRestoreHash = null },
            title = {
                Text(
                    text = "Restore checkpoint?",
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = "Working tree files will roll back to checkpoint ${confirmHash.take(8)} while preserving manual edits outside the turn.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestoreHash = null
                        onRestoreCheckpoint(confirmHash, false)
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRestoreHash = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
            },
        )
    }
}

@Composable
private fun EditQueuedAdmissionDialog(
    admission: CanonicalPendingAdmission,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by rememberSaveable(admission.admissionId) { mutableStateOf(admission.text) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Edit queued prompt",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                maxLines = 5,
                shape = HyloShapeTokens.Small,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHAT_QUEUED_EDIT_INPUT),
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(draft) },
                enabled = draft.trim().isNotEmpty(),
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHAT_QUEUED_EDIT_SAVE),
            ) {
                Text("Update", style = MaterialTheme.typography.labelLargeEmphasized)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun SessionModelPickerSheet(
    profileName: String,
    currentModel: String,
    activeProviderSlug: String,
    currentModelCapabilities: ModelCapabilities?,
    currentReasoningEffort: String,
    currentReasoningWire: String,
    availableReasoningEfforts: List<String>?,
    isSwitchingReasoning: Boolean,
    providers: List<ModelOptionProvider>,
    isLoading: Boolean,
    isSwitching: Boolean,
    onRefresh: () -> Unit,
    onSelectModel: (modelId: String, providerSlug: String?) -> Unit,
    onSelectReasoningEffort: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    val haptics = rememberHyloHaptics()
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var reasoningMenuExpanded by remember { mutableStateOf(false) }
    val query = searchQuery.trim()
    val normalizedCurrentModel = currentModel.trim()

    val filteredProviders = remember(providers, query) {
        providers.mapNotNull { provider ->
            val orderedModels = buildList {
                provider.featuredModels.orEmpty().forEach { m ->
                    if (m.isNotBlank() && m !in this) add(m)
                }
                provider.models.forEach { m ->
                    if (m.isNotBlank() && m !in this) add(m)
                }
            }
            val matches = if (query.isEmpty()) {
                orderedModels.take(40)
            } else {
                orderedModels.filter { modelId ->
                    modelId.contains(query, ignoreCase = true) ||
                        provider.name.contains(query, ignoreCase = true) ||
                        provider.slug.contains(query, ignoreCase = true)
                }
            }
            if (matches.isEmpty()) null else provider to matches
        }
    }

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.testTag(ChatTestTags.CHAT_MODEL_PICKER_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Model for this chat",
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = "Applies to this chat only. New chats start with @$profileName's default model.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }

            val isAdjustable = availableReasoningEfforts != null && currentModelCapabilities?.reasoning != false
            val normalizedCurrent = ReasoningEffortLadder.normalizeForDisplay(currentReasoningEffort)
            val wireLabel = ReasoningEffortLadder.normalizeForDisplay(currentReasoningWire)
            val isPinned = isAdjustable && normalizedCurrent.isNotEmpty()
            val isWireClamped = isAdjustable &&
                normalizedCurrent.isNotEmpty() &&
                wireLabel.isNotEmpty() &&
                normalizedCurrent != wireLabel
            val reasoningChevronRotation by animateFloatAsState(
                targetValue = if (reasoningMenuExpanded && isAdjustable) 180f else 0f,
                animationSpec = HyloMotion.spatialDefault(),
                label = "reasoning_picker_chevron",
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ChatTestTags.CHAT_REASONING_SECTION),
            ) {
                Surface(
                    shape = HyloShapeTokens.Large,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(HyloShapeTokens.Large)
                        .clickable(
                            enabled = isAdjustable && !isSwitchingReasoning,
                            role = Role.DropdownList,
                            onClick = { reasoningMenuExpanded = true },
                        )
                        .defaultMinSize(minHeight = 56.dp)
                        .testTag(ChatTestTags.CHAT_REASONING_PICKER_BUTTON),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isPinned) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            contentColor = if (isPinned) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Psychology,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "Thinking level",
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when {
                                    !isAdjustable -> "Unavailable for ${currentModel.substringAfterLast('/').ifBlank { "this model" }}"
                                    isWireClamped -> "Sends ${ReasoningEffortLadder.shortLabel(wireLabel)}"
                                    normalizedCurrent.isEmpty() -> "Uses @$profileName default"
                                    else -> "Pinned for this chat"
                                },
                                style = if (isWireClamped) {
                                    MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily)
                                } else {
                                    MaterialTheme.typography.bodySmall
                                },
                                color = if (isWireClamped) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Surface(
                            shape = HyloShapeTokens.Full,
                            color = if (isPinned) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            },
                            contentColor = if (isPinned) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                when {
                                    isSwitchingReasoning -> Text(
                                        text = "Saving…",
                                        style = MaterialTheme.typography.labelMediumEmphasized,
                                    )
                                    !isAdjustable -> Text(
                                        text = "Unavailable",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                    else -> {
                                        Text(
                                            text = ReasoningEffortLadder.shortLabel(normalizedCurrent),
                                            style = MaterialTheme.typography.labelLargeEmphasized,
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.ExpandMore,
                                            contentDescription = "Select thinking level",
                                            modifier = Modifier
                                                .size(18.dp)
                                                .graphicsLayer { rotationZ = reasoningChevronRotation },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (reasoningMenuExpanded && isAdjustable) {
                    Dialog(onDismissRequest = { reasoningMenuExpanded = false }) {
                        Surface(
                            shape = HyloShapeTokens.ExtraLarge,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            tonalElevation = 6.dp,
                            border = BorderStroke(
                                width = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 320.dp),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 18.dp, bottom = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Thinking level",
                                    style = MaterialTheme.typography.titleLargeEmphasized,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 20.dp),
                                )
                                Text(
                                    text = "@$profileName · Applies to this chat",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                                )
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.padding(top = 6.dp),
                                )
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 360.dp),
                                ) {
                                    item(key = "reasoning_default") {
                                        ReasoningOptionDialogRow(
                                            label = "Default",
                                            selected = normalizedCurrent.isEmpty(),
                                            onClick = {
                                                haptics(HyloHapticEvent.TICK)
                                                reasoningMenuExpanded = false
                                                onSelectReasoningEffort(null)
                                            },
                                            modifier = Modifier.testTag("${ChatTestTags.CHAT_REASONING_CHIP_PREFIX}default"),
                                        )
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                        )
                                    }
                                    items(
                                        items = availableReasoningEfforts,
                                        key = { "reasoning_$it" },
                                    ) { level ->
                                        ReasoningOptionDialogRow(
                                            label = ReasoningEffortLadder.shortLabel(level),
                                            selected = normalizedCurrent == level,
                                            onClick = {
                                                haptics(HyloHapticEvent.TICK)
                                                reasoningMenuExpanded = false
                                                onSelectReasoningEffort(level)
                                            },
                                            modifier = Modifier.testTag("${ChatTestTags.CHAT_REASONING_CHIP_PREFIX}$level"),
                                        )
                                    }
                                }
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 2.dp),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    TextButton(
                                        onClick = { reasoningMenuExpanded = false },
                                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                                    ) {
                                        Text("Cancel")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search models or providers") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(
                            onClick = { searchQuery = "" },
                            modifier = Modifier.defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            ),
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear model search")
                        }
                    }
                } else {
                    null
                },
                singleLine = true,
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(ChatTestTags.CHAT_MODEL_PICKER_SEARCH),
            )

            if (isLoading && filteredProviders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(32.dp),
                        contentDescription = "Loading available models",
                    )
                }
            } else if (filteredProviders.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = if (query.isNotEmpty()) {
                            "No models matching \"$query\"."
                        } else {
                            "No models available from gateway."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    OutlinedButton(
                        onClick = onRefresh,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text("Refresh models")
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    for ((provider, models) in filteredProviders) {
                        item(key = "provider_hdr_${provider.slug}") {
                            Row(
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = provider.name.ifBlank { provider.slug }.uppercase(Locale.US),
                                    style = MaterialTheme.typography.labelSmallEmphasized,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (provider.slug.equals("nous", ignoreCase = true)) {
                                    Surface(
                                        shape = HyloShapeTokens.ExtraSmall,
                                        color = if (provider.authenticated == true) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.secondaryContainer
                                        },
                                        contentColor = if (provider.authenticated == true) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        },
                                    ) {
                                        Text(
                                            text = if (provider.authenticated == true) {
                                                "Subscription · Active"
                                            } else {
                                                "Subscription"
                                            },
                                            style = MaterialTheme.typography.labelSmallEmphasized,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                            }
                        }
                        item(key = "provider_group_${provider.slug}") {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                models.forEachIndexed { index, modelId ->
                                    val matchesModel = normalizedCurrentModel.equals(modelId, ignoreCase = true) ||
                                        normalizedCurrentModel.equals("${provider.slug}/$modelId", ignoreCase = true)
                                    val isSelected = matchesModel && (
                                        activeProviderSlug.isBlank() ||
                                            activeProviderSlug.equals(provider.slug, ignoreCase = true)
                                        )
                                    SegmentedListItem(
                                        selected = isSelected,
                                        enabled = !isSwitching,
                                        onClick = {
                                            haptics(HyloHapticEvent.TICK)
                                            onSelectModel(
                                                modelId,
                                                provider.slug.takeIf { it.isNotBlank() },
                                            )
                                        },
                                        shapes = ListItemDefaults.segmentedShapes(
                                            index = index,
                                            count = models.size,
                                        ),
                                        colors = ListItemDefaults.segmentedColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                            selectedTrailingContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        ),
                                        trailingContent = if (isSelected) {
                                            {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = "Selected model",
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                            .testTag("${ChatTestTags.CHAT_MODEL_OPTION_PREFIX}${provider.slug}_$modelId"),
                                        content = {
                                            Text(
                                                text = modelId,
                                                style = if (isSelected) {
                                                    MaterialTheme.typography.labelLargeEmphasized
                                                } else {
                                                    MaterialTheme.typography.bodyMedium
                                                }.copy(fontFamily = HyloMonoFontFamily),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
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

@Composable
private fun ReasoningOptionDialogRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier.background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = if (selected) {
                MaterialTheme.typography.titleSmallEmphasized
            } else {
                MaterialTheme.typography.bodyLarge
            },
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurface
            },
        )
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ChatAttachOptionsSheet(
    onTakePhoto: () -> Unit,
    onPickPhotos: () -> Unit,
    onPickFiles: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
    )
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag(ChatTestTags.CHAT_ATTACH_SHEET),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Attach to message",
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            HyloSegmentedCardGroup {
                HyloSegmentedCardItem {
                    ChatAttachOptionRow(
                        icon = Icons.Rounded.CameraAlt,
                        title = "Take photo",
                        subtitle = "Capture an image with the camera",
                        onClick = onTakePhoto,
                        modifier = Modifier.testTag(ChatTestTags.CHAT_ATTACH_TAKE_PHOTO),
                    )
                }
                HyloSegmentedCardItem {
                    ChatAttachOptionRow(
                        icon = Icons.Rounded.PhotoLibrary,
                        title = "Photo library",
                        subtitle = "Choose up to 4 images from your gallery",
                        onClick = onPickPhotos,
                        modifier = Modifier.testTag(ChatTestTags.CHAT_ATTACH_PHOTO_LIBRARY),
                    )
                }
                HyloSegmentedCardItem {
                    ChatAttachOptionRow(
                        icon = Icons.Rounded.AttachFile,
                        title = "Files & PDFs",
                        subtitle = "Attach documents, code, or PDFs up to 16 MiB",
                        onClick = onPickFiles,
                        modifier = Modifier.testTag(ChatTestTags.CHAT_ATTACH_FILES),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatAttachOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RoutineDeliveriesHeaderStrip(
    deliveries: List<InboxItem>,
    unreadCount: Int,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenDelivery: (InboxItem) -> Unit,
    onMarkAllRead: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberHyloHaptics()
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HyloMotion.spatialFast(),
        label = "routine_deliveries_chevron",
    )
    val summaryLabel = if (unreadCount > 0) {
        "Routine deliveries · $unreadCount unread"
    } else {
        "Routine deliveries (${deliveries.size})"
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .testTag(ChatTestTags.CHAT_ROUTINE_DELIVERIES_STRIP),
    ) {
        Surface(
            shape = HyloShapeTokens.Large,
            color = if (unreadCount > 0) {
                colorScheme.secondaryContainer.copy(alpha = 0.78f)
            } else {
                colorScheme.surfaceContainerHigh.copy(alpha = 0.78f)
            },
            contentColor = if (unreadCount > 0) {
                colorScheme.onSecondaryContainer
            } else {
                colorScheme.onSurface
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .clickable(role = Role.Button) {
                            haptics(HyloHapticEvent.TICK)
                            onToggleExpanded()
                        }
                        .semantics {
                            stateDescription = if (expanded) "Expanded" else "Collapsed"
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = summaryLabel,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (unreadCount > 0 && expanded) {
                        TextButton(
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                onMarkAllRead()
                            },
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(ChatTestTags.CHAT_ROUTINE_DELIVERIES_MARK_ALL_READ),
                        ) {
                            Text(
                                text = "Mark all read",
                                style = MaterialTheme.typography.labelMediumEmphasized,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(chevronRotation),
                    )
                }

                AnimatedVisibility(
                    visible = expanded,
                    enter = expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                        fadeIn(animationSpec = HyloMotion.effectsFast()),
                    exit = shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                        fadeOut(animationSpec = HyloMotion.effectsFast()),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        deliveries.take(5).forEach { item ->
                            val titleText = item.jobName.ifBlank { item.jobId.ifBlank { "Scheduled routine" } }
                            Surface(
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    onOpenDelivery(item)
                                },
                                shape = HyloShapeTokens.Medium,
                                color = colorScheme.surface.copy(alpha = 0.86f),
                                contentColor = colorScheme.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag("${ChatTestTags.CHAT_ROUTINE_DELIVERY_ITEM_PREFIX}${item.sessionId}"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (item.unread) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(colorScheme.primary),
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = titleText,
                                            style = if (item.unread) {
                                                MaterialTheme.typography.labelLargeEmphasized
                                            } else {
                                                MaterialTheme.typography.labelLarge
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (item.preview.isNotBlank()) {
                                            Text(
                                                text = item.preview.trim(),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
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

@Composable
private fun RoutineDeliveryPreviewSheet(
    item: InboxItem,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .testTag(ChatTestTags.CHAT_ROUTINE_PREVIEW_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = item.jobName.ifBlank { "Routine output" },
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Surface(
                shape = HyloShapeTokens.Medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                contentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                SelectionContainer {
                    Text(
                        text = item.preview.ifBlank { "No output text recorded for this run." },
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                FilledTonalButton(
                    onClick = onDismiss,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Close", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun BufferingReplyPill() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .testTag(ChatTestTags.CHAT_BUFFERING_REPLY_PILL),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HyloLoadingIndicator(
            modifier = Modifier.size(16.dp),
            contentDescription = "Writing reply",
        )
        Text(
            text = "Writing reply...",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FoldedTurnActivityRow(
    turnKey: String,
    reasoningText: String,
    toolGroups: List<AssistantTurnPart.ToolGroup>,
) {
    var expanded by rememberSaveable("folded_$turnKey") { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HyloMotion.spatialFast(),
        label = "folded_turn_chevron",
    )
    val colorScheme = MaterialTheme.colorScheme
    val hasReasoning = reasoningText.isNotBlank()
    val totalTools = remember(toolGroups) { toolGroups.sumOf { it.tools.size } }
    val summaryLabel = when {
        hasReasoning && totalTools > 0 ->
            "Thought · Used $totalTools ${if (totalTools == 1) "tool" else "tools"}"
        totalTools > 0 ->
            "Used $totalTools ${if (totalTools == 1) "tool" else "tools"}"
        else -> "Thought process"
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            shape = HyloShapeTokens.Medium,
            color = colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        stateDescription = if (expanded) "Expanded" else "Collapsed"
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag("${ChatTestTags.CHAT_FOLDED_TURN_PREFIX}$turnKey"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = colorScheme.tertiary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = summaryLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(chevronRotation),
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(animationSpec = HyloMotion.spatialDefault()) +
                fadeIn(animationSpec = HyloMotion.effectsFast()),
            exit = shrinkVertically(animationSpec = HyloMotion.spatialDefault()) +
                fadeOut(animationSpec = HyloMotion.effectsFast()),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (hasReasoning) {
                    CollapsibleReasoningDisclosure(
                        turnKey = "${turnKey}_folded",
                        reasoningText = reasoningText,
                        isStreaming = false,
                    )
                }
                for (group in toolGroups) {
                    GroupedToolCallsPill(group = group)
                }
            }
        }
    }
}

@Composable
private fun MemoryUpdateNoteRow(
    note: String,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = HyloShapeTokens.Full,
        color = colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Psychology,
                contentDescription = null,
                tint = colorScheme.tertiary,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = note,
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ChatDisplaySettingsSheet(
    effective: EffectiveChatDisplaySettings,
    overrides: ChatDisplayOverrides,
    onUpdateOverrides: (ChatDisplayOverrides) -> Unit,
    onResetDefaults: () -> Unit,
    onDismiss: () -> Unit,
) {
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag(ChatTestTags.CHAT_DISPLAY_SETTINGS_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Chat display",
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Text(
                text = "Changes apply only to this chat. Global defaults live in Host → Config → Chat.",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )

            HyloSegmentedCardGroup {
                HyloSegmentedCardItem {
                    ChatDisplaySwitchRow(
                        title = "Tool calls",
                        subtitle = "Show the tools Hermes uses between messages.",
                        checked = effective.showToolCalls,
                        onCheckedChange = { next ->
                            haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                            onUpdateOverrides(overrides.copy(showToolCalls = next))
                        },
                        testTag = ChatTestTags.CHAT_DISPLAY_TOGGLE_TOOLS,
                    )
                }
                HyloSegmentedCardItem {
                    ChatDisplaySwitchRow(
                        title = "Thinking",
                        subtitle = "Show the model's reasoning before it answers.",
                        checked = effective.showThinking,
                        onCheckedChange = { next ->
                            haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                            onUpdateOverrides(overrides.copy(showThinking = next))
                        },
                        testTag = ChatTestTags.CHAT_DISPLAY_TOGGLE_THINKING,
                    )
                }
                HyloSegmentedCardItem {
                    ChatDisplaySwitchRow(
                        title = "Fold finished turns",
                        subtitle = "Collapse tool calls and thinking into one row once answered.",
                        checked = effective.foldFinishedTurns,
                        onCheckedChange = { next ->
                            haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                            onUpdateOverrides(overrides.copy(foldFinishedTurns = next))
                        },
                        testTag = ChatTestTags.CHAT_DISPLAY_TOGGLE_FOLD,
                    )
                }
                HyloSegmentedCardItem {
                    ChatDisplaySwitchRow(
                        title = "Link previews",
                        subtitle = "Show rich preview cards for links in messages.",
                        checked = effective.showLinkPreviews,
                        onCheckedChange = { next ->
                            haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                            onUpdateOverrides(overrides.copy(showLinkPreviews = next))
                        },
                        testTag = ChatTestTags.CHAT_DISPLAY_TOGGLE_LINKS,
                    )
                }
                HyloSegmentedCardItem {
                    ChatDisplaySwitchRow(
                        title = "Memory updates",
                        subtitle = "Show a note when Hermes updates memory or skills after a turn.",
                        checked = effective.showMemoryUpdates,
                        onCheckedChange = { next ->
                            haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                            onUpdateOverrides(overrides.copy(showMemoryUpdates = next))
                        },
                        testTag = ChatTestTags.CHAT_DISPLAY_TOGGLE_MEMORY,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                TextButton(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        onResetDefaults()
                    },
                    enabled = effective.hasCustomOverrides,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(ChatTestTags.CHAT_DISPLAY_RESET_DEFAULTS),
                ) {
                    Text("Reset to defaults")
                }

                FilledTonalButton(
                    onClick = onDismiss,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Done", style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
    }
}

@Composable
private fun ChatDisplaySwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmallEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
        )
    }
}

private const val BROWSER_HANDOFF_AUTO_OPEN_GRACE_MS: Long = 15_000L
