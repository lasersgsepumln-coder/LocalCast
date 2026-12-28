package com.example.localcast.core.model

import android.net.Uri

enum class DeviceOs(val label: String) {
    ANDROID("Android"),
    WINDOWS("Windows"),
    LINUX("Linux"),
    MACOS("macOS"),
    UNKNOWN("Desconocido");

    companion object {
        fun fromCode(code: String?): DeviceOs =
            entries.firstOrNull { it.name.equals(code, ignoreCase = true) } ?: UNKNOWN
    }
}

enum class ConnectionState(val label: String) {
    DISCOVERED("Detectado"),
    CONNECTING("Conectando…"),
    PAIRING_PENDING("Confirmar vínculo"),
    CONNECTED("Conectado"),
    OFFLINE("Desconectado")
}

enum class DeviceAvatar(val id: String, val label: String) {
    PHONE("phone", "Teléfono"),
    TABLET("tablet", "Tablet"),
    LAPTOP("laptop", "Portátil"),
    BOLT("bolt", "Pulso"),
    SHIELD("shield", "Escudo"),
    SPARK("spark", "Prisma");

    companion object {
        fun fromId(id: String?): DeviceAvatar =
            entries.firstOrNull { it.id == id } ?: PHONE
    }
}

enum class ThemeMode(val id: String, val label: String) {
    DARK("dark", "Oscuro"),
    LIGHT("light", "Claro"),
    AUTO("auto", "Automático");

    companion object {
        fun fromId(id: String?): ThemeMode =
            entries.firstOrNull { it.id == id } ?: DARK
    }
}

enum class AccentPreset(val id: String, val label: String) {
    ELECTRIC_VIOLET("violet", "Morado eléctrico"),
    CYAN_PULSE("cyan", "Cian orbital"),
    INDIGO_GLASS("indigo", "Índigo cristal"),
    MAGENTA_NOVA("magenta", "Magenta pulso");

    companion object {
        fun fromId(id: String?): AccentPreset =
            entries.firstOrNull { it.id == id } ?: ELECTRIC_VIOLET
    }
}

enum class FileCategory(val label: String) {
    APK("APK"),
    ARCHIVE("ZIP"),
    PDF("PDF"),
    IMAGE("Imagen"),
    VIDEO("Video"),
    AUDIO("Audio"),
    DOCUMENT("Documento"),
    OTHER("Archivo");

    companion object {
        fun detect(fileName: String, mimeType: String?): FileCategory {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            val mime = mimeType?.lowercase().orEmpty()
            return when {
                ext == "apk" || mime == "application/vnd.android.package-archive" -> APK
                ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2") || mime.contains("zip") || mime.contains("compressed") -> ARCHIVE
                ext == "pdf" || mime == "application/pdf" -> PDF
                mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic") -> IMAGE
                mime.startsWith("video/") || ext in setOf("mp4", "mkv", "webm", "mov", "avi") -> VIDEO
                mime.startsWith("audio/") || ext in setOf("mp3", "wav", "ogg", "flac", "m4a", "aac") -> AUDIO
                mime.startsWith("text/") || ext in setOf("txt", "md", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "csv", "json", "xml") -> DOCUMENT
                else -> OTHER
            }
        }
    }
}

enum class MessageDeliveryStatus(val label: String) {
    SENDING("Enviando"),
    SENT("Enviado"),
    DELIVERED("Entregado"),
    FAILED("Error")
}

enum class TransferDirection(val label: String) {
    OUTGOING("Enviando"),
    INCOMING("Recibiendo")
}

enum class TransferStatus(val label: String) {
    AWAITING_ACCEPTANCE("Pendiente de aceptación"),
    QUEUED("En cola"),
    IN_PROGRESS("En progreso"),
    VERIFYING("Verificando integridad"),
    COMPLETED("Completada"),
    REJECTED("Rechazada"),
    CANCELLED("Cancelada"),
    FAILED("Fallida")
}

data class PeerDevice(
    val id: String,
    val name: String,
    val os: DeviceOs = DeviceOs.ANDROID,
    val avatar: DeviceAvatar = DeviceAvatar.PHONE,
    val host: String,
    val port: Int,
    val certificateFingerprint: String = "",
    val isTrusted: Boolean = false,
    val isAvailable: Boolean = true,
    val discoveryMethod: String = "mDNS",
    val connectionState: ConnectionState = ConnectionState.DISCOVERED,
    val lastSeenAt: Long = System.currentTimeMillis(),
)

data class AppSettings(
    val deviceId: String = "",
    val deviceName: String = "",
    val avatar: DeviceAvatar = DeviceAvatar.PHONE,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accentPreset: AccentPreset = AccentPreset.ELECTRIC_VIOLET,
    val notificationsEnabled: Boolean = true,
    val destinationTreeUri: String? = null,
    val destinationDisplayName: String = "Descargas/LocalCast (interna)",
    val isDiscoverable: Boolean = true,
    val autoDiscovery: Boolean = true,
    val wifiDirectEnabled: Boolean = false,
    val defaultEphemeral: Boolean = false,
    val requireTransferConsent: Boolean = true,
)

data class MessageAttachment(
    val id: String,
    val messageId: String,
    val transferId: String? = null,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val category: FileCategory = FileCategory.detect(fileName, mimeType),
    val sha256: String = "",
    val localUri: String? = null,
    val status: TransferStatus = TransferStatus.AWAITING_ACCEPTANCE,
    val progress: Float = 0f,
    val bytesTransferred: Long = 0L,
)

data class ChatMessage(
    val id: String,
    val conversationId: String,
    val senderId: String,
    val senderName: String,
    val isFromMe: Boolean,
    val text: String,
    val timestamp: Long,
    val deliveryStatus: MessageDeliveryStatus = MessageDeliveryStatus.SENT,
    val isBroadcast: Boolean = false,
    val attachments: List<MessageAttachment> = emptyList(),
)

data class ConversationSummary(
    val id: String,
    val peerId: String,
    val peerName: String,
    val peerOs: DeviceOs,
    val peerAvatar: DeviceAvatar,
    val lastMessagePreview: String,
    val lastMessageAt: Long,
    val unreadCount: Int,
    val isEphemeral: Boolean,
    val isConnected: Boolean,
)

data class TransferRecord(
    val id: String,
    val batchId: String? = null,
    val peerId: String,
    val peerName: String,
    val messageId: String? = null,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val category: FileCategory,
    val direction: TransferDirection,
    val status: TransferStatus,
    val bytesTransferred: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val sha256Expected: String = "",
    val sha256Actual: String = "",
    val sourceUri: String? = null,
    val savedUri: String? = null,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isVerified: Boolean = false,
)

data class IncomingPairingRequest(
    val requestId: String,
    val peerId: String,
    val peerName: String,
    val peerOs: DeviceOs,
    val peerAvatar: DeviceAvatar,
    val host: String,
    val port: Int,
    val certificateFingerprint: String,
    val verificationCode: String,
    val isIncoming: Boolean,
)

data class IncomingFileOffer(
    val transferId: String,
    val peerId: String,
    val peerName: String,
    val messageId: String?,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val sha256: String,
    val isApk: Boolean,
)

data class BroadcastRecipientStatus(
    val peerId: String,
    val peerName: String,
    val status: MessageDeliveryStatus,
    val detail: String = "",
)

data class BroadcastSession(
    val broadcastId: String,
    val text: String,
    val attachmentCount: Int,
    val createdAt: Long,
    val recipients: List<BroadcastRecipientStatus>,
)

data class PairingPayload(
    val deviceId: String,
    val name: String,
    val os: DeviceOs,
    val avatar: DeviceAvatar,
    val host: String,
    val port: Int,
    val fingerprint: String,
    val pairingCode: String,
) {
    fun toUriString(): String {
        return Uri.Builder()
            .scheme("localcast")
            .authority("pair")
            .appendQueryParameter("v", ProtocolContract.PROTOCOL_VERSION.toString())
            .appendQueryParameter("id", deviceId)
            .appendQueryParameter("name", name)
            .appendQueryParameter("os", os.name)
            .appendQueryParameter("av", avatar.id)
            .appendQueryParameter("host", host)
            .appendQueryParameter("port", port.toString())
            .appendQueryParameter("fp", fingerprint)
            .appendQueryParameter("code", pairingCode)
            .build()
            .toString()
    }

    companion object {
        fun parse(raw: String): PairingPayload? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("localcast://pair")) return null
            val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
            val id = uri.getQueryParameter("id")?.takeIf { it.isNotBlank() } ?: return null
            val name = uri.getQueryParameter("name")?.takeIf { it.isNotBlank() } ?: "Dispositivo"
            val os = DeviceOs.fromCode(uri.getQueryParameter("os"))
            val avatar = DeviceAvatar.fromId(uri.getQueryParameter("av"))
            val host = uri.getQueryParameter("host")?.takeIf { it.isNotBlank() } ?: return null
            val port = uri.getQueryParameter("port")?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            val fp = uri.getQueryParameter("fp").orEmpty()
            val code = uri.getQueryParameter("code")?.takeIf { it.isNotBlank() } ?: return null
            return PairingPayload(id, name, os, avatar, host, port, fp, code)
        }
    }
}

data class PendingAttachment(
    val uriString: String,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val category: FileCategory,
)

data class NetworkStatus(
    val localIp: String? = null,
    val serverPort: Int = 0,
    val isServerRunning: Boolean = false,
    val isDiscovering: Boolean = false,
    val isAdvertising: Boolean = false,
    val mdnsError: String? = null,
    val wifiDirectStatus: String = "Inactivo",
    val wifiDirectPeersCount: Int = 0,
    val wifiDirectSupported: Boolean = false,
    val certificateFingerprint: String = "",
    val activePairingCode: String = "",
)
