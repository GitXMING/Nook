package com.yakun.nook.connection

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Log
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.IOException
import java.net.InetAddress
import kotlin.coroutines.resume

internal class ServiceChange(val name: String, val address: InetAddress?)

private class DiscoveryEvent(val service: NsdServiceInfo, val found: Boolean)

internal fun discover(context: Context): Flow<ServiceChange> {
    val nsd = requireNotNull(context.getSystemService(NsdManager::class.java))
    return callbackFlow<DiscoveryEvent> {
        val listener = object : NsdManager.DiscoveryListener {
            @Volatile var removed = false

            override fun onDiscoveryStarted(type: String) = Unit

            override fun onServiceFound(info: NsdServiceInfo) {
                trySend(DiscoveryEvent(info, found = true))
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                trySend(DiscoveryEvent(info, found = false))
            }

            override fun onStartDiscoveryFailed(type: String, code: Int) {
                removed = true
                close(IOException("Bonjour discovery failed ($code)"))
            }

            override fun onDiscoveryStopped(type: String) {
                removed = true
                close(IOException("Bonjour discovery stopped"))
            }

            override fun onStopDiscoveryFailed(type: String, code: Int) {
                Log.w("Nook", "Unable to stop Bonjour discovery ($code)")
            }
        }
        nsd.discoverServices("_nook._tcp.", NsdManager.PROTOCOL_DNS_SD, listener)
        awaitClose {
            // The framework has already removed the listener on a failed start or stop.
            if (!listener.removed) nsd.stopServiceDiscovery(listener)
        }
    }.retryWhen { error, _ ->
        if (error !is IOException) return@retryWhen false
        Log.w("Nook", error.message.orEmpty())
        delay(5_000)
        true
    }.mapNotNull { event ->
        val name = event.service.serviceName
        if (event.found) nsd.resolve(event.service)?.let { ServiceChange(name, it) }
        else ServiceChange(name, null)
    }
}

// Android 8.1 accepts one pending resolution per client. Resolve serially in the flow.
@Suppress("DEPRECATION")
private suspend fun NsdManager.resolve(info: NsdServiceInfo): InetAddress? =
    suspendCancellableCoroutine { result ->
        resolveService(info, object : NsdManager.ResolveListener {
            override fun onServiceResolved(service: NsdServiceInfo) {
                result.resume(service.host.takeIf { service.port == PORT })
            }

            override fun onResolveFailed(service: NsdServiceInfo, code: Int) {
                Log.w("Nook", "Bonjour resolution failed ($code)")
                result.resume(null)
            }
        })
    }
