@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.agents

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import app.pixelmark.hylo.core.database.entity.AgentIdentityDefaults
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.prefs.ChatStyle
import app.pixelmark.hylo.ui.chat.ChatLinkPreviewStrip
import app.pixelmark.hylo.ui.chat.MarkdownContent
import app.pixelmark.hylo.ui.common.LocalUserProfile
import app.pixelmark.hylo.ui.common.UserProfileAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentPolygonAvatar
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.component.HyloFloatingComposerBar
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.component.HyloWavyProgressBar
import app.pixelmark.hylo.core.designsystem.component.LocalHyloFloatingBarInset
import app.pixelmark.hylo.core.designsystem.component.hyloBackdropSource
import app.pixelmark.hylo.core.designsystem.component.rememberHyloBackdropState
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.protocol.RoomContext
import app.pixelmark.hylo.core.protocol.RoomDescriptor
import app.pixelmark.hylo.core.protocol.RoomDriverStatus
import app.pixelmark.hylo.core.protocol.RoomEvent
import app.pixelmark.hylo.core.protocol.RoomMember
import app.pixelmark.hylo.core.protocol.RoomMemberInput
import app.pixelmark.hylo.core.protocol.RoomPendingAction

@Composable
fun GroupRoomsStage(
    uiState: AgentsStudioUiState,
    viewModel: AgentsStudioViewModel,
    modifier: Modifier = Modifier,
    linkPreviewsEnabled: Boolean = true,
    chatStyle: ChatStyle = ChatStyle.STANDARD,
    dismissKeyboardOnSend: Boolean = true,
    showRoomActivityEmoji: Boolean = true,
) {
    val activeRoom = uiState.activeRoom
    if (activeRoom != null) {
        ActiveGroupRoomConversation(
            room = activeRoom,
            uiState = uiState,
            viewModel = viewModel,
            linkPreviewsEnabled = linkPreviewsEnabled,
            chatStyle = chatStyle,
            dismissKeyboardOnSend = dismissKeyboardOnSend,
            showRoomActivityEmoji = showRoomActivityEmoji,
            modifier = modifier,
        )
    } else {
        GroupRoomsRoster(
            uiState = uiState,
            onRefresh = viewModel::refreshRooms,
            onOpenRoom = viewModel::openRoom,
            onCreateRoom = viewModel::createRoom,
            modifier = modifier,
        )
    }
}

@Composable
private fun GroupRoomsRoster(
    uiState: AgentsStudioUiState,
    onRefresh: () -> Unit,
    onOpenRoom: (String) -> Unit,
    onCreateRoom: (String, List<RoomMemberInput>) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCreateSheet by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            top = 12.dp,
            end = 16.dp,
            bottom = 12.dp + LocalHyloFloatingBarInset.current,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "rooms_top_actions") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = { showCreateSheet = true },
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.ROOMS_CREATE_BUTTON),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("New group room", style = MaterialTheme.typography.labelLargeEmphasized)
                }

                FilledTonalIconButton(
                    onClick = onRefresh,
                    modifier = Modifier.defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    ),
                ) {
                    if (uiState.isLoadingRooms) {
                        HyloLoadingIndicator(modifier = Modifier.size(20.dp), contentDescription = "Refreshing rooms")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Refresh rooms",
                        )
                    }
                }
            }
        }

        if (uiState.rooms.isEmpty() && !uiState.isLoadingRooms) {
            item(key = "rooms_empty") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = HyloShapeTokens.ExtraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AgentPolygonAvatar(
                            shapeId = AgentShapeId.CLOVER_4,
                            contentDescription = null,
                            visualSize = 56.dp,
                            content = {
                                Icon(
                                    imageVector = Icons.Rounded.Groups,
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp),
                                )
                            },
                        )
                        Text(
                            text = "No multi-bot rooms yet",
                            style = MaterialTheme.typography.titleLargeEmphasized,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Seat 2 to 6 Hermes agents in one shared room with live @handle routing and approval gates.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = uiState.rooms,
                key = { _, room -> room.roomId },
            ) { index, room ->
                SegmentedListItem(
                    onClick = { onOpenRoom(room.roomId) },
                    shapes = ListItemDefaults.segmentedShapes(index = index, count = uiState.rooms.size),
                    colors = ListItemDefaults.segmentedColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("${AgentsStudioTestTags.ROOM_ROW_PREFIX}${room.roomId}"),
                    leadingContent = {
                        AgentPolygonAvatar(
                            shapeId = AgentShapeId.CLOVER_4,
                            contentDescription = null,
                            monogram = room.name.take(1).uppercase().ifBlank { "R" },
                            visualSize = 44.dp,
                        )
                    },
                    supportingContent = {
                        val handles = room.members.joinToString(" · ") { "@${it.handle.removePrefix("@")}" }
                        Text(
                            text = handles.ifBlank { "${room.members.size} members" },
                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingContent = {
                        Text(
                            text = "${room.members.size} bots",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    },
                    content = {
                        Text(
                            text = room.name.ifBlank { room.roomId },
                            style = MaterialTheme.typography.titleMediumEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }

    if (showCreateSheet) {
        CreateOrEditRoomMembersSheet(
            title = "Create Group Room",
            initialName = "",
            initialSelectedProfiles = uiState.profiles.take(2).map { it.profileName },
            availableProfiles = uiState.profiles,
            showNameField = true,
            confirmLabel = "Create room",
            onConfirm = { name, members ->
                showCreateSheet = false
                onCreateRoom(name, members)
            },
            onDismiss = { showCreateSheet = false },
        )
    }
}

@Composable
private fun ActiveGroupRoomConversation(
    room: RoomDescriptor,
    uiState: AgentsStudioUiState,
    viewModel: AgentsStudioViewModel,
    linkPreviewsEnabled: Boolean,
    chatStyle: ChatStyle = ChatStyle.STANDARD,
    dismissKeyboardOnSend: Boolean = true,
    showRoomActivityEmoji: Boolean = true,
    modifier: Modifier = Modifier,
) {
    var showSettingsSheet by rememberSaveable(room.roomId) { mutableStateOf(false) }
    var showMembersSheet by rememberSaveable(room.roomId) { mutableStateOf(false) }
    var showDisbandConfirm by rememberSaveable(room.roomId) { mutableStateOf(false) }

    val driver = uiState.activeRoomDriverStatus
    val isWorking = driver?.working == true || driver?.running == true
    val activityEmoji = if (showRoomActivityEmoji) resolveRoomActivityEmoji(driver) else null
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag(AgentsStudioTestTags.ROOM_STAGE),
    ) {
        // Centered Group Room Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .defaultMinSize(minHeight = 52.dp),
        ) {
            IconButton(
                onClick = viewModel::closeRoom,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .defaultMinSize(
                        minWidth = HyloMotion.MinimumTouchTarget,
                        minHeight = HyloMotion.MinimumTouchTarget,
                    )
                    .testTag(AgentsStudioTestTags.ROOM_BACK_BUTTON),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to rooms",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (activityEmoji != null) {
                        Text(
                            text = activityEmoji,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.testTag(AgentsStudioTestTags.ROOM_ACTIVITY_EMOJI),
                        )
                    }
                    Text(
                        text = room.name.ifBlank { room.roomId },
                        style = MaterialTheme.typography.titleMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
                Text(
                    text = "${room.members.size} agents · ${uiState.activeRoomContext?.routing ?: "everyone"}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }

            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isWorking) {
                    IconButton(
                        onClick = viewModel::stopActiveRoom,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(AgentsStudioTestTags.ROOM_STOP_BUTTON),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Stop room round",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                IconButton(
                    onClick = { showSettingsSheet = true },
                    modifier = Modifier
                        .defaultMinSize(
                            minWidth = HyloMotion.MinimumTouchTarget,
                            minHeight = HyloMotion.MinimumTouchTarget,
                        )
                        .testTag(AgentsStudioTestTags.ROOM_MEMBERS_BUTTON),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Room members and routing",
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        if (isWorking) {
            HyloWavyProgressBar(
                modifier = Modifier.padding(horizontal = 16.dp),
                contentDescription = "Agents responding in room",
            )
        }

        // Pending Approvals / Failed Task Action Cards
        val pendingActions = driver?.pendingActions.orEmpty()
        if (pendingActions.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pendingActions.forEach { action ->
                    RoomPendingActionCard(
                        action = action,
                        onApproveOnce = { viewModel.approveRoomAction(action, allow = true) },
                        onDeny = { viewModel.approveRoomAction(action, allow = false) },
                        onRetry = { viewModel.retryRoomAction(action) },
                        onDiscard = { viewModel.discardRoomAction(action) },
                    )
                }
            }
        }

        // Chronological Room Event Timeline + Frosted Floating Composer
        val roomListState = rememberLazyListState()
        val roomBackdropState = rememberHyloBackdropState()
        val density = LocalDensity.current
        var roomComposerHeightPx by remember { mutableIntStateOf(0) }
        val roomBottomInsetDp = with(density) {
            WindowInsets.navigationBars.union(WindowInsets.ime).getBottom(density).toDp()
        }
        val roomDockSpaceDp = if (roomComposerHeightPx > 0) {
            with(density) { roomComposerHeightPx.toDp() + 16.dp }
        } else {
            112.dp
        }
        val roomBottomPadding = roomBottomInsetDp + roomDockSpaceDp
        var lastSnappedRoomId by remember { mutableStateOf<String?>(null) }
        var previousRoomEventCount by remember(uiState.activeRoom?.roomId) { mutableIntStateOf(0) }
        LaunchedEffect(uiState.activeRoom?.roomId, uiState.activeRoomEvents.size) {
            val roomId = uiState.activeRoom?.roomId
            val count = uiState.activeRoomEvents.size
            if (roomId != null && count > 0) {
                if (lastSnappedRoomId != roomId) {
                    lastSnappedRoomId = roomId
                    roomListState.scrollToItem(count - 1)
                } else if (count > previousRoomEventCount) {
                    val lastVisible = roomListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                    if (lastVisible >= (previousRoomEventCount - 2).coerceAtLeast(0)) {
                        roomListState.animateScrollToItem(count - 1)
                    }
                }
            }
            previousRoomEventCount = count
        }
        LaunchedEffect(roomListState, roomBackdropState) {
            snapshotFlow {
                roomListState.firstVisibleItemIndex to roomListState.firstVisibleItemScrollOffset
            }.collect {
                roomBackdropState.invalidate()
            }
        }
        LaunchedEffect(roomListState, roomBackdropState) {
            var previousAfterPadding = 0
            snapshotFlow { roomListState.layoutInfo.afterContentPadding }.collect { currentAfterPadding ->
                val delta = currentAfterPadding - previousAfterPadding
                val hadPriorLayout = previousAfterPadding > 0
                previousAfterPadding = currentAfterPadding
                if (hadPriorLayout && delta > 0) {
                    val layoutInfo = roomListState.layoutInfo
                    val totalItems = layoutInfo.totalItemsCount
                    val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                    val nearBottom = totalItems > 0 && lastVisibleIndex >= (totalItems - 2).coerceAtLeast(0)
                    if (nearBottom) {
                        roomListState.scrollBy(delta.toFloat())
                    }
                }
                roomBackdropState.invalidate()
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            LazyColumn(
                state = roomListState,
                modifier = Modifier
                    .fillMaxSize()
                    .hyloBackdropSource(
                        state = roomBackdropState,
                        contentKey = uiState.activeRoomEvents.size,
                    ),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    top = 12.dp,
                    end = 16.dp,
                    bottom = roomBottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(
                    items = uiState.activeRoomEvents,
                    key = { evt -> "${evt.seq}_${evt.eventId}" },
                ) { evt ->
                    RoomEventCard(
                        event = evt,
                        profiles = uiState.profiles,
                        linkPreviewsEnabled = linkPreviewsEnabled,
                        chatStyle = chatStyle,
                        onContinueDiscussion = { discussionId ->
                            viewModel.continueRoomDiscussion(discussionId)
                        },
                    )
                }
            }

            // Room Frosted Floating Composer Bar
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .onSizeChanged { roomComposerHeightPx = it.height },
            ) {
                HyloFloatingComposerBar(backdropState = roomBackdropState) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 44.dp)
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (uiState.roomDraftText.isEmpty()) {
                            Text(
                                text = "Message room or @mention an agent...",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        }
                        BasicTextField(
                            value = uiState.roomDraftText,
                            onValueChange = viewModel::onRoomDraftChanged,
                            maxLines = 4,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    contentDescription = "Message room or mention an agent"
                                }
                                .testTag(AgentsStudioTestTags.ROOM_COMPOSER_INPUT),
                        )
                    }
                    FilledTonalIconButton(
                        onClick = {
                            if (dismissKeyboardOnSend) {
                                keyboardController?.hide()
                                focusManager.clearFocus(force = true)
                            }
                            viewModel.sendRoomMessage()
                        },
                        enabled = uiState.roomDraftText.trim().isNotEmpty() && !uiState.isSendingRoomMessage,
                        modifier = Modifier
                            .defaultMinSize(
                                minWidth = HyloMotion.MinimumTouchTarget,
                                minHeight = HyloMotion.MinimumTouchTarget,
                            )
                            .testTag(AgentsStudioTestTags.ROOM_SEND_BUTTON),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Send to room")
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        RoomSettingsSheet(
            room = room,
            context = uiState.activeRoomContext ?: RoomContext(),
            onSaveContext = { purpose, notes, routing, leadId ->
                showSettingsSheet = false
                viewModel.updateActiveRoomContext(purpose, notes, routing, leadId)
            },
            onEditMembers = {
                showSettingsSheet = false
                showMembersSheet = true
            },
            onDisband = {
                showSettingsSheet = false
                showDisbandConfirm = true
            },
            onDismiss = { showSettingsSheet = false },
        )
    }

    if (showMembersSheet) {
        CreateOrEditRoomMembersSheet(
            title = "Edit Room Members",
            initialName = room.name,
            initialSelectedProfiles = room.members.map { it.profile },
            availableProfiles = uiState.profiles,
            initialMembers = room.members,
            showNameField = false,
            confirmLabel = "Save members",
            onConfirm = { _, members ->
                showMembersSheet = false
                viewModel.updateActiveRoomMembers(members)
            },
            onDismiss = { showMembersSheet = false },
        )
    }

    if (showDisbandConfirm) {
        AlertDialog(
            onDismissRequest = { showDisbandConfirm = false },
            title = { Text("Disband '${room.name}'?", style = MaterialTheme.typography.titleLargeEmphasized) },
            text = { Text("Active turns will be stopped and the room will be archived.") },
            confirmButton = {
                Button(
                    onClick = {
                        showDisbandConfirm = false
                        viewModel.disbandRoom(room.roomId)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text("Disband")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisbandConfirm = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun RoomEventCard(
    event: RoomEvent,
    profiles: List<AgentProfileEntity> = emptyList(),
    linkPreviewsEnabled: Boolean,
    chatStyle: ChatStyle = ChatStyle.STANDARD,
    onContinueDiscussion: (String) -> Unit,
) {
    val text = (event.payload["text"] as? JsonPrimitive)?.contentOrNull.orEmpty()
    when (event.kind) {
        "message.user" -> {
            val colorScheme = MaterialTheme.colorScheme
            val isDark = colorScheme.surface.luminance() < 0.5f
            val cardShape = RoundedCornerShape(
                topStart = HyloShapeTokens.ExtraSmallRadius,
                topEnd = HyloShapeTokens.LargeRadius,
                bottomEnd = HyloShapeTokens.LargeRadius,
                bottomStart = HyloShapeTokens.ExtraSmallRadius,
            )
            val accentRailColor = colorScheme.primary
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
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
                            verticalArrangement = Arrangement.spacedBy(6.dp),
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
                                )
                            }
                            SelectionContainer {
                                Text(
                                    text = text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                    }
                }
                ChatLinkPreviewStrip(
                    text = text,
                    enabled = linkPreviewsEnabled,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        "message.member" -> {
            val senderLabel = event.actor.displayName?.takeIf { it.isNotBlank() }
                ?: event.actor.profile?.takeIf { it.isNotBlank() }
                ?: event.actor.id
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val actorProfileKey = event.actor.profile ?: senderLabel
                    val matchedProfile = profiles.firstOrNull {
                        it.profileName.equals(actorProfileKey, ignoreCase = true) ||
                            it.displayName.equals(actorProfileKey, ignoreCase = true)
                    }
                    val shape = AgentShapeId.fromIdOrDefault(
                        matchedProfile?.shapeId ?: AgentIdentityDefaults.defaultShapeIdForProfile(actorProfileKey),
                    )
                    val avatarBg = matchedProfile?.seedColorArgb?.takeIf { it != 0 }?.let(::Color)
                        ?: MaterialTheme.colorScheme.primaryContainer
                    val avatarFg = if (matchedProfile?.seedColorArgb != null && matchedProfile.seedColorArgb != 0) {
                        if (avatarBg.luminance() > 0.35f) Color.Black else Color.White
                    } else {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    }
                    AgentPolygonAvatar(
                        shapeId = shape,
                        contentDescription = null,
                        monogram = senderLabel.take(1).uppercase(),
                        visualSize = 28.dp,
                        containerColor = avatarBg,
                        contentColor = avatarFg,
                    )
                    Text(
                        text = senderLabel,
                        style = MaterialTheme.typography.labelLargeEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (chatStyle == ChatStyle.BUBBLES) {
                    Surface(
                        shape = HyloShapeTokens.Large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SelectionContainer(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                            MarkdownContent(
                                markdown = text,
                                keyPrefix = "room_${event.eventId}_${event.seq}",
                                linkPreviewsEnabled = linkPreviewsEnabled,
                            )
                        }
                    }
                } else {
                    SelectionContainer {
                        MarkdownContent(
                            markdown = text,
                            keyPrefix = "room_${event.eventId}_${event.seq}",
                            linkPreviewsEnabled = linkPreviewsEnabled,
                        )
                    }
                }
                ChatLinkPreviewStrip(
                    text = text,
                    enabled = linkPreviewsEnabled,
                )
            }
        }

        "room.activity" -> {
            val status = (event.payload["status"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val discussionId = (event.payload["discussion_event_id"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            if (status == "bounded" && discussionId.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = HyloShapeTokens.Medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Round limit reached",
                            style = MaterialTheme.typography.labelMediumEmphasized,
                        )
                        FilledTonalButton(
                            onClick = { onContinueDiscussion(discussionId) },
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Continue")
                        }
                    }
                }
            }
        }

        else -> {
            if (event.kind.startsWith("room.") || event.kind == "turn.failed") {
                val err = (event.payload["error"] as? JsonPrimitive)?.contentOrNull
                val label = err ?: event.kind.replace('.', ' ')
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = if (event.kind == "turn.failed") {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun RoomPendingActionCard(
    action: RoomPendingAction,
    onApproveOnce: () -> Unit,
    onDeny: () -> Unit,
    onRetry: () -> Unit,
    onDiscard: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = HyloShapeTokens.Large,
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = if (action.kind == "approval") {
                    "Approval needed · ${action.memberId}"
                } else {
                    "Action required · ${action.memberId}"
                },
                style = MaterialTheme.typography.labelLargeEmphasized,
            )
            val detail = action.command?.takeIf { it.isNotBlank() }
                ?: action.description?.takeIf { it.isNotBlank() }
                ?: action.error?.takeIf { it.isNotBlank() }
                ?: action.reason
            if (!detail.isNullOrBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = HyloMonoFontFamily),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (action.kind == "approval" && !action.requestId.isNullOrBlank()) {
                    Button(
                        onClick = onApproveOnce,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag("${AgentsStudioTestTags.ROOM_APPROVE_ONCE_PREFIX}${action.requestId}"),
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Allow once")
                    }
                    OutlinedButton(
                        onClick = onDeny,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag("${AgentsStudioTestTags.ROOM_APPROVE_DENY_PREFIX}${action.requestId}"),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Deny")
                    }
                } else {
                    FilledTonalButton(
                        onClick = onRetry,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text("Retry")
                    }
                    TextButton(
                        onClick = onDiscard,
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    ) {
                        Text("Discard")
                    }
                }
            }
        }
    }
}

private data class RoomMemberSheetCandidate(
    val selectionKey: String,
    val profileName: String,
    val displayName: String,
    val existingMember: RoomMember?,
)

@Composable
private fun CreateOrEditRoomMembersSheet(
    title: String,
    initialName: String,
    initialSelectedProfiles: List<String>,
    availableProfiles: List<AgentProfileEntity>,
    showNameField: Boolean,
    confirmLabel: String,
    onConfirm: (name: String, members: List<RoomMemberInput>) -> Unit,
    onDismiss: () -> Unit,
    initialMembers: List<RoomMember> = emptyList(),
) {
    var roomName by rememberSaveable { mutableStateOf(initialName) }
    val initialByKey = remember(initialMembers) {
        initialMembers.associateBy { it.profile.ifBlank { it.memberId } }
    }
    val candidates = remember(availableProfiles, initialMembers) {
        val out = ArrayList<RoomMemberSheetCandidate>()
        val seenKeys = LinkedHashSet<String>()
        for (profile in availableProfiles) {
            val key = profile.profileName
            if (seenKeys.add(key)) {
                out += RoomMemberSheetCandidate(
                    selectionKey = key,
                    profileName = profile.profileName,
                    displayName = profile.displayName,
                    existingMember = initialByKey[key],
                )
            }
        }
        for (member in initialMembers) {
            val key = member.profile.ifBlank { member.memberId }
            if (seenKeys.add(key)) {
                out += RoomMemberSheetCandidate(
                    selectionKey = key,
                    profileName = member.profile.ifBlank { key },
                    displayName = member.displayName?.takeIf { it.isNotBlank() } ?: key,
                    existingMember = member,
                )
            }
        }
        out
    }
    val selectedSet = rememberSaveable(
        candidates.size,
        saver = listSaver<androidx.compose.runtime.snapshots.SnapshotStateMap<String, Boolean>, String>(
            save = { map -> map.filterValues { it }.keys.toList() },
            restore = { keys ->
                mutableStateMapOf<String, Boolean>().apply {
                    candidates.forEach { candidate ->
                        put(candidate.selectionKey, candidate.selectionKey in keys)
                    }
                }
            },
        ),
    ) {
        mutableStateMapOf<String, Boolean>().apply {
            if (initialMembers.isNotEmpty()) {
                initialMembers.forEach { member ->
                    put(member.profile.ifBlank { member.memberId }, true)
                }
            } else {
                initialSelectedProfiles.forEach { put(it, true) }
            }
        }
    }
    val handleOverrides = rememberSaveable(
        candidates.size,
        saver = mapSaver(
            save = { map -> map.toMap() },
            restore = { saved ->
                mutableStateMapOf<String, String>().apply {
                    candidates.forEach { candidate ->
                        put(
                            candidate.selectionKey,
                            saved[candidate.selectionKey] as? String ?: candidate.profileName,
                        )
                    }
                }
            },
        ),
    ) {
        mutableStateMapOf<String, String>().apply {
            availableProfiles.forEach { put(it.profileName, it.profileName) }
            initialMembers.forEach { member ->
                val key = member.profile.ifBlank { member.memberId }
                put(key, member.handle.trim().removePrefix("@").ifBlank { key })
            }
        }
    }

    val selectedMembers = candidates
        .filter { selectedSet[it.selectionKey] == true }
        .map { candidate ->
            val existing = candidate.existingMember
            val rawHandle = handleOverrides[candidate.selectionKey].orEmpty().trim().removePrefix("@")
            RoomMemberInput(
                memberId = existing?.memberId?.takeIf { it.isNotBlank() } ?: candidate.selectionKey,
                profile = existing?.profile?.takeIf { it.isNotBlank() } ?: candidate.profileName,
                handle = rawHandle.ifBlank {
                    existing?.handle?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() }
                        ?: candidate.profileName
                },
                displayName = existing?.displayName?.takeIf { it.isNotBlank() } ?: candidate.displayName,
                target = existing?.target,
            )
        }
    val validationError = AgentsStudioViewModel.validateRoomMembers(selectedMembers)
    val haptics = rememberHyloHaptics()

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            if (showNameField) {
                OutlinedTextField(
                    value = roomName,
                    onValueChange = { roomName = it },
                    label = { Text("Room name") },
                    placeholder = { Text("e.g. Architecture Review") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(AgentsStudioTestTags.ROOM_CREATE_NAME_INPUT),
                )
            }
            Text(
                text = "Select 2 to 6 agents (${selectedMembers.size} selected)",
                style = MaterialTheme.typography.titleSmallEmphasized,
            )
            candidates.forEach { candidate ->
                val checked = selectedSet[candidate.selectionKey] == true
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .toggleable(
                                value = checked,
                                role = Role.Checkbox,
                                onValueChange = { selectedSet[candidate.selectionKey] = it },
                            )
                            .testTag("${AgentsStudioTestTags.ROOM_CREATE_MEMBER_PREFIX}${candidate.selectionKey}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = null,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(candidate.displayName, style = MaterialTheme.typography.bodyMediumEmphasized)
                            Text(
                                "@${candidate.profileName}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (checked) {
                        OutlinedTextField(
                            value = handleOverrides[candidate.selectionKey].orEmpty(),
                            onValueChange = { handleOverrides[candidate.selectionKey] = it },
                            label = { Text("@handle") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 48.dp, top = 4.dp)
                                .testTag("room_create_member_handle_${candidate.selectionKey}"),
                        )
                    }
                }
            }

            if (validationError != null) {
                Text(
                    text = validationError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onConfirm(roomName, selectedMembers)
                    },
                    enabled = validationError == null && (!showNameField || roomName.trim().isNotEmpty()),
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(AgentsStudioTestTags.ROOM_CREATE_SUBMIT_BUTTON),
                ) {
                    Text(confirmLabel, style = MaterialTheme.typography.labelLargeEmphasized)
                }
            }
        }
    }
}

@Composable
private fun RoomSettingsSheet(
    room: RoomDescriptor,
    context: RoomContext,
    onSaveContext: (purpose: String, notes: String, routing: String, leadMemberId: String?) -> Unit,
    onEditMembers: () -> Unit,
    onDisband: () -> Unit,
    onDismiss: () -> Unit,
) {
    var purpose by rememberSaveable(room.roomId) { mutableStateOf(context.purpose) }
    var notes by rememberSaveable(room.roomId) { mutableStateOf(context.notes) }
    var routing by rememberSaveable(room.roomId) { mutableStateOf(context.routing.ifBlank { "everyone" }) }
    var leadMemberId by rememberSaveable(room.roomId) {
        mutableStateOf(context.leadMemberId.ifBlank { room.members.firstOrNull()?.memberId.orEmpty() })
    }
    val haptics = rememberHyloHaptics()

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden,
            enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Room Settings",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Text("Routing mode", style = MaterialTheme.typography.titleSmallEmphasized)
            HyloConnectedButtonGroup(
                items = listOf("everyone", "lead", "auto"),
                selectedItem = routing,
                onSelect = { routing = it },
                labelProvider = { it.replaceFirstChar { ch -> ch.uppercase() } },
            )
            if (routing == "lead" && room.members.isNotEmpty()) {
                Text("Lead agent", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    room.members.forEach { member ->
                        FilterChip(
                            selected = leadMemberId == member.memberId,
                            onClick = { leadMemberId = member.memberId },
                            label = { Text("@${member.handle}") },
                        )
                    }
                }
            }
            OutlinedTextField(
                value = purpose,
                onValueChange = { purpose = it },
                label = { Text("Room purpose") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Shared notes") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            HorizontalDivider()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onEditMembers,
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Edit members")
                }
                OutlinedButton(
                    onClick = {
                        haptics(HyloHapticEvent.REJECT)
                        onDisband()
                    },
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Disband")
                }
            }
            Button(
                onClick = {
                    haptics(HyloHapticEvent.CONFIRM)
                    onSaveContext(purpose, notes, routing, leadMemberId.takeIf { routing == "lead" })
                },
                shape = HyloShapeTokens.Full,
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
            ) {
                Text("Save room settings", style = MaterialTheme.typography.labelLargeEmphasized)
            }
        }
    }
}

internal fun resolveRoomActivityEmoji(driver: RoomDriverStatus?): String? {
    if (driver == null) return null
    val activeMember = driver.memberActivity.firstOrNull { activity ->
        val normalized = activity.status.trim().lowercase()
        normalized.isNotEmpty() && normalized !in setOf(
            "idle",
            "done",
            "completed",
            "stopped",
            "error",
            "failed",
        )
    }
    if (driver.blocked ||
        activeMember?.status?.contains("approval", ignoreCase = true) == true ||
        activeMember?.status?.contains("blocked", ignoreCase = true) == true
    ) {
        return "\u270B"
    }
    val toolName = activeMember?.tool?.trim()?.lowercase().orEmpty()
    if (toolName.isNotEmpty()) {
        return when {
            "terminal" in toolName ||
                "shell" in toolName ||
                "bash" in toolName ||
                "exec" in toolName -> "\uD83D\uDCBB"
            "search" in toolName ||
                "web" in toolName ||
                "browser" in toolName ||
                "grep" in toolName ||
                "find" in toolName -> "\uD83D\uDD0D"
            "write" in toolName ||
                "patch" in toolName ||
                "edit" in toolName ||
                "file" in toolName -> "\uD83D\uDCDD"
            "image" in toolName ||
                "vision" in toolName ||
                "camera" in toolName -> "\uD83D\uDDBC\uFE0F"
            "memory" in toolName || "skill" in toolName -> "\uD83E\uDDE0"
            else -> "\uD83D\uDD27"
        }
    }
    val statusText = activeMember?.status?.trim()?.lowercase().orEmpty()
    return when {
        "think" in statusText || "reason" in statusText -> "\uD83D\uDCAD"
        driver.working || driver.running || statusText.isNotEmpty() -> "\u2728"
        else -> null
    }
}
