package com.polestar4.drivefilemanager

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities

/** Records which system-default internet path a DVR-to-Drive transfer is using. */
internal class TransferNetworkMonitor(context: Context, private val traceId: String) : AutoCloseable {
    private val appContext = context.applicationContext
    private val connectivity = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val lock = Any()
    private var lastSummary = ""
    private var registered = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            publish("DEFAULT_AVAILABLE", connectivity.getNetworkCapabilities(network))
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            publish("DEFAULT_CHANGED", networkCapabilities)
        }

        override fun onLost(network: Network) {
            val active = connectivity.activeNetwork
            publish("DEFAULT_LOST", active?.let(connectivity::getNetworkCapabilities), force = true)
        }
    }

    init {
        publish("DEFAULT_AT_START", connectivity.activeNetwork?.let(connectivity::getNetworkCapabilities), force = true)
        try {
            connectivity.registerDefaultNetworkCallback(callback)
            registered = true
        } catch (error: Exception) {
            TransferDiagnostics.event(
                appContext,
                "NETWORK",
                "MONITOR_FAILED",
                traceId,
                "type=${error.javaClass.simpleName} message=${error.message.orEmpty()}"
            )
        }
    }

    private fun publish(event: String, capabilities: NetworkCapabilities?, force: Boolean = false) {
        val summary = if (capabilities == null) {
            "transport=none internet=false validated=false metered=unknown"
        } else {
            val transports = buildList {
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add("wifi")
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add("cellular")
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add("ethernet")
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add("vpn")
                if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_BLUETOOTH)) add("bluetooth")
            }.ifEmpty { listOf("other") }.joinToString("+")
            val internet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            val metered = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            "transport=$transports internet=$internet validated=$validated metered=$metered"
        }
        val shouldLog = synchronized(lock) {
            if (!force && summary == lastSummary) false else {
                lastSummary = summary
                true
            }
        }
        if (shouldLog) TransferDiagnostics.event(appContext, "NETWORK", event, traceId, summary)
    }

    override fun close() {
        if (!registered) return
        registered = false
        runCatching { connectivity.unregisterNetworkCallback(callback) }
    }
}
