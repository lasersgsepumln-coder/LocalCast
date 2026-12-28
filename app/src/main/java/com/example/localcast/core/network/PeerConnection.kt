package com.example.localcast.core.network

import com.example.localcast.core.model.DeviceAvatar
import com.example.localcast.core.model.DeviceOs
import com.example.localcast.core.model.ProtocolContract
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import javax.net.ssl.SSLSocket

/**
 * Thread-safe framed JSON + binary chunk stream over an encrypted TLS socket.
 */
class PeerConnection(
    val socket: SSLSocket,
    val remoteHost: String,
    val remoteCertificateFingerprint: String,
) {
    private val writeMutex = Mutex()
    private val input = DataInputStream(BufferedInputStream(socket.inputStream, 64 * 1024))
    private val output = DataOutputStream(BufferedOutputStream(socket.outputStream, 64 * 1024))

    @Volatile var peerId: String = ""
    @Volatile var peerName: String = "Dispositivo"
    @Volatile var peerOs: DeviceOs = DeviceOs.ANDROID
    @Volatile var peerAvatar: DeviceAvatar = DeviceAvatar.PHONE
    @Volatile var peerListenPort: Int = ProtocolContract.DEFAULT_PORT
    @Volatile var isAuthenticated: Boolean = false
    @Volatile var isClosed: Boolean = false
        private set

    fun readFrameHeader(): JSONObject {
        val length = input.readInt()
        if (length <= 0 || length > ProtocolContract.MAX_HEADER_BYTES) {
            throw IOException("Longitud de trama inválida: $length bytes")
        }
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return JSONObject(String(bytes, StandardCharsets.UTF_8))
    }

    fun readExactBytes(buffer: ByteArray, length: Int) {
        input.readFully(buffer, 0, length)
    }

    suspend fun writeJsonFrame(json: JSONObject) = writeMutex.withLock {
        if (isClosed || socket.isClosed) throw IOException("Conexión cerrada")
        val bytes = json.toString().toByteArray(StandardCharsets.UTF_8)
        if (bytes.size > ProtocolContract.MAX_HEADER_BYTES) {
            throw IOException("Encabezado demasiado grande")
        }
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }

    suspend fun writeChunkFrame(header: JSONObject, payload: ByteArray, length: Int) = writeMutex.withLock {
        if (isClosed || socket.isClosed) throw IOException("Conexión cerrada")
        val headerBytes = header.toString().toByteArray(StandardCharsets.UTF_8)
        output.writeInt(headerBytes.size)
        output.write(headerBytes)
        output.write(payload, 0, length)
        output.flush()
    }

    fun close() {
        if (isClosed) return
        isClosed = true
        runCatching { socket.close() }
    }
}
