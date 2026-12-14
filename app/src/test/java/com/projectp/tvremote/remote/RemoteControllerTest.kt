package com.projectp.tvremote.remote

import com.projectp.tvremote.crypto.ClientIdentity
import com.projectp.tvremote.data.DataStoreRule
import com.projectp.tvremote.data.PairedTv
import com.projectp.tvremote.data.TvStore
import com.projectp.tvremote.discovery.DiscoveredTv
import com.projectp.tvremote.fake.CountingDataStore
import com.projectp.tvremote.fake.FailingDataStore
import com.projectp.tvremote.fake.FakeDiscovery
import com.projectp.tvremote.fake.FakeTvServer
import com.projectp.tvremote.fake.TestIdentities
import com.projectp.tvremote.protocol.TlsConnector
import com.projectp.tvremote.protocol.pairing.PairingSession
import com.projectp.tvremote.protocol.remote.KeyCodes
import com.projectp.tvremote.protocol.remote.RemoteSession
import com.projectp.tvremote.protocol.remote.VolumeInfo
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class RemoteControllerTest {

    @get:Rule
    val ds = DataStoreRule()

    private val client = TestIdentities.client
    private lateinit var tv: FakeTvServer
    private val scopeJob = SupervisorJob()
    private val uncaught = CopyOnWriteArrayList<Throwable>()
    private val scope = CoroutineScope(scopeJob + Dispatchers.IO + CoroutineExceptionHandler { _, e -> uncaught += e })
    private val counting by lazy { CountingDataStore(ds.dataStore) }
    private val store by lazy { TvStore(counting) }
    private val discovery = FakeDiscovery()

    private val tvId = ClientIdentity.fingerprint(TestIdentities.server.certificate)
    private val pairedTv by lazy { PairedTv(id = tvId, name = "Living Room", host = HOST, port = tv.remotePort) }

    @Before
    fun setUp() {
        tv = FakeTvServer(TestIdentities.server)
    }

    @After
    fun tearDown() = runBlocking<Unit> {
        scope.cancel()
        // No leaked coroutines: everything the controller launched has finished.
        withTimeout(3_000) { scopeJob.join() }
        // No leaked sockets.
        awaitCondition { tv.activeRemoteConnections == 0 }
        tv.close()
        assertEquals(emptyList<Throwable>(), tv.handlerFailures)
        // Nothing the controller launched died with an exception.
        assertEquals(emptyList<Throwable>(), uncaught)
    }

    // ---- helpers ---------------------------------------------------------------------------

    private fun pair() = PairingSession(client.connector(), client.certificate, "Test Phone").use {
        it.start(HOST, tv.pairingPort)
        it.finish(tv.currentCode)
    }

    private suspend fun addTv(t: PairedTv = pairedTv) {
        store.upsert(t)
        store.setLastUsed(t.id)
    }

    /** Connector that fails fast for [WRONG_HOST] (a real unreachable address can take seconds on Windows). */
    private val connector = TlsConnector { host, port, timeoutMs ->
        if (host == WRONG_HOST) throw IOException("unreachable: $host")
        client.connector().connect(host, port, timeoutMs)
    }

    private fun controller(
        isOnWifi: () -> Boolean = { true },
        backgroundCloseDelayMs: Long = 30_000,
        tvStore: TvStore = store,
        connector: TlsConnector = this.connector,
        serviceNameLearnMs: Long = 2_000,
    ) = RemoteController(
        tvStore = tvStore,
        discovery = discovery,
        sessionFactory = SessionFactory { s -> RemoteSession(connector, s) },
        scope = scope,
        isOnWifi = isOnWifi,
        backoff = { 50L },
        backgroundCloseDelayMs = backgroundCloseDelayMs,
        wifiRecheckMs = 50,
        storeRetryMs = 50,
        serviceNameLearnMs = serviceNameLearnMs,
    )

    private suspend fun RemoteController.awaitState(predicate: (ConnectionState) -> Boolean): ConnectionState =
        withTimeout(5_000) { state.first(predicate) }

    private suspend fun RemoteController.awaitConnected(): ConnectionState.Connected =
        awaitState { it is ConnectionState.Connected } as ConnectionState.Connected

    private suspend fun awaitCondition(timeoutMs: Long = 3_000, condition: () -> Boolean) {
        withTimeout(timeoutMs) { while (!condition()) delay(10) }
    }

    private fun awaitKey(keyCode: Int) =
        tv.awaitMessage(2_000) { it.hasRemoteKeyInject() && it.remoteKeyInject.keyCode == keyCode }

    private suspend fun connectedController(backgroundCloseDelayMs: Long = 30_000): RemoteController {
        pair()
        addTv()
        return controller(backgroundCloseDelayMs = backgroundCloseDelayMs).apply {
            setForeground(true)
            awaitConnected()
        }
    }

    // ---- tests -----------------------------------------------------------------------------

    @Test(timeout = 15_000)
    fun noPairedTvGivesNoTv() = runBlocking<Unit> {
        val c = controller()
        val readsBefore = counting.emissions
        c.setForeground(true)
        // The loop has read the (empty) store, so NoTv below is its verdict, not the initial value.
        awaitCondition { counting.emissions > readsBefore }
        delay(200)
        assertEquals(ConnectionState.NoTv, c.state.value)
        assertEquals(0, tv.seenClientCertificates.size)
    }

    @Test(timeout = 15_000)
    fun pairedTvConnectsWhenForegroundAndMirrorsVolume() = runBlocking<Unit> {
        pair()
        addTv()
        val c = controller()
        c.setForeground(true)

        assertEquals(pairedTv, c.awaitConnected().tv)
        val volume = withTimeout(2_000) { c.volume.first { it != null } }
        assertEquals(VolumeInfo(level = 20, max = 100, muted = false), volume)
    }

    @Test(timeout = 15_000)
    fun droppedConnectionReconnects() = runBlocking<Unit> {
        val c = connectedController()
        withTimeout(2_000) { c.volume.first { it != null } }
        val reconnecting = async(start = CoroutineStart.UNDISPATCHED) {
            c.state.first { it is ConnectionState.Reconnecting }
        }
        val volumeCleared = async(start = CoroutineStart.UNDISPATCHED) { c.volume.first { it == null } }

        tv.dropConnections()

        assertEquals(ConnectionState.Reconnecting(pairedTv), withTimeout(5_000) { reconnecting.await() })
        withTimeout(2_000) { volumeCleared.await() }
        c.awaitConnected()
        awaitCondition { tv.activeRemoteConnections == 1 }
        assertTrue(c.sendKey(KeyCodes.HOME))
        awaitKey(KeyCodes.HOME)
    }

    @Test(timeout = 15_000)
    fun wrongStoredHostIsCorrectedByDiscovery() = runBlocking<Unit> {
        pair()
        addTv(pairedTv.copy(host = WRONG_HOST))
        discovery.results.value = listOf(
            DiscoveredTv(name = "Other TV", host = "10.0.0.9", port = 6466),
            DiscoveredTv(name = "Living Room", host = HOST, port = tv.remotePort),
        )
        val c = controller()
        c.setForeground(true)

        assertEquals(HOST, c.awaitConnected().tv.host)
        assertEquals(HOST, store.lastUsed.first()?.host)
        // Discovery runs only while reconnecting (and for a short service-name check once connected).
        awaitCondition { discovery.activeCollectors == 0 }
    }

    @Test(timeout = 15_000)
    fun renamedTvWhoseHostChangedIsRecoveredByServiceName() = runBlocking<Unit> {
        pair()
        addTv(pairedTv.copy(name = "Bedroom", host = WRONG_HOST, serviceName = "Living Room"))
        discovery.results.value = listOf(DiscoveredTv(name = "Living Room", host = HOST, port = tv.remotePort))
        val c = controller()
        c.setForeground(true)

        val connected = c.awaitConnected().tv
        assertEquals(HOST, connected.host)
        assertEquals("Bedroom", connected.name)
        assertEquals(pairedTv.copy(name = "Bedroom", serviceName = "Living Room"), store.lastUsed.first())
        awaitCondition { discovery.activeCollectors == 0 }
    }

    @Test(timeout = 15_000)
    fun manuallyAddedTvLearnsServiceNameAfterConnectingWithoutRestart() = runBlocking<Unit> {
        pair()
        val manual = pairedTv.copy(name = HOST) // added by IP: name is the IP, no service name
        addTv(manual)
        discovery.results.value = listOf(
            DiscoveredTv(name = "Other TV", host = "10.0.0.9", port = 6466),
            DiscoveredTv(name = "Living Room", host = HOST, port = tv.remotePort),
        )
        val c = controller()
        val states = CopyOnWriteArrayList<ConnectionState>()
        val recorder = scope.launch { c.state.collect { states += it } }
        c.setForeground(true)

        c.awaitConnected()
        withTimeout(3_000) { store.lastUsed.first { it?.serviceName == "Living Room" } }
        val learned = manual.copy(serviceName = "Living Room")
        assertEquals(learned, store.lastUsed.first())
        assertEquals(ConnectionState.Connected(learned), c.awaitState { it == ConnectionState.Connected(learned) })
        awaitCondition { discovery.activeCollectors == 0 }
        delay(200)
        recorder.cancel()

        // The healthy session was kept: one remote handshake after pairing, no state other than Connected since.
        assertEquals(2, tv.seenClientCertificates.size)
        assertEquals(1, tv.activeRemoteConnections)
        val sinceConnected = states.dropWhile { it !is ConnectionState.Connected }
        assertTrue(states.toString(), sinceConnected.all { it is ConnectionState.Connected })
        assertTrue(c.sendKey(KeyCodes.HOME))
        awaitKey(KeyCodes.HOME)
    }

    @Test(timeout = 15_000)
    fun serviceAppearingShortlyAfterConnectIsLearned() = runBlocking<Unit> {
        pair()
        addTv(pairedTv.copy(name = HOST))
        val c = controller()
        c.setForeground(true)
        c.awaitConnected()

        discovery.results.value = listOf(DiscoveredTv(name = "Living Room", host = HOST, port = tv.remotePort))

        withTimeout(3_000) { store.lastUsed.first { it?.serviceName == "Living Room" } }
        awaitCondition { discovery.activeCollectors == 0 }
        assertTrue(c.state.value is ConnectionState.Connected)
    }

    @Test(timeout = 15_000)
    fun changedServiceNameIsUpdated() = runBlocking<Unit> {
        pair()
        addTv(pairedTv.copy(serviceName = "Old name"))
        discovery.results.value = listOf(DiscoveredTv(name = "Living Room", host = HOST, port = tv.remotePort))
        val c = controller()
        c.setForeground(true)

        c.awaitConnected()
        withTimeout(3_000) { store.lastUsed.first { it?.serviceName == "Living Room" } }
        assertEquals("Living Room", store.lastUsed.first()?.name)
    }

    @Test(timeout = 15_000)
    fun serviceNameCheckIsBoundedAndReleasesDiscovery() = runBlocking<Unit> {
        pair()
        addTv(pairedTv.copy(name = HOST))
        val c = controller(serviceNameLearnMs = 200)
        c.setForeground(true)
        c.awaitConnected()

        // Nothing at our host: the check gives up after its timeout and stops discovery.
        awaitCondition { discovery.activeCollectors == 0 }
        discovery.results.value = listOf(DiscoveredTv(name = "Living Room", host = HOST, port = tv.remotePort))
        delay(300)
        assertEquals(null, store.lastUsed.first()?.serviceName)
        assertTrue(c.state.value is ConnectionState.Connected)
        assertEquals(1, tv.activeRemoteConnections)
    }

    @Test(timeout = 15_000)
    fun unpairedClientNeedsPairingAfterRepeatedRejectionAndStopsRetrying() = runBlocking<Unit> {
        addTv()
        val connects = AtomicInteger()
        val c = controller(
            connector = TlsConnector { host, port, timeoutMs ->
                connects.incrementAndGet()
                client.connector().connect(host, port, timeoutMs)
            },
        )
        val states = CopyOnWriteArrayList<ConnectionState>()
        val recorder = scope.launch { c.state.collect { states += it } }
        c.setForeground(true)

        assertEquals(ConnectionState.NeedsPairing(pairedTv), c.awaitState { it is ConnectionState.NeedsPairing })
        delay(300) // several backoff periods
        recorder.cancel()
        assertEquals(ConnectionState.NeedsPairing(pairedTv), c.state.value)
        // Rejected REJECTIONS_BEFORE_PAIRING times, treated as ordinary failures until the last.
        assertEquals(RemoteController.REJECTIONS_BEFORE_PAIRING, connects.get())
        assertTrue(states.toString(), ConnectionState.Reconnecting(pairedTv) in states)
    }

    /** The TV closing the connection before `remote_configure` (e.g. restarting on wake) is not a reset. */
    @Test(timeout = 15_000)
    fun transientEarlyCloseRetriesInsteadOfNeedingPairing() = runBlocking<Unit> {
        pair()
        addTv()
        tv.closeBeforeConfigure(1)
        val c = controller()
        val states = CopyOnWriteArrayList<ConnectionState>()
        val recorder = scope.launch { c.state.collect { states += it } }
        c.setForeground(true)

        c.awaitConnected()
        // Count resets after a successful connect: two more early closes still do not need pairing.
        tv.closeBeforeConfigure(RemoteController.REJECTIONS_BEFORE_PAIRING - 1)
        val reconnecting = async(start = CoroutineStart.UNDISPATCHED) {
            c.state.first { it is ConnectionState.Reconnecting }
        }
        tv.dropConnections()
        withTimeout(5_000) { reconnecting.await() }
        c.awaitConnected()
        awaitCondition { tv.activeRemoteConnections == 1 }
        recorder.cancel()
        assertTrue(states.toString(), states.none { it is ConnectionState.NeedsPairing })
        assertTrue(c.sendKey(KeyCodes.HOME))
        awaitKey(KeyCodes.HOME)
    }

    @Test(timeout = 15_000)
    fun serverFingerprintMismatchNeedsPairing() = runBlocking<Unit> {
        pair()
        val impostor = pairedTv.copy(id = "00".repeat(32))
        addTv(impostor)
        val connects = AtomicInteger()
        val c = controller(
            connector = TlsConnector { host, port, timeoutMs ->
                connects.incrementAndGet()
                client.connector().connect(host, port, timeoutMs)
            },
        )
        c.setForeground(true)

        assertEquals(ConnectionState.NeedsPairing(impostor), c.awaitState { it is ConnectionState.NeedsPairing })
        awaitCondition { tv.activeRemoteConnections == 0 }
        assertFalse(c.sendKey(KeyCodes.HOME))
        delay(200)
        assertEquals(1, connects.get()) // a different certificate needs pairing at once
        assertEquals(ConnectionState.NeedsPairing(impostor), c.state.value)
    }

    @Test(timeout = 15_000)
    fun commandsReachServerWhenConnected() = runBlocking<Unit> {
        val c = connectedController()

        assertTrue(c.sendKey(KeyCodes.HOME))
        awaitKey(KeyCodes.HOME)
        assertTrue(c.launch("https://www.youtube.com"))
        tv.awaitMessage(2_000) {
            it.hasRemoteAppLinkLaunchRequest() && it.remoteAppLinkLaunchRequest.appLink == "https://www.youtube.com"
        }
        tv.sendImeBatchEdit(imeCounter = 3, fieldCounter = 4)
        withTimeout(2_000) { c.textFieldActive.first { it } }
        assertTrue(c.sendText("hi"))
        tv.awaitMessage(2_000) { it.hasRemoteImeBatchEdit() }
    }

    @Test(timeout = 15_000)
    fun commandsReturnFalseWhenNotConnected() = runBlocking<Unit> {
        val c = controller()
        c.setForeground(true)
        assertFalse(c.sendKey(KeyCodes.HOME))
        assertFalse(c.launch("https://www.youtube.com"))
        assertFalse(c.sendText("hi"))
    }

    @Test(timeout = 15_000)
    fun noWifiWaitsThenConnects() = runBlocking<Unit> {
        pair()
        addTv()
        val wifi = AtomicBoolean(false)
        val c = controller(isOnWifi = { wifi.get() })
        c.setForeground(true)

        c.awaitState { it == ConnectionState.NoWifi }
        delay(200)
        assertEquals(ConnectionState.NoWifi, c.state.value)
        assertEquals(1, tv.seenClientCertificates.size) // only the pairing handshake

        wifi.set(true)
        c.awaitConnected()
    }

    @Test(timeout = 15_000)
    fun backgroundClosesSessionAfterDelayAndForegroundReconnects() = runBlocking<Unit> {
        val c = connectedController(backgroundCloseDelayMs = 300)

        c.setForeground(false)
        awaitCondition { tv.activeRemoteConnections == 0 }
        assertEquals(ConnectionState.Connecting(pairedTv), c.awaitState { it !is ConnectionState.Connected })
        withTimeout(2_000) { c.volume.first { it == null } }
        assertFalse(c.sendKey(KeyCodes.HOME))

        c.setForeground(true)
        c.awaitConnected()
        assertTrue(c.sendKey(KeyCodes.HOME))
        awaitKey(KeyCodes.HOME)
    }

    @Test(timeout = 15_000)
    fun foregroundWithinGraceWindowKeepsSession() = runBlocking<Unit> {
        val c = connectedController(backgroundCloseDelayMs = 300)
        val handshakes = tv.seenClientCertificates.size

        c.setForeground(false)
        delay(50)
        c.setForeground(true)
        delay(600)

        assertTrue(c.state.value is ConnectionState.Connected)
        assertEquals(1, tv.activeRemoteConnections)
        assertEquals(handshakes, tv.seenClientCertificates.size)
    }

    @Test(timeout = 15_000)
    fun selectTvSwitchesTvAndRetriesAfterNeedsPairing() = runBlocking<Unit> {
        pair()
        val impostor = pairedTv.copy(id = "00".repeat(32), name = "Impostor")
        store.upsert(pairedTv)
        addTv(impostor)
        val c = controller()
        c.setForeground(true)
        c.awaitState { it is ConnectionState.NeedsPairing }

        c.selectTv(pairedTv.id)

        assertEquals(pairedTv, c.awaitConnected().tv)
        assertEquals(pairedTv.id, store.lastUsedId.first())
    }

    @Test(timeout = 15_000)
    fun removingCurrentTvGivesNoTvAndClosesSession() = runBlocking<Unit> {
        val c = connectedController()

        store.remove(pairedTv.id)

        c.awaitState { it == ConnectionState.NoTv }
        awaitCondition { tv.activeRemoteConnections == 0 }
        assertFalse(c.sendKey(KeyCodes.HOME))
    }

    @Test(timeout = 15_000)
    fun removingCurrentTvSwitchesToRemainingTv() = runBlocking<Unit> {
        pair()
        val other = pairedTv.copy(id = "00".repeat(32), name = "Bedroom")
        store.upsert(other)
        addTv() // pairedTv is current
        val c = controller()
        c.setForeground(true)
        c.awaitConnected()

        store.remove(pairedTv.id)

        // The store falls back to the remaining TV and the controller follows it.
        c.awaitState { it is ConnectionState.NeedsPairing && it.tv == other }
        assertEquals(other.id, store.lastUsedId.first())
        awaitCondition { tv.activeRemoteConnections == 0 }
    }

    @Test(timeout = 15_000)
    fun renameUpdatesStateWithoutReconnecting() = runBlocking<Unit> {
        val c = connectedController()
        val handshakes = tv.seenClientCertificates.size

        store.rename(pairedTv.id, "Bedroom")

        c.awaitState { it is ConnectionState.Connected && it.tv.name == "Bedroom" }
        delay(200)
        assertEquals(1, tv.activeRemoteConnections)
        assertEquals(handshakes, tv.seenClientCertificates.size)
        assertTrue(c.sendKey(KeyCodes.HOME))
        awaitKey(KeyCodes.HOME)
    }

    @Test(timeout = 15_000)
    fun hostChangeOfConnectedTvKeepsSession() = runBlocking<Unit> {
        val c = connectedController()
        val handshakes = tv.seenClientCertificates.size

        store.updateHost(pairedTv.id, "10.0.0.5")

        c.awaitState { it is ConnectionState.Connected && it.tv.host == "10.0.0.5" }
        delay(200)
        assertTrue(c.state.value is ConnectionState.Connected)
        assertEquals(1, tv.activeRemoteConnections)
        assertEquals(handshakes, tv.seenClientCertificates.size)
        assertTrue(c.sendKey(KeyCodes.HOME))
        awaitKey(KeyCodes.HOME)
    }

    @Test(timeout = 30_000)
    fun sameNamedImpostorFromDiscoveryIsNotPersistedAndDoesNotNeedPairing() =
        impostorFromDiscovery(pairWithImpostor = true)

    @Test(timeout = 30_000)
    fun impostorRejectingCertificateIsNotPersistedAndDoesNotNeedPairing() =
        impostorFromDiscovery(pairWithImpostor = false)

    /**
     * Stored host unreachable; discovery advertises the TV's name at a different device. That
     * candidate is tried once, rejected (fingerprint mismatch, or the device refuses our
     * certificate), never written to the store, and the controller keeps reconnecting. A later
     * discovery result with the real TV then connects and is persisted after verification.
     */
    private fun impostorFromDiscovery(pairWithImpostor: Boolean) = runBlocking<Unit> {
        val impostor = FakeTvServer(TestIdentities.newIdentity())
        try {
            pair()
            if (pairWithImpostor) {
                PairingSession(client.connector(), client.certificate, "Test Phone").use {
                    it.start(HOST, impostor.pairingPort)
                    it.finish(impostor.currentCode)
                }
            }
            val impostorHandshakesBefore = impostor.seenClientCertificates.size
            val stored = pairedTv.copy(host = WRONG_HOST)
            addTv(stored)
            val c = controller(
                connector = TlsConnector { host, port, timeoutMs ->
                    when (host) {
                        WRONG_HOST -> throw IOException("unreachable: $host")
                        IMPOSTOR_HOST -> client.connector().connect(HOST, impostor.remotePort, timeoutMs)
                        else -> client.connector().connect(host, port, timeoutMs)
                    }
                },
            )
            val states = CopyOnWriteArrayList<ConnectionState>()
            val recorder = scope.launch { c.state.collect { states += it } }
            discovery.results.value = listOf(DiscoveredTv(name = "Living Room", host = IMPOSTOR_HOST, port = 6466))
            c.setForeground(true)

            awaitCondition { impostor.seenClientCertificates.size > impostorHandshakesBefore }
            delay(400) // several backoff periods
            assertTrue(c.state.value.toString(), c.state.value is ConnectionState.Reconnecting)
            assertTrue(states.toString(), states.none { it is ConnectionState.NeedsPairing })
            assertEquals(stored, store.lastUsed.first())
            // Not tried again for the rest of this loop.
            assertEquals(impostorHandshakesBefore + 1, impostor.seenClientCertificates.size)

            // The real TV shows up too: connect there and persist its host only now, after verification.
            discovery.results.value = listOf(
                DiscoveredTv(name = "Living Room", host = IMPOSTOR_HOST, port = 6466),
                DiscoveredTv(name = "Living Room", host = HOST, port = tv.remotePort),
            )
            assertEquals(HOST, c.awaitConnected().tv.host)
            withTimeout(3_000) { store.lastUsed.first { it?.host == HOST } }
            recorder.cancel()
            awaitCondition { impostor.activeRemoteConnections == 0 }
        } finally {
            impostor.close()
        }
        assertEquals(emptyList<Throwable>(), impostor.handlerFailures)
    }

    @Test(timeout = 15_000)
    fun storeErrorsDoNotCrashAndGiveNoTv() = runBlocking<Unit> {
        val failing = FailingDataStore()
        val c = controller(tvStore = TvStore(failing))
        c.setForeground(true)
        c.selectTv(pairedTv.id)

        awaitCondition { failing.readAttempts >= 2 } // read again after the error
        delay(100)
        assertEquals(ConnectionState.NoTv, c.state.value)
        assertEquals(emptyList<Throwable>(), uncaught)
    }

    private companion object {
        const val HOST = "127.0.0.1"
        const val WRONG_HOST = "192.0.2.1" // TEST-NET-1; never actually dialled (see [connector])
        const val IMPOSTOR_HOST = "192.0.2.50" // routed to the impostor server by the test connector
    }
}
