package app.pixelmark.hylo.ui.agents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import app.pixelmark.hylo.core.protocol.InstalledSkillItem

class AgentsSubTabsPolishTest {

    @Test
    fun formatContextWindowLabel_formatsBinaryMillionsAndKilobytesCleanly() {
        assertEquals("ctx 1M", formatContextWindowLabel(1_048_576L))
        assertEquals("ctx 2M", formatContextWindowLabel(2_097_152L))
        assertEquals("ctx 128k", formatContextWindowLabel(128_000L))
        assertEquals("ctx 1.5M", formatContextWindowLabel(1_500_000L))
    }

    @Test
    fun formatAuxiliaryTaskTitle_normalizesSnakeCaseAndPreservesMixedLabels() {
        assertEquals("Title Generation", formatAuxiliaryTaskTitle(null, "title_generation"))
        assertEquals("Kanban Decomposer", formatAuxiliaryTaskTitle("kanban_decomposer", "kanban_decomposer"))
        assertEquals("MCP", formatAuxiliaryTaskTitle(null, "mcp"))
        assertEquals("SourceBook Audio Overview", formatAuxiliaryTaskTitle("SourceBook Audio Overview", "sourcebook_audio"))
    }

    @Test
    fun formatAuxiliarySlotTarget_eliminatesTrailingSlashesAndIdentifiesCustomSlots() {
        val blankEffective = formatAuxiliarySlotTarget(
            provider = "",
            model = "",
            effectiveProvider = "auto",
            effectiveModel = "",
        )
        assertEquals("Auto (inherits default)", blankEffective.first)
        assertFalse(blankEffective.second)

        val bothAuto = formatAuxiliarySlotTarget(
            provider = "auto",
            model = "auto",
            effectiveProvider = null,
            effectiveModel = null,
        )
        assertEquals("Auto (inherits default)", bothAuto.first)
        assertFalse(bothAuto.second)

        val custom = formatAuxiliarySlotTarget(
            provider = "openrouter",
            model = "@preset/foo",
            effectiveProvider = null,
            effectiveModel = null,
        )
        assertEquals("openrouter / @preset/foo", custom.first)
        assertTrue(custom.second)

        val prefixed = formatAuxiliarySlotTarget(
            provider = "gemini",
            model = "gemini/gemini-2.5",
            effectiveProvider = null,
            effectiveModel = null,
        )
        assertEquals("gemini/gemini-2.5", prefixed.first)
        assertTrue(prefixed.second)
    }

    @Test
    fun formatSkillSubtitle_omitsRedundantCategoryMatches() {
        assertEquals("agent", formatSkillSubtitle("agent", "agentmail", "agentmail"))
        assertEquals("agent", formatSkillSubtitle("agent", "   ", "ai-quota-trackers"))
        assertEquals("agent · devops", formatSkillSubtitle("agent", "devops", "docker-helper"))
    }

    @Test
    fun filterInstalledSkills_filtersLocallyByStatusAndQuery() {
        val sample = listOf(
            InstalledSkillItem(
                name = "agentmail",
                description = "Email inboxes",
                category = "messaging",
                locked = true,
                enabled = true,
                provenance = "agent",
            ),
            InstalledSkillItem(
                name = "compose-audit",
                description = "Material 3 checks",
                category = "ui",
                locked = false,
                enabled = false,
                provenance = "bundled",
            ),
        )

        assertEquals(2, filterInstalledSkills(sample, "", SkillLocalFilter.ALL).size)
        assertEquals(listOf("agentmail"), filterInstalledSkills(sample, "", SkillLocalFilter.ENABLED).map { it.name })
        assertEquals(listOf("agentmail"), filterInstalledSkills(sample, "", SkillLocalFilter.LOCKED).map { it.name })
        assertEquals(listOf("compose-audit"), filterInstalledSkills(sample, "material", SkillLocalFilter.ALL).map { it.name })
    }
}
