package app.pixelmark.hylo.core.security

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/**
 * Per-machine secret bundle persisted exclusively in [CredentialVault] (`D11`, `D12`).
 * Never stored in Room entities or logged in cleartext.
 */
@Serializable
data class MachineCredentials(
    val accessToken: String? = null,
    val refreshToken: String? = null,
    val sessionToken: String? = null,
    val expiresAtEpochSeconds: Long? = null,
    val provider: String? = null,
    val userId: String? = null,
    val customHeaders: Map<String, String> = emptyMap(),
    val cloudAgentId: String? = null,
    val portalBaseUrl: String? = null,
    val accountLabel: String? = null,
    val orgId: String? = null,
    val orgName: String? = null,
    val scope: String? = null,
    val inboxBundle: InboxVaultBundle? = null,
) {
    /** Active bearer credential for authenticated REST and `/api/auth/ws-ticket` requests. */
    val bearerToken: String?
        get() = accessToken?.takeIf { it.isNotEmpty() } ?: sessionToken?.takeIf { it.isNotEmpty() }

    val hasAuthCredentials: Boolean
        get() = !bearerToken.isNullOrEmpty() || !refreshToken.isNullOrEmpty()

    override fun toString(): String {
        val redactedHeaders = customHeaders.keys.associateWith { "[REDACTED]" }
        return "MachineCredentials(accessToken=[REDACTED], refreshToken=[REDACTED], sessionToken=[REDACTED], " +
            "expiresAtEpochSeconds=$expiresAtEpochSeconds, provider=$provider, userId=$userId, " +
            "cloudAgentId=$cloudAgentId, portalBaseUrl=$portalBaseUrl, accountLabel=$accountLabel, " +
            "orgId=$orgId, orgName=$orgName, scope=$scope, customHeaders=$redactedHeaders, " +
            "inboxBundle=[REDACTED])"
    }
}

interface CredentialVault {
    suspend fun getCredentials(machineId: String): MachineCredentials?

    suspend fun saveCredentials(machineId: String, credentials: MachineCredentials)

    /**
     * Atomically reads, transforms, and persists credentials for [machineId] inside the vault's
     * write lock. Returning `null` deletes the entry if present.
     */
    suspend fun updateCredentials(
        machineId: String,
        transform: (MachineCredentials?) -> MachineCredentials?,
    ) {
        val existing = getCredentials(machineId)
        val updated = transform(existing)
        if (updated == null) {
            deleteCredentials(machineId)
        } else {
            saveCredentials(machineId, updated)
        }
    }

    suspend fun saveNativeTokens(
        machineId: String,
        accessToken: String,
        refreshToken: String,
        expiresAtEpochSeconds: Long? = null,
        provider: String? = null,
        userId: String? = null,
    )

    suspend fun saveSessionToken(
        machineId: String,
        sessionToken: String,
    )

    suspend fun saveCustomHeaders(
        machineId: String,
        customHeaders: Map<String, String>,
    )

    /**
     * Clears bearer/refresh tokens on terminal `401 session_expired` (`D10`) while preserving
     * any configured proxy custom headers (such as Cloudflare Access headers).
     */
    suspend fun clearAuthTokens(machineId: String)

    suspend fun deleteCredentials(machineId: String)

    suspend fun getNousPortalCredentials(): MachineCredentials? =
        getCredentials(NOUS_PORTAL_ACCOUNT_KEY)

    suspend fun saveNousPortalCredentials(
        accessToken: String,
        refreshToken: String?,
        expiresAtEpochSeconds: Long?,
        portalBaseUrl: String,
        userId: String?,
        accountLabel: String?,
        orgId: String?,
        orgName: String?,
        scope: String?,
    ) {
        updateCredentials(NOUS_PORTAL_ACCOUNT_KEY) { existing ->
            MachineCredentials(
                accessToken = accessToken,
                refreshToken = refreshToken?.takeIf { it.isNotEmpty() } ?: existing?.refreshToken,
                sessionToken = null,
                expiresAtEpochSeconds = expiresAtEpochSeconds,
                provider = NOUS_PORTAL_PROVIDER,
                userId = userId?.takeIf { it.isNotBlank() } ?: existing?.userId,
                customHeaders = existing?.customHeaders.orEmpty(),
                cloudAgentId = null,
                portalBaseUrl = portalBaseUrl,
                accountLabel = accountLabel?.takeIf { it.isNotBlank() } ?: existing?.accountLabel,
                orgId = orgId?.takeIf { it.isNotBlank() } ?: existing?.orgId,
                orgName = orgName?.takeIf { it.isNotBlank() } ?: existing?.orgName,
                scope = scope?.takeIf { it.isNotBlank() } ?: existing?.scope,
            )
        }
    }

    suspend fun updateNousPortalOrg(
        orgId: String?,
        orgName: String?,
    ) {
        updateCredentials(NOUS_PORTAL_ACCOUNT_KEY) { existing ->
            existing?.copy(
                orgId = orgId?.takeIf { it.isNotBlank() } ?: existing.orgId,
                orgName = orgName?.takeIf { it.isNotBlank() } ?: existing.orgName,
            )
        }
    }

    suspend fun clearNousPortalCredentials() {
        deleteCredentials(NOUS_PORTAL_ACCOUNT_KEY)
    }

    suspend fun saveCloudAgentPass(
        machineId: String,
        accessToken: String,
        expiresAtEpochSeconds: Long?,
        cloudAgentId: String,
        portalBaseUrl: String,
        userId: String?,
    ) {
        updateCredentials(machineId) { existing ->
            MachineCredentials(
                accessToken = accessToken,
                refreshToken = null,
                sessionToken = null,
                expiresAtEpochSeconds = expiresAtEpochSeconds,
                provider = NOUS_CLOUD_PASS_PROVIDER,
                userId = userId?.takeIf { it.isNotBlank() } ?: existing?.userId,
                customHeaders = existing?.customHeaders.orEmpty(),
                cloudAgentId = cloudAgentId,
                portalBaseUrl = portalBaseUrl,
            )
        }
    }

    suspend fun getInboxCredentials(machineId: String): InboxVaultBundle? =
        getCredentials(inboxVaultKey(machineId))?.inboxBundle?.takeUnless { it.isEmpty }

    suspend fun saveInboxDeviceToken(
        machineId: String,
        deviceToken: String,
    ) {
        updateInboxCredentials(machineId) { existing ->
            (existing ?: InboxVaultBundle()).copy(deviceToken = deviceToken)
        }
    }

    suspend fun saveInboxCfAccess(
        machineId: String,
        clientId: String,
        clientSecret: String,
    ) {
        updateInboxCredentials(machineId) { existing ->
            (existing ?: InboxVaultBundle()).copy(
                cfAccess = InboxCfAccessCredentials(
                    clientId = clientId,
                    clientSecret = clientSecret,
                ),
            )
        }
    }

    suspend fun clearInboxCfAccess(machineId: String) {
        updateInboxCredentials(machineId) { existing ->
            existing?.copy(cfAccess = null)
        }
    }

    suspend fun saveInboxPushKeys(
        machineId: String,
        pushKeys: InboxPushKeyMaterial,
    ) {
        updateInboxCredentials(machineId) { existing ->
            (existing ?: InboxVaultBundle()).copy(pushKeys = pushKeys)
        }
    }

    suspend fun clearInboxPushKeys(machineId: String) {
        updateInboxCredentials(machineId) { existing ->
            existing?.copy(pushKeys = null)
        }
    }

    suspend fun deleteInboxCredentials(machineId: String) {
        deleteCredentials(inboxVaultKey(machineId))
    }

    companion object {
        const val NOUS_PORTAL_ACCOUNT_KEY: String = "__hylo_nous_portal_account__"
        const val NOUS_PORTAL_PROVIDER: String = "nous"
        const val NOUS_CLOUD_PASS_PROVIDER: String = "nous_cloud"
        const val INTERNAL_KEY_PREFIX: String = "__hylo_"
        const val INBOX_KEY_PREFIX: String = "__hylo_inbox__:"

        fun inboxVaultKey(machineId: String): String = "$INBOX_KEY_PREFIX$machineId"
    }
}

private suspend fun CredentialVault.updateInboxCredentials(
    machineId: String,
    transform: (InboxVaultBundle?) -> InboxVaultBundle?,
) {
    updateCredentials(CredentialVault.inboxVaultKey(machineId)) { existing ->
        val updated = transform(existing?.inboxBundle)
        if (updated == null || updated.isEmpty) {
            null
        } else {
            (existing ?: MachineCredentials()).copy(inboxBundle = updated)
        }
    }
}

/**
 * Thread-safe in-memory [CredentialVault] for deterministic JVM & Robolectric unit tests (`D12`).
 */
class InMemoryCredentialVault : CredentialVault {
    private val mutex = Mutex()
    private val store = LinkedHashMap<String, MachineCredentials>()

    override suspend fun getCredentials(machineId: String): MachineCredentials? =
        mutex.withLock { store[machineId] }

    override suspend fun saveCredentials(machineId: String, credentials: MachineCredentials) {
        mutex.withLock {
            store[machineId] = credentials
        }
    }

    override suspend fun updateCredentials(
        machineId: String,
        transform: (MachineCredentials?) -> MachineCredentials?,
    ) {
        mutex.withLock {
            val updated = transform(store[machineId])
            if (updated == null) {
                store.remove(machineId)
            } else {
                store[machineId] = updated
            }
        }
    }

    override suspend fun saveNativeTokens(
        machineId: String,
        accessToken: String,
        refreshToken: String,
        expiresAtEpochSeconds: Long?,
        provider: String?,
        userId: String?,
    ) {
        updateCredentials(machineId) { existing ->
            MachineCredentials(
                accessToken = accessToken,
                refreshToken = refreshToken,
                sessionToken = null,
                expiresAtEpochSeconds = expiresAtEpochSeconds,
                provider = provider ?: existing?.provider,
                userId = userId ?: existing?.userId,
                customHeaders = existing?.customHeaders.orEmpty(),
            )
        }
    }

    override suspend fun saveSessionToken(
        machineId: String,
        sessionToken: String,
    ) {
        mutex.withLock {
            val existing = store[machineId]
            store[machineId] = MachineCredentials(
                accessToken = null,
                refreshToken = null,
                sessionToken = sessionToken,
                expiresAtEpochSeconds = null,
                provider = "session-token",
                userId = existing?.userId,
                customHeaders = existing?.customHeaders.orEmpty(),
            )
        }
    }

    override suspend fun saveCustomHeaders(
        machineId: String,
        customHeaders: Map<String, String>,
    ) {
        mutex.withLock {
            val existing = store[machineId] ?: MachineCredentials()
            store[machineId] = existing.copy(customHeaders = customHeaders.toMap())
        }
    }

    override suspend fun clearAuthTokens(machineId: String) {
        mutex.withLock {
            val existing = store[machineId] ?: return@withLock
            if (existing.customHeaders.isEmpty()) {
                store.remove(machineId)
            } else {
                store[machineId] = MachineCredentials(customHeaders = existing.customHeaders)
            }
        }
    }

    override suspend fun deleteCredentials(machineId: String) {
        mutex.withLock {
            store.remove(machineId)
            if (!machineId.startsWith(CredentialVault.INTERNAL_KEY_PREFIX)) {
                store.remove(CredentialVault.inboxVaultKey(machineId))
            }
        }
    }
}
