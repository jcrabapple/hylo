package app.pixelmark.hylo.ui.chat

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.core.database.entity.AgentProfileEntity
import app.pixelmark.hylo.core.database.entity.SessionSummaryEntity
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.system.intent.HyloSystemAction
import app.pixelmark.hylo.system.intent.HyloSystemIntents
import app.pixelmark.hylo.system.intent.StartNewChatSource
import java.util.Locale

sealed interface ShareTargetSelection {
    data class NewChat(val profileName: String) : ShareTargetSelection
    data class ExistingChat(val session: SessionSummaryEntity) : ShareTargetSelection
}

internal fun filterShareTargetSessions(
    pinnedSessions: List<SessionSummaryEntity>,
    sessions: List<SessionSummaryEntity>,
    query: String,
): List<SessionSummaryEntity> {
    val combined = buildList {
        val seen = HashSet<Triple<String, String, String>>()
        for (session in pinnedSessions + sessions) {
            if (session.isArchived) continue
            val key = Triple(session.machineId, session.profileName, session.sessionId)
            if (seen.add(key)) {
                add(session)
            }
        }
    }
    val trimmedQuery = query.trim()
    if (trimmedQuery.isEmpty()) return combined
    return combined.filter { session ->
        session.title.contains(trimmedQuery, ignoreCase = true) ||
            session.profileName.contains(trimmedQuery, ignoreCase = true) ||
            session.preview.contains(trimmedQuery, ignoreCase = true) ||
            session.projectName?.contains(trimmedQuery, ignoreCase = true) == true
    }
}

private fun attachmentIconForMime(mimeType: String, isImage: Boolean): ImageVector {
    val normalized = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
    return when {
        isImage || normalized.startsWith("image/") -> Icons.Rounded.Image
        normalized == "application/pdf" -> Icons.Rounded.PictureAsPdf
        normalized.startsWith("audio/") -> Icons.Rounded.AudioFile
        normalized == "application/json" -> Icons.Rounded.Code
        else -> Icons.Rounded.Description
    }
}

private fun attachmentTypeLabel(mimeType: String, isImage: Boolean): String {
    val normalized = mimeType.substringBefore(';').trim().lowercase(Locale.ROOT)
    return when {
        isImage || normalized.startsWith("image/") -> "Image"
        normalized == "application/pdf" -> "PDF"
        normalized == "application/json" -> "JSON"
        normalized.startsWith("audio/") -> "Audio"
        normalized.startsWith("text/") -> "Text"
        else -> "File"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareTargetPickerSheet(
    action: HyloSystemAction.StartNewChat,
    profiles: List<AgentProfileEntity>,
    activeProfileName: String,
    pinnedSessions: List<SessionSummaryEntity>,
    sessions: List<SessionSummaryEntity>,
    isConnected: Boolean,
    isConfirming: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (ShareTargetSelection) -> Unit,
) {
    val context = LocalContext.current
    val initialProfile = remember(action, activeProfileName) {
        action.profileOverride?.takeIf { it.isNotBlank() } ?: activeProfileName
    }
    var selectedProfile by remember(action) { mutableStateOf(initialProfile) }
    var selectedTarget by remember(action) {
        mutableStateOf<ShareTargetSelection>(ShareTargetSelection.NewChat(initialProfile))
    }
    var searchQuery by remember(action) { mutableStateOf("") }

    val allAttachmentUris: List<Pair<Uri, Boolean>> = remember(action.sharedFileUris, action.sharedImageUris) {
        action.sharedFileUris.map { it to false } + action.sharedImageUris.map { it to true }
    }
    var primaryAttachmentMeta by remember(allAttachmentUris) {
        mutableStateOf<SharedAttachmentPreviewMeta?>(null)
    }

    LaunchedEffect(allAttachmentUris) {
        val first = allAttachmentUris.firstOrNull()
        primaryAttachmentMeta = if (first != null) {
            querySharedUriPreviewMeta(
                context = context.applicationContext,
                uri = first.first,
                isImage = first.second,
            )
        } else {
            null
        }
    }

    val filteredSessions = remember(pinnedSessions, sessions, searchQuery) {
        filterShareTargetSessions(
            pinnedSessions = pinnedSessions,
            sessions = sessions,
            query = searchQuery,
        )
    }

    val headerTitle = if (action.source == StartNewChatSource.PROCESS_TEXT) {
        "Ask Hylo"
    } else {
        "Share to Hylo"
    }
    val droppedTotal = action.droppedImageCount + action.droppedFileCount

    HyloBottomSheet(
        onDismissRequest = {
            if (!isConfirming) onDismiss()
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        showDragHandle = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Header
            Text(
                text = headerTitle,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )

            // 2. Shared Attachment / Text Preview Card
            val hasAttachments = allAttachmentUris.isNotEmpty()
            val hasText = !action.initialText.isNullOrBlank()
            if (hasAttachments || hasText || action.textWasTruncated || droppedTotal > 0 || !isConnected) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (hasAttachments) {
                            val meta = primaryAttachmentMeta
                            val firstIsImage = allAttachmentUris.first().second
                            val displayName = meta?.displayName
                                ?: allAttachmentUris.first().first.lastPathSegment
                                    ?.substringAfterLast('/')
                                    ?.takeIf { it.isNotBlank() }
                                ?: if (firstIsImage) "Shared image" else "Shared file"
                            val mime = meta?.mimeType
                                ?: if (firstIsImage) "image/*" else "application/octet-stream"
                            val subtitleParts = buildList {
                                add(attachmentTypeLabel(mime, firstIsImage))
                                meta?.sizeBytes?.let { add(formatAttachmentByteSize(it)) }
                                val extraCount = allAttachmentUris.size - 1
                                if (extraCount > 0) {
                                    add("+$extraCount more")
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = attachmentIconForMime(mime, firstIsImage),
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = subtitleParts.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        if (hasText) {
                            if (hasAttachments) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                                )
                            }
                            Text(
                                text = action.initialText.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        if (action.textWasTruncated) {
                            Text(
                                text = "Trimmed to 16 KB to fit the composer draft.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (droppedTotal > 0) {
                            Text(
                                text = "$droppedTotal additional attachment(s) skipped (max ${HyloSystemIntents.MAX_SHARED_IMAGES})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (!isConnected) {
                            Text(
                                text = "Connecting to host — selected chat will open automatically once connected.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 3. Search Field
            if (pinnedSessions.isNotEmpty() || sessions.isNotEmpty()) {
                TextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = "Search chats",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .testTag("share_target_search_field"),
                )
            }

            // 4. Start a New Chat + Agent Profile Chips
            val isNewChatSelected = selectedTarget is ShareTargetSelection.NewChat
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isNewChatSelected) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                    } else {
                        Color.Transparent
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(enabled = !isConfirming) {
                            selectedTarget = ShareTargetSelection.NewChat(selectedProfile)
                        }
                        .testTag("share_target_new_chat_row"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddComment,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "Start a new chat",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (isNewChatSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }

                if (profiles.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        profiles.forEach { profile ->
                            val chipSelected = isNewChatSelected && profile.profileName == selectedProfile
                            FilterChip(
                                selected = chipSelected,
                                onClick = {
                                    selectedProfile = profile.profileName
                                    selectedTarget = ShareTargetSelection.NewChat(profile.profileName)
                                },
                                enabled = !isConfirming,
                                leadingIcon = if (chipSelected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                } else {
                                    null
                                },
                                label = { Text("@${profile.profileName}") },
                                shape = RoundedCornerShape(50),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                                    selectedLabelColor = MaterialTheme.colorScheme.onSurface,
                                    selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
                                ),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                                    .testTag("incoming_chat_profile_chip_${profile.profileName}"),
                            )
                        }
                    }
                }
            }

            // 5. Recent Chats Section
            if (pinnedSessions.isNotEmpty() || sessions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Recent chats",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                    if (filteredSessions.isEmpty()) {
                        Text(
                            text = "No matching chats",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(
                                items = filteredSessions,
                                key = { "${it.machineId}:${it.profileName}:${it.sessionId}" },
                            ) { session ->
                                val isRowSelected = (selectedTarget as? ShareTargetSelection.ExistingChat)
                                    ?.session
                                    ?.let {
                                        it.machineId == session.machineId &&
                                            it.profileName == session.profileName &&
                                            it.sessionId == session.sessionId
                                    } == true
                                val sessionTitle = SessionTitleGenerator.sanitizeTitle(session.title)
                                    .ifBlank { "Untitled chat" }
                                val timeLabel = formatRelativeTime(session.lastActiveAtEpochMs)
                                val subtitle = if (timeLabel.isNotBlank()) {
                                    "@${session.profileName} · $timeLabel"
                                } else {
                                    "@${session.profileName}"
                                }

                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = if (isRowSelected) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                    } else {
                                        Color.Transparent
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable(enabled = !isConfirming) {
                                            selectedTarget = ShareTargetSelection.ExistingChat(session)
                                        }
                                        .testTag("share_target_session_row_${session.sessionId}"),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 56.dp)
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                if (session.isPinned) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.PushPin,
                                                        contentDescription = "Pinned",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                }
                                                Text(
                                                    text = sessionTitle,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            Text(
                                                text = subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (isRowSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(start = 8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Bottom Action Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    enabled = !isConfirming,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = { onConfirm(selectedTarget) },
                    enabled = !isConfirming,
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag("share_target_confirm_button"),
                ) {
                    Text(if (isConfirming) "Preparing…" else "Share to chat")
                }
            }
        }
    }
}
