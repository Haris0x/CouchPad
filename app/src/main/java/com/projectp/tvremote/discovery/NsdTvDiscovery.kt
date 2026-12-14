package com.projectp.tvremote.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import java.net.Inet4Address

/**
 * mDNS discovery of `_androidtvremote2._tcp` via [NsdManager]. While collected it holds a
 * [WifiManager.MulticastLock]; services are resolved one at a time (older Android versions cannot
 * resolve concurrently), keyed by service name, and dropped when lost. A failed resolve is retried
 * once after [RESOLVE_RETRY_DELAY_MS] (see [ResolveRetries]). IPv4 addresses are preferred.
 */
@Suppress("DEPRECATION") // resolveService / NsdServiceInfo.host: the pre-API-34 API works on all versions.
class NsdTvDiscovery(context: Context) : TvDiscovery {

    private val appContext = context.applicationContext

    override fun discover(): Flow<List<DiscoveredTv>> = callbackFlow {
        val nsd = appContext.getSystemService(NsdManager::class.java)
        if (nsd == null) {
            close()
            awaitClose {}
            return@callbackFlow
        }
        val multicastLock = appContext.getSystemService(WifiManager::class.java)
            ?.createMulticastLock(LOCK_TAG)
            ?.apply {
                setReferenceCounted(false)
                acquire()
            }

        val lock = Any()
        var closed = false // guarded by lock
        var resolving = false // guarded by lock
        val present = mutableSetOf<String>() // advertised service names; guarded by lock
        val queue = ArrayDeque<NsdServiceInfo>() // waiting to be resolved; guarded by lock
        val resolved = LinkedHashMap<String, DiscoveredTv>() // by service name; guarded by lock
        val retries = ResolveRetries() // guarded by lock

        fun publish() {
            trySend(resolved.values.toList())
        }

        // Caller holds lock.
        fun enqueue(info: NsdServiceInfo) {
            if (queue.none { it.serviceName == info.serviceName }) queue.addLast(info)
        }

        // Caller holds lock.
        fun resolveNext() {
            if (closed || resolving) return
            val next = queue.removeFirstOrNull() ?: return
            resolving = true

            // Caller holds lock. Retries [next] once after a pause, without holding up the queue.
            fun failed() {
                resolving = false
                if (!closed && next.serviceName in present && retries.onFailed(next.serviceName)) {
                    launch {
                        delay(RESOLVE_RETRY_DELAY_MS)
                        synchronized(lock) {
                            if (!closed && next.serviceName in present) {
                                enqueue(next)
                                resolveNext()
                            }
                        }
                    }
                }
                resolveNext()
            }

            val listener = object : NsdManager.ResolveListener {
                override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = synchronized(lock) { failed() }

                override fun onServiceResolved(info: NsdServiceInfo) = synchronized(lock) {
                    resolving = false
                    retries.onResolved(info.serviceName)
                    val host = info.preferredHost()
                    if (!closed && host != null && info.serviceName in present) {
                        resolved[info.serviceName] = DiscoveredTv(info.serviceName, host, info.port)
                        publish()
                    }
                    resolveNext()
                }
            }
            try {
                nsd.resolveService(next, listener)
            } catch (e: RuntimeException) {
                failed() // retry once later; keep the queue moving
            }
        }

        val discoveryListener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                close()
            }

            override fun onServiceFound(info: NsdServiceInfo) = synchronized(lock) {
                present += info.serviceName
                // Re-resolve on re-announcement: the TV's address may have changed.
                enqueue(info)
                resolveNext()
            }

            override fun onServiceLost(info: NsdServiceInfo) = synchronized(lock) {
                present -= info.serviceName
                retries.onLost(info.serviceName)
                queue.removeAll { it.serviceName == info.serviceName }
                if (resolved.remove(info.serviceName) != null) publish()
            }
        }

        trySend(emptyList())
        try {
            nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        } catch (e: RuntimeException) {
            close()
        }

        awaitClose {
            synchronized(lock) {
                closed = true
                queue.clear()
            }
            runCatching { nsd.stopServiceDiscovery(discoveryListener) }
            multicastLock?.let { runCatching { it.release() } }
        }
    }

    private fun NsdServiceInfo.preferredHost(): String? {
        val addresses = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            hostAddresses
        } else {
            listOfNotNull(host)
        }
        return (addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull())?.hostAddress
    }

    private companion object {
        const val SERVICE_TYPE = "_androidtvremote2._tcp"
        const val LOCK_TAG = "tvremote-discovery"
        const val RESOLVE_RETRY_DELAY_MS = 500L
    }
}
