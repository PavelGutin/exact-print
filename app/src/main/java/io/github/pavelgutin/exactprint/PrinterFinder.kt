package io.github.pavelgutin.exactprint

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import java.net.Inet6Address
import java.net.URI

/** Finds IPP printers on the local network with mDNS. Used on, and reports on, the main thread. */
class PrinterFinder(context: Context, private val onFound: (name: String, uri: URI) -> Unit) {
    private val nsd = context.getSystemService(NsdManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var listener: NsdManager.DiscoveryListener? = null

    fun start() {
        if (listener != null) return
        listener = Listener().also { nsd.discoverServices("_ipp._tcp", NsdManager.PROTOCOL_DNS_SD, it) }
    }

    fun stop() {
        val current = listener ?: return
        listener = null
        queue.clear()
        runCatching { nsd.stopServiceDiscovery(current) }
    }

    // Older Android versions can resolve only one service at a time.
    @Suppress("DEPRECATION")
    private fun resolveNext() {
        if (resolving || listener == null) return
        val service = queue.removeFirstOrNull() ?: return
        resolving = true
        nsd.resolveService(service, object : NsdManager.ResolveListener {
            override fun onServiceResolved(info: NsdServiceInfo) = finish(info)
            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = finish(null)
        })
    }

    @Suppress("DEPRECATION")
    private fun finish(info: NsdServiceInfo?) {
        main.post {
            resolving = false
            val address = info?.host
            if (address != null && listener != null) {
                val text = address.hostAddress.orEmpty()
                val host = if (address is Inet6Address) "[${text.substringBefore('%')}]" else text
                val path = info.attributes["rp"]?.toString(Charsets.UTF_8)?.trim('/').orEmpty()
                runCatching { URI("ipp://$host:${info.port}/$path") }
                    .onSuccess { onFound(info.serviceName, it) }
            }
            resolveNext()
        }
    }

    private inner class Listener : NsdManager.DiscoveryListener {
        override fun onServiceFound(info: NsdServiceInfo) {
            main.post {
                if (listener === this) {
                    queue += info
                    resolveNext()
                }
            }
        }
        override fun onServiceLost(info: NsdServiceInfo) = Unit
        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
        override fun onStartDiscoveryFailed(type: String, errorCode: Int) = Unit
        override fun onStopDiscoveryFailed(type: String, errorCode: Int) = Unit
    }
}
