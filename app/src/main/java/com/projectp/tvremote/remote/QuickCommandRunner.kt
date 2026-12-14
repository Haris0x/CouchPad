package com.projectp.tvremote.remote

import com.projectp.tvremote.crypto.ClientIdentity
import com.projectp.tvremote.data.PairedTv
import com.projectp.tvremote.data.TvStore
import com.projectp.tvremote.protocol.remote.RemoteSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * Sends single keys for the tile and widget, independently of [RemoteController] (the app UI may
 * not be running). Owns one short-lived session to the last-used TV, reused by calls within
 * [idleCloseMs] of each other and closed after that much idle time. Calls are serialised.
 * Does not run discovery: if the stored host does not answer, [send] returns false.
 */
class QuickCommandRunner(
    private val tvStore: TvStore,
    private val sessionFactory: SessionFactory,
    private val scope: CoroutineScope,
    private val idleCloseMs: Long = 5_000,
    private val connectTimeoutMs: Long = 4_000,
) {
    private class Open(val tv: PairedTv, val session: RemoteSession, val scope: CoroutineScope)

    private val mutex = Mutex()
    private var open: Open? = null // guarded by mutex
    private var closeJob: Job? = null // guarded by mutex

    /**
     * Connects to the last-used TV if needed (4 s timeout, server certificate must match the paired
     * one), sends [keyCode] as a short press, and keeps the session for [idleCloseMs] after the last
     * call. Returns false if there is no TV or it is unreachable or no longer trusts us.
     */
    suspend fun send(keyCode: Int): Boolean = mutex.withLock {
        closeJob?.cancel()
        closeJob = null
        try {
            val tv = try {
                tvStore.lastUsed.first()
            } catch (e: IOException) {
                null // store unreadable: treat as no TV
            }
            if (tv == null) {
                closeOpen()
                return@withLock false
            }
            open?.let { current ->
                if (current.tv.sameEndpoint(tv) && current.session.sendKey(keyCode)) return@withLock true
            }
            closeOpen()
            val fresh = connect(tv) ?: return@withLock false
            open = fresh
            fresh.session.sendKey(keyCode)
        } finally {
            if (open != null) scheduleClose()
        }
    }

    private suspend fun connect(tv: PairedTv): Open? {
        val sessionScope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext.job))
        val session = sessionFactory.create(sessionScope)
        val connected = try {
            withTimeoutOrNull(connectTimeoutMs) {
                session.connect(tv.host, tv.port, connectTimeoutMs.toInt())
                true
            } ?: false
        } catch (e: CancellationException) {
            session.close()
            sessionScope.cancel()
            throw e
        } catch (e: Exception) {
            false
        }
        val cert = session.serverCertificate
        if (!connected || cert == null || ClientIdentity.fingerprint(cert) != tv.id) {
            session.close()
            sessionScope.cancel()
            return null
        }
        return Open(tv, session, sessionScope)
    }

    /** Caller holds [mutex]. */
    private fun closeOpen() {
        open?.let {
            it.session.close()
            it.scope.cancel()
        }
        open = null
    }

    /** Caller holds [mutex]. */
    private fun scheduleClose() {
        closeJob = scope.launch {
            delay(idleCloseMs)
            val self = coroutineContext.job
            mutex.withLock {
                if (closeJob === self) {
                    closeJob = null
                    closeOpen()
                }
            }
        }
    }

    private fun PairedTv.sameEndpoint(other: PairedTv) = id == other.id && host == other.host && port == other.port
}
