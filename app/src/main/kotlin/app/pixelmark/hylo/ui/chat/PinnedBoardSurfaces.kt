package app.pixelmark.hylo.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloLoadingIndicator
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.designsystem.type.HyloMonoFontFamily
import app.pixelmark.hylo.core.genui.state.GenUiBoardLoadState
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.genui.state.LivingBriefSnapshotExtractor
import app.pixelmark.hylo.core.genui.state.LivingBriefWidgetSnapshot
import app.pixelmark.hylo.core.genui.ui.GenUiBoardHost

/** Repository + registry pair needed to mount a pinned [GenUiBoardHost] outside the transcript. */
@Immutable
class PinnedBoardHostDeps(
    val repository: GenUiBoardRepository,
    val registry: GenUiLivingBoardRegistry,
)

/** Pin bindings handed to the Active Chat so in-transcript boards expose Pin / Unpin (`P5-D1`). */
@Immutable
class PinnedBoardsChatBindings(
    val pinnedTodayBoardId: String? = null,
    val pinnedTeammateBoardId: String? = null,
    val teammateLabel: String? = null,
    val onPinToTeammate: (blockId: String) -> Unit = {},
    val onPinToToday: (blockId: String) -> Unit = {},
    val onUnpinFromTeammate: () -> Unit = {},
    val onUnpinFromToday: () -> Unit = {},
    val onOpenTodayBoard: () -> Unit = {},
    val onOpenTeammateLivingBoard: () -> Unit = {},
)

/** Everything the hero card needs to mount its `Living Board` drawer (`P5-D2`). */
@Immutable
class HeroLivingBoardConfig(
    val deps: PinnedBoardHostDeps,
    val target: GenUiGatewayTarget?,
    val isRefreshing: Boolean,
    val expandRequestToken: Int,
    val onRefresh: () -> Unit,
    val onUnpin: () -> Unit,
    val onSendPrompt: (String) -> Unit,
    val onBoardLoaded: () -> Unit,
)

internal fun PinnedBoardsChatBindings?.isTeammatePinned(blockId: String): Boolean =
    this?.pinnedTeammateBoardId?.equals(blockId, ignoreCase = true) == true

internal fun PinnedBoardsChatBindings?.isTodayPinned(blockId: String): Boolean =
    this?.pinnedTodayBoardId?.equals(blockId, ignoreCase = true) == true

object PinnedBoardTestTags {
    const val TODAY_SHEET = "pinned_today_sheet"
    const val TODAY_REFRESH = "pinned_today_refresh"
    const val TODAY_UNPIN = "pinned_today_unpin"
    const val TODAY_CLOSE = "pinned_today_close"
    const val TODAY_EMPTY = "pinned_today_empty"
    const val TODAY_RETRY = "pinned_today_retry"
    const val LIVING_BOARD_HEADER = "agent_living_board_header"
    const val LIVING_BOARD_REFRESH = "agent_living_board_refresh"
    const val LIVING_BOARD_BODY = "agent_living_board_body"
    const val LIVING_BOARD_EMPTY = "agent_living_board_empty"
    const val LIVING_BOARD_CHEVRON = "agent_living_board_chevron"
}

/** Re-runs [onLoaded] every time the pinned board becomes `Ready` or refreshes in place. */
@Composable
internal fun PinnedBoardSnapshotEffect(
    repository: GenUiBoardRepository,
    target: GenUiGatewayTarget?,
    blockId: String,
    onLoaded: () -> Unit,
) {
    if (target == null) return
    val holder = remember(repository, target, blockId) { repository.stateHolderFor(target, blockId) }
    val state by holder.loadState.collectAsState()
    LaunchedEffect(state) {
        if (state is GenUiBoardLoadState.Ready) onLoaded()
    }
}

@Composable
private fun rememberBoardTitle(
    deps: PinnedBoardHostDeps,
    target: GenUiGatewayTarget?,
    blockId: String,
): String? {
    if (target == null) return null
    val holder = remember(deps.repository, target, blockId) { deps.repository.stateHolderFor(target, blockId) }
    val state by holder.loadState.collectAsState()
    val ready = state as? GenUiBoardLoadState.Ready ?: return null
    return remember(ready) {
        LivingBriefSnapshotExtractor.extract(
            board = ready.board,
            blockId = blockId,
            profileName = target.profile.orEmpty(),
        ).title.takeIf { it != LivingBriefWidgetSnapshot.DEFAULT_TITLE }
    }
}

/**
 * `"Today"` Living Board bottom sheet (`P5-D3`): header with Refresh / Unpin / Close and a
 * [GenUiBoardHost] bound to [GenUiLivingBoardRegistry.PINNED_TODAY_SCOPE].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayLivingBoardSheet(
    boardId: String,
    profileName: String,
    target: GenUiGatewayTarget?,
    deps: PinnedBoardHostDeps,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onUnpin: () -> Unit,
    onDismiss: () -> Unit,
    onSendPrompt: (String) -> Unit,
    onBoardLoaded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val title = rememberBoardTitle(deps, target, boardId) ?: "#$boardId"
    val unpinTodayDescription = stringResource(R.string.chat_board_unpin_today_cd)
    PinnedBoardSnapshotEffect(deps.repository, target, boardId, onBoardLoaded)

    HyloBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier.testTag(PinnedBoardTestTags.TODAY_SHEET),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .padding(start = 20.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.chat_board_today_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(
                        if (isRefreshing) {
                            R.string.chat_board_today_subtitle_refreshing
                        } else {
                            R.string.chat_board_today_subtitle
                        },
                        profileName,
                        title,
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = HyloMonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .size(HyloMotion.MinimumTouchTarget)
                    .testTag(PinnedBoardTestTags.TODAY_REFRESH),
            ) {
                if (isRefreshing) {
                    HyloLoadingIndicator(
                        modifier = Modifier.size(20.dp),
                        contentDescription = stringResource(R.string.chat_board_refreshing_today_cd),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.chat_board_refresh_today_cd),
                    )
                }
            }
            TextButton(
                onClick = onUnpin,
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag(PinnedBoardTestTags.TODAY_UNPIN)
                    .semantics { contentDescription = unpinTodayDescription },
            ) {
                Text(
                    text = stringResource(R.string.chat_board_unpin),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(HyloMotion.MinimumTouchTarget)
                    .testTag(PinnedBoardTestTags.TODAY_CLOSE),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.chat_board_close_today_cd),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
        ) {
            if (target == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp)
                        .testTag(PinnedBoardTestTags.TODAY_EMPTY),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.chat_board_today_offline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Button(
                        onClick = onRefresh,
                        modifier = Modifier
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .testTag(PinnedBoardTestTags.TODAY_RETRY),
                    ) { Text(stringResource(R.string.chat_board_retry)) }
                }
            } else {
                GenUiBoardHost(
                    blockId = boardId,
                    sessionId = GenUiLivingBoardRegistry.PINNED_TODAY_SCOPE,
                    occurrenceKey = "today_sheet_$boardId",
                    target = target,
                    repository = deps.repository,
                    livingRegistry = deps.registry,
                    onSendPrompt = onSendPrompt,
                    showPinnedIndicator = false,
                    isPinnedToToday = true,
                    onUnpin = onUnpin,
                    onRefresh = onRefresh,
                )
            }
        }
    }
}

/**
 * Collapsed-by-default `"Living Board"` drawer inside `ActiveAgentHeroCard` (`P5-D2`). Expansion
 * survives rotation via `rememberSaveable`.
 */
@Composable
fun AgentLivingBoardDrawer(
    profileName: String,
    pinnedBoardId: String?,
    target: GenUiGatewayTarget?,
    deps: PinnedBoardHostDeps,
    isRefreshing: Boolean,
    expandRequestToken: Int,
    onRefresh: () -> Unit,
    onUnpin: () -> Unit,
    onSendPrompt: (String) -> Unit,
    onBoardLoaded: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(profileName) { mutableStateOf(false) }
    var handledToken by rememberSaveable(profileName) { mutableStateOf(0) }
    LaunchedEffect(expandRequestToken) {
        if (expandRequestToken > handledToken) {
            handledToken = expandRequestToken
            expanded = true
        }
    }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = HyloMotion.spatialFast(),
        label = "living_board_chevron",
    )
    val onContainer = MaterialTheme.colorScheme.onPrimaryContainer
    val drawerStateDescription = stringResource(
        if (expanded) R.string.chat_board_expanded else R.string.chat_board_collapsed,
    )
    val title = if (pinnedBoardId != null) rememberBoardTitle(deps, target, pinnedBoardId) else null
    if (pinnedBoardId != null) {
        PinnedBoardSnapshotEffect(deps.repository, target, pinnedBoardId, onBoardLoaded)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(color = onContainer.copy(alpha = 0.16f))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .clip(HyloShapeTokens.Medium),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .testTag(PinnedBoardTestTags.LIVING_BOARD_HEADER)
                    .semantics { stateDescription = drawerStateDescription },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.PushPin,
                    contentDescription = null,
                    tint = onContainer,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.chat_board_living_board_title),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = onContainer,
                    )
                    Text(
                        text = if (pinnedBoardId == null) {
                            stringResource(R.string.chat_board_none_pinned)
                        } else {
                            title ?: "#$pinnedBoardId"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = onContainer.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (pinnedBoardId != null) {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .size(HyloMotion.MinimumTouchTarget)
                        .testTag(PinnedBoardTestTags.LIVING_BOARD_REFRESH),
                ) {
                    if (isRefreshing) {
                        HyloLoadingIndicator(
                            modifier = Modifier.size(18.dp),
                            color = onContainer,
                            contentDescription = stringResource(R.string.chat_board_refreshing_pinned_cd),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.chat_board_refresh_pinned_cd),
                            tint = onContainer,
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .size(HyloMotion.MinimumTouchTarget)
                    .testTag(PinnedBoardTestTags.LIVING_BOARD_CHEVRON),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = onContainer,
                    modifier = Modifier
                        .size(20.dp)
                        .rotate(chevronRotation),
                )
            }
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(HyloMotion.spatialDefault()) + fadeIn(HyloMotion.effectsFast()),
            exit = shrinkVertically(HyloMotion.spatialDefault()) + fadeOut(HyloMotion.effectsFast()),
        ) {
            if (pinnedBoardId == null || target == null) {
                Surface(
                    shape = HyloShapeTokens.Large,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .testTag(PinnedBoardTestTags.LIVING_BOARD_EMPTY),
                ) {
                    Text(
                        text = if (pinnedBoardId == null) {
                            stringResource(R.string.chat_board_none_pinned_profile, profileName)
                        } else {
                            stringResource(R.string.chat_board_pinned_offline)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            } else {
                GenUiBoardHost(
                    blockId = pinnedBoardId,
                    sessionId = GenUiLivingBoardRegistry.pinnedProfileSessionKey(profileName),
                    occurrenceKey = "hero_${profileName}_$pinnedBoardId",
                    target = target,
                    repository = deps.repository,
                    livingRegistry = deps.registry,
                    onSendPrompt = onSendPrompt,
                    showPinnedIndicator = false,
                    isPinnedToTeammate = true,
                    pinnedTeammateLabel = profileName,
                    onUnpin = onUnpin,
                    onRefresh = onRefresh,
                    shape = HyloShapeTokens.Large,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp)
                        .testTag(PinnedBoardTestTags.LIVING_BOARD_BODY),
                )
            }
        }
    }
}

/** `P5-D3` leading `"Today"` entry pill for `ChatsFilterChipRow` (`48dp` touch envelope). */
@Composable
internal fun TodayEntryPill(
    showLiveDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val openTodayDescription = stringResource(R.string.chat_board_open_today_cd)
    Surface(
        shape = HyloShapeTokens.Full,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        modifier = modifier
            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
            .clip(HyloShapeTokens.Full)
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(ChatTestTags.CHATS_TODAY_PILL)
            .semantics { contentDescription = openTodayDescription },
    ) {
        Row(
            modifier = Modifier
                .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Dashboard,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = stringResource(R.string.chat_board_today_title),
                style = MaterialTheme.typography.labelMediumEmphasized,
                maxLines = 1,
            )
            if (showLiveDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiary),
                )
            }
        }
    }
}
