package app.pixelmark.hylo.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.ui.graphics.vector.ImageVector
import app.pixelmark.hylo.core.designsystem.component.AgentShapeId

/**
 * Top-level hubs of Hylo's adaptive Studio Deck shell (`D15`,
 * `docs/creative/DIRECTION-wave1-m3e.md` §5.B & §5.D).
 */
enum class TopLevelDestination(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val emptyHubShape: AgentShapeId,
) {
    CHATS(
        label = "Chats",
        selectedIcon = Icons.AutoMirrored.Filled.Chat,
        unselectedIcon = Icons.AutoMirrored.Outlined.Chat,
        emptyHubShape = AgentShapeId.COOKIE_9,
    ),
    INBOX(
        label = "Inbox",
        selectedIcon = Icons.Filled.Inbox,
        unselectedIcon = Icons.Outlined.Inbox,
        emptyHubShape = AgentShapeId.SOFT_BURST,
    ),
    AGENTS(
        label = "Agents",
        selectedIcon = Icons.Filled.Hub,
        unselectedIcon = Icons.Outlined.Hub,
        emptyHubShape = AgentShapeId.CLOVER_4,
    ),
    ROUTINES(
        label = "Routines",
        selectedIcon = Icons.Filled.Schedule,
        unselectedIcon = Icons.Outlined.Schedule,
        emptyHubShape = AgentShapeId.SUNNY,
    ),
    HOST(
        label = "Host",
        selectedIcon = Icons.Filled.Dns,
        unselectedIcon = Icons.Outlined.Dns,
        emptyHubShape = AgentShapeId.PENTAGON,
    ),
}
