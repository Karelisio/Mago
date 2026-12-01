package com.karelisio.mago.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Présence d'un réseau par défaut (callback enregistré une fois pour le
 * processus). Sert au statut « Hors ligne », à la sync au retour du réseau
 * appli visible, et à planifier tout de suite une sync WorkManager pour une
 * modification faite sans réseau.
 */
class NetworkMonitor(context: Context) {
    private val connectivity = context.applicationContext.getSystemService(ConnectivityManager::class.java)
    private val lock = Any()
    private var current: Network? = null

    private val _online = MutableStateFlow(currentlyOnline())
    val online: StateFlow<Boolean> = _online.asStateFlow()

    init {
        try {
            connectivity?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    synchronized(lock) { current = network }
                    _online.value = true
                }

                override fun onLost(network: Network) {
                    // Changement de réseau par défaut : le nouveau a pu arriver avant la perte de l'ancien.
                    synchronized(lock) {
                        if (current != network && current != null) return
                        current = null
                    }
                    _online.value = false
                }
            })
        } catch (e: RuntimeException) {
            Log.w("MagoSync", "Suivi du réseau indisponible", e)
        }
    }

    private fun currentlyOnline(): Boolean = try {
        val cm = connectivity ?: return true
        val network = cm.activeNetwork ?: return false
        cm.getNetworkCapabilities(network)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (e: RuntimeException) {
        true
    }
}
