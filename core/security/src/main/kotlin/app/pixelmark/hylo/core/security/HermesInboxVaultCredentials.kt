package app.pixelmark.hylo.core.security

import kotlinx.serialization.Serializable

/**
 * Per-machine Cloudflare Access service-token credentials for `hermes-inbox` endpoints.
 * Persisted exclusively in [CredentialVault] (AES-256-GCM at rest).
 */
@Serializable
data class InboxCfAccessCredentials(
    val clientId: String,
    val clientSecret: String,
) {
    override fun toString(): String =
        "InboxCfAccessCredentials(clientId=$clientId, clientSecret=[REDACTED])"
}

/**
 * Per-machine Web Push (RFC 8291 / ECDH P-256 + 16-byte auth secret) key material for
 * `hermes-inbox` push delivery. Persisted exclusively in [CredentialVault] (AES-256-GCM at rest).
 */
@Serializable
data class InboxPushKeyMaterial(
    val privateKeyPkcs8Base64: String,
    val publicKeyRawBase64: String,
    val authSecretBase64: String,
) {
    override fun toString(): String =
        "InboxPushKeyMaterial(privateKeyPkcs8Base64=[REDACTED], " +
            "publicKeyRawBase64=$publicKeyRawBase64, authSecretBase64=[REDACTED])"
}

/**
 * Per-machine `hermes-inbox` secret bundle persisted under `"__hylo_inbox__:$machineId"` in
 * [CredentialVault]. Never stored in Room entities or logged in cleartext.
 */
@Serializable
data class InboxVaultBundle(
    val deviceToken: String? = null,
    val cfAccess: InboxCfAccessCredentials? = null,
    val pushKeys: InboxPushKeyMaterial? = null,
) {
    val isEmpty: Boolean
        get() = deviceToken == null && cfAccess == null && pushKeys == null

    override fun toString(): String =
        "InboxVaultBundle(deviceToken=[REDACTED], cfAccess=$cfAccess, pushKeys=$pushKeys)"
}
