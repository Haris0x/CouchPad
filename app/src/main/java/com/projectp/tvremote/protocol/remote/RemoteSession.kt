package com.projectp.tvremote.protocol.remote

import com.projectp.tvremote.proto.remote.RemoteAppLinkLaunchRequest
import com.projectp.tvremote.proto.remote.RemoteConfigure
import com.projectp.tvremote.proto.remote.RemoteDeviceInfo
import com.projectp.tvremote.proto.remote.RemoteDirection
import com.projectp.tvremote.proto.remote.RemoteEditInfo
import com.projectp.tvremote.proto.remote.RemoteImeBatchEdit
import com.projectp.tvremote.proto.remote.RemoteImeObject
import com.projectp.tvremote.proto.remote.RemoteKeyInject
import com.projectp.tvremote.proto.remote.RemoteMessage
import com.projectp.tvremote.proto.remote.RemotePingResponse
import com.projectp.tvremote.proto.remote.RemoteSetActive
import com.projectp.tvremote.protocol.TlsConnection
import com.projectp.tvremote.protocol.TlsConnector
import com.projectp.tvremote.protocol.wire.Framing
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.EOFException
import java.io.IOException
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLException

/**
 * One remote-control connection to a TV (port 6466). Single use: [connect] once, then send
 * commands until the session ends ([awaitEnd]); create a new instance to reconnect.
 *
 * Threading: one reader coroutine (Dispatchers.IO) handles server messages; one writer coroutine
 * drains an unbounded queue, so `send*` and [close] never wait for network I/O and are safe on the
 * UI thread. A watchdog ends the session with [SessionEnd.PingTimeout] when nothing has been
 * received from the TV or sent to it for [pingTimeoutMs] (the TV pings every 5 s while idle), or
 * when nothing has been received for twice that, however many commands were sent.
 * All coroutines run in [scope]; cancelling [scope] closes the session.
 */
class RemoteSession(
    private val connector: TlsConnector,
    private val scope: CoroutineScope,
    private val pingTimeoutMs: Long = 16_000,
) : Closeable {

    private val _volume = MutableStateFlow<VolumeInfo?>(null)
    val volume: StateFlow<VolumeInfo?> = _volume.asStateFlow()

    private val _textFieldActive = MutableStateFlow(false)

    /**
     * True after the TV reports an IME text field (batch edit / show request). It becomes true
     * once the TV reports a text field and does not return to false for the lifetime of the session.
     */
    val textFieldActive: StateFlow<Boolean> = _textFieldActive.asStateFlow()

    /** The TV's certificate; set once the TLS handshake in [connect] completes. */
    @Volatile var serverCertificate: X509Certificate? = null
        private set

    private val started = AtomicBoolean(false)
    private val ready = CompletableDeferred<Unit>()
    private val end = CompletableDeferred<SessionEnd>()
    private val outgoing = Channel<RemoteMessage>(Channel.UNLIMITED)

    /** True between the end of the handshake and the end of the session. */
    @Volatile private var active = false
    @Volatile private var lastIncomingNanos = System.nanoTime()
    @Volatile private var lastOutgoingNanos = System.nanoTime()
    @Volatile private var watchdog: Job? = null

    private val lock = Any()
    private var connection: TlsConnection? = null // guarded by lock
    private var scopeWatcher: Job? = null // guarded by lock

    // IME state, as tracked by the reference implementation. Guarded by lock.
    private var imeCounter = 0
    private var fieldCounter = 0
    private var hasImeCounter = false
    private var hasFieldCounter = false

    /** Feature bits agreed in remote_configure; reader thread only. */
    private var activeFeatures = CLIENT_FEATURES

    /**
     * Connects and completes configure + set_active. Suspends until ready. Throws IOException, or
     * [CertificateRejectedException] when the TV refuses the client cert (TLS failure, or the TV
     * closing the connection before `remote_configure`). On failure the session has ended.
     * May be called only once.
     */
    suspend fun connect(host: String, port: Int = 6466, timeoutMs: Int = 4_000) {
        check(started.compareAndSet(false, true)) { "connect() may be called only once per RemoteSession" }
        try {
            withContext(Dispatchers.IO) {
                val conn = try {
                    connector.connect(host, port, timeoutMs)
                } catch (e: SSLException) {
                    throw CertificateRejectedException().apply { initCause(e) }
                }
                attach(conn, timeoutMs)
            }
            ready.await()
        } catch (e: CertificateRejectedException) {
            finish(SessionEnd.CertificateRejected, e)
            throw e
        } catch (e: CancellationException) {
            finish(SessionEnd.ClosedByClient, e)
            throw e
        } catch (e: Throwable) {
            finish(SessionEnd.ConnectionLost, e)
            throw e
        }
    }

    /** Completes when the session ends, with the reason. */
    suspend fun awaitEnd(): SessionEnd = end.await()

    /** Queues a key press; false if not connected. */
    fun sendKey(keyCode: Int, direction: KeyDirection = KeyDirection.SHORT): Boolean = send(
        RemoteMessage.newBuilder().setRemoteKeyInject(
            RemoteKeyInject.newBuilder().setKeyCode(keyCode).setDirection(direction.toProto())
        ).build()
    )

    /** Queues an app-link launch (e.g. `https://www.netflix.com/title`); false if not connected. */
    fun launchAppLink(link: String): Boolean = send(
        RemoteMessage.newBuilder().setRemoteAppLinkLaunchRequest(
            RemoteAppLinkLaunchRequest.newBuilder().setAppLink(link)
        ).build()
    )

    /**
     * Queues an IME batch edit that sets the focused field to [text], cursor at the end, using the
     * last IME counters received from the TV (as `send_text` in the reference). False if not
     * connected or [text] is empty.
     */
    fun sendText(text: String): Boolean {
        if (text.isEmpty()) return false
        val (ime, field) = synchronized(lock) { imeCounter to fieldCounter }
        return send(
            RemoteMessage.newBuilder().setRemoteImeBatchEdit(
                RemoteImeBatchEdit.newBuilder().setImeCounter(ime).setFieldCounter(field).addEditInfo(
                    RemoteEditInfo.newBuilder().setInsert(1).setTextFieldStatus(
                        RemoteImeObject.newBuilder().setStart(text.length).setEnd(text.length).setValue(text)
                    )
                )
            ).build()
        )
    }

    /**
     * Ends the session with [SessionEnd.ClosedByClient]. Idempotent and non-blocking: the session
     * is ended immediately, the socket is closed on a background thread.
     */
    override fun close() = finish(SessionEnd.ClosedByClient)

    // ---- internals -----------------------------------------------------------------------

    private fun send(message: RemoteMessage): Boolean {
        if (!active) return false
        lastOutgoingNanos = System.nanoTime()
        return outgoing.trySend(message).isSuccess
    }

    private fun reply(message: RemoteMessage) {
        outgoing.trySend(message)
    }

    /** Called on Dispatchers.IO from [connect] with a freshly handshaken connection. */
    private fun attach(conn: TlsConnection, timeoutMs: Int) {
        synchronized(lock) {
            if (end.isCompleted) {
                runCatching { conn.close() }
                throw IOException("Session closed")
            }
            connection = conn
            // Closes the session as soon as [scope] is cancelled. (A completion handler on the
            // scope's Job would never fire: the Job waits for the reader, which is blocked in a
            // socket read that only closing the socket can interrupt.) ATOMIC so the finally
            // block runs even if the scope is already cancelled. Cancelled by [finish].
            scopeWatcher = scope.launch(start = CoroutineStart.ATOMIC) {
                try {
                    awaitCancellation()
                } finally {
                    close()
                }
            }
        }
        serverCertificate = conn.serverCertificate
        conn.socket.soTimeout = timeoutMs // bounds the handshake; cleared by the reader once ready
        scope.launch(Dispatchers.IO) { writeLoop(conn) }
        scope.launch(Dispatchers.IO) { readLoop(conn) }
    }

    private suspend fun writeLoop(conn: TlsConnection) {
        try {
            for (message in outgoing) Framing.write(conn.output, message)
        } catch (e: IOException) {
            finish(SessionEnd.ConnectionLost, e)
        }
    }

    private fun readLoop(conn: TlsConnection) {
        var configured = false
        try {
            while (true) {
                val message = Framing.read(conn.input, RemoteMessage.parser())
                lastIncomingNanos = System.nanoTime()
                if (message.hasRemoteConfigure()) configured = true
                handle(message, conn)
            }
        } catch (e: IOException) {
            if (!ready.isCompleted && !configured && (e is SSLException || e is EOFException)) {
                finish(SessionEnd.CertificateRejected, CertificateRejectedException().apply { initCause(e) })
            } else {
                finish(SessionEnd.ConnectionLost, e)
            }
        } catch (e: Throwable) {
            finish(SessionEnd.ConnectionLost, e)
            throw e
        }
    }

    private fun handle(message: RemoteMessage, conn: TlsConnection) {
        when {
            message.hasRemoteConfigure() -> {
                activeFeatures = CLIENT_FEATURES and message.remoteConfigure.code1
                reply(
                    RemoteMessage.newBuilder().setRemoteConfigure(
                        RemoteConfigure.newBuilder().setCode1(activeFeatures).setDeviceInfo(
                            RemoteDeviceInfo.newBuilder()
                                .setUnknown1(1)
                                .setUnknown2("1")
                                .setPackageName("atvremote")
                                .setAppVersion("1.0.0")
                        )
                    ).build()
                )
            }
            message.hasRemoteSetActive() -> {
                reply(
                    RemoteMessage.newBuilder()
                        .setRemoteSetActive(RemoteSetActive.newBuilder().setActive(activeFeatures))
                        .build()
                )
                if (!ready.isCompleted) {
                    conn.socket.soTimeout = 0 // liveness is the watchdog's job from now on
                    active = true
                    startWatchdog()
                    ready.complete(Unit)
                }
            }
            message.hasRemotePingRequest() -> reply(
                RemoteMessage.newBuilder().setRemotePingResponse(
                    RemotePingResponse.newBuilder().setVal1(message.remotePingRequest.val1)
                ).build()
            )
            message.hasRemoteImeKeyInject() -> synchronized(lock) {
                val inject = message.remoteImeKeyInject
                imeCounter = inject.appInfo.counter
                fieldCounter = inject.textFieldStatus.counterField
                hasImeCounter = imeCounter != 0
                hasFieldCounter = fieldCounter != 0
            }
            message.hasRemoteImeShowRequest() -> {
                val request = message.remoteImeShowRequest
                if (request.hasRemoteTextFieldStatus()) {
                    synchronized(lock) {
                        fieldCounter = request.remoteTextFieldStatus.counterField
                        hasFieldCounter = true
                    }
                    _textFieldActive.value = true
                }
            }
            message.hasRemoteImeBatchEdit() -> {
                val edit = message.remoteImeBatchEdit
                synchronized(lock) {
                    if (!hasImeCounter) imeCounter = edit.imeCounter
                    if (!hasFieldCounter) fieldCounter = edit.fieldCounter
                }
                _textFieldActive.value = true
            }
            message.hasRemoteSetVolumeLevel() -> {
                val level = message.remoteSetVolumeLevel
                _volume.value = VolumeInfo(level.volumeLevel, level.volumeMax, level.volumeMuted)
            }
            // remote_start, remote_error and anything else: nothing to do.
        }
    }

    /**
     * Ends the session with [SessionEnd.PingTimeout] at the deadline: [pingTimeoutMs] after the last
     * message in either direction, but never later than twice that after the last INCOMING message,
     * so commands sent into a dead-but-writable socket cannot keep the session alive.
     */
    private fun startWatchdog() {
        val now = System.nanoTime()
        lastIncomingNanos = now
        lastOutgoingNanos = now
        val timeoutNanos = pingTimeoutMs * 1_000_000
        val job = scope.launch {
            while (true) {
                val incoming = lastIncomingNanos
                val deadline = minOf(maxOf(incoming, lastOutgoingNanos) + timeoutNanos, incoming + 2 * timeoutNanos)
                val leftNanos = deadline - System.nanoTime()
                if (leftNanos <= 0) {
                    finish(SessionEnd.PingTimeout)
                    break
                }
                delay((leftNanos + 999_999) / 1_000_000)
            }
        }
        watchdog = job
        if (end.isCompleted) job.cancel() // finish() ran before `watchdog` was visible
    }

    /** Ends the session exactly once: records [reason], fails a pending [connect], releases everything. */
    private fun finish(reason: SessionEnd, cause: Throwable? = null) {
        if (!end.complete(reason)) return
        active = false
        ready.completeExceptionally(cause ?: IOException("Session ended: $reason"))
        outgoing.close()
        watchdog?.cancel()
        val conn: TlsConnection?
        val watcher: Job?
        synchronized(lock) {
            conn = connection
            connection = null
            watcher = scopeWatcher
            scopeWatcher = null
        }
        watcher?.cancel()
        if (conn != null) closeInBackground(conn)
    }

    /**
     * Closes [conn] on a dedicated daemon thread: closing a TLS socket may write close_notify and
     * block, which must not happen on the caller's (possibly UI) thread. Not run in [scope], which
     * may already be cancelled here.
     */
    private fun closeInBackground(conn: TlsConnection) {
        Thread({ runCatching { conn.close() } }, "RemoteSession-close").apply {
            isDaemon = true
            start()
        }
    }

    private fun KeyDirection.toProto(): RemoteDirection = when (this) {
        KeyDirection.SHORT -> RemoteDirection.SHORT
        KeyDirection.START_LONG -> RemoteDirection.START_LONG
        KeyDirection.END_LONG -> RemoteDirection.END_LONG
    }

    private companion object {
        // Feature bits, as in the reference (`Feature` in remote.py).
        const val FEATURE_PING = 1
        const val FEATURE_KEY = 2
        const val FEATURE_IME = 4
        const val FEATURE_POWER = 32
        const val FEATURE_VOLUME = 64
        const val FEATURE_APP_LINK = 512

        /** What this client supports (the reference default minus VOICE): 615. */
        const val CLIENT_FEATURES =
            FEATURE_PING or FEATURE_KEY or FEATURE_IME or FEATURE_POWER or FEATURE_VOLUME or FEATURE_APP_LINK
    }
}

/** The TV refused the client certificate (typically after a TV factory reset); pairing is needed. */
class CertificateRejectedException : IOException("TV rejected client certificate")
