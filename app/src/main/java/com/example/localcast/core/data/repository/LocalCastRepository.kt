package com.example.localcast.core.data.repository

import com.example.localcast.core.data.db.AttachmentEntity
import com.example.localcast.core.data.db.ConversationEntity
import com.example.localcast.core.data.db.LocalCastDatabase
import com.example.localcast.core.data.db.MessageEntity
import com.example.localcast.core.data.db.PeerEntity
import com.example.localcast.core.data.db.TransferEntity
import com.example.localcast.core.model.ChatMessage
import com.example.localcast.core.model.ConnectionState
import com.example.localcast.core.model.ConversationSummary
import com.example.localcast.core.model.DeviceAvatar
import com.example.localcast.core.model.DeviceOs
import com.example.localcast.core.model.FileCategory
import com.example.localcast.core.model.MessageAttachment
import com.example.localcast.core.model.MessageDeliveryStatus
import com.example.localcast.core.model.PeerDevice
import com.example.localcast.core.model.TransferDirection
import com.example.localcast.core.model.TransferRecord
import com.example.localcast.core.model.TransferStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class LocalCastRepository(private val db: LocalCastDatabase) {

    private val peerDao = db.peerDao()
    private val conversationDao = db.conversationDao()
    private val messageDao = db.messageDao()
    private val attachmentDao = db.attachmentDao()
    private val transferDao = db.transferDao()

    val trustedPeersFlow: Flow<List<PeerDevice>> = peerDao.observeAll().map { list ->
        list.map { it.toModel() }
    }

    val conversationsFlow: Flow<List<ConversationSummary>> = conversationDao.observeAll().map { list ->
        list.map { it.toModel() }
    }

    val allMessagesFlow: Flow<Map<String, List<ChatMessage>>> = combine(
        messageDao.observeAll(),
        attachmentDao.observeAll(),
    ) { messages, attachments ->
        val byMessage = attachments.groupBy { it.messageId }
        messages.map { msg ->
            msg.toModel(byMessage[msg.id].orEmpty().map { it.toModel() })
        }.groupBy { it.conversationId }
    }

    val transfersFlow: Flow<List<TransferRecord>> = transferDao.observeAll().map { list ->
        list.map { it.toModel() }
    }

    suspend fun getPeer(peerId: String): PeerDevice? = peerDao.getById(peerId)?.toModel()

    suspend fun getTrustedPeers(): List<PeerDevice> = peerDao.getTrustedPeers().map { it.toModel() }

    suspend fun savePeer(peer: PeerDevice) {
        peerDao.upsert(
            PeerEntity(
                id = peer.id,
                name = peer.name,
                os = peer.os.name,
                avatarId = peer.avatar.id,
                lastHost = peer.host,
                lastPort = peer.port,
                certificateFingerprint = peer.certificateFingerprint,
                isTrusted = peer.isTrusted,
                lastSeenAt = peer.lastSeenAt,
            )
        )
    }

    suspend fun removeTrustedPeer(peerId: String) {
        peerDao.deleteById(peerId)
    }

    suspend fun isConversationEphemeral(conversationId: String, defaultValue: Boolean): Boolean {
        return conversationDao.getById(conversationId)?.isEphemeral ?: defaultValue
    }

    suspend fun ensureConversation(
        peerId: String,
        peerName: String,
        peerOs: DeviceOs,
        peerAvatar: DeviceAvatar,
        isEphemeral: Boolean,
        preview: String,
        incrementUnread: Boolean,
        timestamp: Long = System.currentTimeMillis(),
    ) {
        val existing = conversationDao.getById(peerId)
        conversationDao.upsert(
            ConversationEntity(
                id = peerId,
                peerId = peerId,
                peerName = peerName,
                peerOs = peerOs.name,
                peerAvatarId = peerAvatar.id,
                isEphemeral = existing?.isEphemeral ?: isEphemeral,
                unreadCount = if (incrementUnread) (existing?.unreadCount ?: 0) + 1 else (existing?.unreadCount ?: 0),
                lastMessagePreview = preview.ifBlank { existing?.lastMessagePreview.orEmpty() },
                lastMessageAt = maxOf(timestamp, existing?.lastMessageAt ?: 0L),
            )
        )
    }

    suspend fun setConversationEphemeral(conversationId: String, ephemeral: Boolean) {
        conversationDao.setEphemeral(conversationId, ephemeral)
    }

    suspend fun clearConversationUnread(conversationId: String) {
        conversationDao.clearUnread(conversationId)
    }

    suspend fun deleteConversation(conversationId: String) {
        attachmentDao.deleteForConversation(conversationId)
        messageDao.deleteForConversation(conversationId)
        conversationDao.deleteById(conversationId)
    }

    suspend fun purgeEphemeralData() {
        attachmentDao.deleteAllEphemeral()
        messageDao.deleteAllEphemeral()
        conversationDao.deleteAllEphemeral()
    }

    suspend fun saveMessage(
        message: ChatMessage,
        isEphemeral: Boolean,
    ) {
        messageDao.upsert(
            MessageEntity(
                id = message.id,
                conversationId = message.conversationId,
                senderId = message.senderId,
                senderName = message.senderName,
                isFromMe = message.isFromMe,
                text = message.text,
                timestamp = message.timestamp,
                deliveryStatus = message.deliveryStatus.name,
                isBroadcast = message.isBroadcast,
                isEphemeral = isEphemeral,
            )
        )
        if (message.attachments.isNotEmpty()) {
            attachmentDao.upsertAll(
                message.attachments.map { att ->
                    AttachmentEntity(
                        id = att.id,
                        messageId = message.id,
                        transferId = att.transferId,
                        fileName = att.fileName,
                        fileSize = att.fileSize,
                        mimeType = att.mimeType,
                        sha256 = att.sha256,
                        localUri = att.localUri,
                        status = att.status.name,
                        progress = att.progress,
                        bytesTransferred = att.bytesTransferred,
                    )
                }
            )
        }
    }

    suspend fun updateMessageDelivery(messageId: String, status: MessageDeliveryStatus) {
        messageDao.updateDeliveryStatus(messageId, status.name)
    }

    suspend fun updateAttachmentProgress(
        transferId: String,
        status: TransferStatus,
        progress: Float,
        bytes: Long,
        localUri: String? = null,
    ) {
        attachmentDao.updateProgressByTransferId(
            transferId = transferId,
            status = status.name,
            progress = progress.coerceIn(0f, 1f),
            bytes = bytes,
            localUri = localUri,
        )
    }

    suspend fun saveTransfer(transfer: TransferRecord) {
        transferDao.upsert(
            TransferEntity(
                id = transfer.id,
                batchId = transfer.batchId,
                peerId = transfer.peerId,
                peerName = transfer.peerName,
                messageId = transfer.messageId,
                fileName = transfer.fileName,
                fileSize = transfer.fileSize,
                mimeType = transfer.mimeType,
                category = transfer.category.name,
                direction = transfer.direction.name,
                status = transfer.status.name,
                bytesTransferred = transfer.bytesTransferred,
                speedBytesPerSec = transfer.speedBytesPerSec,
                etaSeconds = transfer.etaSeconds,
                sha256Expected = transfer.sha256Expected,
                sha256Actual = transfer.sha256Actual,
                sourceUri = transfer.sourceUri,
                savedUri = transfer.savedUri,
                errorMessage = transfer.errorMessage,
                createdAt = transfer.createdAt,
                updatedAt = transfer.updatedAt,
                isVerified = transfer.isVerified,
            )
        )
    }

    suspend fun getTransfer(transferId: String): TransferRecord? = transferDao.getById(transferId)?.toModel()

    suspend fun updateTransferProgress(
        transferId: String,
        status: TransferStatus,
        bytes: Long,
        speed: Long,
        eta: Long,
        errorMessage: String? = null,
        savedUri: String? = null,
        sha256Actual: String = "",
        verified: Boolean = false,
    ) {
        transferDao.updateProgress(
            transferId = transferId,
            status = status.name,
            bytes = bytes,
            speed = speed,
            eta = eta,
            updatedAt = System.currentTimeMillis(),
            errorMessage = errorMessage,
            savedUri = savedUri,
            sha256Actual = sha256Actual,
            verified = verified,
        )
    }

    suspend fun deleteFinishedTransfers() = transferDao.deleteFinished()

    suspend fun deleteAllHistory() {
        attachmentDao.deleteAll()
        messageDao.deleteAll()
        conversationDao.deleteAll()
        transferDao.deleteAll()
    }

    private fun PeerEntity.toModel() = PeerDevice(
        id = id,
        name = name,
        os = DeviceOs.fromCode(os),
        avatar = DeviceAvatar.fromId(avatarId),
        host = lastHost,
        port = lastPort,
        certificateFingerprint = certificateFingerprint,
        isTrusted = isTrusted,
        isAvailable = false,
        discoveryMethod = "Guardado",
        connectionState = ConnectionState.OFFLINE,
        lastSeenAt = lastSeenAt,
    )

    private fun ConversationEntity.toModel() = ConversationSummary(
        id = id,
        peerId = peerId,
        peerName = peerName,
        peerOs = DeviceOs.fromCode(peerOs),
        peerAvatar = DeviceAvatar.fromId(peerAvatarId),
        lastMessagePreview = lastMessagePreview,
        lastMessageAt = lastMessageAt,
        unreadCount = unreadCount,
        isEphemeral = isEphemeral,
        isConnected = false,
    )

    private fun MessageEntity.toModel(attachments: List<MessageAttachment>) = ChatMessage(
        id = id,
        conversationId = conversationId,
        senderId = senderId,
        senderName = senderName,
        isFromMe = isFromMe,
        text = text,
        timestamp = timestamp,
        deliveryStatus = runCatching { MessageDeliveryStatus.valueOf(deliveryStatus) }
            .getOrDefault(MessageDeliveryStatus.SENT),
        isBroadcast = isBroadcast,
        attachments = attachments,
    )

    private fun AttachmentEntity.toModel() = MessageAttachment(
        id = id,
        messageId = messageId,
        transferId = transferId,
        fileName = fileName,
        fileSize = fileSize,
        mimeType = mimeType,
        category = FileCategory.detect(fileName, mimeType),
        sha256 = sha256,
        localUri = localUri,
        status = runCatching { TransferStatus.valueOf(status) }
            .getOrDefault(TransferStatus.AWAITING_ACCEPTANCE),
        progress = progress,
        bytesTransferred = bytesTransferred,
    )

    private fun TransferEntity.toModel() = TransferRecord(
        id = id,
        batchId = batchId,
        peerId = peerId,
        peerName = peerName,
        messageId = messageId,
        fileName = fileName,
        fileSize = fileSize,
        mimeType = mimeType,
        category = runCatching { FileCategory.valueOf(category) }
            .getOrDefault(FileCategory.detect(fileName, mimeType)),
        direction = runCatching { TransferDirection.valueOf(direction) }
            .getOrDefault(TransferDirection.INCOMING),
        status = runCatching { TransferStatus.valueOf(status) }
            .getOrDefault(TransferStatus.QUEUED),
        bytesTransferred = bytesTransferred,
        speedBytesPerSec = speedBytesPerSec,
        etaSeconds = etaSeconds,
        sha256Expected = sha256Expected,
        sha256Actual = sha256Actual,
        sourceUri = sourceUri,
        savedUri = savedUri,
        errorMessage = errorMessage,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isVerified = isVerified,
    )
}
