package app.pixelmark.hylo.ui.chat

import app.pixelmark.hylo.core.genui.parser.GenUiDirectiveParser
import app.pixelmark.hylo.core.genui.state.LivingBoardOccurrence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class TimelineBoardOccurrenceCacheTest {

    private fun blockIdHex(index: Int): String = "%08x".format(0x1000_0000 + index)

    private fun buildBoardTimeline(turnCount: Int): List<TimelineItem> = buildList(turnCount * 2) {
        for (i in 0 until turnCount) {
            add(
                TimelineItem.UserMessage(
                    itemKey = "u_$i",
                    text = "Show me live board #$i and summarize status.",
                ),
            )
            val boardId = blockIdHex(i)
            val parts = buildList<AssistantTurnPart> {
                add(
                    AssistantTurnPart.ProseSegment(
                        partId = "p_${i}_0",
                        segmentIndex = 0,
                        rawText = buildString {
                            appendLine("Here is board #$i:")
                            appendLine("::blocks{id=\"$boardId\"}")
                            if (i % 5 == 0) {
                                appendLine("```markdown")
                                appendLine("::blocks{id=\"ffffffff\"}")
                                appendLine("```")
                            }
                            append("Summary text for turn $i.")
                        },
                        isSealed = true,
                    ),
                )
                if (i % 4 == 0) {
                    add(
                        AssistantTurnPart.ToolGroup(
                            partId = "tg_$i",
                            tools = listOf(ToolCallItem(id = "tool_$i", name = "render_board")),
                        ),
                    )
                }
                if (i % 10 == 0) {
                    add(
                        AssistantTurnPart.PluginBoard(
                            partId = "pb_$i",
                            blockId = blockIdHex(10_000 + i),
                        ),
                    )
                }
            }
            add(
                TimelineItem.AssistantTurn(
                    itemKey = "a_$i",
                    turnId = "turn_$i",
                    isTurnStreaming = false,
                    parts = parts,
                ),
            )
        }
    }

    private fun streamingTurn(
        text: String,
        isTurnStreaming: Boolean = true,
        isSealed: Boolean = false,
        key: String = "turn_live_1",
    ): TimelineItem.AssistantTurn = TimelineItem.AssistantTurn(
        itemKey = key,
        turnId = "live_1",
        isTurnStreaming = isTurnStreaming,
        parts = listOf(
            AssistantTurnPart.ProseSegment(
                partId = "live_p_0",
                segmentIndex = 0,
                rawText = text,
                isSealed = isSealed,
            ),
        ),
    )

    private fun countDirectiveParsesInTimeline(timeline: List<TimelineItem>): Int {
        var parses = 0
        for (item in timeline) {
            if (item is TimelineItem.AssistantTurn) {
                for (part in item.parts) {
                    if (part is AssistantTurnPart.ProseSegment &&
                        part.rawText.contains(GenUiDirectiveParser.DIRECTIVE_PREFIX)
                    ) {
                        parses++
                    }
                }
            }
        }
        return parses
    }

    @Test
    fun incrementalStreamingUpdates_matchCollectBoardOccurrencesAndExtractOnlyMutatedTurn() {
        val extractCalls = AtomicInteger(0)
        val cache = TimelineBoardOccurrenceCache { turn ->
            extractCalls.incrementAndGet()
            extractAssistantTurnBoardOccurrences(turn)
        }

        val history = buildBoardTimeline(50)
        var currentTurn = streamingTurn("Starting live board...\n::blocks{id=\"cafe0001\"}\n")
        var timeline = history + currentTurn

        val initialOccurrences = cache.resolve(timeline)
        assertEquals(collectBoardOccurrences(timeline), initialOccurrences)
        assertEquals(collectBoardOccurrenceKeys(timeline), cache.resolveKeys(timeline))
        assertEquals(51, extractCalls.get())

        // Resolving the exact same timeline reference incurs zero work and returns the same list.
        val sameRef = cache.resolve(timeline)
        assertSame(initialOccurrences, sameRef)
        assertEquals(51, extractCalls.get())

        // Simulate 20 streaming token deltas mutating only the active streaming turn.
        var accumulated = "Starting live board...\n::blocks{id=\"cafe0001\"}\n"
        for (delta in 1..20) {
            accumulated += " token$delta"
            currentTurn = streamingTurn(accumulated, isTurnStreaming = true, isSealed = false)
            timeline = history + currentTurn

            val beforeCalls = extractCalls.get()
            val resolved = cache.resolve(timeline)
            val deltaCalls = extractCalls.get() - beforeCalls

            assertEquals("Expected only the single mutated turn to be extracted on delta $delta", 1, deltaCalls)
            assertEquals(collectBoardOccurrences(timeline), resolved)
        }
        assertEquals(51 + 20, extractCalls.get())

        // Transitioning from streaming (isTurnStreaming = true, isSealed = false) to sealed
        // creates a new immutable AssistantTurn instance, so the cache misses and reparses with
        // the final streaming flag.
        val trailingIncomplete = accumulated + "\n::blocks{id=\"cafe0002\""
        val streamingIncompleteTurn = streamingTurn(
            text = trailingIncomplete,
            isTurnStreaming = true,
            isSealed = false,
        )
        val streamingTimeline = history + streamingIncompleteTurn
        assertEquals(collectBoardOccurrences(streamingTimeline), cache.resolve(streamingTimeline))

        val sealedTurn = streamingIncompleteTurn.copy(
            isTurnStreaming = false,
            parts = streamingIncompleteTurn.parts.map { part ->
                if (part is AssistantTurnPart.ProseSegment) part.copy(isSealed = true) else part
            },
        )
        val sealedTimeline = history + sealedTurn
        val beforeSealCalls = extractCalls.get()
        val sealedOccurrences = cache.resolve(sealedTimeline)
        assertEquals(1, extractCalls.get() - beforeSealCalls)
        assertEquals(collectBoardOccurrences(sealedTimeline), sealedOccurrences)
    }

    @Test
    fun prependingOlderPages_preservesTranscriptOrderAndReusesNewerTurns() {
        val extractCalls = AtomicInteger(0)
        val cache = TimelineBoardOccurrenceCache { turn ->
            extractCalls.incrementAndGet()
            extractAssistantTurnBoardOccurrences(turn)
        }

        val recentUser = TimelineItem.UserMessage(itemKey = "u_recent", text = "Update board")
        val recentTurn1 = TimelineItem.AssistantTurn(
            itemKey = "a_recent_1",
            turnId = "t_recent_1",
            parts = listOf(
                AssistantTurnPart.ProseSegment(
                    partId = "p_rec_1",
                    segmentIndex = 0,
                    rawText = "Updated:\n::blocks{id=\"aaaa1111\"}",
                    isSealed = true,
                ),
            ),
        )
        val recentTurn2 = TimelineItem.AssistantTurn(
            itemKey = "a_recent_2",
            turnId = "t_recent_2",
            parts = listOf(
                AssistantTurnPart.PluginBoard(
                    partId = "pb_rec_2",
                    blockId = "bbbb2222",
                ),
            ),
        )
        val recentPage = listOf(recentUser, recentTurn1, recentTurn2)

        val recentOccurrences = cache.resolve(recentPage)
        assertEquals(collectBoardOccurrences(recentPage), recentOccurrences)
        assertEquals(2, extractCalls.get())

        // Prepend an older transcript page referencing the same blockId ("aaaa1111") earlier in history.
        val olderTurn = TimelineItem.AssistantTurn(
            itemKey = "a_older_1",
            turnId = "t_older_1",
            parts = listOf(
                AssistantTurnPart.ProseSegment(
                    partId = "p_old_1",
                    segmentIndex = 0,
                    rawText = "Original:\n::blocks{id=\"aaaa1111\"}",
                    isSealed = true,
                ),
            ),
        )
        val combinedTimeline = listOf(olderTurn) + recentPage

        val beforePrependCalls = extractCalls.get()
        val combinedOccurrences = cache.resolve(combinedTimeline)
        val prependCalls = extractCalls.get() - beforePrependCalls

        // Only the 1 newly prepended AssistantTurn is extracted; the 2 newer turns hit the cache.
        assertEquals(1, prependCalls)
        assertEquals(collectBoardOccurrences(combinedTimeline), combinedOccurrences)
        assertEquals(
            listOf(
                "p_old_1_seg_1_aaaa1111",
                "p_rec_1_seg_1_aaaa1111",
                "pb_rec_2_plugin_bbbb2222",
            ),
            combinedOccurrences.map { it.occurrenceKey },
        )
    }

    @Test
    fun evictionAndClear_boundCacheMemoryAndCacheEmptyBoardTurns() {
        val extractCalls = AtomicInteger(0)
        val cache = TimelineBoardOccurrenceCache { turn ->
            extractCalls.incrementAndGet()
            extractAssistantTurnBoardOccurrences(turn)
        }

        val divider = TimelineItem.CompactionDivider(itemKey = "cmp_1", compactedMessages = 3)
        val user = TimelineItem.UserMessage(itemKey = "u_1", text = "Hello")
        val fencedOnlyTurn = TimelineItem.AssistantTurn(
            itemKey = "a_fenced",
            turnId = "t_fenced",
            parts = listOf(
                AssistantTurnPart.ProseSegment(
                    partId = "p_fenced",
                    segmentIndex = 0,
                    rawText = "```md\n::blocks{id=\"12345678\"}\n```",
                    isSealed = true,
                ),
            ),
        )
        val boardTurn = TimelineItem.AssistantTurn(
            itemKey = "a_board",
            turnId = "t_board",
            parts = listOf(
                AssistantTurnPart.ProseSegment(
                    partId = "p_board",
                    segmentIndex = 0,
                    rawText = "::blocks{id=\"87654321\"}",
                    isSealed = true,
                ),
            ),
        )

        val timeline1 = listOf(divider, user, fencedOnlyTurn, boardTurn)
        val occ1 = cache.resolve(timeline1)
        assertEquals(collectBoardOccurrences(timeline1), occ1)
        assertEquals(1, occ1.size)
        // Both AssistantTurns (including the 0-board fenced turn) are cached; divider & user are skipped.
        assertEquals(2, cache.cachedEntryCountForTesting())
        assertEquals(2, extractCalls.get())

        // Removing boardTurn evicts it immediately and keeps fencedOnlyTurn cached with 0 extractions.
        val timeline2 = listOf(divider, user, fencedOnlyTurn)
        val occ2 = cache.resolve(timeline2)
        assertEquals(collectBoardOccurrences(timeline2), occ2)
        assertTrue(occ2.isEmpty())
        assertEquals(1, cache.cachedEntryCountForTesting())
        assertEquals(2, extractCalls.get())

        // Clearing empties the cache so the next resolve re-extracts.
        cache.clear()
        assertEquals(0, cache.cachedEntryCountForTesting())
        val occAfterClear = cache.resolve(timeline2)
        assertEquals(collectBoardOccurrences(timeline2), occAfterClear)
        assertEquals(1, cache.cachedEntryCountForTesting())
        assertEquals(3, extractCalls.get())
    }

    @Test
    fun benchmark_100TurnTimelineWithBoardDirectives_across200DraftUpdatesAndStreamingDeltas() {
        val history = buildBoardTimeline(100)
        val streamingTimelines = ArrayList<List<TimelineItem>>(200)
        val sb = StringBuilder("Streaming status:\n::blocks{id=\"beef0001\"}\n")
        for (delta in 1..200) {
            sb.append(" chunk_").append(delta)
            streamingTimelines.add(history + streamingTurn(sb.toString()))
        }
        val staticDraftTimeline = streamingTimelines.last()

        // 1) Measure exact directive parse counts across 200 draft updates + 200 streaming deltas.
        var baselineDraftParses = 0
        repeat(200) {
            baselineDraftParses += countDirectiveParsesInTimeline(staticDraftTimeline)
        }
        var baselineStreamingParses = 0
        for (timeline in streamingTimelines) {
            baselineStreamingParses += countDirectiveParsesInTimeline(timeline)
        }
        val totalBaselineParses = baselineDraftParses + baselineStreamingParses

        var cachedParses = 0
        val countingCache = TimelineBoardOccurrenceCache { turn ->
            for (part in turn.parts) {
                if (part is AssistantTurnPart.ProseSegment &&
                    part.rawText.contains(GenUiDirectiveParser.DIRECTIVE_PREFIX)
                ) {
                    cachedParses++
                }
            }
            extractAssistantTurnBoardOccurrences(turn)
        }
        var lastResolved: List<LivingBoardOccurrence> = emptyList()
        for (timeline in streamingTimelines) {
            lastResolved = countingCache.resolve(timeline)
        }
        val parsesAfterStreaming = cachedParses
        // 200 draft updates keep the exact same timeline reference -> 0 parses.
        repeat(200) {
            lastResolved = countingCache.resolve(staticDraftTimeline)
        }
        val cachedDraftParses = cachedParses - parsesAfterStreaming

        assertEquals(collectBoardOccurrences(staticDraftTimeline), lastResolved)
        assertEquals(20_200, baselineDraftParses)
        assertEquals(20_200, baselineStreamingParses)
        assertEquals(40_400, totalBaselineParses)
        assertEquals(0, cachedDraftParses)
        assertEquals(300, cachedParses)

        // 2) Warm up JIT for both paths before wall-clock timing.
        repeat(3) {
            val warmupCache = TimelineBoardOccurrenceCache()
            for (timeline in streamingTimelines) {
                collectBoardOccurrences(timeline)
                warmupCache.resolve(timeline)
            }
            repeat(200) {
                collectBoardOccurrences(staticDraftTimeline)
                warmupCache.resolve(staticDraftTimeline)
            }
        }

        val runs = 5
        val baselineSamples = LongArray(runs)
        val cachedSamples = LongArray(runs)
        for (run in 0 until runs) {
            val bStart = System.nanoTime()
            var baselineLast: List<LivingBoardOccurrence> = emptyList()
            for (timeline in streamingTimelines) {
                baselineLast = collectBoardOccurrences(timeline)
            }
            repeat(200) {
                baselineLast = collectBoardOccurrences(staticDraftTimeline)
            }
            baselineSamples[run] = System.nanoTime() - bStart

            val cache = TimelineBoardOccurrenceCache()
            val cStart = System.nanoTime()
            var cachedLast: List<LivingBoardOccurrence> = emptyList()
            for (timeline in streamingTimelines) {
                cachedLast = cache.resolve(timeline)
            }
            repeat(200) {
                cachedLast = cache.resolve(staticDraftTimeline)
            }
            cachedSamples[run] = System.nanoTime() - cStart

            assertEquals(baselineLast, cachedLast)
        }

        baselineSamples.sort()
        cachedSamples.sort()
        val baselineMedianNs = baselineSamples[runs / 2]
        val cachedMedianNs = cachedSamples[runs / 2]
        val baselineMs = baselineMedianNs / 1_000_000.0
        val cachedMs = cachedMedianNs / 1_000_000.0
        val speedup = baselineMedianNs.toDouble() / cachedMedianNs.coerceAtLeast(1L).toDouble()
        println(
            "TimelineBoardOccurrenceCache benchmark (100 turns, 200 streaming deltas + 200 draft updates, median of $runs): " +
                "baseline=${"%.2f".format(baselineMs)}ms ($totalBaselineParses parses), " +
                "cached=${"%.2f".format(cachedMs)}ms ($cachedParses parses, $cachedDraftParses draft parses), " +
                "speedup=${"%.1f".format(speedup)}x",
        )

        assertTrue(
            "Expected cached median (${"%.2f".format(cachedMs)}ms) to be faster than " +
                "baseline median (${"%.2f".format(baselineMs)}ms)",
            cachedMedianNs < baselineMedianNs,
        )
    }

    @Test
    fun tailUpdateFastPath_scansOnlyAppendedSuffixAndHandlesSplitDirectivesAndFallbacks() {
        val cache = TimelineBoardOccurrenceCache()
        val history = buildBoardTimeline(20)
        var currentSeg = AssistantTurnPart.ProseSegment(
            partId = "live_p_0",
            segmentIndex = 0,
            rawText = "Starting response without directives.",
            isSealed = false,
        )
        var currentTurn = TimelineItem.AssistantTurn(
            itemKey = "turn_live_split",
            turnId = "live_split",
            isTurnStreaming = true,
            parts = listOf(currentSeg),
        )
        var timeline: List<TimelineItem> = history + currentTurn
        assertEquals(collectBoardOccurrences(timeline), cache.resolve(timeline))

        // Append 50 prose chunks without directives; each tail update should scan only delta + overlap.
        val charsBefore = cache.directiveScanCharCountForTesting()
        val overlap = GenUiDirectiveParser.DIRECTIVE_PREFIX.length - 1
        var expectedMaxSuffixChars = 0L
        for (i in 1..50) {
            val delta = " paragraph_word_$i"
            expectedMaxSuffixChars += delta.length + overlap
            currentSeg = currentSeg.withAppendedDelta(delta)
            currentTurn = currentTurn.copy(parts = listOf(currentSeg))
            timeline = timeline.replaceTail(currentTurn)
            assertEquals(collectBoardOccurrences(timeline), cache.resolve(timeline))
        }
        val charsScanned = cache.directiveScanCharCountForTesting() - charsBefore
        assertEquals(50, cache.tailFastPathCountForTesting())
        assertTrue(
            "Expected suffix-only scan ($charsScanned chars) to stay within delta+overlap bound ($expectedMaxSuffixChars)",
            charsScanned <= expectedMaxSuffixChars,
        )

        // Now stream a ::blocks{id="deadbeef"} directive split 1 character at a time across token boundaries.
        val directive = "\n::blocks{id=\"deadbeef\"}\nDone."
        for (ch in directive) {
            currentSeg = currentSeg.withAppendedDelta(ch.toString())
            currentTurn = currentTurn.copy(parts = listOf(currentSeg))
            timeline = timeline.replaceTail(currentTurn)
            assertEquals(collectBoardOccurrences(timeline), cache.resolve(timeline))
        }
        val finalResolved = cache.resolve(timeline)
        assertTrue(finalResolved.any { it.blockId == "deadbeef" })

        // Non-append replacement (mutating text from index 0 without withAppendedDelta) must still find directives.
        val replacedTurn = TimelineItem.AssistantTurn(
            itemKey = "turn_live_split",
            turnId = "live_split",
            isTurnStreaming = true,
            parts = listOf(
                AssistantTurnPart.ProseSegment(
                    partId = "live_p_0",
                    segmentIndex = 0,
                    rawText = "::blocks{id=\"feed1234\"}\nreplaced from start",
                    isSealed = false,
                ),
            ),
        )
        timeline = timeline.replaceTail(replacedTurn)
        val replacedResolved = cache.resolve(timeline)
        assertEquals(collectBoardOccurrences(timeline), replacedResolved)
        assertTrue(replacedResolved.any { it.blockId == "feed1234" })

        // Mid-list mutation, prepend, and delete must fall back cleanly and match collectBoardOccurrences.
        val fastPathBeforeFallback = cache.tailFastPathCountForTesting()
        val midMutated = timeline.mapIndexed { idx, item ->
            if (idx == 1 && item is TimelineItem.AssistantTurn) {
                item.copy(
                    parts = listOf(
                        AssistantTurnPart.PluginBoard(partId = "pb_mid", blockId = "11223344"),
                    ),
                )
            } else {
                item
            }
        }
        assertEquals(collectBoardOccurrences(midMutated), cache.resolve(midMutated))
        assertEquals(fastPathBeforeFallback, cache.tailFastPathCountForTesting())

        val prepended = listOf(
            TimelineItem.AssistantTurn(
                itemKey = "a_prepended",
                turnId = "t_prepended",
                parts = listOf(AssistantTurnPart.PluginBoard(partId = "pb_old", blockId = "55667788")),
            ),
        ) + midMutated
        assertEquals(collectBoardOccurrences(prepended), cache.resolve(prepended))
        assertEquals(fastPathBeforeFallback, cache.tailFastPathCountForTesting())

        val deleted = prepended.dropLast(3)
        assertEquals(collectBoardOccurrences(deleted), cache.resolve(deleted))
        assertEquals(fastPathBeforeFallback, cache.tailFastPathCountForTesting())
    }

    @Test
    fun benchmark_100HistoryTurnsWith2000RapidStreamingDeltas_tailFastPathAndSuffixScan() {
        val history = buildBoardTimeline(100)
        val totalDeltas = 2_000
        val tokens = Array(totalDeltas) { i ->
            if (i == 1_990) "\n::blocks{id=\"cafe9999\"}\n" else " word_$i"
        }
        val deltasPerFrame = 50

        // Exact work counts: baseline per-token full collectBoardOccurrences vs optimized frame-batched + tail fast path.
        var baselineScans = 0
        run {
            var timeline = history + streamingTurn("")
            var prose = ""
            for (token in tokens) {
                prose += token
                val nextTurn = streamingTurn(prose)
                timeline = timeline.mapIndexed { idx, item -> if (idx == timeline.lastIndex) nextTurn else item }
                for (item in timeline) {
                    if (item is TimelineItem.AssistantTurn) {
                        for (part in item.parts) {
                            if (part is AssistantTurnPart.ProseSegment) baselineScans++
                        }
                    }
                }
            }
        }

        val countingCache = TimelineBoardOccurrenceCache()
        var optimizedLast: List<LivingBoardOccurrence> = emptyList()
        var finalOptimizedTimeline: List<TimelineItem> = emptyList()
        run {
            var timeline: List<TimelineItem> = history + streamingTurn("")
            countingCache.resolve(timeline)
            val sb = StringBuilder()
            var cur = timeline.last() as TimelineItem.AssistantTurn
            for (i in tokens.indices) {
                sb.append(tokens[i])
                if ((i + 1) % deltasPerFrame == 0 || i == tokens.lastIndex) {
                    val prevSeg = cur.parts.first() as AssistantTurnPart.ProseSegment
                    cur = cur.copy(parts = listOf(prevSeg.withAppendedDelta(sb.toString())))
                    sb.setLength(0)
                    timeline = timeline.replaceTail(cur)
                    optimizedLast = countingCache.resolve(timeline)
                }
            }
            finalOptimizedTimeline = timeline
        }
        val optimizedScans = countingCache.directiveScanCountForTesting()
        assertEquals(collectBoardOccurrences(finalOptimizedTimeline), optimizedLast)
        assertTrue(
            "Expected tail fast path to be hit on batched flushes",
            countingCache.tailFastPathCountForTesting() >= totalDeltas / deltasPerFrame,
        )
        assertTrue(
            "Expected >=90% reduction in board directive scans (baseline=$baselineScans, optimized=$optimizedScans)",
            optimizedScans * 10 <= baselineScans,
        )

        // Warm up JIT.
        repeat(2) {
            var bTimeline = history + streamingTurn("")
            var bProse = ""
            for (i in 0 until 200) {
                bProse += tokens[i]
                val nextTurn = streamingTurn(bProse)
                bTimeline = bTimeline.mapIndexed { idx, item -> if (idx == bTimeline.lastIndex) nextTurn else item }
                collectBoardOccurrences(bTimeline)
            }

            val wCache = TimelineBoardOccurrenceCache()
            var oTimeline: List<TimelineItem> = history + streamingTurn("")
            wCache.resolve(oTimeline)
            val sb = StringBuilder()
            var cur = oTimeline.last() as TimelineItem.AssistantTurn
            for (i in tokens.indices) {
                sb.append(tokens[i])
                if ((i + 1) % deltasPerFrame == 0 || i == tokens.lastIndex) {
                    val prevSeg = cur.parts.first() as AssistantTurnPart.ProseSegment
                    cur = cur.copy(parts = listOf(prevSeg.withAppendedDelta(sb.toString())))
                    sb.setLength(0)
                    oTimeline = oTimeline.replaceTail(cur)
                    wCache.resolve(oTimeline)
                }
            }
        }

        val runs = 5
        val baselineSamples = LongArray(runs)
        val optimizedSamples = LongArray(runs)
        for (run in 0 until runs) {
            val bStart = System.nanoTime()
            var bTimeline = history + streamingTurn("")
            var bProse = ""
            var bLast: List<LivingBoardOccurrence> = emptyList()
            for (token in tokens) {
                bProse += token
                val nextTurn = streamingTurn(bProse)
                bTimeline = bTimeline.mapIndexed { idx, item -> if (idx == bTimeline.lastIndex) nextTurn else item }
                bLast = collectBoardOccurrences(bTimeline)
            }
            baselineSamples[run] = System.nanoTime() - bStart

            val cache = TimelineBoardOccurrenceCache()
            val oStart = System.nanoTime()
            var oTimeline: List<TimelineItem> = history + streamingTurn("")
            cache.resolve(oTimeline)
            val sb = StringBuilder()
            var cur = oTimeline.last() as TimelineItem.AssistantTurn
            var oLast: List<LivingBoardOccurrence> = emptyList()
            for (i in tokens.indices) {
                sb.append(tokens[i])
                if ((i + 1) % deltasPerFrame == 0 || i == tokens.lastIndex) {
                    val prevSeg = cur.parts.first() as AssistantTurnPart.ProseSegment
                    cur = cur.copy(parts = listOf(prevSeg.withAppendedDelta(sb.toString())))
                    sb.setLength(0)
                    oTimeline = oTimeline.replaceTail(cur)
                    oLast = cache.resolve(oTimeline)
                }
            }
            optimizedSamples[run] = System.nanoTime() - oStart

            assertEquals(bLast, oLast)
        }

        baselineSamples.sort()
        optimizedSamples.sort()
        val baselineMedianNs = baselineSamples[runs / 2]
        val optimizedMedianNs = optimizedSamples[runs / 2]
        val baselineMs = baselineMedianNs / 1_000_000.0
        val optimizedMs = optimizedMedianNs / 1_000_000.0
        val reductionPct = (1.0 - optimizedMedianNs.toDouble() / baselineMedianNs.coerceAtLeast(1L).toDouble()) * 100.0
        println(
            "TimelineBoardOccurrenceCache 2000-delta streaming benchmark (100 history + 2000 deltas, median of $runs): " +
                "baseline=${"%.2f".format(baselineMs)}ms ($baselineScans scans), " +
                "optimized=${"%.2f".format(optimizedMs)}ms ($optimizedScans scans, ${countingCache.directiveScanCharCountForTesting()} chars), " +
                "reduction=${"%.1f".format(reductionPct)}%",
        )

        assertTrue(
            "Expected >=80% median wall-clock reduction, got ${"%.1f".format(reductionPct)}% " +
                "(baseline=${"%.2f".format(baselineMs)}ms, optimized=${"%.2f".format(optimizedMs)}ms)",
            reductionPct >= 80.0,
        )
    }
}
