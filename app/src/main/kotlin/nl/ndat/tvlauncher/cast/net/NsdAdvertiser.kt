package nl.ndat.tvlauncher.cast.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build

class NsdAdvertiser(private val context: Context) {

    private val nsdManager: NsdManager? =
        context.getSystemService(Context.NSD_SERVICE) as? NsdManager

    private val wifiManager: WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private var multicastLock: WifiManager.MulticastLock? = null
    private var registrationListener: NsdManager.RegistrationListener? = null

    fun startAdvertising(port: Int = 5000) {
        if (nsdManager == null) return

        try {
            multicastLock = wifiManager?.createMulticastLock("GeminiScreenMulticastLock")?.apply {
                setReferenceCounted(true)
                acquire()
            }

            val serviceInfo = NsdServiceInfo().apply {
                serviceName = "GeminiScreen-" + Build.MODEL
                serviceType = "_geminiscreen._tcp"
                setPort(port)
            }

            registrationListener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(NsdServiceInfo: NsdServiceInfo) {}
                override fun onRegistrationFailed(arg0: NsdServiceInfo, arg1: Int) {}
                override fun onServiceUnregistered(arg0: NsdServiceInfo) {}
                override fun onUnregistrationFailed(arg0: NsdServiceInfo, arg1: Int) {}
            }

            nsdManager.registerService(
                serviceInfo,
                NsdManager.PROTOCOL_DNS_SD,
                registrationListener
            )
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun stopAdvertising() {
        try {
            registrationListener?.let { listener ->
                nsdManager?.unregisterService(listener)
            }
        } catch (e: Exception) {
            // Ignore unregistration exception
        } finally {
            registrationListener = null
            try {
                if (multicastLock?.isHeld == true) {
                    multicastLock?.release()
                }
            } catch (e: Exception) {
                // Ignore lock release exception
            }
            multicastLock = null
        }
    }
}
