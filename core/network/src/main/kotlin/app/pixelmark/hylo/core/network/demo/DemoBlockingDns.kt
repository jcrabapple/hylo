package app.pixelmark.hylo.core.network.demo

import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Layer-2 fail-closed DNS wrapper: blocks every DNS lookup when [demoModeState] is active,
 * ensuring zero `InetAddress.getAllByName` calls can leave the device in offline demo mode.
 */
class DemoBlockingDns(
    private val demoModeState: DemoModeState,
    private val delegate: Dns,
) : Dns {

    @Throws(UnknownHostException::class)
    override fun lookup(hostname: String): List<InetAddress> {
        if (demoModeState.isActive) {
            throw UnknownHostException("DNS blocked in offline demo mode for '$hostname'")
        }
        return delegate.lookup(hostname)
    }
}
