package com.example.localcast.core.crypto

import android.content.Context
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.Security
import java.security.cert.X509Certificate
import java.security.spec.ECGenParameterSpec
import java.util.Date
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * Manages a persistent per-device EC P-256 self-signed X.509 certificate and creates
 * real TLS 1.3/1.2 SSLContext instances for peer-to-peer sockets without external CAs.
 *
 * Security model:
 * - Every device generates its own ECDSA P-256 keypair and X.509 certificate locally.
 * - Peer trust uses TOFU (Trust-On-First-Use) + mutual 6-digit SAS pairing confirmation.
 * - Certificate SHA-256 fingerprints are pinned in Room once paired.
 */
class LocalTlsManager(context: Context) {

    private val appContext = context.applicationContext
    private val keyStoreFile = File(appContext.filesDir, "localcast_identity.p12")
    private val passwordChars = deriveLocalStorePassword(appContext).toCharArray()
    private val keyAlias = "localcast_device_key"

    @Volatile
    private var cachedKeyStore: KeyStore? = null

    @Volatile
    var certificateFingerprint: String = ""
        private set

    init {
        ensureBouncyCastle()
    }

    private fun ensureBouncyCastle() {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(BouncyCastleProvider())
        }
    }

    private fun deriveLocalStorePassword(context: Context): String {
        val prefs = context.getSharedPreferences("localcast_keystore_meta", Context.MODE_PRIVATE)
        val existing = prefs.getString("ks_secret", null)
        if (!existing.isNullOrBlank()) return existing
        val randomBytes = ByteArray(24)
        SecureRandom().nextBytes(randomBytes)
        val generated = randomBytes.joinToString("") { "%02x".format(it) }
        prefs.edit().putString("ks_secret", generated).apply()
        return generated
    }

    @Synchronized
    fun ensureIdentity(deviceId: String): KeyStore {
        cachedKeyStore?.let { return it }

        val ks = KeyStore.getInstance("PKCS12")
        if (keyStoreFile.exists()) {
            val loaded = runCatching {
                FileInputStream(keyStoreFile).use { ks.load(it, passwordChars) }
                val cert = ks.getCertificate(keyAlias) as? X509Certificate
                if (cert != null) {
                    certificateFingerprint = sha256Hex(cert.encoded)
                    cachedKeyStore = ks
                    return ks
                }
                false
            }.getOrDefault(false)
            if (!loaded) {
                keyStoreFile.delete()
            }
        }

        // Generate fresh EC P-256 keypair and self-signed X.509 certificate
        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        val keyPair = kpg.generateKeyPair()

        val now = System.currentTimeMillis()
        val notBefore = Date(now - 86_400_000L) // -1 day for minor clock skew
        val notAfter = Date(now + 10L * 365 * 86_400_000L) // 10 years
        val serial = BigInteger(128, SecureRandom())
        val subject = X500Name("CN=LocalCast-${deviceId.take(12)},O=LocalEcosystem")

        val certBuilder = JcaX509v3CertificateBuilder(
            subject,
            serial,
            notBefore,
            notAfter,
            subject,
            keyPair.public,
        )
        val signer = JcaContentSignerBuilder("SHA256withECDSA")
            .setProvider(BouncyCastleProvider.PROVIDER_NAME)
            .build(keyPair.private)

        val certificate = JcaX509CertificateConverter()
            .setProvider(BouncyCastleProvider.PROVIDER_NAME)
            .getCertificate(certBuilder.build(signer))

        ks.load(null, passwordChars)
        ks.setKeyEntry(keyAlias, keyPair.private, passwordChars, arrayOf(certificate))
        FileOutputStream(keyStoreFile).use { ks.store(it, passwordChars) }

        certificateFingerprint = sha256Hex(certificate.encoded)
        cachedKeyStore = ks
        return ks
    }

    /**
     * Creates an SSLContext configured with this device's client/server certificate.
     * Note: Because peers use self-signed certificates in an offline LAN without a CA,
     * the X509TrustManager accepts the TLS handshake and we immediately enforce SHA-256
     * fingerprint pinning at the application layer before accepting trusted messages/files.
     */
    fun createSslContext(deviceId: String): SSLContext {
        val ks = ensureIdentity(deviceId)
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(ks, passwordChars)

        val tofuTrustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }

        val sslContext = SSLContext.getInstance("TLS")
        sslContext.init(kmf.keyManagers, arrayOf<TrustManager>(tofuTrustManager), SecureRandom())
        return sslContext
    }

    fun configureTlsProtocols(socket: SSLSocket) {
        val supported = socket.supportedProtocols.toSet()
        val preferred = listOf("TLSv1.3", "TLSv1.2").filter { it in supported }
        if (preferred.isNotEmpty()) {
            socket.enabledProtocols = preferred.toTypedArray()
        }
        socket.needClientAuth = false
        socket.wantClientAuth = true
    }

    fun configureTlsProtocols(serverSocket: SSLServerSocket) {
        val supported = serverSocket.supportedProtocols.toSet()
        val preferred = listOf("TLSv1.3", "TLSv1.2").filter { it in supported }
        if (preferred.isNotEmpty()) {
            serverSocket.enabledProtocols = preferred.toTypedArray()
        }
        serverSocket.wantClientAuth = true
    }

    fun peerFingerprintFromSocket(socket: SSLSocket): String {
        val certs = runCatching { socket.session.peerCertificates }.getOrNull()
        val first = certs?.firstOrNull() as? X509Certificate ?: return ""
        return sha256Hex(first.encoded)
    }

    fun shortFingerprint(fullHex: String): String {
        val clean = fullHex.replace(":", "").uppercase()
        return clean.take(16).chunked(4).joinToString(" ")
    }

    fun generatePairingCode(): String {
        val number = SecureRandom().nextInt(900_000) + 100_000
        return number.toString()
    }

    companion object {
        fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
