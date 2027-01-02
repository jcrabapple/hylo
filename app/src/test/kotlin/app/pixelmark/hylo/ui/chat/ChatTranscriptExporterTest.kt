package app.pixelmark.hylo.ui.chat

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.entity.SessionTranscriptCacheEntity
import app.pixelmark.hylo.core.protocol.CanonicalAttachment
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatTranscriptExporterTest {

    private fun sampleTimeline(): List<TimelineItem> = listOf(
        TimelineItem.CompactionDivider(
            itemKey = "compact_1",
            compactedMessages = 4,
        ),
        TimelineItem.UserMessage(
            itemKey = "usr_1",
            text = "Summarize the deployment plan.",
            attachments = listOf(
                CanonicalAttachment(path = "/tmp/plan.png", mime = "image/png"),
            ),
        ),
        TimelineItem.AssistantTurn(
            itemKey = "ast_1",
            turnId = "turn_1",
            reasoning = "Check rollout phases first.",
            parts = listOf(
                AssistantTurnPart.ToolGroup(
                    partId = "tools_1",
                    tools = listOf(
                        ToolCallItem(
                            id = "tc_1",
                            name = "read_file",
                            argSummary = "deploy.yaml",
                            status = ToolExecutionStatus.COMPLETED,
                            outputPreview = "replicas: 3",
                        ),
                    ),
                ),
                AssistantTurnPart.ProseSegment(
                    partId = "prose_1",
                    segmentIndex = 0,
                    rawText = "Rollout runs in **3** waves.",
                    isSealed = true,
                ),
            ),
            memoryUpdateNote = "Saved rollout cadence",
        ),
    )

    private fun sampleMetadata(): ChatExportMetadata = ChatExportMetadata(
        sessionId = "sess-42",
        title = "Q3 Release / Plan!",
        model = "claude-sonnet-4",
        profileName = "default",
        agentDisplayName = "Hermes",
        exportedAtEpochMs = 1_700_000_000_000L,
    )

    @Test
    fun exportFromTimeline_rendersMarkdownWithHeadingsMetadataAndTools() {
        val event = ChatTranscriptExporter.exportFromTimeline(
            timeline = sampleTimeline(),
            format = ChatExportFormat.MARKDOWN,
            metadata = sampleMetadata(),
            delivery = ChatExportDelivery.SHARE,
        )

        assertNotNull(event)
        val exported = event!!
        assertEquals(ChatExportFormat.MARKDOWN, exported.format)
        assertEquals(ChatExportDelivery.SHARE, exported.delivery)
        assertEquals("text/markdown", exported.mimeType)
        assertEquals("q3-release-plan.md", exported.filename)
        assertTrue(exported.content.contains("# Q3 Release / Plan!"))
        assertTrue(exported.content.contains("Agent: Hermes"))
        assertTrue(exported.content.contains("Model: claude-sonnet-4"))
        assertTrue(exported.content.contains("## System"))
        assertTrue(exported.content.contains("Earlier context compacted (4 messages)"))
        assertTrue(exported.content.contains("## User"))
        assertTrue(exported.content.contains("Summarize the deployment plan."))
        assertTrue(exported.content.contains("/tmp/plan.png"))
        assertTrue(exported.content.contains("## Assistant"))
        assertTrue(exported.content.contains("Check rollout phases first."))
        assertTrue(exported.content.contains("Tool `read_file`: deploy.yaml"))
        assertTrue(exported.content.contains("Rollout runs in **3** waves."))
    }

    @Test
    fun exportFromTimeline_rendersStructuredJsonDecodableWithHyloJson() {
        val event = ChatTranscriptExporter.exportFromTimeline(
            timeline = sampleTimeline(),
            format = ChatExportFormat.JSON,
            metadata = sampleMetadata(),
            delivery = ChatExportDelivery.SAVE_TO_DEVICE,
        )

        assertNotNull(event)
        val exported = event!!
        assertEquals(ChatExportFormat.JSON, exported.format)
        assertEquals(ChatExportDelivery.SAVE_TO_DEVICE, exported.delivery)
        assertEquals("application/json", exported.mimeType)
        assertEquals("q3-release-plan.json", exported.filename)

        val decoded = HyloJson.decodeFromString(
            ExportedTranscriptDocument.serializer(),
            exported.content,
        )
        assertEquals("hylo-transcript-v1", decoded.format)
        assertEquals("sess-42", decoded.sessionId)
        assertEquals("Q3 Release / Plan!", decoded.title)
        assertEquals("claude-sonnet-4", decoded.model)
        assertEquals("default", decoded.profile)
        assertEquals("Hermes", decoded.agent)
        assertEquals(1_700_000_000_000L, decoded.exportedAtEpochMs)
        assertEquals(3, decoded.turns.size)
        assertEquals("system", decoded.turns[0].role)
        assertEquals(4, decoded.turns[0].compactedMessages)
        assertEquals("user", decoded.turns[1].role)
        assertEquals(1, decoded.turns[1].attachments.size)
        assertEquals("assistant", decoded.turns[2].role)
        assertEquals("Rollout runs in **3** waves.", decoded.turns[2].text)
        assertEquals("Check rollout phases first.", decoded.turns[2].reasoning)
        assertEquals(1, decoded.turns[2].tools.size)
        assertEquals("read_file", decoded.turns[2].tools[0].name)
        assertEquals("replicas: 3", decoded.turns[2].tools[0].output)
    }

    @Test
    fun exportFromTimeline_rendersPlainTextWithRolePrefixes() {
        val event = ChatTranscriptExporter.exportFromTimeline(
            timeline = sampleTimeline(),
            format = ChatExportFormat.PLAIN_TEXT,
            metadata = sampleMetadata(),
        )

        assertNotNull(event)
        val exported = event!!
        assertEquals(ChatExportFormat.PLAIN_TEXT, exported.format)
        assertEquals("text/plain", exported.mimeType)
        assertEquals("q3-release-plan.txt", exported.filename)
        assertTrue(exported.content.startsWith("Q3 Release / Plan!\n"))
        assertTrue(exported.content.contains("User:\nSummarize the deployment plan."))
        assertTrue(exported.content.contains("Assistant:\n[Reasoning] Check rollout phases first."))
        assertTrue(exported.content.contains("[Tool: read_file] deploy.yaml"))
        assertTrue(exported.content.contains("Rollout runs in **3** waves."))
    }

    @Test
    fun exportFromStoredRows_normalizesChronologicalOrderFromRoomCacheEntity() {
        // Store rows in reverse-chronological order to verify normalization.
        val entity = SessionTranscriptCacheEntity.fromRows(
            machineId = "m-1",
            profileName = "default",
            sessionId = "sess-cached",
            rows = listOf(
                StoredTranscriptRow(
                    rowId = 2L,
                    role = "assistant",
                    text = "Offline answer from cache.",
                ),
                StoredTranscriptRow(
                    rowId = 1L,
                    role = "user",
                    text = "Offline question?",
                ),
            ),
            sessionTitle = "Cached Session",
            modelLabel = "gpt-5",
            cachedAtEpochMs = 10_000L,
        )

        val decodedRows = entity.decodeRows()
        val exported = ChatTranscriptExporter.exportFromStoredRows(
            rows = decodedRows,
            format = ChatExportFormat.PLAIN_TEXT,
            metadata = ChatExportMetadata(
                sessionId = entity.sessionId,
                title = entity.sessionTitle.orEmpty(),
                model = entity.modelLabel.orEmpty(),
                profileName = entity.profileName,
            ),
        )

        assertNotNull(exported)
        val content = exported!!.content
        val userIndex = content.indexOf("User:\nOffline question?")
        val assistantIndex = content.indexOf("Assistant:\nOffline answer from cache.")
        assertTrue("User turn must appear before assistant turn", userIndex in 0 until assistantIndex)
        assertEquals("cached-session.txt", exported.filename)
    }

    @Test
    fun sanitizeFilename_handlesSpecialCharsTraversalAndBlankFallback() {
        assertEquals(
            "conversation.md",
            ChatTranscriptExporter.sanitizeFilename("   ", ChatExportFormat.MARKDOWN),
        )
        assertEquals(
            "conversation.json",
            ChatTranscriptExporter.sanitizeFilename("!!!/..", ChatExportFormat.JSON),
        )
        assertEquals(
            "release-notes.txt",
            ChatTranscriptExporter.sanitizeFilename("Release Notes.txt", ChatExportFormat.PLAIN_TEXT),
        )
        assertEquals(
            "etc-passwd.md",
            ChatTranscriptExporter.sanitizeFilename("../../etc/passwd", ChatExportFormat.MARKDOWN),
        )
        assertEquals(
            "cafe-resume.md",
            ChatTranscriptExporter.sanitizeFilename("Café Résumé", ChatExportFormat.MARKDOWN),
        )
        val longTitle = "a".repeat(120)
        val sanitizedLong = ChatTranscriptExporter.sanitizeFilename(longTitle, ChatExportFormat.JSON)
        assertTrue(sanitizedLong.endsWith(".json"))
        assertTrue(sanitizedLong.removeSuffix(".json").length <= 64)
    }

    @Test
    fun exportFromEmptyTimelineOrRows_returnsNull() {
        assertNull(
            ChatTranscriptExporter.exportFromTimeline(
                timeline = emptyList(),
                format = ChatExportFormat.MARKDOWN,
            ),
        )
        assertNull(
            ChatTranscriptExporter.exportFromStoredRows(
                rows = emptyList(),
                format = ChatExportFormat.JSON,
            ),
        )
    }

    private fun clearFileProviderCacheForRobolectric() {
        runCatching {
            val field = androidx.core.content.FileProvider::class.java.getDeclaredField("sCache")
            field.isAccessible = true
            (field.get(null) as? MutableMap<*, *>)?.clear()
        }
    }

    @Test
    fun writeExportToShareCache_writesFilePrunesStaleAndReturnsFileProviderUri() {
        clearFileProviderCacheForRobolectric()
        try {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val sharedDir = CameraCaptureStorage.sharedMediaDir(context)
            val nowMs = 1_800_000_000_000L
            val staleFile = File(sharedDir, "stale_export.md").apply {
                writeText("old")
                setLastModified(nowMs - 48L * 60L * 60L * 1000L)
            }
            val freshFile = File(sharedDir, "fresh_other.png").apply {
                writeText("keep")
                setLastModified(nowMs - 60_000L)
            }

            val event = ExportedTranscriptEvent(
                format = ChatExportFormat.JSON,
                filename = "../weird/My Chat.json",
                content = """{"ok":true}""",
            )
            val uri = ChatTranscriptExporter.writeExportToShareCache(
                context = context,
                event = event,
                nowMs = nowMs,
            )

            assertNotNull(uri)
            assertEquals("content", uri!!.scheme)
            assertEquals("${context.packageName}.fileprovider", uri.authority)
            assertFalse("Stale export file should be pruned", staleFile.exists())
            assertTrue("Fresh file in shared_media should be kept", freshFile.exists())
            val written = File(sharedDir, "my-chat.json")
            assertTrue("Written export file should exist", written.exists())
            assertEquals("""{"ok":true}""", written.readText(Charsets.UTF_8))

            // Clean up test files.
            freshFile.delete()
            written.delete()
        } finally {
            clearFileProviderCacheForRobolectric()
        }
    }
}
