package com.example.localcast.core.network

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Optional Wi-Fi Direct discovery & status adapter for peer-to-peer links when no shared Wi-Fi
 * router is present. Never invents fake devices and respects Android 13+ NEARBY_WIFI_DEVICES
 * vs legacy Android <= 12 ACCESS_FINE_LOCATION.
 */
class WifiDirectManager(context: Context) {

    private val appContext = context.applicationContext
    private val manager: WifiP2pManager? =
        appContext.getSystemService(Context.WIFI_P2P_SERVICE) as? WifiP2pManager
    private var channel: WifiP2pManager.Channel? = null
    private var receiverRegistered = false

    val isSupported: Boolean = manager != null &&
        appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT)

    private val _status = MutableStateFlow(if (isSupported) "Inactivo" else "No compatible")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _wifiP2pPeers = MutableStateFlow<List<WifiP2pDevice>>(emptyList())
    val wifiP2pPeers: StateFlow<List<WifiP2pDevice>> = _wifiP2pPeers.asStateFlow()

    private val receiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION -> {
                    val state = intent.getIntExtra(WifiP2pManager.EXTRA_WIFI_STATE, -1)
                    if (state == WifiP2pManager.WIFI_P2P_STATE_ENABLED) {
                        _status.value = "Listo para buscar"
                    } else {
                        _status.value = "Wi-Fi Direct desactivado"
                        _wifiP2pPeers.value = emptyList()
                    }
                }
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    if (hasRequiredPermission()) {
                        val ch = channel ?: return
                        runCatching {
                            manager?.requestPeers(ch) { peerList ->
                                _wifiP2pPeers.value = peerList?.deviceList?.toList().orEmpty()
                            }
                        }
                    }
                }
                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val ch = channel ?: return
                    runCatching {
                        manager?.requestConnectionInfo(ch) { info ->
                            if (info != null && info.groupFormed) {
                                val ownerIp = info.groupOwnerAddress?.hostAddress.orEmpty()
                                _status.value = if (info.isGroupOwner) {
                                    "Grupo P2P activo (propietario $ownerIp)"
                                } else {
                                    "Conectado a grupo P2P ($ownerIp)"
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fun hasRequiredPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.NEARBY_WIFI_DEVICES) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery(): Boolean {
        if (!isSupported || manager == null) {
            _status.value = "No compatible"
            return false
        }
        if (!hasRequiredPermission()) {
            _status.value = "Permiso de dispositivos cercanos requerido"
            return false
        }
        if (channel == null) {
            channel = manager.initialize(appContext, appContext.mainLooper, null)
        }
        registerReceiverIfNeeded()
        val ch = channel ?: return false
        _status.value = "Buscando nodos Wi-Fi Direct…"
        manager.discoverPeers(ch, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {
                _status.value = "Explorando Wi-Fi Direct"
            }

            override fun onFailure(reason: Int) {
                _status.value = when (reason) {
                    WifiP2pManager.P2P_UNSUPPORTED -> "Wi-Fi Direct no compatible"
                    WifiP2pManager.BUSY -> "Wi-Fi Direct ocupado"
                    else -> "No se pudo iniciar Wi-Fi Direct (código $reason)"
                }
            }
        })
        return true
    }

    fun stopDiscovery() {
        val ch = channel
        val mgr = manager
        if (ch != null && mgr != null) {
            runCatching { mgr.stopPeerDiscovery(ch, null) }
        }
        unregisterReceiverIfNeeded()
        _wifiP2pPeers.value = emptyList()
        if (isSupported) {
            _status.value = "Inactivo"
        }
    }

    private fun registerReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
        }
        runCatching {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receiverRegistered = true
        }
    }

    private fun unregisterReceiverIfNeeded() {
        if (!receiverRegistered) return
        runCatching { appContext.unregisterReceiver(receiver) }
        receiverRegistered = false
    }
}
