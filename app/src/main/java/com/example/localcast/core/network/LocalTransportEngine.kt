package com.example.localcast.core.network

import android.content.Context
import android.net.Uri
import com.example.localcast.core.crypto.LocalTlsManager
import com.example.localcast.core.data.preferences.SettingsDataStore
import com.example.localcast.core.data.repository.LocalCastRepository
import com.example.localcast.core.model.AppSettings
import com.example.localcast.core.model.BroadcastRecipientStatus
import com.example.localcast.core.model.BroadcastSession
import com.example.localcast.core.model.ChatMessage
import com.example.localcast.core.model.ConnectionState
import com.example.localcast.core.model.DeviceAvatar
import com.example.localcast.core.model.DeviceOs
import com.example.localcast.core.model.FileCategory
import com.example.localcast.core.model.IncomingFileOffer
import com.example.localcast.core.model.IncomingPairingRequest
import com.example.localcast.core.model.MessageAttachment
import com.example.localcast.core.model.MessageDeliveryStatus
import com.example.localcast.core.model.PairingPayload
import com.example.localcast.core.model.PeerDevice
import com.example.localcast.core.model.PendingAttachment
import com.example.localcast.core.model.ProtocolContract
import com.example.localcast.core.model.TransferDirection
import com.example.localcast.core.model.TransferRecord
import com.example.localcast.core.model.TransferStatus
import com.example.localcast.core.service.LocalCastForegroundService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket

class LocalTransportEngine(
    private val context: Context,
    private val repository: LocalCastRepository,
    private val settingsStore: SettingsDataStore,
    private val tlsManager: LocalTlsManager,
    private val notifier: LocalCastNotifier,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var sslContext: SSLContext? = null
    @Volatile private var serverSocket: SSLServerSocket? = null
    @Volatile private var acceptJob: Job? = null

    private val activeConnections = ConcurrentHashMap<String, PeerConnection>()
    private val pendingOutgoingPairing = ConcurrentHashMap<String, PeerConnection>()
    private val pendingIncomingPairing = ConcurrentHashMap<String, PeerConnection>()
    private val outgoingTransferJobs = ConcurrentHashMap<String, Job>()
    private val cancelledTransfers = ConcurrentHashMap.newKeySet<String>()
    private val outgoingFilePendingAcceptance = ConcurrentHashMap<String, PendingOutgoingFile>()
    private val incomingFileStates = ConcurrentHashMap<String, IncomingFileState>()

    private val _connectedPeers = MutableStateFlow<Map<String, PeerDevice>>(emptyMap())
    val connectedPeers: StateFlow<Map<String, PeerDevice>> = _connectedPeers.asStateFlow()

    private val _serverPort = MutableStateFlow(0)
    val serverPort: StateFlow<Int> = _serverPort.asStateFlow()

    private val _isServerRunning = MutableStateFlow(false)
    val isServerRunning: StateFlow<Boolean> = _isServerRunning.asStateFlow()

    private val _incomingPairingRequest = MutableStateFlow<IncomingPairingRequest?>(null)
    val incomingPairingRequest: StateFlow<IncomingPairingRequest?> = _incomingPairingRequest.asStateFlow()

    private val _incomingFileOffers = MutableStateFlow<List<IncomingFileOffer>>(emptyList())
    val incomingFileOffers: StateFlow<List<IncomingFileOffer>> = _incomingFileOffers.asStateFlow()

    private val _broadcastSessions = MutableStateFlow<List<BroadcastSession>>(emptyList())
    val broadcastSessions: StateFlow<List<BroadcastSession>> = _broadcastSessions.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val events: SharedFlow<String> = _events.asSharedFlow()

    private val _activePairingCode = MutableStateFlow(tlsManager.generatePairingCode())
    val activePairingCode: StateFlow<String> = _activePairingCode.asStateFlow()

    private val starting = AtomicBoolean(false)

    private data class PendingOutgoingFile(
        val transferId: String,
        val peerId: String,
        val uri: Uri,
        val fileName: String,
        val fileSize: Long,
        val sha256: String,
    )

    private class IncomingFileState(
        val transferId: String,
        val peerId: String,
        val peerName: String,
        val messageId: String?,
        val fileName: String,
        val expectedSize: Long,
        val mimeType: String,
        val expectedSha256: String,
        val target: FileStorageHelper.OutputTarget,
        val outputStream: java.io.OutputStream,
        val digest: MessageDigest = MessageDigest.getInstance("SHA-256"),
        var bytesWritten: Long = 0L,
        val startedAtMs: Long = System.currentTimeMillis(),
        var lastUiUpdateMs: Long = 0L,
        var lastBytesSample: Long = 0L,
        var lastSampleTimeMs: Long = System.currentTimeMillis(),
        var smoothedSpeed: Long = 0L,
    )

    fun regeneratePairingCode(): String {
        val next = tlsManager.generatePairingCode()
        _activePairingCode.value = next
        return next
    }

    suspend fun startServer(settings: AppSettings) = withContext(Dispatchers.IO) {
        if (_isServerRunning.value || !starting.compareAndSet(false, true)) return@withContext
        try {
            val ctx = runCatching { tlsManager.createSslContext(settings.deviceId) }
                .onFailure {
                    _events.tryEmit("Error al inicializar certificado TLS: ${it.localizedMessage ?: "error"}")
                }
                .getOrNull() ?: return@withContext
            sslContext = ctx
            val factory = ctx.serverSocketFactory
            val ss = tryBindServerSocket(factory, ProtocolContract.DEFAULT_PORT)
                ?: tryBindServerSocket(factory, 0)
            if (ss == null) {
                _events.tryEmit("No se pudo abrir el puerto TLS local")
                return@withContext
            }
            tlsManager.configureTlsProtocols(ss)
            serverSocket = ss
            _serverPort.value = ss.localPort
            _isServerRunning.value = true

            acceptJob = scope.launch {
                while (!ss.isClosed) {
                    val client = runCatching { ss.accept() as SSLSocket }.getOrNull() ?: break
                    scope.launch { handleIncomingSocket(client) }
                }
            }
        } finally {
            starting.set(false)
        }
    }

    private fun tryBindServerSocket(
        factory: javax.net.ssl.SSLServerSocketFactory,
        port: Int,
    ): SSLServerSocket? {
        return runCatching {
            val ss = factory.createServerSocket() as SSLServerSocket
            ss.reuseAddress = true
            ss.bind(InetSocketAddress(port), 32)
            ss
        }.getOrNull()
    }

    fun stopServer() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeConnections.values.forEach { it.close() }
        activeConnections.clear()
        pendingIncomingPairing.values.forEach { it.close() }
        pendingIncomingPairing.clear()
        pendingOutgoingPairing.values.forEach { it.close() }
        pendingOutgoingPairing.clear()
        _connectedPeers.value = emptyMap()
        _isServerRunning.value = false
        _serverPort.value = 0
        LocalCastForegroundService.stop(context)
    }

    private fun tuneLanSocket(socket: SSLSocket) {
        runCatching {
            socket.tcpNoDelay = true
            socket.sendBufferSize = 256 * 1024
            socket.receiveBufferSize = 256 * 1024
        }
    }

    private suspend fun handleIncomingSocket(socket: SSLSocket) {
        val remoteHost = socket.inetAddress?.hostAddress.orEmpty()
        try {
            tuneLanSocket(socket)
            tlsManager.configureTlsProtocols(socket)
            socket.soTimeout = 0
            socket.startHandshake()
            val fingerprint = tlsManager.peerFingerprintFromSocket(socket)
            val conn = PeerConnection(socket, remoteHost, fingerprint)
            readLoop(conn)
        } catch (_: Exception) {
            runCatching { socket.close() }
        }
    }

    fun connectAndPair(peer: PeerDevice, customPairingCode: String? = null) {
        scope.launch {
            val settings = settingsStore.ensureDeviceId()
            if (activeConnections.containsKey(peer.id)) {
                _events.tryEmit("Ya estás conectado a ${peer.name}")
                return@launch
            }
            val ctx = sslContext ?: tlsManager.createSslContext(settings.deviceId).also { sslContext = it }
            val code = customPairingCode?.takeIf { it.isNotBlank() } ?: tlsManager.generatePairingCode()
            val socket = runCatching {
                val raw = ctx.socketFactory.createSocket() as SSLSocket
                tuneLanSocket(raw)
                tlsManager.configureTlsProtocols(raw)
                raw.connect(InetSocketAddress(peer.host, peer.port), 5000)
                raw.startHandshake()
                raw
            }.getOrElse {
                _events.tryEmit("No se pudo conectar a ${peer.name} (${it.localizedMessage ?: "sin respuesta"})")
                return@launch
            }

            val remoteFp = tlsManager.peerFingerprintFromSocket(socket)
            val conn = PeerConnection(socket, peer.host, remoteFp)
            conn.peerId = peer.id
            conn.peerName = peer.name
            conn.peerOs = peer.os
            conn.peerAvatar = peer.avatar
            conn.peerListenPort = peer.port

            val saved = repository.getPeer(peer.id)
            val isPinnedAndTrusted = saved != null && saved.isTrusted &&
                (saved.certificateFingerprint.isBlank() || saved.certificateFingerprint == remoteFp)

            val requestId = UUID.randomUUID().toString()
            pendingOutgoingPairing[requestId] = conn

            runCatching {
                conn.writeJsonFrame(
                    ProtocolContract.hello(
                        deviceId = settings.deviceId,
                        name = settings.deviceName,
                        os = DeviceOs.ANDROID,
                        avatar = settings.avatar,
                        fingerprint = tlsManager.certificateFingerprint,
                        listenPort = _serverPort.value,
                        isTrustedBySender = isPinnedAndTrusted,
                    )
                )
                if (!isPinnedAndTrusted) {
                    conn.writeJsonFrame(
                        ProtocolContract.pairRequest(
                            requestId = requestId,
                            deviceId = settings.deviceId,
                            name = settings.deviceName,
                            os = DeviceOs.ANDROID,
                            avatar = settings.avatar,
                            fingerprint = tlsManager.certificateFingerprint,
                            listenPort = _serverPort.value,
                            pairingCode = code,
                        )
                    )
                    _incomingPairingRequest.value = IncomingPairingRequest(
                        requestId = requestId,
                        peerId = peer.id,
                        peerName = peer.name,
                        peerOs = peer.os,
                        peerAvatar = peer.avatar,
                        host = peer.host,
                        port = peer.port,
                        certificateFingerprint = remoteFp,
                        verificationCode = code,
                        isIncoming = false,
                    )
                }
                readLoop(conn)
            }.onFailure {
                pendingOutgoingPairing.remove(requestId)
                conn.close()
                _events.tryEmit("Conexión interrumpida con ${peer.name}")
            }
        }
    }

    fun connectFromQrPayload(payload: PairingPayload) {
        val peer = PeerDevice(
            id = payload.deviceId,
            name = payload.name,
            os = payload.os,
            avatar = payload.avatar,
            host = payload.host,
            port = payload.port,
            certificateFingerprint = payload.fingerprint,
            discoveryMethod = "QR / Código",
            connectionState = ConnectionState.CONNECTING,
        )
        connectAndPair(peer, payload.pairingCode)
    }

    fun respondToPairingRequest(requestId: String, accepted: Boolean) {
        scope.launch {
            val req = _incomingPairingRequest.value
            if (req?.requestId == requestId) _incomingPairingRequest.value = null
            val conn = pendingIncomingPairing.remove(requestId) ?: return@launch
            val settings = settingsStore.ensureDeviceId()

            runCatching {
                conn.writeJsonFrame(
                    ProtocolContract.pairResponse(
                        requestId = requestId,
                        accepted = accepted,
                        deviceId = settings.deviceId,
                        name = settings.deviceName,
                        fingerprint = tlsManager.certificateFingerprint,
                        reason = if (accepted) "Emparejamiento aprobado" else "Rechazado por el usuario",
                    )
                )
            }

            if (accepted) {
                registerAuthenticatedConnection(conn)
                _events.tryEmit("Conectado de forma segura con ${conn.peerName}")
            } else {
                conn.close()
            }
        }
    }

    fun disconnectPeer(peerId: String) {
        scope.launch {
            val conn = activeConnections.remove(peerId)
            if (conn != null) {
                runCatching { conn.writeJsonFrame(ProtocolContract.baseEnvelope(ProtocolContract.TYPE_DISCONNECT)) }
                conn.close()
            }
            _connectedPeers.update { it - peerId }
        }
    }

    private suspend fun readLoop(conn: PeerConnection) {
        try {
            while (!conn.isClosed && !conn.socket.isClosed) {
                val header = conn.readFrameHeader()
                handleIncomingFrame(conn, header)
            }
        } catch (_: Exception) {
            // Normal disconnect or network reset
        } finally {
            cleanupConnection(conn)
        }
    }

    private suspend fun handleIncomingFrame(conn: PeerConnection, header: JSONObject) {
        val type = header.optString("type")
        val settings = settingsStore.settingsFlow.first()

        when (type) {
            ProtocolContract.TYPE_HELLO -> {
                conn.peerId = header.optString("deviceId").ifBlank { conn.peerId }
                conn.peerName = header.optString("name").ifBlank { conn.peerName }
                conn.peerOs = DeviceOs.fromCode(header.optString("os"))
                conn.peerAvatar = DeviceAvatar.fromId(header.optString("avatar"))
                conn.peerListenPort = header.optInt("port", ProtocolContract.DEFAULT_PORT)
                val saved = repository.getPeer(conn.peerId)
                val matchesPin = saved != null && saved.isTrusted &&
                    saved.certificateFingerprint.isNotBlank() &&
                    saved.certificateFingerprint == conn.remoteCertificateFingerprint
                if (matchesPin) {
                    registerAuthenticatedConnection(conn)
                    conn.writeJsonFrame(
                        ProtocolContract.hello(
                            deviceId = settings.deviceId,
                            name = settings.deviceName,
                            os = DeviceOs.ANDROID,
                            avatar = settings.avatar,
                            fingerprint = tlsManager.certificateFingerprint,
                            listenPort = _serverPort.value,
                            isTrustedBySender = true,
                        )
                    )
                }
            }

            ProtocolContract.TYPE_PAIR_REQUEST -> {
                val requestId = header.optString("id")
                val code = header.optString("code")
                conn.peerId = header.optString("deviceId")
                conn.peerName = header.optString("name").ifBlank { "Dispositivo" }
                conn.peerOs = DeviceOs.fromCode(header.optString("os"))
                conn.peerAvatar = DeviceAvatar.fromId(header.optString("avatar"))
                conn.peerListenPort = header.optInt("port", ProtocolContract.DEFAULT_PORT)

                pendingIncomingPairing[requestId] = conn
                val request = IncomingPairingRequest(
                    requestId = requestId,
                    peerId = conn.peerId,
                    peerName = conn.peerName,
                    peerOs = conn.peerOs,
                    peerAvatar = conn.peerAvatar,
                    host = conn.remoteHost,
                    port = conn.peerListenPort,
                    certificateFingerprint = conn.remoteCertificateFingerprint,
                    verificationCode = code,
                    isIncoming = true,
                )
                _incomingPairingRequest.value = request
                notifier.notifyPairingRequest(conn.peerName, code, settings.notificationsEnabled)
            }

            ProtocolContract.TYPE_PAIR_RESPONSE -> {
                val requestId = header.optString("id")
                val accepted = header.optBoolean("accepted", false)
                pendingOutgoingPairing.remove(requestId)
                val activeReq = _incomingPairingRequest.value
                if (activeReq?.requestId == requestId) _incomingPairingRequest.value = null
                if (accepted) {
                    conn.peerId = header.optString("deviceId").ifBlank { conn.peerId }
                    conn.peerName = header.optString("name").ifBlank { conn.peerName }
                    registerAuthenticatedConnection(conn)
                    _events.tryEmit("Emparejamiento confirmado con ${conn.peerName}")
                } else {
                    _events.tryEmit("${conn.peerName} rechazó la conexión")
                    conn.close()
                }
            }

            ProtocolContract.TYPE_TEXT_MESSAGE, ProtocolContract.TYPE_BROADCAST_MESSAGE -> {
                if (!conn.isAuthenticated) return
                handleIncomingMessage(conn, header, type == ProtocolContract.TYPE_BROADCAST_MESSAGE, settings)
            }

            ProtocolContract.TYPE_MESSAGE_ACK, ProtocolContract.TYPE_BROADCAST_ACK -> {
                if (!conn.isAuthenticated) return
                val messageId = header.optString("id")
                repository.updateMessageDelivery(messageId, MessageDeliveryStatus.DELIVERED)
                val broadcastId = header.optString("broadcastId").takeIf { it.isNotBlank() }
                if (broadcastId != null) {
                    updateBroadcastRecipient(
                        broadcastId = broadcastId,
                        peerId = conn.peerId,
                        status = MessageDeliveryStatus.DELIVERED,
                        detail = "Confirmado",
                    )
                }
            }

            ProtocolContract.TYPE_FILE_OFFER -> {
                if (!conn.isAuthenticated) return
                handleIncomingFileOffer(conn, header, settings)
            }

            ProtocolContract.TYPE_FILE_DECISION -> {
                if (!conn.isAuthenticated) return
                val transferId = header.optString("transferId")
                val accepted = header.optBoolean("accepted", false)
                val pending = outgoingFilePendingAcceptance.remove(transferId)
                if (accepted && pending != null) {
                    launchOutgoingFileStream(conn, pending, settings)
                } else if (pending != null) {
                    repository.updateTransferProgress(
                        transferId = transferId,
                        status = TransferStatus.REJECTED,
                        bytes = 0L,
                        speed = 0L,
                        eta = -1L,
                        errorMessage = header.optString("reason").ifBlank { "Rechazado por el receptor" },
                    )
                    repository.updateAttachmentProgress(transferId, TransferStatus.REJECTED, 0f, 0L)
                }
            }

            ProtocolContract.TYPE_FILE_CHUNK -> {
                if (!conn.isAuthenticated) return
                handleIncomingFileChunk(conn, header, settings)
            }

            ProtocolContract.TYPE_FILE_COMPLETE -> {
                if (!conn.isAuthenticated) return
                finalizeIncomingFile(header, settings)
            }

            ProtocolContract.TYPE_FILE_CANCEL -> {
                val transferId = header.optString("transferId")
                cancelledTransfers.add(transferId)
                outgoingTransferJobs.remove(transferId)?.cancel()
                cleanupIncomingState(transferId, deletePartial = true)
                repository.updateTransferProgress(
                    transferId = transferId,
                    status = TransferStatus.CANCELLED,
                    bytes = 0L,
                    speed = 0L,
                    eta = -1L,
                    errorMessage = "Cancelada por el otro dispositivo",
                )
                repository.updateAttachmentProgress(transferId, TransferStatus.CANCELLED, 0f, 0L)
                _incomingFileOffers.update { list -> list.filterNot { it.transferId == transferId } }
            }

            ProtocolContract.TYPE_DISCONNECT -> {
                conn.close()
            }
        }
    }

    private suspend fun registerAuthenticatedConnection(conn: PeerConnection) {
        conn.isAuthenticated = true
        activeConnections[conn.peerId] = conn
        val peer = PeerDevice(
            id = conn.peerId,
            name = conn.peerName,
            os = conn.peerOs,
            avatar = conn.peerAvatar,
            host = conn.remoteHost,
            port = conn.peerListenPort,
            certificateFingerprint = conn.remoteCertificateFingerprint,
            isTrusted = true,
            isAvailable = true,
            discoveryMethod = "TLS",
            connectionState = ConnectionState.CONNECTED,
            lastSeenAt = System.currentTimeMillis(),
        )
        repository.savePeer(peer)
        _connectedPeers.update { it + (peer.id to peer) }
        LocalCastForegroundService.start(context, "${_connectedPeers.value.size} dispositivo(s) conectado(s)")
    }

    private fun cleanupConnection(conn: PeerConnection) {
        conn.close()
        if (conn.peerId.isNotBlank()) {
            activeConnections.remove(conn.peerId, conn)
            _connectedPeers.update { it - conn.peerId }
        }
        incomingFileStates.entries.filter { it.value.peerId == conn.peerId }.forEach { (id, _) ->
            cleanupIncomingState(id, deletePartial = true)
        }
        if (_connectedPeers.value.isEmpty() && outgoingTransferJobs.isEmpty()) {
            LocalCastForegroundService.stop(context)
        }
    }

    private suspend fun handleIncomingMessage(
        conn: PeerConnection,
        header: JSONObject,
        isBroadcast: Boolean,
        settings: AppSettings,
    ) {
        val messageId = header.optString("id", UUID.randomUUID().toString())
        val text = header.optString("text")
        val remoteEphemeral = header.optBoolean("ephemeral", settings.defaultEphemeral)
        val broadcastId = header.optString("broadcastId").takeIf { it.isNotBlank() }
        val attachmentsArray = header.optJSONArray("attachments") ?: JSONArray()
        val parsedAttachments = mutableListOf<MessageAttachment>()

        for (i in 0 until attachmentsArray.length()) {
            val obj = attachmentsArray.optJSONObject(i) ?: continue
            val tId = obj.optString("transferId").ifBlank { UUID.randomUUID().toString() }
            val name = FileStorageHelper.sanitizeFileName(obj.optString("fileName", "archivo"))
            val size = obj.optLong("fileSize", 0L)
            val mime = obj.optString("mimeType", "application/octet-stream")
            parsedAttachments.add(
                MessageAttachment(
                    id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                    messageId = messageId,
                    transferId = tId,
                    fileName = name,
                    fileSize = size,
                    mimeType = mime,
                    category = FileCategory.detect(name, mime),
                    sha256 = obj.optString("sha256"),
                    status = TransferStatus.AWAITING_ACCEPTANCE,
                )
            )
        }

        val effectiveEphemeral = repository.isConversationEphemeral(conn.peerId, remoteEphemeral)
        val preview = when {
            text.isNotBlank() -> text
            parsedAttachments.isNotEmpty() -> "${parsedAttachments.size} archivo(s) adjunto(s)"
            else -> "Mensaje"
        }

        repository.ensureConversation(
            peerId = conn.peerId,
            peerName = conn.peerName,
            peerOs = conn.peerOs,
            peerAvatar = conn.peerAvatar,
            isEphemeral = effectiveEphemeral,
            preview = preview,
            incrementUnread = true,
            timestamp = header.optLong("ts", System.currentTimeMillis()),
        )
        repository.saveMessage(
            message = ChatMessage(
                id = messageId,
                conversationId = conn.peerId,
                senderId = conn.peerId,
                senderName = conn.peerName,
                isFromMe = false,
                text = text,
                timestamp = header.optLong("ts", System.currentTimeMillis()),
                deliveryStatus = MessageDeliveryStatus.DELIVERED,
                isBroadcast = isBroadcast,
                attachments = parsedAttachments,
            ),
            isEphemeral = effectiveEphemeral,
        )

        runCatching {
            conn.writeJsonFrame(
                ProtocolContract.messageAck(
                    messageId = messageId,
                    receiverId = settings.deviceId,
                    isBroadcast = isBroadcast,
                    broadcastId = broadcastId,
                )
            )
        }
        notifier.notifyIncomingMessage(conn.peerName, preview, settings.notificationsEnabled)
    }

    private suspend fun handleIncomingFileOffer(
        conn: PeerConnection,
        header: JSONObject,
        settings: AppSettings,
    ) {
        val transferId = header.optString("transferId", UUID.randomUUID().toString())
        val messageId = header.optString("messageId").takeIf { it.isNotBlank() && it != "null" }
        val fileName = FileStorageHelper.sanitizeFileName(header.optString("fileName", "archivo"))
        val fileSize = header.optLong("fileSize", 0L).coerceAtLeast(0L)
        val mimeType = header.optString("mimeType", "application/octet-stream")
        val sha256 = header.optString("sha256")
        val isApk = FileStorageHelper.isApkFile(fileName, mimeType)

        repository.saveTransfer(
            TransferRecord(
                id = transferId,
                peerId = conn.peerId,
                peerName = conn.peerName,
                messageId = messageId,
                fileName = fileName,
                fileSize = fileSize,
                mimeType = mimeType,
                category = FileCategory.detect(fileName, mimeType),
                direction = TransferDirection.INCOMING,
                status = TransferStatus.AWAITING_ACCEPTANCE,
                sha256Expected = sha256,
            )
        )

        val offer = IncomingFileOffer(
            transferId = transferId,
            peerId = conn.peerId,
            peerName = conn.peerName,
            messageId = messageId,
            fileName = fileName,
            fileSize = fileSize,
            mimeType = mimeType,
            sha256 = sha256,
            isApk = isApk,
        )

        if (!settings.requireTransferConsent && !isApk) {
            acceptIncomingFile(offer)
        } else {
            _incomingFileOffers.update { it + offer }
            notifier.notifyIncomingMessage(
                senderName = "${conn.peerName} envía archivo",
                preview = "$fileName (${FileStorageHelper.formatBytes(fileSize)})",
                enabled = settings.notificationsEnabled,
            )
        }
    }

    fun acceptIncomingFile(offer: IncomingFileOffer) {
        scope.launch {
            _incomingFileOffers.update { list -> list.filterNot { it.transferId == offer.transferId } }
            val conn = activeConnections[offer.peerId]
            if (conn == null) {
                repository.updateTransferProgress(
                    offer.transferId,
                    TransferStatus.FAILED,
                    0L,
                    0L,
                    -1L,
                    errorMessage = "Dispositivo desconectado",
                )
                return@launch
            }
            val settings = settingsStore.settingsFlow.first()
            val target = runCatching {
                FileStorageHelper.createOutputTarget(
                    context = context,
                    treeUriString = settings.destinationTreeUri,
                    rawFileName = offer.fileName,
                    mimeType = offer.mimeType,
                )
            }.getOrElse {
                repository.updateTransferProgress(
                    offer.transferId,
                    TransferStatus.FAILED,
                    0L,
                    0L,
                    -1L,
                    errorMessage = "No se pudo crear archivo destino",
                )
                return@launch
            }
            val out = runCatching { target.openStream() }.getOrElse {
                target.deletePartial()
                repository.updateTransferProgress(
                    offer.transferId,
                    TransferStatus.FAILED,
                    0L,
                    0L,
                    -1L,
                    errorMessage = "No se pudo abrir archivo destino",
                )
                return@launch
            }

            incomingFileStates[offer.transferId] = IncomingFileState(
                transferId = offer.transferId,
                peerId = offer.peerId,
                peerName = offer.peerName,
                messageId = offer.messageId,
                fileName = offer.fileName,
                expectedSize = offer.fileSize,
                mimeType = offer.mimeType,
                expectedSha256 = offer.sha256,
                target = target,
                outputStream = out,
            )

            repository.updateTransferProgress(offer.transferId, TransferStatus.IN_PROGRESS, 0L, 0L, -1L)
            repository.updateAttachmentProgress(offer.transferId, TransferStatus.IN_PROGRESS, 0f, 0L)
            conn.writeJsonFrame(ProtocolContract.fileDecision(offer.transferId, accepted = true))
        }
    }

    fun rejectIncomingFile(offer: IncomingFileOffer) {
        scope.launch {
            _incomingFileOffers.update { list -> list.filterNot { it.transferId == offer.transferId } }
            activeConnections[offer.peerId]?.let { conn ->
                runCatching {
                    conn.writeJsonFrame(ProtocolContract.fileDecision(offer.transferId, accepted = false))
                }
            }
            repository.updateTransferProgress(
                offer.transferId,
                TransferStatus.REJECTED,
                0L,
                0L,
                -1L,
                errorMessage = "Rechazada por ti",
            )
            repository.updateAttachmentProgress(offer.transferId, TransferStatus.REJECTED, 0f, 0L)
        }
    }

    private suspend fun handleIncomingFileChunk(
        conn: PeerConnection,
        header: JSONObject,
        settings: AppSettings,
    ) {
        val transferId = header.optString("transferId")
        val byteCount = header.optInt("byteCount", 0)
        if (byteCount < 0 || byteCount > 2 * 1024 * 1024) {
            throw IOException("Tamaño de fragmento inválido: $byteCount")
        }
        val buffer = ByteArray(byteCount)
        if (byteCount > 0) conn.readExactBytes(buffer, byteCount)

        val state = incomingFileStates[transferId] ?: return
        if (cancelledTransfers.remove(transferId)) {
            cleanupIncomingState(transferId, deletePartial = true)
            return
        }

        state.outputStream.write(buffer, 0, byteCount)
        state.digest.update(buffer, 0, byteCount)
        state.bytesWritten += byteCount

        val now = System.currentTimeMillis()
        if (now - state.lastUiUpdateMs >= 160L || state.bytesWritten >= state.expectedSize) {
            val dt = (now - state.lastSampleTimeMs).coerceAtLeast(1L)
            val db = state.bytesWritten - state.lastBytesSample
            val instantSpeed = (db * 1000L) / dt
            state.smoothedSpeed = if (state.smoothedSpeed == 0L) instantSpeed else {
                ((state.smoothedSpeed * 7L) + (instantSpeed * 3L)) / 10L
            }
            state.lastSampleTimeMs = now
            state.lastBytesSample = state.bytesWritten
            state.lastUiUpdateMs = now

            val remaining = (state.expectedSize - state.bytesWritten).coerceAtLeast(0L)
            val eta = if (state.smoothedSpeed > 0L) remaining / state.smoothedSpeed else -1L
            val progress = if (state.expectedSize > 0L) {
                state.bytesWritten.toFloat() / state.expectedSize.toFloat()
            } else 0f

            repository.updateTransferProgress(
                transferId = transferId,
                status = TransferStatus.IN_PROGRESS,
                bytes = state.bytesWritten,
                speed = state.smoothedSpeed,
                eta = eta,
            )
            repository.updateAttachmentProgress(transferId, TransferStatus.IN_PROGRESS, progress, state.bytesWritten)
            notifier.notifyTransferProgress(
                transferId = transferId,
                fileName = state.fileName,
                percent = (progress * 100).toInt(),
                speedText = FileStorageHelper.formatSpeed(state.smoothedSpeed),
                outgoing = false,
                enabled = settings.notificationsEnabled,
            )
        }
    }

    private suspend fun finalizeIncomingFile(header: JSONObject, settings: AppSettings) {
        val transferId = header.optString("transferId")
        val state = incomingFileStates.remove(transferId) ?: return
        runCatching {
            state.outputStream.flush()
            state.outputStream.close()
        }

        val actualSha = state.digest.digest().joinToString("") { "%02x".format(it) }
        val expectedSha = state.expectedSha256.ifBlank { header.optString("sha256") }
        val verified = expectedSha.isBlank() || actualSha.equals(expectedSha, ignoreCase = true)

        if (!verified) {
            state.target.deletePartial()
            repository.updateTransferProgress(
                transferId = transferId,
                status = TransferStatus.FAILED,
                bytes = state.bytesWritten,
                speed = 0L,
                eta = -1L,
                errorMessage = "Integridad SHA-256 inválida",
                sha256Actual = actualSha,
                verified = false,
            )
            repository.updateAttachmentProgress(transferId, TransferStatus.FAILED, 0f, 0L)
            notifier.notifyTransferResult(
                transferId,
                state.fileName,
                false,
                "Falló la verificación SHA-256",
                settings.notificationsEnabled,
            )
            return
        }

        val savedUri = state.target.uri.toString()
        repository.updateTransferProgress(
            transferId = transferId,
            status = TransferStatus.COMPLETED,
            bytes = state.bytesWritten,
            speed = 0L,
            eta = 0L,
            savedUri = savedUri,
            sha256Actual = actualSha,
            verified = true,
        )
        repository.updateAttachmentProgress(
            transferId = transferId,
            status = TransferStatus.COMPLETED,
            progress = 1f,
            bytes = state.bytesWritten,
            localUri = savedUri,
        )
        notifier.notifyTransferResult(
            transferId,
            state.fileName,
            true,
            "Guardado y verificado (SHA-256)",
            settings.notificationsEnabled,
        )
    }

    private fun cleanupIncomingState(transferId: String, deletePartial: Boolean) {
        val state = incomingFileStates.remove(transferId) ?: return
        runCatching { state.outputStream.close() }
        if (deletePartial) state.target.deletePartial()
    }

    fun sendMessage(
        peerId: String,
        text: String,
        attachments: List<PendingAttachment>,
        isBroadcast: Boolean = false,
        broadcastId: String? = null,
    ) {
        scope.launch {
            val conn = activeConnections[peerId]
            val settings = settingsStore.ensureDeviceId()
            val messageId = UUID.randomUUID().toString()
            val isEphemeral = repository.isConversationEphemeral(peerId, settings.defaultEphemeral)
            val now = System.currentTimeMillis()

            val msgAttachments = mutableListOf<MessageAttachment>()
            val jsonAttachments = mutableListOf<JSONObject>()
            val preparedOffers = mutableListOf<Triple<String, PendingAttachment, String>>()

            attachments.forEach { att ->
                val transferId = UUID.randomUUID().toString()
                val sha = FileStorageHelper.computeSha256(context.contentResolver, Uri.parse(att.uriString))
                preparedOffers.add(Triple(transferId, att, sha))
                msgAttachments.add(
                    MessageAttachment(
                        id = UUID.randomUUID().toString(),
                        messageId = messageId,
                        transferId = transferId,
                        fileName = att.fileName,
                        fileSize = att.fileSize,
                        mimeType = att.mimeType,
                        category = att.category,
                        sha256 = sha,
                        localUri = att.uriString,
                        status = if (conn != null) TransferStatus.QUEUED else TransferStatus.FAILED,
                    )
                )
                jsonAttachments.add(
                    JSONObject()
                        .put("id", UUID.randomUUID().toString())
                        .put("transferId", transferId)
                        .put("fileName", att.fileName)
                        .put("fileSize", att.fileSize)
                        .put("mimeType", att.mimeType)
                        .put("sha256", sha)
                )
            }

            val peerName = conn?.peerName ?: repository.getPeer(peerId)?.name ?: "Dispositivo"
            val peerOs = conn?.peerOs ?: DeviceOs.ANDROID
            val peerAvatar = conn?.peerAvatar ?: DeviceAvatar.PHONE
            val preview = when {
                text.isNotBlank() -> text
                attachments.isNotEmpty() -> "${attachments.size} archivo(s) adjunto(s)"
                else -> ""
            }

            repository.ensureConversation(
                peerId = peerId,
                peerName = peerName,
                peerOs = peerOs,
                peerAvatar = peerAvatar,
                isEphemeral = isEphemeral,
                preview = preview,
                incrementUnread = false,
                timestamp = now,
            )
            repository.saveMessage(
                message = ChatMessage(
                    id = messageId,
                    conversationId = peerId,
                    senderId = settings.deviceId,
                    senderName = settings.deviceName,
                    isFromMe = true,
                    text = text,
                    timestamp = now,
                    deliveryStatus = if (conn != null) MessageDeliveryStatus.SENDING else MessageDeliveryStatus.FAILED,
                    isBroadcast = isBroadcast,
                    attachments = msgAttachments,
                ),
                isEphemeral = isEphemeral,
            )

            if (conn == null) {
                if (broadcastId != null) {
                    updateBroadcastRecipient(broadcastId, peerId, MessageDeliveryStatus.FAILED, "Sin conexión")
                }
                _events.tryEmit("Conéctate primero a $peerName para enviar")
                return@launch
            }

            runCatching {
                conn.writeJsonFrame(
                    ProtocolContract.textMessage(
                        messageId = messageId,
                        conversationId = settings.deviceId,
                        senderId = settings.deviceId,
                        senderName = settings.deviceName,
                        text = text,
                        isEphemeral = isEphemeral,
                        isBroadcast = isBroadcast,
                        broadcastId = broadcastId,
                        attachments = jsonAttachments,
                    )
                )
                repository.updateMessageDelivery(messageId, MessageDeliveryStatus.SENT)
                if (broadcastId != null) {
                    updateBroadcastRecipient(broadcastId, peerId, MessageDeliveryStatus.SENT, "Enviado")
                }
            }.onFailure {
                repository.updateMessageDelivery(messageId, MessageDeliveryStatus.FAILED)
                if (broadcastId != null) {
                    updateBroadcastRecipient(broadcastId, peerId, MessageDeliveryStatus.FAILED, "Error de red")
                }
                return@launch
            }

            preparedOffers.forEach { (transferId, att, sha) ->
                offerFileOverConnection(conn, settings, messageId, transferId, att, sha, broadcastId)
            }
        }
    }

    fun sendFilesToPeers(peerIds: List<String>, files: List<PendingAttachment>) {
        if (peerIds.isEmpty() || files.isEmpty()) return
        val batchId = UUID.randomUUID().toString()
        scope.launch {
            val settings = settingsStore.ensureDeviceId()
            peerIds.forEach { peerId ->
                val conn = activeConnections[peerId] ?: run {
                    _events.tryEmit("Un destinatario seleccionado no está conectado")
                    return@forEach
                }
                files.forEach { att ->
                    val transferId = UUID.randomUUID().toString()
                    val sha = FileStorageHelper.computeSha256(context.contentResolver, Uri.parse(att.uriString))
                    offerFileOverConnection(conn, settings, null, transferId, att, sha, batchId)
                }
            }
        }
    }

    fun sendBroadcast(peerIds: List<String>, text: String, attachments: List<PendingAttachment>) {
        if (peerIds.isEmpty()) return
        val broadcastId = UUID.randomUUID().toString()
        val recipients = peerIds.map { id ->
            val peerName = _connectedPeers.value[id]?.name ?: "Dispositivo"
            BroadcastRecipientStatus(id, peerName, MessageDeliveryStatus.SENDING, "Enviando…")
        }
        val session = BroadcastSession(
            broadcastId = broadcastId,
            text = text,
            attachmentCount = attachments.size,
            createdAt = System.currentTimeMillis(),
            recipients = recipients,
        )
        _broadcastSessions.update { listOf(session) + it.take(19) }
        peerIds.forEach { peerId ->
            sendMessage(peerId, text, attachments, isBroadcast = true, broadcastId = broadcastId)
        }
    }

    private fun updateBroadcastRecipient(
        broadcastId: String,
        peerId: String,
        status: MessageDeliveryStatus,
        detail: String,
    ) {
        _broadcastSessions.update { sessions ->
            sessions.map { session ->
                if (session.broadcastId != broadcastId) session
                else session.copy(
                    recipients = session.recipients.map { r ->
                        if (r.peerId == peerId) r.copy(status = status, detail = detail) else r
                    }
                )
            }
        }
    }

    private suspend fun offerFileOverConnection(
        conn: PeerConnection,
        settings: AppSettings,
        messageId: String?,
        transferId: String,
        attachment: PendingAttachment,
        sha256: String,
        batchId: String?,
    ) {
        repository.saveTransfer(
            TransferRecord(
                id = transferId,
                batchId = batchId,
                peerId = conn.peerId,
                peerName = conn.peerName,
                messageId = messageId,
                fileName = attachment.fileName,
                fileSize = attachment.fileSize,
                mimeType = attachment.mimeType,
                category = attachment.category,
                direction = TransferDirection.OUTGOING,
                status = TransferStatus.AWAITING_ACCEPTANCE,
                sha256Expected = sha256,
                sourceUri = attachment.uriString,
            )
        )
        outgoingFilePendingAcceptance[transferId] = PendingOutgoingFile(
            transferId = transferId,
            peerId = conn.peerId,
            uri = Uri.parse(attachment.uriString),
            fileName = attachment.fileName,
            fileSize = attachment.fileSize,
            sha256 = sha256,
        )
        runCatching {
            conn.writeJsonFrame(
                ProtocolContract.fileOffer(
                    transferId = transferId,
                    senderId = settings.deviceId,
                    senderName = settings.deviceName,
                    messageId = messageId,
                    fileName = attachment.fileName,
                    fileSize = attachment.fileSize,
                    mimeType = attachment.mimeType,
                    sha256 = sha256,
                )
            )
        }.onFailure {
            outgoingFilePendingAcceptance.remove(transferId)
            repository.updateTransferProgress(
                transferId,
                TransferStatus.FAILED,
                0L,
                0L,
                -1L,
                errorMessage = "Error al enviar oferta de archivo",
            )
            repository.updateAttachmentProgress(transferId, TransferStatus.FAILED, 0f, 0L)
        }
    }

    private fun launchOutgoingFileStream(
        conn: PeerConnection,
        pending: PendingOutgoingFile,
        settings: AppSettings,
    ) {
        val job = scope.launch {
            LocalCastForegroundService.start(context, "Enviando ${pending.fileName}")
            val buffer = ByteArray(ProtocolContract.CHUNK_SIZE_BYTES)
            var sent = 0L
            var lastBytes = 0L
            var lastTime = System.currentTimeMillis()
            var lastUi = 0L
            var smoothedSpeed = 0L

            try {
                repository.updateTransferProgress(pending.transferId, TransferStatus.IN_PROGRESS, 0L, 0L, -1L)
                repository.updateAttachmentProgress(pending.transferId, TransferStatus.IN_PROGRESS, 0f, 0L)

                context.contentResolver.openInputStream(pending.uri)?.use { input ->
                    while (true) {
                        if (cancelledTransfers.remove(pending.transferId)) {
                            throw CancellationException("Cancelada")
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        val chunkHeader = ProtocolContract.fileChunkHeader(pending.transferId, sent, read)
                        conn.writeChunkFrame(chunkHeader, buffer, read)
                        sent += read

                        val now = System.currentTimeMillis()
                        if (now - lastUi >= 160L || sent >= pending.fileSize) {
                            val dt = (now - lastTime).coerceAtLeast(1L)
                            val instant = ((sent - lastBytes) * 1000L) / dt
                            smoothedSpeed = if (smoothedSpeed == 0L) instant else {
                                ((smoothedSpeed * 7L) + (instant * 3L)) / 10L
                            }
                            lastTime = now
                            lastBytes = sent
                            lastUi = now

                            val remaining = (pending.fileSize - sent).coerceAtLeast(0L)
                            val eta = if (smoothedSpeed > 0L) remaining / smoothedSpeed else -1L
                            val progress = if (pending.fileSize > 0L) sent.toFloat() / pending.fileSize.toFloat() else 0f

                            repository.updateTransferProgress(
                                pending.transferId,
                                TransferStatus.IN_PROGRESS,
                                sent,
                                smoothedSpeed,
                                eta,
                            )
                            repository.updateAttachmentProgress(pending.transferId, TransferStatus.IN_PROGRESS, progress, sent)
                            notifier.notifyTransferProgress(
                                pending.transferId,
                                pending.fileName,
                                (progress * 100).toInt(),
                                FileStorageHelper.formatSpeed(smoothedSpeed),
                                outgoing = true,
                                enabled = settings.notificationsEnabled,
                            )
                        }
                    }
                } ?: throw IOException("No se pudo abrir el archivo seleccionado")

                conn.writeJsonFrame(
                    ProtocolContract.fileComplete(pending.transferId, pending.sha256, sent, verified = true)
                )
                repository.updateTransferProgress(
                    pending.transferId,
                    TransferStatus.COMPLETED,
                    sent,
                    0L,
                    0L,
                    sha256Actual = pending.sha256,
                    verified = true,
                )
                repository.updateAttachmentProgress(pending.transferId, TransferStatus.COMPLETED, 1f, sent)
                notifier.notifyTransferResult(
                    pending.transferId,
                    pending.fileName,
                    true,
                    "Entregado a ${conn.peerName}",
                    settings.notificationsEnabled,
                )
            } catch (_: CancellationException) {
                runCatching { conn.writeJsonFrame(ProtocolContract.fileCancel(pending.transferId)) }
                repository.updateTransferProgress(
                    pending.transferId,
                    TransferStatus.CANCELLED,
                    sent,
                    0L,
                    -1L,
                    errorMessage = "Cancelada por ti",
                )
                repository.updateAttachmentProgress(pending.transferId, TransferStatus.CANCELLED, 0f, sent)
            } catch (ex: Exception) {
                repository.updateTransferProgress(
                    pending.transferId,
                    TransferStatus.FAILED,
                    sent,
                    0L,
                    -1L,
                    errorMessage = ex.localizedMessage ?: "Error durante el envío",
                )
                repository.updateAttachmentProgress(pending.transferId, TransferStatus.FAILED, 0f, sent)
                notifier.notifyTransferResult(
                    pending.transferId,
                    pending.fileName,
                    false,
                    "Error al enviar",
                    settings.notificationsEnabled,
                )
            } finally {
                outgoingTransferJobs.remove(pending.transferId)
            }
        }
        outgoingTransferJobs[pending.transferId] = job
    }

    fun cancelTransfer(transferId: String) {
        scope.launch {
            cancelledTransfers.add(transferId)
            outgoingTransferJobs.remove(transferId)?.cancel()
            val pending = outgoingFilePendingAcceptance.remove(transferId)
            if (pending != null) {
                activeConnections[pending.peerId]?.let {
                    runCatching { it.writeJsonFrame(ProtocolContract.fileCancel(transferId)) }
                }
            }
            val incoming = incomingFileStates[transferId]
            if (incoming != null) {
                activeConnections[incoming.peerId]?.let {
                    runCatching { it.writeJsonFrame(ProtocolContract.fileCancel(transferId)) }
                }
                cleanupIncomingState(transferId, deletePartial = true)
            }
            repository.updateTransferProgress(
                transferId,
                TransferStatus.CANCELLED,
                0L,
                0L,
                -1L,
                errorMessage = "Cancelada por ti",
            )
            repository.updateAttachmentProgress(transferId, TransferStatus.CANCELLED, 0f, 0L)
        }
    }

    fun retryTransfer(record: TransferRecord) {
        scope.launch {
            if (record.direction != TransferDirection.OUTGOING || record.sourceUri.isNullOrBlank()) {
                _events.tryEmit("Solo se pueden reintentar envíos locales con origen disponible")
                return@launch
            }
            val conn = activeConnections[record.peerId]
            if (conn == null) {
                _events.tryEmit("Conéctate primero a ${record.peerName} para reintentar")
                return@launch
            }
            val settings = settingsStore.ensureDeviceId()
            val att = PendingAttachment(
                uriString = record.sourceUri,
                fileName = record.fileName,
                fileSize = record.fileSize,
                mimeType = record.mimeType,
                category = record.category,
            )
            val sha = record.sha256Expected.ifBlank {
                FileStorageHelper.computeSha256(context.contentResolver, Uri.parse(record.sourceUri))
            }
            offerFileOverConnection(conn, settings, record.messageId, record.id, att, sha, record.batchId)
        }
    }

    fun isPeerConnected(peerId: String): Boolean = activeConnections.containsKey(peerId)
}
