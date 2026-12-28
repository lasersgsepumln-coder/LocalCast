package com.example.localcast.core.model

import org.json.JSONArray
import org.json.JSONObject

/**
 * LocalCast Wire Protocol v1 (cross-platform contract for Android, Windows, and Linux).
 *
 * Transport: TCP + TLS 1.3 (fallback TLS 1.2) using self-signed X.509 certificates with
 * mutual SHA-256 fingerprint pinning (TOFU + 6-digit Short Authentication String confirmation).
 *
 * Discovery: mDNS / DNS-SD service type `_localcast._tcp.` with TXT records:
 *   v=<protocol_version>
 *   id=<stable_device_uuid>
 *   name=<utf8_display_name>
 *   os=<ANDROID|WINDOWS|LINUX|MACOS>
 *   av=<avatar_id>
 *   fp=<short_sha256_cert_fingerprint>
 *   port=<tls_listen_port>
 *
 * Framing (every frame on the TLS stream):
 *   [4 bytes big-endian unsigned int: json_header_length]
 *   [json_header_length bytes: UTF-8 JSON control envelope]
 *   [optional payload bytes when type == FILE_CHUNK: exact byteCount raw bytes]
 *
 * Control envelope JSON:
 *   { "v": 1, "type": "<FRAME_TYPE>", "id": "<frame_uuid>", "ts": <epoch_ms>, ...fields }
 */
object ProtocolContract {
    const val PROTOCOL_VERSION = 1
    const val SERVICE_TYPE = "_localcast._tcp."
    const val SERVICE_NAME_PREFIX = "LocalCast-"
    const val DEFAULT_PORT = 48250
    const val MAX_HEADER_BYTES = 1024 * 1024 // 1 MiB safety limit against malformed headers
    const val CHUNK_SIZE_BYTES = 64 * 1024   // 64 KiB streaming buffer
    const val MAX_FRAME_TEXT_CHARS = 32_000

    const val TYPE_HELLO = "HELLO"
    const val TYPE_PAIR_REQUEST = "PAIR_REQUEST"
    const val TYPE_PAIR_RESPONSE = "PAIR_RESPONSE"
    const val TYPE_TEXT_MESSAGE = "TEXT_MESSAGE"
    const val TYPE_MESSAGE_ACK = "MESSAGE_ACK"
    const val TYPE_FILE_OFFER = "FILE_OFFER"
    const val TYPE_FILE_DECISION = "FILE_DECISION"
    const val TYPE_FILE_CHUNK = "FILE_CHUNK"
    const val TYPE_FILE_COMPLETE = "FILE_COMPLETE"
    const val TYPE_FILE_CANCEL = "FILE_CANCEL"
    const val TYPE_BROADCAST_MESSAGE = "BROADCAST_MESSAGE"
    const val TYPE_BROADCAST_ACK = "BROADCAST_ACK"
    const val TYPE_HEARTBEAT = "HEARTBEAT"
    const val TYPE_DISCONNECT = "DISCONNECT"

    fun baseEnvelope(type: String, id: String = java.util.UUID.randomUUID().toString()): JSONObject {
        return JSONObject()
            .put("v", PROTOCOL_VERSION)
            .put("type", type)
            .put("id", id)
            .put("ts", System.currentTimeMillis())
    }

    fun hello(
        deviceId: String,
        name: String,
        os: DeviceOs,
        avatar: DeviceAvatar,
        fingerprint: String,
        listenPort: Int,
        isTrustedBySender: Boolean,
    ): JSONObject = baseEnvelope(TYPE_HELLO)
        .put("deviceId", deviceId)
        .put("name", name)
        .put("os", os.name)
        .put("avatar", avatar.id)
        .put("fp", fingerprint)
        .put("port", listenPort)
        .put("trusted", isTrustedBySender)

    fun pairRequest(
        requestId: String,
        deviceId: String,
        name: String,
        os: DeviceOs,
        avatar: DeviceAvatar,
        fingerprint: String,
        listenPort: Int,
        pairingCode: String,
    ): JSONObject = baseEnvelope(TYPE_PAIR_REQUEST, requestId)
        .put("deviceId", deviceId)
        .put("name", name)
        .put("os", os.name)
        .put("avatar", avatar.id)
        .put("fp", fingerprint)
        .put("port", listenPort)
        .put("code", pairingCode)

    fun pairResponse(
        requestId: String,
        accepted: Boolean,
        deviceId: String,
        name: String,
        fingerprint: String,
        reason: String = "",
    ): JSONObject = baseEnvelope(TYPE_PAIR_RESPONSE, requestId)
        .put("accepted", accepted)
        .put("deviceId", deviceId)
        .put("name", name)
        .put("fp", fingerprint)
        .put("reason", reason)

    fun textMessage(
        messageId: String,
        conversationId: String,
        senderId: String,
        senderName: String,
        text: String,
        isEphemeral: Boolean,
        isBroadcast: Boolean,
        broadcastId: String?,
        attachments: List<JSONObject>,
    ): JSONObject = baseEnvelope(
        if (isBroadcast) TYPE_BROADCAST_MESSAGE else TYPE_TEXT_MESSAGE,
        messageId
    )
        .put("conversationId", conversationId)
        .put("senderId", senderId)
        .put("senderName", senderName)
        .put("text", text.take(MAX_FRAME_TEXT_CHARS))
        .put("ephemeral", isEphemeral)
        .put("broadcast", isBroadcast)
        .apply {
            if (!broadcastId.isNullOrBlank()) put("broadcastId", broadcastId)
            val array = JSONArray()
            attachments.forEach { array.put(it) }
            put("attachments", array)
        }

    fun messageAck(
        messageId: String,
        receiverId: String,
        isBroadcast: Boolean,
        broadcastId: String?,
    ): JSONObject = baseEnvelope(
        if (isBroadcast) TYPE_BROADCAST_ACK else TYPE_MESSAGE_ACK,
        messageId
    )
        .put("receiverId", receiverId)
        .put("status", "DELIVERED")
        .apply {
            if (!broadcastId.isNullOrBlank()) put("broadcastId", broadcastId)
        }

    fun fileOffer(
        transferId: String,
        senderId: String,
        senderName: String,
        messageId: String?,
        fileName: String,
        fileSize: Long,
        mimeType: String,
        sha256: String,
    ): JSONObject = baseEnvelope(TYPE_FILE_OFFER, transferId)
        .put("transferId", transferId)
        .put("senderId", senderId)
        .put("senderName", senderName)
        .put("messageId", messageId ?: JSONObject.NULL)
        .put("fileName", fileName)
        .put("fileSize", fileSize)
        .put("mimeType", mimeType)
        .put("sha256", sha256)

    fun fileDecision(
        transferId: String,
        accepted: Boolean,
        reason: String = "",
    ): JSONObject = baseEnvelope(TYPE_FILE_DECISION, transferId)
        .put("transferId", transferId)
        .put("accepted", accepted)
        .put("reason", reason)

    fun fileChunkHeader(
        transferId: String,
        offset: Long,
        byteCount: Int,
    ): JSONObject = baseEnvelope(TYPE_FILE_CHUNK, transferId)
        .put("transferId", transferId)
        .put("offset", offset)
        .put("byteCount", byteCount)

    fun fileComplete(
        transferId: String,
        sha256: String,
        totalBytes: Long,
        verified: Boolean,
    ): JSONObject = baseEnvelope(TYPE_FILE_COMPLETE, transferId)
        .put("transferId", transferId)
        .put("sha256", sha256)
        .put("totalBytes", totalBytes)
        .put("verified", verified)

    fun fileCancel(transferId: String, reason: String = "Cancelado por el usuario"): JSONObject =
        baseEnvelope(TYPE_FILE_CANCEL, transferId)
            .put("transferId", transferId)
            .put("reason", reason)
}
