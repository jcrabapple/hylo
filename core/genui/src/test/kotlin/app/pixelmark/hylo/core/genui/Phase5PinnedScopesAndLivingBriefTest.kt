package app.pixelmark.hylo.core.genui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import app.pixelmark.hylo.core.genui.model.ChecklistItemSpec
import app.pixelmark.hylo.core.genui.model.GenUiBlock
import app.pixelmark.hylo.core.genui.model.GenUiTone
import app.pixelmark.hylo.core.genui.model.KpiFigure
import app.pixelmark.hylo.core.genui.model.ListRowSpec
import app.pixelmark.hylo.core.genui.model.ParsedGenUiBoard
import app.pixelmark.hylo.core.genui.state.GenUiLivingBoardRegistry
import app.pixelmark.hylo.core.genui.state.LivingBoardOccurrence
import app.pixelmark.hylo.core.genui.state.LivingBoardRole
import app.pixelmark.hylo.core.genui.state.LivingBriefKpiSnapshot
import app.pixelmark.hylo.core.genui.state.LivingBriefLineSnapshot
import app.pixelmark.hylo.core.genui.state.LivingBriefSnapshotExtractor
import app.pixelmark.hylo.core.genui.state.LivingBriefWidgetSnapshot
import app.pixelmark.hylo.core.protocol.HyloJson

class Phase5PinnedScopesAndLivingBriefTest {

    @Test
    fun pinnedScopeHelpers_normalizeProfileNamesAndClassifyPinnedScopes() {
        assertEquals("pinned::profile::", GenUiLivingBoardRegistry.PINNED_PROFILE_SCOPE_PREFIX)
        assertEquals("pinned::today", GenUiLivingBoardRegistry.PINNED_TODAY_SCOPE)

        assertEquals(
            "pinned::profile::research",
            GenUiLivingBoardRegistry.pinnedProfileSessionKey("  Research "),
        )
        assertEquals(
            "pinned::profile::default",
            GenUiLivingBoardRegistry.pinnedProfileSessionKey("   "),
        )
        assertEquals(
            "pinned::profile::default",
            GenUiLivingBoardRegistry.pinnedProfileSessionKey(""),
        )

        assertTrue(GenUiLivingBoardRegistry.isPinnedScope(GenUiLivingBoardRegistry.PINNED_TODAY_SCOPE))
        assertTrue(GenUiLivingBoardRegistry.isPinnedScope("pinned::profile::coder"))
        assertFalse(GenUiLivingBoardRegistry.isPinnedScope("pinned::profile::"))
        assertFalse(GenUiLivingBoardRegistry.isPinnedScope("sess-123"))
        assertFalse(GenUiLivingBoardRegistry.isPinnedScope(""))
    }

    @Test
    fun pinnedScopes_grantIndependentOwnershipWithZeroCollisionsOrCrossScopeClearLeakage() {
        val registry = GenUiLivingBoardRegistry()
        val blockId = "7f3a09bc"
        val chatSession = "sess-active-1"
        val profileScope = GenUiLivingBoardRegistry.pinnedProfileSessionKey("coder")
        val todayScope = GenUiLivingBoardRegistry.PINNED_TODAY_SCOPE

        // Same blockId registered in chat, pinned profile, and pinned today must all own independently.
        assertEquals(
            LivingBoardRole.Owner,
            registry.registerOccurrence(chatSession, blockId, "chat_msg_1"),
        )
        assertEquals(
            LivingBoardRole.Owner,
            registry.registerOccurrence(profileScope, blockId, "hero_coder_$blockId"),
        )
        assertEquals(
            LivingBoardRole.Owner,
            registry.registerOccurrence(todayScope, blockId, "today_sheet_$blockId"),
        )

        // A second tag in chat is a DuplicatePointer and pulses only chatSession.
        assertEquals(
            LivingBoardRole.DuplicatePointer("chat_msg_1"),
            registry.registerOccurrence(chatSession, blockId, "chat_msg_2"),
        )
        assertEquals(1, registry.observeRefreshPulse(chatSession, blockId).value)
        assertEquals(0, registry.observeRefreshPulse(profileScope, blockId).value)
        assertEquals(0, registry.observeRefreshPulse(todayScope, blockId).value)

        // Syncing or clearing chatSession must never touch pinned scopes.
        registry.syncOrderedOccurrences(
            chatSession,
            listOf(LivingBoardOccurrence(occurrenceKey = "chat_msg_2", blockId = blockId)),
        )
        assertEquals(
            LivingBoardRole.Owner,
            registry.registerOccurrence(profileScope, blockId, "hero_coder_$blockId"),
        )
        assertEquals(
            LivingBoardRole.Owner,
            registry.registerOccurrence(todayScope, blockId, "today_sheet_$blockId"),
        )

        registry.clearSession(chatSession)
        assertEquals(
            LivingBoardRole.Owner,
            registry.registerOccurrence(profileScope, blockId, "hero_coder_$blockId"),
        )
        assertEquals(
            LivingBoardRole.Owner,
            registry.registerOccurrence(todayScope, blockId, "today_sheet_$blockId"),
        )

        // Clearing todayScope must not touch profileScope.
        registry.clearSession(todayScope)
        assertEquals(
            LivingBoardRole.Owner,
            registry.registerOccurrence(profileScope, blockId, "hero_coder_$blockId"),
        )
    }

    @Test
    fun livingBriefExtractor_capsKpisAndLinesAtThreeAndHandlesSectionChildrenAndTruncation() {
        val longTitle = "Daily Operations & Incident Readiness Review " + "X".repeat(80)
        val longLabel = "Average API Gateway Latency Over Region " + "Y".repeat(40)
        val longLine = "Verify database failover replica lag stays under threshold " + "Z".repeat(120)

        val board = ParsedGenUiBoard(
            blocks = listOf(
                GenUiBlock.Heading(text = "\u200B$longTitle", level = 1, path = "0"),
                GenUiBlock.Text(text = "Muted subtitle overview", muted = true, path = "1"),
                GenUiBlock.Kpis(
                    items = listOf(
                        KpiFigure(
                            label = longLabel,
                            displayValue = "42 ms",
                            numericValue = 42.0,
                            unit = "ms",
                            deltaText = "▼ 12.5%",
                            deltaTone = GenUiTone.GOOD,
                        ),
                        KpiFigure(
                            label = "Error Rate",
                            displayValue = "0.2%",
                            numericValue = 0.2,
                            unit = "%",
                            deltaText = "▲ 0.1 pt",
                            deltaTone = GenUiTone.BAD,
                        ),
                    ),
                    path = "2",
                ),
                GenUiBlock.Section(
                    title = "Details",
                    openByDefault = false,
                    stateKey = "3",
                    path = "3",
                    children = listOf(
                        GenUiBlock.Kpis(
                            items = listOf(
                                KpiFigure(label = "Throughput", displayValue = "1,400 req/s", unit = "req/s"),
                                KpiFigure(label = "Dropped Fourth KPI", displayValue = "99"),
                            ),
                            path = "3.0",
                        ),
                        GenUiBlock.Checklist(
                            title = "Runbook",
                            items = listOf(
                                ChecklistItemSpec(text = longLine),
                                ChecklistItemSpec(text = "Rotate staging keys"),
                            ),
                            initialTicks = setOf(0),
                            stateKey = "3.1",
                            identityStateKey = "k:runbook:0",
                            path = "3.1",
                        ),
                        GenUiBlock.ListBlock(
                            items = listOf(ListRowSpec(title = "Replica healthy", rightValue = "0ms lag")),
                            path = "3.2",
                        ),
                        GenUiBlock.Callout(
                            title = "Alert",
                            text = "Should be capped beyond 3 lines",
                            path = "3.3",
                        ),
                    ),
                ),
            ),
            version = 2,
        )

        val snapshot = LivingBriefSnapshotExtractor.extract(
            board = board,
            blockId = "7F3A09BC",
            profileName = "  ops ",
            updatedAtEpochMs = 1_797_500_000_000L,
        )

        assertEquals("7f3a09bc", snapshot.blockId)
        assertEquals("ops", snapshot.profileName)
        assertEquals(1_797_500_000_000L, snapshot.updatedAtEpochMs)
        assertTrue(snapshot.title.length <= LivingBriefWidgetSnapshot.MAX_TITLE_CHARS)
        assertTrue(snapshot.title.endsWith("…"))
        assertFalse(snapshot.title.contains("\u200B"))

        assertEquals(3, snapshot.kpis.size)
        assertTrue(snapshot.kpis[0].label.length <= LivingBriefWidgetSnapshot.MAX_KPI_LABEL_CHARS)
        assertTrue(snapshot.kpis[0].label.endsWith("…"))
        assertEquals("42 ms", snapshot.kpis[0].value)
        assertEquals("ms", snapshot.kpis[0].unit)
        assertEquals("▼ 12.5%", snapshot.kpis[0].change)
        assertEquals("Error Rate", snapshot.kpis[1].label)
        assertEquals("Throughput", snapshot.kpis[2].label)

        assertEquals(3, snapshot.lines.size)
        assertTrue(snapshot.lines[0].text.length <= LivingBriefWidgetSnapshot.MAX_LINE_CHARS)
        assertTrue(snapshot.lines[0].text.endsWith("…"))
        assertEquals(true, snapshot.lines[0].checked)
        assertEquals("Rotate staging keys", snapshot.lines[1].text)
        assertEquals(false, snapshot.lines[1].checked)
        assertEquals("Replica healthy · 0ms lag", snapshot.lines[2].text)
        assertNull(snapshot.lines[2].checked)

        // Verify @Serializable JSON round-trip
        val encoded = HyloJson.encodeToString(LivingBriefWidgetSnapshot.serializer(), snapshot)
        val decoded = HyloJson.decodeFromString(LivingBriefWidgetSnapshot.serializer(), encoded)
        assertEquals(snapshot, decoded)
        assertTrue(decoded.isTodayBoard)

        // Backward-compatible deserialization: legacy JSON without `isTodayBoard` defaults to `true`.
        val legacyJson = """{"title":"Legacy Brief","blockId":"7f3a09bc","profileName":"coder","updatedAtEpochMs":123}"""
        val legacyDecoded = HyloJson.decodeFromString(LivingBriefWidgetSnapshot.serializer(), legacyJson)
        assertTrue(legacyDecoded.isTodayBoard)

        // Teammate fallback scope threads `isTodayBoard = false` cleanly.
        val fallbackSnap = LivingBriefSnapshotExtractor.extract(
            board = board,
            blockId = "7f3a09bc",
            profileName = "researcher",
            updatedAtEpochMs = 456L,
            isTodayBoard = false,
        )
        assertFalse(fallbackSnap.isTodayBoard)
        val fallbackDecoded = HyloJson.decodeFromString(
            LivingBriefWidgetSnapshot.serializer(),
            HyloJson.encodeToString(LivingBriefWidgetSnapshot.serializer(), fallbackSnap),
        )
        assertFalse(fallbackDecoded.isTodayBoard)
    }

    @Test
    fun livingBriefExtractor_handlesListAndTextFallbacksWhenNoChecklistPresent() {
        val board = ParsedGenUiBoard(
            blocks = listOf(
                GenUiBlock.ListBlock(
                    title = "Morning Digest",
                    items = listOf(
                        ListRowSpec(title = "PR #42 merged", rightValue = "CI green"),
                        ListRowSpec(title = "Deploy queued"),
                    ),
                    path = "0",
                ),
                GenUiBlock.Text(text = "All checks nominal.", path = "1"),
            ),
        )

        val snapshot = LivingBriefSnapshotExtractor.extract(
            board = board,
            blockId = "aabbccdd",
            profileName = "",
            updatedAtEpochMs = 42L,
        )

        assertEquals("Morning Digest", snapshot.title)
        assertEquals("default", snapshot.profileName)
        assertEquals(
            listOf(
                LivingBriefLineSnapshot(text = "PR #42 merged · CI green", checked = null),
                LivingBriefLineSnapshot(text = "Deploy queued", checked = null),
                LivingBriefLineSnapshot(text = "All checks nominal.", checked = null),
            ),
            snapshot.lines,
        )
        assertEquals(emptyList<LivingBriefKpiSnapshot>(), snapshot.kpis)

        val calloutBoard = ParsedGenUiBoard(
            blocks = listOf(
                GenUiBlock.Section(
                    title = "Incident",
                    children = listOf(
                        GenUiBlock.Callout(title = "Notice", text = "Failover active", path = "0.0"),
                    ),
                    stateKey = "0",
                    path = "0",
                ),
            ),
        )
        val calloutSnap = LivingBriefSnapshotExtractor.extract(
            board = calloutBoard,
            blockId = "11223344",
            profileName = "sre",
            updatedAtEpochMs = 99L,
        )
        assertEquals("Incident", calloutSnap.title)
        assertEquals(
            listOf(LivingBriefLineSnapshot(text = "Notice: Failover active", checked = null)),
            calloutSnap.lines,
        )
    }
}
