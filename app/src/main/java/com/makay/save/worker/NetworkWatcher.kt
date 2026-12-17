package com.makay.save.worker

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.makay.save.util.SoftErrorLogger

/**
 * Wi-Fi / ağ bağlantısı değiştiğinde indirme kuyruğunu otomatik olarak yeniden başlatır.
 * - "Yalnızca Wi-Fi" kapalıyken veya Wi-Fi geri geldiğinde bekleyen kuyruk devam eder.
 * - Bağlantı kesildiğinde kuyruk durur; geri geldiğinde kaldığı yerden devam eder.
 */
class NetworkWatcher(context: Context) {

    private val appContext = context.applicationContext
    private val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private var callback: ConnectivityManager.NetworkCallback? = null

    /** Kaydı başlatır; ağ geri geldiğinde [onAvailable] çağrılır. */
    fun start(onAvailable: () -> Unit) {
        if (cm == null || callback != null) return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                SoftErrorLogger.debug("NetworkWatcher", "Ağ geldi → kuyruk yeniden başlatılıyor")
                runCatching { onAvailable() }
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                // Wi-Fi'ye geçiş gibi değişimlerde de devam et
                runCatching { onAvailable() }
            }

            override fun onLost(network: Network) {
                SoftErrorLogger.debug("NetworkWatcher", "Ağ kesildi")
            }
        }
        callback = cb
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm?.registerNetworkCallback(request, cb)
        }.onFailure {
            SoftErrorLogger.warn("NetworkWatcher", "registerNetworkCallback başarısız", it)
            callback = null
        }
    }

    fun stop() {
        val cb = callback ?: return
        runCatching { cm?.unregisterNetworkCallback(cb) }
        callback = null
    }
}
