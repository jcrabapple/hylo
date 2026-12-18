package app.pixelmark.hylo.core.genui

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.state.GenUiBoardDataSource
import app.pixelmark.hylo.core.genui.state.GenUiBoardLoadState
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.genui.state.LivingBoardOccurrence
import app.pixelmark.hylo.core.genui.state.LivingBoardRole
import app.pixelmark.hylo.core.protocol.GenUiAckResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardStatePayload
import app.pixelmark.hylo.core.protocol.GenUiMarkdownResponse
import app.pixelmark.hylo.core.protocol.GenUiVersionsResponse
import app.pixelmark.hylo.core.protocol.HyloJson

/**
 * `W2-D7`: Living Board ownership follows transcript order, never composition order.
 * `include` expansion is bounded per load.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GenUiLivingBoardOrderAndIncludeBudgetTest {

    @Test
    fun laterTagComposedFirstIsDemotedOnceTheEarlierOccurrenceIsKnown() = runTest {
        val registry = GenUiLivingBoardRegistry()

        // The newest page composes first: the later tag asks for its role before any transcript sync.
        assertEquals(
            LivingBoardRole.Owner,
            registry.registerOccurrence("s1", "7f3a09bc", occurrenceKey = "msg_2"),
        )

        // The transcript says msg_1 comes first.
        registry.syncOrderedOccurrences(
            sessionId = "s1",
            orderedOccurrences = listOf(
                LivingBoardOccurrence(occurrenceKey = "msg_1", blockId = "7f3a09bc"),
                LivingBoardOccurrence(occurrenceKey = "msg_2", blockId = "7f3a09bc"),
            ),
        )

        assertEquals(LivingBoardRole.Owner, registry.registerOccurrence("s1", "7f3a09bc", "msg_1"))
        assertEquals(
            LivingBoardRole.DuplicatePointer(ownerOccurrenceKey = "msg_1"),
            registry.registerOccurrence("s1", "7f3a09bc", "msg_2"),
        )
        assertEquals(1, registry.observeOwnershipVersion("s1", "7f3a09bc").value)
    }

    @Test
    fun composingTheLaterTagFirstCannotStealOwnershipFromASyncedTranscript() = runTest {
        val registry = GenUiLivingBoardRegistry()
        registry.syncOrderedOccurrences(
            sessionId = "s1",
            orderedOccurrences = listOf(
                LivingBoardOccurrence(occurrenceKey = "a_1", blockId = "7f3a09bc"),
                LivingBoardOccurrence(occurrenceKey = "a_2", blockId = "7F3A09BC"),
                LivingBoardOccurrence(occurrenceKey = "b_1", blockId = "00000000"),
            ),
        )

        assertEquals(
            LivingBoardRole.DuplicatePointer(ownerOccurrenceKey = "a_1"),
            registry.registerOccurrence("s1", "7f3a09bc", "a_2"),
        )
        assertEquals(LivingBoardRole.Owner, registry.registerOccurrence("s1", "7F3A09BC", "a_1"))
        assertEquals(LivingBoardRole.Owner, registry.registerOccurrence("s1", "00000000", "b_1"))

        // Undo removes the first turn: the remaining occurrence is promoted and the other address is dropped.
        registry.syncOrderedOccurrences(
            sessionId = "s1",
            orderedOccurrences = listOf(LivingBoardOccurrence(occurrenceKey = "a_2", blockId = "7f3a09bc")),
        )
        assertEquals(LivingBoardRole.Owner, registry.registerOccurrence("s1", "7f3a09bc", "a_2"))
        assertEquals(
            "An address with no occurrence in the transcript starts fresh",
            LivingBoardRole.Owner,
            registry.registerOccurrence("s1", "00000000", "c_1"),
        )
    }

    private class CountingDataSource(private val boards: Map<String, String>) : GenUiBoardDataSource {
        val getBoardCalls = mutableListOf<String>()

        override suspend fun getBoard(
            target: GenUiGatewayTarget,
            blockId: String,
            version: Int?,
        ): GenUiBoardResponse {
            getBoardCalls += blockId
            return HyloJson.decodeFromString(GenUiBoardResponse.serializer(), boards.getValue(blockId))
        }

        override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String): GenUiBoardStatePayload =
            error("not used")

        override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject): GenUiAckResponse =
            error("not used")

        override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String): GenUiVersionsResponse =
            error("not used")

        override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?): GenUiMarkdownResponse =
            error("not used")
    }

    @Test
    fun includeExpansionStopsAtTheFetchCapAndFetchesEachBoardOncePerLoad() = runTest {
        val fanIds = (0 until 30).map { "aa%06x".format(it) }
        val rootBlocks = buildJsonArray {
            add(includeBlock("bbbb0001"))
            add(includeBlock("bbbb0001"))
            fanIds.forEach { add(includeBlock(it)) }
        }
        val boards = buildMap {
            put("7f3a09bc", """{"version":1,"blocks":$rootBlocks}""")
            put("bbbb0001", """{"version":1,"blocks":[{"type":"text","text":"shared note"}]}""")
            fanIds.forEach { id ->
                put(id, """{"version":1,"blocks":[{"type":"text","text":"fan $id"}]}""")
            }
        }
        val dataSource = CountingDataSource(boards)
        val repository = GenUiBoardRepository(
            dataSource = dataSource,
            scope = TestScope(StandardTestDispatcher(testScheduler)),
        )

        val ready = repository.loadOrRefreshBoard(TARGET, "7f3a09bc").loadState.value as GenUiBoardLoadState.Ready
        val texts = ready.board.blocks.filterIsInstance<GenUiBlock.Text>().map { it.text }

        val nestedIncludeCalls = dataSource.getBoardCalls.filterNot { it == "7f3a09bc" }
        assertEquals(
            "A fan-out board stops at MAX_INCLUDE_FETCHES nested boards",
            GenUiBoardRepository.MAX_INCLUDE_FETCHES,
            nestedIncludeCalls.distinct().size,
        )
        assertEquals(
            "Each nested board is fetched at most once per load",
            GenUiBoardRepository.MAX_INCLUDE_FETCHES,
            nestedIncludeCalls.size,
        )
        assertEquals(1, dataSource.getBoardCalls.count { it == "bbbb0001" })
        assertEquals(
            "Both slots that include the same board expand from the one fetch",
            2,
            texts.count { it == "shared note" },
        )
        assertEquals(GenUiBoardRepository.MAX_INCLUDE_FETCHES - 1, texts.count { it.startsWith("fan ") })
    }

    @Test
    fun eachLoadGetsAFreshIncludeBudget() = runTest {
        val boards = mapOf(
            "7f3a09bc" to """{"version":1,"blocks":[{"type":"include","id":"cccc0001"}]}""",
            "cccc0001" to """{"version":1,"blocks":[{"type":"text","text":"note"}]}""",
        )
        val dataSource = CountingDataSource(boards)
        val repository = GenUiBoardRepository(
            dataSource = dataSource,
            scope = TestScope(StandardTestDispatcher(testScheduler)),
        )
        repository.loadOrRefreshBoard(TARGET, "7f3a09bc")
        repository.loadOrRefreshBoard(TARGET, "7f3a09bc", forceRefresh = true)
        assertEquals(2, dataSource.getBoardCalls.count { it == "cccc0001" })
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
