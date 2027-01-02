@file:OptIn(
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class,
    ExperimentalMaterial3Api::class,
)

package app.pixelmark.hylo.ui.chat

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.content.MediaType
import androidx.compose.foundation.content.ReceiveContentListener
import androidx.compose.foundation.content.consume
import androidx.compose.foundation.content.contentReceiver
import androidx.compose.foundation.content.hasMediaType
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallSplit
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Queue
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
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
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import app.pixelmark.hylo.ui.common.HubNoticeBanner
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.toClipEntry
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.pixelmark.hylo.R
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.PendingSubmissionEntity
import app.pixelmark.hylo.core.database.prefs.ChatDisplayOverrides
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.core.database.prefs.EffectiveChatDisplaySettings
import app.pixelmark.hylo.core.database.prefs.SavedRoutineTemplate
import app.pixelmark.hylo.core.designsystem.color.HyloPaletteEngine
import app.pixelmark.hylo.core.designsystem.color.HyloSemanticColors
import app.pixelmark.hylo.core.designsystem.color.LocalHyloSemanticColors
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.ui.common.LocalUserProfile
import app.pixelmark.hylo.ui.common.UserProfileAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonBadge
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloBackdropState
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListDefaults
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedListGroup
import app.pixelmark.hylo.core.designsystem.component.hyloSegmentedListItem
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedDropdownMenu
import app.pixelmark.hylo.core.designsystem.component.HyloSegmentedMenuItem
import app.pixelmark.hylo.core.designsystem.component.HyloWavyProgressBar
import app.pixelmark.hylo.core.designsystem.component.hyloBackdropSource
import app.pixelmark.hylo.core.designsystem.component.hyloFrostedGlass
import app.pixelmark.hylo.core.designsystem.component.rememberHyloBackdropState
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.LocalHyloCalmerMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.genui.parser.GenUiDirectiveParser
import app.pixelmark.hylo.core.genui.parser.MessageSegment
import app.pixelmark.hylo.core.genui.safety.GenUiSafetyFilter
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.genui.ui.GenUiBoardHost
import app.pixelmark.hylo.core.genui.ui.GenUiStreamingPlaceholderCard
import app.pixelmark.hylo.core.network.BrowserStreamClientFactory
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.network.PendingServerRequest
import app.pixelmark.hylo.core.protocol.ApprovalResult
import app.pixelmark.hylo.core.protocol.BrowserHandoffRequestParams
import app.pixelmark.hylo.core.protocol.BrowserHandoffResult
import app.pixelmark.hylo.core.protocol.CanonicalPendingAdmission
import app.pixelmark.hylo.core.protocol.ClarifyResult
import app.pixelmark.hylo.core.protocol.ConnectionAnswer
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.core.protocol.RollbackDiffResult
import app.pixelmark.hylo.core.protocol.RollbackListResult
import app.pixelmark.hylo.core.protocol.ServerRequestPayload
import app.pixelmark.hylo.core.protocol.SessionContextBreakdownResult
import app.pixelmark.hylo.core.protocol.SlashCompletionItem
import app.pixelmark.hylo.core.protocol.SubagentSnapshot
import app.pixelmark.hylo.core.protocol.SubagentTailResult
import app.pixelmark.hylo.core.protocol.ValueResult
import app.pixelmark.hylo.system.intent.isSafeExternalImageUri
import app.pixelmark.hylo.system.notifications.HyloLiveUpdateManager
import app.pixelmark.hylo.core.database.prefs.QuickPhrase
import app.pixelmark.hylo.core.database.prefs.StarredMessageRecord
import app.pixelmark.hylo.ui.chat.voice.DictationEngine
import app.pixelmark.hylo.ui.chat.voice.HyloLocalTtsController
import app.pixelmark.hylo.ui.chat.voice.HyloVoiceInputController
import app.pixelmark.hylo.ui.chat.voice.LocalHyloTtsEngine
import app.pixelmark.hylo.ui.chat.voice.TtsEngine
import app.pixelmark.hylo.ui.chat.voice.TtsUiState
import app.pixelmark.hylo.ui.chat.voice.VoiceDictationBar
import app.pixelmark.hylo.ui.chat.voice.VoiceMicTriggerButton
import app.pixelmark.hylo.ui.routines.SaveTaskAsRoutineSheet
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
    onRetryLoadTranscript: () -> Unit = {},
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
    onDeclineUnsupportedRequest: (String) -> Unit = {},
    onLoadModelOptions: () -> Unit = {},
    onRefreshModelOptions: () -> Unit = {},
    onSelectSessionModel: (modelId: String, providerSlug: String?) -> Unit = { _, _ -> },
    onSelectSessionModelImmediate: (modelId: String, providerSlug: String?) -> Unit = { _, _ -> },
    onTryFallbackModel: () -> Boolean = { false },
    onClearPendingDeferredSwitch: () -> Unit = {},
    onSelectReasoningEffort: (String?) -> Unit = {},
    starredModels: List<String> = emptyList(),
    onToggleStarModel: (String) -> Unit = {},
    onLoadSubagentTail: (suspend (String) -> SubagentTailResult?)? = null,
    onStopSubagent: ((String) -> Unit)? = null,
    onSteerSubagent: ((String, String) -> Unit)? = null,
    onOpenChildSession: ((String, String) -> Unit)? = null,
    onLoadFullToolOutput: ((ToolCallItem) -> Unit)? = null,
    onApplySlashSuggestion: (SlashCompletionItem) -> Unit = {},
    onRewindToUserMessage: (rowId: Long, prefillText: String?) -> Unit = { _, _ -> },
    onRegenerateLastTurn: () -> Unit = {},
    onLoadContextBreakdown: () -> Unit = {},
    onCompactContext: (String?) -> Unit = {},
    onBranchSession: () -> Unit = {},
    onBranchFromMessage: ((rowId: Long, promptText: String) -> Unit)? = null,
    onLoadCheckpoints: () -> Unit = {},
    onLoadCheckpointDiff: (suspend (String) -> RollbackDiffResult?)? = null,
    onRestoreCheckpoint: (hash: String, includeUserEdits: Boolean) -> Unit = { _, _ -> },
    onExportMarkdown: () -> Unit = {},
    onConsumeExportedMarkdown: () -> Unit = {},
    onDismissStatusNotice: () -> Unit = {},
    onReconnect: () -> Unit = {},
    onSignInAgain: () -> Unit = {},
    onConfirmExpensiveModelSwitch: () -> Unit = {},
    onDismissExpensiveModelSwitch: () -> Unit = {},
    onAttachCameraPhoto: (File) -> Unit = {},
    onAttachFiles: (List<Uri>) -> Unit = {},
    onOpenRoutineDeliverySession: (sessionId: String, title: String) -> Unit = { _, _ -> },
    onMarkRoutineDeliveryRead: (sessionId: String) -> Unit = {},
    onMarkAllRoutineDeliveriesRead: () -> Unit = {},
    onRespondBrowserHandoff: (String, BrowserHandoffResult) -> Unit = { _, _ -> },
    onRespondConnection: (String, ConnectionAnswer) -> Unit = { _, _ -> },
    onWakeConnection: (String) -> Unit = {},
    browserStreamClientFactory: BrowserStreamClientFactory? = null,
    pinnedBoards: PinnedBoardsChatBindings? = null,
    onConsumeBrowserHandoffAutoOpen: () -> Unit = {},
    linkPreviewsEnabled: Boolean = true,
    chatStyle: ChatStyle = ChatStyle.STANDARD,
    dismissKeyboardOnSend: Boolean = true,
    showWorkspaceLocationInHeader: Boolean = true,
    streamReplies: Boolean = true,
    showConversationMinimap: Boolean = true,
    displaySettings: EffectiveChatDisplaySettings? = null,
    currentDisplayOverrides: ChatDisplayOverrides = ChatDisplayOverrides(),
    onUpdateDisplayOverrides: (ChatDisplayOverrides) -> Unit = {},
    onResetDisplayOverrides: () -> Unit = {},
    onFlushDraft: () -> Unit = {},
    canOpenAsBubble: Boolean = false,
    onOpenAsBubble: () -> Boolean = { false },
    canSaveAsRoutine: Boolean = false,
    onSaveTaskAsTemplate: (SavedRoutineTemplate) -> Unit = {},
    onScheduleTaskAsCron: (name: String, prompt: String, profileName: String) -> Unit = { _, _, _ -> },
    ttsSpeechRate: Float = 1.0f,
    ttsVoiceName: String? = null,
    ttsAutoStopOnDictation: Boolean = true,
    ttsEngineOverride: TtsEngine? = null,
    dictationEngineOverride: DictationEngine? = null,
    onApplyQuickPhrase: (QuickPhrase) -> Unit = {},
    onClearArmedInstruction: () -> Unit = {},
    onSaveQuickPhrase: (QuickPhrase) -> Unit = {},
    onDeleteQuickPhrase: (String) -> Unit = {},
    onTogglePinQuickPhrase: (String) -> Unit = {},
    onMoveQuickPhrase: (id: String, moveUp: Boolean) -> Unit = { _, _ -> },
    onToggleStarMessage: (String) -> Unit = {},
    onUnstarMessage: (StarredMessageRecord) -> Unit = {},
    onConsumePendingScrollTarget: () -> Unit = {},
    onOpenFindBar: () -> Unit = {},
    onCloseFindBar: () -> Unit = {},
    onFindQueryChanged: (String) -> Unit = {},
    onPreviousFindMatch: () -> Unit = {},
    onNextFindMatch: () -> Unit = {},
    connectionBannerContent: (@Composable () -> Unit)? = null,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnFlushDraft by rememberUpdatedState(onFlushDraft)
    val latestConnectionOps by rememberUpdatedState(uiState.inlineConnectionOperations)
    val latestOnWakeConnection by rememberUpdatedState(onWakeConnection)
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val localAppTts = LocalHyloTtsEngine.current
    val ownsLocalTts = ttsEngineOverride == null && localAppTts == null
    val ttsEngine = remember(ttsEngineOverride, localAppTts, context) {
        ttsEngineOverride ?: localAppTts ?: HyloLocalTtsController(context)
    }
    val latestAutoStopOnDictation by rememberUpdatedState(ttsAutoStopOnDictation)
    val latestTtsEngine by rememberUpdatedState(ttsEngine)
    val dictationEngine = remember(dictationEngineOverride, context) {
        dictationEngineOverride ?: HyloVoiceInputController(context) {
            if (latestAutoStopOnDictation) latestTtsEngine.stop()
        }
    }
    val ttsState by ttsEngine.state.collectAsStateWithLifecycle()
    val dictationState by dictationEngine.state.collectAsStateWithLifecycle()
    var pendingLockedDictation by remember { mutableStateOf(false) }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            dictationEngine.startListening(locked = pendingLockedDictation)
        } else {
            coroutineScope.launch {
                snackbarHostState.showSnackbar(
                    message = "Microphone permission is needed for voice dictation",
                    duration = SnackbarDuration.Short,
                )
            }
        }
        pendingLockedDictation = false
    }
    val startDictation: (Boolean) -> Unit = { locked ->
        if (latestAutoStopOnDictation) latestTtsEngine.stop()
        val hasPermission = dictationEngineOverride != null ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            dictationEngine.startListening(locked = locked)
        } else {
            pendingLockedDictation = locked
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
    DisposableEffect(lifecycleOwner, ttsEngine, dictationEngine, ttsEngineOverride, localAppTts, dictationEngineOverride) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                latestConnectionOps
                    .filter { op ->
                        op.targets.any { !it.connectUrl.isNullOrBlank() || it.state == "initiated" }
                    }
                    .forEach { op -> latestOnWakeConnection(op.opId) }
            }
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                latestOnFlushDraft()
            }
            if (event == Lifecycle.Event.ON_STOP) {
                if (dictationEngine.state.value.isListening) {
                    dictationEngine.pause()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (ownsLocalTts) ttsEngine.release()
            if (dictationEngineOverride == null) dictationEngine.release()
        }
    }
    val effectiveDisplay = displaySettings ?: EffectiveChatDisplaySettings(
        showLinkPreviews = linkPreviewsEnabled,
    )
    val sessionEpochTracker = rememberSaveable(saver = SessionEpochTracker.Saver) {
        SessionEpochTracker(
            scope = "${uiState.machineId}::${uiState.profileName}",
            activeId = uiState.activeSessionId,
            storedId = uiState.storedSessionId,
            epoch = 0,
        )
    }
    val sessionScrollEpoch = sessionEpochTracker.resolveEpoch(
        scope = "${uiState.machineId}::${uiState.profileName}",
        activeId = uiState.activeSessionId,
        storedId = uiState.storedSessionId,
    )
    val headerOffset = if (uiState.canLoadOlderTranscript) 1 else 0
    val totalTimelineCount = headerOffset + uiState.timeline.size + uiState.pendingOutbox.size
    val tailItemKey = uiState.pendingOutbox.lastOrNull()?.let { "outbox_${it.submissionId}" }
        ?: uiState.timeline.lastOrNull()?.itemKey

    val listState = key(sessionScrollEpoch) {
        rememberLazyListState(
            initialFirstVisibleItemIndex = if (!uiState.isLoadingTranscript && totalTimelineCount > 0) {
                (totalTimelineCount - 1).coerceAtLeast(0)
            } else {
                0
            },
        )
    }
    val clipboard = LocalClipboard.current
    val density = LocalDensity.current

    var showRenameDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteDialog by rememberSaveable { mutableStateOf(false) }
    var showUndoConfirmDialog by rememberSaveable { mutableStateOf(false) }
    var pendingRewindConfirmation by remember(uiState.activeSessionId) {
        mutableStateOf<PendingRewindConfirmation?>(null)
    }
    var showUsageSheet by rememberSaveable { mutableStateOf(false) }
    var showCheckpointsSheet by rememberSaveable { mutableStateOf(false) }
    var showModelPickerSheet by rememberSaveable { mutableStateOf(false) }
    var modelPickerInitialStep by rememberSaveable { mutableStateOf(false) }
    var modelPickerImmediateOnSelect by rememberSaveable { mutableStateOf(false) }
    var showDisplaySettingsSheet by rememberSaveable(uiState.activeSessionId) { mutableStateOf(false) }
    var showSaveAsRoutineSheet by rememberSaveable(uiState.activeSessionId) { mutableStateOf(false) }
    var showQuickPhrasesSheet by rememberSaveable(uiState.activeSessionId) { mutableStateOf(false) }
    var showStarredMessagesSheet by rememberSaveable(uiState.activeSessionId) { mutableStateOf(false) }
    val readingModeSessionKey = uiState.storedSessionId
        ?: uiState.activeSessionId
        ?: "${uiState.machineId}::${uiState.profileName}"
    var isReadingMode by rememberSaveable(readingModeSessionKey) { mutableStateOf(false) }
    val screenKeyboardController = LocalSoftwareKeyboardController.current
    val toggleReadingMode: () -> Unit = {
        val next = !isReadingMode
        isReadingMode = next
        if (next) {
            screenKeyboardController?.hide()
        }
    }
    BackHandler(enabled = uiState.isFindBarOpen && !isReadingMode) {
        onCloseFindBar()
    }
    BackHandler(enabled = isReadingMode) {
        isReadingMode = false
    }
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
        snapshotFlow { listState.layoutInfo.afterContentPadding }.collect {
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
    var isPreparingCameraCapture by remember { mutableStateOf(false) }
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val path = pendingCameraCapturePath
        pendingCameraCapturePath = null
        if (path != null) {
            val appContext = context.applicationContext
            coroutineScope.launch {
                val validFile = withContext(Dispatchers.IO) {
                    val file = File(path)
                    if (success && file.isFile && file.length() > 0L) {
                        file
                    } else {
                        CameraCaptureStorage.deleteIfInsideCameraCaptureDir(appContext, path)
                        null
                    }
                }
                if (validFile != null) {
                    onAttachCameraPhoto(validFile)
                }
            }
        }
    }

    val launchCameraCapture: () -> Unit = {
        if (!isPreparingCameraCapture) {
            isPreparingCameraCapture = true
            val appContext = context.applicationContext
            coroutineScope.launch {
                var preparedPath: String? = null
                try {
                    val (file, contentUri) = CameraCaptureStorage.createTempPhotoCapture(
                        context = appContext,
                        ioDispatcher = Dispatchers.IO,
                    )
                    preparedPath = file.absolutePath
                    pendingCameraCapturePath = preparedPath
                    cameraLauncher.launch(contentUri)
                } catch (cancelled: CancellationException) {
                    val toDelete = preparedPath ?: pendingCameraCapturePath
                    pendingCameraCapturePath = null
                    if (toDelete != null) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            CameraCaptureStorage.deleteIfInsideCameraCaptureDir(appContext, toDelete)
                        }
                    }
                    throw cancelled
                } catch (_: ActivityNotFoundException) {
                    val toDelete = preparedPath ?: pendingCameraCapturePath
                    pendingCameraCapturePath = null
                    CameraCaptureStorage.deleteIfInsideCameraCaptureDir(
                        context = appContext,
                        pathOrUri = toDelete,
                        ioDispatcher = Dispatchers.IO,
                    )
                } catch (_: Throwable) {
                    val toDelete = preparedPath ?: pendingCameraCapturePath
                    pendingCameraCapturePath = null
                    CameraCaptureStorage.deleteIfInsideCameraCaptureDir(
                        context = appContext,
                        pathOrUri = toDelete,
                        ioDispatcher = Dispatchers.IO,
                    )
                } finally {
                    isPreparingCameraCapture = false
                }
            }
        }
    }
    val launchPhotoLibrary: () -> Unit = {
        try {
            photoPickerLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
            )
        } catch (_: ActivityNotFoundException) {
            // Ignore when no photo picker activity is installed.
        }
    }
    val launchFilePicker: () -> Unit = {
        try {
            filePickerLauncher.launch(arrayOf("*/*"))
        } catch (_: ActivityNotFoundException) {
            // Ignore when no document picker activity is installed.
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
    var isPinnedToBottom by rememberSaveable(sessionScrollEpoch) { mutableStateOf(true) }
    var hasCompletedInitialScroll by rememberSaveable(sessionScrollEpoch) { mutableStateOf(false) }
    var hasNewReplyBelow by rememberSaveable(sessionScrollEpoch) { mutableStateOf(false) }
    var isUserDragging by remember(sessionScrollEpoch) { mutableStateOf(false) }
    var isProgrammaticScroll by remember(sessionScrollEpoch) { mutableStateOf(false) }
    var keepBottomSettling by remember(sessionScrollEpoch) { mutableStateOf(false) }
    var settlePulseNonce by remember(sessionScrollEpoch) { mutableIntStateOf(0) }
    var scrollRequestSeq by remember(sessionScrollEpoch) { mutableIntStateOf(0) }
    var pendingScrollRequest by remember(sessionScrollEpoch) { mutableStateOf<ChatScrollRequest?>(null) }
    var jumpRequestSeq by remember(sessionScrollEpoch) { mutableIntStateOf(0) }
    var pendingJumpRequest by remember(sessionScrollEpoch) { mutableStateOf<ChatJumpRequest?>(null) }
    val seenTailItemKeys = remember(sessionScrollEpoch) { LinkedHashSet<String>() }

    fun requestScrollToBottom(
        animated: Boolean,
        expectedMinCount: Int = totalTimelineCount,
        startSettleWindow: Boolean = false,
    ) {
        if (expectedMinCount <= 0 && totalTimelineCount <= 0) return
        scrollRequestSeq += 1
        pendingScrollRequest = ChatScrollRequest(
            id = scrollRequestSeq,
            animated = animated,
            expectedMinCount = expectedMinCount.coerceAtLeast(1),
        )
        if (startSettleWindow) {
            settlePulseNonce += 1
        }
    }

    // rebuilds a HashMap or invalidates historical AssistantTurnBlock lambdas on every frame.
    val latestTimeline by rememberUpdatedState(uiState.timeline)
    val latestHeaderOffset by rememberUpdatedState(headerOffset)
    val onJumpToOwner: (String) -> Unit = remember(coroutineScope, listState, sessionScrollEpoch) {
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
                isPinnedToBottom = false
                keepBottomSettling = false
                coroutineScope.launch {
                    isProgrammaticScroll = true
                    try {
                        listState.animateScrollToItem(targetIndex)
                    } catch (_: CancellationException) {
                        currentCoroutineContext().ensureActive()
                    } finally {
                        isProgrammaticScroll = false
                    }
                }
            }
        }
    }

    val calmerMotion = LocalHyloCalmerMotion.current
    val systemAnimationsDisabled = coroutineScope.coroutineContext[MotionDurationScale]?.scaleFactor == 0f
    val preferInstantJump = calmerMotion || systemAnimationsDisabled

    fun requestScrollToIndex(
        targetListIndex: Int,
        animated: Boolean,
    ) {
        if (totalTimelineCount <= 0) return
        isPinnedToBottom = false
        keepBottomSettling = false
        hasNewReplyBelow = false
        jumpRequestSeq += 1
        pendingJumpRequest = ChatJumpRequest(
            id = jumpRequestSeq,
            targetListIndex = targetListIndex.coerceIn(0, (totalTimelineCount - 1).coerceAtLeast(0)),
            animated = animated && !preferInstantJump,
        )
    }

    LaunchedEffect(
        sessionScrollEpoch,
        uiState.pendingScrollToMessageId,
        uiState.pendingScrollToRowId,
        uiState.isLoadingTranscript,
        uiState.timeline,
        uiState.messageIdsByItemKey,
    ) {
        val targetId = uiState.pendingScrollToMessageId
        val targetRowId = uiState.pendingScrollToRowId
        if ((targetId == null && targetRowId == null) || uiState.isLoadingTranscript) return@LaunchedEffect
        val targetIdx = uiState.timeline.indexOfFirst { item ->
            (targetId != null && uiState.messageIdsByItemKey[item.itemKey] == targetId) ||
                (targetRowId != null && (item as? TimelineItem.UserMessage)?.rowId == targetRowId)
        }
        if (targetIdx >= 0) {
            requestScrollToIndex(headerOffset + targetIdx, animated = !preferInstantJump)
        }
        onConsumePendingScrollTarget()
    }

    val latestTotalTimelineCount by rememberUpdatedState(totalTimelineCount)
    val latestIsRunning by rememberUpdatedState(uiState.isRunning)
    val latestIsLoadingOlder by rememberUpdatedState(uiState.isLoadingOlderTranscript)

    // Distinguish genuine user scrolling from programmatic scroll-to-bottom so animations or
    // streaming updates never accidentally unpin the viewport, while dragging up immediately yields.
    LaunchedEffect(listState, sessionScrollEpoch) {
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    isUserDragging = true
                    keepBottomSettling = false
                }
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    isUserDragging = false
                }
            }
        }
    }

    val userScrollNestedConnection = remember(sessionScrollEpoch) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0.5f) {
                    isPinnedToBottom = false
                    keepBottomSettling = false
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (available.y > 50f) {
                    isPinnedToBottom = false
                    keepBottomSettling = false
                }
                return Velocity.Zero
            }
        }
    }

    suspend fun scrollToTrueBottom(
        animated: Boolean,
        expectedMinCount: Int,
    ) {
        val targetMinCount = minOf(expectedMinCount, latestTotalTimelineCount)
        if (targetMinCount <= 0) return
        val wasProgrammatic = isProgrammaticScroll
        isProgrammaticScroll = true
        try {
            if (listState.layoutInfo.totalItemsCount < targetMinCount) {
                snapshotFlow { listState.layoutInfo.totalItemsCount }
                    .first { it >= minOf(targetMinCount, latestTotalTimelineCount) && it > 0 }
            }

            val doAnimate = animated && !preferInstantJump
            repeat(6) { pass ->
                if (isUserDragging) return
                val info = listState.layoutInfo
                val total = info.totalItemsCount
                if (total <= 0) return
                val lastIdx = total - 1
                val visibleBottom = info.viewportEndOffset - info.afterContentPadding
                val lastVisible = info.visibleItemsInfo.lastOrNull()

                if (lastVisible != null && lastVisible.index == lastIdx) {
                    val overflow = (lastVisible.offset + lastVisible.size) - visibleBottom
                    if (overflow > 1) {
                        val viewportHeight = (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
                        if (doAnimate && pass == 0 && overflow < viewportHeight * 3) {
                            listState.animateScrollBy(overflow.toFloat())
                        } else {
                            listState.scrollBy(overflow.toFloat())
                        }
                    } else {
                        return
                    }
                } else {
                    val lastVisibleIdx = lastVisible?.index ?: 0
                    val distanceItems = lastIdx - lastVisibleIdx
                    if (doAnimate && pass == 0 && distanceItems in 1..6) {
                        listState.animateScrollToItem(lastIdx)
                    } else {
                        listState.scrollToItem(lastIdx, 0)
                    }
                }

                val afterInfo = listState.layoutInfo
                val afterTotal = afterInfo.totalItemsCount
                val afterLast = afterInfo.visibleItemsInfo.lastOrNull()
                if (afterLast != null && afterLast.index == afterTotal - 1) {
                    val afterVisibleBottom = afterInfo.viewportEndOffset - afterInfo.afterContentPadding
                    val afterOverflow = (afterLast.offset + afterLast.size) - afterVisibleBottom
                    if (afterOverflow <= 1) {
                        return
                    }
                    if (!isUserDragging) {
                        listState.scrollBy(afterOverflow.toFloat())
                        val finalInfo = listState.layoutInfo
                        val finalLast = finalInfo.visibleItemsInfo.lastOrNull()
                        if (finalLast != null && finalLast.index == finalInfo.totalItemsCount - 1) {
                            val finalOverflow = (finalLast.offset + finalLast.size) -
                                (finalInfo.viewportEndOffset - finalInfo.afterContentPadding)
                            if (finalOverflow <= 1) return
                        }
                    }
                }
                withFrameNanos {}
            }
        } catch (_: CancellationException) {
            // Re-throw if our collector coroutine was cancelled; swallow only MutatorMutex
            // interruption (e.g. user grabbed the list mid-animation) so the collector stays alive.
            currentCoroutineContext().ensureActive()
        } finally {
            isProgrammaticScroll = wasProgrammatic
        }
    }

    val latestAssistantReplyFingerprint = remember(uiState.timeline) {
        val lastTurn = uiState.timeline.lastOrNull { it is TimelineItem.AssistantTurn } as? TimelineItem.AssistantTurn
        if (lastTurn == null) {
            ""
        } else {
            val charCount = lastTurn.parts.filterIsInstance<AssistantTurnPart.ProseSegment>().sumOf { it.rawText.length }
            "${lastTurn.itemKey}:$charCount:${lastTurn.parts.size}"
        }
    }
    var seenReplyFingerprint by remember(sessionScrollEpoch) { mutableStateOf(latestAssistantReplyFingerprint) }
    LaunchedEffect(sessionScrollEpoch, latestAssistantReplyFingerprint) {
        if (latestAssistantReplyFingerprint != seenReplyFingerprint) {
            val hadPrior = seenReplyFingerprint.isNotEmpty()
            seenReplyFingerprint = latestAssistantReplyFingerprint
            if (hadPrior) {
                if (isPinnedToBottom) {
                    settlePulseNonce += 1
                } else if (listState.canScrollForward) {
                    hasNewReplyBelow = true
                }
            }
        }
    }

    var wasRunningForSettle by remember(sessionScrollEpoch) { mutableStateOf(uiState.isRunning) }
    LaunchedEffect(sessionScrollEpoch, uiState.isRunning) {
        if (wasRunningForSettle && !uiState.isRunning && isPinnedToBottom) {
            settlePulseNonce += 1
        }
        wasRunningForSettle = uiState.isRunning
    }
    LaunchedEffect(sessionScrollEpoch, settlePulseNonce) {
        if (settlePulseNonce > 0) {
            keepBottomSettling = true
            delay(800L)
            keepBottomSettling = false
        }
    }
    LaunchedEffect(sessionScrollEpoch, uiState.isLoadingOlderTranscript) {
        if (uiState.isLoadingOlderTranscript) {
            isPinnedToBottom = false
            keepBottomSettling = false
        }
    }

    // Re-pin automatically once the user manually scrolls all the way back to the bottom.
    LaunchedEffect(listState, sessionScrollEpoch) {
        snapshotFlow {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()
            val visibleBottom = info.viewportEndOffset - info.afterContentPadding
            val overflow = if (lastVisible != null && total > 0 && lastVisible.index == total - 1) {
                (lastVisible.offset + lastVisible.size) - visibleBottom
            } else {
                Int.MAX_VALUE
            }
            Triple(
                listState.canScrollForward,
                overflow,
                isUserDragging to listState.isScrollInProgress,
            )
        }.collect { (canScrollFwd, overflow, dragAndScroll) ->
            val (dragging, inProgress) = dragAndScroll
            val atBottom = !canScrollFwd || overflow <= 4
            if (atBottom) {
                hasNewReplyBelow = false
                if (!dragging && !inProgress && hasCompletedInitialScroll && !latestIsLoadingOlder) {
                    isPinnedToBottom = true
                }
            }
        }
    }

    // Trigger initial instant snap-to-bottom on session open and smooth follow on genuinely new
    // tail items (never re-triggering if tailItemKey temporarily reverts to an earlier turn).
    LaunchedEffect(
        sessionScrollEpoch,
        tailItemKey,
        totalTimelineCount,
        uiState.isLoadingTranscript,
        uiState.isLoadingOlderTranscript,
    ) {
        if (uiState.isLoadingTranscript || totalTimelineCount <= 0 || tailItemKey == null) return@LaunchedEffect
        val isNewTail = seenTailItemKeys.add(tailItemKey)
        if (!hasCompletedInitialScroll) {
            val hasPendingJumpTarget = uiState.pendingScrollToMessageId != null ||
                uiState.pendingScrollToRowId != null ||
                (uiState.isFindBarOpen && uiState.findActiveMatchItemKey != null)
            if (hasPendingJumpTarget) {
                hasCompletedInitialScroll = true
                isPinnedToBottom = false
                hasNewReplyBelow = false
            } else {
                isPinnedToBottom = true
                hasNewReplyBelow = false
                requestScrollToBottom(
                    animated = false,
                    expectedMinCount = totalTimelineCount,
                    startSettleWindow = true,
                )
            }
        } else if (isNewTail && !uiState.isLoadingOlderTranscript) {
            val tailIsUserOrigin = uiState.pendingOutbox.isNotEmpty() ||
                uiState.timeline.lastOrNull() is TimelineItem.UserMessage
            if (tailIsUserOrigin) {
                isPinnedToBottom = true
                hasNewReplyBelow = false
            }
            if (isPinnedToBottom && !isUserDragging) {
                requestScrollToBottom(
                    animated = true,
                    expectedMinCount = totalTimelineCount,
                    startSettleWindow = true,
                )
            }
        }
    }

    // Single serialized scroll executor for this session: handles initial snap, new tail items,
    // streaming growth, post-turn layout settling, and IME/dock padding expansion without
    // competing MutatorMutex callers cancelling each other.
    LaunchedEffect(sessionScrollEpoch, listState) {
        var handledRequestId = 0
        var handledJumpId = 0
        var previousAfterPadding = 0
        snapshotFlow {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()
            val visibleBottom = info.viewportEndOffset - info.afterContentPadding
            ChatBottomLayoutSnapshot(
                request = pendingScrollRequest,
                jumpRequest = pendingJumpRequest,
                pinned = isPinnedToBottom,
                dragging = isUserDragging,
                followGrowth = latestIsRunning || keepBottomSettling,
                totalItems = total,
                latestExpectedCount = latestTotalTimelineCount,
                lastVisibleIndex = lastVisible?.index ?: -1,
                lastItemBottom = if (lastVisible != null && total > 0 && lastVisible.index == total - 1) {
                    lastVisible.offset + lastVisible.size
                } else {
                    null
                },
                visibleBottom = visibleBottom,
                afterContentPadding = info.afterContentPadding,
                canScrollForward = listState.canScrollForward,
            )
        }.collect { snap ->
            val afterPaddingDelta = snap.afterContentPadding - previousAfterPadding
            val hadPriorPadding = previousAfterPadding > 0
            previousAfterPadding = snap.afterContentPadding

            if (snap.dragging || snap.totalItems <= 0 || snap.latestExpectedCount <= 0) {
                return@collect
            }

            val jumpReq = snap.jumpRequest
            if (jumpReq != null && jumpReq.id > handledJumpId) {
                handledJumpId = jumpReq.id
                val clampedTarget = jumpReq.targetListIndex.coerceIn(0, (snap.totalItems - 1).coerceAtLeast(0))
                val wasProgrammatic = isProgrammaticScroll
                isProgrammaticScroll = true
                try {
                    if (jumpReq.animated) {
                        listState.animateScrollToItem(clampedTarget)
                    } else {
                        listState.scrollToItem(clampedTarget, 0)
                    }
                } catch (_: CancellationException) {
                    currentCoroutineContext().ensureActive()
                } finally {
                    isProgrammaticScroll = wasProgrammatic
                }
                return@collect
            }

            val req = snap.request
            if (req != null && req.id > handledRequestId) {
                val readyMinCount = minOf(req.expectedMinCount, snap.latestExpectedCount)
                if (snap.totalItems >= readyMinCount) {
                    handledRequestId = req.id
                    if (snap.pinned) {
                        scrollToTrueBottom(
                            animated = req.animated,
                            expectedMinCount = readyMinCount,
                        )
                        hasCompletedInitialScroll = true
                    }
                    return@collect
                }
            }

            val afterPaddingGrew = hadPriorPadding && afterPaddingDelta > 0
            if (snap.pinned && (snap.followGrowth || afterPaddingGrew)) {
                val lastBottom = snap.lastItemBottom
                if (lastBottom != null) {
                    val overflow = lastBottom - snap.visibleBottom
                    if (overflow > 1) {
                        val wasProgrammatic = isProgrammaticScroll
                        isProgrammaticScroll = true
                        try {
                            listState.scrollBy(overflow.toFloat())
                        } catch (_: CancellationException) {
                            currentCoroutineContext().ensureActive()
                        } finally {
                            isProgrammaticScroll = wasProgrammatic
                        }
                    }
                } else if (snap.followGrowth) {
                    scrollToTrueBottom(
                        animated = false,
                        expectedMinCount = snap.totalItems,
                    )
                } else if (afterPaddingGrew && snap.lastVisibleIndex >= (snap.totalItems - 2).coerceAtLeast(0)) {
                    val wasProgrammatic = isProgrammaticScroll
                    isProgrammaticScroll = true
                    try {
                        listState.scrollBy(afterPaddingDelta.toFloat())
                    } catch (_: CancellationException) {
                        currentCoroutineContext().ensureActive()
                    } finally {
                        isProgrammaticScroll = wasProgrammatic
                    }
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
    val effectiveTopPadding: Dp = if (isReadingMode) 12.dp else topHeaderPadding + 12.dp
    val effectiveBottomPadding: Dp = if (isReadingMode) bottomSystemInsetDp + 76.dp else dynamicBottomPadding
    val lastAssistantTurnKey = remember(uiState.timeline) {
        uiState.timeline.lastOrNull { it is TimelineItem.AssistantTurn }?.itemKey
    }
    val activeAgentSeedColorArgb = remember(uiState.availableProfiles, uiState.profileName) {
        uiState.availableProfiles.firstOrNull { it.profileName == uiState.profileName }?.seedColorArgb
    }
    val hasRegeneratableUserRow = remember(uiState.timeline) {
        val lastUser = uiState.timeline.lastOrNull { it is TimelineItem.UserMessage } as? TimelineItem.UserMessage
        lastUser?.rowId != null && lastUser.text.isNotBlank()
    }
    val isConversationEmpty = uiState.timeline.isEmpty() &&
        uiState.pendingOutbox.isEmpty() &&
        !uiState.canLoadOlderTranscript &&
        !uiState.isLoadingTranscript &&
        uiState.transcriptLoadError == null
    val hasTranscriptLoadError = uiState.transcriptLoadError != null &&
        uiState.timeline.isEmpty() &&
        !uiState.isLoadingTranscript

    val threadMediaScope = remember(
        uiState.machineId,
        uiState.profileName,
        uiState.storedSessionId,
        uiState.activeSessionId,
    ) {
        GatewayMediaScope(
            machineId = uiState.machineId.takeIf { it.isNotBlank() },
            profile = uiState.profileName.takeIf { it.isNotBlank() },
            sessionId = uiState.storedSessionId?.takeIf { it.isNotBlank() }
                ?: uiState.activeSessionId?.takeIf { it.isNotBlank() },
        )
    }
    val currentPairedOrigin = LocalPairedGatewayOrigin.current

    Surface(
        modifier = modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (
                    classifyComposerKeyShortcut(
                        key = event.key,
                        type = event.type,
                        isCtrlPressed = event.isCtrlPressed,
                        isMetaPressed = event.isMetaPressed,
                        isShiftPressed = event.isShiftPressed,
                        isAltPressed = event.isAltPressed,
                    ) == ComposerKeyShortcut.TOGGLE_READING_MODE
                ) {
                    toggleReadingMode()
                    true
                } else {
                    false
                }
            }
            .testTag(ChatTestTags.CHAT_THREAD_PANE),
        color = MaterialTheme.colorScheme.surface,
    ) {
        CompositionLocalProvider(
            LocalGatewayMediaScope provides threadMediaScope,
            LocalPairedGatewayOrigin provides (uiState.activeMachine?.baseUrl ?: currentPairedOrigin),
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
                            contentDescription = stringResource(R.string.chat_thread_loading_conversation_cd),
                        )
                    }
                } else {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val colorScheme = MaterialTheme.colorScheme
                        val emptyStageMinHeight = (maxHeight - effectiveTopPadding - effectiveBottomPadding - 4.dp)
                            .coerceAtLeast(0.dp)
                        var pulsedFindItemKey by remember(sessionScrollEpoch) { mutableStateOf<String?>(null) }
                        LaunchedEffect(
                            sessionScrollEpoch,
                            uiState.findFocusPulseNonce,
                            uiState.findActiveMatchItemKey,
                            uiState.isFindBarOpen,
                        ) {
                            val activeKey = if (uiState.isFindBarOpen) uiState.findActiveMatchItemKey else null
                            if (uiState.findFocusPulseNonce > 0 && activeKey != null) {
                                pulsedFindItemKey = activeKey
                                delay(2_200L)
                                if (pulsedFindItemKey == activeKey) {
                                    pulsedFindItemKey = null
                                }
                            } else {
                                pulsedFindItemKey = null
                            }
                        }
                        val activeFindQuery = if (uiState.isFindBarOpen) uiState.findCommittedQuery else ""

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(userScrollNestedConnection)
                                .testTag(ChatTestTags.CHAT_TIMELINE_LIST),
                            contentPadding = PaddingValues(
                                top = effectiveTopPadding,
                                bottom = effectiveBottomPadding,
                            ),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            if (hasTranscriptLoadError) {
                                item(key = "chat_transcript_error_stage") {
                                    ChatTranscriptErrorStage(
                                        errorMessage = uiState.transcriptLoadError.orEmpty(),
                                        minHeightDp = emptyStageMinHeight,
                                        onRetry = onRetryLoadTranscript,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = horizontalGutter, vertical = 12.dp),
                                    )
                                }
                            } else if (isConversationEmpty) {
                                item(key = "chat_empty_stage") {
                                    ChatEmptyStage(
                                        uiState = uiState,
                                        showWorkspaceLocationInHeader = showWorkspaceLocationInHeader,
                                        minHeightDp = emptyStageMinHeight,
                                        onPrefillPrompt = onDraftChanged,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = horizontalGutter, vertical = 12.dp),
                                    )
                                }
                            }

                            if (uiState.canLoadOlderTranscript) {
                                item(key = "load_older_transcript") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = horizontalGutter),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                isPinnedToBottom = false
                                                keepBottomSettling = false
                                                onLoadOlderTranscript()
                                            },
                                            enabled = !uiState.isLoadingOlderTranscript,
                                            shape = HyloShapeTokens.Full,
                                            modifier = Modifier
                                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                                .testTag(ChatTestTags.CHAT_LOAD_OLDER_TRANSCRIPT_BUTTON),
                                        ) {
                                            if (uiState.isLoadingOlderTranscript) {
                                                HyloLoadingIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    contentDescription = stringResource(R.string.chat_thread_loading_older_messages_cd),
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                            }
                                            Text(
                                                text = stringResource(R.string.chat_thread_load_older),
                                                style = MaterialTheme.typography.labelLargeEmphasized,
                                            )
                                        }
                                    }
                                }
                            }

                            items(
                                items = uiState.timeline,
                                key = { it.itemKey },
                                contentType = { item ->
                                    when (item) {
                                        is TimelineItem.CompactionDivider -> "timeline_compaction"
                                        is TimelineItem.UserMessage -> "timeline_user_message"
                                        is TimelineItem.AssistantTurn -> "timeline_assistant_turn"
                                    }
                                },
                            ) { item ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalGutter),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        when (item) {
                                            is TimelineItem.CompactionDivider -> {
                                                CompactionDividerRow(item = item)
                                            }

                                            is TimelineItem.UserMessage -> {
                                                val itemMessageId = uiState.messageIdsByItemKey[item.itemKey]
                                                val isActiveFindMatch = uiState.isFindBarOpen &&
                                                    item.itemKey == uiState.findActiveMatchItemKey
                                                val isFindFocusPulsing = isActiveFindMatch &&
                                                    item.itemKey == pulsedFindItemKey
                                                CompositionLocalProvider(
                                                    LocalChatFindHighlight provides ChatFindHighlightSpec(
                                                        query = activeFindQuery,
                                                        isActiveMatchItem = isActiveFindMatch,
                                                    ),
                                                ) {
                                                    UserPromptCapsule(
                                                        item = item,
                                                        canRewind = !uiState.isRunning && item.rowId != null,
                                                        linkPreviewsEnabled = effectiveDisplay.showLinkPreviews,
                                                        isStarred = itemMessageId != null && itemMessageId in uiState.starredMessageIds,
                                                        isActiveFindMatch = isActiveFindMatch,
                                                        isFindFocusPulsing = isFindFocusPulsing,
                                                        onCopy = {
                                                            coroutineScope.launch {
                                                                clipboard.setClipEntry(
                                                                    ClipData.newPlainText("Message", item.text).toClipEntry(),
                                                                )
                                                            }
                                                        },
                                                        onToggleStar = { onToggleStarMessage(item.itemKey) },
                                                        onEditAndRewind = { rowId ->
                                                            pendingRewindConfirmation = PendingRewindConfirmation(
                                                                rowId = rowId,
                                                                promptText = item.text,
                                                                subsequentTurnCount = countSubsequentTurnsForRewind(
                                                                    timeline = uiState.timeline,
                                                                    targetItemKey = item.itemKey,
                                                                ),
                                                            )
                                                        },
                                                    )
                                                }
                                            }

                                            is TimelineItem.AssistantTurn -> {
                                                val itemMessageId = uiState.messageIdsByItemKey[item.itemKey]
                                                val isActiveFindMatch = uiState.isFindBarOpen &&
                                                    item.itemKey == uiState.findActiveMatchItemKey
                                                val isFindFocusPulsing = isActiveFindMatch &&
                                                    item.itemKey == pulsedFindItemKey
                                                CompositionLocalProvider(
                                                    LocalChatFindHighlight provides ChatFindHighlightSpec(
                                                        query = activeFindQuery,
                                                        isActiveMatchItem = isActiveFindMatch,
                                                    ),
                                                ) {
                                                    AssistantTurnBlock(
                                                        turn = item,
                                                        sessionId = uiState.activeSessionId.orEmpty(),
                                                        genUiTarget = uiState.genUiTarget,
                                                        genUiRepository = genUiRepository,
                                                        genUiLivingRegistry = genUiLivingRegistry,
                                                        availableProfiles = uiState.availableProfiles,
                                                        activeSubagents = uiState.activeSubagents,
                                                        onLoadSubagentTail = onLoadSubagentTail,
                                                        onStopSubagent = onStopSubagent,
                                                        onSteerSubagent = onSteerSubagent,
                                                        onOpenChildSession = onOpenChildSession,
                                                        onLoadFullToolOutput = onLoadFullToolOutput,
                                                        agentDisplayName = uiState.agentDisplayName,
                                                        agentShapeId = uiState.agentShapeId,
                                                        agentSeedColorArgb = activeAgentSeedColorArgb,
                                                        isExpandedWidth = isExpandedWidth,
                                                        isLatestAssistantTurn = item.itemKey == lastAssistantTurnKey,
                                                        canRegenerate = !uiState.isRunning &&
                                                            hasRegeneratableUserRow &&
                                                            item.itemKey == lastAssistantTurnKey,
                                                        chatStyle = chatStyle,
                                                        streamReplies = streamReplies,
                                                        displaySettings = effectiveDisplay,
                                                        isStarred = itemMessageId != null && itemMessageId in uiState.starredMessageIds,
                                                        isActiveFindMatch = isActiveFindMatch,
                                                        isFindFocusPulsing = isFindFocusPulsing,
                                                        onCopyTurn = { text ->
                                                            coroutineScope.launch {
                                                                clipboard.setClipEntry(
                                                                    ClipData.newPlainText("Message", text).toClipEntry(),
                                                                )
                                                            }
                                                        },
                                                        onToggleStar = { onToggleStarMessage(item.itemKey) },
                                                        isSpeakingThisTurn = ttsState.activeTurnKey == item.itemKey &&
                                                            (ttsState.isSpeaking || ttsState.isPaused || ttsState.isInitializing),
                                                        onToggleReadAloud = { text ->
                                                            val active = ttsState.activeTurnKey == item.itemKey &&
                                                                (ttsState.isSpeaking || ttsState.isPaused || ttsState.isInitializing)
                                                            if (active) {
                                                                ttsEngine.stop()
                                                            } else {
                                                                ttsEngine.speakWithTitle(
                                                                    turnKey = item.itemKey,
                                                                    rawMarkdown = text,
                                                                    speechRate = ttsSpeechRate,
                                                                    voiceName = ttsVoiceName,
                                                                    title = uiState.sessionTitle.ifBlank { uiState.agentDisplayName },
                                                                )
                                                            }
                                                        },
                                                        onRegenerate = {
                                                            isPinnedToBottom = true
                                                            hasNewReplyBelow = false
                                                            onRegenerateLastTurn()
                                                        },
                                                        onSendGenUiPrompt = { prompt ->
                                                            GenUiSafetyFilter.sanitizePromptToRun(prompt)?.let { safePrompt ->
                                                                isPinnedToBottom = true
                                                                hasNewReplyBelow = false
                                                                requestScrollToBottom(animated = true, startSettleWindow = true)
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
                            }

                            items(
                                items = uiState.pendingOutbox,
                                key = { "pending_outbox_${it.submissionId}" },
                                contentType = { "pending_outbox" },
                            ) { pending ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = horizontalGutter),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        PendingOutboxCapsule(
                                            entity = pending,
                                            isConnected = uiState.connectionStatus is ConnectionStatus.Connected,
                                            onRetry = onRetryOutbox,
                                        )
                                    }
                                }
                            }
                        }

                        val minimapMarkerCache = remember { MinimapMarkerCache() }
                        val minimapMarkers = remember(
                            minimapMarkerCache,
                            uiState.timeline,
                            headerOffset,
                            uiState.starredMessageIds,
                            uiState.messageIdsByItemKey,
                        ) {
                            minimapMarkerCache.resolve(
                                timeline = uiState.timeline,
                                headerOffset = headerOffset,
                                starredMessageIds = uiState.starredMessageIds,
                                messageIdsByItemKey = uiState.messageIdsByItemKey,
                            )
                        }
                        if (showConversationMinimap && minimapMarkers.isNotEmpty()) {
                            ConversationMinimapRail(
                                markers = minimapMarkers,
                                listState = listState,
                                isScrolledAwayFromBottom = !isPinnedToBottom && listState.canScrollForward,
                                onScrubToListIndex = { targetListIndex, animated ->
                                    requestScrollToIndex(targetListIndex, animated = animated)
                                },
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .padding(
                                        top = effectiveTopPadding,
                                        bottom = effectiveBottomPadding + 12.dp,
                                    ),
                            )
                        }
                    }
                }
            }

            val headerColorScheme = MaterialTheme.colorScheme
            AnimatedVisibility(
                visible = !isReadingMode,
                enter = if (preferInstantJump) {
                    EnterTransition.None
                } else {
                    fadeIn(animationSpec = HyloMotion.effectsDefault()) +
                        slideInVertically(animationSpec = HyloMotion.spatialFast()) { -it / 2 }
                },
                exit = if (preferInstantJump) {
                    ExitTransition.None
                } else {
                    fadeOut(animationSpec = HyloMotion.effectsFast()) +
                        slideOutVertically(animationSpec = HyloMotion.spatialFast()) { -it / 2 }
                },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onSizeChanged { topHeaderHeightPx = it.height }
                        .hyloFrostedGlass(
                            backdropState = chatBackdropState,
                            shape = RectangleShape,
                            blurRadius = 22.dp,
                            tintColor = headerColorScheme.surface.copy(
                                alpha = if (isConversationEmpty) 0.72f else 0.88f,
                            ),
                            fallbackColor = headerColorScheme.surface.copy(alpha = 0.96f),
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
                            modelPickerInitialStep = false
                            modelPickerImmediateOnSelect = false
                            showModelPickerSheet = true
                            onLoadModelOptions()
                        },
                        onOpenDisplaySettings = { showDisplaySettingsSheet = true },
                        onOpenFindInChat = onOpenFindBar,
                        onToggleReadingMode = toggleReadingMode,
                        canOpenAsBubble = canOpenAsBubble,
                        onOpenAsBubble = {
                            val opened = onOpenAsBubble()
                            if (!opened) {
                                coroutineScope.launch {
                                    val result = snackbarHostState.showSnackbar(
                                        message = "Enable bubbles for Hylo in Android settings",
                                        actionLabel = "Settings",
                                        duration = SnackbarDuration.Short,
                                    )
                                    if (result == SnackbarResult.ActionPerformed) {
                                        HyloLiveUpdateManager.openAppBubbleSettings(context)
                                    }
                                }
                            }
                        },
                        canSaveAsRoutine = canSaveAsRoutine,
                        onSaveAsRoutine = { showSaveAsRoutineSheet = true },
                        starredCount = uiState.sessionStarredMessages.size,
                        onOpenStarredMessages = { showStarredMessagesSheet = true },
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

                    AnimatedVisibility(
                        visible = uiState.isFindBarOpen,
                        enter = if (preferInstantJump) {
                            EnterTransition.None
                        } else {
                            fadeIn(animationSpec = HyloMotion.effectsFast())
                        },
                        exit = if (preferInstantJump) {
                            ExitTransition.None
                        } else {
                            fadeOut(animationSpec = HyloMotion.effectsFast())
                        },
                    ) {
                        ChatInlineFindBar(
                            query = uiState.findQuery,
                            counterLabel = uiState.findCounterLabel,
                            hasMatches = uiState.findMatchCount > 0,
                            canLoadOlder = uiState.canLoadOlderTranscript,
                            isLoadingOlder = uiState.isLoadingOlderTranscript,
                            isAutoSearchingOlder = uiState.isAutoSearchingOlderForFind,
                            onQueryChanged = onFindQueryChanged,
                            onPreviousMatch = onPreviousFindMatch,
                            onNextMatch = onNextFindMatch,
                            onClose = onCloseFindBar,
                            onLoadOlder = {
                                isPinnedToBottom = false
                                keepBottomSettling = false
                                onLoadOlderTranscript()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }

                    if (connectionBannerContent != null) {
                        connectionBannerContent()
                    }

                    if (uiState.isShowingCachedTranscript && uiState.timeline.isNotEmpty()) {
                        CachedTranscriptOfflineBanner(
                            isConnected = uiState.connectionStatus is ConnectionStatus.Connected,
                            onRetry = onRetryLoadTranscript,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = horizontalGutter, vertical = 4.dp),
                        )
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
                        thickness = 1.dp,
                        color = hairlineBorderColor(headerColorScheme),
                    )
                }
            }

            val showJumpToBottom by remember(listState, totalTimelineCount, sessionScrollEpoch) {
                derivedStateOf {
                    if (isPinnedToBottom || !listState.canScrollForward || totalTimelineCount <= 0) {
                        false
                    } else {
                        val layoutInfo = listState.layoutInfo
                        val visibleBottom = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
                        val viewportHeight = (visibleBottom - layoutInfo.viewportStartOffset)
                            .coerceAtLeast(1)
                        val visibleItems = layoutInfo.visibleItemsInfo
                        if (visibleItems.isEmpty()) {
                            false
                        } else {
                            val lastVisible = visibleItems.last()
                            val avgItemSize = visibleItems.sumOf { it.size } / visibleItems.size.coerceAtLeast(1)
                            val remainingItems = (layoutInfo.totalItemsCount - 1 - lastVisible.index).coerceAtLeast(0)
                            val distanceToTail = (lastVisible.offset + lastVisible.size - visibleBottom) +
                                remainingItems * avgItemSize
                            distanceToTail > viewportHeight
                        }
                    }
                }
            }
            val jumpBottomOffset = if (isReadingMode) {
                76.dp
            } else {
                with(density) { dockHeightPx.toDp() + 14.dp }.coerceAtLeast(88.dp)
            }
            AnimatedVisibility(
                visible = showJumpToBottom || hasNewReplyBelow,
                enter = if (preferInstantJump) {
                    EnterTransition.None
                } else {
                    fadeIn(animationSpec = HyloMotion.effectsFast()) +
                        scaleIn(initialScale = 0.94f, animationSpec = HyloMotion.effectsFast())
                },
                exit = if (preferInstantJump) {
                    ExitTransition.None
                } else {
                    fadeOut(animationSpec = HyloMotion.effectsFast()) +
                        scaleOut(targetScale = 0.94f, animationSpec = HyloMotion.effectsFast())
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .padding(bottom = jumpBottomOffset),
            ) {
                val jumpColorScheme = MaterialTheme.colorScheme
                val showNewReplyLabel = hasNewReplyBelow && listState.canScrollForward
                val jumpBg by animateColorAsState(
                    targetValue = if (showNewReplyLabel) {
                        jumpColorScheme.primary
                    } else {
                        jumpColorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
                    },
                    animationSpec = HyloMotion.effectsFast(),
                    label = "jump_pill_bg",
                )
                val jumpInk by animateColorAsState(
                    targetValue = if (showNewReplyLabel) {
                        jumpColorScheme.onPrimary
                    } else {
                        jumpColorScheme.onSurface
                    },
                    animationSpec = HyloMotion.effectsFast(),
                    label = "jump_pill_ink",
                )
                Box(
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .clip(HyloShapeTokens.Full)
                        .clickable(role = Role.Button) {
                            hasNewReplyBelow = false
                            isPinnedToBottom = true
                            requestScrollToBottom(
                                animated = !preferInstantJump,
                                startSettleWindow = true,
                            )
                        }
                        .testTag(ChatTestTags.CHAT_JUMP_TO_BOTTOM_BUTTON),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = jumpBg,
                        contentColor = jumpInk,
                        border = if (showNewReplyLabel) {
                            null
                        } else {
                            BorderStroke(1.dp, hairlineBorderColor(jumpColorScheme))
                        },
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .widthIn(min = 40.dp)
                            .then(
                                if (preferInstantJump) Modifier else Modifier.animateContentSize(HyloMotion.effectsDefault()),
                            ),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (showNewReplyLabel) 14.dp else 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowDownward,
                                contentDescription = if (showNewReplyLabel) null else stringResource(R.string.chat_thread_jump_to_latest_cd),
                                modifier = Modifier.size(18.dp),
                            )
                            if (showNewReplyLabel) {
                                Text(
                                    text = stringResource(R.string.chat_thread_new_reply),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    modifier = Modifier.testTag(ChatTestTags.CHAT_NEW_REPLY_PILL),
                                )
                            }
                        }
                    }
                }
            }

            // Layered Floating Bottom Console Dock (`DIRECTION-wave2-chat.md` §3)
            val dockBackdropSurface = MaterialTheme.colorScheme.surface
            AnimatedVisibility(
                visible = !isReadingMode,
                enter = if (preferInstantJump) {
                    EnterTransition.None
                } else {
                    fadeIn(animationSpec = HyloMotion.effectsDefault()) +
                        slideInVertically(animationSpec = HyloMotion.spatialFast()) { it / 2 }
                },
                exit = if (preferInstantJump) {
                    ExitTransition.None
                } else {
                    fadeOut(animationSpec = HyloMotion.effectsFast()) +
                        slideOutVertically(animationSpec = HyloMotion.spatialFast()) { it / 2 }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Transparent,
                                    0.35f to dockBackdropSurface.copy(alpha = 0.65f),
                                    0.75f to dockBackdropSurface.copy(alpha = 0.92f),
                                    1.0f to dockBackdropSurface,
                                ),
                            ),
                        )
                        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                        .padding(horizontal = if (isExpandedWidth) 20.dp else 12.dp)
                        .padding(bottom = 12.dp)
                        .onSizeChanged { dockHeightPx = it.height },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        uiState.notice?.let { notice ->
                            HubNoticeBanner(
                                notice = notice,
                                onDismiss = onDismissStatusNotice,
                                onReconnect = onReconnect,
                                onSignInAgain = onSignInAgain,
                                dismissContentDescription = stringResource(R.string.chat_thread_dismiss_notice_cd),
                            )
                        }

                        uiState.statusCaption?.takeIf { it.isNotBlank() }?.let { caption ->
                            Surface(
                                shape = HyloShapeTokens.Full,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .testTag("chat_status_caption_pill")
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                            ) {
                                Text(
                                    text = caption,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }

                        ServerRequestDeck(
                            inlineRequests = uiState.inlineServerRequests,
                            inlineConnectionOperations = uiState.inlineConnectionOperations,
                            onRespondApproval = onRespondApproval,
                            onRespondClarify = onRespondClarify,
                            onRespondConnection = onRespondConnection,
                            onWakeConnection = onWakeConnection,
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
                            onDeclineUnsupported = onDeclineUnsupportedRequest,
                        )

                        AnimatedVisibility(
                            visible = uiState.isRunning && uiState.waitElapsedSeconds != null,
                            enter = fadeIn(animationSpec = HyloMotion.effectsDefault()),
                            exit = fadeOut(animationSpec = HyloMotion.effectsFast()),
                        ) {
                            val elapsedSeconds = uiState.waitElapsedSeconds ?: 0
                            val fallbackCandidate = uiState.nextFallbackCandidate
                            WaitAndStallStatusRail(
                                elapsedSeconds = elapsedSeconds,
                                isStalled = uiState.isTurnStalled,
                                fallbackLabel = fallbackCandidate?.shortLabel,
                                onTryFallback = { onTryFallbackModel() },
                                onSwitchModel = {
                                    modelPickerInitialStep = true
                                    modelPickerImmediateOnSelect = true
                                    showModelPickerSheet = true
                                    onLoadModelOptions()
                                },
                            )
                        }

                        AnimatedVisibility(
                            visible = uiState.pendingDeferredSwitch?.hasAny == true,
                            enter = fadeIn(animationSpec = HyloMotion.effectsDefault()),
                            exit = fadeOut(animationSpec = HyloMotion.effectsFast()),
                        ) {
                            uiState.pendingDeferredSwitch?.let { queued ->
                                QueuedDeferredSwitchBanner(
                                    pending = queued,
                                    onDismiss = onClearPendingDeferredSwitch,
                                )
                            }
                        }

                        if (uiState.queueHeld == true || (uiState.isRunning && uiState.pendingAdmissions.isNotEmpty())) {
                            QueuedAdmissionsStrip(
                                pendingAdmissions = uiState.pendingAdmissions,
                                queueHeld = uiState.queueHeld == true,
                                isRunning = uiState.isRunning,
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

                        val usagePct = uiState.usageSummary.resolvedPercent ?: 0
                        if (usagePct >= 85) {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterEnd,
                            ) {
                                ContextWarningChip(
                                    percent = usagePct,
                                    onClick = {
                                        showUsageSheet = true
                                        onLoadContextBreakdown()
                                    },
                                )
                            }
                        }

                        if (dictationState.isActive) {
                            VoiceDictationBar(
                                state = dictationState,
                                onTogglePauseResume = dictationEngine::togglePauseResume,
                                onUndo = dictationEngine::undoLast,
                                onCancel = dictationEngine::cancel,
                                onInsert = {
                                    val spoken = dictationEngine.finishAndTakeText()
                                    if (spoken.isNotBlank()) {
                                        val existing = uiState.draftText
                                        val merged = if (existing.isBlank()) spoken else "${existing.trimEnd()} $spoken"
                                        onDraftChanged(merged)
                                    }
                                },
                                onSend = {
                                    val spoken = dictationEngine.finishAndTakeText()
                                    if (spoken.isNotBlank()) {
                                        val existing = uiState.draftText
                                        val merged = if (existing.isBlank()) spoken else "${existing.trimEnd()} $spoken"
                                        onDraftChanged(merged)
                                        isPinnedToBottom = true
                                        hasNewReplyBelow = false
                                        requestScrollToBottom(animated = true, startSettleWindow = true)
                                        onSendPrompt(merged, false)
                                    }
                                },
                            )
                        }

                        if (ttsState.activeTurnKey != null && (ttsState.isSpeaking || ttsState.isPaused || ttsState.isInitializing)) {
                            ReadAloudTransportPill(
                                state = ttsState,
                                onTogglePauseResume = {
                                    if (ttsState.isPaused) ttsEngine.resume() else ttsEngine.pause()
                                },
                                onPrevious = ttsEngine::skipPrevious,
                                onNext = ttsEngine::skipNext,
                                onStop = ttsEngine::stop,
                            )
                        }

                        uiState.armedInstruction?.let { armed ->
                            ArmedInstructionPill(
                                phrase = armed,
                                onOpenPicker = { showQuickPhrasesSheet = true },
                                onClear = onClearArmedInstruction,
                            )
                        }

                        FloatingComposerDock(
                            uiState = uiState,
                            backdropState = chatBackdropState,
                            dismissKeyboardOnSend = dismissKeyboardOnSend,
                            onDraftChanged = onDraftChanged,
                            onLaunchPhotoPicker = { showAttachSheet = true },
                            onSelectCaptureShortcut = { action ->
                                when (action) {
                                    CaptureShortcutAction.CAMERA -> launchCameraCapture()
                                    CaptureShortcutAction.PHOTO_LIBRARY -> launchPhotoLibrary()
                                    CaptureShortcutAction.FILES -> launchFilePicker()
                                }
                            },
                            onToggleReadingMode = toggleReadingMode,
                            onOpenQuickPhrases = { showQuickPhrasesSheet = true },
                            onAttachPhotos = onAttachPhotos,
                            onRemoveAttachment = onRemoveAttachment,
                            onStartDictation = startDictation,
                            onSlideLockDictation = { dictationEngine.setLocked(true) },
                            onSlideCancelDictation = { dictationEngine.cancel() },
                            onHoldReleaseDictation = { dictationEngine.pause() },
                            onSendPrompt = { queued ->
                                if (!queued) {
                                    isPinnedToBottom = true
                                    hasNewReplyBelow = false
                                    requestScrollToBottom(animated = true, startSettleWindow = true)
                                }
                                onSendPrompt(null, queued)
                            },
                            onSteerTurn = {
                                isPinnedToBottom = true
                                hasNewReplyBelow = false
                                requestScrollToBottom(animated = true, startSettleWindow = true)
                                onSteerTurn()
                            },
                            onStopTurn = onStopTurn,
                            onRequestUndo = { showUndoConfirmDialog = true },
                            onResumeHeldQueue = onResumeHeldQueue,
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isReadingMode,
                enter = if (preferInstantJump) {
                    EnterTransition.None
                } else {
                    fadeIn(animationSpec = HyloMotion.effectsDefault()) +
                        scaleIn(initialScale = 0.92f, animationSpec = HyloMotion.effectsFast())
                },
                exit = if (preferInstantJump) {
                    ExitTransition.None
                } else {
                    fadeOut(animationSpec = HyloMotion.effectsFast()) +
                        scaleOut(targetScale = 0.92f, animationSpec = HyloMotion.effectsFast())
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(
                        end = if (isExpandedWidth) 20.dp else 16.dp,
                        bottom = 16.dp,
                    ),
            ) {
                ReadingModeExitPill(
                    onExit = { isReadingMode = false },
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        bottom = if (isReadingMode) {
                            76.dp
                        } else {
                            val jumpClearance = if (showJumpToBottom || hasNewReplyBelow) 56.dp else 0.dp
                            with(density) { dockHeightPx.toDp() + 12.dp }.coerceAtLeast(96.dp) + jumpClearance
                        },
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
                launchCameraCapture()
            },
            onPickPhotos = {
                showAttachSheet = false
                launchPhotoLibrary()
            },
            onPickFiles = {
                showAttachSheet = false
                launchFilePicker()
            },
            onOpenQuickPhrases = {
                showAttachSheet = false
                showQuickPhrasesSheet = true
            },
            onDismiss = { showAttachSheet = false },
        )
    }

    if (showQuickPhrasesSheet) {
        QuickPhrasesSheet(
            phrases = uiState.quickPhrases,
            armedInstructionId = uiState.armedInstruction?.id,
            onSelectPhrase = { phrase ->
                showQuickPhrasesSheet = false
                onApplyQuickPhrase(phrase)
            },
            onSavePhrase = onSaveQuickPhrase,
            onDeletePhrase = onDeleteQuickPhrase,
            onTogglePin = onTogglePinQuickPhrase,
            onMovePhrase = onMoveQuickPhrase,
            onDismiss = { showQuickPhrasesSheet = false },
        )
    }

    if (showStarredMessagesSheet) {
        val loadedIds = remember(uiState.messageIdsByItemKey) { uiState.messageIdsByItemKey.values.toSet() }
        StarredMessagesSheet(
            title = "Starred in chat",
            subtitle = if (uiState.sessionStarredMessages.isEmpty()) {
                "Save important turns from this conversation"
            } else {
                "${uiState.sessionStarredMessages.size} starred in this chat"
            },
            favorites = uiState.sessionStarredMessages,
            showSessionTitle = false,
            isMessageLoadedInCurrentThread = { record -> record.messageId in loadedIds },
            onJumpToMessage = { record ->
                val targetIdx = uiState.timeline.indexOfFirst { item ->
                    uiState.messageIdsByItemKey[item.itemKey] == record.messageId ||
                        (record.rowId != null && (item as? TimelineItem.UserMessage)?.rowId == record.rowId)
                }
                if (targetIdx >= 0) {
                    showStarredMessagesSheet = false
                    requestScrollToIndex(headerOffset + targetIdx, animated = !preferInstantJump)
                }
            },
            onOpenSession = null,
            onUnstar = onUnstarMessage,
            onDismiss = { showStarredMessagesSheet = false },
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
            onCompactContext = onCompactContext,
            onDismiss = { showUsageSheet = false },
        )
    }

    if (showCheckpointsSheet) {
        CheckpointsSheet(
            rollbackState = uiState.rollbackState,
            isLoading = uiState.isLoadingCheckpoints,
            isRestoring = uiState.isRestoringCheckpoint,
            isRunning = uiState.isRunning,
            onLoadCheckpointDiff = onLoadCheckpointDiff,
            onRestoreCheckpoint = onRestoreCheckpoint,
            onDismiss = { showCheckpointsSheet = false },
        )
    }

    if (showUndoConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showUndoConfirmDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.chat_thread_undo_turn_title),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.chat_thread_undo_turn_body),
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
                    Text(stringResource(R.string.chat_thread_undo_turn_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showUndoConfirmDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }

    val pendingRewind = pendingRewindConfirmation
    if (pendingRewind != null) {
        val rewindWarningText = when (pendingRewind.subsequentTurnCount) {
            0 -> stringResource(R.string.chat_thread_rewind_warning_zero)
            else -> pluralStringResource(
                R.plurals.chat_thread_rewind_warning_turns,
                pendingRewind.subsequentTurnCount,
                pendingRewind.subsequentTurnCount,
            )
        }
        AlertDialog(
            onDismissRequest = { pendingRewindConfirmation = null },
            modifier = Modifier.testTag(ChatTestTags.CHAT_REWIND_CONFIRM_DIALOG),
            title = {
                Text(
                    text = stringResource(R.string.chat_thread_rewind_title),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = rewindWarningText,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            pendingRewindConfirmation = null
                            onRewindToUserMessage(pendingRewind.rowId, pendingRewind.promptText)
                        },
                        enabled = !uiState.isRunning,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CHAT_REWIND_CONFIRM_BUTTON),
                    ) {
                        Text(stringResource(R.string.chat_thread_rewind_confirm))
                    }
                    FilledTonalButton(
                        onClick = {
                            pendingRewindConfirmation = null
                            val branchAtRow = onBranchFromMessage
                            if (branchAtRow != null) {
                                branchAtRow(pendingRewind.rowId, pendingRewind.promptText)
                            } else {
                                onBranchSession()
                            }
                        },
                        enabled = !uiState.isRunning,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CHAT_REWIND_BRANCH_BUTTON),
                    ) {
                        Text(stringResource(R.string.chat_thread_branch_instead))
                    }
                    TextButton(
                        onClick = { pendingRewindConfirmation = null },
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CHAT_REWIND_CANCEL_BUTTON),
                    ) {
                        Text(stringResource(R.string.action_cancel))
                    }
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

    if (showSaveAsRoutineSheet) {
        val initialPrompt = remember(uiState.timeline) {
            (uiState.timeline.lastOrNull { it is TimelineItem.UserMessage && it.text.isNotBlank() } as? TimelineItem.UserMessage)
                ?.text
                .orEmpty()
        }
        val initialName = uiState.sessionTitle
            .takeIf { it.isNotBlank() && !it.equals("New chat", ignoreCase = true) }
            .orEmpty()
        SaveTaskAsRoutineSheet(
            initialName = initialName,
            initialPrompt = initialPrompt,
            defaultProfileName = uiState.profileName,
            availableProfiles = uiState.availableProfiles.map { it.profileName },
            onSaveTemplate = { template ->
                showSaveAsRoutineSheet = false
                onSaveTaskAsTemplate(template)
                coroutineScope.launch {
                    snackbarHostState.showSnackbar(
                        message = "Saved routine template '${template.name}'",
                        duration = SnackbarDuration.Short,
                    )
                }
            },
            onScheduleAsCron = { name, prompt, profileName ->
                showSaveAsRoutineSheet = false
                onScheduleTaskAsCron(name, prompt, profileName)
            },
            onDismiss = { showSaveAsRoutineSheet = false },
        )
    }

    if (showModelPickerSheet) {
        val activeSheetProfile = uiState.availableProfiles.firstOrNull {
            it.profileName == uiState.profileName
        }
        val compactionCount = remember(uiState.timeline) {
            uiState.timeline.count { it is TimelineItem.CompactionDivider }
        }
        TwoStepModelEffortSheet(
            profileName = uiState.profileName,
            agentDisplayName = uiState.agentDisplayName,
            agentShapeId = uiState.agentShapeId,
            agentSeedColorArgb = activeSheetProfile?.seedColorArgb,
            workspaceLocation = uiState.formatHeaderLocation(showWorkspaceLocationInHeader),
            currentModel = uiState.modelLabel,
            activeProviderSlug = uiState.activeProviderSlug,
            currentModelCapabilities = uiState.currentModelCapabilities,
            currentReasoningEffort = uiState.reasoningEffort,
            currentReasoningWire = uiState.reasoningEffortWire,
            availableReasoningEfforts = uiState.availableReasoningEfforts,
            isSwitchingReasoning = uiState.isSwitchingReasoning,
            providers = uiState.modelProviders,
            starredModels = starredModels,
            usageSummary = uiState.usageSummary,
            compactionCount = compactionCount,
            isLoading = uiState.isLoadingModels,
            isSwitching = uiState.isSwitchingModel,
            initialOpenModelStep = modelPickerInitialStep,
            pendingDeferredSwitch = uiState.pendingDeferredSwitch,
            onDismissDeferredSwitch = onClearPendingDeferredSwitch,
            onRefresh = onRefreshModelOptions,
            onSelectModel = { modelId, providerSlug ->
                val runImmediate = modelPickerImmediateOnSelect
                modelPickerInitialStep = false
                modelPickerImmediateOnSelect = false
                showModelPickerSheet = false
                if (runImmediate) {
                    onSelectSessionModelImmediate(modelId, providerSlug)
                } else {
                    onSelectSessionModel(modelId, providerSlug)
                }
            },
            onSelectReasoningEffort = onSelectReasoningEffort,
            onToggleStarModel = onToggleStarModel,
            onOpenUsageDetails = {
                modelPickerInitialStep = false
                modelPickerImmediateOnSelect = false
                showModelPickerSheet = false
                showUsageSheet = true
                onLoadContextBreakdown()
            },
            onSwitchAgent = {
                modelPickerInitialStep = false
                modelPickerImmediateOnSelect = false
                showModelPickerSheet = false
                onOpenAgentSwitcher()
            },
            onOpenRename = { showRenameDialog = true },
            onDismiss = {
                modelPickerInitialStep = false
                modelPickerImmediateOnSelect = false
                showModelPickerSheet = false
            },
        )
    }

    val pendingExpensiveConfirm = uiState.pendingExpensiveModelConfirmation
    if (pendingExpensiveConfirm != null) {
        AlertDialog(
            onDismissRequest = onDismissExpensiveModelSwitch,
            title = {
                Text(
                    text = stringResource(R.string.chat_thread_confirm_model_switch_title),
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
                    Text(stringResource(R.string.chat_thread_switch_for_this_chat))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissExpensiveModelSwitch,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.action_cancel))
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

private data class PendingRewindConfirmation(
    val rowId: Long,
    val promptText: String,
    val subsequentTurnCount: Int,
)

internal fun countSubsequentTurnsForRewind(
    timeline: List<TimelineItem>,
    targetItemKey: String,
): Int {
    val targetIndex = timeline.indexOfFirst { it.itemKey == targetItemKey }
    if (targetIndex < 0) return 0
    return timeline
        .drop(targetIndex + 1)
        .count { item ->
            item is TimelineItem.UserMessage || item is TimelineItem.AssistantTurn
        }
}

private data class ChatScrollRequest(
    val id: Int,
    val animated: Boolean,
    val expectedMinCount: Int,
)

private data class ChatJumpRequest(
    val id: Int,
    val targetListIndex: Int,
    val animated: Boolean,
)

private data class ChatBottomLayoutSnapshot(
    val request: ChatScrollRequest?,
    val jumpRequest: ChatJumpRequest?,
    val pinned: Boolean,
    val dragging: Boolean,
    val followGrowth: Boolean,
    val totalItems: Int,
    val latestExpectedCount: Int,
    val lastVisibleIndex: Int,
    val lastItemBottom: Int?,
    val visibleBottom: Int,
    val afterContentPadding: Int,
    val canScrollForward: Boolean,
)

private class SessionEpochTracker(
    var scope: String,
    var activeId: String?,
    var storedId: String?,
    var epoch: Int,
) {
    fun resolveEpoch(scope: String, activeId: String?, storedId: String?): Int {
        val curIds = setOfNotNull(
            activeId?.takeIf { it.isNotBlank() },
            storedId?.takeIf { it.isNotBlank() },
        )
        val prevIds = setOfNotNull(
            this.activeId?.takeIf { it.isNotBlank() },
            this.storedId?.takeIf { it.isNotBlank() },
        )
        val different = this.scope != scope ||
            (curIds.isNotEmpty() && prevIds.isNotEmpty() && curIds.none { it in prevIds })
        if (different) {
            epoch += 1
            this.scope = scope
            this.activeId = activeId
            this.storedId = storedId
        } else {
            this.scope = scope
            if (!activeId.isNullOrBlank()) this.activeId = activeId
            if (!storedId.isNullOrBlank()) this.storedId = storedId
        }
        return epoch
    }

    companion object {
        val Saver = listSaver<SessionEpochTracker, Any?>(
            save = { listOf(it.scope, it.activeId, it.storedId, it.epoch) },
            restore = { saved ->
                SessionEpochTracker(
                    scope = saved[0] as String,
                    activeId = saved[1] as String?,
                    storedId = saved[2] as String?,
                    epoch = saved[3] as Int,
                )
            },
        )
    }
}

private fun hairlineBorderColor(colorScheme: ColorScheme): Color =
    if (colorScheme.surface.luminance() < 0.5f) {
        Color.White.copy(alpha = 0.08f)
    } else {
        colorScheme.outlineVariant.copy(alpha = 0.52f)
    }

private fun secondaryMetaInk(colorScheme: ColorScheme): Color =
    colorScheme.onSurfaceVariant

private fun idleControlInk(colorScheme: ColorScheme): Color =
    colorScheme.onSurfaceVariant

private fun resolveActiveRunStatusLabel(uiState: ChatThreadUiState): String {
    uiState.waitElapsedSeconds?.let { elapsed ->
        return "Waiting for model… ${elapsed}s"
    }
    val activeTurn = uiState.timeline.lastOrNull {
        it is TimelineItem.AssistantTurn && it.isTurnStreaming
    } as? TimelineItem.AssistantTurn
    if (activeTurn != null) {
        val runningTools = activeTurn.parts
            .filterIsInstance<AssistantTurnPart.ToolGroup>()
            .flatMap { it.tools }
            .filter {
                it.status == ToolExecutionStatus.RUNNING ||
                    it.status == ToolExecutionStatus.GENERATING
            }
        if (runningTools.size > 1) {
            return "Running ${runningTools.size} tools…"
        }
        val activeTool = runningTools.lastOrNull()?.name?.trim().orEmpty()
        if (activeTool.isNotEmpty()) {
            return if (activeTool == "tool_call") "Running tool…" else "Running $activeTool…"
        }
        if (activeTurn.isReasoningStreaming) {
            return "Thinking…"
        }
    }
    return "Working…"
}

@Composable
private fun WaitAndStallStatusRail(
    elapsedSeconds: Int,
    isStalled: Boolean,
    fallbackLabel: String?,
    onTryFallback: () -> Unit,
    onSwitchModel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = HyloShapeTokens.Medium,
        color = colorScheme.surfaceContainerLow,
        contentColor = colorScheme.onSurface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isStalled) colorScheme.outline else hairlineBorderColor(colorScheme),
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.CHAT_WAIT_STATUS_RAIL),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (isStalled) 8.dp else 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HyloLoadingIndicator(
                    modifier = Modifier.size(14.dp),
                    contentDescription = stringResource(R.string.chat_thread_waiting_for_model_cd),
                )
                Text(
                    text = stringResource(R.string.chat_thread_waiting_for_model_elapsed, elapsedSeconds),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (isStalled) colorScheme.onSurface else secondaryMetaInk(colorScheme),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            if (isStalled) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (!fallbackLabel.isNullOrBlank()) {
                        FilledTonalButton(
                            onClick = onTryFallback,
                            shape = HyloShapeTokens.Full,
                            modifier = Modifier
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .testTag(ChatTestTags.CHAT_STALL_FALLBACK_BUTTON),
                        ) {
                            Text(
                                text = stringResource(R.string.chat_thread_try_fallback),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = onSwitchModel,
                        shape = HyloShapeTokens.Full,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CHAT_STALL_SWITCH_MODEL_BUTTON),
                    ) {
                        Text(
                            text = stringResource(R.string.chat_thread_switch_model),
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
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
    onOpenFindInChat: () -> Unit = {},
    onToggleReadingMode: () -> Unit = {},
    canOpenAsBubble: Boolean = false,
    onOpenAsBubble: () -> Unit = {},
    canSaveAsRoutine: Boolean = false,
    onSaveAsRoutine: () -> Unit = {},
    starredCount: Int = 0,
    onOpenStarredMessages: () -> Unit = {},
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
    val colorScheme = MaterialTheme.colorScheme
    val calmerMotion = LocalHyloCalmerMotion.current
    val locationSubtitle = uiState.formatHeaderLocation(showWorkspaceLocationInHeader)
    val metaInk = secondaryMetaInk(colorScheme)
    val displayedTitle = uiState.sessionTitle.ifBlank { "New chat" }
    val activeProfile = remember(uiState.availableProfiles, uiState.profileName) {
        uiState.availableProfiles.firstOrNull { it.profileName == uiState.profileName }
    }
    val providerBrand = remember(uiState.modelLabel, uiState.activeProviderSlug) {
        resolveModelProviderBrand(uiState.modelLabel, uiState.activeProviderSlug)
    }
    val botDisplayName = uiState.agentDisplayName.ifBlank { "Default" }
    val activeRunLabel = remember(uiState.isRunning, uiState.timeline) {
        if (uiState.isRunning) resolveActiveRunStatusLabel(uiState) else null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .padding(
                start = if (isExpandedWidth) 12.dp else 0.dp,
                end = if (isExpandedWidth) 16.dp else 0.dp,
                top = 2.dp,
                bottom = 2.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        if (showBackButton) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHAT_BACK_BUTTON),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.chat_thread_back_to_chats_cd),
                    tint = colorScheme.onSurface,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 56.dp)
                .clip(HyloShapeTokens.Medium)
                .combinedClickable(
                    role = Role.Button,
                    onClickLabel = "Bot info, model, and context",
                    onLongClickLabel = "Switch agent",
                    onClick = onOpenModelPicker,
                    onLongClick = onOpenAgentSwitcher,
                )
                .testTag(ChatTestTags.CHAT_MODEL_PICKER_BUTTON),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = if (showBackButton) 4.dp else 8.dp,
                        end = 4.dp,
                        top = 6.dp,
                        bottom = 6.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                BotAvatarWithProviderBadge(
                    displayName = botDisplayName,
                    shapeId = uiState.agentShapeId,
                    seedColorArgb = activeProfile?.seedColorArgb,
                    brand = providerBrand,
                    isRunning = uiState.isRunning,
                    avatarSize = 36.dp,
                    badgeSize = 16.dp,
                    showProviderBadge = true,
                    badgeTestTag = ChatTestTags.CHAT_PROVIDER_BADGE,
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        modifier = Modifier.heightIn(min = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = botDisplayName,
                            style = MaterialTheme.typography.titleMedium.copy(
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (uiState.isRunning) {
                            HyloLoadingIndicator(
                                modifier = Modifier.size(11.dp),
                                contentDescription = stringResource(R.string.chat_thread_active_run_cd),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = metaInk.copy(alpha = 0.72f),
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        if (!uiState.isCanonicalTeammateThread) {
                            val titleFadeInSpec = HyloMotion.effectsDefault<Float>()
                            val titleFadeOutSpec = HyloMotion.effectsFast<Float>()
                            AnimatedContent(
                                targetState = displayedTitle,
                                transitionSpec = {
                                    if (calmerMotion) {
                                        (EnterTransition.None togetherWith ExitTransition.None)
                                            .using(SizeTransform(clip = false))
                                    } else {
                                        (fadeIn(animationSpec = titleFadeInSpec) togetherWith
                                            fadeOut(animationSpec = titleFadeOutSpec))
                                            .using(SizeTransform(clip = false))
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .zIndex(1f),
                                label = "chatHeaderTitle",
                            ) { titleText ->
                                Text(
                                    text = titleText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = metaInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp),
                                )
                            }
                            if (!locationSubtitle.isNullOrBlank()) {
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = metaInk.copy(alpha = 0.55f),
                                )
                                Text(
                                    text = locationSubtitle,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    color = metaInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .widthIn(max = if (isExpandedWidth) 160.dp else 96.dp)
                                        .semantics(mergeDescendants = true) {}
                                        .testTag(ChatTestTags.CHAT_HEADER_LOCATION_SUBTITLE),
                                )
                            } else if (activeRunLabel != null) {
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = metaInk.copy(alpha = 0.55f),
                                )
                                Text(
                                    text = activeRunLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        } else {
                            val botRole = activeProfile?.botTitle?.trim()?.takeIf { it.isNotBlank() }
                            if (activeRunLabel != null) {
                                Text(
                                    text = activeRunLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (!locationSubtitle.isNullOrBlank()) {
                                    Text(
                                        text = "·",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = metaInk.copy(alpha = 0.55f),
                                    )
                                    Text(
                                        text = locationSubtitle,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = HyloMonoFontFamily,
                                        ),
                                        color = metaInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .widthIn(max = if (isExpandedWidth) 160.dp else 96.dp)
                                            .semantics(mergeDescendants = true) {}
                                            .testTag(ChatTestTags.CHAT_HEADER_LOCATION_SUBTITLE),
                                    )
                                }
                            } else if (botRole != null && !locationSubtitle.isNullOrBlank()) {
                                Text(
                                    text = botRole,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = metaInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Text(
                                    text = "·",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = metaInk.copy(alpha = 0.55f),
                                )
                                Text(
                                    text = locationSubtitle,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    color = metaInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .widthIn(max = if (isExpandedWidth) 160.dp else 96.dp)
                                        .semantics(mergeDescendants = true) {}
                                        .testTag(ChatTestTags.CHAT_HEADER_LOCATION_SUBTITLE),
                                )
                            } else if (!locationSubtitle.isNullOrBlank()) {
                                Text(
                                    text = locationSubtitle,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontFamily = HyloMonoFontFamily,
                                    ),
                                    color = metaInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .semantics(mergeDescendants = true) {}
                                        .testTag(ChatTestTags.CHAT_HEADER_LOCATION_SUBTITLE),
                                )
                            } else {
                                Text(
                                    text = botRole ?: stringResource(R.string.chat_thread_profile_handle, uiState.profileName),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = if (botRole == null) HyloMonoFontFamily else MaterialTheme.typography.bodySmall.fontFamily,
                                    ),
                                    color = metaInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        val isDarkTopBar = colorScheme.surface.luminance() < 0.5f
        val providerModelCd = stringResource(
            R.string.chat_thread_provider_model_and_thinking_cd,
            providerBrand.displayName,
        )
        Box(
            modifier = Modifier
                .size(HyloMotion.MinimumTouchTarget)
                .clip(HyloShapeTokens.Medium)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(R.string.chat_thread_model_and_thinking_action),
                    onClick = onOpenModelPicker,
                )
                .semantics {
                    contentDescription = providerModelCd
                }
                .testTag(ChatTestTags.CHAT_TOPBAR_PROVIDER_BUTTON),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = CircleShape,
                color = colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, hairlineBorderColor(colorScheme)),
                modifier = Modifier.size(32.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    ProviderLogoGlyph(
                        brand = providerBrand,
                        tint = providerBrand.accentColor(isDark = isDarkTopBar),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }

        Box {
            IconButton(
                onClick = { actionsMenuOpen = true },
                modifier = Modifier
                    .size(HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHAT_AGENT_OVERFLOW_AVATAR),
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.chat_thread_session_actions_cd, uiState.agentDisplayName),
                    tint = metaInk,
                    modifier = Modifier.size(20.dp),
                )
            }

            HyloSegmentedDropdownMenu(
                expanded = actionsMenuOpen,
                onDismissRequest = { actionsMenuOpen = false },
            ) {
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_model_thinking),
                    icon = Icons.Rounded.Tune,
                    onClick = {
                        actionsMenuOpen = false
                        onOpenModelPicker()
                    },
                )
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_chat_display),
                    icon = Icons.Rounded.Visibility,
                    modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_DISPLAY_SETTINGS),
                    onClick = {
                        actionsMenuOpen = false
                        onOpenDisplaySettings()
                    },
                )
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_reading_mode),
                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                    modifier = Modifier.testTag(ChatErgonomicsTestTags.CHAT_MENU_READING_MODE),
                    onClick = {
                        actionsMenuOpen = false
                        onToggleReadingMode()
                    },
                )
                if (canOpenAsBubble) {
                    HyloSegmentedMenuItem(
                        text = stringResource(R.string.chat_thread_menu_open_as_bubble),
                        icon = Icons.Rounded.ChatBubbleOutline,
                        enabled = !(uiState.storedSessionId ?: uiState.activeSessionId).isNullOrBlank(),
                        modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_OPEN_AS_BUBBLE),
                        onClick = {
                            actionsMenuOpen = false
                            onOpenAsBubble()
                        },
                    )
                }
                if (canSaveAsRoutine) {
                    HyloSegmentedMenuItem(
                        text = stringResource(R.string.chat_thread_menu_save_as_routine),
                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        enabled = uiState.timeline.any { it is TimelineItem.UserMessage && it.text.isNotBlank() },
                        modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_SAVE_AS_ROUTINE),
                        onClick = {
                            actionsMenuOpen = false
                            onSaveAsRoutine()
                        },
                    )
                }
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_find_in_chat),
                    icon = Icons.Rounded.Search,
                    modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_FIND_IN_CHAT),
                    onClick = {
                        actionsMenuOpen = false
                        onOpenFindInChat()
                    },
                )
                HyloSegmentedMenuItem(
                    text = if (starredCount > 0) {
                        stringResource(R.string.chat_thread_menu_starred_in_chat_count, starredCount)
                    } else {
                        stringResource(R.string.chat_thread_menu_starred_in_chat)
                    },
                    icon = Icons.Rounded.StarOutline,
                    modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_STARRED_MESSAGES),
                    onClick = {
                        actionsMenuOpen = false
                        onOpenStarredMessages()
                    },
                )
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_context_breakdown),
                    icon = Icons.Rounded.DataUsage,
                    onClick = {
                        actionsMenuOpen = false
                        onOpenUsageDetails()
                    },
                )
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_checkpoints),
                    icon = Icons.Rounded.History,
                    onClick = {
                        actionsMenuOpen = false
                        onOpenCheckpoints()
                    },
                )
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_branch_chat),
                    icon = Icons.AutoMirrored.Rounded.CallSplit,
                    enabled = uiState.timeline.isNotEmpty(),
                    onClick = {
                        actionsMenuOpen = false
                        onBranchSession()
                    },
                )
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_export_markdown),
                    icon = Icons.Rounded.Share,
                    enabled = uiState.timeline.isNotEmpty(),
                    onClick = {
                        actionsMenuOpen = false
                        onExportMarkdown()
                    },
                )
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_switch_agent),
                    icon = Icons.Rounded.SmartToy,
                    onClick = {
                        actionsMenuOpen = false
                        onOpenAgentSwitcher()
                    },
                )
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_rename_session),
                    icon = Icons.Rounded.Edit,
                    onClick = {
                        actionsMenuOpen = false
                        onOpenRename()
                    },
                )
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_undo_last_turn),
                    icon = Icons.AutoMirrored.Rounded.Undo,
                    enabled = !uiState.isRunning && uiState.timeline.isNotEmpty(),
                    onClick = {
                        actionsMenuOpen = false
                        onRequestUndo()
                    },
                )
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_archive),
                    icon = Icons.Rounded.Archive,
                    onClick = {
                        actionsMenuOpen = false
                        onArchiveSession()
                    },
                )
                HyloSegmentedMenuItem(
                    text = stringResource(R.string.chat_thread_menu_delete),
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

@Composable
private fun ChatInlineFindBar(
    query: String,
    counterLabel: String,
    hasMatches: Boolean,
    canLoadOlder: Boolean,
    isLoadingOlder: Boolean,
    isAutoSearchingOlder: Boolean,
    onQueryChanged: (String) -> Unit,
    onPreviousMatch: () -> Unit,
    onNextMatch: () -> Unit,
    onClose: () -> Unit,
    onLoadOlder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Column(
        modifier = modifier.testTag(ChatTestTags.CHAT_FIND_BAR),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            color = colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = HyloMotion.MinimumTouchTarget)
                    .padding(start = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 36.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.chat_thread_find_placeholder),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    val findInChatCd = stringResource(R.string.chat_thread_find_in_chat_cd)
                    BasicTextField(
                        value = query,
                        onValueChange = onQueryChanged,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(colorScheme.primary),
                        keyboardOptions = KeyboardOptions(
                            imeAction = ImeAction.Search,
                            capitalization = KeyboardCapitalization.None,
                        ),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (hasMatches) onNextMatch()
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                            .semantics { contentDescription = findInChatCd }
                            .testTag(ChatTestTags.CHAT_FIND_INPUT),
                    )
                }

                if (isAutoSearchingOlder) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(14.dp),
                        contentDescription = stringResource(R.string.chat_thread_searching_older_messages_cd),
                    )
                } else if (counterLabel.isNotEmpty()) {
                    Text(
                        text = counterLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = HyloMonoFontFamily,
                            fontFeatureSettings = "tnum",
                        ),
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .testTag(ChatTestTags.CHAT_FIND_COUNTER),
                    )
                }

                VerticalDivider(
                    modifier = Modifier
                        .height(20.dp)
                        .padding(horizontal = 2.dp),
                    thickness = 1.dp,
                    color = colorScheme.outlineVariant.copy(alpha = 0.45f),
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPreviousMatch,
                        enabled = hasMatches,
                        modifier = Modifier
                            .size(HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CHAT_FIND_PREV_BUTTON),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = stringResource(R.string.chat_thread_previous_match_cd),
                            tint = if (hasMatches) {
                                colorScheme.onSurfaceVariant
                            } else {
                                colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onNextMatch,
                        enabled = hasMatches,
                        modifier = Modifier
                            .size(HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CHAT_FIND_NEXT_BUTTON),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.chat_thread_next_match_cd),
                            tint = if (hasMatches) {
                                colorScheme.onSurfaceVariant
                            } else {
                                colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
                            },
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CHAT_FIND_CLOSE_BUTTON),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.chat_thread_close_find_bar_cd),
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        if (canLoadOlder) {
            Surface(
                onClick = onLoadOlder,
                enabled = !isLoadingOlder && !isAutoSearchingOlder,
                shape = HyloShapeTokens.Full,
                color = colorScheme.surfaceContainerLow,
                contentColor = colorScheme.onSurfaceVariant,
                border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
                modifier = Modifier.testTag(ChatTestTags.CHAT_FIND_LOAD_OLDER_BUTTON),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (isLoadingOlder || isAutoSearchingOlder) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(14.dp),
                            contentDescription = stringResource(R.string.chat_thread_loading_older_messages_cd),
                        )
                    }
                    Text(
                        text = if (isLoadingOlder || isAutoSearchingOlder) {
                            stringResource(R.string.chat_thread_loading_older_ellipsis)
                        } else {
                            stringResource(R.string.chat_thread_load_older_matches)
                        },
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = HyloMonoFontFamily,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private data class ChatStarterPrompt(
    val id: String,
    val title: String,
    val subtitle: String,
    val promptText: String,
    val icon: ImageVector,
)

private val DEFAULT_CHAT_STARTERS = listOf(
    ChatStarterPrompt(
        id = "briefing",
        title = "Daily briefing",
        subtitle = "Routines, inbox & open tasks",
        promptText = "Give me a quick status briefing on my workspace, recent routine updates, and anything needing my attention.",
        icon = Icons.Rounded.WbSunny,
    ),
    ChatStarterPrompt(
        id = "workspace",
        title = "Explore workspace",
        subtitle = "Map files & recent changes",
        promptText = "Inspect the current workspace, summarize the project structure, and highlight any recent changes or issues.",
        icon = Icons.Rounded.Code,
    ),
    ChatStarterPrompt(
        id = "plan",
        title = "Think through a plan",
        subtitle = "Break down a goal step by step",
        promptText = "Help me plan ",
        icon = Icons.Rounded.Lightbulb,
    ),
    ChatStarterPrompt(
        id = "commands",
        title = "Slash commands",
        subtitle = "Skills, tools & / shortcuts",
        promptText = "/",
        icon = Icons.Rounded.Terminal,
    ),
)

@Composable
private fun CachedTranscriptOfflineBanner(
    isConnected: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.testTag(ChatTestTags.CHAT_OFFLINE_CACHE_BANNER),
        shape = HyloShapeTokens.Medium,
        color = colorScheme.surfaceContainerHigh,
        contentColor = colorScheme.onSurfaceVariant,
        border = BorderStroke(1.dp, hairlineBorderColor(colorScheme)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = if (isConnected) Icons.Rounded.History else Icons.Rounded.CloudOff,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
                tint = colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (isConnected) {
                    stringResource(R.string.chat_thread_cached_refreshing)
                } else {
                    stringResource(R.string.chat_thread_cached_offline)
                },
                style = MaterialTheme.typography.labelMedium,
                color = colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onRetry,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.heightIn(min = 32.dp),
            ) {
                Text(
                    text = stringResource(R.string.chat_thread_refresh),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

@Composable
private fun ChatTranscriptErrorStage(
    errorMessage: String,
    minHeightDp: Dp,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val metaInk = secondaryMetaInk(colorScheme)
    Column(
        modifier = modifier
            .widthIn(max = 440.dp)
            .heightIn(min = minHeightDp)
            .testTag(ChatTestTags.CHAT_TRANSCRIPT_ERROR_STATE),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = HyloShapeTokens.Full,
            color = colorScheme.errorContainer.copy(alpha = 0.72f),
            contentColor = colorScheme.onErrorContainer,
            modifier = Modifier.size(52.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.CloudOff,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.chat_thread_load_error_title),
            style = MaterialTheme.typography.titleMedium,
            color = colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        val fallbackError = stringResource(R.string.chat_thread_load_error_fallback)
        Text(
            text = errorMessage.ifBlank { fallbackError },
            style = MaterialTheme.typography.bodyMedium,
            color = metaInk,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(modifier = Modifier.height(20.dp))
        FilledTonalButton(
            onClick = onRetry,
            shape = HyloShapeTokens.Full,
            modifier = Modifier
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .testTag(ChatTestTags.CHAT_TRANSCRIPT_RETRY_BUTTON),
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.chat_thread_retry))
        }
    }
}

@Composable
private fun ChatEmptyStage(
    uiState: ChatThreadUiState,
    showWorkspaceLocationInHeader: Boolean,
    minHeightDp: Dp,
    onPrefillPrompt: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val haptics = rememberHyloHaptics()
    val locationSubtitle = uiState.formatHeaderLocation(showWorkspaceLocationInHeader)
    val metaInk = secondaryMetaInk(colorScheme)
    val fillThumbZoneHeight = minHeightDp >= 280.dp
    val activeProfile = remember(uiState.availableProfiles, uiState.profileName) {
        uiState.availableProfiles.firstOrNull { it.profileName == uiState.profileName }
    }
    val bioText = activeProfile?.description?.trim()?.takeIf { it.isNotBlank() }
        ?: activeProfile?.botTitle?.trim()?.takeIf { it.isNotBlank() }
    val stageSubtitle = bioText ?: when {
        uiState.isCanonicalTeammateThread ->
            "Persistent teammate · @${uiState.profileName}"
        !locationSubtitle.isNullOrBlank() ->
            "Ready in $locationSubtitle"
        else ->
            "Ready on @${uiState.profileName}"
    }

    Column(
        modifier = modifier
            .widthIn(max = 560.dp)
            .then(
                if (fillThumbZoneHeight) {
                    Modifier.heightIn(min = minHeightDp)
                } else {
                    Modifier
                },
            )
            .testTag(ChatTestTags.CHAT_EMPTY_STAGE),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = if (fillThumbZoneHeight) {
            Arrangement.SpaceBetween
        } else {
            Arrangement.spacedBy(24.dp)
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = if (fillThumbZoneHeight) 56.dp else 12.dp,
                    start = 16.dp,
                    end = 16.dp,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stageSubtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = metaInk,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            DEFAULT_CHAT_STARTERS.forEach { starter ->
                Box(
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .clip(HyloShapeTokens.Full)
                        .clickable(role = Role.Button) {
                            haptics(HyloHapticEvent.TICK)
                            onPrefillPrompt(starter.promptText)
                        }
                        .testTag("${ChatTestTags.CHAT_STARTER_CARD_PREFIX}${starter.id}"),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = colorScheme.surfaceContainer,
                        contentColor = colorScheme.onSurface,
                        border = BorderStroke(1.dp, hairlineBorderColor(colorScheme)),
                        modifier = Modifier.height(38.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = starter.icon,
                                contentDescription = null,
                                tint = colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = starter.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UserPromptCapsule(
    item: TimelineItem.UserMessage,
    canRewind: Boolean = false,
    linkPreviewsEnabled: Boolean = true,
    isStarred: Boolean = false,
    isActiveFindMatch: Boolean = false,
    isFindFocusPulsing: Boolean = false,
    onCopy: () -> Unit = {},
    onToggleStar: () -> Unit = {},
    onEditAndRewind: (Long) -> Unit = {},
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val readingMetrics = resolveReadingMetrics(LocalChatReadingTypography.current)
    val cardShape = RoundedCornerShape(
        topStart = HyloShapeTokens.ExtraSmallRadius,
        topEnd = HyloShapeTokens.LargeRadius,
        bottomEnd = HyloShapeTokens.LargeRadius,
        bottomStart = HyloShapeTokens.ExtraSmallRadius,
    )
    val accentRailColor = colorScheme.primary
    val defaultBorderColor = colorScheme.primary.copy(alpha = if (isDark) 0.40f else 0.30f)
    val animatedBorderColor by animateColorAsState(
        targetValue = when {
            isFindFocusPulsing -> colorScheme.primary
            isActiveFindMatch -> colorScheme.primary.copy(alpha = 0.78f)
            else -> defaultBorderColor
        },
        animationSpec = HyloMotion.effectsFast(),
        label = "user_find_focus_border",
    )
    val borderWidth = if (isFindFocusPulsing) 2.dp else if (isActiveFindMatch) 1.5.dp else 1.dp
    var justCopied by remember(item.itemKey) { mutableStateOf(false) }
    var actionsExpanded by remember(item.itemKey) { mutableStateOf(false) }
    LaunchedEffect(justCopied) {
        if (justCopied) {
            delay(1_500L)
            justCopied = false
        }
    }
    val structuredDoc = remember(item.text) { StructuredPromptParser.parse(item.text) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .clickable(
                    onClickLabel = "Toggle prompt actions",
                    enabled = item.text.isNotBlank(),
                ) { actionsExpanded = !actionsExpanded }
                .testTag("${ChatTestTags.CHAT_USER_CAPSULE_PREFIX}${item.itemKey}"),
            shape = cardShape,
            color = colorScheme.primaryContainer,
            contentColor = colorScheme.onPrimaryContainer,
            border = BorderStroke(borderWidth, animatedBorderColor),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithContent {
                        drawContent()
                        val railPx = 3.5.dp.toPx()
                        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - railPx else 0f
                        drawRect(
                            color = accentRailColor,
                            topLeft = Offset(x, 0f),
                            size = Size(railPx, size.height),
                        )
                    },
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val userProfile = LocalUserProfile.current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 20.dp)
                            .testTag("${ChatTestTags.CHAT_USER_HEADER_PREFIX}${item.itemKey}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        UserProfileAvatar(
                            avatarFilePath = userProfile.avatarFilePath,
                            size = 20.dp,
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary,
                        )
                        Text(
                            text = userProfile.resolvedDisplayName,
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            color = colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        if (item.isSteer) {
                            Surface(
                                shape = HyloShapeTokens.Full,
                                color = colorScheme.primary.copy(alpha = if (isDark) 0.24f else 0.16f),
                                contentColor = colorScheme.onPrimaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.chat_thread_steered_badge),
                                    style = MaterialTheme.typography.labelSmallEmphasized,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (isStarred) {
                            Icon(
                                imageVector = Icons.Rounded.Star,
                                contentDescription = stringResource(R.string.chat_thread_starred_prompt_cd),
                                tint = colorScheme.tertiary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }

                    if (item.attachments.isNotEmpty()) {
                        val mediaLoader = LocalGatewayMediaLoader.current
                        val mediaScope = LocalGatewayMediaScope.current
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

                                var loadedMedia by remember(att.path, mediaLoader, mediaScope) {
                                    mutableStateOf<DecodedGatewayMedia?>(null)
                                }
                                var showLightbox by remember(att.path) { mutableStateOf(false) }

                                if (isImage && mediaLoader != null) {
                                    LaunchedEffect(att.path, mediaLoader, mediaScope) {
                                        loadedMedia = mediaLoader.loadMedia(att.path, mediaScope)
                                    }
                                }

                                val media = loadedMedia
                                if (media != null) {
                                    Surface(
                                        shape = HyloShapeTokens.Medium,
                                        color = colorScheme.surface.copy(alpha = if (isDark) 0.35f else 0.65f),
                                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.28f)),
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
                                    val chipContext = LocalContext.current
                                    val chipScope = rememberCoroutineScope()
                                    var openingFile by remember(att.path) { mutableStateOf(false) }
                                    Surface(
                                        shape = HyloShapeTokens.Medium,
                                        color = colorScheme.surface.copy(alpha = if (isDark) 0.35f else 0.65f),
                                        contentColor = colorScheme.onPrimaryContainer,
                                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.28f)),
                                        modifier = Modifier
                                            .clip(HyloShapeTokens.Medium)
                                            .then(
                                                if (!isImage && mediaLoader != null) {
                                                    Modifier.clickable(
                                                        enabled = !openingFile,
                                                        role = Role.Button,
                                                        onClickLabel = "Open $fileName",
                                                    ) {
                                                        chipScope.launch {
                                                            openingFile = true
                                                            try {
                                                                val downloaded = mediaLoader.loadFile(att.path, mediaScope)
                                                                if (downloaded != null) {
                                                                    openDownloadedGatewayFile(chipContext, downloaded)
                                                                }
                                                            } finally {
                                                                openingFile = false
                                                            }
                                                        }
                                                    }
                                                } else {
                                                    Modifier
                                                },
                                            ),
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

                    if (item.text.isNotBlank()) {
                        SelectionContainer {
                            if (structuredDoc != null) {
                                StructuredPromptContent(
                                    document = structuredDoc,
                                    contentColor = colorScheme.onPrimaryContainer,
                                    metaColor = colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
                                    dividerColor = colorScheme.primary.copy(alpha = if (isDark) 0.35f else 0.28f),
                                )
                            } else {
                                val findHighlight = LocalChatFindHighlight.current
                                val findHighlightStyle = rememberChatFindHighlightSpanStyle(
                                    isActiveMatchItem = findHighlight.isActiveMatchItem,
                                    onPrimaryContainerSurface = true,
                                )
                                val promptText = remember(item.text, findHighlight, findHighlightStyle) {
                                    if (findHighlight.isActive) {
                                        applyFindHighlights(item.text, findHighlight.query, findHighlightStyle)
                                    } else {
                                        AnnotatedString(item.text)
                                    }
                                }
                                Text(
                                    text = promptText,
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = readingMetrics.bodySizeSp.sp,
                                        lineHeight = (readingMetrics.bodySizeSp * 1.45f).sp,
                                    ),
                                    color = colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                }
            }
        }

        ChatLinkPreviewStrip(
            text = item.text,
            enabled = linkPreviewsEnabled,
            modifier = Modifier.fillMaxWidth(),
        )

        AnimatedVisibility(
            visible = actionsExpanded && item.text.isNotBlank(),
            enter = chatSmoothExpandEnter(),
            exit = chatSmoothExpandExit(),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        justCopied = true
                        onCopy()
                    },
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag("${ChatTestTags.CHAT_COPY_MESSAGE_PREFIX}${item.itemKey}"),
                ) {
                    Icon(
                        imageVector = if (justCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.chat_thread_copy_prompt_cd),
                        tint = if (justCopied) LocalHyloSemanticColors.current.success else secondaryMetaInk(colorScheme),
                        modifier = Modifier.size(16.dp),
                    )
                }
                val starHaptics = rememberHyloHaptics()
                IconButton(
                    onClick = {
                        starHaptics(if (isStarred) HyloHapticEvent.TOGGLE_OFF else HyloHapticEvent.TOGGLE_ON)
                        onToggleStar()
                    },
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag("${ChatTestTags.CHAT_STAR_MESSAGE_PREFIX}${item.itemKey}"),
                ) {
                    Icon(
                        imageVector = if (isStarred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = if (isStarred) {
                            stringResource(R.string.chat_thread_unstar_prompt_cd)
                        } else {
                            stringResource(R.string.chat_thread_star_prompt_cd)
                        },
                        tint = if (isStarred) colorScheme.tertiary else secondaryMetaInk(colorScheme),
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
                            contentDescription = stringResource(R.string.chat_thread_rewind_edit_prompt_cd),
                            tint = secondaryMetaInk(colorScheme),
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

private val ROUTE_COLUMN_SPLIT_REGEX = Regex("""\s{2,}""")

@Composable
private fun StructuredPromptContent(
    document: StructuredPromptDocument,
    modifier: Modifier = Modifier,
    contentColor: Color = LocalContentColor.current,
    metaColor: Color = contentColor.copy(alpha = 0.82f),
    dividerColor: Color = hairlineBorderColor(MaterialTheme.colorScheme),
) {
    val findHighlight = LocalChatFindHighlight.current
    val findHighlightStyle = rememberChatFindHighlightSpanStyle(
        isActiveMatchItem = findHighlight.isActiveMatchItem,
        onPrimaryContainerSurface = true,
    )
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        document.entries.forEachIndexed { idx, entry ->
            when (entry) {
                is StructuredPromptEntry.Section -> {
                    if (idx > 0) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = dividerColor,
                        )
                    }
                    val sectionText = remember(entry.title, findHighlight, findHighlightStyle) {
                        val upper = entry.title.uppercase(Locale.ROOT)
                        if (findHighlight.isActive) applyFindHighlights(upper, findHighlight.query, findHighlightStyle) else AnnotatedString(upper)
                    }
                    Text(
                        text = sectionText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = HyloMonoFontFamily,
                            letterSpacing = 0.6.sp,
                        ),
                        color = metaColor,
                    )
                }

                is StructuredPromptEntry.KeyValue -> {
                    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text(
                            text = entry.key.uppercase(Locale.ROOT),
                            style = MaterialTheme.typography.labelSmall,
                            color = metaColor,
                        )
                        val valueText = remember(entry.value, findHighlight, findHighlightStyle) {
                            if (findHighlight.isActive) applyFindHighlights(entry.value, findHighlight.query, findHighlightStyle) else AnnotatedString(entry.value)
                        }
                        Text(
                            text = valueText,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = if (entry.isMonospace) {
                                    HyloMonoFontFamily
                                } else {
                                    MaterialTheme.typography.bodyMedium.fontFamily
                                },
                                fontFeatureSettings = if (entry.isMonospace) "tnum" else null,
                            ),
                            color = contentColor,
                        )
                    }
                }

                is StructuredPromptEntry.RouteLine -> {
                    val columns = remember(entry.text) {
                        entry.text.split(ROUTE_COLUMN_SPLIT_REGEX)
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                    }
                    if (columns.size == 2) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val col0 = remember(columns[0], findHighlight, findHighlightStyle) {
                                if (findHighlight.isActive) applyFindHighlights(columns[0], findHighlight.query, findHighlightStyle) else AnnotatedString(columns[0])
                            }
                            val col1 = remember(columns[1], findHighlight, findHighlightStyle) {
                                if (findHighlight.isActive) applyFindHighlights(columns[1], findHighlight.query, findHighlightStyle) else AnnotatedString(columns[1])
                            }
                            Text(
                                text = col0,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = HyloMonoFontFamily,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = contentColor,
                            )
                            Text(
                                text = col1,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = HyloMonoFontFamily,
                                    fontFeatureSettings = "tnum",
                                ),
                                color = metaColor,
                            )
                        }
                    } else {
                        val routeText = remember(entry.text, findHighlight, findHighlightStyle) {
                            if (findHighlight.isActive) applyFindHighlights(entry.text, findHighlight.query, findHighlightStyle) else AnnotatedString(entry.text)
                        }
                        Text(
                            text = routeText,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = HyloMonoFontFamily,
                                fontFeatureSettings = "tnum",
                            ),
                            color = contentColor,
                        )
                    }
                }

                is StructuredPromptEntry.PlainLine -> {
                    val plainText = remember(entry.text, findHighlight, findHighlightStyle) {
                        if (findHighlight.isActive) applyFindHighlights(entry.text, findHighlight.query, findHighlightStyle) else AnnotatedString(entry.text)
                    }
                    Text(
                        text = plainText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = contentColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun PendingOutboxCapsule(
    entity: PendingSubmissionEntity,
    isConnected: Boolean,
    onRetry: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val readingMetrics = resolveReadingMetrics(LocalChatReadingTypography.current)
    val cardShape = RoundedCornerShape(
        topStart = HyloShapeTokens.ExtraSmallRadius,
        topEnd = HyloShapeTokens.LargeRadius,
        bottomEnd = HyloShapeTokens.LargeRadius,
        bottomStart = HyloShapeTokens.ExtraSmallRadius,
    )
    val accentRailColor = colorScheme.primary

    Surface(
        onClick = onRetry,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = 0.84f }
            .testTag("${ChatTestTags.CHAT_PENDING_CAPSULE_PREFIX}${entity.submissionId}"),
        shape = cardShape,
        color = colorScheme.primaryContainer,
        contentColor = colorScheme.onPrimaryContainer,
        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = if (isDark) 0.40f else 0.30f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithContent {
                    drawContent()
                    val railPx = 3.5.dp.toPx()
                    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - railPx else 0f
                    drawRect(
                        color = accentRailColor,
                        topLeft = Offset(x, 0f),
                        size = Size(railPx, size.height),
                    )
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 14.dp, top = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val userProfile = LocalUserProfile.current
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    UserProfileAvatar(
                        avatarFilePath = userProfile.avatarFilePath,
                        size = 20.dp,
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary,
                    )
                    Text(
                        text = userProfile.resolvedDisplayName,
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Surface(
                        shape = HyloShapeTokens.Full,
                        color = colorScheme.surface.copy(alpha = if (isDark) 0.35f else 0.65f),
                        border = BorderStroke(1.dp, colorScheme.primary.copy(alpha = 0.28f)),
                    ) {
                        Text(
                            text = if (isConnected) {
                                stringResource(R.string.chat_thread_sending)
                            } else {
                                stringResource(R.string.chat_thread_waiting_to_reconnect)
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            color = colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
                Text(
                    text = entity.text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = readingMetrics.bodySizeSp.sp,
                        lineHeight = (readingMetrics.bodySizeSp * 1.45f).sp,
                    ),
                    color = colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

internal fun buildAssistantCopyableText(
    isTurnStreaming: Boolean,
    proseSegments: List<AssistantTurnPart.ProseSegment>,
): String {
    if (isTurnStreaming) return ""
    return proseSegments
        .joinToString("\n\n") { it.rawText.trim() }
        .trim()
}

@Composable
internal fun AssistantTurnBlock(
    turn: TimelineItem.AssistantTurn,
    sessionId: String,
    genUiTarget: GenUiGatewayTarget?,
    genUiRepository: GenUiBoardRepository,
    genUiLivingRegistry: GenUiLivingBoardRegistry,
    availableProfiles: List<AgentProfileEntity> = emptyList(),
    activeSubagents: List<SubagentSnapshot> = emptyList(),
    onLoadSubagentTail: (suspend (String) -> SubagentTailResult?)? = null,
    onStopSubagent: ((String) -> Unit)? = null,
    onSteerSubagent: ((String, String) -> Unit)? = null,
    onOpenChildSession: ((String, String) -> Unit)? = null,
    onLoadFullToolOutput: ((ToolCallItem) -> Unit)? = null,
    agentDisplayName: String = "",
    agentShapeId: AgentShapeId = AgentShapeId.DEFAULT,
    agentSeedColorArgb: Int? = null,
    isExpandedWidth: Boolean = false,
    isLatestAssistantTurn: Boolean = false,
    canRegenerate: Boolean = false,
    chatStyle: ChatStyle = ChatStyle.STANDARD,
    streamReplies: Boolean = true,
    displaySettings: EffectiveChatDisplaySettings = EffectiveChatDisplaySettings(),
    isStarred: Boolean = false,
    isActiveFindMatch: Boolean = false,
    isFindFocusPulsing: Boolean = false,
    onCopyTurn: (String) -> Unit = {},
    onToggleStar: () -> Unit = {},
    isSpeakingThisTurn: Boolean = false,
    onToggleReadAloud: (String) -> Unit = {},
    onRegenerate: () -> Unit = {},
    onSendGenUiPrompt: (String) -> Unit,
    onPrefillComposer: (String) -> Unit,
    onJumpToOwner: (String) -> Unit,
    pinnedBoards: PinnedBoardsChatBindings? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val hasVisibleReasoning = displaySettings.showThinking &&
        (turn.reasoning.isNotBlank() || turn.isReasoningStreaming)
    val toolGroups = remember(turn.parts) {
        turn.parts.filterIsInstance<AssistantTurnPart.ToolGroup>()
    }
    val visibleToolGroups = if (displaySettings.showToolCalls) toolGroups else emptyList()
    val regularToolGroups = remember(visibleToolGroups) {
        visibleToolGroups.flatMap { group ->
            val chunks = splitToolGroupChunks(group.tools)
            chunks.mapIndexedNotNull { chunkIdx, chunk ->
                when (chunk) {
                    is ToolGroupChunk.Ping, is ToolGroupChunk.Delegate -> null
                    is ToolGroupChunk.Regular -> AssistantTurnPart.ToolGroup(
                        partId = if (chunks.size == 1) group.partId else "${group.partId}_c$chunkIdx",
                        tools = chunk.tools,
                    )
                }
            }
        }
    }
    val proseSegments = remember(turn.parts) {
        turn.parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
    }
    val hasAnswerContent = proseSegments.any { it.rawText.isNotBlank() } ||
        turn.parts.any { it is AssistantTurnPart.PluginBoard }
    val shouldBufferReply = !streamReplies && turn.isTurnStreaming
    val shouldFoldFinishedActivity = displaySettings.foldFinishedTurns &&
        !turn.isTurnStreaming &&
        hasAnswerContent &&
        (hasVisibleReasoning || regularToolGroups.isNotEmpty())
    val copyableText = remember(
        turn.isTurnStreaming,
        if (turn.isTurnStreaming) Unit else proseSegments,
    ) {
        buildAssistantCopyableText(
            isTurnStreaming = turn.isTurnStreaming,
            proseSegments = proseSegments,
        )
    }
    var justCopiedTurn by remember(turn.itemKey) { mutableStateOf(false) }
    var revealOlderActions by remember(turn.itemKey) { mutableStateOf(false) }
    LaunchedEffect(justCopiedTurn) {
        if (justCopiedTurn) {
            delay(1_500L)
            justCopiedTurn = false
        }
    }
    val showActionRow = !turn.isTurnStreaming &&
        copyableText.isNotEmpty() &&
        (isLatestAssistantTurn || revealOlderActions)
    val focusShape = RoundedCornerShape(16.dp)
    val findFocusBorderColor by animateColorAsState(
        targetValue = when {
            isFindFocusPulsing -> colorScheme.primary
            isActiveFindMatch -> colorScheme.primaryContainer
            else -> Color.Transparent
        },
        animationSpec = HyloMotion.effectsFast(),
        label = "assistant_find_focus_border",
    )
    val findFocusContainerColor by animateColorAsState(
        targetValue = when {
            isFindFocusPulsing -> colorScheme.primaryContainer.copy(alpha = 0.20f)
            isActiveFindMatch -> colorScheme.surfaceContainer.copy(alpha = 0.65f)
            else -> Color.Transparent
        },
        animationSpec = HyloMotion.effectsFast(),
        label = "assistant_find_focus_bg",
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isActiveFindMatch || isFindFocusPulsing) {
                    Modifier
                        .clip(focusShape)
                        .background(findFocusContainerColor, focusShape)
                        .border(
                            width = if (isFindFocusPulsing) 1.5.dp else 1.dp,
                            color = findFocusBorderColor,
                            shape = focusShape,
                        )
                        .padding(12.dp)
                } else {
                    Modifier
                },
            )
            .then(
                if (!isLatestAssistantTurn && !turn.isTurnStreaming && copyableText.isNotEmpty()) {
                    Modifier.clickable(
                        interactionSource = null,
                        indication = null,
                        onClickLabel = "Toggle message actions",
                    ) {
                        revealOlderActions = !revealOlderActions
                    }
                } else {
                    Modifier
                },
            )
            .testTag("${ChatTestTags.CHAT_ASSISTANT_TURN_PREFIX}${turn.itemKey}"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val resolvedAgentName = agentDisplayName.ifBlank { "Agent" }
        val (badgeContainer, badgeContent) = rememberAgentAvatarColors(
            seedColorArgb = agentSeedColorArgb,
            fallbackContainer = colorScheme.primaryContainer,
            fallbackContent = colorScheme.onPrimaryContainer,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 20.dp)
                .testTag("${ChatTestTags.CHAT_ASSISTANT_HEADER_PREFIX}${turn.itemKey}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            AgentPolygonBadge(
                shapeId = agentShapeId,
                monogram = resolvedAgentName.take(1).uppercase(Locale.ROOT),
                active = turn.isTurnStreaming,
                visualSize = 18.dp,
                containerColor = badgeContainer,
                contentColor = badgeContent,
            )
            Text(
                text = resolvedAgentName,
                style = MaterialTheme.typography.labelMediumEmphasized,
                color = colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (isStarred) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = stringResource(R.string.chat_thread_starred_response_cd),
                    tint = colorScheme.tertiary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }

        if (shouldFoldFinishedActivity) {
            FoldedTurnActivityRow(
                turnKey = turn.itemKey,
                reasoningText = if (displaySettings.showThinking) turn.reasoning else "",
                toolGroups = regularToolGroups,
                onLoadFullToolOutput = onLoadFullToolOutput,
            )
        } else if (hasVisibleReasoning || regularToolGroups.isNotEmpty()) {
            UnifiedTurnProcessRail(
                turnKey = turn.itemKey,
                reasoningText = if (displaySettings.showThinking) turn.reasoning else "",
                isReasoningStreaming = displaySettings.showThinking && turn.isReasoningStreaming,
                toolGroups = regularToolGroups,
                onLoadFullToolOutput = onLoadFullToolOutput,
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
                                            shape = HyloShapeTokens.Large,
                                            color = colorScheme.surfaceContainer,
                                            contentColor = colorScheme.onSurface,
                                            border = BorderStroke(
                                                1.dp,
                                                hairlineBorderColor(colorScheme),
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("${ChatTestTags.CHAT_ASSISTANT_BUBBLE_PREFIX}${part.partId}_$segIdx"),
                                        ) {
                                            MarkdownContent(
                                                markdown = segment.text,
                                                keyPrefix = "${part.partId}_md_$segIdx",
                                                linkPreviewsEnabled = displaySettings.showLinkPreviews,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            )
                                        }
                                    } else {
                                        MarkdownContent(
                                            markdown = segment.text,
                                            keyPrefix = "${part.partId}_md_$segIdx",
                                            linkPreviewsEnabled = displaySettings.showLinkPreviews,
                                        )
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
                    if (displaySettings.showToolCalls) {
                        val toolChunks = remember(part.tools) { splitToolGroupChunks(part.tools) }
                        toolChunks.forEach { chunk ->
                            when (chunk) {
                                is ToolGroupChunk.Ping -> if (!shouldFoldFinishedActivity) {
                                    AgentPingToolPill(
                                        tool = chunk.tool,
                                        availableProfiles = availableProfiles,
                                    )
                                }
                                is ToolGroupChunk.Delegate -> {
                                    InlineSubagentTimeline(
                                        tool = chunk.tool,
                                        liveSubagents = activeSubagents,
                                        onLoadSubagentTail = onLoadSubagentTail,
                                        onStopSubagent = onStopSubagent,
                                        onSteerSubagent = onSteerSubagent,
                                        onOpenChildSession = onOpenChildSession,
                                    )
                                }
                                is ToolGroupChunk.Regular -> Unit
                            }
                        }
                    }
                }
            }
        }

        if (shouldBufferReply && !bufferedPillShown && !hasVisibleReasoning && regularToolGroups.isEmpty()) {
            BufferingReplyPill()
        } else if (turn.isTurnStreaming && turn.parts.isEmpty() && !turn.isReasoningStreaming) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HyloLoadingIndicator(
                    modifier = Modifier.size(18.dp),
                    contentDescription = stringResource(R.string.chat_thread_generating_response_cd),
                )
            }
        }

        if (!turn.turnError.isNullOrBlank()) {
            Surface(
                shape = HyloShapeTokens.Small,
                color = colorScheme.errorContainer,
                contentColor = colorScheme.onErrorContainer,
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
        AnimatedVisibility(
            visible = showActionRow,
            enter = chatSmoothExpandEnter(),
            exit = chatSmoothExpandExit(),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = {
                        justCopiedTurn = true
                        onCopyTurn(copyableText)
                    },
                    modifier = Modifier
                        .size(HyloMotion.MinimumTouchTarget)
                        .testTag("${ChatTestTags.CHAT_COPY_MESSAGE_PREFIX}${turn.itemKey}"),
                ) {
                    Icon(
                        imageVector = if (justCopiedTurn) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.chat_thread_copy_response_cd),
                        tint = if (justCopiedTurn) LocalHyloSemanticColors.current.success else secondaryMetaInk(colorScheme),
                        modifier = Modifier.size(16.dp),
                    )
                }
                val starHaptics = rememberHyloHaptics()
                IconButton(
                    onClick = {
                        starHaptics(if (isStarred) HyloHapticEvent.TOGGLE_OFF else HyloHapticEvent.TOGGLE_ON)
                        onToggleStar()
                    },
                    modifier = Modifier
                        .size(HyloMotion.MinimumTouchTarget)
                        .testTag("${ChatTestTags.CHAT_STAR_MESSAGE_PREFIX}${turn.itemKey}"),
                ) {
                    Icon(
                        imageVector = if (isStarred) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = if (isStarred) {
                            stringResource(R.string.chat_thread_unstar_response_cd)
                        } else {
                            stringResource(R.string.chat_thread_star_response_cd)
                        },
                        tint = if (isStarred) colorScheme.tertiary else secondaryMetaInk(colorScheme),
                        modifier = Modifier.size(16.dp),
                    )
                }
                IconButton(
                    onClick = { onToggleReadAloud(copyableText) },
                    modifier = Modifier
                        .size(HyloMotion.MinimumTouchTarget)
                        .testTag("${ChatTestTags.CHAT_READ_ALOUD_PREFIX}${turn.itemKey}"),
                ) {
                    Icon(
                        imageVector = if (isSpeakingThisTurn) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = if (isSpeakingThisTurn) {
                            stringResource(R.string.chat_thread_stop_reading_reply_cd)
                        } else {
                            stringResource(R.string.chat_thread_read_reply_aloud_cd)
                        },
                        tint = if (isSpeakingThisTurn) colorScheme.primary else secondaryMetaInk(colorScheme),
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (canRegenerate) {
                    IconButton(
                        onClick = onRegenerate,
                        modifier = Modifier
                            .size(HyloMotion.MinimumTouchTarget)
                            .testTag(ChatTestTags.CHAT_REGENERATE_BUTTON),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.chat_thread_regenerate_reply_cd),
                            tint = secondaryMetaInk(colorScheme),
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
        targetValue = if (isStreaming) 0.55f else 0f,
        animationSpec = HyloMotion.effectsDefault(),
        label = "streaming_prose_rail_alpha",
    )
    val colorScheme = MaterialTheme.colorScheme

    Box(modifier = Modifier.fillMaxWidth()) {
        if (isStreaming || railAlpha > 0.01f) {
            Box(modifier = Modifier.matchParentSize()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = (-8).dp)
                        .width(2.5.dp)
                        .fillMaxHeight()
                        .clip(HyloShapeTokens.ExtraSmall)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    colorScheme.primary.copy(alpha = railAlpha),
                                    colorScheme.tertiary.copy(alpha = railAlpha * 0.65f),
                                    Color.Transparent,
                                ),
                            ),
                        )
                        .testTag(railTag),
                )
            }
        }
        content()
    }
}

@Composable
private fun UnifiedTurnProcessRail(
    turnKey: String,
    reasoningText: String,
    isReasoningStreaming: Boolean,
    toolGroups: List<AssistantTurnPart.ToolGroup>,
    initialReasoningExpanded: Boolean = false,
    initialToolsExpanded: Boolean = false,
    onLoadFullToolOutput: ((ToolCallItem) -> Unit)? = null,
) {
    val colorScheme = MaterialTheme.colorScheme
    val metaInk = secondaryMetaInk(colorScheme)
    val successColor = LocalHyloSemanticColors.current.success
    val showReasoning = isReasoningStreaming || reasoningText.isNotBlank()
    val hasTools = toolGroups.isNotEmpty()
    if (!showReasoning && !hasTools) return

    var reasoningExpanded by rememberSaveable("reason_$turnKey") { mutableStateOf(initialReasoningExpanded) }
    var toolsExpanded by rememberSaveable("tools_$turnKey") { mutableStateOf(initialToolsExpanded) }
    var thinkingElapsedTenths by remember(turnKey) { mutableLongStateOf(0L) }
    LaunchedEffect(turnKey, isReasoningStreaming) {
        if (isReasoningStreaming) {
            while (true) {
                delay(100L)
                thinkingElapsedTenths += 1L
            }
        }
    }

    val reasoningChevronRotation by animateFloatAsState(
        targetValue = if (reasoningExpanded) 180f else 0f,
        animationSpec = HyloMotion.effectsFast(),
        label = "reasoning_chevron",
    )
    val toolsChevronRotation by animateFloatAsState(
        targetValue = if (toolsExpanded) 180f else 0f,
        animationSpec = HyloMotion.effectsFast(),
        label = "tools_chevron",
    )

    val allTools = remember(toolGroups) { toolGroups.flatMap { it.tools } }
    val runningCount = remember(allTools) {
        allTools.count {
            it.status == ToolExecutionStatus.RUNNING || it.status == ToolExecutionStatus.GENERATING
        }
    }
    val completedCount = remember(allTools) {
        allTools.count {
            it.status == ToolExecutionStatus.COMPLETED || it.status == ToolExecutionStatus.FAILED
        }
    }
    val hasFailed = remember(allTools) {
        allTools.any { it.status == ToolExecutionStatus.FAILED }
    }
    val totalDurationSeconds = remember(toolGroups) {
        val explicit = toolGroups.mapNotNull { it.totalDurationSeconds }
        if (explicit.isNotEmpty()) explicit.sum() else null
    }
    val activeGroup = remember(toolGroups) {
        toolGroups.lastOrNull { it.runningCount > 0 }
    }
    val activeToolName = activeGroup?.activeToolName
        ?: allTools.lastOrNull {
            it.status == ToolExecutionStatus.RUNNING || it.status == ToolExecutionStatus.GENERATING
        }?.name

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, hairlineBorderColor(colorScheme)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp)),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (showReasoning) {
                val reasoningStateDesc = stringResource(
                    if (reasoningExpanded) {
                        R.string.chat_thread_state_expanded
                    } else {
                        R.string.chat_thread_state_collapsed
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .clickable(role = Role.Button) { reasoningExpanded = !reasoningExpanded }
                        .semantics {
                            stateDescription = reasoningStateDesc
                        }
                        .padding(horizontal = 12.dp)
                        .testTag("${ChatTestTags.CHAT_REASONING_TOGGLE_PREFIX}$turnKey"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isReasoningStreaming) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(14.dp),
                            contentDescription = stringResource(R.string.chat_thread_thinking_cd),
                        )
                        Text(
                            text = stringResource(R.string.chat_thread_thinking_ellipsis),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            color = colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = successColor,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.chat_thread_thought_process),
                            style = MaterialTheme.typography.labelLarge,
                            color = colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    if (thinkingElapsedTenths > 0L) {
                        Text(
                            text = String.format(Locale.US, "%.1fs", thinkingElapsedTenths / 10.0),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                                fontFeatureSettings = "tnum",
                            ),
                            color = metaInk,
                        )
                    }

                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = metaInk,
                        modifier = Modifier.rotate(reasoningChevronRotation),
                    )
                }

                AnimatedVisibility(
                    visible = reasoningExpanded && reasoningText.isNotBlank(),
                    enter = chatSmoothExpandEnter(),
                    exit = chatSmoothExpandExit(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(thickness = 1.dp, color = hairlineBorderColor(colorScheme))
                        AdaptiveReasoningBody(
                            turnKey = turnKey,
                            reasoningText = reasoningText,
                            isStreaming = isReasoningStreaming,
                        )
                    }
                }
            }

            if (showReasoning && hasTools) {
                HorizontalDivider(thickness = 1.dp, color = hairlineBorderColor(colorScheme))
            }

            if (hasTools) {
                val primaryGroupId = toolGroups.first().partId
                val runningTools = remember(allTools) {
                    allTools.filter { it.isRunning }
                }
                val isToolsActive = activeGroup != null && runningTools.isNotEmpty()
                val activePreview = remember(runningTools) {
                    formatRunningToolsPreview(runningTools)
                }

                Box(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val toolsStateDesc = stringResource(
                            if (toolsExpanded) {
                                R.string.chat_thread_state_expanded
                            } else {
                                R.string.chat_thread_state_collapsed
                            },
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                .clickable(role = Role.Button) { toolsExpanded = !toolsExpanded }
                                .semantics {
                                    stateDescription = toolsStateDesc
                                }
                                .padding(horizontal = 12.dp)
                                .testTag("${ChatTestTags.CHAT_TOOL_GROUP_PREFIX}$primaryGroupId"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (isToolsActive) {
                                Icon(
                                    imageVector = toolCategoryIcon(runningTools.last().name),
                                    contentDescription = null,
                                    tint = colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                                val activeHeadline = when {
                                    runningCount > 1 -> pluralStringResource(
                                        R.plurals.chat_thread_running_tools,
                                        runningCount,
                                        runningCount,
                                    )
                                    activeToolName.isNullOrBlank() || activeToolName == "tool_call" ->
                                        stringResource(R.string.chat_thread_running_tool_generic)
                                    else -> stringResource(R.string.chat_thread_running_tool_named, activeToolName)
                                }
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        text = activeHeadline,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontFamily = HyloMonoFontFamily,
                                        ),
                                        color = colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!toolsExpanded && activePreview != null) {
                                        Text(
                                            text = "·",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = metaInk,
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = activePreview,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = HyloMonoFontFamily,
                                            ),
                                            color = metaInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .weight(1f, fill = false)
                                                .testTag(
                                                    "${ChatTestTags.CHAT_TOOL_RUNNING_PREVIEW_PREFIX}$primaryGroupId",
                                                ),
                                        )
                                    }
                                }
                                Surface(
                                    shape = HyloShapeTokens.Full,
                                    color = colorScheme.surfaceContainerHigh,
                                    border = BorderStroke(1.dp, hairlineBorderColor(colorScheme)),
                                ) {
                                    Text(
                                        text = stringResource(
                                            R.string.chat_thread_tool_progress_fraction,
                                            completedCount,
                                            allTools.size,
                                        ),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = HyloMonoFontFamily,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = metaInk,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = if (hasFailed) Icons.Rounded.Error else Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = if (hasFailed) colorScheme.error else successColor,
                                    modifier = Modifier.size(16.dp),
                                )
                                val total = allTools.size
                                Text(
                                    text = pluralStringResource(
                                        R.plurals.chat_thread_used_tools,
                                        total,
                                        total,
                                    ),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (totalDurationSeconds != null) {
                                    Text(
                                        text = String.format(Locale.US, "%.1fs", totalDurationSeconds),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = HyloMonoFontFamily,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = metaInk,
                                    )
                                }
                            }

                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = metaInk,
                                modifier = Modifier.rotate(toolsChevronRotation),
                            )
                        }

                        AnimatedVisibility(
                            visible = toolsExpanded,
                            enter = chatSmoothExpandEnter(),
                            exit = chatSmoothExpandExit(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                HorizontalDivider(thickness = 1.dp, color = hairlineBorderColor(colorScheme))
                                CompactToolTimeline(
                                    tools = allTools,
                                    turnKey = turnKey,
                                    onLoadFullToolOutput = onLoadFullToolOutput,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }

                    // Flush 2.5dp determinate progress bar anchored cleanly to bottom container edge while active,
                    // overlaid so appearing/disappearing never shifts vertical layout height.
                    val targetProgressFraction = remember(activeGroup, runningTools, completedCount, allTools.size) {
                        val activePct = runningTools.lastOrNull()?.progressPercent
                        val total = allTools.size.coerceAtLeast(1)
                        when {
                            activeGroup == null -> 1f
                            activePct != null -> ((completedCount + activePct / 100f) / total.toFloat()).coerceIn(0.06f, 1f)
                            else -> ((completedCount + 0.35f) / total.toFloat()).coerceIn(0.08f, 0.96f)
                        }
                    }
                    val animatedProgressFraction by animateFloatAsState(
                        targetValue = targetProgressFraction,
                        animationSpec = HyloMotion.effectsDefault(),
                        label = "tool_progress_fraction",
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = activeGroup != null,
                        enter = fadeIn(animationSpec = HyloMotion.effectsFast()),
                        exit = fadeOut(animationSpec = HyloMotion.effectsDefault()),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(),
                    ) {
                        val activePartId = activeGroup?.partId ?: primaryGroupId
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.5.dp)
                                .background(colorScheme.primary.copy(alpha = 0.16f))
                                .testTag("${ChatTestTags.CHAT_TOOL_WAVY_BAR_PREFIX}$activePartId"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedProgressFraction)
                                    .fillMaxHeight()
                                    .background(colorScheme.primary),
                            )
                        }
                    }
                }
            }
        }
    }
}

private sealed interface ToolGroupChunk {
    data class Ping(val tool: ToolCallItem) : ToolGroupChunk
    data class Delegate(val tool: ToolCallItem) : ToolGroupChunk
    data class Regular(val tools: List<ToolCallItem>) : ToolGroupChunk
}

private fun splitToolGroupChunks(tools: List<ToolCallItem>): List<ToolGroupChunk> {
    if (tools.none { it.isAgentPing || it.isDelegateTask }) {
        return listOf(ToolGroupChunk.Regular(tools))
    }
    val chunks = mutableListOf<ToolGroupChunk>()
    val regularRun = mutableListOf<ToolCallItem>()
    for (tool in tools) {
        when {
            tool.isAgentPing -> {
                if (regularRun.isNotEmpty()) {
                    chunks += ToolGroupChunk.Regular(regularRun.toList())
                    regularRun.clear()
                }
                chunks += ToolGroupChunk.Ping(tool)
            }
            tool.isDelegateTask -> {
                if (regularRun.isNotEmpty()) {
                    chunks += ToolGroupChunk.Regular(regularRun.toList())
                    regularRun.clear()
                }
                chunks += ToolGroupChunk.Delegate(tool)
            }
            else -> regularRun += tool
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
        animationSpec = HyloMotion.effectsFast(),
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
            val pingStateDesc = stringResource(
                if (expanded) {
                    R.string.chat_thread_state_expanded
                } else {
                    R.string.chat_thread_state_collapsed
                },
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .semantics {
                        stateDescription = pingStateDesc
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
                                isActive -> stringResource(R.string.chat_thread_asking_teammate, targetDisplayName)
                                isFailed -> stringResource(R.string.chat_thread_couldnt_reach_teammate, targetDisplayName)
                                else -> stringResource(R.string.chat_thread_asked_teammate, targetDisplayName)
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
                                text = stringResource(R.string.chat_thread_profile_handle, cleanHandle),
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
                                    text = stringResource(R.string.chat_thread_read_only),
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
                    contentDescription = stringResource(R.string.chat_thread_waiting_for_handle_cd, cleanHandle),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp)
                        .testTag("${ChatTestTags.CHAT_TOOL_WAVY_BAR_PREFIX}${tool.id}"),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = chatSmoothExpandEnter(),
                exit = chatSmoothExpandExit(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (meta.callChain.isNotEmpty()) {
                        val chainText = meta.callChain.joinToString(" → ") { "@${it.removePrefix("@")}" }
                        Text(
                            text = stringResource(R.string.chat_thread_chain_prefix, chainText),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!meta.contextSummary.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.chat_thread_context_prefix, meta.contextSummary),
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
                        )
                    }
                    val replyBody = tool.outputPreview?.takeIf { it.isNotBlank() }
                        ?: if (isActive) {
                            stringResource(R.string.chat_thread_waiting_for_handle_reply, cleanHandle)
                        } else {
                            stringResource(R.string.chat_thread_no_reply_returned)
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
                text = stringResource(R.string.chat_thread_context_compacted),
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
    isRunning: Boolean,
    onSteerNow: (String) -> Unit,
    onRequestEdit: (CanonicalPendingAdmission) -> Unit,
    onResumeQueue: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val firstAdmission = pendingAdmissions.firstOrNull()
    val firstControls = firstAdmission?.controls
    val canSteerFirst = firstAdmission != null &&
        isRunning &&
        firstAdmission.status == "queued" &&
        (firstControls == null || "steer" in firstControls)
    val canEditFirst = firstAdmission != null &&
        firstAdmission.status == "queued" &&
        (firstControls == null || "replace" in firstControls)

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
                    stringResource(R.string.chat_thread_queue_paused)
                } else {
                    stringResource(R.string.chat_thread_queued_count, pendingAdmissions.size)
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

            if (canSteerFirst || canEditFirst || queueHeld) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (canSteerFirst && firstAdmission != null) {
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
                                    text = stringResource(R.string.chat_thread_steer_now),
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                )
                            }
                        }
                    }

                    if (canEditFirst && firstAdmission != null) {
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
                                contentDescription = stringResource(R.string.chat_thread_edit_queued_prompt_cd),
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
                                    text = stringResource(R.string.chat_thread_resume_queue),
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
private enum class ComposerActionMode {
    SEND,
    STEER,
    STOP,
}

@Composable
private fun ArmedInstructionPill(
    phrase: QuickPhrase,
    onOpenPicker: () -> Unit,
    onClear: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = HyloShapeTokens.Full,
        color = colorScheme.secondaryContainer,
        contentColor = colorScheme.onSecondaryContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = Modifier
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .clickable(role = Role.Button, onClick = onOpenPicker)
            .testTag(ChatTestTags.CHAT_ARMED_INSTRUCTION_CHIP),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = phrase.title,
                style = MaterialTheme.typography.labelLargeEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 220.dp),
            )
            IconButton(
                onClick = onClear,
                modifier = Modifier
                    .size(HyloMotion.MinimumTouchTarget)
                    .testTag(ChatTestTags.CHAT_ARMED_INSTRUCTION_CLEAR),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.chat_thread_remove_instruction_cd, phrase.title),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun ReadAloudTransportPill(
    state: TtsUiState,
    onTogglePauseResume: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = HyloShapeTokens.Full,
        color = colorScheme.secondaryContainer,
        contentColor = colorScheme.onSecondaryContainer,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f)),
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.CHAT_TTS_CONTROLS_BAR),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            val ttsStatusLabel = when {
                state.isInitializing -> stringResource(R.string.chat_tts_starting)
                state.isPaused -> stringResource(R.string.chat_tts_paused)
                else -> stringResource(R.string.chat_tts_reading)
            }
            val ttsBannerText = if (state.totalChunks > 1) {
                stringResource(
                    R.string.chat_tts_status_with_chunk,
                    ttsStatusLabel,
                    state.currentChunkIndex + 1,
                    state.totalChunks,
                )
            } else {
                ttsStatusLabel
            }
            Text(
                text = ttsBannerText,
                style = MaterialTheme.typography.labelMediumEmphasized.copy(
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 4.dp),
            )
            if (state.totalChunks > 1) {
                IconButton(
                    onClick = onPrevious,
                    enabled = state.currentChunkIndex > 0,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(ChatTestTags.CHAT_TTS_PREV_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipPrevious,
                        contentDescription = stringResource(R.string.chat_tts_previous_section_cd),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            IconButton(
                onClick = onTogglePauseResume,
                enabled = !state.isInitializing,
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(ChatTestTags.CHAT_TTS_PAUSE_RESUME_BUTTON),
            ) {
                Icon(
                    imageVector = if (state.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = stringResource(
                        if (state.isPaused) R.string.chat_tts_resume_cd else R.string.chat_tts_pause_cd,
                    ),
                    modifier = Modifier.size(20.dp),
                )
            }
            if (state.totalChunks > 1) {
                IconButton(
                    onClick = onNext,
                    enabled = state.currentChunkIndex < state.totalChunks - 1,
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(ChatTestTags.CHAT_TTS_NEXT_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SkipNext,
                        contentDescription = stringResource(R.string.chat_tts_next_section_cd),
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            IconButton(
                onClick = onStop,
                modifier = Modifier
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(ChatTestTags.CHAT_TTS_STOP_BUTTON),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Stop,
                    contentDescription = stringResource(R.string.chat_tts_stop_cd),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun FloatingComposerDock(
    uiState: ChatThreadUiState,
    backdropState: HyloBackdropState,
    dismissKeyboardOnSend: Boolean = true,
    onDraftChanged: (String) -> Unit,
    onLaunchPhotoPicker: () -> Unit,
    onSelectCaptureShortcut: (CaptureShortcutAction) -> Unit = {},
    onToggleReadingMode: () -> Unit = {},
    onOpenQuickPhrases: () -> Unit = {},
    onRemoveAttachment: (String) -> Unit,
    onSendPrompt: (queued: Boolean) -> Unit,
    onSteerTurn: () -> Unit,
    onStopTurn: () -> Unit,
    onRequestUndo: () -> Unit,
    onResumeHeldQueue: () -> Unit,
    onAttachPhotos: (List<Uri>) -> Unit = {},
    onStartDictation: (locked: Boolean) -> Unit = {},
    onSlideLockDictation: () -> Unit = {},
    onSlideCancelDictation: () -> Unit = {},
    onHoldReleaseDictation: () -> Unit = {},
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
                latestOnDraftChanged(latest)
            }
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
    val actionMode = when {
        !uiState.isRunning -> ComposerActionMode.SEND
        currentDraftText.isBlank() -> ComposerActionMode.STOP
        else -> ComposerActionMode.STEER
    }
    val leadEnabled = when (actionMode) {
        ComposerActionMode.SEND -> hasDraftContent && !uiState.hasUploadingAttachment && !uiState.isCreatingSession
        ComposerActionMode.STOP -> true
        ComposerActionMode.STEER -> currentDraftText.isNotBlank() && !uiState.hasUploadingAttachment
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

    var isComposerFocused by remember { mutableStateOf(false) }
    var isLatchedMultiLine by remember(uiState.activeSessionId) { mutableStateOf(false) }
    LaunchedEffect(currentDraftText) {
        if (!currentDraftText.contains('\n') && currentDraftText.length < 12) {
            isLatchedMultiLine = false
        }
    }
    val showDedicatedStop = uiState.isRunning && currentDraftText.isNotBlank()
    val isTwoRowComposer = isLatchedMultiLine ||
        currentDraftText.contains('\n') ||
        uiState.draftAttachments.isNotEmpty() ||
        showDedicatedStop

    val isDarkSurface = colorScheme.surface.luminance() < 0.5f
    val borderColor by animateColorAsState(
        targetValue = if (isComposerFocused || hasDraftContent) {
            colorScheme.primary.copy(alpha = 0.55f)
        } else {
            hairlineBorderColor(colorScheme)
        },
        animationSpec = HyloMotion.effectsDefault(),
        label = "composer_border_color",
    )
    val isSlashActive = currentDraftText.trimStart().startsWith("/")
    val controlInk = idleControlInk(colorScheme)
    val composerShape = HyloShapeTokens.ExtraLarge

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = if (isDarkSurface) 4.dp else 8.dp,
                shape = composerShape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.16f),
                spotColor = Color.Black.copy(alpha = 0.18f),
            )
            .hyloFrostedGlass(
                backdropState = backdropState,
                shape = composerShape,
                blurRadius = 22.dp,
                borderColor = borderColor,
                fallbackColor = colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
            )
            .testTag(ChatTestTags.CHAT_COMPOSER_BAR),
    ) {
        CompositionLocalProvider(LocalContentColor provides colorScheme.onSurface) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(composerShape),
            ) {
                ComposerContextUsageHairline(usage = uiState.usageSummary)

                if (uiState.draftAttachments.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, start = 12.dp, end = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        itemsIndexed(
                            items = uiState.draftAttachments,
                            key = { _, attachment -> attachment.localId },
                        ) { index, attachment ->
                            DraftAttachmentThumbnailPill(
                                attachment = attachment,
                                sequenceIndex = index + 1,
                                totalCount = uiState.draftAttachments.size,
                                onRemove = { onRemoveAttachment(attachment.localId) },
                            )
                        }
                    }
                }

                AutoExpandingComposerLayout(
                    expanded = isTwoRowComposer,
                    modifier = Modifier.fillMaxWidth(),
                    attachSlot = {
                        HoldSlideCaptureAnchor(
                            onTap = onLaunchPhotoPicker,
                            onSelectShortcut = onSelectCaptureShortcut,
                            controlInk = controlInk,
                            borderColor = hairlineBorderColor(colorScheme),
                        )
                    },
                    slashSlot = {
                        val browseSlashCd = stringResource(R.string.chat_thread_browse_slash_commands_cd)
                        Box(
                            modifier = Modifier
                                .defaultMinSize(
                                    minWidth = HyloMotion.MinimumTouchTarget,
                                    minHeight = HyloMotion.MinimumTouchTarget,
                                )
                                .clip(CircleShape)
                                .clickable(role = Role.Button) {
                                    val nextDraft = when {
                                        currentDraftText.trim() == "/" -> ""
                                        !isSlashActive -> "/"
                                        else -> null
                                    }
                                    if (nextDraft != null) {
                                        dockHaptics(HyloHapticEvent.TICK)
                                        composerFieldState.setTextAndPlaceCursorAtEnd(nextDraft)
                                        onDraftChanged(nextDraft)
                                    }
                                }
                                .semantics { contentDescription = browseSlashCd }
                                .testTag(ChatTestTags.CHAT_SLASH_TRIGGER_BUTTON),
                            contentAlignment = Alignment.Center,
                        ) {
                            val slashBg by animateColorAsState(
                                targetValue = if (isSlashActive) {
                                    colorScheme.primaryContainer
                                } else {
                                    colorScheme.surfaceContainerHighest.copy(alpha = 0.85f)
                                },
                                animationSpec = HyloMotion.effectsFast(),
                                label = "composer_slash_bg",
                            )
                            val slashFg by animateColorAsState(
                                targetValue = if (isSlashActive) {
                                    colorScheme.onPrimaryContainer
                                } else {
                                    controlInk
                                },
                                animationSpec = HyloMotion.effectsFast(),
                                label = "composer_slash_fg",
                            )
                            Surface(
                                shape = CircleShape,
                                color = slashBg,
                                contentColor = slashFg,
                                border = BorderStroke(1.dp, hairlineBorderColor(colorScheme)),
                                modifier = Modifier.size(38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = stringResource(R.string.chat_thread_slash_symbol),
                                        style = MaterialTheme.typography.titleSmallEmphasized.copy(
                                            fontFamily = HyloMonoFontFamily,
                                        ),
                                    )
                                }
                            }
                        }
                    },
                    inputSlot = {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (currentDraftText.isEmpty()) {
                                val defaultAgentName = stringResource(R.string.chat_thread_default_agent_name)
                                val placeholder = if (uiState.isRunning) {
                                    stringResource(R.string.chat_thread_steer_or_queue_placeholder)
                                } else {
                                    stringResource(
                                        R.string.chat_thread_message_agent_placeholder,
                                        uiState.agentDisplayName.ifBlank { defaultAgentName },
                                    )
                                }
                                Text(
                                    text = placeholder,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = secondaryMetaInk(colorScheme),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clearAndSetSemantics {},
                                )
                            }
                            val composerInputCd = if (uiState.isRunning) {
                                stringResource(R.string.chat_thread_steer_or_queue_cd, uiState.agentDisplayName)
                            } else {
                                stringResource(R.string.chat_thread_message_agent_cd, uiState.agentDisplayName)
                            }
                            BasicTextField(
                                state = composerFieldState,
                                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                                onTextLayout = { getResult ->
                                    if ((getResult()?.lineCount ?: 0) > 1) {
                                        isLatchedMultiLine = true
                                    }
                                },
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
                                    .hyloComposerHardwareShortcuts(
                                        onSend = {
                                            when (actionMode) {
                                                ComposerActionMode.SEND -> if (leadEnabled) {
                                                    dockHaptics(HyloHapticEvent.CONFIRM)
                                                    syncDraftBeforeDispatch()
                                                    maybeDismissKeyboard()
                                                    onSendPrompt(false)
                                                }
                                                ComposerActionMode.STEER -> if (leadEnabled) {
                                                    dockHaptics(HyloHapticEvent.CONFIRM)
                                                    syncDraftBeforeDispatch()
                                                    maybeDismissKeyboard()
                                                    onSteerTurn()
                                                }
                                                ComposerActionMode.STOP -> Unit
                                            }
                                        },
                                        onToggleReadingMode = onToggleReadingMode,
                                    )
                                    .commitComposingOnEnter(composerFieldState)
                                    .onFocusChanged { isComposerFocused = it.isFocused }
                                    .contentReceiver(receiveContentListener)
                                    .semantics {
                                        contentDescription = composerInputCd
                                    }
                                    .testTag(ChatTestTags.CHAT_COMPOSER_INPUT),
                            )
                        }
                    },
                    stopSlot = {
                        if (showDedicatedStop) {
                            val stopTurnCd = stringResource(R.string.chat_thread_stop_turn_cd)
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
                                    .semantics { contentDescription = stopTurnCd }
                                    .testTag(ChatTestTags.CHAT_DEDICATED_STOP_BUTTON),
                                contentAlignment = Alignment.Center,
                            ) {
                                Surface(
                                    shape = HyloShapeTokens.Full,
                                    color = colorScheme.errorContainer,
                                    contentColor = colorScheme.onErrorContainer,
                                    modifier = Modifier.size(40.dp),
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
                    },
                    sendSlot = {
                        val actionDescription = when (actionMode) {
                            ComposerActionMode.SEND -> "Send message"
                            ComposerActionMode.STEER -> "Steer mid-turn"
                            ComposerActionMode.STOP -> "Stop turn"
                        }
                        val (containerColor, iconTint, iconVector) = when (actionMode) {
                            ComposerActionMode.STOP -> Triple(
                                colorScheme.errorContainer,
                                colorScheme.onErrorContainer,
                                Icons.Rounded.Stop,
                            )
                            ComposerActionMode.SEND, ComposerActionMode.STEER -> if (leadEnabled) {
                                Triple(colorScheme.primary, colorScheme.onPrimary, Icons.Rounded.ArrowUpward)
                            } else {
                                Triple(
                                    colorScheme.surfaceContainerHighest.copy(alpha = 0.85f),
                                    controlInk,
                                    Icons.Rounded.ArrowUpward,
                                )
                            }
                        }
                        val triggerPrimaryAction: () -> Unit = {
                            when (actionMode) {
                                ComposerActionMode.SEND -> {
                                    dockHaptics(HyloHapticEvent.CONFIRM)
                                    syncDraftBeforeDispatch()
                                    maybeDismissKeyboard()
                                    onSendPrompt(false)
                                }
                                ComposerActionMode.STEER -> {
                                    dockHaptics(HyloHapticEvent.CONFIRM)
                                    syncDraftBeforeDispatch()
                                    maybeDismissKeyboard()
                                    onSteerTurn()
                                }
                                ComposerActionMode.STOP -> {
                                    dockHaptics(HyloHapticEvent.REJECT)
                                    onStopTurn()
                                }
                            }
                        }

                        Box {
                            if (!uiState.isRunning && !hasDraftContent && !uiState.isCreatingSession) {
                                VoiceMicTriggerButton(
                                    onTapStart = {
                                        dockHaptics(HyloHapticEvent.TICK)
                                        onStartDictation(false)
                                    },
                                    onHoldStart = {
                                        dockHaptics(HyloHapticEvent.TICK)
                                        onStartDictation(false)
                                    },
                                    onSlideLock = {
                                        dockHaptics(HyloHapticEvent.CONFIRM)
                                        onSlideLockDictation()
                                    },
                                    onSlideCancel = {
                                        dockHaptics(HyloHapticEvent.REJECT)
                                        onSlideCancelDictation()
                                    },
                                    onHoldRelease = onHoldReleaseDictation,
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .defaultMinSize(
                                            minWidth = HyloMotion.MinimumTouchTarget,
                                            minHeight = HyloMotion.MinimumTouchTarget,
                                        )
                                        .clip(CircleShape)
                                        .combinedClickable(
                                            enabled = leadEnabled,
                                            role = Role.Button,
                                            onClickLabel = actionDescription,
                                            onLongClickLabel = "Send options",
                                            onClick = triggerPrimaryAction,
                                            onLongClick = {
                                                dockHaptics(HyloHapticEvent.TICK)
                                                splitMenuExpanded = true
                                            },
                                        )
                                        .semantics {
                                            contentDescription = actionDescription
                                            if (!leadEnabled) disabled()
                                        }
                                        .testTag(ChatTestTags.CHAT_SPLIT_SEND_BUTTON),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val animatedSendContainerColor by animateColorAsState(
                                        targetValue = containerColor,
                                        animationSpec = HyloMotion.effectsFast(),
                                        label = "composer_send_bg",
                                    )
                                    val animatedSendIconTint by animateColorAsState(
                                        targetValue = iconTint,
                                        animationSpec = HyloMotion.effectsFast(),
                                        label = "composer_send_fg",
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = animatedSendContainerColor,
                                        contentColor = animatedSendIconTint,
                                        border = if (!leadEnabled && actionMode != ComposerActionMode.STOP) {
                                            BorderStroke(1.dp, hairlineBorderColor(colorScheme))
                                        } else {
                                            null
                                        },
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            if (uiState.isCreatingSession && actionMode == ComposerActionMode.SEND) {
                                                HyloLoadingIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    contentDescription = stringResource(R.string.chat_thread_starting_session_cd),
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = iconVector,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            HyloSegmentedDropdownMenu(
                                expanded = splitMenuExpanded,
                                onDismissRequest = { splitMenuExpanded = false },
                            ) {
                                HyloSegmentedMenuItem(
                                    text = stringResource(R.string.chat_thread_menu_dictate_voice),
                                    icon = Icons.Rounded.Mic,
                                    onClick = {
                                        splitMenuExpanded = false
                                        onStartDictation(false)
                                    },
                                )
                                HyloSegmentedMenuItem(
                                    text = stringResource(R.string.chat_thread_menu_quick_phrases),
                                    icon = Icons.Rounded.AutoAwesome,
                                    onClick = {
                                        splitMenuExpanded = false
                                        onOpenQuickPhrases()
                                    },
                                )
                                if (uiState.isRunning) {
                                    HyloSegmentedMenuItem(
                                        text = stringResource(R.string.chat_thread_menu_queue_prompt),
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
                                        text = stringResource(R.string.chat_thread_menu_steer_mid_turn),
                                        icon = Icons.Rounded.Bolt,
                                        enabled = currentDraftText.isNotBlank(),
                                        modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_STEER),
                                        onClick = {
                                            splitMenuExpanded = false
                                            syncDraftBeforeDispatch()
                                            maybeDismissKeyboard()
                                            onSteerTurn()
                                        },
                                    )

                                    HyloSegmentedMenuItem(
                                        text = stringResource(R.string.chat_thread_menu_stop_turn),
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
                                        text = stringResource(R.string.chat_thread_menu_resume_queue),
                                        icon = Icons.Rounded.PlayArrow,
                                        modifier = Modifier.testTag(ChatTestTags.CHAT_MENU_RESUME_QUEUE),
                                        onClick = {
                                            splitMenuExpanded = false
                                            onResumeHeldQueue()
                                        },
                                    )
                                }

                                HyloSegmentedMenuItem(
                                    text = stringResource(R.string.chat_thread_menu_undo_last_turn),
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
                    },
                )
            }
        }
    }
}

internal fun resolveContextHairlineColors(
    colorScheme: ColorScheme,
    percent: Int,
    semanticColors: HyloSemanticColors = HyloPaletteEngine.buildSemanticColors(
        colorScheme = colorScheme,
        darkTheme = colorScheme.surface.luminance() < 0.5f,
    ),
): Pair<Color, Color> {
    val isDark = colorScheme.surface.luminance() < 0.5f
    val trackColor = if (isDark) {
        colorScheme.surfaceContainerLowest.copy(alpha = 0.90f)
    } else {
        colorScheme.onSurface.copy(alpha = 0.16f)
    }
    val fillColor = when {
        percent >= 88 -> colorScheme.error
        percent >= 70 -> semanticColors.warning
        else -> colorScheme.primary
    }
    return trackColor to fillColor
}

@Composable
private fun ComposerContextUsageHairline(
    usage: ContextUsageSummary,
) {
    val badgeLabel = usage.badgeLabel ?: return
    val pct = usage.resolvedPercent ?: 0
    if (pct <= 0) return

    val targetFraction = (pct / 100f).coerceIn(0.03f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = HyloMotion.effectsDefault(),
        label = "composer_context_hairline",
    )
    val colorScheme = MaterialTheme.colorScheme
    val semanticColors = LocalHyloSemanticColors.current
    val (trackColor, targetFillColor) = resolveContextHairlineColors(
        colorScheme = colorScheme,
        percent = pct,
        semanticColors = semanticColors,
    )
    val fillColor by animateColorAsState(
        targetValue = targetFillColor,
        animationSpec = HyloMotion.effectsDefault(),
        label = "composer_context_hairline_color",
    )

    val contextUsageCd = stringResource(R.string.chat_thread_context_window_usage_cd, badgeLabel)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, top = 5.dp)
            .height(3.dp)
            .clip(HyloShapeTokens.Full)
            .background(trackColor)
            .semantics {
                contentDescription = contextUsageCd
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = (pct / 100f).coerceIn(0f, 1f),
                    range = 0f..1f,
                )
            }
            .testTag(ChatTestTags.CHAT_USAGE_CHIP),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedFraction)
                .fillMaxHeight()
                .clip(HyloShapeTokens.Full)
                .background(fillColor),
        )
    }
}

@Composable
private fun ContextWarningChip(
    percent: Int,
    onClick: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val semanticColors = LocalHyloSemanticColors.current
    val (bg, fg, border) = if (percent >= 92) {
        Triple(
            colorScheme.errorContainer.copy(alpha = 0.9f),
            colorScheme.onErrorContainer,
            colorScheme.error.copy(alpha = 0.5f),
        )
    } else {
        Triple(
            semanticColors.warningContainer,
            semanticColors.onWarningContainer,
            semanticColors.warning.copy(alpha = 0.45f),
        )
    }

    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .clip(HyloShapeTokens.Full)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(ChatTestTags.CHAT_CONTEXT_WARNING_CHIP),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = HyloShapeTokens.Full,
            color = bg,
            contentColor = fg,
            border = BorderStroke(1.dp, border),
            modifier = Modifier.height(30.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.chat_thread_context_compact_banner, percent),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = HyloMonoFontFamily,
                        fontFeatureSettings = "tnum",
                    ),
                    color = fg,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun AutoExpandingComposerLayout(
    expanded: Boolean,
    attachSlot: @Composable () -> Unit,
    slashSlot: @Composable () -> Unit,
    inputSlot: @Composable () -> Unit,
    stopSlot: @Composable () -> Unit,
    sendSlot: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(
        content = {
            Box(modifier = Modifier.layoutId("attach")) { attachSlot() }
            Box(modifier = Modifier.layoutId("slash")) { slashSlot() }
            Box(modifier = Modifier.layoutId("input")) { inputSlot() }
            Box(modifier = Modifier.layoutId("stop")) { stopSlot() }
            Box(modifier = Modifier.layoutId("send")) { sendSlot() }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val attachPlaceable = measurables.first { it.layoutId == "attach" }
            .measure(constraints.copy(minWidth = 0, minHeight = 0))
        val slashPlaceable = measurables.first { it.layoutId == "slash" }
            .measure(constraints.copy(minWidth = 0, minHeight = 0))
        val stopPlaceable = measurables.first { it.layoutId == "stop" }
            .measure(constraints.copy(minWidth = 0, minHeight = 0))
        val sendPlaceable = measurables.first { it.layoutId == "send" }
            .measure(constraints.copy(minWidth = 0, minHeight = 0))
        val inputMeasurable = measurables.first { it.layoutId == "input" }

        val sidePad = 4.dp.roundToPx()
        val itemGap = 2.dp.roundToPx()
        val stopGap = 12.dp.roundToPx()
        val hasStop = stopPlaceable.width > 0

        if (!expanded) {
            val minBarHeight = 56.dp.roundToPx()
            val rightClusterWidth = sendPlaceable.width +
                itemGap +
                slashPlaceable.width +
                if (hasStop) stopGap + stopPlaceable.width else 0
            val leftClusterWidth = attachPlaceable.width + itemGap
            val inputHorizontalGap = 6.dp.roundToPx()
            val availableInputWidth = (constraints.maxWidth - sidePad * 2 - leftClusterWidth - rightClusterWidth - inputHorizontalGap * 2)
                .coerceAtLeast(48.dp.roundToPx())
            val inputPlaceable = inputMeasurable.measure(
                Constraints(
                    minWidth = availableInputWidth,
                    maxWidth = availableInputWidth,
                    minHeight = 0,
                    maxHeight = constraints.maxHeight,
                ),
            )
            val totalHeight = maxOf(
                minBarHeight,
                attachPlaceable.height + 8.dp.roundToPx(),
                inputPlaceable.height + 16.dp.roundToPx(),
            )

            layout(constraints.maxWidth, totalHeight) {
                val attachX = sidePad
                attachPlaceable.placeRelative(attachX, (totalHeight - attachPlaceable.height) / 2)

                val inputX = attachX + attachPlaceable.width + inputHorizontalGap
                inputPlaceable.placeRelative(inputX, (totalHeight - inputPlaceable.height) / 2)

                val sendX = constraints.maxWidth - sidePad - sendPlaceable.width
                sendPlaceable.placeRelative(sendX, (totalHeight - sendPlaceable.height) / 2)

                val slashAnchorX = if (hasStop) {
                    val stopX = sendX - stopGap - stopPlaceable.width
                    stopPlaceable.placeRelative(stopX, (totalHeight - stopPlaceable.height) / 2)
                    stopX - itemGap - slashPlaceable.width
                } else {
                    sendX - itemGap - slashPlaceable.width
                }
                slashPlaceable.placeRelative(slashAnchorX, (totalHeight - slashPlaceable.height) / 2)
            }
        } else {
            val inputSidePad = 16.dp.roundToPx()
            val topPad = 12.dp.roundToPx()
            val rowGap = 4.dp.roundToPx()
            val bottomPad = 4.dp.roundToPx()
            val maxInputWidth = (constraints.maxWidth - inputSidePad * 2).coerceAtLeast(48.dp.roundToPx())
            val inputPlaceable = inputMeasurable.measure(
                Constraints(
                    minWidth = maxInputWidth,
                    maxWidth = maxInputWidth,
                    minHeight = 28.dp.roundToPx(),
                    maxHeight = constraints.maxHeight,
                ),
            )
            val toolbarHeight = maxOf(
                attachPlaceable.height,
                slashPlaceable.height,
                stopPlaceable.height,
                sendPlaceable.height,
            )
            val totalHeight = topPad + inputPlaceable.height + rowGap + toolbarHeight + bottomPad
            val toolbarTop = topPad + inputPlaceable.height + rowGap

            layout(constraints.maxWidth, totalHeight) {
                inputPlaceable.placeRelative(inputSidePad, topPad)

                val attachX = sidePad
                attachPlaceable.placeRelative(attachX, toolbarTop + (toolbarHeight - attachPlaceable.height) / 2)

                val slashX = attachX + attachPlaceable.width + itemGap
                slashPlaceable.placeRelative(slashX, toolbarTop + (toolbarHeight - slashPlaceable.height) / 2)

                val sendX = constraints.maxWidth - sidePad - sendPlaceable.width
                sendPlaceable.placeRelative(sendX, toolbarTop + (toolbarHeight - sendPlaceable.height) / 2)

                if (hasStop) {
                    val stopX = sendX - stopGap - stopPlaceable.width
                    stopPlaceable.placeRelative(stopX, toolbarTop + (toolbarHeight - stopPlaceable.height) / 2)
                }
            }
        }
    }
}

@Composable
private fun DraftAttachmentThumbnailPill(
    attachment: DraftImageAttachment,
    sequenceIndex: Int = 1,
    totalCount: Int = 1,
    onRemove: () -> Unit,
) {
    val colorScheme = MaterialTheme.colorScheme
    val isPdf = attachment.mime.equals("application/pdf", ignoreCase = true) ||
        attachment.displayName.endsWith(".pdf", ignoreCase = true)
    val attachmentContentDescription = if (totalCount >= 2) {
        "Attachment $sequenceIndex of $totalCount: ${attachment.displayName}"
    } else {
        attachment.displayName
    }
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
                .align(Alignment.BottomStart)
                .semantics { contentDescription = attachmentContentDescription },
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
                            contentDescription = null,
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
                                contentDescription = stringResource(R.string.chat_thread_uploading_file_cd),
                            )
                        }
                    }
                }
            } else {
                Box(contentAlignment = Alignment.Center) {
                    if (!attachment.previewUriString.isNullOrBlank()) {
                        AsyncImage(
                            model = attachment.previewUriString,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = null,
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
                                contentDescription = stringResource(R.string.chat_thread_uploading_image_cd),
                            )
                        }
                    }
                }
            }
        }

        if (totalCount >= 2) {
            Surface(
                shape = CircleShape,
                color = colorScheme.primary,
                contentColor = colorScheme.onPrimary,
                border = BorderStroke(1.5.dp, colorScheme.surfaceContainerHigh),
                modifier = Modifier
                    .size(20.dp)
                    .align(Alignment.TopStart)
                    .testTag("${ChatErgonomicsTestTags.ATTACHMENT_SEQUENCE_BADGE_PREFIX}${attachment.localId}")
                    .clearAndSetSemantics {},
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = sequenceIndex.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            lineHeight = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                    )
                }
            }
        }

        val removeAttachmentCd = stringResource(
            R.string.chat_thread_remove_attachment_cd,
            attachment.displayName,
        )
        Box(
            modifier = Modifier
                .size(HyloMotion.MinimumTouchTarget)
                .align(Alignment.TopEnd)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onRemove)
                .semantics { contentDescription = removeAttachmentCd }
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
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = HyloShapeTokens.LargeIncreased,
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.5f)),
        tonalElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.CHAT_SLASH_AUTOCOMPLETE_LIST),
    ) {
        Column(modifier = Modifier.padding(vertical = 6.dp)) {
            Text(
                text = stringResource(R.string.chat_thread_slash_commands_title),
                style = MaterialTheme.typography.labelSmall,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
            )
            suggestions.take(5).forEachIndexed { idx, item ->
                if (idx > 0) {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = colorScheme.outlineVariant.copy(alpha = 0.35f),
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
                    Surface(
                        shape = HyloShapeTokens.Small,
                        color = colorScheme.primaryContainer.copy(alpha = 0.45f),
                        contentColor = colorScheme.onPrimaryContainer,
                    ) {
                        Text(
                            text = item.display.ifBlank { item.text },
                            style = MaterialTheme.typography.labelLargeEmphasized.copy(
                                fontFamily = HyloMonoFontFamily,
                            ),
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                    if (item.meta.isNotBlank()) {
                        Text(
                            text = item.meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = colorScheme.onSurfaceVariant,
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
internal fun ContextBreakdownSheet(
    usage: ContextUsageSummary,
    breakdown: SessionContextBreakdownResult?,
    isLoading: Boolean,
    isCompacting: Boolean,
    isRunning: Boolean,
    onCompactContext: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )
    var showCompactConfirm by rememberSaveable { mutableStateOf(false) }
    var focusInstruction by rememberSaveable { mutableStateOf("") }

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
                text = stringResource(R.string.chat_thread_context_window_title),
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
                            stringResource(R.string.chat_thread_context_tokens_with_cap, used, cap, pct)
                        } else {
                            stringResource(R.string.chat_thread_context_tokens_used, used)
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
                        text = stringResource(
                            R.string.chat_thread_context_prompt_completion,
                            usage.promptTokens,
                            usage.completionTokens,
                        ),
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
                        contentDescription = stringResource(R.string.chat_thread_loading_context_breakdown_cd),
                    )
                }
            } else if (breakdown != null) {
                if (breakdown.categories.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.chat_thread_allocation_by_category),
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
                                    text = stringResource(R.string.chat_thread_tokens_short, cat.tokens),
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                if (breakdown.contextFiles.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.chat_thread_context_files),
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
                                    text = stringResource(R.string.chat_thread_est_tokens_short, file.estTokens),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            OutlinedTextField(
                value = focusInstruction,
                onValueChange = { focusInstruction = it },
                label = { Text(stringResource(R.string.chat_compact_focus_label)) },
                placeholder = { Text(stringResource(R.string.chat_compact_focus_placeholder)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("chat_compact_focus_input"),
            )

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
                    Text(
                        text = if (isCompacting) {
                            stringResource(R.string.chat_thread_compacting)
                        } else {
                            stringResource(R.string.chat_thread_compact_context)
                        },
                    )
                }
                OutlinedButton(
                    onClick = onDismiss,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.chat_thread_close))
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
                    text = stringResource(R.string.chat_thread_compact_confirm_title),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.chat_thread_compact_confirm_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCompactConfirm = false
                        onCompactContext(focusInstruction.trim().takeIf { it.isNotEmpty() })
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.chat_thread_compact_confirm_action))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCompactConfirm = false },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
internal fun CheckpointsSheet(
    rollbackState: RollbackListResult?,
    isLoading: Boolean,
    isRestoring: Boolean,
    isRunning: Boolean,
    onRestoreCheckpoint: (hash: String, includeUserEdits: Boolean) -> Unit,
    onDismiss: () -> Unit,
    onLoadCheckpointDiff: (suspend (String) -> RollbackDiffResult?)? = null,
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
                text = stringResource(R.string.chat_thread_checkpoints_title),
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
                        contentDescription = stringResource(R.string.chat_thread_loading_checkpoints_cd),
                    )
                }
            } else if (rollbackState == null || !rollbackState.enabled) {
                Text(
                    text = stringResource(R.string.chat_thread_checkpoints_disabled),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (rollbackState.checkpoints.isEmpty()) {
                Text(
                    text = stringResource(R.string.chat_thread_checkpoints_empty),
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
                                        text = stringResource(
                                            R.string.chat_thread_checkpoint_meta,
                                            cp.hash.take(8),
                                            cp.timestamp,
                                        ),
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
                                    Text(stringResource(R.string.chat_thread_restore))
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
        var includeUserEdits by rememberSaveable(confirmHash) { mutableStateOf(false) }
        var diffResult by remember(confirmHash) { mutableStateOf<RollbackDiffResult?>(null) }
        var isLoadingDiff by remember(confirmHash) { mutableStateOf(onLoadCheckpointDiff != null) }
        val latestDiffLoader by rememberUpdatedState(onLoadCheckpointDiff)

        LaunchedEffect(confirmHash) {
            val loader = latestDiffLoader ?: return@LaunchedEffect
            isLoadingDiff = true
            diffResult = loader(confirmHash)
            isLoadingDiff = false
        }

        AlertDialog(
            onDismissRequest = { pendingRestoreHash = null },
            title = {
                Text(
                    text = stringResource(R.string.chat_thread_restore_checkpoint_title),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (includeUserEdits) {
                            stringResource(R.string.chat_thread_restore_checkpoint_body_include_edits, confirmHash.take(8))
                        } else {
                            stringResource(R.string.chat_thread_restore_checkpoint_body, confirmHash.take(8))
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (isLoadingDiff) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HyloLoadingIndicator(
                                modifier = Modifier.size(16.dp),
                                contentDescription = stringResource(R.string.chat_thread_restore_checkpoint_loading_diff_cd),
                            )
                            Text(
                                text = stringResource(R.string.chat_thread_restore_checkpoint_loading_diff),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else if (diffResult != null && (diffResult!!.stat.isNotBlank() || diffResult!!.diff.isNotBlank())) {
                        val loaded = diffResult!!
                        val semanticColors = LocalHyloSemanticColors.current
                        Surface(
                            shape = HyloShapeTokens.Medium,
                            color = MaterialTheme.colorScheme.surfaceContainerLowest,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_checkpoint_diff_preview"),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 180.dp)
                                    .verticalScroll(rememberScrollState())
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (loaded.stat.isNotBlank()) {
                                    Text(
                                        text = loaded.stat,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (loaded.diff.isNotBlank()) {
                                    loaded.diff.lineSequence().take(80).forEach { line ->
                                        val tint = when {
                                            line.startsWith("+") && !line.startsWith("+++") -> semanticColors.success
                                            line.startsWith("-") && !line.startsWith("---") -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.onSurface
                                        }
                                        Text(
                                            text = line,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                            color = tint,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .clip(HyloShapeTokens.Small)
                            .clickable(role = Role.Checkbox) { includeUserEdits = !includeUserEdits }
                            .padding(horizontal = 4.dp)
                            .testTag("chat_checkpoint_include_user_edits"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        androidx.compose.material3.Checkbox(
                            checked = includeUserEdits,
                            onCheckedChange = null,
                        )
                        Text(
                            text = stringResource(R.string.chat_thread_restore_checkpoint_include_user_edits),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRestoreHash = null
                        onRestoreCheckpoint(confirmHash, includeUserEdits)
                    },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("chat_checkpoint_confirm_restore"),
                ) {
                    Text(stringResource(R.string.chat_thread_restore))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRestoreHash = null },
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.action_cancel))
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
                text = stringResource(R.string.chat_thread_edit_queued_title),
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
                Text(
                    text = stringResource(R.string.chat_thread_update),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}

@Composable
private fun ChatAttachOptionsSheet(
    onTakePhoto: () -> Unit,
    onPickPhotos: () -> Unit,
    onPickFiles: () -> Unit,
    onOpenQuickPhrases: () -> Unit,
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
                text = stringResource(R.string.chat_thread_attach_title),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
            )
            HyloSegmentedListGroup {
                ChatAttachOptionRow(
                    icon = Icons.Rounded.CameraAlt,
                    title = stringResource(R.string.chat_thread_attach_take_photo),
                    subtitle = stringResource(R.string.chat_thread_attach_take_photo_sub),
                    onClick = onTakePhoto,
                    index = 0,
                    count = 4,
                    modifier = Modifier.testTag(ChatTestTags.CHAT_ATTACH_TAKE_PHOTO),
                )
                ChatAttachOptionRow(
                    icon = Icons.Rounded.PhotoLibrary,
                    title = stringResource(R.string.chat_thread_attach_photo_library),
                    subtitle = stringResource(R.string.chat_thread_attach_photo_library_sub),
                    onClick = onPickPhotos,
                    index = 1,
                    count = 4,
                    modifier = Modifier.testTag(ChatTestTags.CHAT_ATTACH_PHOTO_LIBRARY),
                )
                ChatAttachOptionRow(
                    icon = Icons.Rounded.AttachFile,
                    title = stringResource(R.string.chat_thread_attach_files),
                    subtitle = stringResource(R.string.chat_thread_attach_files_sub),
                    onClick = onPickFiles,
                    index = 2,
                    count = 4,
                    modifier = Modifier.testTag(ChatTestTags.CHAT_ATTACH_FILES),
                )
                ChatAttachOptionRow(
                    icon = Icons.Rounded.AutoAwesome,
                    title = stringResource(R.string.chat_thread_attach_quick_phrases),
                    subtitle = stringResource(R.string.chat_thread_attach_quick_phrases_sub),
                    onClick = onOpenQuickPhrases,
                    index = 3,
                    count = 4,
                    modifier = Modifier.testTag(ChatTestTags.CHAT_ATTACH_QUICK_PHRASES),
                )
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
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
        },
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )
        },
        modifier = modifier.hyloSegmentedListItem(
            index = index,
            count = count,
            minHeight = 56.dp,
        ),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = colorScheme.onSurface,
        )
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
        animationSpec = HyloMotion.effectsFast(),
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
                val routineStateDesc = stringResource(
                    if (expanded) {
                        R.string.chat_thread_state_expanded
                    } else {
                        R.string.chat_thread_state_collapsed
                    },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .clickable(role = Role.Button) {
                            haptics(HyloHapticEvent.TICK)
                            onToggleExpanded()
                        }
                        .semantics {
                            stateDescription = routineStateDesc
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
                                text = stringResource(R.string.chat_thread_mark_all_read),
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
                    enter = chatSmoothExpandEnter(),
                    exit = chatSmoothExpandExit(),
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
    LongSectionDetailsSheet(
        title = item.jobName.ifBlank { "Routine output" },
        markdownBody = item.preview.ifBlank { "No output text recorded for this run." },
        onDismiss = onDismiss,
        testTag = ChatTestTags.CHAT_ROUTINE_PREVIEW_SHEET,
    )
}

@Composable
private fun BufferingReplyPill() {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, hairlineBorderColor(colorScheme)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(ChatTestTags.CHAT_BUFFERING_REPLY_PILL),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            HyloLoadingIndicator(
                modifier = Modifier.size(16.dp),
                contentDescription = stringResource(R.string.chat_thread_writing_reply_cd),
            )
            Text(
                text = stringResource(R.string.chat_thread_writing_reply_ellipsis),
                style = MaterialTheme.typography.labelLarge,
                color = secondaryMetaInk(colorScheme),
            )
        }
    }
}

@Composable
private fun FoldedTurnActivityRow(
    turnKey: String,
    reasoningText: String,
    toolGroups: List<AssistantTurnPart.ToolGroup>,
    onLoadFullToolOutput: ((ToolCallItem) -> Unit)? = null,
) {
    var expanded by rememberSaveable("folded_$turnKey") { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HyloMotion.effectsFast(),
        label = "folded_turn_chevron",
    )
    val colorScheme = MaterialTheme.colorScheme
    val successColor = LocalHyloSemanticColors.current.success
    val metaInk = secondaryMetaInk(colorScheme)
    val hasReasoning = reasoningText.isNotBlank()
    val allTools = remember(toolGroups) { toolGroups.flatMap { it.tools } }
    val totalTools = allTools.size
    val totalDurationSeconds = remember(toolGroups) {
        val explicit = toolGroups.mapNotNull { it.totalDurationSeconds }
        if (explicit.isNotEmpty()) explicit.sum() else null
    }
    val summaryLabel = when {
        hasReasoning && totalTools > 0 ->
            pluralStringResource(R.plurals.chat_thread_thought_used_tools, totalTools, totalTools)
        totalTools > 0 ->
            pluralStringResource(R.plurals.chat_thread_used_tools, totalTools, totalTools)
        else -> stringResource(R.string.chat_thread_thought_process)
    }
    val foldedStateDesc = stringResource(
        if (expanded) {
            R.string.chat_thread_state_expanded
        } else {
            R.string.chat_thread_state_collapsed
        },
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics {
                    stateDescription = foldedStateDesc
                }
                .testTag("${ChatTestTags.CHAT_FOLDED_TURN_PREFIX}$turnKey"),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, hairlineBorderColor(colorScheme)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (allTools.isNotEmpty()) {
                        OverlappingToolKindIcons(tools = allTools)
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = successColor.copy(alpha = 0.14f),
                            modifier = Modifier.size(20.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = successColor,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = summaryLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (totalDurationSeconds != null) {
                        Text(
                            text = String.format(Locale.US, "%.1fs", totalDurationSeconds),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = HyloMonoFontFamily,
                                fontFeatureSettings = "tnum",
                            ),
                            color = metaInk,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = metaInk,
                        modifier = Modifier.rotate(chevronRotation),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = chatSmoothExpandEnter(),
            exit = chatSmoothExpandExit(),
        ) {
            UnifiedTurnProcessRail(
                turnKey = "${turnKey}_folded",
                reasoningText = reasoningText,
                isReasoningStreaming = false,
                toolGroups = toolGroups,
                initialReasoningExpanded = hasReasoning,
                initialToolsExpanded = totalTools > 0,
                onLoadFullToolOutput = onLoadFullToolOutput,
            )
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
                text = stringResource(R.string.chat_thread_display_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
            Text(
                text = stringResource(R.string.chat_thread_display_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant,
            )

            HyloSegmentedListGroup {
                ChatDisplaySwitchRow(
                    title = stringResource(R.string.chat_thread_display_tool_calls),
                    subtitle = stringResource(R.string.chat_thread_display_tool_calls_sub),
                    checked = effective.showToolCalls,
                    onCheckedChange = { next ->
                        haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                        onUpdateOverrides(overrides.copy(showToolCalls = next))
                    },
                    index = 0,
                    count = 5,
                    testTag = ChatTestTags.CHAT_DISPLAY_TOGGLE_TOOLS,
                )
                ChatDisplaySwitchRow(
                    title = stringResource(R.string.chat_thread_display_thinking),
                    subtitle = stringResource(R.string.chat_thread_display_thinking_sub),
                    checked = effective.showThinking,
                    onCheckedChange = { next ->
                        haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                        onUpdateOverrides(overrides.copy(showThinking = next))
                    },
                    index = 1,
                    count = 5,
                    testTag = ChatTestTags.CHAT_DISPLAY_TOGGLE_THINKING,
                )
                ChatDisplaySwitchRow(
                    title = stringResource(R.string.chat_thread_display_fold_turns),
                    subtitle = stringResource(R.string.chat_thread_display_fold_turns_sub),
                    checked = effective.foldFinishedTurns,
                    onCheckedChange = { next ->
                        haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                        onUpdateOverrides(overrides.copy(foldFinishedTurns = next))
                    },
                    index = 2,
                    count = 5,
                    testTag = ChatTestTags.CHAT_DISPLAY_TOGGLE_FOLD,
                )
                ChatDisplaySwitchRow(
                    title = stringResource(R.string.chat_thread_display_link_previews),
                    subtitle = stringResource(R.string.chat_thread_display_link_previews_sub),
                    checked = effective.showLinkPreviews,
                    onCheckedChange = { next ->
                        haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                        onUpdateOverrides(overrides.copy(showLinkPreviews = next))
                    },
                    index = 3,
                    count = 5,
                    testTag = ChatTestTags.CHAT_DISPLAY_TOGGLE_LINKS,
                )
                ChatDisplaySwitchRow(
                    title = stringResource(R.string.chat_thread_display_memory_updates),
                    subtitle = stringResource(R.string.chat_thread_display_memory_updates_sub),
                    checked = effective.showMemoryUpdates,
                    onCheckedChange = { next ->
                        haptics(if (next) HyloHapticEvent.TOGGLE_ON else HyloHapticEvent.TOGGLE_OFF)
                        onUpdateOverrides(overrides.copy(showMemoryUpdates = next))
                    },
                    index = 4,
                    count = 5,
                    testTag = ChatTestTags.CHAT_DISPLAY_TOGGLE_MEMORY,
                )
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
                    Text(stringResource(R.string.chat_thread_reset_to_defaults))
                }

                FilledTonalButton(
                    onClick = onDismiss,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(
                        text = stringResource(R.string.chat_thread_done),
                        style = MaterialTheme.typography.labelLargeEmphasized,
                    )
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
    index: Int,
    count: Int,
    testTag: String,
) {
    SegmentedListItem(
        checked = checked,
        onCheckedChange = onCheckedChange,
        shapes = ListItemDefaults.segmentedShapes(index = index, count = count),
        colors = HyloSegmentedListDefaults.colors(),
        supportingContent = {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
            )
        },
        modifier = Modifier
            .hyloSegmentedListItem(index = index, count = count)
            .testTag(testTag),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

private const val BROWSER_HANDOFF_AUTO_OPEN_GRACE_MS: Long = 15_000L
