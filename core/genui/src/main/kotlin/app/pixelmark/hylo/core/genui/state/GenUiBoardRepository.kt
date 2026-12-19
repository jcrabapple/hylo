package app.pixelmark.hylo.core.genui.state

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.GenUiTabSpec
import app.pixelmark.hylo.core.genui.model.ParsedGenUiBoard
import app.pixelmark.hylo.core.genui.parser.GenUiBlockParser
import app.pixelmark.hylo.core.genui.parser.GenUiDirectiveParser
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.protocol.GenUiAckResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardStatePayload
import app.pixelmark.hylo.core.protocol.GenUiMarkdownResponse
import app.pixelmark.hylo.core.protocol.GenUiVersionsResponse
import app.pixelmark.hylo.core.protocol.HyloJson
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight gateway coordinates required to fetch and persist GenUI boards (`W2-D7`).
 */
@Immutable
data class GenUiGatewayTarget(
    val machineId: String,
    val baseUrl: String,
    val allowPrivateCleartext: Boolean,
    val profile: String? = null,
)

fun MachineEntity.toGenUiGatewayTarget(
    profileOverride: String? = null,
): GenUiGatewayTarget = GenUiGatewayTarget(
    machineId = machineId,
    baseUrl = baseUrl,
    allowPrivateCleartext = allowPrivateCleartext,
    profile = (profileOverride ?: activeProfileName).takeIf { it.isNotBlank() },
)

/**
 * Transport seam wrapping `HermesGatewayRestClient` GenUI endpoints (`W2-D7`).
 */
interface GenUiBoardDataSource {
    suspend fun getBoard(
        target: GenUiGatewayTarget,
        blockId: String,
        version: Int? = null,
    ): GenUiBoardResponse

    suspend fun getBoardState(
        target: GenUiGatewayTarget,
        blockId: String,
    ): GenUiBoardStatePayload

    suspend fun putBoardState(
        target: GenUiGatewayTarget,
        blockId: String,
        state: JsonObject,
    ): GenUiAckResponse

    suspend fun getBoardVersions(
        target: GenUiGatewayTarget,
        blockId: String,
    ): GenUiVersionsResponse

    suspend fun getBoardMarkdown(
        target: GenUiGatewayTarget,
        blockId: String,
        version: Int? = null,
    ): GenUiMarkdownResponse
}

class RestGenUiBoardDataSource(
    private val restClient: HermesGatewayRestClient,
) : GenUiBoardDataSource {
    override suspend fun getBoard(
        target: GenUiGatewayTarget,
        blockId: String,
        version: Int?,
    ): GenUiBoardResponse = restClient.getGenUiBoard(
        machineId = target.machineId,
        baseUrl = target.baseUrl,
        allowPrivateCleartext = target.allowPrivateCleartext,
        blockId = blockId,
        version = version,
        profile = target.profile,
        maxResponseBytes = HermesGatewayRestClient.MAX_GENUI_JSON_RESPONSE_BYTES,
    )

    override suspend fun getBoardState(
        target: GenUiGatewayTarget,
        blockId: String,
    ): GenUiBoardStatePayload = restClient.getGenUiBoardState(
        machineId = target.machineId,
        baseUrl = target.baseUrl,
        allowPrivateCleartext = target.allowPrivateCleartext,
        blockId = blockId,
        profile = target.profile,
        maxResponseBytes = HermesGatewayRestClient.MAX_GENUI_JSON_RESPONSE_BYTES,
    )

    override suspend fun putBoardState(
        target: GenUiGatewayTarget,
        blockId: String,
        state: JsonObject,
    ): GenUiAckResponse = restClient.putGenUiBoardState(
        machineId = target.machineId,
        baseUrl = target.baseUrl,
        allowPrivateCleartext = target.allowPrivateCleartext,
        blockId = blockId,
        payload = GenUiBoardStatePayload(state = state),
        profile = target.profile,
    )

    override suspend fun getBoardVersions(
        target: GenUiGatewayTarget,
        blockId: String,
    ): GenUiVersionsResponse = restClient.getGenUiBoardVersions(
        machineId = target.machineId,
        baseUrl = target.baseUrl,
        allowPrivateCleartext = target.allowPrivateCleartext,
        blockId = blockId,
        profile = target.profile,
        maxResponseBytes = HermesGatewayRestClient.MAX_GENUI_JSON_RESPONSE_BYTES,
    )

    override suspend fun getBoardMarkdown(
        target: GenUiGatewayTarget,
        blockId: String,
        version: Int?,
    ): GenUiMarkdownResponse = restClient.getGenUiBoardMarkdown(
        machineId = target.machineId,
        baseUrl = target.baseUrl,
        allowPrivateCleartext = target.allowPrivateCleartext,
        blockId = blockId,
        version = version,
        profile = target.profile,
        maxResponseBytes = HermesGatewayRestClient.MAX_GENUI_JSON_RESPONSE_BYTES,
    )
}

/**
 * Coordinates GenUI board loading, recursive `include` expansion (depth <= 6 + cycle guard),
 * in-memory live state holders, version switching (`?version=N`), debounced 250ms
 * `PUT /blocks/{id}/state` checklist tick sync (`<= 20 KB` cap), and `/markdown` fallback (`W2-D7`).
 */
class GenUiBoardRepository(
    private val dataSource: GenUiBoardDataSource,
    private val scope: CoroutineScope,
    private val statePutDebounceMs: Long = DEFAULT_STATE_PUT_DEBOUNCE_MS,
    private val json: Json = HyloJson,
) {
    constructor(
        restClient: HermesGatewayRestClient,
        scope: CoroutineScope,
        statePutDebounceMs: Long = DEFAULT_STATE_PUT_DEBOUNCE_MS,
    ) : this(
        dataSource = RestGenUiBoardDataSource(restClient),
        scope = scope,
        statePutDebounceMs = statePutDebounceMs,
    )

    private data class HolderKey(
        val machineId: String,
        val profile: String,
        val blockId: String,
    )

    private data class CachedHolderEntry(
        val holder: GenUiBoardStateHolder,
        @Volatile var target: GenUiGatewayTarget,
    )

    private val holderLock = Any()
    private val holders = object : LinkedHashMap<HolderKey, CachedHolderEntry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<HolderKey, CachedHolderEntry>?): Boolean {
            if (size <= MAX_CACHED_HOLDERS || eldest == null) return false
            loadGenerations.remove(eldest.key)
            return true
        }
    }
    private val loadGenerations = ConcurrentHashMap<HolderKey, AtomicLong>()
    private val pendingPutJobs = ConcurrentHashMap<HolderKey, Job>()
    private val skippedOversizePutCount = AtomicInteger(0)

    val droppedOversizeStateWrites: Int
        get() = skippedOversizePutCount.get()

    fun stateHolderFor(
        target: GenUiGatewayTarget,
        blockId: String,
    ): GenUiBoardStateHolder {
        val normalizedId = GenUiDirectiveParser.normalizeBlockId(blockId) ?: blockId.trim().lowercase()
        val key = HolderKey(
            machineId = target.machineId,
            profile = target.profile.orEmpty(),
            blockId = normalizedId,
        )
        synchronized(holderLock) {
            val existing = holders[key]
            if (existing != null) {
                existing.target = target
                return existing.holder
            }
            lateinit var entry: CachedHolderEntry
            val created = GenUiBoardStateHolder(
                blockId = normalizedId,
                onScheduleStatePut = { stateSnapshot ->
                    scheduleDebouncedStateWrite(
                        key = key,
                        target = entry.target,
                        blockId = normalizedId,
                        stateSnapshot = stateSnapshot,
                    )
                },
            )
            entry = CachedHolderEntry(holder = created, target = target)
            holders[key] = entry
            return created
        }
    }

    /**
     * Loads [blockId] into its shared [GenUiBoardStateHolder] if not yet loaded, or refreshes it in
     * place when [forceRefresh] is `true` or [version] is specified (`?version=N`).
     */
    suspend fun loadOrRefreshBoard(
        target: GenUiGatewayTarget,
        blockId: String,
        forceRefresh: Boolean = false,
        version: Int? = null,
    ): GenUiBoardStateHolder {
        val normalizedId = GenUiDirectiveParser.normalizeBlockId(blockId)
        val holder = stateHolderFor(target, blockId)
        if (normalizedId == null) {
            holder.updateLoadState(GenUiBoardLoadState.Unavailable("Invalid board address"))
            return holder
        }

        val currentState = holder.loadState.value
        if (
            !forceRefresh &&
            version == null &&
            (currentState is GenUiBoardLoadState.Ready || currentState is GenUiBoardLoadState.MarkdownFallback)
        ) {
            return holder
        }

        val holderKey = HolderKey(
            machineId = target.machineId,
            profile = target.profile.orEmpty(),
            blockId = normalizedId,
        )
        val loadGen = loadGenerations.computeIfAbsent(holderKey) { AtomicLong(0L) }.incrementAndGet()
        fun isSuperseded(): Boolean = loadGenerations[holderKey]?.get() != loadGen

        if (currentState is GenUiBoardLoadState.Unavailable && !forceRefresh && version == null) {
            holder.updateLoadState(GenUiBoardLoadState.Loading)
        }

        val previousLatestVersion = (currentState as? GenUiBoardLoadState.Ready)?.latestVersion ?: 1

        try {
            val response = dataSource.getBoard(target, normalizedId, version = version)
            if (isSuperseded()) return holder
            // Each board load expands `include` blocks with its own budget: the same nested board is
            // fetched once per load (memo) and a fan-out board stops after MAX_INCLUDE_FETCHES / MAX_EXPANDED_BLOCKS.
            val includeBudget = IncludeExpansionBudget()
            val parsed = resolveIncludesRecursively(
                target = target,
                board = GenUiBlockParser.parseResponse(response),
                visitedIds = setOf(normalizedId),
                includeDepth = 0,
                budget = includeBudget,
            ).board
            if (isSuperseded()) return holder

            val versionsList = try {
                if ((response.version ?: 1) > 1 || version != null || previousLatestVersion > 1) {
                    dataSource.getBoardVersions(target, normalizedId).versions
                } else {
                    emptyList()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                emptyList()
            }
            if (isSuperseded()) return holder

            if (parsed.hasUnsupportedBlocks || parsed.supportedBlocks.isEmpty()) {
                val mdFallback = tryFetchMarkdown(target, normalizedId, version)
                if (isSuperseded()) return holder
                if (!mdFallback.isNullOrBlank()) {
                    holder.updateLoadState(
                        GenUiBoardLoadState.MarkdownFallback(
                            markdown = mdFallback,
                            version = parsed.version,
                            viewingVersion = version,
                            availableVersions = versionsList,
                        ),
                    )
                    return holder
                }
                if (parsed.supportedBlocks.isEmpty()) {
                    holder.updateLoadState(GenUiBoardLoadState.Unavailable("Board unavailable"))
                    return holder
                }
            }

            val resolvedBoard = if (parsed.hasUnsupportedBlocks) {
                parsed.copy(blocks = parsed.supportedBlocks)
            } else {
                parsed
            }

            val latestVersion = if (version == null) {
                maxOf(resolvedBoard.version, previousLatestVersion)
            } else {
                maxOf(
                    previousLatestVersion,
                    versionsList.maxOfOrNull { it.version } ?: resolvedBoard.version,
                )
            }

            // Hydrate saved checklist ticks once on load/refresh (non-fatal if /state is absent).
            val remoteStatePayload = try {
                dataSource.getBoardState(target, normalizedId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            }
            if (isSuperseded()) return holder
            if (remoteStatePayload != null) {
                holder.applyRemoteBoardState(remoteStatePayload.state, resolvedBoard)
            }

            holder.updateLoadState(
                GenUiBoardLoadState.Ready(
                    board = resolvedBoard,
                    latestVersion = latestVersion,
                    viewingVersion = version,
                    availableVersions = versionsList,
                    isUpdatedInPlace = latestVersion > 1 || forceRefresh && currentState is GenUiBoardLoadState.Ready,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            if (isSuperseded()) return holder
            val mdFallback = tryFetchMarkdown(target, normalizedId, version)
            if (isSuperseded()) return holder
            val latestState = holder.loadState.value
            if (!mdFallback.isNullOrBlank()) {
                holder.updateLoadState(
                    GenUiBoardLoadState.MarkdownFallback(
                        markdown = mdFallback,
                        version = previousLatestVersion,
                        viewingVersion = version,
                    ),
                )
            } else if (latestState !is GenUiBoardLoadState.Ready) {
                holder.updateLoadState(GenUiBoardLoadState.Unavailable("Board unavailable"))
            }
        }

        return holder
    }

    suspend fun fetchMarkdownForExport(
        target: GenUiGatewayTarget,
        blockId: String,
        version: Int? = null,
    ): String? {
        val normalizedId = GenUiDirectiveParser.normalizeBlockId(blockId) ?: return null
        return tryFetchMarkdown(target, normalizedId, version)
    }

    fun clearCache() {
        for (job in pendingPutJobs.values) {
            job.cancel()
        }
        pendingPutJobs.clear()
        loadGenerations.clear()
        synchronized(holderLock) {
            holders.clear()
        }
    }

    private suspend fun resolveIncludesRecursively(
        target: GenUiGatewayTarget,
        board: ParsedGenUiBoard,
        visitedIds: Set<String>,
        includeDepth: Int,
        budget: IncludeExpansionBudget,
    ): IncludeResolveResult {
        val expanded = mutableListOf<GenUiBlock>()
        var anyDepthTruncated = false
        var anyBudgetTruncated = false
        for (block in board.blocks) {
            if (budget.remainingBlocks <= 0) {
                anyBudgetTruncated = true
                break
            }
            when (block) {
                is GenUiBlock.Include -> {
                    val includeId = block.targetBoardId
                    if (includeId in visitedIds) {
                        // Cycle guard: skip self/ancestor reference cleanly.
                        continue
                    }
                    if (includeDepth >= MAX_INCLUDE_DEPTH) {
                        anyDepthTruncated = true
                        continue
                    }
                    // Null once the per-load fetch cap is reached: the include slot is dropped.
                    val resolved = budget.resolve(includeId) {
                        try {
                            val resp = dataSource.getBoard(target, includeId, version = null)
                            resolveIncludesRecursively(
                                target = target,
                                board = GenUiBlockParser.parseResponse(resp),
                                visitedIds = visitedIds + includeId,
                                includeDepth = includeDepth + 1,
                                budget = budget,
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Throwable) {
                            null
                        }
                    }
                    if (resolved.depthTruncated) anyDepthTruncated = true
                    if (resolved.budgetTruncated) anyBudgetTruncated = true
                    val includedBoard = resolved.board
                    if (includedBoard != null) {
                        val prefix = "inc_${block.path}_$includeId"
                        if (resolved.fromCache) {
                            val (rebased, truncatedByCap) = rebaseAndTakeWithinBudget(
                                blocks = includedBoard.blocks,
                                prefix = prefix,
                                budget = budget,
                            )
                            expanded += rebased
                            if (truncatedByCap) anyBudgetTruncated = true
                        } else {
                            expanded += includedBoard.blocks.map { rebaseBlockKeys(it, prefix) }
                        }
                    }
                }
                is GenUiBlock.Section -> {
                    if (!budget.tryConsumeBlock()) {
                        anyBudgetTruncated = true
                        break
                    }
                    val sub = resolveIncludesRecursively(
                        target = target,
                        board = board.copy(blocks = block.children),
                        visitedIds = visitedIds,
                        includeDepth = includeDepth,
                        budget = budget,
                    )
                    if (sub.depthTruncated) anyDepthTruncated = true
                    if (sub.budgetTruncated) anyBudgetTruncated = true
                    expanded += block.copy(children = sub.board.blocks)
                }
                is GenUiBlock.Row -> {
                    if (!budget.tryConsumeBlock()) {
                        anyBudgetTruncated = true
                        break
                    }
                    val sub = resolveIncludesRecursively(
                        target = target,
                        board = board.copy(blocks = block.children),
                        visitedIds = visitedIds,
                        includeDepth = includeDepth,
                        budget = budget,
                    )
                    if (sub.depthTruncated) anyDepthTruncated = true
                    if (sub.budgetTruncated) anyBudgetTruncated = true
                    expanded += block.copy(children = sub.board.blocks)
                }
                is GenUiBlock.Columns -> {
                    if (!budget.tryConsumeBlock()) {
                        anyBudgetTruncated = true
                        break
                    }
                    val sub = resolveIncludesRecursively(
                        target = target,
                        board = board.copy(blocks = block.children),
                        visitedIds = visitedIds,
                        includeDepth = includeDepth,
                        budget = budget,
                    )
                    if (sub.depthTruncated) anyDepthTruncated = true
                    if (sub.budgetTruncated) anyBudgetTruncated = true
                    expanded += block.copy(children = sub.board.blocks)
                }
                is GenUiBlock.Grid -> {
                    if (!budget.tryConsumeBlock()) {
                        anyBudgetTruncated = true
                        break
                    }
                    val sub = resolveIncludesRecursively(
                        target = target,
                        board = board.copy(blocks = block.children),
                        visitedIds = visitedIds,
                        includeDepth = includeDepth,
                        budget = budget,
                    )
                    if (sub.depthTruncated) anyDepthTruncated = true
                    if (sub.budgetTruncated) anyBudgetTruncated = true
                    expanded += block.copy(children = sub.board.blocks)
                }
                is GenUiBlock.Tabs -> {
                    if (!budget.tryConsumeBlock()) {
                        anyBudgetTruncated = true
                        break
                    }
                    val expandedTabs = mutableListOf<GenUiTabSpec>()
                    for (tab in block.tabs) {
                        if (budget.remainingBlocks <= 0) {
                            anyBudgetTruncated = true
                            break
                        }
                        val sub = resolveIncludesRecursively(
                            target = target,
                            board = board.copy(blocks = tab.children),
                            visitedIds = visitedIds,
                            includeDepth = includeDepth,
                            budget = budget,
                        )
                        if (sub.depthTruncated) anyDepthTruncated = true
                        if (sub.budgetTruncated) anyBudgetTruncated = true
                        if (sub.board.blocks.isNotEmpty()) {
                            expandedTabs += tab.copy(children = sub.board.blocks)
                        }
                    }
                    expanded += block.copy(tabs = expandedTabs)
                }
                else -> {
                    if (!budget.tryConsumeBlock()) {
                        anyBudgetTruncated = true
                        break
                    }
                    expanded += block
                }
            }
        }
        return IncludeResolveResult(
            board = board.copy(blocks = expanded),
            depthTruncated = anyDepthTruncated,
            budgetTruncated = anyBudgetTruncated,
        )
    }

    private fun rebaseAndTakeWithinBudget(
        blocks: List<GenUiBlock>,
        prefix: String,
        budget: IncludeExpansionBudget,
    ): Pair<List<GenUiBlock>, Boolean> {
        val out = mutableListOf<GenUiBlock>()
        var truncated = false
        for (block in blocks) {
            if (!budget.tryConsumeBlock()) {
                truncated = true
                break
            }
            val nextPath = "$prefix:${block.path}"
            when (block) {
                is GenUiBlock.Section -> {
                    val (kids, kidsTrunc) = rebaseAndTakeWithinBudget(block.children, prefix, budget)
                    if (kidsTrunc) truncated = true
                    out += block.copy(path = nextPath, stateKey = "$prefix:${block.stateKey}", children = kids)
                }
                is GenUiBlock.Row -> {
                    val (kids, kidsTrunc) = rebaseAndTakeWithinBudget(block.children, prefix, budget)
                    if (kidsTrunc) truncated = true
                    out += block.copy(path = nextPath, children = kids)
                }
                is GenUiBlock.Columns -> {
                    val (kids, kidsTrunc) = rebaseAndTakeWithinBudget(block.children, prefix, budget)
                    if (kidsTrunc) truncated = true
                    out += block.copy(path = nextPath, children = kids)
                }
                is GenUiBlock.Grid -> {
                    val (kids, kidsTrunc) = rebaseAndTakeWithinBudget(block.children, prefix, budget)
                    if (kidsTrunc) truncated = true
                    out += block.copy(path = nextPath, children = kids)
                }
                is GenUiBlock.Tabs -> {
                    val nextTabs = mutableListOf<GenUiTabSpec>()
                    for (tab in block.tabs) {
                        if (budget.remainingBlocks <= 0) {
                            truncated = true
                            break
                        }
                        val (kids, kidsTrunc) = rebaseAndTakeWithinBudget(tab.children, prefix, budget)
                        if (kidsTrunc) truncated = true
                        if (kids.isNotEmpty()) {
                            nextTabs += tab.copy(children = kids)
                        }
                    }
                    out += block.copy(path = nextPath, stateKey = "$prefix:${block.stateKey}", tabs = nextTabs)
                }
                else -> out += rebaseBlockKeys(block, prefix)
            }
        }
        return out to truncated
    }

    private fun rebaseBlockKeys(block: GenUiBlock, prefix: String): GenUiBlock {
        val nextPath = "$prefix:${block.path}"
        return when (block) {
            is GenUiBlock.Heading -> block.copy(path = nextPath)
            is GenUiBlock.Text -> block.copy(path = nextPath)
            is GenUiBlock.Callout -> block.copy(path = nextPath)
            is GenUiBlock.Divider -> block.copy(path = nextPath)
            is GenUiBlock.Badge -> block.copy(path = nextPath)
            is GenUiBlock.Stat -> block.copy(path = nextPath)
            is GenUiBlock.Bar -> block.copy(path = nextPath)
            is GenUiBlock.Link -> block.copy(path = nextPath)
            is GenUiBlock.Button -> block.copy(path = nextPath)
            is GenUiBlock.Image -> block.copy(path = nextPath)
            is GenUiBlock.Section -> block.copy(
                path = nextPath,
                stateKey = "$prefix:${block.stateKey}",
                children = block.children.map { rebaseBlockKeys(it, prefix) },
            )
            is GenUiBlock.Tabs -> block.copy(
                path = nextPath,
                stateKey = "$prefix:${block.stateKey}",
                tabs = block.tabs.map { tab ->
                    tab.copy(children = tab.children.map { rebaseBlockKeys(it, prefix) })
                },
            )
            is GenUiBlock.Row -> block.copy(
                path = nextPath,
                children = block.children.map { rebaseBlockKeys(it, prefix) },
            )
            is GenUiBlock.Columns -> block.copy(
                path = nextPath,
                children = block.children.map { rebaseBlockKeys(it, prefix) },
            )
            is GenUiBlock.Grid -> block.copy(
                path = nextPath,
                children = block.children.map { rebaseBlockKeys(it, prefix) },
            )
            is GenUiBlock.Include -> block.copy(path = nextPath)
            is GenUiBlock.Source -> block.copy(path = nextPath)
            is GenUiBlock.Kpis -> block.copy(path = nextPath)
            is GenUiBlock.ListBlock -> block.copy(path = nextPath)
            is GenUiBlock.LegacyTable -> block.copy(
                path = nextPath,
                stateKey = "$prefix:${block.stateKey}",
            )
            is GenUiBlock.StructuredTable -> block.copy(
                path = nextPath,
                stateKey = "$prefix:${block.stateKey}",
            )
            is GenUiBlock.Chart -> block.copy(path = nextPath)
            is GenUiBlock.Heatmap -> block.copy(path = nextPath)
            is GenUiBlock.Progress -> block.copy(path = nextPath)
            is GenUiBlock.Streak -> block.copy(path = nextPath)
            is GenUiBlock.Timeline -> block.copy(path = nextPath)
            is GenUiBlock.Calendar -> block.copy(path = nextPath)
            is GenUiBlock.UpNext -> block.copy(path = nextPath)
            is GenUiBlock.Weather -> block.copy(path = nextPath)
            is GenUiBlock.Flow -> block.copy(
                path = nextPath,
                stateKey = "$prefix:${block.stateKey}",
            )
            is GenUiBlock.Steps -> block.copy(
                path = nextPath,
                stateKey = "$prefix:${block.stateKey}",
            )
            is GenUiBlock.Layers -> block.copy(
                path = nextPath,
                stateKey = "$prefix:${block.stateKey}",
            )
            is GenUiBlock.Flip -> block.copy(
                path = nextPath,
                stateKey = "$prefix:${block.stateKey}",
            )
            is GenUiBlock.Images -> block.copy(path = nextPath)
            is GenUiBlock.Checklist -> block.copy(
                path = nextPath,
                stateKey = "$prefix:${block.stateKey}",
                identityStateKey = "k:$prefix:${block.identityStateKey.removePrefix("k:")}",
            )
            is GenUiBlock.Actions -> block.copy(path = nextPath)
            is GenUiBlock.Tiles -> block.copy(path = nextPath)
            is GenUiBlock.Form -> block.copy(
                path = nextPath,
                stateKey = "$prefix:${block.stateKey}",
            )
            is GenUiBlock.Calculator -> block.copy(
                path = nextPath,
                stateKey = "$prefix:${block.stateKey}",
            )
            is GenUiBlock.Simulate -> block.copy(
                path = nextPath,
                stateKey = "$prefix:${block.stateKey}",
            )
            is GenUiBlock.Unsupported -> block.copy(path = nextPath)
        }
    }

    private fun scheduleDebouncedStateWrite(
        key: HolderKey,
        target: GenUiGatewayTarget,
        blockId: String,
        stateSnapshot: JsonObject,
    ) {
        val encodedBytes = json.encodeToString(JsonObject.serializer(), stateSnapshot)
            .toByteArray(Charsets.UTF_8)
            .size
        if (encodedBytes > HermesGatewayRestClient.MAX_GENUI_STATE_BYTES) {
            skippedOversizePutCount.incrementAndGet()
            return
        }

        pendingPutJobs.remove(key)?.cancel()
        val job = scope.launch {
            if (statePutDebounceMs > 0L) {
                delay(statePutDebounceMs)
            }
            try {
                dataSource.putBoardState(
                    target = target,
                    blockId = blockId,
                    state = stateSnapshot,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Optimistic UI tick remains on screen when offline or unreachable.
            }
        }
        pendingPutJobs[key] = job
        job.invokeOnCompletion { pendingPutJobs.remove(key, job) }
    }

    private suspend fun tryFetchMarkdown(
        target: GenUiGatewayTarget,
        blockId: String,
        version: Int?,
    ): String? = try {
        dataSource.getBoardMarkdown(target, blockId, version).markdown.trim().takeIf { it.isNotEmpty() }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Throwable) {
        null
    }

    companion object {
        const val DEFAULT_STATE_PUT_DEBOUNCE_MS: Long = 250L
        const val MAX_INCLUDE_DEPTH: Int = 6
        const val MAX_INCLUDE_FETCHES: Int = 24
        const val MAX_EXPANDED_BLOCKS: Int = 256
        const val MAX_CACHED_HOLDERS: Int = 64
    }
}

private data class IncludeResolveResult(
    val board: ParsedGenUiBoard,
    val depthTruncated: Boolean = false,
    val budgetTruncated: Boolean = false,
)

private data class ResolvedInclude(
    val board: ParsedGenUiBoard?,
    val fromCache: Boolean,
    val depthTruncated: Boolean = false,
    val budgetTruncated: Boolean = false,
)

/**
 * Per-load budget for `include` expansion: at most [GenUiBoardRepository.MAX_INCLUDE_FETCHES]
 * nested GETs and [GenUiBoardRepository.MAX_EXPANDED_BLOCKS] total expanded AST blocks, with
 * non-truncated boards fetched once per load.
 */
private class IncludeExpansionBudget(
    private val maxBlocks: Int = GenUiBoardRepository.MAX_EXPANDED_BLOCKS,
) {
    private val resolvedByBoardId = HashMap<String, ParsedGenUiBoard>()
    private var fetchCount = 0
    var remainingBlocks: Int = maxBlocks
        private set

    fun tryConsumeBlock(): Boolean {
        if (remainingBlocks <= 0) return false
        remainingBlocks -= 1
        return true
    }

    /** Returns the resolved board for [blockId], fetching it if this load has neither resolved it nor spent its budget. */
    suspend fun resolve(
        blockId: String,
        fetchAndResolve: suspend () -> IncludeResolveResult?,
    ): ResolvedInclude {
        resolvedByBoardId[blockId]?.let { cached ->
            return ResolvedInclude(board = cached, fromCache = true)
        }
        if (fetchCount >= GenUiBoardRepository.MAX_INCLUDE_FETCHES) {
            return ResolvedInclude(board = null, fromCache = false)
        }
        fetchCount += 1
        val result = fetchAndResolve() ?: return ResolvedInclude(board = null, fromCache = false)
        if (!result.depthTruncated && !result.budgetTruncated) {
            resolvedByBoardId[blockId] = result.board
        }
        return ResolvedInclude(
            board = result.board,
            fromCache = false,
            depthTruncated = result.depthTruncated,
            budgetTruncated = result.budgetTruncated,
        )
    }
}
