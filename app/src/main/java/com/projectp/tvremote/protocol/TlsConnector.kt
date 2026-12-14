package com.projectp.tvremote.protocol

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.cert.X509Certificate
import javax.net.ssl.SSLSocket

/** A connected TLS socket whose handshake has completed. */
class TlsConnection(val socket: SSLSocket) : Closeable {
    val input: InputStream = socket.inputStream
    val output: OutputStream = socket.outputStream

    /** Peer (TV) certificate from the handshake. */
    val serverCertificate: X509Certificate = socket.session.peerCertificates[0] as X509Certificate

    override fun close() = socket.close()
}

/** Opens a TLS connection; `timeoutMs` bounds TCP connect and the TLS handshake. */
fun interface TlsConnector {
    @Throws(IOException::class)
    fun connect(host: String, port: Int, timeoutMs: Int): TlsConnection
}
