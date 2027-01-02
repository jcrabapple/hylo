package app.pixelmark.hylo.core.network

import app.pixelmark.hylo.core.database.entity.MachineEntity
import app.pixelmark.hylo.core.protocol.GatewayPushRegistrationRequest
import app.pixelmark.hylo.core.protocol.GatewayPushRegistrationResponse

/**
 * Registers this device's UnifiedPush HTTPS endpoint, P-256 public key (`p256dh`), and 16-byte
 * `auth` secret with the paired Hermes Gateway (`POST /api/push/register`).
 */
suspend fun HermesGatewayRestClient.registerPush(
    machine: MachineEntity,
    request: GatewayPushRegistrationRequest,
): GatewayPushRegistrationResponse = registerPush(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    request = request,
)

suspend fun HermesGatewayRestClient.registerPush(
    machineId: String,
    baseUrl: String,
    allowPrivateCleartext: Boolean,
    request: GatewayPushRegistrationRequest,
): GatewayPushRegistrationResponse = executeAuthenticatedJson(
    machineId = machineId,
    baseUrl = baseUrl,
    allowPrivateCleartext = allowPrivateCleartext,
    path = buildApiPath(listOf("api", "push", "register")),
    method = "POST",
    bodyFactory = { encodeJsonBody(GatewayPushRegistrationRequest.serializer(), request) },
    serializer = GatewayPushRegistrationResponse.serializer(),
)

/**
 * Unregisters this device's push subscription from the paired Hermes Gateway
 * (`DELETE /api/push/register`).
 */
suspend fun HermesGatewayRestClient.unregisterPush(
    machine: MachineEntity,
    deviceId: String? = null,
): GatewayPushRegistrationResponse = unregisterPush(
    machineId = machine.machineId,
    baseUrl = machine.baseUrl,
    allowPrivateCleartext = machine.allowPrivateCleartext,
    deviceId = deviceId,
)

suspend fun HermesGatewayRestClient.unregisterPush(
    machineId: String,
    baseUrl: String,
    allowPrivateCleartext: Boolean,
    deviceId: String? = null,
): GatewayPushRegistrationResponse = executeAuthenticatedJson(
    machineId = machineId,
    baseUrl = baseUrl,
    allowPrivateCleartext = allowPrivateCleartext,
    path = buildApiPath(
        pathSegments = listOf("api", "push", "register"),
        queryParams = listOf("device_id" to deviceId?.trim()?.takeIf { it.isNotEmpty() }),
    ),
    method = "DELETE",
    bodyFactory = { null },
    serializer = GatewayPushRegistrationResponse.serializer(),
)
