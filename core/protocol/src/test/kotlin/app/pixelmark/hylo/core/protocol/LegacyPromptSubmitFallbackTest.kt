package app.pixelmark.hylo.core.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyPromptSubmitFallbackTest {

    @Test
    fun legacyExtraInputDetectionMatchesStockHermesErrors() {
        assertTrue(
            isLegacyPromptSubmitExtraInput(
                4000,
                "invalid params for prompt.submit: submission_id: Extra inputs are not permitted",
            ),
        )
        assertTrue(
            isLegacyPromptSubmitExtraInput(
                JsonRpcErrorCodes.INVALID_PARAMS,
                "invalid params for prompt.submit: clarify_batch: Extra inputs are not permitted",
            ),
        )
        assertFalse(isLegacyPromptSubmitExtraInput(4000, "session not found"))
        assertFalse(
            isLegacyPromptSubmitExtraInput(
                5000,
                "submission_id: Extra inputs are not permitted",
            ),
        )
    }

    @Test
    fun legacyParamsStripCanonicalOnlyFieldsAndKeepLegacyFields() {
        val legacy = CanonicalSubmitParams(
            sessionId = "sess-1",
            profile = "Atlas",
            text = "Yo",
            submissionId = "sub-1",
            inputId = "input-1",
            queued = true,
            clarifyBatch = true,
        ).legacyPromptSubmitParamsOrNull()

        assertEquals("sess-1", legacy?.sessionId)
        assertEquals("Atlas", legacy?.profile)
        assertEquals("Yo", legacy?.text)
        assertEquals(true, legacy?.queued)
        assertNull(legacy?.submissionId)
        assertNull(legacy?.inputId)
        assertNull(legacy?.clarifyBatch)
        assertNull(legacy?.attachments)
    }

    @Test
    fun legacyParamsRefuseToSilentlyDropAttachments() {
        val legacy = CanonicalSubmitParams(
            sessionId = "sess-1",
            text = "see attached",
            submissionId = "sub-1",
            attachments = listOf(CanonicalAttachment(path = "/tmp/a.png", mime = "image/png")),
            clarifyBatch = true,
        ).legacyPromptSubmitParamsOrNull()

        assertNull(legacy)
    }
}
