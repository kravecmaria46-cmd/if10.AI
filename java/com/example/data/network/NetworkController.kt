package com.example.data.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class ControllerRouteSnapshot(
    val activeNetwork: Network?,
    val isConnected: Boolean,
    val hasValidatedInternet: Boolean,
    val transportType: NetworkTransportType,
    val isVpnActive: Boolean,
    val linkRoute: LinkRouteInfo,
    val signature: String,
    val generation: Long
)

/**
 * Single source of truth for Android system network state.
 * Uses ConnectivityManager, NetworkCallback, NetworkCapabilities, and LinkProperties
 * for route-change detection and diagnostics only.
 *
 * Strictly read-only: NEVER calls Network.bindSocket() / Network.getSocketFactory(),
 * and NEVER disables, modifies, or overrides the user's system VPN.
 */
class NetworkController(context: Context) {

    private val appContext = context.applicationContext
    private val connectivityManager =
        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val callbackRegistered = AtomicBoolean(false)
    private val generationCounter = AtomicLong(0L)
    private val listeners = CopyOnWriteArrayList<(ControllerRouteSnapshot, Boolean) -> Unit>()

    @Volatile
    private var lastSignature: String = ""

    @Volatile
    private var cachedSnapshot: ControllerRouteSnapshot = readSystemSnapshot(generation = 0L)

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            onSystemSignal()
        }

        override fun onLost(network: Network) {
            onSystemSignal()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            onSystemSignal()
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            onSystemSignal()
        }
    }

    init {
        lastSignature = cachedSnapshot.signature
        registerCallback()
    }

    fun currentSnapshot(): ControllerRouteSnapshot = cachedSnapshot

    fun refreshSnapshot(): ControllerRouteSnapshot {
        val fresh = readSystemSnapshot(generationCounter.get())
        cachedSnapshot = fresh
        return fresh
    }

    fun currentGeneration(): Long = generationCounter.get()

    /**
     * Listener receives `(snapshot, routingChanged)`.
     * `routingChanged == true` only when the actual route signature changed
     * (network handle, transport, VPN flag, interface name, DNS servers, or proxy).
     */
    fun addListener(listener: (ControllerRouteSnapshot, Boolean) -> Unit) {
        listeners.add(listener)
    }

    fun unregister() {
        val cm = connectivityManager ?: return
        if (callbackRegistered.compareAndSet(true, false)) {
            runCatching { cm.unregisterNetworkCallback(networkCallback) }
        }
        listeners.clear()
    }

    private fun registerCallback() {
        val cm = connectivityManager ?: return
        if (!callbackRegistered.compareAndSet(false, true)) return
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, networkCallback)
        }.onFailure {
            callbackRegistered.set(false)
        }
    }

    private fun onSystemSignal() {
        val probe = readSystemSnapshot(generationCounter.get())
        val routingChanged = probe.signature != lastSignature
        val finalSnapshot = if (routingChanged) {
            val nextGen = generationCounter.incrementAndGet()
            lastSignature = probe.signature
            probe.copy(generation = nextGen)
        } else {
            probe
        }
        cachedSnapshot = finalSnapshot
        listeners.forEach { listener ->
            runCatching { listener(finalSnapshot, routingChanged) }
        }
    }

    @Suppress("DEPRECATION")
    private fun readSystemSnapshot(generation: Long): ControllerRouteSnapshot {
        val cm = connectivityManager ?: return ControllerRouteSnapshot(
            activeNetwork = null,
            isConnected = false,
            hasValidatedInternet = false,
            transportType = NetworkTransportType.NONE,
            isVpnActive = false,
            linkRoute = LinkRouteInfo(),
            signature = "no_cm",
            generation = generation
        )
        return runCatching {
            val activeNet: Network? = cm.activeNetwork
            val activeCaps: NetworkCapabilities? = activeNet?.let { cm.getNetworkCapabilities(it) }
            val activeLink: LinkProperties? = activeNet?.let { cm.getLinkProperties(it) }

            val hasInternet = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
            val isValidated = activeCaps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

            val vpnOnActive = activeCaps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            val allNets = runCatching { cm.allNetworks }.getOrDefault(emptyArray())
            val vpnNetwork = allNets.firstOrNull { net ->
                cm.getNetworkCapabilities(net)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
            }
            val isVpn = vpnOnActive || vpnNetwork != null

            // Prefer active VPN LinkProperties when VPN wraps the active route
            val routeLink: LinkProperties? = if (vpnOnActive && activeLink != null) {
                activeLink
            } else {
                vpnNetwork?.let { runCatching { cm.getLinkProperties(it) }.getOrNull() } ?: activeLink
            }

            var transport = when {
                activeCaps == null -> NetworkTransportType.NONE
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransportType.WIFI
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransportType.CELLULAR
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransportType.ETHERNET
                activeCaps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NetworkTransportType.OTHER
                else -> NetworkTransportType.OTHER
            }

            if (transport == NetworkTransportType.OTHER && isVpn) {
                val underlying = allNets.firstNotNullOfOrNull { net ->
                    val caps = cm.getNetworkCapabilities(net) ?: return@firstNotNullOfOrNull null
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return@firstNotNullOfOrNull null
                    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return@firstNotNullOfOrNull null
                    when {
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkTransportType.WIFI
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkTransportType.CELLULAR
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkTransportType.ETHERNET
                        else -> null
                    }
                }
                if (underlying != null) transport = underlying
            }

            val dnsServers = routeLink?.dnsServers?.mapNotNull { it.hostAddress }?.sorted().orEmpty()
            val ifaceName = routeLink?.interfaceName.orEmpty()
            val httpProxy = routeLink?.httpProxy
            val hasProxy = httpProxy != null && !httpProxy.host.isNullOrBlank()
            val proxySummary = if (hasProxy) "${httpProxy!!.host}:${httpProxy.port}" else ""
            val routeCount = routeLink?.routes?.size ?: 0
            val handle = runCatching { (vpnNetwork ?: activeNet)?.networkHandle }.getOrNull()

            val linkInfo = LinkRouteInfo(
                networkHandle = handle,
                interfaceName = ifaceName,
                dnsServers = dnsServers,
                hasSystemProxy = hasProxy,
                proxySummary = proxySummary,
                routeCount = routeCount
            )
            val connected = hasInternet || activeCaps != null
            val sig = buildRoutingSignature(
                networkHandle = handle,
                isConnected = connected,
                isValidated = isValidated,
                transport = if (connected) transport else NetworkTransportType.NONE,
                isVpn = isVpn,
                interfaceName = ifaceName,
                dnsServers = dnsServers,
                proxySummary = proxySummary
            )
            ControllerRouteSnapshot(
                activeNetwork = activeNet,
                isConnected = connected,
                hasValidatedInternet = isValidated,
                transportType = if (connected) transport else NetworkTransportType.NONE,
                isVpnActive = isVpn,
                linkRoute = linkInfo,
                signature = sig,
                generation = generation
            )
        }.getOrElse {
            ControllerRouteSnapshot(
                activeNetwork = null,
                isConnected = false,
                hasValidatedInternet = false,
                transportType = NetworkTransportType.NONE,
                isVpnActive = false,
                linkRoute = LinkRouteInfo(),
                signature = "err",
                generation = generation
            )
        }
    }

    companion object {
        fun buildRoutingSignature(
            networkHandle: Long?,
            isConnected: Boolean,
            isValidated: Boolean,
            transport: NetworkTransportType,
            isVpn: Boolean,
            interfaceName: String,
            dnsServers: List<String>,
            proxySummary: String
        ): String {
            return listOf(
                networkHandle?.toString() ?: "none",
                isConnected.toString(),
                isValidated.toString(),
                transport.id,
                isVpn.toString(),
                interfaceName,
                dnsServers.joinToString(","),
                proxySummary
            ).joinToString("|")
        }
    }
}
