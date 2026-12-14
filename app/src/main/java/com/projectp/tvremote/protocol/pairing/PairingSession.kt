package com.projectp.tvremote.protocol.pairing

import com.google.protobuf.ByteString
import com.projectp.tvremote.proto.polo.Configuration
import com.projectp.tvremote.proto.polo.OuterMessage
import com.projectp.tvremote.proto.polo.Options
import com.projectp.tvremote.proto.polo.PairingRequest
import com.projectp.tvremote.proto.polo.Secret
import com.projectp.tvremote.protocol.TlsConnection
import com.projectp.tvremote.protocol.TlsConnector
import com.projectp.tvremote.protocol.wire.Framing
import java.io.Closeable
import java.io.IOException
import java.net.SocketTimeoutException
import java.security.cert.X509Certificate

/**
 * One pairing attempt with a TV on the Polo port (6467). Blocking; call on Dispatchers.IO.
 * [close] may be called from another thread to abort a blocked call (it then fails with
 * [PairingError.ConnectionLost]).
 */
class PairingSession(
    private val connector: TlsConnector,
    private val clientCert: X509Certificate,
    private val clientName: String,
) : Closeable {

    @Volatile private var connection: TlsConnection? = null

    /**
     * True between a successful [start] and the session closing ([close], a failure, or a
     * successful [finish]). A locally rejected code ([PairingError.BadCode] without sending)
     * leaves it true; a code the TV rejected closes the session.
     */
    val isOpen: Boolean get() = connection != null

    /** Steps 1–3 of the spec. After this returns the TV is showing the code. Blocking; call on Dispatchers.IO. */
    @Throws(PairingError::class)
    fun start(host: String, port: Int = 6467) {
        close()
        val conn = try {
            connector.connect(host, port, TIMEOUT_MS)
        } catch (e: IOException) {
            throw e.toPairingError()
        }
        connection = conn
        guarded(conn) {
            conn.socket.soTimeout = TIMEOUT_MS
            exchange(
                conn,
                request().setPairingRequest(
                    PairingRequest.newBuilder().setServiceName(SERVICE_NAME).setClientName(clientName)
                ),
            ) { it.hasPairingRequestAck() }
            exchange(
                conn,
                request().setOptions(
                    Options.newBuilder().addInputEncodings(HEX_6).setPreferredRole(Options.RoleType.INPUT)
                ),
            ) { it.hasOptions() }
            exchange(
                conn,
                request().setConfiguration(
                    Configuration.newBuilder().setEncoding(HEX_6).setClientRole(Options.RoleType.INPUT)
                ),
            ) { it.hasConfigurationAck() }
        }
    }

    /**
     * Steps 4–5. Returns the server certificate on success. Throws BadCode without sending if
     * locally invalid (the session stays open, so `finish` may be retried). Any other failure,
     * including a BadCode reported by the TV or Rejected for a non-RSA TV certificate, closes the session.
     */
    @Throws(PairingError::class)
    fun finish(code: String): X509Certificate {
        val conn = connection ?: throw PairingError.ConnectionLost
        val serverCert = conn.serverCertificate
        val secret = try {
            PairingSecret.compute(clientCert, serverCert, code)
        } catch (e: IllegalArgumentException) {
            // The TV's certificate has no RSA key, so no secret can be derived: not a TV we can pair with.
            closeIfCurrent(conn)
            throw PairingError.Rejected
        } ?: throw PairingError.BadCode
        guarded(conn) {
            exchange(
                conn,
                request().setSecret(Secret.newBuilder().setSecret(ByteString.copyFrom(secret))),
            ) { it.hasSecretAck() }
        }
        close()
        return serverCert
    }

    override fun close() {
        val conn = connection
        connection = null
        conn?.let { runCatching { it.close() } }
    }

    /** Runs [block]; on any failure closes the connection and rethrows as a [PairingError]. */
    private inline fun guarded(conn: TlsConnection, block: () -> Unit) {
        try {
            block()
        } catch (e: PairingError) {
            closeIfCurrent(conn)
            throw e
        } catch (e: IOException) {
            closeIfCurrent(conn)
            throw e.toPairingError()
        }
    }

    private fun closeIfCurrent(conn: TlsConnection) {
        if (connection === conn) close() else runCatching { conn.close() }
    }

    private fun exchange(conn: TlsConnection, message: OuterMessage.Builder, isExpected: (OuterMessage) -> Boolean) {
        Framing.write(conn.output, message.build())
        val reply = Framing.read(conn.input, OuterMessage.parser())
        when {
            reply.status == OuterMessage.Status.STATUS_BAD_SECRET -> throw PairingError.BadCode
            reply.status != OuterMessage.Status.STATUS_OK -> throw PairingError.Rejected
            !isExpected(reply) -> throw PairingError.Rejected
        }
    }

    private fun request(): OuterMessage.Builder =
        OuterMessage.newBuilder().setProtocolVersion(PROTOCOL_VERSION).setStatus(OuterMessage.Status.STATUS_OK)

    private fun IOException.toPairingError(): PairingError =
        if (this is SocketTimeoutException) PairingError.Timeout else PairingError.ConnectionLost

    private companion object {
        const val TIMEOUT_MS = 10_000
        const val PROTOCOL_VERSION = 2
        const val SERVICE_NAME = "atvremote"
        val HEX_6: Options.Encoding = Options.Encoding.newBuilder()
            .setType(Options.Encoding.EncodingType.HEXADECIMAL)
            .setSymbolLength(6)
            .build()
    }
}
