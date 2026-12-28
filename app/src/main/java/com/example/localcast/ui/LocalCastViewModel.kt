package com.example.localcast.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.provider.DocumentsContract
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.LocalCastContainer
import com.example.localcast.core.model.AccentPreset
import com.example.localcast.core.model.AppSettings
import com.example.localcast.core.model.BroadcastSession
import com.example.localcast.core.model.ChatMessage
import com.example.localcast.core.model.ConnectionState
import com.example.localcast.core.model.ConversationSummary
import com.example.localcast.core.model.DeviceAvatar
import com.example.localcast.core.model.DeviceOs
import com.example.localcast.core.model.IncomingFileOffer
import com.example.localcast.core.model.IncomingPairingRequest
import com.example.localcast.core.model.NetworkStatus
import com.example.localcast.core.model.PairingPayload
import com.example.localcast.core.model.PeerDevice
import com.example.localcast.core.model.PendingAttachment
import com.example.localcast.core.model.ThemeMode
import com.example.localcast.core.model.TransferRecord
import com.example.localcast.core.network.FileStorageHelper
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LocalCastViewModel(
    application: Application,
    private val container: LocalCastContainer,
) : AndroidViewModel(application) {

    private val repo = container.repository
    private val settingsStore = container.settingsStore
    private val nsd = container.nsdDiscovery
    private val wifiDirect = container.wifiDirectManager
    private val engine = container.transportEngine
    private val tls = container.tlsManager
    private val connectivityManager =
        application.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    private var networkCallbackRegistered = false
    private var lastKnownIp: String? = null

    private val localNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            handleLocalNetworkChanged()
        }

        override fun onLost(network: Network) {
            handleLocalNetworkChanged()
        }
    }

    private val _selectedConversationId = MutableStateFlow<String?>(null)
    val selectedConversationId: StateFlow<String?> = _selectedConversationId.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    val settings: StateFlow<AppSettings> = settingsStore.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings(),
    )

    val incomingPairingRequest: StateFlow<IncomingPairingRequest?> = engine.incomingPairingRequest
    val incomingFileOffers: StateFlow<List<IncomingFileOffer>> = engine.incomingFileOffers
    val broadcastSessions: StateFlow<List<BroadcastSession>> = engine.broadcastSessions
    val transfers: StateFlow<List<TransferRecord>> = repo.transfersFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val allMessages: StateFlow<Map<String, List<ChatMessage>>> = repo.allMessagesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyMap(),
    )

    val peers: StateFlow<List<PeerDevice>> = combine(
        nsd.discoveredPeers,
        engine.connectedPeers,
        repo.trustedPeersFlow,
    ) { discovered, connected, saved ->
        val merged = linkedMapOf<String, PeerDevice>()
        // Real connected devices first
        connected.values.forEach { merged[it.id] = it }
        // Real mDNS discovered devices
        discovered.values.forEach { d ->
            if (!merged.containsKey(d.id)) {
                val trusted = saved.firstOrNull { it.id == d.id }
                merged[d.id] = d.copy(
                    isTrusted = trusted?.isTrusted == true,
                    connectionState = ConnectionState.DISCOVERED,
                )
            }
        }
        // Previously paired devices (offline unless discovered/connected)
        saved.filter { it.isTrusted }.forEach { s ->
            if (!merged.containsKey(s.id)) {
                merged[s.id] = s.copy(
                    isAvailable = false,
                    connectionState = ConnectionState.OFFLINE,
                )
            }
        }
        merged.values.sortedWith(
            compareByDescending<PeerDevice> { it.connectionState == ConnectionState.CONNECTED }
                .thenByDescending { it.isAvailable }
                .thenByDescending { it.isTrusted }
                .thenBy { it.name.lowercase() }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val conversations: StateFlow<List<ConversationSummary>> = combine(
        repo.conversationsFlow,
        engine.connectedPeers,
    ) { list, connected ->
        list.map { summary ->
            summary.copy(isConnected = connected.containsKey(summary.peerId))
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
    )

    val networkStatus: StateFlow<NetworkStatus> = combine(
        combine(engine.serverPort, engine.isServerRunning, nsd.isDiscovering) { port, running, discovering ->
            Triple(port, running, discovering)
        },
        combine(nsd.isAdvertising, nsd.error, wifiDirect.status) { advertising, error, p2pStatus ->
            Triple(advertising, error, p2pStatus)
        },
        combine(wifiDirect.wifiP2pPeers, engine.activePairingCode) { p2pPeers, code ->
            p2pPeers.size to code
        },
    ) { (port, running, discovering), (advertising, error, p2pStatus), (p2pCount, code) ->
        NetworkStatus(
            localIp = nsd.getLocalIpv4Address(),
            serverPort = port,
            isServerRunning = running,
            isDiscovering = discovering,
            isAdvertising = advertising,
            mdnsError = error,
            wifiDirectStatus = p2pStatus,
            wifiDirectPeersCount = p2pCount,
            wifiDirectSupported = wifiDirect.isSupported,
            certificateFingerprint = tls.certificateFingerprint,
            activePairingCode = code,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = NetworkStatus(),
    )

    val wifiDirectPeers = wifiDirect.wifiP2pPeers

    init {
        viewModelScope.launch {
            engine.events.collect { msg -> _snackbarEvents.tryEmit(msg) }
        }
        viewModelScope.launch {
            // Initialize local identity, TLS server, and purge prior-session ephemeral chats
            val initial = settingsStore.ensureDeviceId()
            repo.purgeEphemeralData()
            engine.startServer(initial)

            // Wait briefly for server port then advertise & discover if enabled
            engine.serverPort.first { it > 0 }
            if (initial.isDiscoverable) {
                nsd.startAdvertising(
                    deviceId = initial.deviceId,
                    displayName = initial.deviceName,
                    avatar = initial.avatar,
                    port = engine.serverPort.value,
                    fingerprint = tls.certificateFingerprint,
                )
            }
            if (initial.autoDiscovery) {
                nsd.startDiscovery(initial.deviceId)
            }
            registerLocalNetworkCallback()
        }
    }

    private fun registerLocalNetworkCallback() {
        if (networkCallbackRegistered) return
        val cm = connectivityManager ?: return
        // Match Wi-Fi and Ethernet WITHOUT requiring NET_CAPABILITY_INTERNET so offline LANs trigger updates
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()
        runCatching {
            cm.registerNetworkCallback(request, localNetworkCallback)
            networkCallbackRegistered = true
        }
    }

    private fun handleLocalNetworkChanged() {
        viewModelScope.launch {
            val currentIp = nsd.getLocalIpv4Address()
            if (currentIp == lastKnownIp && nsd.isDiscovering.value && nsd.isAdvertising.value) {
                return@launch
            }
            lastKnownIp = currentIp
            val s = settingsStore.ensureDeviceId()
            engine.startServer(s)
            val port = engine.serverPort.value
            if (s.isDiscoverable && port > 0 && !currentIp.isNullOrBlank()) {
                nsd.startAdvertising(
                    deviceId = s.deviceId,
                    displayName = s.deviceName,
                    avatar = s.avatar,
                    port = port,
                    fingerprint = tls.certificateFingerprint,
                )
            }
            if (s.autoDiscovery && !currentIp.isNullOrBlank()) {
                nsd.startDiscovery(s.deviceId)
            }
        }
    }

    fun onAppForegrounded() {
        viewModelScope.launch {
            val s = settingsStore.ensureDeviceId()
            engine.startServer(s)
            val port = engine.serverPort.value
            if (s.isDiscoverable && port > 0 && !nsd.isAdvertising.value) {
                nsd.startAdvertising(
                    deviceId = s.deviceId,
                    displayName = s.deviceName,
                    avatar = s.avatar,
                    port = port,
                    fingerprint = tls.certificateFingerprint,
                )
            }
            if (s.autoDiscovery && !nsd.isDiscovering.value) {
                nsd.startDiscovery(s.deviceId)
            }
        }
    }

    fun refreshDiscovery() {
        viewModelScope.launch {
            val s = settingsStore.ensureDeviceId()
            engine.startServer(s)
            nsd.refresh(s.deviceId)
            if (s.isDiscoverable && engine.serverPort.value > 0) {
                nsd.startAdvertising(
                    deviceId = s.deviceId,
                    displayName = s.deviceName,
                    avatar = s.avatar,
                    port = engine.serverPort.value,
                    fingerprint = tls.certificateFingerprint,
                )
            }
            if (s.wifiDirectEnabled) {
                wifiDirect.startDiscovery()
            }
            _snackbarEvents.tryEmit("Búsqueda mDNS actualizada")
        }
    }

    fun toggleWifiDirect(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateWifiDirectEnabled(enabled)
            if (enabled) {
                val started = wifiDirect.startDiscovery()
                if (!started) {
                    _snackbarEvents.tryEmit(wifiDirect.status.value)
                }
            } else {
                wifiDirect.stopDiscovery()
            }
        }
    }

    fun connectToPeer(peer: PeerDevice) {
        engine.connectAndPair(peer)
    }

    fun connectManual(host: String, portText: String, code: String) {
        val cleanHost = host.trim()
        val port = portText.trim().toIntOrNull()
        val cleanCode = code.trim()
        if (cleanHost.isEmpty() || port == null || port !in 1..65535) {
            _snackbarEvents.tryEmit("Ingresa una IP y puerto válidos")
            return
        }
        val peer = PeerDevice(
            id = "manual_${cleanHost}_$port",
            name = "Nodo $cleanHost",
            os = DeviceOs.UNKNOWN,
            avatar = DeviceAvatar.LAPTOP,
            host = cleanHost,
            port = port,
            discoveryMethod = "Manual",
            connectionState = ConnectionState.CONNECTING,
        )
        engine.connectAndPair(peer, cleanCode.ifBlank { null })
        _snackbarEvents.tryEmit("Conectando a $cleanHost:$port…")
    }

    fun connectFromQrText(raw: String) {
        val payload = PairingPayload.parse(raw)
        if (payload == null) {
            _snackbarEvents.tryEmit("Código QR o enlace de LocalCast inválido")
            return
        }
        engine.connectFromQrPayload(payload)
        _snackbarEvents.tryEmit("Conectando con ${payload.name}…")
    }

    fun respondToPairing(requestId: String, accepted: Boolean) {
        engine.respondToPairingRequest(requestId, accepted)
    }

    fun disconnectPeer(peerId: String) {
        engine.disconnectPeer(peerId)
        _snackbarEvents.tryEmit("Dispositivo desconectado")
    }

    fun forgetPeer(peerId: String) {
        viewModelScope.launch {
            engine.disconnectPeer(peerId)
            repo.removeTrustedPeer(peerId)
            _snackbarEvents.tryEmit("Vínculo eliminado")
        }
    }

    fun openConversation(peerId: String) {
        _selectedConversationId.value = peerId
        viewModelScope.launch {
            repo.clearConversationUnread(peerId)
        }
    }

    fun closeConversation() {
        _selectedConversationId.value = null
    }

    fun toggleConversationEphemeral(conversationId: String, ephemeral: Boolean) {
        viewModelScope.launch {
            repo.setConversationEphemeral(conversationId, ephemeral)
            _snackbarEvents.tryEmit(
                if (ephemeral) "Modo temporal activado para este chat"
                else "Modo persistente activado para este chat"
            )
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            repo.deleteConversation(conversationId)
            if (_selectedConversationId.value == conversationId) {
                _selectedConversationId.value = null
            }
            _snackbarEvents.tryEmit("Conversación eliminada")
        }
    }

    fun sendChatMessage(peerId: String, text: String, attachments: List<PendingAttachment>) {
        if (text.isBlank() && attachments.isEmpty()) return
        engine.sendMessage(peerId, text.trim(), attachments)
    }

    fun sendBroadcast(peerIds: List<String>, text: String, attachments: List<PendingAttachment>) {
        if (peerIds.isEmpty()) {
            _snackbarEvents.tryEmit("Selecciona al menos un dispositivo conectado")
            return
        }
        if (text.isBlank() && attachments.isEmpty()) return
        engine.sendBroadcast(peerIds, text.trim(), attachments)
        _snackbarEvents.tryEmit("Difusión enviada a ${peerIds.size} dispositivo(s)")
    }

    fun sendFiles(peerIds: List<String>, files: List<PendingAttachment>) {
        if (peerIds.isEmpty() || files.isEmpty()) return
        engine.sendFilesToPeers(peerIds, files)
        _snackbarEvents.tryEmit("Enviando ${files.size} archivo(s) a ${peerIds.size} dispositivo(s)")
    }

    suspend fun inspectSelectedUris(uris: List<Uri>): List<PendingAttachment> {
        val ctx = getApplication<Application>()
        return uris.mapNotNull { uri ->
            FileStorageHelper.inspectUri(ctx, uri)
        }
    }

    fun acceptFileOffer(offer: IncomingFileOffer) {
        engine.acceptIncomingFile(offer)
    }

    fun rejectFileOffer(offer: IncomingFileOffer) {
        engine.rejectIncomingFile(offer)
    }

    fun cancelTransfer(transferId: String) {
        engine.cancelTransfer(transferId)
    }

    fun retryTransfer(record: TransferRecord) {
        engine.retryTransfer(record)
    }

    fun clearFinishedTransfers() {
        viewModelScope.launch {
            repo.deleteFinishedTransfers()
            _snackbarEvents.tryEmit("Historial de transferencias finalizadas limpiado")
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repo.deleteAllHistory()
            _selectedConversationId.value = null
            _snackbarEvents.tryEmit("Todo el historial local fue eliminado")
        }
    }

    fun purgeEphemeralNow() {
        viewModelScope.launch {
            repo.purgeEphemeralData()
            _snackbarEvents.tryEmit("Mensajes temporales eliminados")
        }
    }

    fun buildMyPairingPayload(): PairingPayload {
        val s = settings.value
        val n = networkStatus.value
        return PairingPayload(
            deviceId = s.deviceId,
            name = s.deviceName,
            os = DeviceOs.ANDROID,
            avatar = s.avatar,
            host = n.localIp.orEmpty(),
            port = n.serverPort,
            fingerprint = tls.shortFingerprint(n.certificateFingerprint),
            pairingCode = n.activePairingCode,
        )
    }

    fun regeneratePairingCode() {
        engine.regeneratePairingCode()
    }

    fun shortFingerprint(fp: String): String = tls.shortFingerprint(fp)

    fun updateDeviceName(name: String) {
        viewModelScope.launch {
            settingsStore.updateDeviceName(name)
            val s = settingsStore.ensureDeviceId()
            if (s.isDiscoverable && engine.serverPort.value > 0) {
                nsd.startAdvertising(
                    s.deviceId,
                    s.deviceName,
                    s.avatar,
                    engine.serverPort.value,
                    tls.certificateFingerprint,
                )
            }
            _snackbarEvents.tryEmit("Nombre actualizado")
        }
    }

    fun updateAvatar(avatar: DeviceAvatar) {
        viewModelScope.launch { settingsStore.updateAvatar(avatar) }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsStore.updateThemeMode(mode) }
    }

    fun updateAccentPreset(preset: AccentPreset) {
        viewModelScope.launch { settingsStore.updateAccentPreset(preset) }
    }

    fun updateNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateNotificationsEnabled(enabled) }
    }

    fun updateDestinationFolder(treeUri: Uri?) {
        viewModelScope.launch {
            if (treeUri == null) {
                settingsStore.updateDestinationFolder(null, "Descargas/LocalCast (interna)")
                return@launch
            }
            val ctx = getApplication<Application>()
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            val label = FileStorageHelper.treeDisplayName(treeUri)
            settingsStore.updateDestinationFolder(treeUri.toString(), label)
            _snackbarEvents.tryEmit("Carpeta de recepción actualizada: $label")
        }
    }

    fun updateDiscoverable(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateDiscoverable(enabled)
            val s = settingsStore.ensureDeviceId()
            if (enabled && engine.serverPort.value > 0) {
                nsd.startAdvertising(
                    s.deviceId,
                    s.deviceName,
                    s.avatar,
                    engine.serverPort.value,
                    tls.certificateFingerprint,
                )
            } else {
                nsd.stopAdvertising()
            }
        }
    }

    fun updateAutoDiscovery(enabled: Boolean) {
        viewModelScope.launch {
            settingsStore.updateAutoDiscovery(enabled)
            val s = settingsStore.ensureDeviceId()
            if (enabled) nsd.startDiscovery(s.deviceId) else nsd.stopDiscovery()
        }
    }

    fun updateDefaultEphemeral(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateDefaultEphemeral(enabled) }
    }

    fun updateRequireTransferConsent(enabled: Boolean) {
        viewModelScope.launch { settingsStore.updateRequireTransferConsent(enabled) }
    }

    fun openSafeFolderViewer(uriString: String?) {
        val ctx = getApplication<Application>()
        val targetUri = uriString?.let { runCatching { Uri.parse(it) }.getOrNull() }
        val intent = if (targetUri != null && targetUri.scheme == "content") {
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(targetUri, "resource/folder")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val dir = FileStorageHelper.getDefaultReceiveDir(ctx)
            val folderUri = DocumentsContract.buildRootUri("com.android.externalstorage.documents", "primary")
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(folderUri, "resource/folder")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }.also {
                _snackbarEvents.tryEmit("Ruta local: ${dir.absolutePath}")
            }
        }
        runCatching { ctx.startActivity(intent) }.onFailure {
            _snackbarEvents.tryEmit("Revisa el archivo en la carpeta configurada de tu gestor de archivos")
        }
    }

    fun shareNonApkFile(uriString: String, mimeType: String) {
        val ctx = getApplication<Application>()
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, "Abrir o compartir archivo").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { ctx.startActivity(chooser) }.onFailure {
            _snackbarEvents.tryEmit("No hay aplicación disponible para abrir este archivo")
        }
    }

    override fun onCleared() {
        if (networkCallbackRegistered) {
            runCatching { connectivityManager?.unregisterNetworkCallback(localNetworkCallback) }
            networkCallbackRegistered = false
        }
        nsd.release()
        wifiDirect.stopDiscovery()
        engine.stopServer()
        super.onCleared()
    }

    class Factory(
        private val application: Application,
        private val container: LocalCastContainer,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LocalCastViewModel(application, container) as T
        }
    }
}
