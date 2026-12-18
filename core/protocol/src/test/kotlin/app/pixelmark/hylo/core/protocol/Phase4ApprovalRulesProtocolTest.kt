package app.pixelmark.hylo.core.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase4ApprovalRulesProtocolTest {

    @Test
    fun `approval rules list decodes string and object tier0_summary and falls back when empty`() {
        val mixedJson = """
            {
              "profile": "research",
              "tier0_summary": [
                "Never read credential stores (.env, ~/.ssh)",
                {"label": "Destructive disk commands", "description": "Blocks mkfs and rm -rf /"}
              ],
              "rules": [
                {
                  "id": "rule-net-gh",
                  "effect": "always_allow",
                  "kind": "network",
                  "host": "api.github.com",
                  "context": "background_routine",
                  "label": "Allow GitHub API in routines",
                  "enabled": true,
                  "expires_at": "2027-01-01"
                },
                {
                  "id": "rule-fs-notes",
                  "effect": "always_allow",
                  "kind": "access",
                  "access": "read_write",
                  "path_glob": "~/notes/**",
                  "context": "interactive",
                  "label": "Edit workspace notes",
                  "enabled": false
                }
              ]
            }
        """.trimIndent()
        val parsed = HyloJson.decodeFromString(ApprovalRulesListResponse.serializer(), mixedJson)
        assertEquals(2, parsed.rules.size)
        assertEquals(
            listOf(
                "Never read credential stores (.env, ~/.ssh)",
                "Destructive disk commands — Blocks mkfs and rm -rf /",
            ),
            parsed.resolvedTier0Summary(),
        )
        assertEquals("NETWORK api.github.com", parsed.rules[0].scopeSummary())
        assertEquals("Routines", parsed.rules[0].contextDisplayLabel())
        assertEquals("ACCESS ~/notes/** (read & write)", parsed.rules[1].scopeSummary())
        assertEquals("Interactive", parsed.rules[1].contextDisplayLabel())
        assertFalse(parsed.rules[1].enabled)

        val emptyTier0 = HyloJson.decodeFromString(
            ApprovalRulesListResponse.serializer(),
            """{"rules": []}""",
        )
        assertEquals(DEFAULT_TIER0_PROTECTED_FLOOR, emptyTier0.resolvedTier0Summary())
    }

    @Test
    fun `compile response decodes proposed_rules warnings and rejected_tier0`() {
        val compileJson = """
            {
              "proposed_rules": [
                {
                  "id": "",
                  "effect": "always_allow",
                  "kind": "access",
                  "access": "read",
                  "path_glob": "~/notes/**",
                  "context": "any",
                  "label": "Read personal notes",
                  "enabled": true
                }
              ],
              "warnings": ["Broad glob applies in both interactive chats and routines."],
              "rejected_tier0": [
                "Cannot allow reading ~/.ssh/id_rsa (Tier 0 credential protection)",
                {"rule": "Allow reading .env", "reason": "Secret files stay Tier 0 protected"}
              ]
            }
        """.trimIndent()
        val parsed = HyloJson.decodeFromString(ApprovalRuleCompileResponse.serializer(), compileJson)
        assertEquals(1, parsed.proposedRules.size)
        assertEquals("ACCESS ~/notes/** (read)", parsed.proposedRules.first().scopeSummary())
        assertEquals(listOf("Broad glob applies in both interactive chats and routines."), parsed.warnings)
        assertEquals(
            listOf(
                "Cannot allow reading ~/.ssh/id_rsa (Tier 0 credential protection)",
                "Secret files stay Tier 0 protected",
            ),
            parsed.resolvedRejectedTier0(),
        )
    }

    @Test
    fun `simulate response handles numeric and string tiers plus tier0 block`() {
        val numericTier = HyloJson.decodeFromString(
            ApprovalRuleSimulateResponse.serializer(),
            """{"tier": 0, "effect": "deny", "reason": "Credential store access is Tier 0 blocked.", "tier0_blocked": true}""",
        )
        assertEquals("0", numericTier.tier)
        assertTrue(numericTier.tier0Blocked)
        assertEquals("Blocked (Tier 0)", numericTier.resolvedDecisionLabel())

        val stringTier = HyloJson.decodeFromString(
            ApprovalRuleSimulateResponse.serializer(),
            """{"tier": "tier_1", "effect": "always_allow", "matched_rule_id": "r-1", "matched_rule_label": "Allow GitHub API", "reason": "Matched standing rule"}""",
        )
        assertEquals("tier_1", stringTier.tier)
        assertEquals("Always Allow", stringTier.resolvedDecisionLabel())
    }

    @Test
    fun `standingRuleScopeSummary formats network access and command scopes cleanly`() {
        val networkParams = ApprovalRequestParams(
            kind = ApprovalKind.NETWORK,
            host = "api.github.com",
        )
        assertEquals("NETWORK api.github.com for @research", networkParams.standingRuleScopeSummary("research"))

        val accessReadParams = ApprovalRequestParams(
            kind = ApprovalKind.ACCESS,
            path = "~/notes",
            access = ApprovalAccessLevel.READ,
        )
        assertEquals("ACCESS ~/notes (read) for @coder", accessReadParams.standingRuleScopeSummary("coder"))

        val accessWriteParams = ApprovalRequestParams(
            kind = ApprovalKind.ACCESS,
            path = "~/docs/draft.md",
            access = ApprovalAccessLevel.READ_WRITE,
        )
        assertEquals(
            "ACCESS ~/docs/draft.md (read & write) for @default",
            accessWriteParams.standingRuleScopeSummary("  "),
        )

        val commandParams = ApprovalRequestParams(
            kind = ApprovalKind.COMMAND,
            command = "pytest -q",
        )
        assertEquals("COMMAND pytest -q for @qa", commandParams.standingRuleScopeSummary("qa"))
    }
}
