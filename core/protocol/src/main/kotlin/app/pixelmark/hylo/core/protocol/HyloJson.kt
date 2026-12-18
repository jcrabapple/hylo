package app.pixelmark.hylo.core.protocol

import kotlinx.serialization.json.Json

/**
 * Canonical JSON codec for Hermes Gateway Webapp REST and `hermes-gateway-v1` JSON-RPC 2.0 wire frames (D13).
 *
 * - `ignoreUnknownKeys = true`: forward-compatible with newer gateway fields.
 * - `coerceInputValues = true`: coerces explicit `null` inputs (and unknown enum values) back to defaults.
 * - `encodeDefaults = true`: emits required protocol defaults such as `"jsonrpc": "2.0"`.
 * - `explicitNulls = false`: omits optional `null` request properties rather than serializing `null`,
 *   satisfying `tui_gateway`'s strict Pydantic `extra="forbid"` and non-null optional checks.
 */
val HyloJson: Json = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
    encodeDefaults = true
    explicitNulls = false
}
