package com.telegramplus.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

@Immutable
data class NetworkStatus(
    val isConnected: Boolean = true,
    val transportLabel: String = "Bağlı"
)

class NetworkMonitor(context: Context) {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _status = MutableStateFlow(readCurrentStatus())
    val status: StateFlow<NetworkStatus> = _status.asStateFlow()

    private val _connectivityRestored = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val connectivityRestored: SharedFlow<Unit> = _connectivityRestored.asSharedFlow()

    val isOnline: Boolean
        get() = _status.value.isConnected

    private fun refreshAndNotify() {
        val prev = _status.value.isConnected
        val next = readCurrentStatus()
        _status.value = next
        if (!prev && next.isConnected) {
            _connectivityRestored.tryEmit(Unit)
        }
    }

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            refreshAndNotify()
        }

        override fun onLost(network: Network) {
            refreshAndNotify()
        }

        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            refreshAndNotify()
        }
    }

    init {
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, callback)
        }
    }

    suspend fun awaitConnectivity() {
        refreshAndNotify()
        if (_status.value.isConnected) {
            return
        }
        _status.first { it.isConnected }
    }

    private fun readCurrentStatus(): NetworkStatus {
        val active = connectivityManager.activeNetwork ?: return NetworkStatus(false, "Çevrimdışı")
        val caps = connectivityManager.getNetworkCapabilities(active) ?: return NetworkStatus(false, "Çevrimdışı")
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        if (!hasInternet || !isValidated) return NetworkStatus(false, "Çevrimdışı")
        val label = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobil Veri"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Bağlı"
        }
        return NetworkStatus(true, label)
    }
}
