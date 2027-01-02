package app.pixelmark.hylo.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class MinimapMarkerCacheTest {

    private fun buildHistoricalTimeline(turnCount: Int): List<TimelineItem> = buildList(turnCount) {
        for (i in 1..turnCount) {
            if (i % 2 == 1) {
                add(
                    TimelineItem.UserMessage(
                        itemKey = "u_$i",
                        text = "Prompt $i   with\textra   whitespace\nand a second line that should be ignored",
                    ),
                )
            } else {
                add(
                    TimelineItem.AssistantTurn(
                        itemKey = "a_$i",
                        turnId = "t_$i",
                        parts = if (i == 2) {
                            listOf(
                                AssistantTurnPart.ToolGroup(
                                    partId = "tg_$i",
                                    tools = listOf(ToolCallItem(id = "tool_$i", name = "shell")),
                                ),
                            )
                        } else {
                            listOf(
                                AssistantTurnPart.ProseSegment(
                                    partId = "p_$i",
                                    segmentIndex = 0,
                                    rawText = "Answer $i   with\tmulti   spaces and a long sentence that truncates cleanly",
                                    isSealed = true,
                                ),
                            )
                        },
                    ),
                )
            }
        }
    }

    private fun streamingTurn(
        text: String,
        key: String = "a_live",
        isStreaming: Boolean = true,
    ): TimelineItem.AssistantTurn = TimelineItem.AssistantTurn(
        itemKey = key,
        turnId = "turn_live",
        isTurnStreaming = isStreaming,
        parts = listOf(
            AssistantTurnPart.ProseSegment(
                partId = "live_p_0",
                segmentIndex = 0,
                rawText = text,
                isSealed = !isStreaming,
            ),
        ),
    )

    @Test
    fun resolve_matchesBuildMinimapMarkersAcrossAllScenarios() {
        val cache = MinimapMarkerCache()

        // 1) Short thread (< MINIMAP_MIN_TURNS)
        val shortTimeline = buildHistoricalTimeline(MINIMAP_MIN_TURNS - 1)
        assertEquals(buildMinimapMarkers(shortTimeline), cache.resolve(shortTimeline))
        assertTrue(cache.resolve(shortTimeline).isEmpty())
        assertEquals(0, cache.cachedEntryCountForTesting())

        // 2) 10+ turns with compaction divider, header offset, and starred message
        val baseTimeline = buildList {
            addAll(buildHistoricalTimeline(6))
            add(TimelineItem.CompactionDivider(itemKey = "cmp_1", compactedMessages = 3))
            addAll(
                buildHistoricalTimeline(6).map { item ->
                    when (item) {
                        is TimelineItem.UserMessage -> item.copy(itemKey = "late_${item.itemKey}")
                        is TimelineItem.AssistantTurn -> item.copy(itemKey = "late_${item.itemKey}")
                        is TimelineItem.CompactionDivider -> item
                    }
                },
            )
        }
        val msgIds = computeTimelineMessageIds(baseTimeline)
        val starredId = msgIds["a_4"]!!

        val initial = cache.resolve(
            timeline = baseTimeline,
            headerOffset = 1,
            starredMessageIds = setOf(starredId),
            messageIdsByItemKey = msgIds,
        )
        assertEquals(
            buildMinimapMarkers(
                timeline = baseTimeline,
                headerOffset = 1,
                starredMessageIds = setOf(starredId),
                messageIdsByItemKey = msgIds,
            ),
            initial,
        )

        // 3) Header offset change updates listIndex accurately
        val shifted = cache.resolve(
            timeline = baseTimeline,
            headerOffset = 3,
            starredMessageIds = setOf(starredId),
            messageIdsByItemKey = msgIds,
        )
        assertEquals(
            buildMinimapMarkers(
                timeline = baseTimeline,
                headerOffset = 3,
                starredMessageIds = setOf(starredId),
                messageIdsByItemKey = msgIds,
            ),
            shifted,
        )
        assertNotSame(initial, shifted)

        // 4) Star toggle updates isStarred accurately
        val unstarred = cache.resolve(
            timeline = baseTimeline,
            headerOffset = 3,
            starredMessageIds = emptySet(),
            messageIdsByItemKey = msgIds,
        )
        assertEquals(
            buildMinimapMarkers(
                timeline = baseTimeline,
                headerOffset = 3,
                starredMessageIds = emptySet(),
                messageIdsByItemKey = msgIds,
            ),
            unstarred,
        )
        assertNotSame(shifted, unstarred)

        // 5) Prepended older transcript page updates indices, fractions, and turn numbers
        val prepended = listOf(
            TimelineItem.UserMessage(itemKey = "old_u_1", text = "Older user prompt"),
            TimelineItem.AssistantTurn(
                itemKey = "old_a_2",
                turnId = "old_t_2",
                parts = listOf(
                    AssistantTurnPart.ProseSegment(
                        partId = "old_p_2",
                        segmentIndex = 0,
                        rawText = "Older assistant reply",
                        isSealed = true,
                    ),
                ),
            ),
        ) + baseTimeline
        val prependedIds = computeTimelineMessageIds(prepended)
        val prependedMarkers = cache.resolve(
            timeline = prepended,
            headerOffset = 1,
            starredMessageIds = setOf(starredId),
            messageIdsByItemKey = prependedIds,
        )
        assertEquals(
            buildMinimapMarkers(
                timeline = prepended,
                headerOffset = 1,
                starredMessageIds = setOf(starredId),
                messageIdsByItemKey = prependedIds,
            ),
            prependedMarkers,
        )

        // 6) Streaming updates on trailing turn
        val streaming1 = prepended + streamingTurn("Streaming token one")
        val streaming1Ids = computeTimelineMessageIds(streaming1)
        assertEquals(
            buildMinimapMarkers(streaming1, headerOffset = 1, starredMessageIds = emptySet(), messageIdsByItemKey = streaming1Ids),
            cache.resolve(streaming1, headerOffset = 1, starredMessageIds = emptySet(), messageIdsByItemKey = streaming1Ids),
        )
    }

    @Test
    fun streamingDeltas_computePreviewLabelOncePerHistoricalTurnAndReuseListWhenUnchanged() {
        val labelCalls = AtomicInteger(0)
        val cache = MinimapMarkerCache { item ->
            labelCalls.incrementAndGet()
            buildMinimapPreviewLabel(item)
        }

        val history = buildHistoricalTimeline(20)
        val initialText = "Streaming response that already exceeds twenty eight characters"
        val timeline0 = history + streamingTurn(initialText)
        val ids0 = computeTimelineMessageIds(timeline0)

        val markers0 = cache.resolve(
            timeline = timeline0,
            headerOffset = 1,
            starredMessageIds = emptySet(),
            messageIdsByItemKey = ids0,
        )
        assertEquals(21, markers0.size)
        assertEquals(21, labelCalls.get())

        // Exact same inputs return exact same list reference with 0 preview computations.
        val sameRef = cache.resolve(
            timeline = timeline0,
            headerOffset = 1,
            starredMessageIds = emptySet(),
            messageIdsByItemKey = ids0,
        )
        assertSame(markers0, sameRef)
        assertEquals(21, labelCalls.get())

        // 25 streaming token deltas past 28 chars:
        // - Only the 1 mutated streaming turn calls buildMinimapPreviewLabel per delta
        // - All 20 historical turns incur 0 calls
        // - Because the truncated previewLabel is unchanged, the exact same List<MinimapMarker> reference is returned
        var accumulated = initialText
        for (delta in 1..25) {
            accumulated += " token_$delta"
            val nextTimeline = history + streamingTurn(accumulated)
            val nextIds = computeTimelineMessageIds(nextTimeline)

            val before = labelCalls.get()
            val resolved = cache.resolve(
                timeline = nextTimeline,
                headerOffset = 1,
                starredMessageIds = emptySet(),
                messageIdsByItemKey = nextIds,
            )
            val deltaCalls = labelCalls.get() - before

            assertEquals("Only the single streaming turn should compute a preview on delta $delta", 1, deltaCalls)
            assertSame("Expected unchanged marker list reference on delta $delta", markers0, resolved)
            assertEquals(
                buildMinimapMarkers(nextTimeline, headerOffset = 1, starredMessageIds = emptySet(), messageIdsByItemKey = nextIds),
                resolved,
            )
        }

        assertEquals(21 + 25, labelCalls.get())
    }

    @Test
    fun evictionAndClear_boundCacheToActiveTimeline() {
        val labelCalls = AtomicInteger(0)
        val cache = MinimapMarkerCache { item ->
            labelCalls.incrementAndGet()
            buildMinimapPreviewLabel(item)
        }

        val fullTimeline = buildHistoricalTimeline(14)
        cache.resolve(fullTimeline)
        assertEquals(14, cache.cachedEntryCountForTesting())
        assertEquals(14, labelCalls.get())

        // Drop the last 2 turns -> cache evicts removed keys immediately with 0 recomputations.
        val trimmedTimeline = fullTimeline.dropLast(2)
        val trimmedMarkers = cache.resolve(trimmedTimeline)
        assertEquals(buildMinimapMarkers(trimmedTimeline), trimmedMarkers)
        assertEquals(12, cache.cachedEntryCountForTesting())
        assertEquals(14, labelCalls.get())

        // Dropping below MINIMAP_MIN_TURNS evicts cache entries and returns emptyList.
        val shortTimeline = fullTimeline.take(5)
        assertTrue(cache.resolve(shortTimeline).isEmpty())
        assertEquals(0, cache.cachedEntryCountForTesting())

        // Re-populating and clearing resets cache state completely.
        cache.resolve(trimmedTimeline)
        assertEquals(12, cache.cachedEntryCountForTesting())
        cache.clear()
        assertEquals(0, cache.cachedEntryCountForTesting())
    }

    @Test
    fun benchmark_50TurnThreadWith200StreamingTokens_minimapCacheAndGatedCopyableText() {
        val history = buildHistoricalTimeline(49)
        val deltaTimelines = ArrayList<List<TimelineItem>>(200)
        val deltaIds = ArrayList<Map<String, String>>(200)
        val idCache = TimelineMessageIdCache()
        val sb = StringBuilder("Detailed streaming response with enough words to exceed the minimap preview limit.")
        for (token in 1..200) {
            if (token % 25 == 1) {
                sb.append("\n\nParagraph ").append(token / 25 + 2).append(':')
            }
            sb.append(" tok").append(token)
            val timeline = history + streamingTurn(sb.toString(), isStreaming = true)
            deltaTimelines.add(timeline)
            deltaIds.add(idCache.resolve(timeline))
        }

        // Verify exact work / allocation counts for minimap preview labels and marker allocations.
        val baselineLabelCalls = 200 * 50
        val baselineMarkerAllocations = 200 * 50
        val cachedLabelCalls = AtomicInteger(0)
        val countingCache = MinimapMarkerCache { item ->
            cachedLabelCalls.incrementAndGet()
            buildMinimapPreviewLabel(item)
        }
        var lastResolved: List<MinimapMarker> = emptyList()
        var distinctListAllocations = 0
        var prevList: List<MinimapMarker>? = null
        for (i in deltaTimelines.indices) {
            lastResolved = countingCache.resolve(
                timeline = deltaTimelines[i],
                headerOffset = 1,
                starredMessageIds = emptySet(),
                messageIdsByItemKey = deltaIds[i],
            )
            if (lastResolved !== prevList) {
                distinctListAllocations++
                prevList = lastResolved
            }
        }
        assertEquals(
            buildMinimapMarkers(deltaTimelines.last(), headerOffset = 1, starredMessageIds = emptySet(), messageIdsByItemKey = deltaIds.last()),
            lastResolved,
        )
        assertEquals(10_000, baselineLabelCalls)
        assertEquals(49 + 200, cachedLabelCalls.get())
        assertEquals(1, distinctListAllocations)

        // Verify copyableText joins during streaming: 200 joins baseline vs 0 joins gated.
        var baselineCopyableCharsAllocated = 0L
        var gatedCopyableCharsAllocated = 0L
        var gatedJoinCount = 0
        for (timeline in deltaTimelines) {
            val turn = timeline.last() as TimelineItem.AssistantTurn
            val prose = turn.parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
            val baselineCopy = prose.joinToString("\n\n") { it.rawText.trim() }.trim()
            baselineCopyableCharsAllocated += baselineCopy.length
            val gatedCopy = buildAssistantCopyableText(
                isTurnStreaming = turn.isTurnStreaming,
                proseSegments = prose,
            )
            if (gatedCopy.isNotEmpty()) {
                gatedJoinCount++
                gatedCopyableCharsAllocated += gatedCopy.length
            }
        }
        assertEquals(0, gatedJoinCount)
        assertEquals(0L, gatedCopyableCharsAllocated)
        assertTrue(baselineCopyableCharsAllocated > 0L)

        // Warm up JIT for both minimap and copyableText paths.
        repeat(5) {
            val warmupCache = MinimapMarkerCache()
            for (i in deltaTimelines.indices) {
                buildMinimapMarkers(deltaTimelines[i], headerOffset = 1, starredMessageIds = emptySet(), messageIdsByItemKey = deltaIds[i])
                warmupCache.resolve(deltaTimelines[i], headerOffset = 1, starredMessageIds = emptySet(), messageIdsByItemKey = deltaIds[i])
            }
            for (timeline in deltaTimelines) {
                val turn = timeline.last() as TimelineItem.AssistantTurn
                val prose = turn.parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
                prose.joinToString("\n\n") { it.rawText.trim() }.trim()
                buildAssistantCopyableText(turn.isTurnStreaming, prose)
            }
        }

        val runs = 7
        val baselineMinimapSamples = LongArray(runs)
        val cachedMinimapSamples = LongArray(runs)
        val baselineCopySamples = LongArray(runs)
        val gatedCopySamples = LongArray(runs)

        for (run in 0 until runs) {
            val bStart = System.nanoTime()
            var bLast: List<MinimapMarker> = emptyList()
            for (i in deltaTimelines.indices) {
                bLast = buildMinimapMarkers(deltaTimelines[i], headerOffset = 1, starredMessageIds = emptySet(), messageIdsByItemKey = deltaIds[i])
            }
            baselineMinimapSamples[run] = System.nanoTime() - bStart

            val cache = MinimapMarkerCache()
            val cStart = System.nanoTime()
            var cLast: List<MinimapMarker> = emptyList()
            for (i in deltaTimelines.indices) {
                cLast = cache.resolve(deltaTimelines[i], headerOffset = 1, starredMessageIds = emptySet(), messageIdsByItemKey = deltaIds[i])
            }
            cachedMinimapSamples[run] = System.nanoTime() - cStart
            assertEquals(bLast, cLast)

            val cbStart = System.nanoTime()
            var cbSink = 0
            for (timeline in deltaTimelines) {
                val turn = timeline.last() as TimelineItem.AssistantTurn
                val prose = turn.parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
                cbSink += prose.joinToString("\n\n") { it.rawText.trim() }.trim().length
            }
            baselineCopySamples[run] = System.nanoTime() - cbStart

            val cgStart = System.nanoTime()
            var cgSink = 0
            for (timeline in deltaTimelines) {
                val turn = timeline.last() as TimelineItem.AssistantTurn
                val prose = turn.parts.filterIsInstance<AssistantTurnPart.ProseSegment>()
                cgSink += buildAssistantCopyableText(turn.isTurnStreaming, prose).length
            }
            gatedCopySamples[run] = System.nanoTime() - cgStart
            assertTrue(cbSink > 0 && cgSink == 0)
        }

        baselineMinimapSamples.sort()
        cachedMinimapSamples.sort()
        baselineCopySamples.sort()
        gatedCopySamples.sort()

        val baselineMinimapNs = baselineMinimapSamples[runs / 2]
        val cachedMinimapNs = cachedMinimapSamples[runs / 2]
        val minimapSpeedup = baselineMinimapNs.toDouble() / cachedMinimapNs.coerceAtLeast(1L).toDouble()

        val baselineCopyNs = baselineCopySamples[runs / 2]
        val gatedCopyNs = gatedCopySamples[runs / 2]
        val copySpeedup = baselineCopyNs.toDouble() / gatedCopyNs.coerceAtLeast(1L).toDouble()

        println(
            "MinimapMarkerCache benchmark (50 turns x 200 streaming tokens, median of $runs): " +
                "baseline=${"%.2f".format(baselineMinimapNs / 1_000_000.0)}ms ($baselineLabelCalls preview labels, $baselineMarkerAllocations marker allocs), " +
                "cached=${"%.2f".format(cachedMinimapNs / 1_000_000.0)}ms (${cachedLabelCalls.get()} preview labels, $distinctListAllocations list alloc), " +
                "speedup=${"%.1f".format(minimapSpeedup)}x",
        )
        println(
            "AssistantCopyableText benchmark (200 streaming tokens, median of $runs): " +
                "baseline=${"%.3f".format(baselineCopyNs / 1_000_000.0)}ms (${baselineCopyableCharsAllocated} chars joined), " +
                "gated=${"%.3f".format(gatedCopyNs / 1_000_000.0)}ms (${gatedCopyableCharsAllocated} chars joined), " +
                "speedup=${"%.1f".format(copySpeedup)}x",
        )

        assertTrue(
            "Expected MinimapMarkerCache median (${cachedMinimapNs}ns) to be faster than baseline (${baselineMinimapNs}ns)",
            cachedMinimapNs < baselineMinimapNs,
        )
        assertTrue(
            "Expected gated copyableText median (${gatedCopyNs}ns) to be faster than baseline (${baselineCopyNs}ns)",
            gatedCopyNs < baselineCopyNs,
        )
    }
}
