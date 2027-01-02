package app.pixelmark.hylo.ui.chat

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import app.pixelmark.hylo.core.database.HyloDatabase
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.database.prefs.HyloPreferencesRepository
import app.pixelmark.hylo.core.network.ConnectionStatus
import app.pixelmark.hylo.core.protocol.AuthKind
import app.pixelmark.hylo.core.protocol.McpServerConfigItem
import app.pixelmark.hylo.core.protocol.StoredTranscriptRow
import app.pixelmark.hylo.ui.host.HostControlViewModel
import app.pixelmark.hylo.ui.shell.StudioDeckViewModel
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Wave1ReliabilityAndCleanupTest {

    @Test
    fun mapStoredRows_emitsImageOnlyUserMessageWithExtractedAttachments() {
        val imageOnlyContent = buildJsonArray {
            add(
                buildJsonObject {
                    put("type", "image_url")
                    put(
                        "image_url",
                        buildJsonObject {
                            put("url", "https://hermes.example.com/uploads/diagram.png")
                        },
                    )
                },
            )
        }
        val rows = listOf(
            StoredTranscriptRow(
                rowId = 101L,
                role = "user",
                text = null,
                content = imageOnlyContent,
            ),
        )
        val result = mapStoredRowsToTimelineWithRanges(rows, keyPrefix = "t")
        assertEquals(1, result.items.size)
        val user = result.items.single() as TimelineItem.UserMessage
        assertEquals(101L, user.rowId)
        assertEquals(1, user.attachments.size)
        assertEquals("https://hermes.example.com/uploads/diagram.png", user.attachments.single().path)
        assertEquals("image/png", user.attachments.single().mime)
    }

    @Test
    fun applyFindHighlights_matchesAcrossZeroWidthSoftBreaks() {
        val raw = "https://ex\u200Bample.com/foo_\u200Bbar"
        val styled = applyFindHighlights(
            annotated = AnnotatedString(raw),
            query = "example.com/foo_bar",
            highlightStyle = SpanStyle(background = Color.Yellow),
        )
        assertEquals(1, styled.spanStyles.size)
        val span = styled.spanStyles.single()
        assertEquals("ex\u200Bample.com/foo_\u200Bbar", raw.substring(span.start, span.end))
    }

    @Test
    fun validateConfigFieldValue_enforcesSchemaTypesAndEmptyContainers() {
        assertTrue(HostControlViewModel.validateConfigFieldValue("int", "42").isSuccess)
        assertTrue(HostControlViewModel.validateConfigFieldValue("int", "not-an-int").isFailure)

        assertTrue(HostControlViewModel.validateConfigFieldValue("float", "3.14").isSuccess)
        assertTrue(HostControlViewModel.validateConfigFieldValue("float", "NaN").isFailure)
        assertTrue(HostControlViewModel.validateConfigFieldValue("float", "Infinity").isFailure)

        val emptyList = HostControlViewModel.validateConfigFieldValue("list", "").getOrThrow()
        assertTrue(emptyList is JsonArray && emptyList.isEmpty())
        assertTrue(HostControlViewModel.validateConfigFieldValue("list", """{"a":1}""").isFailure)
        assertTrue(HostControlViewModel.validateConfigFieldValue("list", "[bad").isFailure)

        val emptyObj = HostControlViewModel.validateConfigFieldValue("object", "  ").getOrThrow()
        assertTrue(emptyObj is JsonObject && emptyObj.isEmpty())
        assertTrue(HostControlViewModel.validateConfigFieldValue("object", "[1,2]").isFailure)
        assertTrue(HostControlViewModel.validateConfigFieldValue("object", "{bad").isFailure)

        assertEquals(
            JsonPrimitive(true),
            HostControlViewModel.validateConfigFieldValue("bool", "TRUE").getOrThrow(),
        )
        assertTrue(HostControlViewModel.validateConfigFieldValue("bool", "maybe").isFailure)
    }

    @Test
    fun mcpServerConfigItemToString_redactsEnvValues() {
        val item = McpServerConfigItem(
            name = "github",
            transport = "stdio",
            command = "npx",
            env = mapOf("GITHUB_TOKEN" to "ghp_super_secret_123"),
        )
        val rendered = item.toString()
        assertFalse(rendered.contains("ghp_super_secret_123"))
        assertTrue(rendered.contains("GITHUB_TOKEN=<redacted>"))
    }

    @Test
    fun removeSecondaryMachine_preservesPrimaryHostPinnedBoardAndOverrides() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = HyloDatabase.buildInMemory(context)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val dsFile = File(context.filesDir, "remove_secondary_${System.nanoTime()}.preferences_pb")
        val prefs = HyloPreferencesRepository(
            PreferenceDataStoreFactory.create(scope = scope, produceFile = { dsFile }),
        )
        val vm = StudioDeckViewModel(
            machineDao = db.machineDao(),
            agentProfileDao = db.agentProfileDao(),
            preferencesRepository = prefs,
            connectionStateFlow = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected),
            connectAction = {},
            reconnectAction = {},
        )
        try {
            val primary = MachineEntity(
                machineId = "m-primary",
                displayName = "Primary",
                baseUrl = "https://primary.example.com",
                authKind = AuthKind.NATIVE_PKCE,
                authProviderName = "nous",
                allowPrivateCleartext = false,
                activeProfileName = "default",
                isPrimary = true,
                createdAtEpochMs = 1_000L,
            )
            val secondary = primary.copy(
                machineId = "m-secondary",
                displayName = "Secondary",
                baseUrl = "https://secondary.example.com",
                isPrimary = false,
                createdAtEpochMs = 2_000L,
            )
            db.machineDao().upsertAsPrimary(primary)
            db.machineDao().upsert(secondary)
            prefs.setPinnedTodayBoard(
                boardId = "b-1",
                profileName = "default",
            )
            assertEquals("b-1", prefs.preferences.first().pinnedTodayBoardId)

            vm.removeMachine("m-secondary")
            val deadline = System.currentTimeMillis() + 3_000L
            while (db.machineDao().getMachineById("m-secondary") != null && System.currentTimeMillis() < deadline) {
                Thread.sleep(20)
            }
            assertEquals("b-1", prefs.preferences.first().pinnedTodayBoardId)
            assertEquals("m-primary", db.machineDao().getPrimaryMachine()?.machineId)
        } finally {
            vm.viewModelScope.cancel()
            scope.cancel()
            db.close()
        }
    }
}
