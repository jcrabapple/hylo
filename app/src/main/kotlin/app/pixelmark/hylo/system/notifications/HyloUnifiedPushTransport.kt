package app.pixelmark.hylo.system.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import app.pixelmark.hylo.core.database.dao.HermesInboxDao
import app.pixelmark.hylo.core.database.dao.MachineDao
import app.pixelmark.hylo.core.database.entity.InboxSeenDeliveryEntity
import app.pixelmark.hylo.core.database.entity.InboxServerEntity
import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.network.HermesGatewayRestClient
import app.pixelmark.hylo.core.network.demo.DemoModeConstants
import app.pixelmark.hylo.core.network.di.GatewayEngineScope
import app.pixelmark.hylo.core.network.inbox.HermesInboxApiClient
import app.pixelmark.hylo.core.network.inbox.HermesInboxJson
import app.pixelmark.hylo.core.network.inbox.InboxPushPayloadDto
import app.pixelmark.hylo.core.network.inbox.InboxPushRegistrationRequest
import app.pixelmark.hylo.core.network.inbox.InboxServerConfig
import app.pixelmark.hylo.core.network.inbox.WebPushCrypto
import app.pixelmark.hylo.core.network.registerPush
import app.pixelmark.hylo.core.network.unregisterPush
import app.pixelmark.hylo.core.protocol.GatewayPushPayloadDto
import app.pixelmark.hylo.core.protocol.GatewayPushRegistrationRequest
import app.pixelmark.hylo.core.protocol.HyloJson
import app.pixelmark.hylo.core.security.CredentialVault
import app.pixelmark.hylo.core.security.InboxPushKeyMaterial
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared zero-dependency UnifiedPush transport (ntfy / Sunup / NextPush) enabled across
 * both `play` and `foss` flavors without Google Play Services or a foreground service.
 *
 * Security invariants:
 * - Random 128-bit per-install instance token verified in constant time.
 * - API 34+ `sentFromPackage` verified against configured distributor package.
 * - Strict HTTPS endpoint validation rejecting non-HTTPS, userinfo, fragments, and >1000-char URLs.
 * - Device-first irreversible revoke ([unregisterDistributor]) clears local auth state immediately.
 */
@Singleton
class HyloUnifiedPushTransport @Inject constructor() : InboxPushTransport {

    override val isSupported: Boolean = true

    override fun findInstalledDistributors(context: Context): List<String> = runCatching {
        val intent = Intent(ACTION_REGISTER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.queryBroadcastReceivers(
                intent,
                PackageManager.ResolveInfoFlags.of(0L),
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.queryBroadcastReceivers(intent, 0)
        }
        resolved
            .mapNotNull { info ->
                info.activityInfo?.packageName?.trim()?.takeIf { pkg ->
                    pkg.isNotEmpty() && pkg != context.packageName
                }
            }
            .distinct()
    }.getOrDefault(emptyList())

    override fun readConfiguredDistributor(context: Context): String? =
        Companion.readConfiguredDistributor(context)

    override fun registerDistributor(
        context: Context,
        machineId: String,
        distributorPackage: String?,
    ): Boolean {
        val cleanMachineId = machineId.trim()
        if (cleanMachineId.isEmpty() || DemoModeConstants.isDemoMachineId(cleanMachineId)) return false
        val target = distributorPackage?.trim()?.takeIf { it.isNotEmpty() }
            ?: readConfiguredDistributor(context)
            ?: findInstalledDistributors(context).firstOrNull()
            ?: return false
        val token = getOrCreateInstanceToken(context)
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putString(KEY_DISTRIBUTOR, target)
            putString(KEY_MACHINE_ID, cleanMachineId)
        }
        val intent = Intent(ACTION_REGISTER).apply {
            setPackage(target)
            putExtra(EXTRA_APPLICATION, context.packageName)
            putExtra(EXTRA_TOKEN, token)
        }
        return runCatching {
            context.sendBroadcast(intent)
            true
        }.getOrDefault(false)
    }

    override fun unregisterDistributor(
        context: Context,
        distributorPackage: String?,
    ) {
        val token = readStoredToken(context)
        val target = distributorPackage?.trim()?.takeIf { it.isNotEmpty() }
            ?: readConfiguredDistributor(context)
        clearAuthState(context)
        if (token.isNullOrBlank() || target.isNullOrBlank()) return
        val intent = Intent(ACTION_UNREGISTER).apply {
            setPackage(target)
            putExtra(EXTRA_TOKEN, token)
        }
        runCatching { context.sendBroadcast(intent) }
    }

    companion object {
        const val ACTION_REGISTER: String = "org.unifiedpush.android.distributor.REGISTER"
        const val ACTION_UNREGISTER: String = "org.unifiedpush.android.distributor.UNREGISTER"
        const val ACTION_NEW_ENDPOINT: String = "org.unifiedpush.android.connector.NEW_ENDPOINT"
        const val ACTION_MESSAGE: String = "org.unifiedpush.android.connector.MESSAGE"
        const val ACTION_UNREGISTERED: String = "org.unifiedpush.android.connector.UNREGISTERED"
        const val ACTION_REGISTRATION_FAILED: String = "org.unifiedpush.android.connector.REGISTRATION_FAILED"

        const val EXTRA_APPLICATION: String = "application"
        const val EXTRA_TOKEN: String = "token"
        const val EXTRA_ENDPOINT: String = "endpoint"
        const val EXTRA_BYTES_MESSAGE: String = "bytesMessage"
        const val EXTRA_MESSAGE: String = "message"

        private const val PREFS_NAME: String = "hylo_inbox_unifiedpush_auth"
        private const val KEY_TOKEN: String = "instance_token"
        private const val KEY_DISTRIBUTOR: String = "distributor_package"
        private const val KEY_MACHINE_ID: String = "machine_id"
        private const val KEY_GATEWAY_DEVICE_ID: String = "gateway_device_id"
        private const val KEY_REGISTERED_ENDPOINT: String = "registered_endpoint"
        private const val KEY_PUSH_REGISTERED: String = "push_registered"
        private const val TOKEN_BYTE_LENGTH: Int = 16
        internal const val RECEIVER_TIMEOUT_MS: Long = 8_000L

        fun readStoredToken(context: Context): String? =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_TOKEN, null)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        fun readConfiguredDistributor(context: Context): String? =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_DISTRIBUTOR, null)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        fun readConfiguredMachineId(context: Context): String? =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_MACHINE_ID, null)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        fun isPushRegistered(context: Context): Boolean =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_PUSH_REGISTERED, false)

        fun readRegisteredEndpoint(context: Context): String? =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_REGISTERED_ENDPOINT, null)
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

        internal fun getOrCreateInstanceToken(context: Context): String {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(KEY_TOKEN, null)?.trim()?.takeIf { it.isNotEmpty() }
            if (existing != null) return existing
            val raw = ByteArray(TOKEN_BYTE_LENGTH).also { SecureRandom().nextBytes(it) }
            val hex = raw.joinToString(separator = "") { byte -> "%02x".format(byte) }
            prefs.edit { putString(KEY_TOKEN, hex) }
            return hex
        }

        internal fun getOrCreateGatewayDeviceId(context: Context): String {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val existing = prefs.getString(KEY_GATEWAY_DEVICE_ID, null)?.trim()?.takeIf { it.isNotEmpty() }
            if (existing != null) return existing
            val generated = "hylo-${UUID.randomUUID()}"
            prefs.edit { putString(KEY_GATEWAY_DEVICE_ID, generated) }
            return generated
        }

        internal fun markPushRegistrationState(
            context: Context,
            registered: Boolean,
            endpoint: String? = null,
        ) {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                putBoolean(KEY_PUSH_REGISTERED, registered)
                if (registered && !endpoint.isNullOrBlank()) {
                    putString(KEY_REGISTERED_ENDPOINT, endpoint)
                } else {
                    remove(KEY_REGISTERED_ENDPOINT)
                }
            }
        }

        internal fun clearAuthState(context: Context) {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                remove(KEY_TOKEN)
                remove(KEY_DISTRIBUTOR)
                remove(KEY_MACHINE_ID)
                remove(KEY_REGISTERED_ENDPOINT)
                putBoolean(KEY_PUSH_REGISTERED, false)
            }
        }

        fun isAuthorizedBroadcast(
            expectedToken: String?,
            expectedDistributor: String?,
            receivedToken: String?,
            senderPackage: String?,
        ): Boolean = InboxUnifiedPushValidator.isAuthorizedBroadcast(
            expectedToken = expectedToken,
            expectedDistributor = expectedDistributor,
            receivedToken = receivedToken,
            senderPackage = senderPackage,
        )

        fun isValidHttpsEndpoint(endpoint: String): Boolean =
            InboxUnifiedPushValidator.isValidHttpsEndpoint(endpoint)
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class HyloUnifiedPushTransportModule {

    @Binds
    @Singleton
    abstract fun bindInboxPushTransport(
        impl: HyloUnifiedPushTransport,
    ): InboxPushTransport
}

/**
 * Shared exported UnifiedPush connector [BroadcastReceiver] used by both `play` and `foss`.
 *
 * Strictly validates the 128-bit per-install instance token in constant time and API 34+
 * `sentFromPackage` before touching Room, Keystore, or network.
 *
 * Routes:
 * - Decrypted RFC 8291 Gateway events (chat replies, tool approvals, routine alerts) -> [HyloLiveUpdateManager]
 * - 49-byte HMAC-SHA256 Gateway wake-tickle frames -> expedited [InboxSyncTrigger.enqueueGatewayWakeSync]
 * - Decrypted RFC 8291 Hermes Inbox events -> [InboxNotificationPoster] + [InboxSyncTrigger.enqueueDeltaSync]
 * - 49-byte HMAC-SHA256 Hermes Inbox wake-tickle frames -> [InboxSyncTrigger.enqueueDeltaSync]
 */
@AndroidEntryPoint
class HyloUnifiedPushReceiver : BroadcastReceiver() {

    @Inject
    lateinit var machineDao: MachineDao

    @Inject
    lateinit var hermesInboxDao: HermesInboxDao

    @Inject
    lateinit var credentialVault: CredentialVault

    @Inject
    lateinit var gatewayRestClient: HermesGatewayRestClient

    @Inject
    lateinit var liveUpdateManager: HyloLiveUpdateManager

    @Inject
    @GatewayEngineScope
    lateinit var engineScope: CoroutineScope

    internal var apiClient: HermesInboxApiClient = HermesInboxApiClient()

    internal var clockMs: () -> Long = { System.currentTimeMillis() }

    override fun onReceive(context: Context, intent: Intent) {
        val expectedToken = HyloUnifiedPushTransport.readStoredToken(context)
        val expectedDistributor = HyloUnifiedPushTransport.readConfiguredDistributor(context)
        val receivedToken = intent.getStringExtra(HyloUnifiedPushTransport.EXTRA_TOKEN)
        val senderPackage = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            sentFromPackage
        } else {
            null
        }
        if (!HyloUnifiedPushTransport.isAuthorizedBroadcast(
                expectedToken = expectedToken,
                expectedDistributor = expectedDistributor,
                receivedToken = receivedToken,
                senderPackage = senderPackage,
            )
        ) {
            return
        }

        val pendingResult = goAsync()
        engineScope.launch {
            try {
                withTimeoutOrNull(HyloUnifiedPushTransport.RECEIVER_TIMEOUT_MS) {
                    handleAuthorizedIntent(context, intent)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal suspend fun handleAuthorizedIntent(
        context: Context,
        intent: Intent,
    ): Boolean = when (intent.action) {
        HyloUnifiedPushTransport.ACTION_NEW_ENDPOINT -> handleNewEndpoint(context, intent)
        HyloUnifiedPushTransport.ACTION_MESSAGE -> handleMessage(context, intent)
        HyloUnifiedPushTransport.ACTION_UNREGISTERED -> handleUnregistered(context, clearAuth = true)
        HyloUnifiedPushTransport.ACTION_REGISTRATION_FAILED -> handleUnregistered(context, clearAuth = false)
        else -> false
    }

    private suspend fun resolveTargetMachineId(context: Context): String? {
        val configuredMachineId = HyloUnifiedPushTransport.readConfiguredMachineId(context)
        if (!configuredMachineId.isNullOrBlank()) return configuredMachineId
        if (::machineDao.isInitialized) {
            machineDao.getPrimaryMachine()?.machineId?.takeIf { it.isNotBlank() }?.let { return it }
        }
        if (::hermesInboxDao.isInitialized) {
            hermesInboxDao.listServers().firstOrNull()?.machineId?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    private suspend fun resolveTargetMachine(machineId: String): MachineEntity? {
        if (!::machineDao.isInitialized) return null
        return machineDao.getMachineById(machineId) ?: machineDao.getPrimaryMachine()
    }

    private suspend fun resolveTargetInboxServer(machineId: String): InboxServerEntity? {
        if (!::hermesInboxDao.isInitialized) return null
        return hermesInboxDao.getServer(machineId) ?: hermesInboxDao.listServers().firstOrNull()
    }

    private suspend fun handleNewEndpoint(
        context: Context,
        intent: Intent,
    ): Boolean {
        val endpoint = intent.getStringExtra(HyloUnifiedPushTransport.EXTRA_ENDPOINT)?.trim().orEmpty()
        if (!HyloUnifiedPushTransport.isValidHttpsEndpoint(endpoint)) return false

        val machineId = resolveTargetMachineId(context) ?: return false
        if (DemoModeConstants.isDemoMachineId(machineId)) return false

        val machine = resolveTargetMachine(machineId)
        val server = resolveTargetInboxServer(machineId)
        if (machine == null && server == null) return false

        val bundle = credentialVault.getInboxCredentials(machineId)
        val keyMaterial = bundle?.pushKeys ?: run {
            val generated = WebPushCrypto.generateKeyMaterial()
            val stored = InboxPushKeyMaterial(
                privateKeyPkcs8Base64 = WebPushCrypto.encodeBase64Url(generated.privateKeyPkcs8),
                publicKeyRawBase64 = generated.p256dhBase64Url,
                authSecretBase64 = generated.authBase64Url,
            )
            credentialVault.saveInboxPushKeys(machineId, stored)
            stored
        }

        val publicKeyBytes = runCatching { decodeBase64Flexible(keyMaterial.publicKeyRawBase64) }
            .getOrNull() ?: return false
        val authSecretBytes = runCatching { decodeBase64Flexible(keyMaterial.authSecretBase64) }
            .getOrNull() ?: return false
        val p256dhBase64Url = WebPushCrypto.encodeBase64Url(publicKeyBytes)
        val authBase64Url = WebPushCrypto.encodeBase64Url(authSecretBytes)
        val gatewayDeviceId = server?.deviceId?.takeIf { it.isNotBlank() }
            ?: HyloUnifiedPushTransport.getOrCreateGatewayDeviceId(context)

        var gatewayRegistered = false
        if (
            machine != null &&
            machine.baseUrl.isNotBlank() &&
            !DemoModeConstants.isDemoMachineId(machine.machineId) &&
            ::gatewayRestClient.isInitialized
        ) {
            gatewayRegistered = try {
                gatewayRestClient.registerPush(
                    machine = machine,
                    request = GatewayPushRegistrationRequest(
                        transport = GatewayPushRegistrationRequest.TRANSPORT_UNIFIED_PUSH,
                        endpoint = endpoint,
                        p256dh = p256dhBase64Url,
                        auth = authBase64Url,
                        deviceId = gatewayDeviceId,
                    ),
                )
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                false
            }
        }

        var inboxRegistered = false
        if (server != null && server.serverUrl.isNotBlank() && server.deviceId.isNotBlank()) {
            val serverConfig = InboxServerConfig(
                baseUrl = server.serverUrl,
                bearerToken = bundle?.deviceToken,
                cfAccessClientId = bundle?.cfAccess?.clientId,
                cfAccessClientSecret = bundle?.cfAccess?.clientSecret,
                allowInsecureLanHttp = server.allowInsecureLanHttp,
            )
            inboxRegistered = try {
                apiClient.registerPush(
                    deviceId = server.deviceId,
                    push = InboxPushRegistrationRequest(
                        transport = "unifiedpush",
                        endpoint = endpoint,
                        p256dh = p256dhBase64Url,
                        auth = authBase64Url,
                    ),
                    serverConfig = serverConfig,
                )
                val distributor = HyloUnifiedPushTransport.readConfiguredDistributor(context)
                    ?: server.pushDistributor
                hermesInboxDao.upsertServer(
                    server.copy(
                        pushEnabled = true,
                        pushDistributor = distributor,
                    ),
                )
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                false
            }
        }

        val anyRegistered = gatewayRegistered || inboxRegistered
        if (anyRegistered) {
            HyloUnifiedPushTransport.markPushRegistrationState(
                context = context,
                registered = true,
                endpoint = endpoint,
            )
        }
        return anyRegistered
    }

    private suspend fun handleMessage(
        context: Context,
        intent: Intent,
    ): Boolean {
        val raw = intent.getByteArrayExtra(HyloUnifiedPushTransport.EXTRA_BYTES_MESSAGE)
            ?: intent.getStringExtra(HyloUnifiedPushTransport.EXTRA_MESSAGE)
                ?.toByteArray(Charsets.ISO_8859_1)
            ?: return false
        if (raw.isEmpty()) return false

        val machineId = resolveTargetMachineId(context) ?: return false
        if (DemoModeConstants.isDemoMachineId(machineId)) return false
        val pushKeys = credentialVault.getInboxCredentials(machineId)?.pushKeys ?: return false

        val privateKeyPkcs8 = runCatching { decodeBase64Flexible(pushKeys.privateKeyPkcs8Base64) }
            .getOrNull() ?: return false
        val publicKeyUncompressed = runCatching { decodeBase64Flexible(pushKeys.publicKeyRawBase64) }
            .getOrNull() ?: return false
        val authSecret = runCatching { decodeBase64Flexible(pushKeys.authSecretBase64) }
            .getOrNull() ?: return false

        val nowMs = clockMs()

        // Tier B: 49-byte stdlib HMAC-SHA256 wake-tickle frame (Gateway or Hermes Inbox).
        if (WebPushCrypto.isTickleFrame(raw)) {
            val gatewayDeliveryId = WebPushCrypto.verifyGatewayTickleHmac(raw, authSecret)
            if (gatewayDeliveryId != null) {
                val isNew = recordSeenDeliveryIfNew(
                    machineId = machineId,
                    dedupKey = "gw-tickle-$gatewayDeliveryId",
                    nowMs = nowMs,
                )
                if (isNew) {
                    InboxSyncTrigger.enqueueGatewayWakeSync(context, machineId)
                }
                return isNew
            }

            val inboxDeliveryId = WebPushCrypto.verifyTickleHmac(raw, authSecret) ?: return false
            val isNew = recordSeenDeliveryIfNew(
                machineId = machineId,
                dedupKey = "tickle-$inboxDeliveryId",
                nowMs = nowMs,
            )
            if (isNew) {
                InboxSyncTrigger.enqueueDeltaSync(context, machineId)
            }
            return isNew
        }

        // Tier A: Self-contained RFC 8291 aes128gcm E2EE display payload.
        val plaintext = runCatching {
            WebPushCrypto.decryptAes128Gcm(
                body = raw,
                privateKeyPkcs8 = privateKeyPkcs8,
                publicKeyUncompressed = publicKeyUncompressed,
                authSecret = authSecret,
            )
        }.getOrNull() ?: return false

        val plaintextJson = String(plaintext, Charsets.UTF_8)
        val parsedObject = runCatching {
            HyloJson.parseToJsonElement(plaintextJson) as? JsonObject
        }.getOrNull() ?: return false

        if (isGatewayPushJson(parsedObject)) {
            val gatewayPayload = runCatching {
                HyloJson.decodeFromString(GatewayPushPayloadDto.serializer(), plaintextJson)
            }.getOrNull() ?: return false

            val dedupKey = buildGatewayDedupKey(gatewayPayload)
            val isNew = recordSeenDeliveryIfNew(
                machineId = machineId,
                dedupKey = dedupKey,
                nowMs = nowMs,
            )
            if (!isNew) return false

            if (!::liveUpdateManager.isInitialized) return false
            return liveUpdateManager.handleGatewayPushPayload(
                machineId = machineId,
                payload = gatewayPayload,
            )
        }

        val inboxPayload = runCatching {
            HermesInboxJson.decodeFromString(
                InboxPushPayloadDto.serializer(),
                plaintextJson,
            )
        }.getOrNull() ?: return false

        val posted = InboxNotificationPoster.post(
            context = context,
            hermesInboxDao = hermesInboxDao,
            machineId = machineId,
            payload = inboxPayload,
            nowMs = nowMs,
        )
        if (posted) {
            InboxSyncTrigger.enqueueDeltaSync(context, machineId)
        }
        return posted
    }

    private suspend fun handleUnregistered(
        context: Context,
        clearAuth: Boolean,
    ): Boolean {
        val machineId = resolveTargetMachineId(context)
        val machine = machineId?.let { resolveTargetMachine(it) }
        val server = machineId?.let { resolveTargetInboxServer(it) }
        val gatewayDeviceId = server?.deviceId?.takeIf { it.isNotBlank() }
            ?: HyloUnifiedPushTransport.getOrCreateGatewayDeviceId(context)

        if (clearAuth) {
            HyloUnifiedPushTransport.clearAuthState(context)
        } else {
            HyloUnifiedPushTransport.markPushRegistrationState(context, registered = false)
        }

        var updated = false
        if (
            machine != null &&
            machine.baseUrl.isNotBlank() &&
            !DemoModeConstants.isDemoMachineId(machine.machineId) &&
            ::gatewayRestClient.isInitialized
        ) {
            try {
                gatewayRestClient.unregisterPush(machine = machine, deviceId = gatewayDeviceId)
                updated = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                // Best-effort remote revoke; local auth state is already cleared.
            }
        }
        if (server != null && ::hermesInboxDao.isInitialized) {
            updated = try {
                hermesInboxDao.upsertServer(server.copy(pushEnabled = false))
                true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                updated
            }
        }
        return updated
    }

    private suspend fun recordSeenDeliveryIfNew(
        machineId: String,
        dedupKey: String,
        nowMs: Long,
    ): Boolean {
        if (!::hermesInboxDao.isInitialized) return true
        return try {
            hermesInboxDao.markDeliverySeenIfNew(
                InboxSeenDeliveryEntity(
                    machineId = machineId,
                    dedupKey = dedupKey,
                    seenAtEpochMs = nowMs,
                ),
            ) > 0L
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            false
        }
    }

    private fun decodeBase64Flexible(raw: String): ByteArray {
        val trimmed = raw.trim()
        return if ('-' in trimmed || '_' in trimmed || !trimmed.endsWith('=')) {
            runCatching { WebPushCrypto.decodeBase64Url(trimmed) }
                .getOrElse { Base64.getDecoder().decode(trimmed) }
        } else {
            Base64.getDecoder().decode(trimmed)
        }
    }

    companion object {
        internal fun isGatewayPushJson(obj: JsonObject): Boolean {
            val source = (obj["source"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
            if (source == GatewayPushPayloadDto.SOURCE_GATEWAY) return true
            val kind = (obj["kind"] as? JsonPrimitive)?.contentOrNull?.trim()?.lowercase()
            if (kind != null && kind in GatewayPushPayloadDto.ALL_GATEWAY_KINDS) return true
            val hasInboxNumericId = (obj["id"] as? JsonPrimitive)?.longOrNull != null
            val hasGatewayFields = obj.containsKey("request_id") || obj.containsKey("session_id")
            return hasGatewayFields && !hasInboxNumericId
        }

        internal fun buildGatewayDedupKey(payload: GatewayPushPayloadDto): String {
            val explicitId = payload.eventId.trim().takeIf { it.isNotEmpty() }
                ?: payload.requestId?.trim()?.takeIf { it.isNotEmpty() }?.let { "req-$it" }
            if (explicitId != null) return "gw-$explicitId"
            val raw = "${payload.kind}|${payload.sessionId}|${payload.title}|${payload.text}|${payload.ts}"
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(raw.toByteArray(Charsets.UTF_8))
                .take(12)
                .joinToString(separator = "") { b -> "%02x".format(b) }
            return "gw-$digest"
        }
    }
}
