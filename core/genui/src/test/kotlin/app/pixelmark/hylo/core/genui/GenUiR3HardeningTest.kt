package app.pixelmark.hylo.core.genui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import app.pixelmark.hylo.core.genui.model.ChartKind
import app.pixelmark.hylo.core.genui.model.ChartSeriesSpec
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.ScatterPointSpec
import app.pixelmark.hylo.core.genui.parser.GenUiBlockParser
import app.pixelmark.hylo.core.genui.state.GenUiBoardDataSource
import app.pixelmark.hylo.core.genui.state.GenUiBoardLoadState
import app.pixelmark.hylo.core.genui.state.GenUiBoardRepository
import app.pixelmark.hylo.core.genui.state.GenUiGatewayTarget
import app.pixelmark.hylo.core.genui.state.RestGenUiBoardDataSource
import app.pixelmark.hylo.core.genui.ui.computeChartNumericExtent
import app.pixelmark.hylo.core.genui.ui.resolveTappedBucket
import app.pixelmark.hylo.core.network.GatewayNetworkError
import app.pixelmark.hylo.core.network.GatewayNetworkException
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.TokenRefreshCoordinator
import app.pixelmark.hylo.core.protocol.GenUiAckResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardResponse
import app.pixelmark.hylo.core.protocol.GenUiBoardStatePayload
import app.pixelmark.hylo.core.protocol.GenUiMarkdownResponse
import app.pixelmark.hylo.core.protocol.GenUiVersionsResponse
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.EndpointSecurityValidator
import app.pixelmark.hylo.core.security.InMemoryCredentialVault
import java.net.InetAddress

@OptIn(ExperimentalCoroutinesApi::class)
class GenUiR3HardeningTest {

    private fun countAstBlocks(blocks: List<GenUiBlock>): Int {
        var count = 0
        for (b in blocks) {
            count += 1
            count += when (b) {
                is GenUiBlock.Section -> countAstBlocks(b.children)
                is GenUiBlock.Row -> countAstBlocks(b.children)
                is GenUiBlock.Columns -> countAstBlocks(b.children)
                is GenUiBlock.Grid -> countAstBlocks(b.children)
                is GenUiBlock.Tabs -> b.tabs.sumOf { countAstBlocks(it.children) }
                else -> 0
            }
        }
        return count
    }

    @Test
    fun gen01_sixBoardDagAmplification_stopsAtMaxExpandedBlocks256() = runTest {
        // 6-board non-cyclic DAG (depth 5 < 6, 6 distinct boards <= 24 fetches):
        // without total expanded block cap, 20^5 * 20 = 64,000,000 blocks OOMs!
        val ids = listOf("b0000001", "b0000002", "b0000003", "b0000004", "b0000005", "b0000006")
        val boards = mutableMapOf<String, GenUiBoardResponse>()
        for (i in 0 until 5) {
            val childId = ids[i + 1]
            val arr = buildJsonArray {
                repeat(20) {
                    add(buildJsonObject { put("type", "include"); put("id", childId) })
                }
            }
            boards[ids[i]] = HyloJson.decodeFromString(
                GenUiBoardResponse.serializer(),
                """{"version":1,"blocks":$arr}""",
            )
        }
        val leafArr = buildJsonArray {
            repeat(20) { idx ->
                add(buildJsonObject { put("type", "text"); put("text", "leaf_$idx") })
            }
        }
        boards[ids.last()] = HyloJson.decodeFromString(
            GenUiBoardResponse.serializer(),
            """{"version":1,"blocks":$leafArr}""",
        )

        val dataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?) =
                boards.getValue(blockId)
            override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String) = GenUiBoardStatePayload()
            override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) = GenUiAckResponse(true)
            override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) = GenUiVersionsResponse()
            override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?) = GenUiMarkdownResponse("")
        }
        val repo = GenUiBoardRepository(dataSource, TestScope(StandardTestDispatcher(testScheduler)))
        val ready = repo.loadOrRefreshBoard(TARGET, ids.first()).loadState.value as GenUiBoardLoadState.Ready
        val total = countAstBlocks(ready.board.blocks)
        assertTrue("Expected expanded blocks <= 256, got $total", total in 1..256)
    }

    @Test
    fun gen01_containerDepthDoesNotExhaustIncludeDepth_andTruncatedBoardNotCached() = runTest {
        val boards = mapOf(
            // Root has 5 nested containers (depth 5), then an Include -> should STILL expand nested Includes!
            "aaaa0000" to """
                {"version":1,"blocks":[
                  {"type":"section","title":"S1","children":[
                    {"type":"tabs","tabs":[{"label":"T1","children":[
                      {"type":"section","title":"S2","children":[
                        {"type":"row","children":[
                          {"type":"columns","children":[
                            {"type":"include","id":"aaaa0001"}
                          ]}
                        ]}
                      ]}
                    ]}]}
                  ]}
                ]}
            """.trimIndent(),
            "aaaa0001" to """{"version":1,"blocks":[{"type":"include","id":"aaaa0002"}]}""",
            "aaaa0002" to """{"version":1,"blocks":[{"type":"text","text":"Reached through containers"}]}""",
            // Depth-truncation cache poisoning board:
            // First include chain hits depth 6 at d0000006 (so d0000006's include of d0000007 is truncated).
            // Second include at root hits d0000006 at depth 1 -> MUST expand d0000007!
            "bbbb0000" to """{"version":1,"blocks":[{"type":"include","id":"d0000001"},{"type":"include","id":"d0000006"}]}""",
            "d0000001" to """{"version":1,"blocks":[{"type":"include","id":"d0000002"}]}""",
            "d0000002" to """{"version":1,"blocks":[{"type":"include","id":"d0000003"}]}""",
            "d0000003" to """{"version":1,"blocks":[{"type":"include","id":"d0000004"}]}""",
            "d0000004" to """{"version":1,"blocks":[{"type":"include","id":"d0000005"}]}""",
            "d0000005" to """{"version":1,"blocks":[{"type":"include","id":"d0000006"}]}""",
            "d0000006" to """{"version":1,"blocks":[{"type":"include","id":"d0000007"}]}""",
            "d0000007" to """{"version":1,"blocks":[{"type":"text","text":"Unpoisoned deep leaf"}]}""",
        ).mapValues { HyloJson.decodeFromString(GenUiBoardResponse.serializer(), it.value) }

        val dataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?) =
                boards.getValue(blockId)
            override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String) = GenUiBoardStatePayload()
            override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) = GenUiAckResponse(true)
            override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) = GenUiVersionsResponse()
            override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?) = GenUiMarkdownResponse("")
        }
        val repo = GenUiBoardRepository(dataSource, TestScope(StandardTestDispatcher(testScheduler)))

        fun collectTexts(blocks: List<GenUiBlock>): List<String> = blocks.flatMap { b ->
            when (b) {
                is GenUiBlock.Text -> listOf(b.text)
                is GenUiBlock.Section -> collectTexts(b.children)
                is GenUiBlock.Row -> collectTexts(b.children)
                is GenUiBlock.Columns -> collectTexts(b.children)
                is GenUiBlock.Grid -> collectTexts(b.children)
                is GenUiBlock.Tabs -> b.tabs.flatMap { collectTexts(it.children) }
                else -> emptyList()
            }
        }

        val ready1 = repo.loadOrRefreshBoard(TARGET, "aaaa0000").loadState.value as GenUiBoardLoadState.Ready
        assertTrue(
            "Container depth must not starve include depth",
            "Reached through containers" in collectTexts(ready1.board.blocks),
        )

        val ready2 = repo.loadOrRefreshBoard(TARGET, "bbbb0000").loadState.value as GenUiBoardLoadState.Ready
        assertTrue(
            "Depth-truncated board must not poison resolvedByBoardId cache",
            "Unpoisoned deep leaf" in collectTexts(ready2.board.blocks),
        )
    }

    @Test
    fun gen02_capsResponseBlocksTabChildrenChartArrays_andRejectsOver1MiBRestResponse() = kotlinx.coroutines.runBlocking {
        // 1. response.blocks > 64
        val manyBlocks = buildJsonArray {
            repeat(90) { idx ->
                add(buildJsonObject { put("type", "text"); put("text", "b$idx") })
            }
        }
        val parsedBlocksBoard = GenUiBlockParser.parseJson("""{"version":1,"blocks":$manyBlocks}""")
        assertEquals(64, parsedBlocksBoard.blocks.size)

        // 2. parseTabs rawChildren > 24
        val manyTabChildren = buildJsonArray {
            repeat(40) { idx ->
                add(buildJsonObject { put("type", "text"); put("text", "c$idx") })
            }
        }
        val parsedTabsBoard = GenUiBlockParser.parseJson(
            """{"version":1,"blocks":[{"type":"tabs","tabs":[{"label":"T","children":$manyTabChildren}]}]}""",
        )
        val tabs = parsedTabsBoard.blocks.single() as GenUiBlock.Tabs
        assertEquals(24, tabs.tabs.single().children.size)

        // 3. Chart xLabels / doubleOrNullList / rangePoints > 200
        val xArr = buildJsonArray { repeat(260) { add(kotlinx.serialization.json.JsonPrimitive("x$it")) } }
        val yArr = buildJsonArray { repeat(260) { add(kotlinx.serialization.json.JsonPrimitive(it.toDouble())) } }
        val rangePts = buildJsonArray {
            repeat(260) { i ->
                add(buildJsonObject { put("label", "p$i"); put("low", 1.0); put("high", 2.0); put("now", 1.5) })
            }
        }
        val lineBoard = GenUiBlockParser.parseJson(
            """{"version":1,"blocks":[{"type":"chart","kind":"line","x":$xArr,"series":[{"name":"S","data":$yArr}]}]}""",
        )
        val lineChart = lineBoard.blocks.single() as GenUiBlock.Chart
        assertEquals(200, lineChart.xLabels.size)
        assertEquals(200, lineChart.series.single().data.size)

        val rangeBoard = GenUiBlockParser.parseJson(
            """{"version":1,"blocks":[{"type":"chart","kind":"range","points":$rangePts}]}""",
        )
        val rangeChart = rangeBoard.blocks.single() as GenUiBlock.Chart
        assertEquals(200, rangeChart.xLabels.size)
        assertEquals(200, rangeChart.series.single().low.size)

        val rangeArraysBoard = GenUiBlockParser.parseJson(
            """{"version":1,"blocks":[{"type":"chart","kind":"range","x":$xArr,"series":[{"name":"R","low":$yArr,"high":$yArr,"now":$yArr}]}]}""",
        )
        val rangeArraysChart = rangeArraysBoard.blocks.single() as GenUiBlock.Chart
        assertEquals(200, rangeArraysChart.series.single().low.size)

        // 4. RestGenUiBoardDataSource rejects > 1 MiB response
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val oversizedText = "x".repeat(1_200_000)
            server.enqueue(
                MockResponse()
                    .setResponseCode(200)
                    .setBody("""{"version":1,"blocks":[{"type":"text","text":"$oversizedText"}]}"""),
            )
            val vault = InMemoryCredentialVault().apply { saveSessionToken("m-cap", "tok") }
            val okHttp = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false).build()
            val validator = EndpointSecurityValidator()
            val restClient = HermesGatewayRestClient(
                okHttpClient = okHttp,
                credentialVault = vault,
                endpointSecurityValidator = validator,
                tokenRefreshCoordinator = TokenRefreshCoordinator(okHttp, vault, validator),
            )
            val ds = RestGenUiBoardDataSource(restClient)
            val httpTarget = GenUiGatewayTarget("m-cap", "http://127.0.0.1:${server.port}", allowPrivateCleartext = true)
            try {
                ds.getBoard(httpTarget, "7f3a09bc")
                fail("Expected > 1 MiB GenUI board response to be rejected")
            } catch (expected: GatewayNetworkException) {
                assertTrue(expected.message.orEmpty().isNotBlank())
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun gen03_clampsExtremeSliderBoundsToUiSafeRange() {
        val parsed = GenUiBlockParser.parseJson(
            """
            {
              "version": 1,
              "blocks": [
                {
                  "type": "form",
                  "id": "f1",
                  "fields": [
                    {
                      "id": "s1",
                      "label": "Extreme",
                      "kind": "slider",
                      "min": -1e308,
                      "max": 1e308,
                      "step": 1e308,
                      "value": 1e308
                    }
                  ]
                },
                {
                  "type": "calculator",
                  "inputs": [
                    {
                      "id": "c1",
                      "label": "Scale",
                      "min": -1e308,
                      "max": 1e308,
                      "step": 1e308,
                      "value": 0.0
                    }
                  ],
                  "outputs": [{"label": "Out", "formula": "c1 * 2"}]
                }
              ]
            }
            """.trimIndent(),
        )

        val form = parsed.blocks[0] as GenUiBlock.Form
        val sliderField = form.fields.single()
        assertTrue(sliderField.min >= -1e12 && sliderField.max <= 1e12)
        assertTrue((sliderField.max - sliderField.min) <= 1e12)
        assertTrue(sliderField.max > sliderField.min)
        assertTrue(sliderField.min.toFloat().isFinite() && sliderField.max.toFloat().isFinite())
        assertTrue(sliderField.initialNumber.toFloat().isFinite())

        val calc = parsed.blocks[1] as GenUiBlock.Calculator
        val calcInput = calc.inputs.single()
        assertTrue(calcInput.min >= -1e12 && calcInput.max <= 1e12)
        assertTrue((calcInput.max - calcInput.min) <= 1e12)
        assertTrue(calcInput.max > calcInput.min)
        assertTrue(calcInput.min.toFloat().isFinite() && calcInput.max.toFloat().isFinite())
        assertTrue(calcInput.initialValue.toFloat().isFinite())

        assertEquals(0.0, app.pixelmark.hylo.core.genui.ui.snapSliderValue(Double.NaN, 0.0, 100.0, 1.0), 1e-9)
        assertEquals(
            -1e12,
            app.pixelmark.hylo.core.genui.ui.snapSliderValue(Double.NEGATIVE_INFINITY, -1e12, 0.0, 1e10),
            1e-9,
        )
        assertEquals(
            0.0,
            app.pixelmark.hylo.core.genui.ui.snapSliderValue(Double.POSITIVE_INFINITY, -1e12, 0.0, 1e10),
            1e-9,
        )
    }

    @Test
    fun med08_refreshesTargetOnStateHolderFor_boundsHoldersLru_andPreservesRemoteTicksOnMultiChecklistRefresh() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repoScope = TestScope(dispatcher)
        val recordedPutTargets = mutableListOf<GenUiGatewayTarget>()
        val recordedPutPayloads = mutableListOf<JsonObject>()
        var serverBoardState = buildJsonObject {
            put("0", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(0)) })
            put("1", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(0)) })
        }
        val boardJson = """
            {
              "version": 1,
              "blocks": [
                {"type":"checklist","title":"First","items":["A1","A2"]},
                {"type":"checklist","title":"Second","items":["B1","B2"]}
              ]
            }
        """.trimIndent()
        val dataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?) =
                HyloJson.decodeFromString(GenUiBoardResponse.serializer(), boardJson)
            override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String) =
                GenUiBoardStatePayload(state = serverBoardState)
            override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject): GenUiAckResponse {
                recordedPutTargets += target
                recordedPutPayloads += state
                return GenUiAckResponse(ok = true)
            }
            override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) = GenUiVersionsResponse()
            override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?) = GenUiMarkdownResponse("")
        }

        val repo = GenUiBoardRepository(dataSource, repoScope, statePutDebounceMs = 10L)
        val targetA = GenUiGatewayTarget("m1", "https://a.example.com", allowPrivateCleartext = false, profile = "coder")
        val targetB = GenUiGatewayTarget("m1", "http://192.168.1.5:8642", allowPrivateCleartext = true, profile = "coder")

        val holder = repo.loadOrRefreshBoard(targetA, "7f3a09bc")
        val ready = holder.loadState.value as GenUiBoardLoadState.Ready
        val c1 = ready.board.blocks[0] as GenUiBlock.Checklist
        val c2 = ready.board.blocks[1] as GenUiBlock.Checklist

        // Remote server ticks item 1 on C2, then user force-refreshes with updated targetB
        serverBoardState = buildJsonObject {
            put("0", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(0)) })
            put("1", buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(0)); add(kotlinx.serialization.json.JsonPrimitive(1)) })
        }
        repo.loadOrRefreshBoard(targetB, "7f3a09bc", forceRefresh = true)
        assertEquals(setOf(0, 1), holder.currentChecklistTicks(c2))

        // Now user toggles C1 item 1 -> PUT must go to targetB AND preserve C2's refreshed [0, 1] in remoteStateMirror!
        holder.toggleChecklistItem(c1, 1)
        advanceTimeBy(20L)
        runCurrent()

        assertEquals(1, recordedPutTargets.size)
        assertEquals(targetB, recordedPutTargets.single())
        val savedC2 = recordedPutPayloads.single()["1"]!!.jsonArray.map { it.jsonPrimitive.content.toInt() }
        assertEquals(listOf(0, 1), savedC2)

        // LRU eviction: inserting > 64 distinct holders must evict earliest holder
        val firstId = "00000001"
        val firstHolder = repo.stateHolderFor(targetB, firstId)
        for (i in 2..80) {
            repo.stateHolderFor(targetB, "%08x".format(i))
        }
        val reFetchedFirst = repo.stateHolderFor(targetB, firstId)
        assertNotSame("Expected LRU eviction after exceeding holder cap", firstHolder, reFetchedFirst)
    }

    @Test
    fun med09_extremeDoubleSpanDoesNotProduceNaNInExtentOrScatterHitTest() {
        val extremeLine = GenUiBlock.Chart(
            kind = ChartKind.LINE,
            xLabels = listOf("Min", "Max"),
            series = listOf(ChartSeriesSpec(name = "Extreme", data = listOf(-1e308, 1e308))),
            path = "0",
        )
        val lineExtent = computeChartNumericExtent(extremeLine)!!
        assertTrue(lineExtent.first.isFinite() && lineExtent.second.isFinite())

        val extremeScatter = GenUiBlock.Chart(
            kind = ChartKind.SCATTER,
            series = listOf(
                ChartSeriesSpec(
                    name = "S",
                    scatterPoints = listOf(
                        ScatterPointSpec(x = -1e308, y = -1e308, label = "Lo"),
                        ScatterPointSpec(x = 1e308, y = 1e308, label = "Hi"),
                    ),
                ),
            ),
            path = "1",
        )
        val scatterExtent = computeChartNumericExtent(extremeScatter)!!
        assertEquals(
            1,
            resolveTappedBucket(
                chart = extremeScatter,
                tapOffset = Offset(190f, 10f),
                canvasSize = IntSize(200, 200),
                extent = scatterExtent,
            ),
        )
        assertEquals(
            0,
            resolveTappedBucket(
                chart = extremeScatter,
                tapOffset = Offset(10f, 190f),
                canvasSize = IntSize(200, 200),
                extent = scatterExtent,
            ),
        )
    }

    @Test
    fun med10_parseTilesSupportsUrlClickActionWithoutBreakingExplicitImageUrl() {
        val parsed = GenUiBlockParser.parseJson(
            """
            {
              "version": 1,
              "blocks": [
                {
                  "type": "tiles",
                  "items": [
                    {"title": "UrlOnly", "url": "https://docs.example.com/a"},
                    {"title": "BothHrefAndImage", "href": "https://href.example.com", "url": "https://fallback.example.com", "image": "https://img.example.com/pic.png"}
                  ]
                }
              ]
            }
            """.trimIndent(),
        )
        val tiles = parsed.blocks.single() as GenUiBlock.Tiles
        assertEquals("https://docs.example.com/a", tiles.items[0].url)
        assertNull(tiles.items[0].imageUrl)

        assertEquals("https://href.example.com/", tiles.items[1].url)
        assertEquals("https://img.example.com/pic.png", tiles.items[1].imageUrl)
        assertNotNull(tiles.items[0].url)
    }

    @Test
    fun boardFeedback_emitsIsRetryingOnUnavailableRetryAndHandlesSupersededRequests() = runTest {
        val firstRetryGate = CompletableDeferred<GenUiBoardResponse>()
        val secondRetryGate = CompletableDeferred<GenUiBoardResponse>()
        var attempt = 0
        val dataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?): GenUiBoardResponse {
                return when (++attempt) {
                    1 -> throw GatewayNetworkException(GatewayNetworkError.Timeout("Timed out"))
                    2 -> firstRetryGate.await()
                    else -> secondRetryGate.await()
                }
            }

            override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String) = GenUiBoardStatePayload()
            override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) = GenUiAckResponse(true)
            override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) = GenUiVersionsResponse()
            override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?) = GenUiMarkdownResponse("")
        }

        val repo = GenUiBoardRepository(dataSource, TestScope(StandardTestDispatcher(testScheduler)))
        val holder = repo.loadOrRefreshBoard(TARGET, "aa11bb22")
        val initialUnavailable = holder.loadState.value as GenUiBoardLoadState.Unavailable
        assertFalse(initialUnavailable.isRetrying)
        assertEquals("Request timed out. Check your connection and retry.", initialUnavailable.message)

        val firstRetryJob = launch { repo.loadOrRefreshBoard(TARGET, "aa11bb22", forceRefresh = true) }
        runCurrent()
        val retryingState = holder.loadState.value as GenUiBoardLoadState.Unavailable
        assertTrue("Expected isRetrying = true during active retry", retryingState.isRetrying)

        // Supersede with a second retry before the first completes.
        val secondRetryJob = launch { repo.loadOrRefreshBoard(TARGET, "aa11bb22", forceRefresh = true) }
        runCurrent()
        firstRetryGate.completeExceptionally(GatewayNetworkException(GatewayNetworkError.Unreachable("Offline")))
        firstRetryJob.join()
        val stillRetrying = holder.loadState.value as GenUiBoardLoadState.Unavailable
        assertTrue("Superseded retry failure must not clear active isRetrying", stillRetrying.isRetrying)

        secondRetryGate.complete(
            HyloJson.decodeFromString(
                GenUiBoardResponse.serializer(),
                """{"version":1,"blocks":[{"type":"text","text":"Recovered"}]}""",
            ),
        )
        secondRetryJob.join()
        val ready = holder.loadState.value as GenUiBoardLoadState.Ready
        assertFalse(ready.isRefreshing)
    }

    @Test
    fun boardFeedback_emitsIsRefreshingOnVersionSwitchAndResetsWhenRefreshFails() = runTest {
        val failGate = CompletableDeferred<GenUiBoardResponse>()
        val successGate = CompletableDeferred<GenUiBoardResponse>()
        var v1Calls = 0
        val dataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?): GenUiBoardResponse {
                if (version == 1) {
                    return if (++v1Calls == 1) failGate.await() else successGate.await()
                }
                return HyloJson.decodeFromString(
                    GenUiBoardResponse.serializer(),
                    """{"version":2,"blocks":[{"type":"heading","text":"Board v2"}]}""",
                )
            }

            override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String) = GenUiBoardStatePayload()
            override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) = GenUiAckResponse(true)
            override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) = GenUiVersionsResponse()
            override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?) = GenUiMarkdownResponse("")
        }

        val repo = GenUiBoardRepository(dataSource, TestScope(StandardTestDispatcher(testScheduler)))
        val holder = repo.loadOrRefreshBoard(TARGET, "cc33dd44")
        val initialReady = holder.loadState.value as GenUiBoardLoadState.Ready
        assertFalse(initialReady.isRefreshing)

        val failedSwitchJob = launch {
            repo.loadOrRefreshBoard(TARGET, "cc33dd44", forceRefresh = true, version = 1)
        }
        runCurrent()
        val refreshingState = holder.loadState.value as GenUiBoardLoadState.Ready
        assertTrue("Expected isRefreshing = true during version switch", refreshingState.isRefreshing)

        failGate.completeExceptionally(GatewayNetworkException(GatewayNetworkError.Timeout("Timed out")))
        failedSwitchJob.join()
        val preservedReady = holder.loadState.value as GenUiBoardLoadState.Ready
        assertFalse("Failed refresh must reset isRefreshing while preserving Ready board", preservedReady.isRefreshing)
        assertEquals(2, preservedReady.displayedVersion)

        val successSwitchJob = launch {
            repo.loadOrRefreshBoard(TARGET, "cc33dd44", forceRefresh = true, version = 1)
        }
        runCurrent()
        assertTrue((holder.loadState.value as GenUiBoardLoadState.Ready).isRefreshing)

        successGate.complete(
            HyloJson.decodeFromString(
                GenUiBoardResponse.serializer(),
                """{"version":1,"blocks":[{"type":"heading","text":"Board v1"}]}""",
            ),
        )
        successSwitchJob.join()
        val v1Ready = holder.loadState.value as GenUiBoardLoadState.Ready
        assertFalse(v1Ready.isRefreshing)
        assertEquals(1, v1Ready.displayedVersion)
    }

    @Test
    fun boardFeedback_mapsGatewayNetworkExceptionsAndEmptyBlocksToSpecificMessages() = runTest {
        val cases: List<Pair<Throwable, String>> = listOf(
            GatewayNetworkException(GatewayNetworkError.SessionExpired("Expired")) to
                "Session expired. Sign in again to view this board.",
            GatewayNetworkException(GatewayNetworkError.Timeout("Timed out")) to
                "Request timed out. Check your connection and retry.",
            GatewayNetworkException(GatewayNetworkError.Unreachable("No route")) to
                "Couldn't reach the gateway. Check your connection and retry.",
            GatewayNetworkException(GatewayNetworkError.DnsFailure("gw.local", "DNS failed")) to
                "Couldn't reach the gateway. Check your connection and retry.",
            GatewayNetworkException(GatewayNetworkError.HttpStatus(404, "Not found")) to
                "Board not found.",
            GatewayNetworkException(GatewayNetworkError.HttpStatus(503, "Service unavailable")) to
                "Gateway error (503). Retry in a moment.",
            RuntimeException("unexpected") to
                "Couldn't load board. Retry in a moment.",
        )

        cases.forEachIndexed { idx, (error, expectedMessage) ->
            val dataSource = object : GenUiBoardDataSource {
                override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?): GenUiBoardResponse {
                    throw error
                }
                override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String) = GenUiBoardStatePayload()
                override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) = GenUiAckResponse(true)
                override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) = GenUiVersionsResponse()
                override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?) = GenUiMarkdownResponse("")
            }
            val repo = GenUiBoardRepository(dataSource, TestScope(StandardTestDispatcher(testScheduler)))
            val unavailable = repo.loadOrRefreshBoard(TARGET, "e000000$idx").loadState.value as GenUiBoardLoadState.Unavailable
            assertEquals(expectedMessage, unavailable.message)
            assertFalse(unavailable.isRetrying)
        }

        // Empty supported blocks with no markdown fallback explains no supported content.
        val emptyDataSource = object : GenUiBoardDataSource {
            override suspend fun getBoard(target: GenUiGatewayTarget, blockId: String, version: Int?) =
                HyloJson.decodeFromString(GenUiBoardResponse.serializer(), """{"version":1,"blocks":[]}""")
            override suspend fun getBoardState(target: GenUiGatewayTarget, blockId: String) = GenUiBoardStatePayload()
            override suspend fun putBoardState(target: GenUiGatewayTarget, blockId: String, state: JsonObject) = GenUiAckResponse(true)
            override suspend fun getBoardVersions(target: GenUiGatewayTarget, blockId: String) = GenUiVersionsResponse()
            override suspend fun getBoardMarkdown(target: GenUiGatewayTarget, blockId: String, version: Int?) = GenUiMarkdownResponse("")
        }
        val emptyRepo = GenUiBoardRepository(emptyDataSource, TestScope(StandardTestDispatcher(testScheduler)))
        val emptyUnavailable = emptyRepo.loadOrRefreshBoard(TARGET, "e0000099").loadState.value as GenUiBoardLoadState.Unavailable
        assertEquals("This board has no supported content.", emptyUnavailable.message)
    }

    private companion object {
        val TARGET = GenUiGatewayTarget(
            machineId = "m1",
            baseUrl = "https://gateway.example.com",
            allowPrivateCleartext = false,
            profile = "coder",
        )
    }
}
