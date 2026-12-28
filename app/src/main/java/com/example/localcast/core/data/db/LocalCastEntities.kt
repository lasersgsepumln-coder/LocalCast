package com.example.localcast.core.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "peers")
data class PeerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val os: String,
    val avatarId: String,
    val lastHost: String,
    val lastPort: Int,
    val certificateFingerprint: String,
    val isTrusted: Boolean,
    val lastSeenAt: Long,
)

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val peerId: String,
    val peerName: String,
    val peerOs: String,
    val peerAvatarId: String,
    val isEphemeral: Boolean,
    val unreadCount: Int,
    val lastMessagePreview: String,
    val lastMessageAt: Long,
)

@Entity(
    tableName = "messages",
    indices = [Index("conversationId"), Index("timestamp")]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String,
    val isFromMe: Boolean,
    val text: String,
    val timestamp: Long,
    val deliveryStatus: String,
    val isBroadcast: Boolean,
    val isEphemeral: Boolean,
)

@Entity(
    tableName = "attachments",
    indices = [Index("messageId"), Index("transferId")]
)
data class AttachmentEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val transferId: String?,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val sha256: String,
    val localUri: String?,
    val status: String,
    val progress: Float,
    val bytesTransferred: Long,
)

@Entity(
    tableName = "transfers",
    indices = [Index("createdAt"), Index("peerId")]
)
data class TransferEntity(
    @PrimaryKey val id: String,
    val batchId: String?,
    val peerId: String,
    val peerName: String,
    val messageId: String?,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val category: String,
    val direction: String,
    val status: String,
    val bytesTransferred: Long,
    val speedBytesPerSec: Long,
    val etaSeconds: Long,
    val sha256Expected: String,
    val sha256Actual: String,
    val sourceUri: String?,
    val savedUri: String?,
    val errorMessage: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val isVerified: Boolean,
)
