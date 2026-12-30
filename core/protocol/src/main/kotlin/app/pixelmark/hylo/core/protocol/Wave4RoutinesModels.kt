package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

// ── Wave 4 Pillar 1: Cron Routines, Blueprints, Runs & Inbox ─────────────────────────────────────

@Serializable
data class CronRepeatSpec(
    val times: Int? = null,
    val completed: Int = 0,
)

@Serializable
data class CronJobItem(
    val id: String = "",
    val name: String = "",
    val prompt: String = "",
    val skills: List<String> = emptyList(),
    val skill: String? = null,
    val model: String? = null,
    val provider: String? = null,
    @SerialName("base_url") val baseUrl: String? = null,
    val script: String? = null,
    @SerialName("no_agent") val noAgent: Boolean = false,
    val schedule: JsonElement? = null,
    @SerialName("schedule_display") val scheduleDisplay: String = "",
    val repeat: CronRepeatSpec? = null,
    val enabled: Boolean = true,
    val state: String = "scheduled",
    @SerialName("paused_at") val pausedAt: String? = null,
    @SerialName("paused_reason") val pausedReason: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("next_run_at") val nextRunAt: String? = null,
    @SerialName("last_run_at") val lastRunAt: String? = null,
    @SerialName("last_status") val lastStatus: String? = null,
    @SerialName("last_error") val lastError: String? = null,
    @SerialName("last_delivery_error") val lastDeliveryError: String? = null,
    @SerialName("failure_streak") val failureStreak: Int = 0,
    val deliver: JsonElement? = null,
    val workdir: String? = null,
    val timezone: String? = null,
    val profile: String? = null,
    @SerialName("profile_name") val profileName: String? = null,
    @SerialName("is_default_profile") val isDefaultProfile: Boolean = false,
    @SerialName("scheduler_heartbeat_age_s") val schedulerHeartbeatAgeSeconds: Double? = null,
    val message: String? = null,
) {
    val displayTitle: String
        get() = name.trim().ifBlank { id.ifBlank { "Untitled routine" } }

    val deliverDisplay: String
        get() = when (val d = deliver) {
            null, is JsonNull -> "local"
            is JsonPrimitive -> d.contentOrNull.orEmpty().ifBlank { "local" }
            else -> d.toString()
        }

    val effectiveProfile: String
        get() = profileName?.takeIf { it.isNotBlank() }
            ?: profile?.takeIf { it.isNotBlank() }
            ?: "default"
}

@Serializable
data class CronJobCreateRequest(
    val schedule: String,
    val prompt: String = "",
    val name: String = "",
    val deliver: String = "local",
    val paused: Boolean = false,
    val repeat: JsonElement? = null,
    val skills: List<String>? = null,
    val model: String? = null,
    val provider: String? = null,
    val workdir: String? = null,
    val timezone: String? = null,
)

@Serializable
data class CronJobUpdateRequest(
    val updates: JsonObject,
)

@Serializable
data class CronCancelResponse(
    val success: Boolean = true,
    val cancelled: Boolean = false,
    @SerialName("execution_id") val executionId: String? = null,
    val detail: String = "",
    @SerialName("job_id") val jobId: String = "",
    val status: String? = null,
    val pid: Int? = null,
)

@Serializable
data class CronRunRow(
    val id: String = "",
    val source: String = "cron",
    @SerialName("cron_job_id") val cronJobId: String? = null,
    @SerialName("cron_execution_id") val cronExecutionId: String? = null,
    val title: String? = null,
    val preview: String? = null,
    @SerialName("started_at") val startedAt: JsonElement? = null,
    @SerialName("last_active") val lastActive: JsonElement? = null,
    @SerialName("ended_at") val endedAt: JsonElement? = null,
    @SerialName("end_reason") val endReason: String? = null,
    @SerialName("message_count") val messageCount: Int = 0,
    @SerialName("tool_call_count") val toolCallCount: Int = 0,
    @SerialName("input_tokens") val inputTokens: Long = 0L,
    @SerialName("output_tokens") val outputTokens: Long = 0L,
    val model: String? = null,
    val cwd: String? = null,
    val archived: Boolean = false,
    @SerialName("is_active") val isActive: Boolean = false,
    val profile: String? = null,
    @SerialName("profile_name") val profileName: String? = null,
) {
    val canOpenInChat: Boolean
        get() = source != "cron_output" && id.isNotBlank() && !id.startsWith("cron_output:")

    val startedAtDisplay: String
        get() = (startedAt as? JsonPrimitive)?.contentOrNull.orEmpty()
}

@Serializable
data class CronRunsResponse(
    val runs: List<CronRunRow> = emptyList(),
    val limit: Int = 20,
)

@Serializable
data class CronDeliveryTarget(
    val id: String = "",
    val name: String = "",
    @SerialName("home_target_set") val homeTargetSet: Boolean = false,
    @SerialName("home_env_var") val homeEnvVar: String? = null,
)

@Serializable
data class CronDeliveryTargetsResponse(
    val targets: List<CronDeliveryTarget> = emptyList(),
)

@Serializable
data class CronBlueprintField(
    val name: String = "",
    val type: String = "text",
    val label: String = "",
    val default: JsonElement? = null,
    val options: List<JsonElement> = emptyList(),
    val optional: Boolean = false,
    val strict: Boolean = false,
    val help: String = "",
) {
    val defaultString: String
        get() = when (val d = default) {
            null, is JsonNull -> ""
            is JsonPrimitive -> d.contentOrNull.orEmpty()
            else -> d.toString()
        }

    val optionLabels: List<String>
        get() = options.mapNotNull { elem ->
            when (elem) {
                is JsonPrimitive -> elem.contentOrNull?.takeIf { it.isNotBlank() }
                is JsonObject -> (elem["value"] as? JsonPrimitive)?.contentOrNull
                    ?: (elem["id"] as? JsonPrimitive)?.contentOrNull
                    ?: (elem["label"] as? JsonPrimitive)?.contentOrNull
                else -> null
            }
        }
}

@Serializable
data class CronBlueprintPrefill(
    val prompt: String = "",
    val schedule: String = "",
    val name: String = "",
    val deliver: String = "local",
    val skills: List<String> = emptyList(),
)

@Serializable
data class CronBlueprintEntry(
    val key: String = "",
    val title: String = "",
    val description: String = "",
    val category: String = "",
    val tags: List<String> = emptyList(),
    val source: String = "builtin",
    val plugin: String? = null,
    val schedule: String = "",
    val scheduleHuman: String = "",
    val command: String = "",
    val appUrl: String = "",
    val prefill: CronBlueprintPrefill? = null,
    val fields: List<CronBlueprintField> = emptyList(),
)

@Serializable
data class CronBlueprintsResponse(
    val blueprints: List<CronBlueprintEntry> = emptyList(),
)

@Serializable
data class CronBlueprintInstantiateRequest(
    val blueprint: String,
    val values: JsonObject,
)

// ── Cron Execution Inbox (WS JSON-RPC `inbox.list` / `inbox.read`) ───────────────────────────────

@Serializable
data class InboxListParams(
    val profile: String? = null,
    val limit: Int = 50,
)

@Serializable
data class InboxItem(
    @SerialName("session_id") val sessionId: String = "",
    @SerialName("job_id") val jobId: String = "",
    @SerialName("job_name") val jobName: String = "",
    @SerialName("delivered_at") val deliveredAt: Double = 0.0,
    val preview: String = "",
    val unread: Boolean = false,
    val running: Boolean = false,
)

@Serializable
data class InboxListResult(
    val items: List<InboxItem> = emptyList(),
    @SerialName("unread_count") val unreadCount: Int = 0,
)

@Serializable
data class InboxReadParams(
    val profile: String? = null,
    @SerialName("session_id") val sessionId: String,
    val read: Boolean = true,
)

@Serializable
data class InboxReadResult(
    @SerialName("session_id") val sessionId: String = "",
    val unread: Boolean = false,
)

// ── Wave 4 Pillar 2: Native Kanban Task Board (`/api/plugins/kanban/*`) ──────────────────────────

private fun <T> decodeFlexibleObjectArray(
    element: JsonElement,
    itemSerializer: KSerializer<T>,
): List<T> {
    val arr = element as? JsonArray ?: return emptyList()
    return arr.mapNotNull { item ->
        if (item is JsonObject) {
            HyloJson.decodeFromJsonElement(itemSerializer, item)
        } else {
            null
        }
    }
}

private fun <T> createObjectListSerializer(
    itemSerializer: KSerializer<T>,
): KSerializer<List<T>> = object : KSerializer<List<T>> {
    private val delegate = ListSerializer(itemSerializer)
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: List<T>) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): List<T> =
        decodeFlexibleObjectArray(decodeJsonElement(decoder), itemSerializer)
}

object FlexibleKanbanTaskListSerializer : KSerializer<List<KanbanTaskCard>>
    by createObjectListSerializer(KanbanTaskCard.serializer())

object FlexibleKanbanCommentListSerializer : KSerializer<List<KanbanCommentItem>>
    by createObjectListSerializer(KanbanCommentItem.serializer())

object FlexibleKanbanEventListSerializer : KSerializer<List<KanbanEventItem>>
    by createObjectListSerializer(KanbanEventItem.serializer())

object FlexibleKanbanRunListSerializer : KSerializer<List<KanbanRunItem>>
    by createObjectListSerializer(KanbanRunItem.serializer())

object FlexibleKanbanColumnsSerializer : KSerializer<List<KanbanColumnSnapshot>> {
    private val delegate = ListSerializer(KanbanColumnSnapshot.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: List<KanbanColumnSnapshot>) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): List<KanbanColumnSnapshot> {
        return when (val element = decodeJsonElement(decoder)) {
            is JsonArray -> element.mapNotNull { item ->
                if (item !is JsonObject) return@mapNotNull null
                val decoded = HyloJson.decodeFromJsonElement(KanbanColumnSnapshot.serializer(), item)
                if (decoded.name.isBlank()) {
                    val fallbackName = item["key"]?.let(::decodeFlexibleNullableString)
                        ?: item["column"]?.let(::decodeFlexibleNullableString)
                        ?: item["status"]?.let(::decodeFlexibleNullableString)
                    if (!fallbackName.isNullOrBlank()) decoded.copy(name = fallbackName) else decoded
                } else {
                    decoded
                }
            }
            is JsonObject -> element.entries.mapNotNull { (colName, value) ->
                when (value) {
                    is JsonArray -> KanbanColumnSnapshot(
                        name = colName,
                        tasks = decodeFlexibleObjectArray(value, KanbanTaskCard.serializer()),
                    )
                    is JsonObject -> {
                        val decoded = HyloJson.decodeFromJsonElement(KanbanColumnSnapshot.serializer(), value)
                        if (decoded.name.isBlank()) decoded.copy(name = colName) else decoded
                    }
                    else -> null
                }
            }
            else -> emptyList()
        }
    }
}

object FlexibleKanbanTaskLinksSerializer : KSerializer<KanbanTaskLinks?> {
    private val delegate = KanbanTaskLinks.serializer().nullable
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: KanbanTaskLinks?) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): KanbanTaskLinks? {
        val obj = decodeJsonElement(decoder) as? JsonObject ?: return null
        return KanbanTaskLinks(
            parents = obj["parents"]?.let(::decodeFlexibleStringList).orEmpty(),
            children = obj["children"]?.let(::decodeFlexibleStringList).orEmpty(),
        )
    }
}

object FlexibleKanbanLinkTaskListSerializer : KSerializer<List<KanbanLinkTaskSummary>> {
    private val delegate = ListSerializer(KanbanLinkTaskSummary.serializer())
    override val descriptor: SerialDescriptor = delegate.descriptor

    override fun serialize(encoder: Encoder, value: List<KanbanLinkTaskSummary>) {
        delegate.serialize(encoder, value)
    }

    override fun deserialize(decoder: Decoder): List<KanbanLinkTaskSummary> {
        return when (val element = decodeJsonElement(decoder)) {
            is JsonArray -> decodeFlexibleObjectArray(element, KanbanLinkTaskSummary.serializer())
            is JsonObject -> element.entries.mapNotNull { (taskId, value) ->
                when (value) {
                    is JsonObject -> {
                        val decoded = HyloJson.decodeFromJsonElement(KanbanLinkTaskSummary.serializer(), value)
                        if (decoded.id.isBlank()) decoded.copy(id = taskId) else decoded
                    }
                    is JsonPrimitive -> KanbanLinkTaskSummary(
                        id = taskId,
                        title = value.contentOrNull.orEmpty(),
                    )
                    else -> null
                }
            }
            else -> emptyList()
        }
    }
}

@Serializable
data class KanbanBoardMeta(
    @Serializable(with = FlexibleStringSerializer::class) val slug: String = "",
    @Serializable(with = FlexibleStringSerializer::class) val name: String = "",
    @Serializable(with = FlexibleNullableStringSerializer::class) val description: String? = null,
    @Serializable(with = FlexibleNullableStringSerializer::class) val icon: String? = null,
    @Serializable(with = FlexibleNullableStringSerializer::class) val color: String? = null,
    @SerialName("default_workdir") @Serializable(with = FlexibleNullableStringSerializer::class) val defaultWorkdir: String? = null,
    @SerialName("project_id") @Serializable(with = FlexibleNullableStringSerializer::class) val projectId: String? = null,
    @SerialName("project_name") @Serializable(with = FlexibleNullableStringSerializer::class) val projectName: String? = null,
    @SerialName("default_workspace_kind") @Serializable(with = FlexibleNullableStringSerializer::class) val defaultWorkspaceKind: String? = null,
    @SerialName("created_at") val createdAt: JsonElement? = null,
    @Serializable(with = FlexibleBooleanSerializer::class) val archived: Boolean = false,
    @SerialName("is_current") @Serializable(with = FlexibleBooleanSerializer::class) val isCurrent: Boolean = false,
    @Serializable(with = FlexibleStringIntMapSerializer::class) val counts: Map<String, Int> = emptyMap(),
    @Serializable(with = FlexibleIntSerializer::class) val total: Int = 0,
) {
    val displayTitle: String
        get() = name.trim().ifBlank { slug.ifBlank { "default" } }
}

@Serializable
data class KanbanBoardsResponse(
    val boards: List<KanbanBoardMeta> = emptyList(),
    @Serializable(with = FlexibleStringSerializer::class) val current: String = "default",
)

@Serializable
data class KanbanCreateBoardRequest(
    val slug: String,
    val name: String? = null,
    val description: String? = null,
    @SerialName("default_workdir") val defaultWorkdir: String? = null,
    val switch: Boolean = true,
)

@Serializable
data class KanbanCreateBoardResponse(
    val board: KanbanBoardMeta? = null,
    @Serializable(with = FlexibleStringSerializer::class) val current: String = "",
)

@Serializable
data class KanbanSwitchBoardResponse(
    @Serializable(with = FlexibleStringSerializer::class) val current: String = "",
)

@Serializable
data class KanbanWorkflowColumn(
    @Serializable(with = FlexibleStringSerializer::class) val key: String = "",
    @Serializable(with = FlexibleStringSerializer::class) val label: String = "",
    @Serializable(with = FlexibleNullableStringSerializer::class) val icon: String? = null,
    @SerialName("drag_target") @Serializable(with = FlexibleBooleanSerializer::class) val dragTarget: Boolean = true,
)

@Serializable
data class KanbanWorkflowResponse(
    val columns: List<KanbanWorkflowColumn> = emptyList(),
    @Serializable(with = FlexibleStringListMapSerializer::class) val manual: Map<String, List<String>> = emptyMap(),
    @Serializable(with = FlexibleStringSerializer::class) val archived: String = "archived",
)

@Serializable
data class KanbanLinkCounts(
    val parents: Int = 0,
    val children: Int = 0,
)

@Serializable
data class KanbanTaskProgress(
    val done: Int = 0,
    val total: Int = 0,
)

@Serializable
data class KanbanTaskCard(
    @Serializable(with = FlexibleStringSerializer::class) val id: String = "",
    @Serializable(with = FlexibleStringSerializer::class) val title: String = "",
    @Serializable(with = FlexibleNullableStringSerializer::class) val body: String? = null,
    @Serializable(with = FlexibleNullableStringSerializer::class) val assignee: String? = null,
    @Serializable(with = FlexibleStringSerializer::class) val status: String = "todo",
    @Serializable(with = FlexibleIntSerializer::class) val priority: Int = 0,
    @SerialName("created_by") @Serializable(with = FlexibleNullableStringSerializer::class) val createdBy: String? = null,
    @SerialName("created_at") val createdAt: JsonElement? = null,
    @SerialName("started_at") val startedAt: JsonElement? = null,
    @SerialName("completed_at") val completedAt: JsonElement? = null,
    @SerialName("workspace_kind") @Serializable(with = FlexibleNullableStringSerializer::class) val workspaceKind: String? = null,
    @SerialName("workspace_path") @Serializable(with = FlexibleNullableStringSerializer::class) val workspacePath: String? = null,
    @SerialName("branch_name") @Serializable(with = FlexibleNullableStringSerializer::class) val branchName: String? = null,
    val result: JsonElement? = null,
    @SerialName("last_failure_error") @Serializable(with = FlexibleNullableStringSerializer::class) val lastFailureError: String? = null,
    @SerialName("latest_summary") @Serializable(with = FlexibleNullableStringSerializer::class) val latestSummary: String? = null,
    @SerialName("session_id") @Serializable(with = FlexibleNullableStringSerializer::class) val sessionId: String? = null,
    @SerialName("model_override") @Serializable(with = FlexibleNullableStringSerializer::class) val modelOverride: String? = null,
    @SerialName("provider_override") @Serializable(with = FlexibleNullableStringSerializer::class) val providerOverride: String? = null,
    @SerialName("comment_count") @Serializable(with = FlexibleIntSerializer::class) val commentCount: Int = 0,
    @SerialName("link_counts") val linkCounts: JsonElement? = null,
    val progress: JsonElement? = null,
    @Serializable(with = FlexibleStringListSerializer::class) val skills: List<String> = emptyList(),
)

@Serializable
data class KanbanColumnSnapshot(
    @Serializable(with = FlexibleStringSerializer::class) val name: String = "",
    @Serializable(with = FlexibleKanbanTaskListSerializer::class) val tasks: List<KanbanTaskCard> = emptyList(),
)

@Serializable
data class KanbanBoardSnapshotResponse(
    @Serializable(with = FlexibleKanbanColumnsSerializer::class) val columns: List<KanbanColumnSnapshot> = emptyList(),
    @Serializable(with = FlexibleStringListSerializer::class) val tenants: List<String> = emptyList(),
    @Serializable(with = FlexibleStringListSerializer::class) val assignees: List<String> = emptyList(),
    @SerialName("latest_event_id") @Serializable(with = FlexibleLongSerializer::class) val latestEventId: Long = 0L,
    @Serializable(with = FlexibleLongSerializer::class) val now: Long = 0L,
)

@Serializable
data class KanbanCommentItem(
    @Serializable(with = FlexibleLongSerializer::class) val id: Long = 0L,
    @SerialName("task_id") @Serializable(with = FlexibleStringSerializer::class) val taskId: String = "",
    @Serializable(with = FlexibleStringSerializer::class) val author: String = "",
    @Serializable(with = FlexibleStringSerializer::class) val body: String = "",
    @SerialName("created_at") val createdAt: JsonElement? = null,
)

@Serializable
data class KanbanEventItem(
    @Serializable(with = FlexibleLongSerializer::class) val id: Long = 0L,
    @SerialName("task_id") @Serializable(with = FlexibleStringSerializer::class) val taskId: String = "",
    @Serializable(with = FlexibleStringSerializer::class) val kind: String = "",
    val payload: JsonElement? = null,
    @SerialName("created_at") val createdAt: JsonElement? = null,
    @SerialName("run_id") val runId: JsonElement? = null,
)

@Serializable
data class KanbanRunItem(
    @Serializable(with = FlexibleLongSerializer::class) val id: Long = 0L,
    @SerialName("task_id") @Serializable(with = FlexibleStringSerializer::class) val taskId: String = "",
    @Serializable(with = FlexibleNullableStringSerializer::class) val profile: String? = null,
    @SerialName("step_key") @Serializable(with = FlexibleNullableStringSerializer::class) val stepKey: String? = null,
    @Serializable(with = FlexibleStringSerializer::class) val status: String = "",
    @Serializable(with = FlexibleNullableStringSerializer::class) val outcome: String? = null,
    @Serializable(with = FlexibleNullableStringSerializer::class) val summary: String? = null,
    @Serializable(with = FlexibleNullableStringSerializer::class) val error: String? = null,
    @SerialName("started_at") val startedAt: JsonElement? = null,
    @SerialName("ended_at") val endedAt: JsonElement? = null,
)

@Serializable
data class KanbanLinkTaskSummary(
    @Serializable(with = FlexibleStringSerializer::class) val id: String = "",
    @Serializable(with = FlexibleStringSerializer::class) val title: String = "",
    @Serializable(with = FlexibleStringSerializer::class) val status: String = "",
)

@Serializable
data class KanbanTaskLinks(
    @Serializable(with = FlexibleStringListSerializer::class) val parents: List<String> = emptyList(),
    @Serializable(with = FlexibleStringListSerializer::class) val children: List<String> = emptyList(),
)

@Serializable
data class KanbanTaskDetailResponse(
    val task: KanbanTaskCard? = null,
    @Serializable(with = FlexibleKanbanCommentListSerializer::class) val comments: List<KanbanCommentItem> = emptyList(),
    @Serializable(with = FlexibleKanbanEventListSerializer::class) val events: List<KanbanEventItem> = emptyList(),
    @Serializable(with = FlexibleKanbanTaskLinksSerializer::class) val links: KanbanTaskLinks? = null,
    @SerialName("link_tasks") @Serializable(with = FlexibleKanbanLinkTaskListSerializer::class) val linkTasks: List<KanbanLinkTaskSummary> = emptyList(),
    @Serializable(with = FlexibleKanbanRunListSerializer::class) val runs: List<KanbanRunItem> = emptyList(),
)

@Serializable
data class KanbanCreateTaskRequest(
    val title: String,
    val body: String? = null,
    val assignee: String? = null,
    val priority: Int = 0,
    val parents: List<String> = emptyList(),
    val triage: Boolean = false,
    val skills: List<String>? = null,
    @SerialName("model_override") val modelOverride: String? = null,
    @SerialName("provider_override") val providerOverride: String? = null,
)

@Serializable
data class KanbanUpdateTaskRequest(
    val status: String? = null,
    val assignee: String? = null,
    val priority: Int? = null,
    val title: String? = null,
    val body: String? = null,
    @SerialName("block_reason") val blockReason: String? = null,
    val summary: String? = null,
)

@Serializable
data class KanbanTaskMutationResponse(
    val task: KanbanTaskCard? = null,
    @Serializable(with = FlexibleNullableStringSerializer::class) val warning: String? = null,
)

@Serializable
data class KanbanDeleteTaskResponse(
    @Serializable(with = FlexibleBooleanSerializer::class) val deleted: Boolean = true,
    @SerialName("task_id") @Serializable(with = FlexibleStringSerializer::class) val taskId: String = "",
)

@Serializable
data class KanbanAddCommentRequest(
    val body: String,
    val author: String = "dashboard",
)

@Serializable
data class KanbanTaskLogResponse(
    @SerialName("task_id") @Serializable(with = FlexibleStringSerializer::class) val taskId: String = "",
    @Serializable(with = FlexibleNullableStringSerializer::class) val path: String? = null,
    @Serializable(with = FlexibleBooleanSerializer::class) val exists: Boolean = false,
    @SerialName("size_bytes") @Serializable(with = FlexibleLongSerializer::class) val sizeBytes: Long = 0L,
    @Serializable(with = FlexibleStringSerializer::class) val content: String = "",
    @Serializable(with = FlexibleBooleanSerializer::class) val truncated: Boolean = false,
)

@Serializable
data class KanbanDispatchResponse(
    val spawned: JsonElement? = null,
    val promoted: JsonElement? = null,
    val reclaimed: JsonElement? = null,
) {
    val spawnedCount: Int
        get() = (spawned as? JsonArray)?.size
            ?: (spawned as? JsonPrimitive)?.let(::decodeFlexibleInt)
            ?: 0
}
