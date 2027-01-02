package app.pixelmark.hylo.system.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest

/**
 * Pure state machine tracking default validated network transitions so reconnects fire
 * immediately on offline->online recovery or Wi-Fi/cellular/Tailscale handoffs while
 * ignoring the initial boot callback and duplicate events for the active handle.
 */
internal class NetworkTransitionTracker {
    private var hasSeenInitialNetwork: Boolean = false
    private var activeHandle: Long? = null

    fun onAvailable(handle: Long): Boolean? {
        if (!hasSeenInitialNetwork) {
            hasSeenInitialNetwork = true
            activeHandle = handle
            return null
        }
        val prev = activeHandle
        activeHandle = handle
        return when {
            prev == null -> false // offline -> online
            prev != handle -> true // switched active network handle
            else -> null // duplicate callback for same handle
        }
    }

    fun onLost(handle: Long) {
        if (activeHandle == handle) {
            activeHandle = null
        }
    }
}

/**
 * Registers a process-scoped [ConnectivityManager.NetworkCallback] to trigger immediate
 * WebSocket reconnection on mobile network recovery or interface handoffs.
 *
 * Uses `ACCESS_NETWORK_STATE` (already merged via WorkManager) and guards registration so
 * restricted test/OEM environments never fail app boot.
 */
class HyloNetworkMonitor(
    context: Context,
    private val onReconnect: (networkSwitched: Boolean) -> Unit,
) {
    private val appContext = context.applicationContext
    private val tracker = NetworkTransitionTracker()
    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            val switched = synchronized(tracker) {
                tracker.onAvailable(network.networkHandle)
            } ?: return
            onReconnect(switched)
        }

        override fun onLost(network: Network) {
            synchronized(tracker) {
                tracker.onLost(network.networkHandle)
            }
        }
    }

    fun start() {
        if (registered) return
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                .build()
            cm.registerNetworkCallback(request, callback)
            registered = true
        } catch (_: SecurityException) {
            // Best-effort monitor; keep-alive loop remains fallback.
        } catch (_: RuntimeException) {
            // Some OEMs/Robolectric builds may reject callback registration.
        }
    }

    fun stop() {
        if (!registered) return
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            cm.unregisterNetworkCallback(callback)
        } catch (_: SecurityException) {
            // Ignore during teardown.
        } catch (_: RuntimeException) {
            // Ignore during teardown.
        } finally {
            registered = false
        }
    }
}
