package app.pixelmark.hylo.ui.common

import androidx.compose.runtime.Immutable

/**
 * Reverse proxy authentication presets supported for HTTPS Hermes Gateway endpoints.
 */
enum class ProxyAuthPreset(val label: String) {
    NONE("None"),
    CLOUDFLARE("Cloudflare"),
    PANGOLIN("Pangolin"),
    CUSTOM("Custom"),
}

/**
 * Single arbitrary header row when [ProxyAuthPreset.CUSTOM] is selected.
 * Redacts [value] in [toString] so secrets never enter logs.
 */
@Immutable
data class CustomHeaderRow(
    val id: Long,
    val name: String = "",
    val value: String = "",
    val valueVisible: Boolean = false,
    val nameError: String? = null,
    val valueError: String? = null,
) {
    override fun toString(): String =
        "CustomHeaderRow(id=$id, name=$name, value=[REDACTED], valueVisible=$valueVisible, " +
            "nameError=$nameError, valueError=$valueError)"
}

/**
 * Immutable form state for configuring reverse proxy authentication headers in Onboarding and
 * Host Control. Redacts all credential values in [toString].
 */
@Immutable
data class ProxyAuthFormState(
    val preset: ProxyAuthPreset = ProxyAuthPreset.NONE,
    val cfClientId: String = "",
    val cfClientSecret: String = "",
    val cfSecretVisible: Boolean = false,
    val cfClientIdError: String? = null,
    val cfClientSecretError: String? = null,
    val pangolinTokenId: String = "",
    val pangolinToken: String = "",
    val pangolinTokenVisible: Boolean = false,
    val pangolinTokenIdError: String? = null,
    val pangolinTokenError: String? = null,
    val customRows: List<CustomHeaderRow> = emptyList(),
    val nextCustomRowId: Long = 1L,
    val generalError: String? = null,
) {
    val hasAnyInput: Boolean
        get() = when (preset) {
            ProxyAuthPreset.NONE -> false
            ProxyAuthPreset.CLOUDFLARE -> cfClientId.isNotBlank() || cfClientSecret.isNotBlank()
            ProxyAuthPreset.PANGOLIN -> pangolinTokenId.isNotBlank() || pangolinToken.isNotBlank()
            ProxyAuthPreset.CUSTOM -> customRows.any { it.name.isNotBlank() || it.value.isNotBlank() }
        }

    fun clearErrors(): ProxyAuthFormState = copy(
        cfClientIdError = null,
        cfClientSecretError = null,
        pangolinTokenIdError = null,
        pangolinTokenError = null,
        customRows = customRows.map { it.copy(nameError = null, valueError = null) },
        generalError = null,
    )

    override fun toString(): String =
        "ProxyAuthFormState(preset=$preset, cfClientId=$cfClientId, cfClientSecret=[REDACTED], " +
            "pangolinTokenId=$pangolinTokenId, pangolinToken=[REDACTED], " +
            "customRowsCount=${customRows.size}, generalError=$generalError)"

    companion object {
        const val CF_CLIENT_ID_HEADER: String = "CF-Access-Client-Id"
        const val CF_CLIENT_SECRET_HEADER: String = "CF-Access-Client-Secret"
        const val PANGOLIN_TOKEN_ID_HEADER: String = "P-Access-Token-Id"
        const val PANGOLIN_TOKEN_HEADER: String = "P-Access-Token"

        private val RESERVED_HEADER_NAMES: Set<String> = setOf(
            "authorization",
            "sec-websocket-protocol",
        )

        /**
         * Reconstructs [ProxyAuthFormState] from persisted vault headers, keeping all secret
         * values masked by default.
         */
        fun fromHeaders(headers: Map<String, String>): ProxyAuthFormState {
            val cleaned = headers.entries
                .mapNotNull { (k, v) ->
                    val name = k.trim()
                    if (name.isEmpty()) null else name to v
                }
            if (cleaned.isEmpty()) {
                return ProxyAuthFormState()
            }

            val lowerMap = linkedMapOf<String, Pair<String, String>>()
            for ((name, value) in cleaned) {
                lowerMap[name.lowercase()] = name to value
            }

            val cfKeys = setOf(CF_CLIENT_ID_HEADER.lowercase(), CF_CLIENT_SECRET_HEADER.lowercase())
            if (lowerMap.keys.all { it in cfKeys }) {
                return ProxyAuthFormState(
                    preset = ProxyAuthPreset.CLOUDFLARE,
                    cfClientId = lowerMap[CF_CLIENT_ID_HEADER.lowercase()]?.second.orEmpty(),
                    cfClientSecret = lowerMap[CF_CLIENT_SECRET_HEADER.lowercase()]?.second.orEmpty(),
                    cfSecretVisible = false,
                )
            }

            val pangolinKeys = setOf(PANGOLIN_TOKEN_ID_HEADER.lowercase(), PANGOLIN_TOKEN_HEADER.lowercase())
            if (lowerMap.keys.all { it in pangolinKeys }) {
                return ProxyAuthFormState(
                    preset = ProxyAuthPreset.PANGOLIN,
                    pangolinTokenId = lowerMap[PANGOLIN_TOKEN_ID_HEADER.lowercase()]?.second.orEmpty(),
                    pangolinToken = lowerMap[PANGOLIN_TOKEN_HEADER.lowercase()]?.second.orEmpty(),
                    pangolinTokenVisible = false,
                )
            }

            var rowId = 1L
            val rows = cleaned.map { (name, value) ->
                CustomHeaderRow(
                    id = rowId++,
                    name = name,
                    value = value,
                    valueVisible = false,
                )
            }
            return ProxyAuthFormState(
                preset = ProxyAuthPreset.CUSTOM,
                customRows = rows,
                nextCustomRowId = rowId,
            )
        }

        fun isReservedHeaderName(name: String): Boolean =
            name.trim().lowercase() in RESERVED_HEADER_NAMES
    }
}

sealed interface ProxyAuthValidationResult {
    data class Valid(val headers: Map<String, String>) : ProxyAuthValidationResult
    data class Invalid(val updatedState: ProxyAuthFormState) : ProxyAuthValidationResult
}

object ProxyAuthValidator {
    /**
     * RFC 7230 HTTP header field-name token characters (`tchar`).
     */
    private fun isValidHeaderTokenChar(ch: Char): Boolean =
        ch in '0'..'9' ||
            ch in 'A'..'Z' ||
            ch in 'a'..'z' ||
            ch in "!#$%&'*+-.^_`|~"

    fun isCleartextHttpUrl(rawUrl: String): Boolean =
        rawUrl.trim().startsWith("http://", ignoreCase = true)

    fun isHttpsUrl(rawUrl: String): Boolean =
        rawUrl.trim().startsWith("https://", ignoreCase = true)

    fun validateHeaderName(rawName: String): String? {
        if (rawName.any { it == '\r' || it == '\n' }) {
            return "Header name must not contain newline characters."
        }
        val trimmed = rawName.trim()
        if (trimmed.isEmpty()) {
            return "Header name must not be blank."
        }
        if (trimmed.equals("Authorization", ignoreCase = true)) {
            return "Authorization is reserved and managed by Hylo."
        }
        if (trimmed.equals("Sec-WebSocket-Protocol", ignoreCase = true)) {
            return "Sec-WebSocket-Protocol is reserved for WebSocket authentication."
        }
        if (trimmed.any { !isValidHeaderTokenChar(it) }) {
            return "Header name contains invalid characters."
        }
        return null
    }

    fun validateHeaderValue(rawValue: String): String? {
        if (rawValue.any { it == '\r' || it == '\n' }) {
            return "Header value must not contain newline characters."
        }
        if (rawValue.trim().isEmpty()) {
            return "Header value must not be blank."
        }
        return null
    }

    /**
     * Validates [state] and builds the header map to transmit/persist.
     *
     * When [isHttps] is `false`, returns [ProxyAuthValidationResult.Valid] with an empty map so
     * proxy headers are never sent over cleartext `http://` endpoints.
     */
    fun validateAndBuild(
        state: ProxyAuthFormState,
        isHttps: Boolean,
    ): ProxyAuthValidationResult {
        if (!isHttps) {
            return ProxyAuthValidationResult.Valid(emptyMap())
        }

        val cleanState = state.clearErrors()
        return when (cleanState.preset) {
            ProxyAuthPreset.NONE -> ProxyAuthValidationResult.Valid(emptyMap())

            ProxyAuthPreset.CLOUDFLARE -> {
                val idError = when {
                    cleanState.cfClientId.any { it == '\r' || it == '\n' } ->
                        "Client ID must not contain newline characters."
                    cleanState.cfClientId.trim().isEmpty() ->
                        "Enter CF-Access-Client-Id."
                    else -> null
                }
                val secretError = when {
                    cleanState.cfClientSecret.any { it == '\r' || it == '\n' } ->
                        "Client secret must not contain newline characters."
                    cleanState.cfClientSecret.trim().isEmpty() ->
                        "Enter CF-Access-Client-Secret."
                    else -> null
                }
                if (idError != null || secretError != null) {
                    ProxyAuthValidationResult.Invalid(
                        cleanState.copy(
                            cfClientIdError = idError,
                            cfClientSecretError = secretError,
                        ),
                    )
                } else {
                    ProxyAuthValidationResult.Valid(
                        linkedMapOf(
                            ProxyAuthFormState.CF_CLIENT_ID_HEADER to cleanState.cfClientId.trim(),
                            ProxyAuthFormState.CF_CLIENT_SECRET_HEADER to cleanState.cfClientSecret.trim(),
                        ),
                    )
                }
            }

            ProxyAuthPreset.PANGOLIN -> {
                val idError = when {
                    cleanState.pangolinTokenId.any { it == '\r' || it == '\n' } ->
                        "Token ID must not contain newline characters."
                    cleanState.pangolinTokenId.trim().isEmpty() ->
                        "Enter P-Access-Token-Id."
                    else -> null
                }
                val tokenError = when {
                    cleanState.pangolinToken.any { it == '\r' || it == '\n' } ->
                        "Token must not contain newline characters."
                    cleanState.pangolinToken.trim().isEmpty() ->
                        "Enter P-Access-Token."
                    else -> null
                }
                if (idError != null || tokenError != null) {
                    ProxyAuthValidationResult.Invalid(
                        cleanState.copy(
                            pangolinTokenIdError = idError,
                            pangolinTokenError = tokenError,
                        ),
                    )
                } else {
                    ProxyAuthValidationResult.Valid(
                        linkedMapOf(
                            ProxyAuthFormState.PANGOLIN_TOKEN_ID_HEADER to cleanState.pangolinTokenId.trim(),
                            ProxyAuthFormState.PANGOLIN_TOKEN_HEADER to cleanState.pangolinToken.trim(),
                        ),
                    )
                }
            }

            ProxyAuthPreset.CUSTOM -> {
                if (cleanState.customRows.isEmpty()) {
                    return ProxyAuthValidationResult.Invalid(
                        cleanState.copy(generalError = "Add at least one custom header or select None."),
                    )
                }
                val seenNames = mutableSetOf<String>()
                var hasErrors = false
                val validatedRows = cleanState.customRows.map { row ->
                    var nameErr = validateHeaderName(row.name)
                    val trimmedName = row.name.trim()
                    if (nameErr == null && !seenNames.add(trimmedName.lowercase())) {
                        nameErr = "Duplicate header name '$trimmedName'."
                    }
                    val valueErr = validateHeaderValue(row.value)
                    if (nameErr != null || valueErr != null) {
                        hasErrors = true
                    }
                    row.copy(nameError = nameErr, valueError = valueErr)
                }
                if (hasErrors) {
                    ProxyAuthValidationResult.Invalid(
                        cleanState.copy(customRows = validatedRows),
                    )
                } else {
                    val result = linkedMapOf<String, String>()
                    for (row in validatedRows) {
                        result[row.name.trim()] = row.value.trim()
                    }
                    ProxyAuthValidationResult.Valid(result)
                }
            }
        }
    }
}

/**
 * Helper reducers for mutating [ProxyAuthFormState] consistently across ViewModels.
 */
object ProxyAuthFormReducer {
    fun selectPreset(state: ProxyAuthFormState, preset: ProxyAuthPreset): ProxyAuthFormState {
        val cleared = state.clearErrors().copy(preset = preset)
        return if (preset == ProxyAuthPreset.CUSTOM && cleared.customRows.isEmpty()) {
            addCustomHeaderRow(cleared)
        } else {
            cleared
        }
    }

    fun updateCfClientId(state: ProxyAuthFormState, value: String): ProxyAuthFormState =
        state.copy(cfClientId = value, cfClientIdError = null, generalError = null)

    fun updateCfClientSecret(state: ProxyAuthFormState, value: String): ProxyAuthFormState =
        state.copy(cfClientSecret = value, cfClientSecretError = null, generalError = null)

    fun toggleCfSecretVisibility(state: ProxyAuthFormState): ProxyAuthFormState =
        state.copy(cfSecretVisible = !state.cfSecretVisible)

    fun updatePangolinTokenId(state: ProxyAuthFormState, value: String): ProxyAuthFormState =
        state.copy(pangolinTokenId = value, pangolinTokenIdError = null, generalError = null)

    fun updatePangolinToken(state: ProxyAuthFormState, value: String): ProxyAuthFormState =
        state.copy(pangolinToken = value, pangolinTokenError = null, generalError = null)

    fun togglePangolinTokenVisibility(state: ProxyAuthFormState): ProxyAuthFormState =
        state.copy(pangolinTokenVisible = !state.pangolinTokenVisible)

    fun addCustomHeaderRow(state: ProxyAuthFormState): ProxyAuthFormState {
        val nextId = state.nextCustomRowId
        return state.copy(
            customRows = state.customRows + CustomHeaderRow(id = nextId),
            nextCustomRowId = nextId + 1L,
            generalError = null,
        )
    }

    fun updateCustomHeaderName(
        state: ProxyAuthFormState,
        rowId: Long,
        name: String,
    ): ProxyAuthFormState = state.copy(
        customRows = state.customRows.map { row ->
            if (row.id == rowId) {
                val inlineError = if (name.isNotEmpty()) {
                    ProxyAuthValidator.validateHeaderName(name)
                } else {
                    null
                }
                row.copy(name = name, nameError = inlineError)
            } else {
                row
            }
        },
        generalError = null,
    )

    fun updateCustomHeaderValue(
        state: ProxyAuthFormState,
        rowId: Long,
        value: String,
    ): ProxyAuthFormState = state.copy(
        customRows = state.customRows.map { row ->
            if (row.id == rowId) {
                val inlineError = if (value.any { it == '\r' || it == '\n' }) {
                    "Header value must not contain newline characters."
                } else {
                    null
                }
                row.copy(value = value, valueError = inlineError)
            } else {
                row
            }
        },
        generalError = null,
    )

    fun toggleCustomHeaderVisibility(
        state: ProxyAuthFormState,
        rowId: Long,
    ): ProxyAuthFormState = state.copy(
        customRows = state.customRows.map { row ->
            if (row.id == rowId) row.copy(valueVisible = !row.valueVisible) else row
        },
    )

    fun removeCustomHeaderRow(
        state: ProxyAuthFormState,
        rowId: Long,
    ): ProxyAuthFormState = state.copy(
        customRows = state.customRows.filterNot { it.id == rowId },
        generalError = null,
    )
}
