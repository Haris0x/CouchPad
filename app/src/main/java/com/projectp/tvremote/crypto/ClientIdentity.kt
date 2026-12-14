package com.projectp.tvremote.crypto

import com.projectp.tvremote.protocol.TlsConnection
import com.projectp.tvremote.protocol.TlsConnector
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.io.IOException
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager
import javax.net.ssl.X509KeyManager
import javax.net.ssl.X509TrustManager

/**
 * The phone's long-lived TLS client identity (RSA key + self-signed certificate) that the
 * TV pairs with. Pure JVM: standard JCA, with BouncyCastle used only to build the certificate
 * (no provider registration).
 */
class ClientIdentity private constructor(val certificate: X509Certificate, val privateKey: PrivateKey) {

    private val sslContext: SSLContext by lazy {
        val keyStore = KeyStore.getInstance(KEYSTORE_TYPE).apply {
            load(null, null)
            setKeyEntry(ALIAS, privateKey, PASSWORD, arrayOf(certificate))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(keyStore, PASSWORD)
        val keyManager = AlwaysOurCertificate(kmf.keyManagers.filterIsInstance<X509KeyManager>().first())
        SSLContext.getInstance("TLS").apply { init(arrayOf(keyManager), arrayOf(AcceptAnyServer), SecureRandom()) }
    }

    /**
     * Always presents our one certificate. The default key manager picks a client certificate by
     * matching the issuer list in the server's CertificateRequest, so a TV naming any CA there would
     * get none from our self-signed identity and every connection would look rejected.
     */
    private class AlwaysOurCertificate(private val delegate: X509KeyManager) : X509ExtendedKeyManager() {
        override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?) =
            ALIAS

        override fun chooseEngineClientAlias(
            keyType: Array<out String>?,
            issuers: Array<out Principal>?,
            engine: SSLEngine?,
        ) = ALIAS

        override fun getCertificateChain(alias: String?): Array<X509Certificate>? = delegate.getCertificateChain(alias)
        override fun getPrivateKey(alias: String?): PrivateKey? = delegate.getPrivateKey(alias)
        override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String> = arrayOf(ALIAS)

        // Client only: never asked to act as a server.
        override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null
        override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null
    }

    /**
     * Connector presenting this identity's certificate. Accepts any server certificate:
     * TVs are self-signed; trust is established by pairing and checked by callers via
     * [TlsConnection.serverCertificate]. The returned connection has completed its handshake
     * and has no read timeout set.
     */
    fun connector(): TlsConnector = TlsConnector { host, port, timeoutMs ->
        val socket = sslContext.socketFactory.createSocket() as SSLSocket
        try {
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = timeoutMs
            socket.startHandshake()
            socket.soTimeout = 0
            TlsConnection(socket)
        } catch (e: Throwable) {
            runCatching { socket.close() }
            throw e
        }
    }

    private object AcceptAnyServer : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }

    companion object {
        private const val KEYSTORE_TYPE = "PKCS12"
        private const val ALIAS = "atvremote"
        private val PASSWORD = "atvremote".toCharArray()
        private const val COMMON_NAME = "CN=atvremote"
        private const val KEY_BITS = 2048
        private const val VALIDITY_YEARS = 20

        /** Loads the PKCS12 identity at [file], creating (and atomically writing) a new one if absent. */
        fun loadOrCreate(file: File): ClientIdentity = if (file.exists()) load(file) else create(file)

        /** Lowercase hex SHA-256 of the DER-encoded certificate. */
        fun fingerprint(cert: X509Certificate): String =
            MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }

        private fun load(file: File): ClientIdentity {
            val keyStore = KeyStore.getInstance(KEYSTORE_TYPE)
            file.inputStream().use { keyStore.load(it, PASSWORD) }
            val key = keyStore.getKey(ALIAS, PASSWORD) as? PrivateKey
                ?: throw IOException("No private key in $file")
            val cert = keyStore.getCertificate(ALIAS) as? X509Certificate
                ?: throw IOException("No certificate in $file")
            return ClientIdentity(cert, key)
        }

        private fun create(file: File): ClientIdentity {
            val random = SecureRandom()
            val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(KEY_BITS, random) }.generateKeyPair()

            val now = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            now.add(Calendar.DAY_OF_YEAR, -1) // tolerate clock skew between phone and TV
            val notBefore = Date(now.timeInMillis)
            now.add(Calendar.DAY_OF_YEAR, 1)
            now.add(Calendar.YEAR, VALIDITY_YEARS)
            val notAfter = Date(now.timeInMillis)

            val name = X500Name(COMMON_NAME)
            val holder = JcaX509v3CertificateBuilder(
                name, BigInteger(64, random).add(BigInteger.ONE), notBefore, notAfter, name, keyPair.public,
            ).build(JcaContentSignerBuilder("SHA256withRSA").build(keyPair.private))
            val cert = JcaX509CertificateConverter().getCertificate(holder)

            val keyStore = KeyStore.getInstance(KEYSTORE_TYPE).apply {
                load(null, null)
                setKeyEntry(ALIAS, keyPair.private, PASSWORD, arrayOf(cert))
            }
            file.absoluteFile.parentFile?.mkdirs()
            val tmp = File(file.absoluteFile.parentFile, file.name + ".tmp")
            tmp.outputStream().use { keyStore.store(it, PASSWORD) }
            if (!tmp.renameTo(file)) {
                tmp.delete()
                throw IOException("Could not write identity to $file")
            }
            return ClientIdentity(cert, keyPair.private)
        }
    }
}
