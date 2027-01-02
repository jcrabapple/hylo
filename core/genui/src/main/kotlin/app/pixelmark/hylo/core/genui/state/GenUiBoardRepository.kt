package app.pixelmark.hylo.core.genui.state

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.GenUiTabSpec
import app.pixelmark.hylo.core.genui.model.ParsedGenUiBoard
import app.pixelmark.hylo.core.genui.parser.GenUiBlockParser
import app.pixelmark.hylo.core.genui.parser.GenUiDirectiveParser
import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.protocol.GenUiAckResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardStatePayload
import app.pixelmark.hylo.core.protocol.GenUiMarkdownResponse
import app.pixelmark.hylo.core.protocol.GenUiVersionEntry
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

        when (currentState) {
            is GenUiBoardLoadState.Unavailable -> {
                if (!forceRefresh && version == null) {
                    holder.updateLoadState(GenUiBoardLoadState.Loading)
                } else {
                    holder.updateLoadState(currentState.copy(isRetrying = true))
                }
            }
            is GenUiBoardLoadState.Ready -> {
                holder.updateLoadState(currentState.copy(isRefreshing = true))
            }
            is GenUiBoardLoadState.MarkdownFallback -> {
                holder.updateLoadState(currentState.copy(isRefreshing = true))
            }
            GenUiBoardLoadState.Loading -> Unit
        }

        val previousLatestVersion = (currentState as? GenUiBoardLoadState.Ready)?.latestVersion ?: 1

        try {
            val response = dataSource.getBoard(target, normalizedId, version = version)
            if (isSuperseded()) return holder
            val rootBoard = GenUiBlockParser.parseResponse(response)
            val shouldFetchVersions = (response.version ?: 1) > 1 || version != null || previousLatestVersion > 1

            coroutineScope {
                val versionsDeferred: Deferred<List<GenUiVersionEntry>>? = if (shouldFetchVersions) {
                    async {
                        try {
                            dataSource.getBoardVersions(target, normalizedId).versions
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Throwable) {
                            emptyList()
                        }
                    }
                } else {
                    null
                }
                val stateDeferred = async {
                    try {
                        dataSource.getBoardState(target, normalizedId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Throwable) {
                        null
                    }
                }

                // Each board load prefetches nested `include` targets level-by-level with its own
                // per-load cache and fetch cap, then expands the AST deterministically in memory.
                val prefetchedIncludes = prefetchIncludes(
                    target = target,
                    rootBoard = rootBoard,
                    rootBlockId = normalizedId,
                )
                val parsed = expandIncludes(
                    board = rootBoard,
                    prefetched = prefetchedIncludes,
                    visitedIds = setOf(normalizedId),
                )
                if (isSuperseded()) {
                    versionsDeferred?.cancel()
                    stateDeferred.cancel()
                    return@coroutineScope
                }

                val versionsList = versionsDeferred?.await() ?: emptyList()
                if (isSuperseded()) {
                    stateDeferred.cancel()
                    return@coroutineScope
                }

                if (parsed.hasUnsupportedBlocks || parsed.supportedBlocks.isEmpty()) {
                    val mdFallback = tryFetchMarkdown(target, normalizedId, version)
                    if (isSuperseded()) {
                        stateDeferred.cancel()
                        return@coroutineScope
                    }
                    if (!mdFallback.isNullOrBlank()) {
                        stateDeferred.cancel()
                        holder.updateLoadState(
                            GenUiBoardLoadState.MarkdownFallback(
                                markdown = mdFallback,
                                version = parsed.version,
                                viewingVersion = version,
                                availableVersions = versionsList,
                            ),
                        )
                        return@coroutineScope
                    }
                    if (parsed.supportedBlocks.isEmpty()) {
                        stateDeferred.cancel()
                        holder.updateLoadState(
                            GenUiBoardLoadState.Unavailable("This board has no supported content."),
                        )
                        return@coroutineScope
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
                val remoteStatePayload = stateDeferred.await()
                if (isSuperseded()) return@coroutineScope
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
            }
        } catch (cancelled: CancellationException) {
            if (!isSuperseded()) {
                resetInFlightFlags(holder)
            }
            throw cancelled
        } catch (error: Throwable) {
            if (isSuperseded()) return holder
            val mdFallback = tryFetchMarkdown(target, normalizedId, version)
            if (isSuperseded()) return holder
            val latestState = holder.loadState.value
            if (!mdFallback.isNullOrBlank()) {
                val preservedVersions = when (latestState) {
                    is GenUiBoardLoadState.Ready -> latestState.availableVersions
                    is GenUiBoardLoadState.MarkdownFallback -> latestState.availableVersions
                    else -> emptyList()
                }
                holder.updateLoadState(
                    GenUiBoardLoadState.MarkdownFallback(
                        markdown = mdFallback,
                        version = previousLatestVersion,
                        viewingVersion = version,
                        availableVersions = preservedVersions,
                        isRefreshing = false,
                    ),
                )
            } else if (latestState is GenUiBoardLoadState.Ready) {
                holder.updateLoadState(latestState.copy(isRefreshing = false))
            } else {
                holder.updateLoadState(
                    GenUiBoardLoadState.Unavailable(
                        message = mapBoardErrorMessage(error),
                        isRetrying = false,
                    ),
                )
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

    fun clearMachine(machineId: String) {
        if (machineId.isBlank()) return
        for ((key, job) in pendingPutJobs) {
            if (key.machineId == machineId) {
                pendingPutJobs.remove(key, job)
                job.cancel()
            }
        }
        loadGenerations.keys.removeIf { it.machineId == machineId }
        synchronized(holderLock) {
            val iter = holders.entries.iterator()
            while (iter.hasNext()) {
                if (iter.next().key.machineId == machineId) {
                    iter.remove()
                }
            }
        }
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

    private suspend fun prefetchIncludes(
        target: GenUiGatewayTarget,
        rootBoard: ParsedGenUiBoard,
        rootBlockId: String,
    ): Map<String, ParsedGenUiBoard?> {
        val prefetched = HashMap<String, ParsedGenUiBoard?>()
        val semaphore = Semaphore(MAX_CONCURRENT_INCLUDE_FETCHES)
        var fetchCount = 0
        var frontier: List<Pair<ParsedGenUiBoard, Set<String>>> = listOf(rootBoard to setOf(rootBlockId))

        for (depth in 0 until MAX_INCLUDE_DEPTH) {
            if (frontier.isEmpty() || fetchCount >= MAX_INCLUDE_FETCHES) break

            val maxToCollect = MAX_INCLUDE_FETCHES - fetchCount
            val toFetch = LinkedHashMap<String, Set<String>>()
            for ((board, visitedIds) in frontier) {
                collectIncludeIdsInOrder(
                    blocks = board.blocks,
                    visitedIds = visitedIds,
                    prefetched = prefetched,
                    out = toFetch,
                    maxToCollect = maxToCollect,
                )
                if (toFetch.size >= maxToCollect) break
            }
            if (toFetch.isEmpty()) break

            fetchCount += toFetch.size
            for (includeId in toFetch.keys) {
                prefetched[includeId] = null
            }

            val fetchedLevel = coroutineScope {
                toFetch.keys.map { includeId ->
                    async {
                        semaphore.withPermit {
                            try {
                                val resp = dataSource.getBoard(target, includeId, version = null)
                                includeId to GenUiBlockParser.parseResponse(resp)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Throwable) {
                                includeId to null
                            }
                        }
                    }
                }.awaitAll()
            }

            val nextFrontier = mutableListOf<Pair<ParsedGenUiBoard, Set<String>>>()
            for ((includeId, parsedBoard) in fetchedLevel) {
                prefetched[includeId] = parsedBoard
                if (parsedBoard != null) {
                    val parentVisited = toFetch.getValue(includeId)
                    nextFrontier += parsedBoard to (parentVisited + includeId)
                }
            }
            frontier = nextFrontier
        }

        return prefetched
    }

    private fun collectIncludeIdsInOrder(
        blocks: List<GenUiBlock>,
        visitedIds: Set<String>,
        prefetched: Map<String, ParsedGenUiBoard?>,
        out: LinkedHashMap<String, Set<String>>,
        maxToCollect: Int,
    ) {
        for (block in blocks) {
            if (out.size >= maxToCollect) return
            when (block) {
                is GenUiBlock.Include -> {
                    val includeId = block.targetBoardId
                    if (includeId !in visitedIds && includeId !in prefetched && includeId !in out) {
                        out[includeId] = visitedIds
                    }
                }
                is GenUiBlock.Section -> collectIncludeIdsInOrder(block.children, visitedIds, prefetched, out, maxToCollect)
                is GenUiBlock.Row -> collectIncludeIdsInOrder(block.children, visitedIds, prefetched, out, maxToCollect)
                is GenUiBlock.Columns -> collectIncludeIdsInOrder(block.children, visitedIds, prefetched, out, maxToCollect)
                is GenUiBlock.Grid -> collectIncludeIdsInOrder(block.children, visitedIds, prefetched, out, maxToCollect)
                is GenUiBlock.Tabs -> {
                    for (tab in block.tabs) {
                        if (out.size >= maxToCollect) return
                        collectIncludeIdsInOrder(tab.children, visitedIds, prefetched, out, maxToCollect)
                    }
                }
                else -> Unit
            }
        }
    }

    private fun expandIncludes(
        board: ParsedGenUiBoard,
        prefetched: Map<String, ParsedGenUiBoard?>,
        visitedIds: Set<String>,
        includeDepth: Int = 0,
        budget: IncludeExpansionBudget = IncludeExpansionBudget(),
    ): ParsedGenUiBoard {
        val expanded = expandBlocks(
            blocks = board.blocks,
            prefetched = prefetched,
            visitedIds = visitedIds,
            includeDepth = includeDepth,
            budget = budget,
        )
        return board.copy(blocks = expanded)
    }

    private fun expandBlocks(
        blocks: List<GenUiBlock>,
        prefetched: Map<String, ParsedGenUiBoard?>,
        visitedIds: Set<String>,
        includeDepth: Int,
        budget: IncludeExpansionBudget,
    ): List<GenUiBlock> {
        val expanded = mutableListOf<GenUiBlock>()
        for (block in blocks) {
            if (budget.remainingBlocks <= 0) {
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
                        continue
                    }
                    val includedBoard = prefetched[includeId] ?: continue
                    if (!budget.tryConsumeIncludeExpansion()) {
                        break
                    }
                    val expandedChildBlocks = expandBlocks(
                        blocks = includedBoard.blocks,
                        prefetched = prefetched,
                        visitedIds = visitedIds + includeId,
                        includeDepth = includeDepth + 1,
                        budget = budget,
                    )
                    val prefix = "inc_${block.path}_$includeId"
                    expanded += expandedChildBlocks.map { rebaseBlockKeys(it, prefix) }
                }
                is GenUiBlock.Section -> {
                    if (!budget.tryConsumeBlock()) break
                    val sub = expandBlocks(
                        blocks = block.children,
                        prefetched = prefetched,
                        visitedIds = visitedIds,
                        includeDepth = includeDepth,
                        budget = budget,
                    )
                    expanded += block.copy(children = sub)
                }
                is GenUiBlock.Row -> {
                    if (!budget.tryConsumeBlock()) break
                    val sub = expandBlocks(
                        blocks = block.children,
                        prefetched = prefetched,
                        visitedIds = visitedIds,
                        includeDepth = includeDepth,
                        budget = budget,
                    )
                    expanded += block.copy(children = sub)
                }
                is GenUiBlock.Columns -> {
                    if (!budget.tryConsumeBlock()) break
                    val sub = expandBlocks(
                        blocks = block.children,
                        prefetched = prefetched,
                        visitedIds = visitedIds,
                        includeDepth = includeDepth,
                        budget = budget,
                    )
                    expanded += block.copy(children = sub)
                }
                is GenUiBlock.Grid -> {
                    if (!budget.tryConsumeBlock()) break
                    val sub = expandBlocks(
                        blocks = block.children,
                        prefetched = prefetched,
                        visitedIds = visitedIds,
                        includeDepth = includeDepth,
                        budget = budget,
                    )
                    expanded += block.copy(children = sub)
                }
                is GenUiBlock.Tabs -> {
                    if (!budget.tryConsumeBlock()) break
                    val expandedTabs = mutableListOf<GenUiTabSpec>()
                    for (tab in block.tabs) {
                        if (budget.remainingBlocks <= 0) break
                        val sub = expandBlocks(
                            blocks = tab.children,
                            prefetched = prefetched,
                            visitedIds = visitedIds,
                            includeDepth = includeDepth,
                            budget = budget,
                        )
                        if (sub.isNotEmpty()) {
                            expandedTabs += tab.copy(children = sub)
                        }
                    }
                    expanded += block.copy(tabs = expandedTabs)
                }
                else -> {
                    if (!budget.tryConsumeBlock()) break
                    expanded += block
                }
            }
        }
        return expanded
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

    private fun resetInFlightFlags(holder: GenUiBoardStateHolder) {
        when (val state = holder.loadState.value) {
            is GenUiBoardLoadState.Ready -> if (state.isRefreshing) {
                holder.updateLoadState(state.copy(isRefreshing = false))
            }
            is GenUiBoardLoadState.MarkdownFallback -> if (state.isRefreshing) {
                holder.updateLoadState(state.copy(isRefreshing = false))
            }
            is GenUiBoardLoadState.Unavailable -> if (state.isRetrying) {
                holder.updateLoadState(state.copy(isRetrying = false))
            }
            GenUiBoardLoadState.Loading -> Unit
        }
    }

    private fun mapBoardErrorMessage(error: Throwable): String {
        val networkError = (error as? GatewayNetworkException)?.error ?: return "Couldn't load board. Retry in a moment."
        return when (networkError) {
            is GatewayNetworkError.SessionExpired ->
                "Session expired. Sign in again to view this board."
            is GatewayNetworkError.Timeout ->
                "Request timed out. Check your connection and retry."
            is GatewayNetworkError.Unreachable,
            is GatewayNetworkError.DnsFailure,
            ->
                "Couldn't reach the gateway. Check your connection and retry."
            is GatewayNetworkError.TlsFailure ->
                "Secure connection failed. Check the gateway certificate and retry."
            is GatewayNetworkError.EndpointRejected,
            is GatewayNetworkError.RedirectRefused,
            ->
                "Gateway connection was rejected. Check your gateway settings."
            is GatewayNetworkError.HttpStatus -> when (networkError.statusCode) {
                404 -> "Board not found."
                401, 403 -> "Session expired. Sign in again to view this board."
                in 500..599 -> "Gateway error (${networkError.statusCode}). Retry in a moment."
                else -> "Couldn't load board (HTTP ${networkError.statusCode})."
            }
            is GatewayNetworkError.MalformedResponse ->
                "Couldn't read board response. Retry in a moment."
        }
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
        const val MAX_CONCURRENT_INCLUDE_FETCHES: Int = 6
        const val MAX_EXPANDED_BLOCKS: Int = 256
        const val MAX_CACHED_HOLDERS: Int = 64
    }
}

/**
 * Per-load AST expansion budget capping total expanded blocks at
 * [GenUiBoardRepository.MAX_EXPANDED_BLOCKS] and include expansion hops to prevent
 * empty-include DAG amplification.
 */
private class IncludeExpansionBudget(
    private val maxBlocks: Int = GenUiBoardRepository.MAX_EXPANDED_BLOCKS,
    private val maxIncludeExpansions: Int = GenUiBoardRepository.MAX_EXPANDED_BLOCKS * GenUiBoardRepository.MAX_INCLUDE_DEPTH,
) {
    var remainingBlocks: Int = maxBlocks
        private set
    private var remainingIncludeExpansions: Int = maxIncludeExpansions

    fun tryConsumeBlock(): Boolean {
        if (remainingBlocks <= 0) return false
        remainingBlocks -= 1
        return true
    }

    fun tryConsumeIncludeExpansion(): Boolean {
        if (remainingIncludeExpansions <= 0) return false
        remainingIncludeExpansions -= 1
        return true
    }
}
