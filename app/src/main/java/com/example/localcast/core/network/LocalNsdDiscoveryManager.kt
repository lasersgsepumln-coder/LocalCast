package com.example.localcast.core.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import com.example.localcast.core.model.ConnectionState
import com.example.localcast.core.model.DeviceAvatar
import com.example.localcast.core.model.DeviceOs
import com.example.localcast.core.model.PeerDevice
import com.example.localcast.core.model.ProtocolContract
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Automatic mDNS / DNS-SD discovery and advertising manager for LocalCast (`_localcast._tcp.`).
 *
 * - Uses `NsdManager.registerServiceInfoCallback` on Android 14+ (API 34+) for live updates
 *   when peers rename, reconnect, or change IP without deprecation pitfalls.
 * - Uses a serialized `resolveService` queue on Android 7–13 (API 24–33) to prevent
 *   `FAILURE_ALREADY_ACTIVE` collisions when multiple devices appear simultaneously.
 * - Filters out self-announcements via service name, device ID TXT attribute, and local IP:port.
 * - Holds a `WifiManager.MulticastLock` while active so multicast packets arrive reliably offline.
 */
class LocalNsdDiscoveryManager(context: Context) {

    private val appContext = context.applicationContext
    private val nsdManager: NsdManager? =
        appContext.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager: WifiManager? =
        appContext.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val callbackExecutor: ExecutorService = Executors.newSingleThreadExecutor()

    private var multicastLock: WifiManager.MulticastLock? = null
    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    @Volatile private var registeredServiceName: String? = null
    @Volatile private var localDeviceId: String = ""
    @Volatile private var localListenPort: Int = 0

    // Exact mapping between DNS-SD serviceName and peer deviceId for accurate removal
    private val serviceNameToPeerId = ConcurrentHashMap<String, String>()

    // Android 14+ live callbacks tracked by serviceName
    private val serviceInfoCallbacks = ConcurrentHashMap<String, Any>()

    // Legacy Android <= 13 serialized resolution queue
    private val resolveQueue = ConcurrentLinkedQueue<NsdServiceInfo>()
    private val resolving = AtomicBoolean(false)

    private val _discoveredPeers = MutableStateFlow<Map<String, PeerDevice>>(emptyMap())
    val discoveredPeers: StateFlow<Map<String, PeerDevice>> = _discoveredPeers.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private val _isAdvertising = MutableStateFlow(false)
    val isAdvertising: StateFlow<Boolean> = _isAdvertising.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun getLocalIpv4Address(): String? {
        return runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return null
            var fallback: String? = null
            for (iface in interfaces) {
                if (!iface.isUp || iface.isLoopback) continue
                val addresses = iface.inetAddresses
                for (addr in addresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = addr.hostAddress ?: continue
                        val ifaceName = iface.name.lowercase()
                        if (ifaceName.contains("wlan") || ifaceName.contains("p2p") || ifaceName.contains("eth") || ifaceName.contains("ap")) {
                            return ip
                        }
                        if (fallback == null) fallback = ip
                    }
                }
            }
            fallback
        }.getOrNull()
    }

    private fun acquireMulticastLock() {
        runCatching {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("LocalCastNsdLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        }
    }

    private fun releaseMulticastLock() {
        runCatching {
            if (multicastLock?.isHeld == true) {
                multicastLock?.release()
            }
        }
    }

    fun startAdvertising(
        deviceId: String,
        displayName: String,
        avatar: DeviceAvatar,
        port: Int,
        fingerprint: String,
    ) {
        val nsd = nsdManager ?: return
        if (port <= 0) return
        stopAdvertising()
        localDeviceId = deviceId
        localListenPort = port
        acquireMulticastLock()

        val shortId = deviceId.replace("-", "").take(8)
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "${ProtocolContract.SERVICE_NAME_PREFIX}$shortId"
            serviceType = ProtocolContract.SERVICE_TYPE
            this.port = port
            setAttribute("v", ProtocolContract.PROTOCOL_VERSION.toString())
            setAttribute("id", deviceId)
            setAttribute("name", displayName.take(40))
            setAttribute("os", DeviceOs.ANDROID.name)
            setAttribute("av", avatar.id)
            setAttribute("fp", fingerprint.take(32))
            setAttribute("port", port.toString())
        }

        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                registeredServiceName = info.serviceName
                _isAdvertising.value = true
                _error.value = null
            }

            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                _isAdvertising.value = false
                _error.value = "Error al anunciar mDNS (código $errorCode)"
            }

            override fun onServiceUnregistered(arg0: NsdServiceInfo) {
                _isAdvertising.value = false
            }

            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                _isAdvertising.value = false
            }
        }

        registrationListener = listener
        runCatching {
            nsd.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            _isAdvertising.value = false
            _error.value = "mDNS no disponible: ${it.localizedMessage ?: "error desconocido"}"
        }
    }

    fun stopAdvertising() {
        val listener = registrationListener
        registrationListener = null
        registeredServiceName = null
        val nsd = nsdManager
        if (listener != null && nsd != null) {
            runCatching { nsd.unregisterService(listener) }
        }
        _isAdvertising.value = false
    }

    fun startDiscovery(deviceId: String) {
        val nsd = nsdManager ?: run {
            _error.value = "Este dispositivo no admite descubrimiento mDNS"
            return
        }
        localDeviceId = deviceId
        stopDiscovery()
        acquireMulticastLock()

        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isDiscovering.value = false
                _error.value = "Error al iniciar búsqueda mDNS (código $errorCode)"
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                _isDiscovering.value = false
            }

            override fun onDiscoveryStarted(serviceType: String) {
                _isDiscovering.value = true
                _error.value = null
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _isDiscovering.value = false
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (!serviceInfo.serviceType.contains("_localcast", ignoreCase = true)) return
                val selfName = registeredServiceName
                if (selfName != null && serviceInfo.serviceName.equals(selfName, ignoreCase = true)) return

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    registerLiveServiceCallback(nsd, serviceInfo)
                } else {
                    resolveQueue.offer(serviceInfo)
                    drainResolveQueue()
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val lostName = serviceInfo.serviceName
                unregisterLiveServiceCallback(lostName)
                val removedId = serviceNameToPeerId.remove(lostName)
                _discoveredPeers.update { current ->
                    when {
                        removedId != null -> current - removedId
                        else -> current.filterValues { peer ->
                            val short = peer.id.replace("-", "").take(8)
                            !lostName.contains(short, ignoreCase = true)
                        }
                    }
                }
            }
        }

        discoveryListener = listener
        runCatching {
            nsd.discoverServices(ProtocolContract.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        }.onFailure {
            _isDiscovering.value = false
            _error.value = "No se pudo iniciar mDNS: ${it.localizedMessage ?: "error desconocido"}"
        }
    }

    fun stopDiscovery() {
        val listener = discoveryListener
        discoveryListener = null
        resolveQueue.clear()
        resolving.set(false)
        clearAllLiveCallbacks()
        val nsd = nsdManager
        if (listener != null && nsd != null) {
            runCatching { nsd.stopServiceDiscovery(listener) }
        }
        _isDiscovering.value = false
    }

    fun refresh(deviceId: String) {
        serviceNameToPeerId.clear()
        _discoveredPeers.value = emptyMap()
        startDiscovery(deviceId)
    }

    fun release() {
        stopDiscovery()
        stopAdvertising()
        releaseMulticastLock()
        runCatching { callbackExecutor.shutdownNow() }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun registerLiveServiceCallback(nsd: NsdManager, serviceInfo: NsdServiceInfo) {
        val serviceName = serviceInfo.serviceName
        if (serviceInfoCallbacks.containsKey(serviceName)) return

        val callback = object : NsdManager.ServiceInfoCallback {
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) {
                serviceInfoCallbacks.remove(serviceName)
            }

            override fun onServiceUpdated(updatedInfo: NsdServiceInfo) {
                val hostAddr = pickPreferredHost(updatedInfo.hostAddresses)
                publishResolvedPeer(updatedInfo, hostAddr)
            }

            override fun onServiceLost() {
                serviceInfoCallbacks.remove(serviceName)
                val removedId = serviceNameToPeerId.remove(serviceName)
                if (removedId != null) {
                    _discoveredPeers.update { it - removedId }
                }
            }

            override fun onServiceInfoCallbackUnregistered() {
                serviceInfoCallbacks.remove(serviceName)
            }
        }

        serviceInfoCallbacks[serviceName] = callback
        runCatching {
            nsd.registerServiceInfoCallback(serviceInfo, callbackExecutor, callback)
        }.onFailure {
            serviceInfoCallbacks.remove(serviceName)
        }
    }

    private fun unregisterLiveServiceCallback(serviceName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val cb = serviceInfoCallbacks.remove(serviceName) as? NsdManager.ServiceInfoCallback ?: return
            runCatching { nsdManager?.unregisterServiceInfoCallback(cb) }
        }
    }

    private fun clearAllLiveCallbacks() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val nsd = nsdManager
            serviceInfoCallbacks.values.forEach { raw ->
                val cb = raw as? NsdManager.ServiceInfoCallback
                if (cb != null && nsd != null) {
                    runCatching { nsd.unregisterServiceInfoCallback(cb) }
                }
            }
        }
        serviceInfoCallbacks.clear()
    }

    private fun pickPreferredHost(addresses: List<InetAddress>): String? {
        val ipv4 = addresses.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
        if (ipv4 != null) return ipv4.hostAddress
        val anyValid = addresses.firstOrNull { !it.isLoopbackAddress }
        return anyValid?.hostAddress
    }

    @Suppress("DEPRECATION")
    private fun drainResolveQueue() {
        val nsd = nsdManager ?: run {
            resolving.set(false)
            return
        }
        if (!resolving.compareAndSet(false, true)) return
        val next = resolveQueue.poll()
        if (next == null) {
            resolving.set(false)
            return
        }

        val resolveListener = object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                resolving.set(false)
                drainResolveQueue()
            }

            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                publishResolvedPeer(serviceInfo, serviceInfo.host?.hostAddress)
                resolving.set(false)
                drainResolveQueue()
            }
        }

        runCatching {
            nsd.resolveService(next, resolveListener)
        }.onFailure {
            resolving.set(false)
            drainResolveQueue()
        }
    }

    private fun publishResolvedPeer(serviceInfo: NsdServiceInfo, hostAddr: String?) {
        if (hostAddr.isNullOrBlank()) return
        val attrs = serviceInfo.attributes
        val id = attrs.readString("id")?.takeIf { it.isNotBlank() } ?: serviceInfo.serviceName
        val port = attrs.readString("port")?.toIntOrNull() ?: serviceInfo.port
        if (port !in 1..65535) return

        // Strict self-discovery filtering
        if (id == localDeviceId) return
        val myIp = getLocalIpv4Address()
        if (!myIp.isNullOrBlank() && hostAddr == myIp && port == localListenPort) return

        val name = attrs.readString("name")?.takeIf { it.isNotBlank() } ?: serviceInfo.serviceName
        val os = DeviceOs.fromCode(attrs.readString("os"))
        val avatar = DeviceAvatar.fromId(attrs.readString("av"))
        val fp = attrs.readString("fp").orEmpty()

        val peer = PeerDevice(
            id = id,
            name = name,
            os = os,
            avatar = avatar,
            host = hostAddr,
            port = port,
            certificateFingerprint = fp,
            discoveryMethod = "mDNS",
            connectionState = ConnectionState.DISCOVERED,
            lastSeenAt = System.currentTimeMillis(),
        )
        serviceNameToPeerId[serviceInfo.serviceName] = peer.id
        _discoveredPeers.update { it + (peer.id to peer) }
    }

    private fun Map<String, ByteArray>.readString(key: String): String? {
        val bytes = this[key] ?: return null
        return String(bytes, StandardCharsets.UTF_8).trim()
    }
}
