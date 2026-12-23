package app.deskpet.device

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/** Notices when the phone joins a Wi-Fi after a while without one, such as at home. Which one it is stays unknown. */
class WifiWatch(context: Context, private val onJoin: () -> Unit) : ConnectivityManager.NetworkCallback() {
    private val manager = context.getSystemService(ConnectivityManager::class.java)

    /** When there was a Wi-Fi last. At the start, nobody knows. */
    private var lastSeen = SystemClock.elapsedRealtime()
    private val networks = mutableSetOf<Network>()

    fun start() = manager.registerNetworkCallback(
        NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(), this, Handler(Looper.getMainLooper()),
    )

    fun stop() = manager.unregisterNetworkCallback(this)

    override fun onAvailable(network: Network) {
        val wasAway = networks.isEmpty() && SystemClock.elapsedRealtime() - lastSeen > AWAY_MILLIS
        networks += network
        if (wasAway) onJoin()
    }

    override fun onLost(network: Network) {
        networks -= network
        lastSeen = SystemClock.elapsedRealtime()
    }

    private companion object {
        /** A shorter break is only a bad connection. */
        const val AWAY_MILLIS = 600_000L
    }
}
