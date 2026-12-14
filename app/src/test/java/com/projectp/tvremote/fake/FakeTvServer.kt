package com.projectp.tvremote.fake

import com.google.protobuf.ByteString
import com.projectp.tvremote.crypto.ClientIdentity
import com.projectp.tvremote.proto.polo.ConfigurationAck
import com.projectp.tvremote.proto.polo.OuterMessage
import com.projectp.tvremote.proto.polo.Options
import com.projectp.tvremote.proto.polo.PairingRequestAck
import com.projectp.tvremote.proto.polo.SecretAck
import com.projectp.tvremote.proto.remote.RemoteConfigure
import com.projectp.tvremote.proto.remote.RemoteDeviceInfo
import com.projectp.tvremote.proto.remote.RemoteImeBatchEdit
import com.projectp.tvremote.proto.remote.RemoteMessage
import com.projectp.tvremote.proto.remote.RemotePingRequest
import com.projectp.tvremote.proto.remote.RemoteSetActive
import com.projectp.tvremote.proto.remote.RemoteSetVolumeLevel
import com.projectp.tvremote.proto.remote.RemoteStart
import com.projectp.tvremote.protocol.wire.Framing
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetAddress
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.Random
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * In-process fake Android TV for JVM tests. Binds two TLS server sockets on ephemeral
 * localhost ports, both requiring a client certificate (any is accepted and recorded):
 *  - [pairingPort]: full server side of the Polo pairing handshake.
 *  - [remotePort]: remote-control channel; see [handleRemoteConnection].
 *
 * Every accepted connection runs on its own daemon thread; [close] closes all sockets
 * and joins all threads. Unexpected (non-IO) failures on fake threads are recorded in
 * [handlerFailures] instead of being printed.
 */
class FakeTvServer(
    private val serverCert: X509Certificate,
    private val serverKey: PrivateKey,
    /**
     * CA certificates listed in the CertificateRequest (the trust manager's accepted issuers). A
     * client whose key manager picks its certificate by issuer would then present none.
     */
    private val acceptedIssuers: List<X509Certificate> = emptyList(),
) : Closeable {

    constructor(serverIdentity: ClientIdentity, acceptedIssuers: List<X509Certificate> = emptyList()) :
        this(serverIdentity.certificate, serverIdentity.privateKey, acceptedIssuers)

    // ---- knobs -------------------------------------------------------------------------

    private val earlyCloses = AtomicInteger()

    /**
     * The next [count] remote connections (from any client) are closed right after the TLS
     * handshake, before `remote_configure` — like a TV restarting its remote service.
     */
    fun closeBeforeConfigure(count: Int) {
        earlyCloses.set(count)
    }

    /** Answer the pairing request with STATUS_ERROR and close. */
    @Volatile var rejectPairing: Boolean = false

    /** Close the pairing connection right after sending configuration_ack. */
    @Volatile var dropAfterConfiguration: Boolean = false

    /**
     * Interval between `remote_ping_request`s on each remote connection. Read when each wait
     * starts, so set it before the client connects.
     */
    @Volatile var pingIntervalMs: Long = 5_000

    @Volatile private var pinging = true

    /** Stops sending pings on all remote connections (current and future). */
    fun stopPinging() {
        pinging = false
    }

    // ---- observable state --------------------------------------------------------------

    @Volatile private var code: String? = null

    /** The 6-hex-char code "shown on screen" for the current pairing connection. */
    val currentCode: String
        get() = checkNotNull(code) { "No pairing code generated yet" }

    private val trusted = CopyOnWriteArraySet<X509Certificate>()

    /** Client certificates that completed pairing. */
    val trustedClients: Set<X509Certificate> get() = trusted

    private val seenCerts = CopyOnWriteArrayList<X509Certificate>()

    /** Every client certificate presented in a TLS handshake on either port, in order. */
    val seenClientCertificates: List<X509Certificate> get() = seenCerts

    private val secretCount = AtomicInteger()

    /** Number of `secret` messages received on the pairing port. */
    val secretAttempts: Int get() = secretCount.get()

    /** `client_name` from the most recent pairing request. */
    @Volatile var lastClientName: String? = null
        private set

    private val receivedMessages = CopyOnWriteArrayList<RemoteMessage>()
    private val receivedLock = Object()

    /** Every `RemoteMessage` received on the remote port, from all connections, in arrival order. */
    val received: List<RemoteMessage> get() = receivedMessages

    private val failures = CopyOnWriteArrayList<Throwable>()

    /** Non-IO exceptions thrown on fake threads (bugs in the fake or protocol violations). Should stay empty. */
    val handlerFailures: List<Throwable> get() = failures

    private val links = CopyOnWriteArrayList<RemoteLink>()
    private val linksLock = Object()

    /** Remote connections that completed configure + set_active and are still open. */
    val activeRemoteConnections: Int get() = links.size

    // ---- sockets and threads -------------------------------------------------------------

    private val sslContext: SSLContext = buildSslContext()
    private val pairingServer: SSLServerSocket = bind()
    private val remoteServer: SSLServerSocket = bind()
    private val threads = CopyOnWriteArrayList<Thread>()
    private val sockets = CopyOnWriteArrayList<Socket>()
    @Volatile private var closed = false

    val pairingPort: Int get() = pairingServer.localPort
    val remotePort: Int get() = remoteServer.localPort

    init {
        acceptLoop(pairingServer, "pairing", ::handlePairingConnection)
        acceptLoop(remoteServer, "remote", ::handleRemoteConnection)
    }

    override fun close() {
        closed = true
        runCatching { pairingServer.close() }
        runCatching { remoteServer.close() }
        sockets.forEach { runCatching { it.close() } }
        threads.forEach { it.join(2_000) }
    }

    // ---- pairing half --------------------------------------------------------------------

    private fun handlePairingConnection(socket: SSLSocket) {
        val clientCert = handshake(socket)
        val input = socket.inputStream
        val output = socket.outputStream

        val request = receive(input)
        if (!request.hasPairingRequest()) return sendStatus(output, OuterMessage.Status.STATUS_ERROR)
        lastClientName = request.pairingRequest.clientName
        if (rejectPairing) return sendStatus(output, OuterMessage.Status.STATUS_ERROR)
        send(output, ok().setPairingRequestAck(PairingRequestAck.newBuilder().setServerName("FakeTV")))

        if (!receive(input).hasOptions()) return sendStatus(output, OuterMessage.Status.STATUS_ERROR)
        send(
            output,
            ok().setOptions(
                Options.newBuilder()
                    .addInputEncodings(
                        Options.Encoding.newBuilder()
                            .setType(Options.Encoding.EncodingType.HEXADECIMAL)
                            .setSymbolLength(6)
                    )
                    .setPreferredRole(Options.RoleType.INPUT)
            ),
        )

        if (!receive(input).hasConfiguration()) {
            return sendStatus(output, OuterMessage.Status.STATUS_BAD_CONFIGURATION)
        }
        val newCode = if (serverCert.publicKey is RSAPublicKey) {
            generateCode(clientCert, serverCert, SecureRandom())
        } else {
            // A non-RSA TV certificate cannot take part in the pairing hash; any code will do.
            "%06X".format(SecureRandom().nextInt(0x1000000))
        }
        code = newCode
        send(output, ok().setConfigurationAck(ConfigurationAck.getDefaultInstance()))
        if (dropAfterConfiguration) return

        val secret = receive(input)
        if (!secret.hasSecret()) return sendStatus(output, OuterMessage.Status.STATUS_ERROR)
        secretCount.incrementAndGet()
        val expected = expectedSecret(clientCert, serverCert, newCode)
        if (secret.secret.secret.toByteArray().contentEquals(expected)) {
            trusted += clientCert
            send(output, ok().setSecretAck(SecretAck.newBuilder().setSecret(ByteString.copyFrom(expected))))
        } else {
            sendStatus(output, OuterMessage.Status.STATUS_BAD_SECRET)
        }
    }

    // ---- remote half ---------------------------------------------------------------------

    /** Sends `remote_ime_batch_edit{ime_counter, field_counter}` on every established remote connection. */
    fun sendImeBatchEdit(imeCounter: Int, fieldCounter: Int) = broadcast(
        RemoteMessage.newBuilder().setRemoteImeBatchEdit(
            RemoteImeBatchEdit.newBuilder().setImeCounter(imeCounter).setFieldCounter(fieldCounter)
        ).build()
    )

    /** Abruptly closes every remote connection (the TV went away). */
    fun dropConnections() {
        links.forEach { runCatching { it.socket.close() } }
    }

    /**
     * Waits until a message matching [predicate] has been received on the remote port (messages
     * received earlier count) and returns the first match. Throws [AssertionError] on timeout.
     */
    fun awaitMessage(timeoutMs: Long, predicate: (RemoteMessage) -> Boolean): RemoteMessage {
        val deadline = System.nanoTime() + timeoutMs * 1_000_000
        synchronized(receivedLock) {
            while (true) {
                receivedMessages.firstOrNull(predicate)?.let { return it }
                val leftMs = (deadline - System.nanoTime()) / 1_000_000
                if (leftMs <= 0) throw AssertionError("No matching message within $timeoutMs ms; received: $received")
                receivedLock.wait(leftMs)
            }
        }
    }

    /**
     * Remote-control channel (port 6466 on a real TV). Clients that did not pair are dropped
     * right after the handshake. Otherwise: remote_configure → (reply) → remote_set_active →
     * (reply) → remote_start{started} + remote_set_volume_level{max=100, level=20}, then
     * remote_ping_request{val1 = 1, 2, 3, ...} every [pingIntervalMs] while [pinging]. All
     * received messages are recorded in [received].
     */
    private fun handleRemoteConnection(socket: SSLSocket) {
        val clientCert = handshake(socket)
        if (earlyCloses.getAndUpdate { maxOf(it - 1, 0) } > 0) return
        if (clientCert !in trusted) return
        val link = RemoteLink(socket)
        try {
            link.send(
                RemoteMessage.newBuilder().setRemoteConfigure(
                    RemoteConfigure.newBuilder().setCode1(SERVER_FEATURES).setDeviceInfo(
                        RemoteDeviceInfo.newBuilder().setModel("FakeTV").setVendor("Fake").setAppVersion("1.0")
                    )
                ).build()
            )
            receiveUntil(link) { it.hasRemoteConfigure() }
            link.send(RemoteMessage.newBuilder().setRemoteSetActive(RemoteSetActive.getDefaultInstance()).build())
            receiveUntil(link) { it.hasRemoteSetActive() }

            synchronized(linksLock) {
                links += link
                linksLock.notifyAll()
            }
            link.send(RemoteMessage.newBuilder().setRemoteStart(RemoteStart.newBuilder().setStarted(true)).build())
            link.send(
                RemoteMessage.newBuilder().setRemoteSetVolumeLevel(
                    RemoteSetVolumeLevel.newBuilder().setVolumeMax(100).setVolumeLevel(20)
                ).build()
            )
            startThread("FakeTv-remote-pinger") { pingLoop(link) }
            while (true) receive(link)
        } finally {
            links -= link
            link.closed.countDown()
        }
    }

    private fun pingLoop(link: RemoteLink) {
        var n = 0
        while (!link.closed.await(pingIntervalMs, TimeUnit.MILLISECONDS)) {
            if (!pinging) continue
            n++
            link.send(
                RemoteMessage.newBuilder().setRemotePingRequest(RemotePingRequest.newBuilder().setVal1(n).setVal2(n))
                    .build()
            )
        }
    }

    private fun receive(link: RemoteLink): RemoteMessage {
        val message = Framing.read(link.input, RemoteMessage.parser())
        synchronized(receivedLock) {
            receivedMessages += message
            receivedLock.notifyAll()
        }
        return message
    }

    private fun receiveUntil(link: RemoteLink, predicate: (RemoteMessage) -> Boolean) {
        while (!predicate(receive(link))) Unit
    }

    /** Sends to every established connection, waiting up to 2 s for at least one to exist. */
    private fun broadcast(message: RemoteMessage) {
        val deadline = System.nanoTime() + 2_000_000_000L
        synchronized(linksLock) {
            while (links.isEmpty()) {
                val leftMs = (deadline - System.nanoTime()) / 1_000_000
                check(leftMs > 0) { "No established remote connection" }
                linksLock.wait(leftMs)
            }
        }
        links.forEach { runCatching { it.send(message) } }
    }

    private class RemoteLink(val socket: SSLSocket) {
        val input: InputStream = socket.inputStream
        private val output: OutputStream = socket.outputStream
        val closed = CountDownLatch(1)

        fun send(message: RemoteMessage) = synchronized(this) { Framing.write(output, message) }
    }

    // ---- plumbing ------------------------------------------------------------------------

    private fun handshake(socket: SSLSocket): X509Certificate {
        socket.startHandshake()
        return socket.session.peerCertificates[0] as X509Certificate
    }

    private fun receive(input: InputStream): OuterMessage = Framing.read(input, OuterMessage.parser())

    private fun ok(): OuterMessage.Builder =
        OuterMessage.newBuilder().setProtocolVersion(2).setStatus(OuterMessage.Status.STATUS_OK)

    private fun send(output: OutputStream, builder: OuterMessage.Builder) = Framing.write(output, builder.build())

    private fun sendStatus(output: OutputStream, status: OuterMessage.Status) =
        send(output, OuterMessage.newBuilder().setProtocolVersion(2).setStatus(status))

    private fun acceptLoop(server: SSLServerSocket, name: String, handler: (SSLSocket) -> Unit) {
        startThread("FakeTv-$name-accept") {
            while (!closed) {
                val socket = try {
                    server.accept() as SSLSocket
                } catch (e: IOException) {
                    break // server socket closed
                }
                sockets += socket
                if (closed) {
                    runCatching { socket.close() }
                    break
                }
                startThread("FakeTv-$name-connection") {
                    try {
                        socket.use { handler(it) }
                    } finally {
                        sockets -= socket
                    }
                }
            }
        }
    }

    /**
     * Runs [body] on a tracked daemon thread. `IOException`s mean a client went away or the
     * server is closing and are ignored; anything else is recorded in [handlerFailures].
     */
    private fun startThread(name: String, body: () -> Unit) {
        val thread = Thread({
            try {
                body()
            } catch (e: IOException) {
                // Expected in a fake: peer closed, dropConnections(), or close().
            } catch (e: Throwable) {
                failures += e
            }
        }, name).apply { isDaemon = true }
        threads += thread
        thread.start()
    }

    private fun bind(): SSLServerSocket =
        (sslContext.serverSocketFactory.createServerSocket(0, 50, InetAddress.getLoopbackAddress()) as SSLServerSocket)
            .apply { needClientAuth = true }

    private fun buildSslContext(): SSLContext {
        val password = CharArray(0)
        val keyStore = KeyStore.getInstance("PKCS12").apply {
            load(null, null)
            setKeyEntry("tv", serverKey, password, arrayOf(serverCert))
        }
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(keyStore, password)
        val recordingTrustAll = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) {
                seenCerts += chain[0]
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = this@FakeTvServer.acceptedIssuers.toTypedArray()
        }
        return SSLContext.getInstance("TLS").apply { init(kmf.keyManagers, arrayOf(recordingTrustAll), null) }
    }

    companion object {
        /** Feature bits the fake advertises in its remote_configure.code1 (PING|KEY|IME|VOICE|POWER|VOLUME|APP_LINK). */
        const val SERVER_FEATURES = 1 or 2 or 4 or 8 or 32 or 64 or 512

        /**
         * Builds a code valid for [client]/[server] the way a TV does: two random bytes,
         * prefixed by the first byte of the pairing hash. Uppercase hex, 6 chars.
         * Deliberately independent of the production `PairingSecret` implementation.
         */
        fun generateCode(client: X509Certificate, server: X509Certificate, random: Random): String {
            val tail = ByteArray(2).also { random.nextBytes(it) }
            val hash = hash(client, server, tail)
            return "%02X%02X%02X".format(hash[0], tail[0], tail[1])
        }

        /** The 32-byte secret a client must send for [code]. */
        fun expectedSecret(client: X509Certificate, server: X509Certificate, code: String): ByteArray {
            val tail = byteArrayOf(code.substring(2, 4).toInt(16).toByte(), code.substring(4, 6).toInt(16).toByte())
            return hash(client, server, tail)
        }

        private fun hash(client: X509Certificate, server: X509Certificate, tail: ByteArray): ByteArray {
            val c = client.publicKey as RSAPublicKey
            val s = server.publicKey as RSAPublicKey
            return MessageDigest.getInstance("SHA-256").run {
                update(unsigned(c.modulus))
                update(unsigned(c.publicExponent))
                update(unsigned(s.modulus))
                update(unsigned(s.publicExponent))
                update(tail)
                digest()
            }
        }

        private fun unsigned(value: BigInteger): ByteArray {
            val bytes = value.toByteArray()
            return if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
        }
    }
}
