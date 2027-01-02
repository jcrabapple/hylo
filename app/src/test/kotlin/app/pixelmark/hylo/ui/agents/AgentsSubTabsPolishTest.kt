package app.pixelmark.hylo.ui.agents

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import app.pixelmark.hylo.core.protocol.InstalledSkillItem
import app.pixelmark.hylo.core.protocol.MoaModelSlot

class AgentsSubTabsPolishTest {

    @Test
    fun formatModelSlotDisplay_avoidsDuplicateProviderPrefix() {
        assertEquals("", formatModelSlotDisplay("", ""))
        assertEquals("gpt-4.1", formatModelSlotDisplay("", "gpt-4.1"))
        assertEquals("openrouter / anthropic/claude-sonnet-4", formatModelSlotDisplay("openrouter", "anthropic/claude-sonnet-4"))
        assertEquals("gemini/gemini-2.5-pro", formatModelSlotDisplay("gemini", "gemini/gemini-2.5-pro"))
    }

    @Test
    fun formatAdvancedRoutingSummary_usesPlainCopyWithoutMoaShorthand() {
        val summary = formatAdvancedRoutingSummary(
            customAuxiliaryCount = 2,
            synthesisEnabled = true,
            fallbackCount = 1,
            credentialKeyCount = 3,
        )
        assertEquals("2 custom aux · Synthesis on · 1 fallback · 3 keys", summary)
        assertFalse(summary.contains("MoA", ignoreCase = true))

        val emptySummary = formatAdvancedRoutingSummary(
            customAuxiliaryCount = 0,
            synthesisEnabled = false,
            fallbackCount = 0,
            credentialKeyCount = 1,
        )
        assertEquals("Default aux · Synthesis off · 0 fallbacks · 1 key", emptySummary)
    }

    @Test
    fun moaReferenceModelHelpers_addDeduplicateToggleAndRemove() {
        val initial = listOf(MoaModelSlot(provider = "openai", model = "gpt-4.1", enabled = false))
        val reEnabled = addMoaReferenceModel(initial, "openai", "gpt-4.1")
        assertEquals(1, reEnabled.size)
        assertTrue(reEnabled[0].enabled)

        val added = addMoaReferenceModel(reEnabled, "google", "gemini-2.5-pro")
        assertEquals(2, added.size)
        assertEquals("google", added[1].provider)
        assertEquals("gemini-2.5-pro", added[1].model)
        assertTrue(added[1].enabled)

        val toggled = toggleMoaReferenceModel(added, index = 1, enabled = false)
        assertFalse(toggled[1].enabled)

        val removed = removeMoaReferenceModel(toggled, index = 0)
        assertEquals(1, removed.size)
        assertEquals("gemini-2.5-pro", removed[0].model)
    }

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
