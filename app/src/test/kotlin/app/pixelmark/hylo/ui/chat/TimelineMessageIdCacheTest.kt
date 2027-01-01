package app.pixelmark.hylo.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger

class TimelineMessageIdCacheTest {

    private fun buildHistoricalTimeline(count: Int): List<TimelineItem> = buildList(count) {
        for (i in 0 until count) {
            if (i % 2 == 0) {
                add(
                    TimelineItem.UserMessage(
                        itemKey = "u_$i",
                        text = "User prompt number $i with enough prose to exercise UTF-8 encoding and SHA-256 hashing.",
                    ),
                )
            } else {
                add(
                    TimelineItem.AssistantTurn(
                        itemKey = "a_$i",
                        turnId = "turn_$i",
                        parts = listOf(
                            AssistantTurnPart.ProseSegment(
                                partId = "p_$i",
                                segmentIndex = 0,
                                rawText = "Assistant response number $i with detailed explanation and markdown `code` blocks.",
                                isSealed = true,
                            ),
                        ),
                    ),
                )
            }
        }
    }

    private fun streamingTurn(text: String, key: String = "turn_live_1"): TimelineItem.AssistantTurn =
        TimelineItem.AssistantTurn(
            itemKey = key,
            turnId = "live_1",
            isTurnStreaming = true,
            parts = listOf(
                AssistantTurnPart.ProseSegment(
                    partId = "live_p_0",
                    segmentIndex = 0,
                    rawText = text,
                    isSealed = false,
                ),
            ),
        )

    @Test
    fun incrementalStreamingUpdates_matchComputeTimelineMessageIdsAndHashOnlyMutatedItem() {
        val hashCalls = AtomicInteger(0)
        val digest = MessageDigest.getInstance("SHA-256")
        val cache = TimelineMessageIdCache { item ->
            hashCalls.incrementAndGet()
            computeTimelineItemBaseFingerprint(item, digest)
        }

        val history = buildHistoricalTimeline(100)
        var currentTurn = streamingTurn("Hello")
        var timeline = history + currentTurn

        val initialIds = cache.resolve(timeline)
        assertEquals(computeTimelineMessageIds(timeline), initialIds)
        assertEquals(101, hashCalls.get())

        // Resolving the exact same timeline reference again incurs zero work and returns the same map.
        val sameRefIds = cache.resolve(timeline)
        assertSame(initialIds, sameRefIds)
        assertEquals(101, hashCalls.get())

        // Simulate 20 streaming token deltas mutating only the active streaming turn.
        var accumulated = "Hello"
        for (delta in 1..20) {
            accumulated += " token$delta"
            currentTurn = streamingTurn(accumulated)
            timeline = history + currentTurn

            val beforeCalls = hashCalls.get()
            val resolved = cache.resolve(timeline)
            val deltaCalls = hashCalls.get() - beforeCalls

            assertEquals("Expected only the single mutated turn to be hashed on delta $delta", 1, deltaCalls)
            assertEquals(computeTimelineMessageIds(timeline), resolved)
        }

        assertEquals(101 + 20, hashCalls.get())
    }

    @Test
    fun prependingOlderPagesAndDuplicateMessages_updatesOccurrenceSuffixesAccurately() {
        val hashCalls = AtomicInteger(0)
        val digest = MessageDigest.getInstance("SHA-256")
        val cache = TimelineMessageIdCache { item ->
            hashCalls.incrementAndGet()
            computeTimelineItemBaseFingerprint(item, digest)
        }

        val existingUser = TimelineItem.UserMessage(itemKey = "u_recent", text = "Repeat me")
        val existingAssistant1 = TimelineItem.AssistantTurn(
            itemKey = "a_recent_1",
            turnId = "t_recent_1",
            parts = listOf(
                AssistantTurnPart.ProseSegment(
                    partId = "p1",
                    segmentIndex = 0,
                    rawText = "Duplicate reply",
                    isSealed = true,
                ),
            ),
        )
        val existingAssistant2 = TimelineItem.AssistantTurn(
            itemKey = "a_recent_2",
            turnId = "t_recent_2",
            parts = listOf(
                AssistantTurnPart.ProseSegment(
                    partId = "p2",
                    segmentIndex = 0,
                    rawText = "Duplicate reply",
                    isSealed = true,
                ),
            ),
        )
        val recentPage = listOf(existingUser, existingAssistant1, existingAssistant2)

        val recentIds = cache.resolve(recentPage)
        assertEquals(computeTimelineMessageIds(recentPage), recentIds)
        assertEquals(3, hashCalls.get())
        assertTrue(recentIds["a_recent_1"]!!.endsWith(":0"))
        assertTrue(recentIds["a_recent_2"]!!.endsWith(":1"))

        // Prepend an older transcript page containing identical user and assistant markdown.
        val olderUser = TimelineItem.UserMessage(itemKey = "u_older", text = "Repeat me")
        val olderAssistant = TimelineItem.AssistantTurn(
            itemKey = "a_older",
            turnId = "t_older",
            parts = listOf(
                AssistantTurnPart.ProseSegment(
                    partId = "p_old",
                    segmentIndex = 0,
                    rawText = "Duplicate reply",
                    isSealed = true,
                ),
            ),
        )
        val combinedTimeline = listOf(olderUser, olderAssistant) + recentPage

        val beforePrependCalls = hashCalls.get()
        val combinedIds = cache.resolve(combinedTimeline)
        val prependCalls = hashCalls.get() - beforePrependCalls

        // Only the 2 newly prepended items are hashed; the 3 existing items reuse cached base hashes.
        assertEquals(2, prependCalls)
        assertEquals(computeTimelineMessageIds(combinedTimeline), combinedIds)
        assertTrue(combinedIds["u_older"]!!.endsWith(":0"))
        assertTrue(combinedIds["u_recent"]!!.endsWith(":1"))
        assertTrue(combinedIds["a_older"]!!.endsWith(":0"))
        assertTrue(combinedIds["a_recent_1"]!!.endsWith(":1"))
        assertTrue(combinedIds["a_recent_2"]!!.endsWith(":2"))
    }

    @Test
    fun evictionAndClear_boundCacheMemoryAndHandleEmptyMarkdownItems() {
        val hashCalls = AtomicInteger(0)
        val digest = MessageDigest.getInstance("SHA-256")
        val cache = TimelineMessageIdCache { item ->
            hashCalls.incrementAndGet()
            computeTimelineItemBaseFingerprint(item, digest)
        }

        val divider = TimelineItem.CompactionDivider(itemKey = "cmp_1", compactedMessages = 5)
        val toolOnlyTurn = TimelineItem.AssistantTurn(
            itemKey = "a_tools",
            turnId = "t_tools",
            parts = listOf(
                AssistantTurnPart.ToolGroup(
                    partId = "tg_1",
                    tools = listOf(ToolCallItem(id = "tool_1", name = "shell")),
                ),
            ),
        )
        val user1 = TimelineItem.UserMessage(itemKey = "u_1", text = "First")
        val user2 = TimelineItem.UserMessage(itemKey = "u_2", text = "Second")

        val timeline1 = listOf(divider, toolOnlyTurn, user1, user2)
        val ids1 = cache.resolve(timeline1)
        assertEquals(computeTimelineMessageIds(timeline1), ids1)
        assertEquals(2, ids1.size)
        // Divider is skipped; toolOnlyTurn, user1, and user2 are cached.
        assertEquals(3, cache.cachedEntryCountForTesting())
        assertEquals(3, hashCalls.get())

        // Removing user2 evicts it immediately, and keeping toolOnlyTurn + user1 incurs zero hash calls.
        val timeline2 = listOf(divider, toolOnlyTurn, user1)
        val ids2 = cache.resolve(timeline2)
        assertEquals(computeTimelineMessageIds(timeline2), ids2)
        assertEquals(2, cache.cachedEntryCountForTesting())
        assertEquals(3, hashCalls.get())

        // Clearing resets the cache completely so subsequent resolve recomputes.
        cache.clear()
        assertEquals(0, cache.cachedEntryCountForTesting())
        val idsAfterClear = cache.resolve(timeline2)
        assertEquals(computeTimelineMessageIds(timeline2), idsAfterClear)
        assertEquals(2, cache.cachedEntryCountForTesting())
        assertEquals(5, hashCalls.get())
    }

    @Test
    fun benchmark_100HistoricalItemsWith200StreamingDeltas_showsLargeReductionInHashingTimeAndWork() {
        val history = buildHistoricalTimeline(100)
        val deltaTimelines = ArrayList<List<TimelineItem>>(200)
        val sb = StringBuilder("Streaming reply:")
        for (delta in 1..200) {
            sb.append(" chunk_").append(delta)
            deltaTimelines.add(history + streamingTurn(sb.toString()))
        }

        // Measure exact hash call and UTF-8 byte allocation counts.
        var baselineHashes = 0
        var baselineUtf8Bytes = 0L
        for (timeline in deltaTimelines) {
            for (item in timeline) {
                val md = extractTimelineItemMarkdown(item)
                if (md.isNotEmpty()) {
                    baselineHashes++
                    val role = if (item is TimelineItem.UserMessage) "user" else "assistant"
                    baselineUtf8Bytes += "$role|$md".toByteArray(Charsets.UTF_8).size
                }
            }
        }

        val countingDigest = MessageDigest.getInstance("SHA-256")
        var incrementalHashes = 0
        var incrementalUtf8Bytes = 0L
        val countingCache = TimelineMessageIdCache { item ->
            val md = extractTimelineItemMarkdown(item)
            if (md.isNotEmpty()) {
                incrementalHashes++
                val role = if (item is TimelineItem.UserMessage) "user" else "assistant"
                incrementalUtf8Bytes += "$role|$md".toByteArray(Charsets.UTF_8).size
            }
            computeTimelineItemBaseFingerprint(item, countingDigest)
        }
        var countingLast: Map<String, String> = emptyMap()
        for (timeline in deltaTimelines) {
            countingLast = countingCache.resolve(timeline)
        }
        assertEquals(computeTimelineMessageIds(deltaTimelines.last()), countingLast)
        assertEquals(20_200, baselineHashes)
        assertEquals(300, incrementalHashes)
        assertTrue(
            "Expected >90% reduction in UTF-8 bytes allocated for hashing",
            incrementalUtf8Bytes * 10 < baselineUtf8Bytes,
        )

        // Warm up JIT for both paths before timing.
        repeat(3) {
            val warmupCache = TimelineMessageIdCache()
            for (timeline in deltaTimelines) {
                computeTimelineMessageIds(timeline)
                warmupCache.resolve(timeline)
            }
        }

        val runs = 5
        val baselineSamples = LongArray(runs)
        val cachedSamples = LongArray(runs)
        for (run in 0 until runs) {
            val bStart = System.nanoTime()
            var baselineLast: Map<String, String> = emptyMap()
            for (timeline in deltaTimelines) {
                baselineLast = computeTimelineMessageIds(timeline)
            }
            baselineSamples[run] = System.nanoTime() - bStart

            val cache = TimelineMessageIdCache()
            val cStart = System.nanoTime()
            var cachedLast: Map<String, String> = emptyMap()
            for (timeline in deltaTimelines) {
                cachedLast = cache.resolve(timeline)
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
            "TimelineMessageIdCache benchmark (100 history + 200 streaming deltas, median of $runs): " +
                "baseline=${"%.2f".format(baselineMs)}ms ($baselineHashes hashes, ${baselineUtf8Bytes}B UTF-8), " +
                "incremental=${"%.2f".format(cachedMs)}ms ($incrementalHashes hashes, ${incrementalUtf8Bytes}B UTF-8), " +
                "speedup=${"%.1f".format(speedup)}x",
        )

        assertTrue(
            "Expected incremental cache median (${"%.2f".format(cachedMs)}ms) to be faster than " +
                "baseline median (${"%.2f".format(baselineMs)}ms)",
            cachedMedianNs < baselineMedianNs,
        )
    }

    @Test
    fun tailUpdateFastPath_handlesDuplicateTailMessagesAndFallsBackCleanly() {
        val hashCalls = AtomicInteger(0)
        val digest = MessageDigest.getInstance("SHA-256")
        val cache = TimelineMessageIdCache { item ->
            hashCalls.incrementAndGet()
            computeTimelineItemBaseFingerprint(item, digest)
        }

        val duplicateReply = "Assistant response number 1 with detailed explanation and markdown `code` blocks."
        val history = buildHistoricalTimeline(20)
        var timeline: List<TimelineItem> = history + streamingTurn("Initial")
        val initialMap = cache.resolve(timeline)
        assertEquals(computeTimelineMessageIds(timeline), initialMap)
        assertEquals(0, cache.tailFastPathCountForTesting())

        // Single-tail updates via O(1) replaceTail must hit the tail fast path and keep old snapshots immutable.
        val tail1 = streamingTurn("Initial more")
        timeline = timeline.replaceTail(tail1)
        val map1 = cache.resolve(timeline)
        assertEquals(1, cache.tailFastPathCountForTesting())
        assertEquals(computeTimelineMessageIds(timeline), map1)
        assertEquals(computeTimelineMessageIds(history + streamingTurn("Initial")), initialMap)

        // Tail matching an existing historical turn must get occurrence suffix :1.
        val duplicateTail = streamingTurn(duplicateReply)
        timeline = timeline.replaceTail(duplicateTail)
        val mapDup = cache.resolve(timeline)
        assertEquals(2, cache.tailFastPathCountForTesting())
        assertEquals(computeTimelineMessageIds(timeline), mapDup)
        assertTrue(mapDup["turn_live_1"]!!.endsWith(":1"))

        // Mid-list mutation must fall back cleanly to full resolution (no tail fast path increment).
        val mutatedMid = timeline.mapIndexed { idx, item ->
            if (idx == 5) {
                TimelineItem.AssistantTurn(
                    itemKey = item.itemKey,
                    turnId = "turn_5_edited",
                    parts = listOf(
                        AssistantTurnPart.ProseSegment(
                            partId = "p_5_edited",
                            segmentIndex = 0,
                            rawText = "Edited mid-list item",
                            isSealed = true,
                        ),
                    ),
                )
            } else {
                item
            }
        }
        val beforeMidFastPath = cache.tailFastPathCountForTesting()
        val mapMid = cache.resolve(mutatedMid)
        assertEquals(beforeMidFastPath, cache.tailFastPathCountForTesting())
        assertEquals(computeTimelineMessageIds(mutatedMid), mapMid)

        // Prepend and delete must also fall back cleanly and match computeTimelineMessageIds.
        val prepended = listOf(TimelineItem.UserMessage(itemKey = "u_prepended", text = "Older page")) + mutatedMid
        assertEquals(computeTimelineMessageIds(prepended), cache.resolve(prepended))
        assertEquals(beforeMidFastPath, cache.tailFastPathCountForTesting())

        val deleted = prepended.dropLast(2)
        assertEquals(computeTimelineMessageIds(deleted), cache.resolve(deleted))
        assertEquals(beforeMidFastPath, cache.tailFastPathCountForTesting())
    }

    @Test
    fun benchmark_100HistoryTurnsWith2000RapidStreamingDeltas_tailFastPathAndFrameBatching() {
        val history = buildHistoricalTimeline(100)
        val totalDeltas = 2_000
        val tokens = Array(totalDeltas) { i -> " token_$i" }
        // Simulate ~16ms frame cadence batching ~50 rapid deltas per frame (40 flushes across 2,000 tokens).
        val deltasPerFrame = 50

        // Exact work counts: baseline (per-token full recompute + full timeline copy) vs optimized (frame-batched + tail fast path).
        var baselineHashes = 0
        var baselineUtf8Bytes = 0L
        var baselineTimelineCopies = 0
        run {
            var timeline = history + streamingTurn("")
            var prose = ""
            for (token in tokens) {
                prose += token
                baselineTimelineCopies++
                val nextTurn = streamingTurn(prose)
                timeline = timeline.mapIndexed { idx, item -> if (idx == timeline.lastIndex) nextTurn else item }
                for (item in timeline) {
                    val md = extractTimelineItemMarkdown(item)
                    if (md.isNotEmpty()) {
                        baselineHashes++
                        val role = if (item is TimelineItem.UserMessage) "user" else "assistant"
                        baselineUtf8Bytes += "$role|$md".toByteArray(Charsets.UTF_8).size
                    }
                }
            }
        }

        val countingDigest = MessageDigest.getInstance("SHA-256")
        var optimizedHashes = 0
        var optimizedUtf8Bytes = 0L
        var optimizedTimelineCopies = 0
        val countingCache = TimelineMessageIdCache { item ->
            val md = extractTimelineItemMarkdown(item)
            if (md.isNotEmpty()) {
                optimizedHashes++
                val role = if (item is TimelineItem.UserMessage) "user" else "assistant"
                optimizedUtf8Bytes += "$role|$md".toByteArray(Charsets.UTF_8).size
            }
            computeTimelineItemBaseFingerprint(item, countingDigest)
        }
        var optimizedLastIds: Map<String, String> = emptyMap()
        var finalOptimizedTimeline: List<TimelineItem> = emptyList()
        run {
            var timeline: List<TimelineItem> = history + streamingTurn("")
            optimizedTimelineCopies++ // initial turn append
            countingCache.resolve(timeline)
            val batchBuffer = StringBuilder()
            var currentTurn = timeline.last() as TimelineItem.AssistantTurn
            for (i in tokens.indices) {
                batchBuffer.append(tokens[i])
                if ((i + 1) % deltasPerFrame == 0 || i == tokens.lastIndex) {
                    val prevSeg = currentTurn.parts.first() as AssistantTurnPart.ProseSegment
                    currentTurn = currentTurn.copy(parts = listOf(prevSeg.withAppendedDelta(batchBuffer.toString())))
                    batchBuffer.setLength(0)
                    timeline = timeline.replaceTail(currentTurn)
                    optimizedLastIds = countingCache.resolve(timeline)
                }
            }
            finalOptimizedTimeline = timeline
        }

        assertEquals(computeTimelineMessageIds(finalOptimizedTimeline), optimizedLastIds)
        assertTrue(
            "Expected tail fast path to be used on batched flushes",
            countingCache.tailFastPathCountForTesting() >= totalDeltas / deltasPerFrame,
        )
        assertTrue(
            "Expected >=90% reduction in SHA-256 hashes (baseline=$baselineHashes, optimized=$optimizedHashes)",
            optimizedHashes * 10 <= baselineHashes,
        )
        assertTrue(
            "Expected >=90% reduction in UTF-8 bytes allocated (baseline=$baselineUtf8Bytes, optimized=$optimizedUtf8Bytes)",
            optimizedUtf8Bytes * 10 <= baselineUtf8Bytes,
        )
        assertTrue(
            "Expected >=90% reduction in timeline list copies (baseline=$baselineTimelineCopies, optimized=$optimizedTimelineCopies)",
            optimizedTimelineCopies * 10 <= baselineTimelineCopies,
        )

        // Warm up JIT for both paths.
        repeat(2) {
            var bTimeline = history + streamingTurn("")
            var bProse = ""
            for (i in 0 until 200) {
                bProse += tokens[i]
                val nextTurn = streamingTurn(bProse)
                bTimeline = bTimeline.mapIndexed { idx, item -> if (idx == bTimeline.lastIndex) nextTurn else item }
                computeTimelineMessageIds(bTimeline)
            }

            val wCache = TimelineMessageIdCache()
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
            var bLast: Map<String, String> = emptyMap()
            for (token in tokens) {
                bProse += token
                val nextTurn = streamingTurn(bProse)
                bTimeline = bTimeline.mapIndexed { idx, item -> if (idx == bTimeline.lastIndex) nextTurn else item }
                bLast = computeTimelineMessageIds(bTimeline)
            }
            baselineSamples[run] = System.nanoTime() - bStart

            val cache = TimelineMessageIdCache()
            val oStart = System.nanoTime()
            var oTimeline: List<TimelineItem> = history + streamingTurn("")
            cache.resolve(oTimeline)
            val sb = StringBuilder()
            var cur = oTimeline.last() as TimelineItem.AssistantTurn
            var oLast: Map<String, String> = emptyMap()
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
            "TimelineMessageIdCache 2000-delta streaming benchmark (100 history + 2000 deltas, median of $runs): " +
                "baseline=${"%.2f".format(baselineMs)}ms ($baselineHashes hashes, ${baselineUtf8Bytes}B UTF-8, $baselineTimelineCopies copies), " +
                "optimized=${"%.2f".format(optimizedMs)}ms ($optimizedHashes hashes, ${optimizedUtf8Bytes}B UTF-8, $optimizedTimelineCopies copies), " +
                "reduction=${"%.1f".format(reductionPct)}%",
        )

        assertTrue(
            "Expected >=80% median wall-clock reduction, got ${"%.1f".format(reductionPct)}% " +
                "(baseline=${"%.2f".format(baselineMs)}ms, optimized=${"%.2f".format(optimizedMs)}ms)",
            reductionPct >= 80.0,
        )
    }
}
