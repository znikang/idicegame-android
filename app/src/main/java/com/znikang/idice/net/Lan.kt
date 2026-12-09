package com.znikang.idice.net

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import java.net.InetAddress
import java.util.concurrent.ConcurrentLinkedQueue

const val SERVICE_TYPE = "_idice._tcp."

data class Room(val code: String, val hostName: String, val host: InetAddress, val port: Int)

/** Host side: advertise the room over Bonjour/NSD so phones on the same Wi-Fi find it. */
class LanAdvertise(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private var reg: NsdManager.RegistrationListener? = null

    fun register(code: String, hostName: String, port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = "iDice-$code"
            serviceType = SERVICE_TYPE
            this.port = port
            setAttribute("code", code)
            setAttribute("host", hostName)
        }
        val l = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(s: NsdServiceInfo) {}
            override fun onRegistrationFailed(s: NsdServiceInfo, e: Int) {}
            override fun onServiceUnregistered(s: NsdServiceInfo) {}
            override fun onUnregistrationFailed(s: NsdServiceInfo, e: Int) {}
        }
        reg = l
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, l) }
    }

    fun stop() { reg?.let { runCatching { nsd.unregisterService(it) } }; reg = null }
}

/** Client side: discover rooms. Resolves one service at a time (NSD allows only one). */
class LanDiscovery(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private var lock: WifiManager.MulticastLock? = null
    private var disc: NsdManager.DiscoveryListener? = null

    private val toResolve = ConcurrentLinkedQueue<NsdServiceInfo>()
    private var resolving = false

    fun start(onFound: (Room) -> Unit, onLost: (String) -> Unit) {
        lock = wifi.createMulticastLock("idice").apply { setReferenceCounted(true); acquire() }
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) {}
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
            override fun onServiceFound(s: NsdServiceInfo) {
                if (s.serviceType.trimEnd('.') == SERVICE_TYPE.trimEnd('.')) { toResolve.add(s); pump(onFound) }
            }
            override fun onServiceLost(s: NsdServiceInfo) { onLost(s.serviceName) }
        }
        disc = l
        runCatching { nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l) }
    }

    private fun pump(onFound: (Room) -> Unit) {
        if (resolving) return
        val next = toResolve.poll() ?: return
        resolving = true
        val rl = object : NsdManager.ResolveListener {
            override fun onResolveFailed(s: NsdServiceInfo, e: Int) { resolving = false; pump(onFound) }
            override fun onServiceResolved(s: NsdServiceInfo) {
                val host = s.host
                val code = s.attributes["code"]?.toString(Charsets.UTF_8)
                    ?: s.serviceName.removePrefix("iDice-")
                val name = s.attributes["host"]?.toString(Charsets.UTF_8) ?: "房主"
                if (host != null) onFound(Room(code, name, host, s.port))
                resolving = false; pump(onFound)
            }
        }
        runCatching { nsd.resolveService(next, rl) }.onFailure { resolving = false; pump(onFound) }
    }

    fun stop() {
        disc?.let { runCatching { nsd.stopServiceDiscovery(it) } }; disc = null
        lock?.let { runCatching { it.release() } }; lock = null
        toResolve.clear(); resolving = false
    }
}
