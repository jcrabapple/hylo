package app.pixelmark.hylo.core.network

import app.pixelmark.hylo.core.protocol.RuntimeDescribeResult
import app.pixelmark.hylo.core.protocol.SkinPayload

/**
 * Observable machine connection state exposed by [GatewaySessionEngine] (`D10`, `D14`, `D15`, `D16`).
 */
sealed interface ConnectionStatus {

    val isConnected: Boolean
        get() = this is Connected

    data object Disconnected : ConnectionStatus

    data class Connecting(
        val machineId: String = "",
    ) : ConnectionStatus

    data class Connected(
        val machineId: String = "",
        val runtime: RuntimeDescribeResult? = null,
        val usedClientHello: Boolean = false,
        val skin: SkinPayload? = null,
    ) : ConnectionStatus

    data class Reconnecting(
        val machineId: String = "",
        val attempt: Int = 1,
        val nextDelayMs: Long = 500L,
        val lastError: String? = null,
    ) : ConnectionStatus

    data class ReauthRequired(
        val machineId: String = "",
        val reason: String = "Session expired. Sign in again.",
    ) : ConnectionStatus
}
