package app.pixelmark.hylo.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProxyAuthConfigTest {

    @Test
    fun cloudflarePreset_mapsToRequiredHeaderPair() {
        val form = ProxyAuthFormState(
            preset = ProxyAuthPreset.CLOUDFLARE,
            cfClientId = "  cf-id-123  ",
            cfClientSecret = "  cf-secret-xyz  ",
        )
        val result = ProxyAuthValidator.validateAndBuild(form, isHttps = true)
        assertTrue(result is ProxyAuthValidationResult.Valid)
        val headers = (result as ProxyAuthValidationResult.Valid).headers
        assertEquals(
            mapOf(
                "CF-Access-Client-Id" to "cf-id-123",
                "CF-Access-Client-Secret" to "cf-secret-xyz",
            ),
            headers,
        )
    }

    @Test
    fun pangolinPreset_mapsToRequiredHeaderPair() {
        val form = ProxyAuthFormState(
            preset = ProxyAuthPreset.PANGOLIN,
            pangolinTokenId = "ptok_9f3a8c21",
            pangolinToken = "psec_super_secret",
        )
        val result = ProxyAuthValidator.validateAndBuild(form, isHttps = true)
        assertTrue(result is ProxyAuthValidationResult.Valid)
        val headers = (result as ProxyAuthValidationResult.Valid).headers
        assertEquals(
            mapOf(
                "P-Access-Token-Id" to "ptok_9f3a8c21",
                "P-Access-Token" to "psec_super_secret",
            ),
            headers,
        )
    }

    @Test
    fun customHeaders_rejectsBlankNewlinesAndReservedHeaders() {
        val form = ProxyAuthFormState(
            preset = ProxyAuthPreset.CUSTOM,
            customRows = listOf(
                CustomHeaderRow(id = 1L, name = "   ", value = "val1"),
                CustomHeaderRow(id = 2L, name = "Authorization", value = "Bearer nope"),
                CustomHeaderRow(id = 3L, name = "sec-websocket-protocol", value = "proto"),
                CustomHeaderRow(id = 4L, name = "X-Bad\nHeader", value = "val4"),
                CustomHeaderRow(id = 5L, name = "X-Good", value = "bad\r\nvalue"),
            ),
        )
        val result = ProxyAuthValidator.validateAndBuild(form, isHttps = true)
        assertTrue(result is ProxyAuthValidationResult.Invalid)
        val rows = (result as ProxyAuthValidationResult.Invalid).updatedState.customRows
        assertNotNull(rows[0].nameError)
        assertTrue(rows[0].nameError!!.contains("blank", ignoreCase = true))
        assertNotNull(rows[1].nameError)
        assertTrue(rows[1].nameError!!.contains("Authorization", ignoreCase = true))
        assertNotNull(rows[2].nameError)
        assertTrue(rows[2].nameError!!.contains("Sec-WebSocket-Protocol", ignoreCase = true))
        assertNotNull(rows[3].nameError)
        assertTrue(rows[3].nameError!!.contains("newline", ignoreCase = true))
        assertNotNull(rows[4].valueError)
        assertTrue(rows[4].valueError!!.contains("newline", ignoreCase = true))
    }

    @Test
    fun nonHttpsEndpoint_returnsEmptyHeadersEvenWhenPresetConfigured() {
        val form = ProxyAuthFormState(
            preset = ProxyAuthPreset.PANGOLIN,
            pangolinTokenId = "ptok_123",
            pangolinToken = "secret_abc",
        )
        val result = ProxyAuthValidator.validateAndBuild(form, isHttps = false)
        assertTrue(result is ProxyAuthValidationResult.Valid)
        assertTrue((result as ProxyAuthValidationResult.Valid).headers.isEmpty())
    }

    @Test
    fun fromHeaders_detectsPresetsAndMasksSecretsByDefault() {
        val cfForm = ProxyAuthFormState.fromHeaders(
            mapOf(
                "CF-Access-Client-Id" to "cf-id",
                "CF-Access-Client-Secret" to "cf-secret-value",
            ),
        )
        assertEquals(ProxyAuthPreset.CLOUDFLARE, cfForm.preset)
        assertEquals("cf-id", cfForm.cfClientId)
        assertEquals("cf-secret-value", cfForm.cfClientSecret)
        assertFalse(cfForm.cfSecretVisible)
        assertFalse(cfForm.toString().contains("cf-secret-value"))

        val pangolinForm = ProxyAuthFormState.fromHeaders(
            mapOf(
                "P-Access-Token-Id" to "ptok_1",
                "P-Access-Token" to "pangolin-secret-value",
            ),
        )
        assertEquals(ProxyAuthPreset.PANGOLIN, pangolinForm.preset)
        assertEquals("ptok_1", pangolinForm.pangolinTokenId)
        assertEquals("pangolin-secret-value", pangolinForm.pangolinToken)
        assertFalse(pangolinForm.pangolinTokenVisible)
        assertFalse(pangolinForm.toString().contains("pangolin-secret-value"))

        val customForm = ProxyAuthFormState.fromHeaders(
            mapOf("X-Authelia-Token" to "authelia-secret-value"),
        )
        assertEquals(ProxyAuthPreset.CUSTOM, customForm.preset)
        assertEquals(1, customForm.customRows.size)
        assertEquals("X-Authelia-Token", customForm.customRows.single().name)
        assertEquals("authelia-secret-value", customForm.customRows.single().value)
        assertFalse(customForm.customRows.single().valueVisible)
        assertFalse(customForm.customRows.single().toString().contains("authelia-secret-value"))
    }
}
