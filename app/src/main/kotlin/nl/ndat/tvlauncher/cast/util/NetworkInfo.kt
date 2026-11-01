package nl.ndat.tvlauncher.cast.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address

class NetworkInfo(context: Context) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _ipAddress = MutableStateFlow(getDeviceIpAddress())
    val ipAddress: StateFlow<String> = _ipAddress.asStateFlow()

    private val _networkName = MutableStateFlow("Connecté au réseau local")
    val networkName: StateFlow<String> = _networkName.asStateFlow()

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            updateNetworkInfo()
        }

        override fun onLost(network: Network) {
            updateNetworkInfo()
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            updateNetworkInfo()
        }
    }

    fun startListening() {
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        try {
            connectivityManager.registerNetworkCallback(request, networkCallback)
        } catch (e: Exception) {
            e.printStackTrace()
        }
        updateNetworkInfo()
    }

    fun stopListening() {
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        } catch (e: Exception) {
            // Callback not registered
        }
    }

    private fun updateNetworkInfo() {
        _ipAddress.value = getDeviceIpAddress()
    }

    private fun getDeviceIpAddress(): String {
        try {
            val activeNetwork = connectivityManager.activeNetwork ?: return "Non connecté"
            val linkProperties = connectivityManager.getLinkProperties(activeNetwork) ?: return "Non connecté"

            for (linkAddress in linkProperties.linkAddresses) {
                val address = linkAddress.address
                if (address is Inet4Address && !address.isLoopbackAddress) {
                    val hostAddress = address.hostAddress
                    if (hostAddress != null && hostAddress.isNotEmpty()) {
                        return hostAddress
                    }
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        return "Non connecté"
    }
}
