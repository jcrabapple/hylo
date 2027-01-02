@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.pixelmark.hylo.ui.inbox

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AddTask
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.ViewKanban
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pixelmark.hylo.R
import app.pixelmark.hylo.core.database.entity.InboxItemEntity
import app.pixelmark.hylo.core.database.entity.InboxListItem
import app.pixelmark.hylo.core.designsystem.component.HyloBottomSheet
import app.pixelmark.hylo.core.designsystem.component.HyloConnectedButtonGroup
import app.pixelmark.hylo.core.designsystem.motion.HyloHapticEvent
import app.pixelmark.hylo.core.designsystem.motion.HyloMotion
import app.pixelmark.hylo.core.designsystem.motion.rememberHyloHaptics
import app.pixelmark.hylo.core.designsystem.shape.HyloShapeTokens
import app.pixelmark.hylo.core.network.inbox.HermesInboxJson
import app.pixelmark.hylo.core.protocol.CronJobItem
import app.pixelmark.hylo.core.protocol.InboxItem
import app.pixelmark.hylo.core.protocol.KanbanBoardMeta
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import java.util.Locale

object InboxActionTestTags {
    const val ACTIONS_STRIP = "inbox_direct_actions_strip"
    const val ACTION_OPEN_KANBAN = "inbox_action_open_kanban"
    const val ACTION_CREATE_KANBAN = "inbox_action_create_kanban"
    const val ACTION_OPEN_URL = "inbox_action_open_url"
    const val ACTION_CHAT_TARGETED = "inbox_action_chat_targeted"
    const val ACTION_CHAT_GENERAL = "inbox_action_chat_general"
    const val ACTION_TRIGGER_ROUTINE = "inbox_action_trigger_routine"
    const val ACTION_OPEN_SESSION = "inbox_action_open_session"
    const val CREATE_KANBAN_SHEET = "inbox_create_kanban_sheet"
    const val CREATE_KANBAN_TITLE = "inbox_create_kanban_title"
    const val CREATE_KANBAN_SUBMIT = "inbox_create_kanban_submit"
}

@Immutable
data class KanbanCardDraft(
    val title: String,
    val body: String,
    val suggestedBoardSlug: String? = null,
    val suggestedAssignee: String? = null,
    val suggestedPriority: Int = 50,
    val sourceUrl: String? = null,
)

@Immutable
sealed interface InboxItemAction {
    val label: String
    val compactLabel: String
    val testTag: String

    @Immutable
    data class OpenKanbanCard(
        val boardSlug: String?,
        val taskId: String,
        override val label: String = "Open Kanban Card",
        override val compactLabel: String = "Open Card",
    ) : InboxItemAction {
        override val testTag: String get() = InboxActionTestTags.ACTION_OPEN_KANBAN
    }

    @Immutable
    data class CreateKanbanCard(
        val draft: KanbanCardDraft,
        override val label: String = "Create Kanban Card",
        override val compactLabel: String = "Kanban Card",
    ) : InboxItemAction {
        override val testTag: String get() = InboxActionTestTags.ACTION_CREATE_KANBAN
    }

    @Immutable
    data class OpenExternalUrl(
        val url: String,
        override val label: String,
        override val compactLabel: String = label,
        val isPullRequest: Boolean = false,
    ) : InboxItemAction {
        override val testTag: String get() = InboxActionTestTags.ACTION_OPEN_URL
    }

    @Immutable
    data class ChatWithPrompt(
        override val label: String,
        override val compactLabel: String,
        val prompt: String,
        val profileName: String? = null,
        val isUrgent: Boolean = false,
        val isGeneralChat: Boolean = false,
    ) : InboxItemAction {
        override val testTag: String
            get() = if (isGeneralChat) {
                InboxActionTestTags.ACTION_CHAT_GENERAL
            } else {
                InboxActionTestTags.ACTION_CHAT_TARGETED
            }
    }

    @Immutable
    data class TriggerRoutine(
        val jobId: String,
        val profileName: String,
        val isResume: Boolean,
        override val label: String = if (isResume) "Resume Routine" else "Run Routine Now",
        override val compactLabel: String = if (isResume) "Resume" else "Run Now",
    ) : InboxItemAction {
        override val testTag: String get() = InboxActionTestTags.ACTION_TRIGGER_ROUTINE
    }

    @Immutable
    data class OpenSourceSession(
        val sessionId: String,
        val sessionTitle: String,
        val profileName: String,
        override val label: String = "Open Source Chat",
        override val compactLabel: String = "Source Chat",
    ) : InboxItemAction {
        override val testTag: String get() = InboxActionTestTags.ACTION_OPEN_SESSION
    }
}

/**
 * Inspects any Hermes Inbox item (or built-in Gateway delivery) and derives ranked, specific,
 * safe direct actions (Kanban card open/create, PR/Issue web link, targeted + general chat,
 * routine run/resume, and source session jump).
 */
object InboxItemActionResolver {
    private val GITHUB_PR_URL_RE = Regex(
        """https://github\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)/pull/(\d+)(?:[/?#][^\s)\]"'<>]*)?""",
        RegexOption.IGNORE_CASE,
    )
    private val GITHUB_ISSUE_URL_RE = Regex(
        """https://github\.com/([A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+)/issues/(\d+)(?:[/?#][^\s)\]"'<>]*)?""",
        RegexOption.IGNORE_CASE,
    )
    private val GENERIC_URL_RE = Regex(
        """https?://[^\s)\]"'<>]+""",
        RegexOption.IGNORE_CASE,
    )
    private val PR_NUMBER_MENTION_RE = Regex(
        """(?i)\b(?:pull\s*request|pr)\s*#?(\d+)\b""",
    )
    private val STITCH_OR_PR_KEYWORD_RE = Regex(
        """(?i)\b(stitch\s+pr|pull\s+request|merge\s+request|pr\s*#\d+)\b""",
    )

    private const val MAX_DRAFT_BODY_CHARS = 1_800
    private const val MAX_CHAT_EXCERPT_CHARS = 2_400

    fun resolve(
        item: InboxListItem,
        knownCronJobs: List<CronJobItem> = emptyList(),
        activeBoardSlug: String? = null,
    ): List<InboxItemAction> {
        val fullEntity = item as? InboxItemEntity
        val extra = parseExtraJson(fullEntity?.extraJson.orEmpty())
        val combinedText = buildString {
            append(item.title)
            append('\n')
            append(item.summary)
            append('\n')
            val body = fullEntity?.body
            if (!body.isNullOrBlank()) {
                append(body)
                append('\n')
            }
            listOf("pr_url", "pull_request_url", "html_url", "url", "link", "target_url").forEach { key ->
                extraString(extra, key)?.let {
                    append(it)
                    append('\n')
                }
            }
        }

        val prMatch = GITHUB_PR_URL_RE.find(combinedText)
        val prUrl = prMatch?.value?.let { cleanExtractedUrl(it) }?.let(SafeHtmlSanitizer::sanitizeExternalUrl)
        val prRepo = prMatch?.groupValues?.getOrNull(1)
        val prNumber = prMatch?.groupValues?.getOrNull(2)
            ?: PR_NUMBER_MENTION_RE.find(combinedText)?.groupValues?.getOrNull(1)
        val isPrAlert = prUrl != null ||
            prNumber != null ||
            STITCH_OR_PR_KEYWORD_RE.containsMatchIn(combinedText) ||
            item.groupLabel.contains("stitch", ignoreCase = true) &&
            (item.title.contains("pr", ignoreCase = true) || item.summary.contains("pr", ignoreCase = true))

        val issueMatch = if (prUrl == null) GITHUB_ISSUE_URL_RE.find(combinedText) else null
        val issueUrl = issueMatch?.value?.let { cleanExtractedUrl(it) }?.let(SafeHtmlSanitizer::sanitizeExternalUrl)
        val issueNumber = issueMatch?.groupValues?.getOrNull(2)

        val extraPrimaryUrl = listOf("pr_url", "pull_request_url", "html_url", "url", "link")
            .firstNotNullOfOrNull { key ->
                extraString(extra, key)?.let { cleanExtractedUrl(it) }?.let(SafeHtmlSanitizer::sanitizeExternalUrl)
            }
        val firstBodyUrl = if (prUrl == null && issueUrl == null && extraPrimaryUrl == null) {
            GENERIC_URL_RE.find(combinedText)
                ?.value
                ?.let { cleanExtractedUrl(it) }
                ?.let(SafeHtmlSanitizer::sanitizeExternalUrl)
        } else {
            null
        }

        val kanbanTaskId = extraString(extra, "task_id") ?: extraString(extra, "kanban_task_id")
        val kanbanBoard = extraString(extra, "board")
            ?: extraString(extra, "board_slug")
            ?: item.groupKey.takeIf { item.source.equals("kanban", ignoreCase = true) && it.isNotBlank() }

        val sourceSessionId = extractSourceSessionId(extra)
        val isFailureOrAttention = item.attention ||
            item.status.equals("failed", ignoreCase = true) ||
            item.status.equals("error", ignoreCase = true) ||
            item.status.equals("crashed", ignoreCase = true) ||
            item.status.equals("timed_out", ignoreCase = true) ||
            item.status.equals("blocked", ignoreCase = true)

        val actions = mutableListOf<InboxItemAction>()

        // 1. Existing Kanban card jump OR Create Kanban Card
        val isKanbanItem = item.source.equals("kanban", ignoreCase = true) ||
            item.category.equals("kanban", ignoreCase = true)
        if (!kanbanTaskId.isNullOrBlank()) {
            actions += InboxItemAction.OpenKanbanCard(
                boardSlug = kanbanBoard,
                taskId = kanbanTaskId,
                label = "Open Kanban Card",
                compactLabel = "Open Card",
            )
        } else if (!(fullEntity == null && isKanbanItem)) {
            val draft = buildKanbanDraft(
                item = item,
                prUrl = prUrl,
                prRepo = prRepo,
                prNumber = prNumber,
                issueUrl = issueUrl,
                issueNumber = issueNumber,
                extraUrl = extraPrimaryUrl ?: firstBodyUrl,
                isPrAlert = isPrAlert,
                isFailureOrAttention = isFailureOrAttention,
                activeBoardSlug = activeBoardSlug,
            )
            actions += InboxItemAction.CreateKanbanCard(
                draft = draft,
                label = if (isPrAlert) "Open Kanban Card for PR" else "Create Kanban Card",
                compactLabel = if (isPrAlert) "Kanban PR Card" else "Kanban Card",
            )
        }

        // 2. External PR / Issue / Link action
        when {
            prUrl != null -> actions += InboxItemAction.OpenExternalUrl(
                url = prUrl,
                label = if (prNumber != null) "Open PR #$prNumber" else "Open PR",
                compactLabel = if (prNumber != null) "PR #$prNumber" else "Open PR",
                isPullRequest = true,
            )
            issueUrl != null -> actions += InboxItemAction.OpenExternalUrl(
                url = issueUrl,
                label = if (issueNumber != null) "Open Issue #$issueNumber" else "Open Issue",
                compactLabel = if (issueNumber != null) "Issue #$issueNumber" else "Open Issue",
                isPullRequest = false,
            )
            extraPrimaryUrl != null -> actions += InboxItemAction.OpenExternalUrl(
                url = extraPrimaryUrl,
                label = "Open Link",
                compactLabel = "Open Link",
                isPullRequest = false,
            )
        }

        // 3. Direct Routine / Scheduler action if matched to a live routine on this host
        if (item.source.equals("scheduler", ignoreCase = true) || item.source.equals("cron", ignoreCase = true)) {
            val matchedJob = findMatchingCronJob(item, knownCronJobs)
            val schedulerKind = extraString(extra, "kind")?.lowercase(Locale.US)
            if (matchedJob != null) {
                val shouldResume = schedulerKind == "paused" || !matchedJob.enabled
                actions += InboxItemAction.TriggerRoutine(
                    jobId = matchedJob.id,
                    profileName = matchedJob.effectiveProfile,
                    isResume = shouldResume,
                )
            }
        }

        // 4. Direct Source Session jump (delegation / artifact)
        if (!sourceSessionId.isNullOrBlank()) {
            actions += InboxItemAction.OpenSourceSession(
                sessionId = sourceSessionId,
                sessionTitle = item.groupLabel.ifBlank { item.title },
                profileName = item.profileName,
            )
        }

        // 5. Targeted Chat action (PR Review, Unblock Kanban, Investigate Failure)
        when {
            isPrAlert -> {
                val prTag = if (prNumber != null) "PR #$prNumber" else "PR"
                actions += InboxItemAction.ChatWithPrompt(
                    label = "Review $prTag in Chat",
                    compactLabel = "Review $prTag",
                    prompt = buildPrReviewChatPrompt(item, prUrl, prRepo, prNumber),
                    profileName = item.profileName.takeIf { it.isNotBlank() },
                    isUrgent = isFailureOrAttention,
                    isGeneralChat = false,
                )
            }
            item.source.equals("kanban", ignoreCase = true) && isFailureOrAttention -> {
                actions += InboxItemAction.ChatWithPrompt(
                    label = "Unblock Task in Chat",
                    compactLabel = "Unblock",
                    prompt = buildKanbanFollowUpPrompt(item, kanbanBoard, kanbanTaskId),
                    profileName = item.profileName.takeIf { it.isNotBlank() },
                    isUrgent = true,
                    isGeneralChat = false,
                )
            }
            isFailureOrAttention -> {
                actions += InboxItemAction.ChatWithPrompt(
                    label = "Investigate Failure",
                    compactLabel = "Investigate",
                    prompt = HermesInboxRepository.buildDiscussInChatPrompt(item),
                    profileName = item.profileName.takeIf { it.isNotBlank() },
                    isUrgent = true,
                    isGeneralChat = false,
                )
            }
        }

        // 6. General Chat about the alert/item (always available for open-ended discussion)
        actions += InboxItemAction.ChatWithPrompt(
            label = if (isFailureOrAttention || isPrAlert) "Chat about this alert" else "Discuss in Chat",
            compactLabel = "Chat",
            prompt = buildGeneralAlertChatPrompt(item, prUrl ?: issueUrl ?: extraPrimaryUrl),
            profileName = item.profileName.takeIf { it.isNotBlank() },
            isUrgent = false,
            isGeneralChat = true,
        )

        return actions
    }

    fun resolveForGatewayItem(
        item: InboxItem,
        activeProfile: String,
        activeBoardSlug: String? = null,
    ): List<InboxItemAction> {
        val title = item.jobName.ifBlank { item.jobId.ifBlank { "Routine Delivery" } }
        val combinedText = "$title\n${item.preview}"
        val prMatch = GITHUB_PR_URL_RE.find(combinedText)
        val prUrl = prMatch?.value?.let { cleanExtractedUrl(it) }?.let(SafeHtmlSanitizer::sanitizeExternalUrl)
        val prNumber = prMatch?.groupValues?.getOrNull(2)
            ?: PR_NUMBER_MENTION_RE.find(combinedText)?.groupValues?.getOrNull(1)
        val isPr = prUrl != null || prNumber != null || STITCH_OR_PR_KEYWORD_RE.containsMatchIn(combinedText)

        val draftBody = buildString {
            if (prUrl != null) {
                append("Pull Request: ")
                append(prUrl)
                append("\n\n")
            }
            if (item.preview.isNotBlank()) {
                append(item.preview.trim().take(MAX_DRAFT_BODY_CHARS))
                append("\n\n")
            }
            append("Source: Hermes Gateway Routine Inbox")
            if (item.jobId.isNotBlank()) append(" (job `${item.jobId}`)")
        }

        val actions = mutableListOf<InboxItemAction>(
            InboxItemAction.CreateKanbanCard(
                draft = KanbanCardDraft(
                    title = if (isPr && prNumber != null && !title.contains("#$prNumber")) {
                        "Review PR #$prNumber: $title"
                    } else {
                        title
                    },
                    body = draftBody,
                    suggestedBoardSlug = activeBoardSlug,
                    suggestedAssignee = activeProfile.takeIf { it.isNotBlank() },
                    suggestedPriority = if (isPr) 80 else 50,
                    sourceUrl = prUrl,
                ),
                label = if (isPr) "Open Kanban Card for PR" else "Create Kanban Card",
                compactLabel = if (isPr) "Kanban PR Card" else "Kanban Card",
            ),
        )
        if (prUrl != null) {
            actions += InboxItemAction.OpenExternalUrl(
                url = prUrl,
                label = if (prNumber != null) "Open PR #$prNumber" else "Open PR",
                compactLabel = if (prNumber != null) "PR #$prNumber" else "Open PR",
                isPullRequest = true,
            )
        }
        actions += InboxItemAction.ChatWithPrompt(
            label = if (isPr) "Chat about PR" else "Chat about alert",
            compactLabel = "Chat",
            prompt = buildString {
                append("Let's talk about this routine inbox delivery: \"$title\".")
                if (prUrl != null) append("\nPR: $prUrl")
                if (item.preview.isNotBlank()) {
                    append("\n\nSummary:\n")
                    append(item.preview.trim().take(MAX_CHAT_EXCERPT_CHARS))
                }
                append("\n\nWhat should we look at or do next?")
            },
            profileName = activeProfile.takeIf { it.isNotBlank() },
            isGeneralChat = true,
        )
        return actions
    }

    /**
     * Picks the primary chat action for the Reader's floating bottom dock.
     */
    fun primaryChatAction(actions: List<InboxItemAction>): InboxItemAction.ChatWithPrompt? =
        actions.filterIsInstance<InboxItemAction.ChatWithPrompt>()
            .firstOrNull { !it.isGeneralChat }
            ?: actions.filterIsInstance<InboxItemAction.ChatWithPrompt>().firstOrNull()

    /**
     * Picks the primary Kanban action (open existing card or create new card) for quick dock access.
     */
    fun primaryKanbanAction(actions: List<InboxItemAction>): InboxItemAction? =
        actions.firstOrNull { it is InboxItemAction.OpenKanbanCard || it is InboxItemAction.CreateKanbanCard }

    /**
     * Returns whether an inbox feed card should surface compact 1-tap quick action pills inline.
     */
    fun shouldShowInlineCardActions(
        item: InboxListItem,
        actions: List<InboxItemAction>,
    ): Boolean {
        if (item.archived) return false
        if (item.attention) return true
        if (item.status.equals("failed", ignoreCase = true) ||
            item.status.equals("error", ignoreCase = true) ||
            item.status.equals("blocked", ignoreCase = true) ||
            item.status.equals("review_requested", ignoreCase = true) ||
            item.status.equals("crashed", ignoreCase = true)
        ) {
            return true
        }
        if (item.source.equals("kanban", ignoreCase = true) ||
            item.source.equals("scheduler", ignoreCase = true) ||
            item.source.equals("delegation", ignoreCase = true)
        ) {
            return true
        }
        return actions.any {
            (it is InboxItemAction.OpenExternalUrl && it.isPullRequest) ||
                (it is InboxItemAction.CreateKanbanCard && it.label.contains("PR", ignoreCase = true))
        }
    }

    private fun buildKanbanDraft(
        item: InboxListItem,
        prUrl: String?,
        prRepo: String?,
        prNumber: String?,
        issueUrl: String?,
        issueNumber: String?,
        extraUrl: String?,
        isPrAlert: Boolean,
        isFailureOrAttention: Boolean,
        activeBoardSlug: String?,
    ): KanbanCardDraft {
        val cleanTitle = item.title.trim().ifBlank { item.groupLabel.ifBlank { "Inbox Follow-up" } }
        val cardTitle = when {
            isPrAlert && prNumber != null && !cleanTitle.contains("#$prNumber") ->
                "PR #$prNumber: $cleanTitle"
            else -> cleanTitle
        }.take(120)

        val readableBody = extractReadableExcerpt(item, MAX_DRAFT_BODY_CHARS)
        val body = buildString {
            if (prUrl != null) {
                append("Pull Request: ")
                append(prUrl)
                if (!prRepo.isNullOrBlank()) append(" ($prRepo)")
                append("\n\n")
            } else if (issueUrl != null) {
                append("Issue: ")
                append(issueUrl)
                if (!issueNumber.isNullOrBlank()) append(" (#$issueNumber)")
                append("\n\n")
            } else if (extraUrl != null) {
                append("Link: ")
                append(extraUrl)
                append("\n\n")
            }

            if (item.summary.isNotBlank()) {
                append(item.summary.trim())
                append("\n\n")
            }
            if (readableBody.isNotBlank() && readableBody != item.summary.trim()) {
                append(readableBody)
                append("\n\n")
            }

            append("Created from Hermes Inbox")
            val meta = buildList {
                if (item.source.isNotBlank()) add("source: ${item.source}")
                if (item.groupLabel.isNotBlank()) add("group: ${item.groupLabel}")
                if (item.profileName.isNotBlank()) add("profile: @${item.profileName}")
                if (item.status.isNotBlank()) add("status: ${item.status}")
            }
            if (meta.isNotEmpty()) {
                append(" (")
                append(meta.joinToString(" · "))
                append(')')
            }
        }

        val suggestedPriority = when {
            item.status.equals("failed", ignoreCase = true) ||
                item.status.equals("error", ignoreCase = true) ||
                item.status.equals("crashed", ignoreCase = true) -> 80
            isPrAlert || isFailureOrAttention -> 80
            else -> 50
        }

        return KanbanCardDraft(
            title = cardTitle,
            body = body.trim(),
            suggestedBoardSlug = activeBoardSlug,
            suggestedAssignee = item.profileName.takeIf { it.isNotBlank() },
            suggestedPriority = suggestedPriority,
            sourceUrl = prUrl ?: issueUrl ?: extraUrl,
        )
    }

    private fun buildPrReviewChatPrompt(
        item: InboxListItem,
        prUrl: String?,
        prRepo: String?,
        prNumber: String?,
    ): String = buildString {
        val label = when {
            !prRepo.isNullOrBlank() && !prNumber.isNullOrBlank() -> "$prRepo PR #$prNumber"
            !prNumber.isNullOrBlank() -> "PR #$prNumber"
            else -> "\"${item.title.trim().ifBlank { "PR alert" }}\""
        }
        append("Please review ")
        append(label)
        append(" from my Hermes Inbox alert.")
        if (!prUrl.isNullOrBlank()) {
            append("\nPR URL: ")
            append(prUrl)
        }
        if (item.title.isNotBlank()) {
            append("\nAlert: ")
            append(item.title.trim())
        }
        if (item.summary.isNotBlank()) {
            append("\n\nSummary:\n")
            append(item.summary.trim())
        }
        val excerpt = extractReadableExcerpt(item, MAX_CHAT_EXCERPT_CHARS)
        if (excerpt.isNotBlank() && excerpt != item.summary.trim()) {
            append("\n\nDetails:\n")
            append(excerpt)
        }
        append("\n\nCheck the diff, CI/review status, and any risks, then recommend whether to merge, request changes, or track follow-up tasks.")
    }

    private fun buildKanbanFollowUpPrompt(
        item: InboxListItem,
        boardSlug: String?,
        taskId: String?,
    ): String = buildString {
        append("Please help unblock this Kanban task from Hermes Inbox: \"")
        append(item.title.trim().ifBlank { taskId ?: "Task" })
        append("\".")
        val meta = buildList {
            if (!boardSlug.isNullOrBlank()) add("Board: $boardSlug")
            if (!taskId.isNullOrBlank()) add("Task ID: $taskId")
            if (item.status.isNotBlank()) add("Outcome: ${item.status}")
        }
        if (meta.isNotEmpty()) {
            append("\n")
            append(meta.joinToString(" · "))
        }
        val excerpt = extractReadableExcerpt(item, MAX_CHAT_EXCERPT_CHARS)
        if (excerpt.isNotBlank()) {
            append("\n\nRun details:\n")
            append(excerpt)
        }
        append("\n\nDiagnose what blocked or failed and suggest the next action to get this card moving.")
    }

    private fun buildGeneralAlertChatPrompt(
        item: InboxListItem,
        primaryUrl: String?,
    ): String = buildString {
        append("Let's chat about this Hermes Inbox alert: \"")
        append(item.title.trim().ifBlank { item.groupLabel.ifBlank { "Inbox Alert" } })
        append("\".")
        if (!primaryUrl.isNullOrBlank()) {
            append("\nLink: ")
            append(primaryUrl)
        }
        if (item.summary.isNotBlank()) {
            append("\n\nSummary:\n")
            append(item.summary.trim())
        }
        val excerpt = extractReadableExcerpt(item, MAX_CHAT_EXCERPT_CHARS)
        if (excerpt.isNotBlank() && excerpt != item.summary.trim()) {
            append("\n\nContext:\n")
            append(excerpt)
        }
        append("\n\n")
    }

    private fun findMatchingCronJob(
        item: InboxListItem,
        knownCronJobs: List<CronJobItem>,
    ): CronJobItem? {
        if (knownCronJobs.isEmpty()) return null
        val targetId = item.groupKey.trim()
        if (targetId.isEmpty()) return null
        return knownCronJobs.firstOrNull { job ->
            job.id.equals(targetId, ignoreCase = true) &&
                job.effectiveProfile.equals(item.profileName, ignoreCase = true)
        } ?: knownCronJobs.firstOrNull { job ->
            job.id.equals(targetId, ignoreCase = true)
        }
    }

    private fun parseExtraJson(raw: String): JsonObject? {
        if (raw.isBlank() || raw == "{}") return null
        return runCatching {
            HermesInboxJson.parseToJsonElement(raw).jsonObject
        }.getOrNull()
    }

    private fun extraString(obj: JsonObject?, key: String): String? {
        val primitive = obj?.get(key) as? JsonPrimitive ?: return null
        return primitive.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
    }

    private fun extractSourceSessionId(extra: JsonObject?): String? {
        extraString(extra, "origin_session")?.let { return it }
        extraString(extra, "session_id")?.let { return it }
        val sessions = extra?.get("sessions") as? JsonArray ?: return null
        for (i in sessions.lastIndex downTo 0) {
            val entry = sessions[i] as? JsonObject ?: continue
            extraString(entry, "session_id")?.let { return it }
        }
        return null
    }

    private fun cleanExtractedUrl(raw: String): String =
        raw.trim().trimEnd('.', ',', ';', ':', ')', ']', '>', '"', '\'')

    private fun extractReadableExcerpt(item: InboxListItem, maxChars: Int): String {
        val fullEntity = item as? InboxItemEntity ?: return ""
        val rawBody = fullEntity.body?.trim().orEmpty()
        if (rawBody.isEmpty()) return ""
        val cleaned = if (fullEntity.bodyContentType.equals(InboxItemEntity.BODY_TYPE_HTML, ignoreCase = true)) {
            rawBody
                .replace(Regex("<[^>]+>"), " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace(Regex("[ \\t]+"), " ")
                .replace(Regex("\\n{3,}"), "\n\n")
                .trim()
        } else {
            rawBody
        }
        return if (cleaned.length <= maxChars) cleaned else cleaned.take(maxChars).trimEnd() + "\n… [truncated]"
    }
}

internal fun InboxItemAction.iconVector(): ImageVector = when (this) {
    is InboxItemAction.OpenKanbanCard -> Icons.Rounded.ViewKanban
    is InboxItemAction.CreateKanbanCard -> Icons.Rounded.AddTask
    is InboxItemAction.OpenExternalUrl -> Icons.AutoMirrored.Rounded.OpenInNew
    is InboxItemAction.ChatWithPrompt -> if (isUrgent) Icons.Rounded.BugReport else Icons.Rounded.Forum
    is InboxItemAction.TriggerRoutine -> Icons.Rounded.PlayArrow
    is InboxItemAction.OpenSourceSession -> Icons.Rounded.Forum
}

/**
 * Horizontally scrollable strip of contextual 1-tap action pills displayed in the Inbox Reader.
 */
@Composable
internal fun InboxDirectActionsStrip(
    actions: List<InboxItemAction>,
    onActionClick: (InboxItemAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (actions.isEmpty()) return
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag(InboxActionTestTags.ACTIONS_STRIP),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = stringResource(R.string.inbox_quick_actions_title),
            style = MaterialTheme.typography.labelMediumEmphasized,
            color = colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.forEach { action ->
                val isPrimaryEmphasis = action is InboxItemAction.OpenKanbanCard ||
                    action is InboxItemAction.CreateKanbanCard ||
                    (action is InboxItemAction.OpenExternalUrl && action.isPullRequest)
                Surface(
                    onClick = {
                        haptics(HyloHapticEvent.TICK)
                        onActionClick(action)
                    },
                    shape = HyloShapeTokens.Full,
                    color = if (isPrimaryEmphasis) {
                        colorScheme.secondaryContainer
                    } else {
                        colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (isPrimaryEmphasis) {
                        colorScheme.onSecondaryContainer
                    } else {
                        colorScheme.onSurface
                    },
                    border = if (isPrimaryEmphasis) {
                        null
                    } else {
                        BorderStroke(1.dp, colorScheme.outlineVariant.copy(alpha = 0.55f))
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(action.testTag),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Icon(
                            imageVector = action.iconVector(),
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            text = action.label,
                            style = MaterialTheme.typography.labelLargeEmphasized,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact inline quick-action pills rendered on actionable inbox feed cards (PR alerts, Kanban
 * runs, failing/paused routines) so users can act directly from the list.
 */
@Composable
internal fun InboxInlineCardActionsRow(
    actions: List<InboxItemAction>,
    onActionClick: (InboxItemAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (actions.isEmpty()) return
    val haptics = rememberHyloHaptics()
    val colorScheme = MaterialTheme.colorScheme

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        actions.take(3).forEach { action ->
            val isAccent = action is InboxItemAction.OpenKanbanCard ||
                action is InboxItemAction.CreateKanbanCard
            Surface(
                onClick = {
                    haptics(HyloHapticEvent.TICK)
                    onActionClick(action)
                },
                shape = HyloShapeTokens.Full,
                color = if (isAccent) {
                    colorScheme.secondaryContainer.copy(alpha = 0.85f)
                } else {
                    colorScheme.surfaceContainerHighest
                },
                contentColor = if (isAccent) {
                    colorScheme.onSecondaryContainer
                } else {
                    colorScheme.onSurface
                },
                modifier = Modifier
                    .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                    .testTag("${action.testTag}_inline"),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = action.iconVector(),
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = action.compactLabel,
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Pre-filled M3E bottom sheet for turning any Hermes Inbox alert (e.g., Stitch PR, failure,
 * digest item) into a native Hylo Kanban card on any board.
 */
@Composable
internal fun InboxCreateKanbanCardSheet(
    draft: KanbanCardDraft,
    boards: List<KanbanBoardMeta>,
    activeBoardSlug: String,
    assigneeOptions: List<String>,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onCreate: (
        boardSlug: String,
        title: String,
        body: String,
        assignee: String?,
        priority: Int,
        openBoardAfter: Boolean,
    ) -> Unit,
) {
    val initialBoard = draft.suggestedBoardSlug
        ?.takeIf { slug -> boards.isEmpty() || boards.any { it.slug == slug } }
        ?: activeBoardSlug.ifBlank { boards.firstOrNull()?.slug ?: "default" }
    var selectedBoard by rememberSaveable(draft.title, initialBoard) { mutableStateOf(initialBoard) }
    var title by rememberSaveable(draft.title) { mutableStateOf(draft.title) }
    var body by rememberSaveable(draft.title, draft.body) { mutableStateOf(draft.body) }
    var assignee by rememberSaveable(draft.title, draft.suggestedAssignee) {
        mutableStateOf(draft.suggestedAssignee.orEmpty())
    }
    var priority by rememberSaveable(draft.title, draft.suggestedPriority) {
        mutableIntStateOf(draft.suggestedPriority)
    }

    val haptics = rememberHyloHaptics()
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Expanded,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
    )

    HyloBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .testTag(InboxActionTestTags.CREATE_KANBAN_SHEET),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.inbox_create_kanban_title),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                )
                Text(
                    text = stringResource(R.string.inbox_create_kanban_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (boards.size > 1) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = stringResource(R.string.inbox_create_kanban_board_label),
                        style = MaterialTheme.typography.labelMediumEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        boards.forEach { board ->
                            FilterChip(
                                selected = selectedBoard == board.slug,
                                onClick = {
                                    haptics(HyloHapticEvent.TICK)
                                    selectedBoard = board.slug
                                },
                                label = { Text(board.displayTitle) },
                                modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.inbox_create_kanban_card_title_label)) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(InboxActionTestTags.CREATE_KANBAN_TITLE),
            )

            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                label = { Text(stringResource(R.string.inbox_create_kanban_details_label)) },
                minLines = 3,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )

            val allAssignees = (assigneeOptions + listOfNotNull(assignee.takeIf { it.isNotBlank() }))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .distinct()

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.inbox_create_kanban_assignee_label),
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = assignee.isBlank(),
                        onClick = {
                            haptics(HyloHapticEvent.TICK)
                            assignee = ""
                        },
                        label = { Text(stringResource(R.string.inbox_create_kanban_unassigned)) },
                        modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                    )
                    allAssignees.forEach { option ->
                        FilterChip(
                            selected = assignee == option,
                            onClick = {
                                haptics(HyloHapticEvent.TICK)
                                assignee = option
                            },
                            label = { Text(stringResource(R.string.inbox_profile_handle, option)) },
                            modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                        )
                    }
                }
            }

            val priorityNormal = stringResource(R.string.inbox_priority_normal)
            val priorityMedium = stringResource(R.string.inbox_priority_medium)
            val priorityHigh = stringResource(R.string.inbox_priority_high)
            val priorityUrgent = stringResource(R.string.inbox_priority_urgent)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.inbox_create_kanban_priority_label),
                    style = MaterialTheme.typography.labelMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HyloConnectedButtonGroup(
                    items = listOf(0, 50, 80, 95),
                    selectedItem = priority,
                    onSelect = { priority = it },
                    labelProvider = { value ->
                        when (value) {
                            50 -> priorityMedium
                            80 -> priorityHigh
                            95 -> priorityUrgent
                            else -> priorityNormal
                        }
                    },
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = HyloShapeTokens.Full,
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.inbox_action_cancel))
                }
                OutlinedButton(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onCreate(
                            selectedBoard,
                            title,
                            body,
                            assignee.takeIf { it.isNotBlank() },
                            priority,
                            false,
                        )
                    },
                    enabled = !isBusy && title.isNotBlank(),
                    shape = HyloShapeTokens.Full,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier.defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget),
                ) {
                    Text(stringResource(R.string.inbox_action_create))
                }
                Button(
                    onClick = {
                        haptics(HyloHapticEvent.CONFIRM)
                        onCreate(
                            selectedBoard,
                            title,
                            body,
                            assignee.takeIf { it.isNotBlank() },
                            priority,
                            true,
                        )
                    },
                    enabled = !isBusy && title.isNotBlank(),
                    shape = HyloShapeTokens.Full,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = HyloMotion.MinimumTouchTarget)
                        .testTag(InboxActionTestTags.CREATE_KANBAN_SUBMIT),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ViewKanban,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.inbox_action_create_and_open))
                }
            }
        }
    }
}
