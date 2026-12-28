package com.example.localcast.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PeerDao {
    @Query("SELECT * FROM peers ORDER BY isTrusted DESC, lastSeenAt DESC")
    fun observeAll(): Flow<List<PeerEntity>>

    @Query("SELECT * FROM peers WHERE id = :peerId LIMIT 1")
    suspend fun getById(peerId: String): PeerEntity?

    @Query("SELECT * FROM peers WHERE isTrusted = 1")
    suspend fun getTrustedPeers(): List<PeerEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(peer: PeerEntity)

    @Query("UPDATE peers SET isTrusted = :trusted, certificateFingerprint = :fingerprint, lastSeenAt = :timestamp WHERE id = :peerId")
    suspend fun updateTrust(peerId: String, trusted: Boolean, fingerprint: String, timestamp: Long)

    @Query("DELETE FROM peers WHERE id = :peerId")
    suspend fun deleteById(peerId: String)

    @Query("DELETE FROM peers")
    suspend fun deleteAll()
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations ORDER BY lastMessageAt DESC")
    fun observeAll(): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :conversationId LIMIT 1")
    suspend fun getById(conversationId: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(conversation: ConversationEntity)

    @Query("UPDATE conversations SET isEphemeral = :ephemeral WHERE id = :conversationId")
    suspend fun setEphemeral(conversationId: String, ephemeral: Boolean)

    @Query("UPDATE conversations SET unreadCount = 0 WHERE id = :conversationId")
    suspend fun clearUnread(conversationId: String)

    @Query("DELETE FROM conversations WHERE id = :conversationId")
    suspend fun deleteById(conversationId: String)

    @Query("DELETE FROM conversations WHERE isEphemeral = 1")
    suspend fun deleteAllEphemeral()

    @Query("DELETE FROM conversations")
    suspend fun deleteAll()
}

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    fun observeForConversation(conversationId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY timestamp ASC")
    fun observeAll(): Flow<List<MessageEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: MessageEntity)

    @Query("UPDATE messages SET deliveryStatus = :status WHERE id = :messageId")
    suspend fun updateDeliveryStatus(messageId: String, status: String)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId")
    suspend fun deleteForConversation(conversationId: String)

    @Query("DELETE FROM messages WHERE isEphemeral = 1")
    suspend fun deleteAllEphemeral()

    @Query("DELETE FROM messages")
    suspend fun deleteAll()
}

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachments")
    fun observeAll(): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE messageId = :messageId")
    fun observeForMessage(messageId: String): Flow<List<AttachmentEntity>>

    @Query("SELECT * FROM attachments WHERE transferId = :transferId LIMIT 1")
    suspend fun getByTransferId(transferId: String): AttachmentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(attachments: List<AttachmentEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(attachment: AttachmentEntity)

    @Query("UPDATE attachments SET status = :status, progress = :progress, bytesTransferred = :bytes, localUri = COALESCE(:localUri, localUri) WHERE transferId = :transferId")
    suspend fun updateProgressByTransferId(
        transferId: String,
        status: String,
        progress: Float,
        bytes: Long,
        localUri: String?,
    )

    @Query("DELETE FROM attachments WHERE messageId IN (SELECT id FROM messages WHERE conversationId = :conversationId)")
    suspend fun deleteForConversation(conversationId: String)

    @Query("DELETE FROM attachments WHERE messageId IN (SELECT id FROM messages WHERE isEphemeral = 1)")
    suspend fun deleteAllEphemeral()

    @Query("DELETE FROM attachments")
    suspend fun deleteAll()
}

@Dao
interface TransferDao {
    @Query("SELECT * FROM transfers ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<TransferEntity>>

    @Query("SELECT * FROM transfers WHERE id = :transferId LIMIT 1")
    suspend fun getById(transferId: String): TransferEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transfer: TransferEntity)

    @Query(
        "UPDATE transfers SET status = :status, bytesTransferred = :bytes, speedBytesPerSec = :speed, " +
            "etaSeconds = :eta, updatedAt = :updatedAt, errorMessage = :errorMessage, savedUri = COALESCE(:savedUri, savedUri), " +
            "sha256Actual = CASE WHEN :sha256Actual = '' THEN sha256Actual ELSE :sha256Actual END, " +
            "isVerified = :verified WHERE id = :transferId"
    )
    suspend fun updateProgress(
        transferId: String,
        status: String,
        bytes: Long,
        speed: Long,
        eta: Long,
        updatedAt: Long,
        errorMessage: String? = null,
        savedUri: String? = null,
        sha256Actual: String = "",
        verified: Boolean = false,
    )

    @Query("DELETE FROM transfers WHERE id = :transferId")
    suspend fun deleteById(transferId: String)

    @Query("DELETE FROM transfers WHERE status IN ('COMPLETED', 'CANCELLED', 'REJECTED', 'FAILED')")
    suspend fun deleteFinished()

    @Query("DELETE FROM transfers")
    suspend fun deleteAll()
}
