package com.projectp.tvremote.remote

import com.projectp.tvremote.crypto.ClientIdentity
import com.projectp.tvremote.data.PairedTv
import com.projectp.tvremote.data.TvStore
import com.projectp.tvremote.discovery.DiscoveredTv
import com.projectp.tvremote.discovery.TvDiscovery
import com.projectp.tvremote.protocol.remote.CertificateRejectedException
import com.projectp.tvremote.protocol.remote.KeyDirection
import com.projectp.tvremote.protocol.remote.RemoteSession
import com.projectp.tvremote.protocol.remote.VolumeInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/** What the remote screen shows about the link to the selected TV. */
sealed interface ConnectionState {
    /** No paired TV (or none selected). */
    data object NoTv : ConnectionState

    /** First connection attempt to [tv]. */
    data class Connecting(val tv: PairedTv) : ConnectionState

    data class Connected(val tv: PairedTv) : ConnectionState

    /** Connection failed or dropped; retrying with backoff while discovery looks for a new address. */
    data class Reconnecting(val tv: PairedTv) : ConnectionState

    /** The TV repeatedly refused our certificate, or presented a certificate other than the paired one. Retrying stopped. */
    data class NeedsPairing(val tv: PairedTv) : ConnectionState

    /** The phone is not on Wi-Fi/Ethernet; re-checked periodically. */
    data object NoWifi : ConnectionState
}

/** Creates a new, unconnected [RemoteSession] whose coroutines run in [scope]. */
fun interface SessionFactory {
    fun create(scope: CoroutineScope): RemoteSession
}

/**
 * Keeps a [RemoteSession] to the last-used TV while the remote UI is visible.
 *
 * One supervisor loop (in [scope]) follows `tvStore.lastUsed`: for the selected TV it connects,
 * verifies the server certificate against [PairedTv.id], and on failure or drop retries after
 * [backoff] while running [discovery] to find a candidate address (a service with the TV's mDNS
 * service name — [PairedTv.serviceName], or the display name when unknown — at another host). After
 * each verified connect a short discovery pass (at most [serviceNameLearnMs]) records the service
 * name found at the connected host, so a renamed or manually added TV can still be found. A candidate is tried like the stored host but persisted only once its
 * certificate has been verified; a candidate that presents another certificate or rejects ours is
 * a different device and is skipped for the rest of the loop. A fingerprint mismatch at the stored
 * host, or [REJECTIONS_BEFORE_PAIRING] consecutive certificate rejections there with no successful
 * connect in between, ends retrying in [ConnectionState.NeedsPairing]. When
 * [isOnWifi] is false the state is [ConnectionState.NoWifi], re-checked every [wifiRecheckMs].
 * I/O errors from [tvStore] are survived: reads are retried after [storeRetryMs], writes are dropped.
 *
 * All public methods are non-blocking and safe to call from the UI thread.
 */
class RemoteController(
    private val tvStore: TvStore,
    private val discovery: TvDiscovery,
    private val sessionFactory: SessionFactory,
    private val scope: CoroutineScope,
    private val isOnWifi: () -> Boolean = { true },
    private val backoff: (Int) -> Long = Backoff::delayMs,
    private val backgroundCloseDelayMs: Long = 30_000,
    private val wifiRecheckMs: Long = 2_000,
    private val storeRetryMs: Long = 1_000,
    private val serviceNameLearnMs: Long = 5_000,
) {
    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.NoTv)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _volume = MutableStateFlow<VolumeInfo?>(null)

    /** Volume reported by the connected TV; null when not connected. */
    val volume: StateFlow<VolumeInfo?> = _volume.asStateFlow()

    private val _textFieldActive = MutableStateFlow(false)

    /** True when the connected TV has reported a text field; false when not connected. */
    val textFieldActive: StateFlow<Boolean> = _textFieldActive.asStateFlow()

    /** The connected session, if any. */
    @Volatile private var session: RemoteSession? = null

    private val lock = Any()
    private var foreground = false // guarded by lock
    private var loopJob: Job? = null // guarded by lock
    private var closeJob: Job? = null // guarded by lock

    /** Serialises state writes of the running loop with TV-detail updates (rename, new host). */
    private val stateLock = Any()

    /** [selectTv] requests, handled one at a time in call order by a single consumer. */
    private val selections = Channel<String>(Channel.UNLIMITED)

    init {
        scope.launch { processSelections() }
    }

    /**
     * true: start (or keep) the connection loop for the last-used TV, cancelling a pending close.
     * false: keep the session for `backgroundCloseDelayMs`, then close it and stop the loop.
     */
    fun setForeground(visible: Boolean): Unit = synchronized(lock) {
        foreground = visible
        closeJob?.cancel()
        closeJob = null
        if (visible) {
            if (loopJob?.isActive != true) loopJob = startLoop(previous = loopJob)
        } else if (loopJob?.isActive == true) {
            closeJob = scope.launch {
                delay(backgroundCloseDelayMs)
                val self = coroutineContext.job
                synchronized(lock) {
                    // Still the current close request, so no setForeground call happened since.
                    if (closeJob === self) {
                        closeJob = null
                        loopJob?.cancel()
                    }
                }
            }
        }
    }

    /** Makes [id] the last-used TV and (re)connects to it, even if it already was (e.g. after re-pairing). */
    fun selectTv(id: String) {
        selections.trySend(id) // unlimited buffer: never fails while the scope is alive
    }

    /** Applies [selectTv] calls in order; when several are queued only the last one is applied. */
    private suspend fun processSelections() {
        for (first in selections) {
            var id = first
            while (true) id = selections.tryReceive().getOrNull() ?: break
            // A different id makes the running loop switch TVs by itself; the same id (e.g. after
            // re-pairing) needs a restart to leave NeedsPairing. Unknown (read error): restart.
            val unchanged = try {
                tvStore.lastUsedId.first() == id
            } catch (e: IOException) {
                true
            }
            try {
                tvStore.setLastUsed(id)
            } catch (e: IOException) {
                // Not stored; the loop keeps the current TV.
            }
            if (unchanged) {
                synchronized(lock) {
                    if (loopJob?.isActive == true) loopJob = startLoop(previous = loopJob)
                }
            }
        }
    }

    /** False when not connected. */
    fun sendKey(keyCode: Int, direction: KeyDirection = KeyDirection.SHORT): Boolean =
        session?.sendKey(keyCode, direction) ?: false

    /** Sends an app link; false when not connected. */
    fun launch(link: String): Boolean = session?.launchAppLink(link) ?: false

    /** Replaces the TV's focused text field with [text]; false when not connected or [text] is empty. */
    fun sendText(text: String): Boolean = session?.sendText(text) ?: false

    // ---- loop ------------------------------------------------------------------------------

    private fun startLoop(previous: Job?): Job = scope.launch {
        previous?.cancelAndJoin()
        try {
            tvStore.lastUsed
                .retryOnIoError()
                .distinctUntilChanged { a, b -> a?.id == b?.id }
                .collectLatest { tv -> if (tv == null) _state.value = ConnectionState.NoTv else runTv(tv) }
        } finally {
            // Stopped (background or restart): never leave a stale Connected behind.
            _state.update { if (it is ConnectionState.Connected) ConnectionState.Connecting(it.tv) else it }
        }
    }

    /** Connects to the TV with id `initial.id` until cancelled; returns only by cancellation. */
    private suspend fun runTv(initial: PairedTv): Unit = coroutineScope {
        val tv = MutableStateFlow(initial)
        // Follows rename / host changes of the same TV without restarting the session.
        val tracker = launch {
            tvStore.lastUsed.retryOnIoError().filterNotNull().filter { it.id == initial.id }.collect { updated ->
                synchronized(stateLock) {
                    tv.value = updated
                    _state.update { it.withTv(updated) }
                }
            }
        }
        var discoveryJob: Job? = null
        var learnJob: Job? = null
        // Latest discovery results; only collected while retrying, cleared once connected.
        val discovered = MutableStateFlow<List<DiscoveredTv>>(emptyList())
        // Discovered hosts that turned out to be another device; never tried again in this loop.
        val rejectedHosts = mutableSetOf<String>()
        try {
            var retrying = false
            var attempt = 0
            // Consecutive certificate rejections at the stored host since the last successful connect.
            var rejections = 0
            while (true) {
                if (!isOnWifi()) {
                    discoveryJob?.cancel()
                    discoveryJob = null
                    _state.value = ConnectionState.NoWifi
                    retrying = false
                    attempt = 0
                    delay(wifiRecheckMs)
                    continue
                }
                setState(tv) { if (retrying) ConnectionState.Reconnecting(it) else ConnectionState.Connecting(it) }
                val candidate = tv.value.let { current ->
                    // Match by mDNS service name; the display name is user-editable. Without a
                    // known service name, fall back to the display name.
                    val serviceName = current.serviceName ?: current.name
                    discovered.value.firstOrNull {
                        it.name == serviceName && it.host != current.host && it.host !in rejectedHosts
                    }?.host
                }
                val outcome = connectAndRun(tv, candidate) {
                    discoveryJob?.cancel()
                    discoveryJob = null
                    discovered.value = emptyList()
                    setState(tv) { ConnectionState.Connected(it) }
                    // In this (runTv) scope, so the session's end is not held up by the check.
                    learnJob = launch { learnServiceName(tv) }
                }
                learnJob?.cancel()
                learnJob = null
                val needsPairing = when (outcome) {
                    Outcome.Untrusted, Outcome.Rejected -> if (candidate != null) {
                        // A different device with the same name: fall back to the stored host.
                        rejectedHosts += candidate
                        false
                    } else if (outcome == Outcome.Untrusted) {
                        true // another certificate at the stored host: not our TV any more
                    } else {
                        // An early close looks like a rejection too (e.g. the TV restarting its
                        // remote service on wake), so only a repeated one means "pair again".
                        ++rejections >= REJECTIONS_BEFORE_PAIRING
                    }
                    Outcome.Ended -> {
                        attempt = 0
                        rejections = 0
                        false
                    }
                    Outcome.Failed -> false
                }
                if (needsPairing) {
                    discoveryJob?.cancel()
                    discoveryJob = null
                    setState(tv) { ConnectionState.NeedsPairing(it) }
                    awaitCancellation() // stop retrying; keep following renames
                }
                retrying = true
                setState(tv) { ConnectionState.Reconnecting(it) }
                if (discoveryJob == null) discoveryJob = launch { followDiscovery(discovered) }
                delay(backoff(attempt))
                attempt++
            }
        } finally {
            tracker.cancel()
            discoveryJob?.cancel()
            learnJob?.cancel()
        }
    }

    /**
     * [Rejected]: the server refused our certificate (or closed before `remote_configure`).
     * [Untrusted]: the server presented a certificate other than the paired TV's.
     */
    private enum class Outcome { Rejected, Untrusted, Failed, Ended }

    /**
     * One connection to [candidateHost], or to the stored host when null: connect, pin the server
     * certificate, publish the session until it ends. A verified [candidateHost] becomes the TV's
     * host (in [tv] and in the store). Every coroutine of the session runs in this function's
     * scope, so all have finished on return.
     */
    private suspend fun connectAndRun(
        tv: MutableStateFlow<PairedTv>,
        candidateHost: String?,
        onConnected: () -> Unit,
    ): Outcome = coroutineScope {
        val target = tv.value
        val s = sessionFactory.create(this)
        var mirrors: List<Job> = emptyList()
        try {
            try {
                s.connect(candidateHost ?: target.host, target.port)
            } catch (e: CertificateRejectedException) {
                return@coroutineScope Outcome.Rejected
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@coroutineScope Outcome.Failed
            }
            val cert = s.serverCertificate
            if (cert == null || ClientIdentity.fingerprint(cert) != target.id) return@coroutineScope Outcome.Untrusted

            if (candidateHost != null) {
                synchronized(stateLock) { tv.value = tv.value.copy(host = candidateHost) }
                try {
                    tvStore.updateHost(target.id, candidateHost) // verified: persist before reporting Connected
                } catch (e: IOException) {
                    // Not persisted; this loop keeps using the verified host via [tv].
                }
            }

            mirrors = listOf(
                launch { s.volume.collect { _volume.value = it } },
                launch { s.textFieldActive.collect { _textFieldActive.value = it } },
            )
            session = s
            onConnected()
            s.awaitEnd()
            Outcome.Ended
        } finally {
            session = null
            s.close()
            withContext(NonCancellable) { mirrors.forEach { it.cancelAndJoin() } }
            _volume.value = null
            _textFieldActive.value = false
        }
    }

    /** While retrying: publishes discovery results; the loop picks candidate hosts from them. */
    private suspend fun followDiscovery(discovered: MutableStateFlow<List<DiscoveredTv>>) {
        try {
            discovery.discover().collect { discovered.value = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Discovery unavailable: keep retrying the known host.
        }
    }

    /**
     * Once connected: a short discovery pass (at most [serviceNameLearnMs]) for the service at the
     * connected host. If its name differs from the stored [PairedTv.serviceName] (or none is
     * stored, e.g. a TV added by IP address), stores it so the TV can be found again after an IP
     * change. The session is not touched; the tracker picks up the stored change.
     */
    private suspend fun learnServiceName(tv: StateFlow<PairedTv>) {
        val found = try {
            withTimeoutOrNull(serviceNameLearnMs) {
                discovery.discover()
                    .mapNotNull { list -> list.firstOrNull { it.host == tv.value.host } }
                    .first()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null // Discovery unavailable or ended without seeing our host.
        } ?: return
        val current = tv.value
        if (found.name == current.serviceName) return
        try {
            tvStore.updateServiceName(current.id, found.name)
        } catch (e: IOException) {
            // Not stored; tried again after the next connect.
        }
    }

    /** Store reads: an [IOException] (including DataStore corruption) is retried after [storeRetryMs]. */
    private fun <T> Flow<T>.retryOnIoError(): Flow<T> = retryWhen { cause, _ ->
        (cause is IOException).also { retry -> if (retry) delay(storeRetryMs) }
    }

    private fun setState(tv: StateFlow<PairedTv>, make: (PairedTv) -> ConnectionState) {
        synchronized(stateLock) { _state.value = make(tv.value) }
    }

    private fun ConnectionState.withTv(tv: PairedTv): ConnectionState = when (this) {
        is ConnectionState.Connecting -> if (this.tv.id == tv.id) copy(tv = tv) else this
        is ConnectionState.Connected -> if (this.tv.id == tv.id) copy(tv = tv) else this
        is ConnectionState.Reconnecting -> if (this.tv.id == tv.id) copy(tv = tv) else this
        is ConnectionState.NeedsPairing -> if (this.tv.id == tv.id) copy(tv = tv) else this
        ConnectionState.NoTv, ConnectionState.NoWifi -> this
    }

    companion object {
        /**
         * Consecutive certificate rejections at the stored host (with no successful connect in
         * between) before [ConnectionState.NeedsPairing]; earlier ones are ordinary failed attempts,
         * since a TV restarting its remote service also closes the connection early.
         */
        const val REJECTIONS_BEFORE_PAIRING = 3
    }
}
