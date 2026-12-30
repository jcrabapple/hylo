package app.pixelmark.hylo.core.network.demo

import java.io.IOException

/**
 * Thrown whenever non-demo network or DNS traffic is attempted while Offline Demo Mode is active.
 */
class DemoOfflineBlockedException(
    message: String = "Network access is blocked in offline demo mode.",
) : IOException(message)
