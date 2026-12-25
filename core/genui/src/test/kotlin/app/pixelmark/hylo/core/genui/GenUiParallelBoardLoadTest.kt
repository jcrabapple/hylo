package app.pixelmark.hylo.core.genui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.state.GenUiBoardDataSource
import app.pixelmark.hylo.core.genui.state.GenUiBoardLoadState
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.protocol.GenUiAckResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardStatePayload
import app.pixelmark.hylo.core.protocol.GenUiMarkdownResponse
import app.pixelmark.hylo.core.protocol.GenUiVersionEntry
import app.pixelmark.hylo.core.protocol.GenUiVersionsResponse
import app.pixelmark.hylo.core.protocol.HyloJson
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
class GenUiParallelBoardLoadTest {

    @Test
    fun sixSiblingIncludesVersionsAndStateFinishInTwoSimulatedRoundTrips() = runTest {
        val rttMs = 100L
        val rootId = "10000000"
        val siblingIds = (0 until 6).map { "1100000%x".format(it) }
        val boards = buildMap {
            val rootBlocks = buildJsonArray {
                add(buildJsonObject {
                    put("type", "checklist")
                    put("title", "Root Tasks")
                    put("items", buildJsonArray { add(JsonPrimitive("Item A")); add(JsonPrimitive("Item B")) })
                })
                siblingIds.forEach { id -> add(includeBlock(id)) }
            }
            put(rootId, """{"version":2,"blocks":$rootBlocks}""")
            siblingIds.forEachIndexed { index, id ->
                put(id, """{"version":1,"blocks":[{"type":"text","text":"sibling_$index"}]}""")
            }
        }

        val dataSource = DelayedFakeDataSource(
            boards = boards,
            rttMs = rttMs,
            versions = listOf(
                GenUiVersionEntry(version = 1, current = false),
                GenUiVersionEntry(version = 2, current = true),
            ),
            boardState = buildJsonObject {
                put("0", buildJsonArray { add(JsonPrimitive(1)) })
            },
        )
        val repo = GenUiBoardRepository(dataSource, TestScope(StandardTestDispatcher(testScheduler)))

        val startTime = currentTime
        val holder = repo.loadOrRefreshBoard(TARGET, rootId)
        val elapsedMs = currentTime - startTime

        val ready = holder.loadState.value as GenUiBoardLoadState.Ready
        val texts = ready.board.blocks.filterIsInstance<GenUiBlock.Text>().map { it.text }
        val checklist = ready.board.blocks.filterIsInstance<GenUiBlock.Checklist>().single()

        assertEquals(
            "6 sibling includes + versions + state should finish in 2 simulated round trips instead of 9",
            2 * rttMs,
            elapsedMs,
        )
        assertEquals((0 until 6).map { "sibling_$it" }, texts)
        assertEquals(listOf(1, 2), ready.availableVersions.map { it.version })
        assertEquals(setOf(1), holder.currentChecklistTicks(checklist))
    }

    @Test
    fun eightSiblingIncludesVersionsAndStateRunConcurrentlyWithBoundedSemaphore() = runTest {
        val rttMs = 100L
        val rootId = "20000000"
        val siblingIds = (0 until 8).map { "2100000%x".format(it) }
        val boards = buildMap {
            val rootBlocks = buildJsonArray {
                siblingIds.forEach { id -> add(includeBlock(id)) }
            }
            put(rootId, """{"version":2,"blocks":$rootBlocks}""")
            siblingIds.forEachIndexed { index, id ->
                put(id, """{"version":1,"blocks":[{"type":"text","text":"item_$index"}]}""")
            }
        }

        val dataSource = DelayedFakeDataSource(
            boards = boards,
            rttMs = rttMs,
            rootId = rootId,
            versions = listOf(
                GenUiVersionEntry(version = 1, current = false),
                GenUiVersionEntry(version = 2, current = true),
            ),
        )
        val repo = GenUiBoardRepository(dataSource, TestScope(StandardTestDispatcher(testScheduler)))

        val startTime = currentTime
        val holder = repo.loadOrRefreshBoard(TARGET, rootId)
        val elapsedMs = currentTime - startTime

        val ready = holder.loadState.value as GenUiBoardLoadState.Ready
        val texts = ready.board.blocks.filterIsInstance<GenUiBlock.Text>().map { it.text }

        // 1 wave for root + ceil(8 / 6) = 2 waves for includes (with versions & state overlapped in wave 2) = 3 RTTs vs 11 sequential.
        val expectedWaves = 1 + (8 + GenUiBoardRepository.MAX_CONCURRENT_INCLUDE_FETCHES - 1) /
            GenUiBoardRepository.MAX_CONCURRENT_INCLUDE_FETCHES
        assertEquals(expectedWaves * rttMs, elapsedMs)
        assertTrue("Expected parallel load (${elapsedMs}ms) to beat sequential (${11 * rttMs}ms)", elapsedMs < 11 * rttMs)
        assertEquals(
            "Concurrent include fetches must be capped at MAX_CONCURRENT_INCLUDE_FETCHES",
            GenUiBoardRepository.MAX_CONCURRENT_INCLUDE_FETCHES,
            dataSource.peakConcurrentIncludeFetches.get(),
        )
        assertEquals((0 until 8).map { "item_$it" }, texts)
        assertEquals(2, ready.availableVersions.size)
    }

    @Test
    fun multiLevelCompositeBoardFinishesInDepthPlusOneWaves() = runTest {
        val rttMs = 100L
        val rootId = "30000000"
        val l1Ids = (0 until 3).map { "3100000%x".format(it) }
        val l2Ids = (0 until 6).map { "3200000%x".format(it) }
        val l3Ids = (0 until 6).map { "3300000%x".format(it) }

        val boards = buildMap {
            put(rootId, """{"version":2,"blocks":${buildJsonArray { l1Ids.forEach { add(includeBlock(it)) } }}}""")
            l1Ids.forEachIndexed { i, id ->
                val kids = buildJsonArray {
                    add(includeBlock(l2Ids[i * 2]))
                    add(includeBlock(l2Ids[i * 2 + 1]))
                }
                put(id, """{"version":1,"blocks":$kids}""")
            }
            l2Ids.forEachIndexed { i, id ->
                put(id, """{"version":1,"blocks":[${includeBlock(l3Ids[i])}]}""")
            }
            l3Ids.forEachIndexed { i, id ->
                put(id, """{"version":1,"blocks":[{"type":"text","text":"leaf_$i"}]}""")
            }
        }

        val dataSource = DelayedFakeDataSource(
            boards = boards,
            rttMs = rttMs,
            rootId = rootId,
            versions = listOf(GenUiVersionEntry(version = 1), GenUiVersionEntry(version = 2, current = true)),
        )
        val repo = GenUiBoardRepository(dataSource, TestScope(StandardTestDispatcher(testScheduler)))

        val startTime = currentTime
        val holder = repo.loadOrRefreshBoard(TARGET, rootId)
        val elapsedMs = currentTime - startTime

        val ready = holder.loadState.value as GenUiBoardLoadState.Ready
        val texts = ready.board.blocks.filterIsInstance<GenUiBlock.Text>().map { it.text }

        // Depth D = 3 -> at most D + 1 = 4 waves (400ms) instead of 18 sequential calls (1800ms).
        assertEquals(4 * rttMs, elapsedMs)
        assertEquals((0 until 6).map { "leaf_$it" }, texts)
    }

    @Test
    fun failingIncludeDropsOnlyItsSlotWhileSiblingsVersionsAndStateLoadCleanly() = runTest {
        val rootId = "40000000"
        val failingId = "41000002"
        val boards = mapOf(
            rootId to """
                {
                  "version": 2,
                  "blocks": [
                    {"type": "checklist", "title": "Main", "items": ["Done"]},
                    {"type": "include", "id": "41000001"},
                    {"type": "include", "id": "$failingId"},
                    {"type": "include", "id": "$failingId"},
                    {"type": "include", "id": "41000003"}
                  ]
                }
            """.trimIndent(),
            "41000001" to """{"version":1,"blocks":[{"type":"text","text":"ok_1"}]}""",
            "41000003" to """{"version":1,"blocks":[{"type":"text","text":"ok_3"}]}""",
        )

        val dataSource = DelayedFakeDataSource(
            boards = boards,
            rttMs = 50L,
            rootId = rootId,
            failingBoardIds = setOf(failingId),
            versions = listOf(GenUiVersionEntry(version = 1), GenUiVersionEntry(version = 2, current = true)),
            boardState = buildJsonObject {
                put("0", buildJsonArray { add(JsonPrimitive(0)) })
            },
        )
        val repo = GenUiBoardRepository(dataSource, TestScope(StandardTestDispatcher(testScheduler)))

        val holder = repo.loadOrRefreshBoard(TARGET, rootId)
        val ready = holder.loadState.value as GenUiBoardLoadState.Ready
        val texts = ready.board.blocks.filterIsInstance<GenUiBlock.Text>().map { it.text }
        val checklist = ready.board.blocks.filterIsInstance<GenUiBlock.Checklist>().single()

        assertEquals(listOf("ok_1", "ok_3"), texts)
        assertEquals(listOf(1, 2), ready.availableVersions.map { it.version })
        assertEquals(setOf(0), holder.currentChecklistTicks(checklist))
        assertEquals(
            "A failed include referenced twice in the same load should only be attempted once",
            1,
            dataSource.getBoardCalls.count { it == failingId },
        )
    }

    @Test
    fun cancellingLoadOrRefreshBoardCancelsInFlightIncludeVersionAndStateCoroutines() = runTest {
        val rootId = "50000000"
        val childId = "51000001"
        val includeGate = CompletableDeferred<Unit>()
        val versionsGate = CompletableDeferred<Unit>()
        val stateGate = CompletableDeferred<Unit>()

        var includeStarted = false
        var versionsStarted = false
        var stateStarted = false
        var includeCancelled = false
        var versionsCancelled = false
        var stateCancelled = false
        var rethrewCancellation = false

        val rootResp = HyloJson.decodeFromString(
            GenUiBoardResponse.serializer(),
            """{"version":2,"blocks":[{"type":"include","id":"$childId"}]}""",
        )

        val dataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(
                target: GenUiGatewayTarget,
                blockId: String,
                version: Int?,
            ): GenUiBoardResponse {
                if (blockId == rootId) return rootResp
                includeStarted = true
                try {
                    includeGate.await()
                    return HyloJson.decodeFromString(
                        GenUiBoardResponse.serializer(),
                        """{"version":1,"blocks":[{"type":"text","text":"child"}]}""",
                    )
                } catch (e: CancellationException) {
                    includeCancelled = true
                    throw e
                }
            }

            override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String): GenUiVersionsResponse {
                versionsStarted = true
                try {
                    versionsGate.await()
                    return GenUiVersionsResponse()
                } catch (e: CancellationException) {
                    versionsCancelled = true
                    throw e
                }
            }

            override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String): GenUiBoardStatePayload {
                stateStarted = true
                try {
                    stateGate.await()
                    return GenUiBoardStatePayload()
                } catch (e: CancellationException) {
                    stateCancelled = true
                    throw e
                }
            }

            override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) =
                GenUiAckResponse(ok = true)

            override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?) =
                GenUiMarkdownResponse("")
        }

        val repo = GenUiBoardRepository(dataSource, TestScope(StandardTestDispatcher(testScheduler)))
        val job = launch {
            try {
                repo.loadOrRefreshBoard(TARGET, rootId)
            } catch (e: CancellationException) {
                rethrewCancellation = true
                throw e
            }
        }

        runCurrent()
        assertTrue("Include fetch should be in-flight", includeStarted)
        assertTrue("Versions fetch should be in-flight", versionsStarted)
        assertTrue("State fetch should be in-flight", stateStarted)

        job.cancel()
        runCurrent()

        assertTrue("Include coroutine should be cancelled", includeCancelled)
        assertTrue("Versions coroutine should be cancelled", versionsCancelled)
        assertTrue("State coroutine should be cancelled", stateCancelled)
        assertTrue("loadOrRefreshBoard must rethrow CancellationException", rethrewCancellation)
        assertTrue(repo.stateHolderFor(TARGET, rootId).loadState.value is GenUiBoardLoadState.Loading)
    }

    @Test
    fun markdownFallbackEarlyExitCancelsInFlightBoardStateFetch() = runTest {
        val rootId = "60000000"
        val stateGate = CompletableDeferred<Unit>()
        var stateCancelled = false

        val dataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?) =
                HyloJson.decodeFromString(
                    GenUiBoardResponse.serializer(),
                    """{"version":1,"blocks":[{"type":"future_unknown_widget"}]}""",
                )

            override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String): GenUiBoardStatePayload {
                try {
                    stateGate.await()
                    return GenUiBoardStatePayload()
                } catch (e: CancellationException) {
                    stateCancelled = true
                    throw e
                }
            }

            override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) =
                GenUiAckResponse(ok = true)

            override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) =
                GenUiVersionsResponse()

            override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?): GenUiMarkdownResponse {
                delay(50L)
                return GenUiMarkdownResponse(markdown = "# Fallback Markdown")
            }
        }

        val repo = GenUiBoardRepository(dataSource, TestScope(StandardTestDispatcher(testScheduler)))
        val holder = repo.loadOrRefreshBoard(TARGET, rootId)

        val fallback = holder.loadState.value as GenUiBoardLoadState.MarkdownFallback
        assertEquals("# Fallback Markdown", fallback.markdown)
        assertTrue("In-flight getBoardState must be cancelled on MarkdownFallback exit", stateCancelled)
    }

    @Test
    fun benchmark_compositeBoardParallelVsSequentialVirtualTime() = runTest {
        val rttMs = 100L
        val rootId = "70000000"
        // 4 level-1 includes (2 leaves + 2 composite parents that each include 3 level-2 boards) = 10 nested includes.
        val l1Ids = listOf("71000001", "71000002", "71000003", "71000004")
        val l2GroupA = listOf("72000001", "72000002", "72000003")
        val l2GroupB = listOf("72000004", "72000005", "72000006")

        val boards = buildMap {
            val rootBlocks = buildJsonArray {
                add(buildJsonObject {
                    put("type", "checklist")
                    put("title", "Briefing")
                    put("items", buildJsonArray { add(JsonPrimitive("Check metrics")) })
                })
                l1Ids.forEach { add(includeBlock(it)) }
            }
            put(rootId, """{"version":2,"blocks":$rootBlocks}""")
            put(l1Ids[0], """{"version":1,"blocks":${buildJsonArray { l2GroupA.forEach { add(includeBlock(it)) } }}}""")
            put(l1Ids[1], """{"version":1,"blocks":${buildJsonArray { l2GroupB.forEach { add(includeBlock(it)) } }}}""")
            put(l1Ids[2], """{"version":1,"blocks":[{"type":"text","text":"l1_leaf_2"}]}""")
            put(l1Ids[3], """{"version":1,"blocks":[{"type":"text","text":"l1_leaf_3"}]}""")
            (l2GroupA + l2GroupB).forEachIndexed { idx, id ->
                put(id, """{"version":1,"blocks":[{"type":"text","text":"l2_leaf_$idx"}]}""")
            }
        }

        val dataSource = DelayedFakeDataSource(
            boards = boards,
            rttMs = rttMs,
            rootId = rootId,
            versions = listOf(GenUiVersionEntry(version = 1), GenUiVersionEntry(version = 2, current = true)),
            boardState = buildJsonObject {
                put("0", buildJsonArray { add(JsonPrimitive(0)) })
            },
        )
        val repo = GenUiBoardRepository(dataSource, TestScope(StandardTestDispatcher(testScheduler)))

        val startTime = currentTime
        val holder = repo.loadOrRefreshBoard(TARGET, rootId)
        val parallelElapsedMs = currentTime - startTime

        val ready = holder.loadState.value as GenUiBoardLoadState.Ready
        val texts = ready.board.blocks.filterIsInstance<GenUiBlock.Text>().map { it.text }
        val checklist = ready.board.blocks.filterIsInstance<GenUiBlock.Checklist>().single()

        // Baseline sequential: 1 root + 10 includes + 1 versions + 1 state = 13 RTTs = 1300ms.
        // Parallel (depth D = 2): wave 1 (root) + wave 2 (4 L1 includes + versions + state) + wave 3 (6 L2 includes) = 3 RTTs = 300ms.
        val totalNetworkCalls = dataSource.totalNetworkCalls.get()
        val baselineSequentialMs = totalNetworkCalls * rttMs
        val speedup = baselineSequentialMs.toDouble() / parallelElapsedMs.coerceAtLeast(1L).toDouble()
        println(
            "[GenUiParallelBoardLoadBenchmark] calls=$totalNetworkCalls " +
                "baselineSequential=${baselineSequentialMs}ms parallel=${parallelElapsedMs}ms " +
                "speedup=${"%.2f".format(speedup)}x",
        )

        assertEquals(13, totalNetworkCalls)
        assertEquals(3 * rttMs, parallelElapsedMs)
        assertTrue(
            "Regression: parallel latency (${parallelElapsedMs}ms) must be < 1/3 of baseline sequential (${baselineSequentialMs}ms)",
            parallelElapsedMs < baselineSequentialMs / 3,
        )
        assertEquals(
            listOf("l2_leaf_0", "l2_leaf_1", "l2_leaf_2", "l2_leaf_3", "l2_leaf_4", "l2_leaf_5", "l1_leaf_2", "l1_leaf_3"),
            texts,
        )
        assertEquals(setOf(0), holder.currentChecklistTicks(checklist))
        assertEquals(2, ready.availableVersions.size)
    }

    private class DelayedFakeDataSource(
        private val boards: Map<String, String>,
        private val rttMs: Long,
        private val rootId: String? = null,
        private val failingBoardIds: Set<String> = emptySet(),
        private val versions: List<GenUiVersionEntry> = emptyList(),
        private val boardState: JsonObject = buildJsonObject {},
    ) : GenUiBoardDataSource {
        val getBoardCalls = mutableListOf<String>()
        val totalNetworkCalls = AtomicInteger(0)
        private val inFlightIncludeFetches = AtomicInteger(0)
        val peakConcurrentIncludeFetches = AtomicInteger(0)

        override suspend fun getBoard(
            target: GenUiGatewayTarget,
            blockId: String,
            version: Int?,
        ): GenUiBoardResponse {
            synchronized(getBoardCalls) { getBoardCalls += blockId }
            totalNetworkCalls.incrementAndGet()
            val isNestedInclude = rootId != null && blockId != rootId
            if (isNestedInclude) {
                val active = inFlightIncludeFetches.incrementAndGet()
                peakConcurrentIncludeFetches.updateAndGet { prev -> maxOf(prev, active) }
            }
            try {
                delay(rttMs)
                if (blockId in failingBoardIds) {
                    throw IOException("Simulated failure for $blockId")
                }
                return HyloJson.decodeFromString(GenUiBoardResponse.serializer(), boards.getValue(blockId))
            } finally {
                if (isNestedInclude) {
                    inFlightIncludeFetches.decrementAndGet()
                }
            }
        }

        override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String): GenUiBoardStatePayload {
            totalNetworkCalls.incrementAndGet()
            delay(rttMs)
            return GenUiBoardStatePayload(state = boardState)
        }

        override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject): GenUiAckResponse =
            GenUiAckResponse(ok = true)

        override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String): GenUiVersionsResponse {
            totalNetworkCalls.incrementAndGet()
            delay(rttMs)
            return GenUiVersionsResponse(versions = versions)
        }

        override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?): GenUiMarkdownResponse {
            totalNetworkCalls.incrementAndGet()
            delay(rttMs)
            return GenUiMarkdownResponse(markdown = "")
        }
    }

    private companion object {
        val TARGET = GenUiGatewayTarget(
            machineId = "m1",
            baseUrl = "https://gateway.example.com",
            allowPrivateCleartext = false,
            profile = "coder",
        )

        fun includeBlock(id: String): JsonObject = buildJsonObject {
            put("type", "include")
            put("id", id)
        }
    }
}
