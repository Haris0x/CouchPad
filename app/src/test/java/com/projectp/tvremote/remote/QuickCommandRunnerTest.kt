package com.projectp.tvremote.remote

import com.projectp.tvremote.crypto.ClientIdentity
import com.projectp.tvremote.data.DataStoreRule
import com.projectp.tvremote.data.PairedTv
import com.projectp.tvremote.data.TvStore
import com.projectp.tvremote.fake.FailingDataStore
import com.projectp.tvremote.fake.FakeTvServer
import com.projectp.tvremote.fake.TestIdentities
import com.projectp.tvremote.protocol.TlsConnector
import com.projectp.tvremote.protocol.pairing.PairingSession
import com.projectp.tvremote.protocol.remote.KeyCodes
import com.projectp.tvremote.protocol.remote.RemoteSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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

class QuickCommandRunnerTest {

    @get:Rule
    val ds = DataStoreRule()

    private val client = TestIdentities.client
    private lateinit var tv: FakeTvServer
    private val scopeJob = SupervisorJob()
    private val scope = CoroutineScope(scopeJob + Dispatchers.IO)
    private val store by lazy { TvStore(ds.dataStore) }

    private val tvId = ClientIdentity.fingerprint(TestIdentities.server.certificate)
    private val pairedTv by lazy { PairedTv(id = tvId, name = "Living Room", host = HOST, port = tv.remotePort) }

    @Before
    fun setUp() {
        tv = FakeTvServer(TestIdentities.server)
    }

    @After
    fun tearDown() = runBlocking<Unit> {
        scope.cancel()
        withTimeout(3_000) { scopeJob.join() }
        awaitCondition { tv.activeRemoteConnections == 0 }
        tv.close()
        assertEquals(emptyList<Throwable>(), tv.handlerFailures)
    }

    private fun pair() = PairingSession(client.connector(), client.certificate, "Test Phone").use {
        it.start(HOST, tv.pairingPort)
        it.finish(tv.currentCode)
    }

    private suspend fun addTv(t: PairedTv = pairedTv) {
        store.upsert(t)
        store.setLastUsed(t.id)
    }

    private val connector = TlsConnector { host, port, timeoutMs ->
        if (host == WRONG_HOST) throw IOException("unreachable: $host")
        client.connector().connect(host, port, timeoutMs)
    }

    private fun runner(idleCloseMs: Long = 5_000) =
        QuickCommandRunner(store, SessionFactory { s -> RemoteSession(connector, s) }, scope, idleCloseMs)

    private suspend fun awaitCondition(timeoutMs: Long = 3_000, condition: () -> Boolean) {
        withTimeout(timeoutMs) { while (!condition()) delay(10) }
    }

    private fun awaitKey(keyCode: Int) =
        tv.awaitMessage(2_000) { it.hasRemoteKeyInject() && it.remoteKeyInject.keyCode == keyCode }

    @Test(timeout = 15_000)
    fun sendDeliversKeyAndReusesSession() = runBlocking<Unit> {
        pair()
        addTv()
        val r = runner()

        assertTrue(r.send(KeyCodes.HOME))
        awaitKey(KeyCodes.HOME)
        val handshakes = tv.seenClientCertificates.size

        assertTrue(r.send(KeyCodes.BACK))
        awaitKey(KeyCodes.BACK)
        assertEquals(handshakes, tv.seenClientCertificates.size)
        assertEquals(1, tv.activeRemoteConnections)
    }

    @Test(timeout = 15_000)
    fun sessionClosesAfterIdleDelay() = runBlocking<Unit> {
        pair()
        addTv()
        val r = runner(idleCloseMs = 200)

        assertTrue(r.send(KeyCodes.HOME))
        awaitKey(KeyCodes.HOME)
        awaitCondition { tv.activeRemoteConnections == 0 }
    }

    @Test(timeout = 15_000)
    fun reconnectsWhenPreviousSessionDropped() = runBlocking<Unit> {
        pair()
        addTv()
        val r = runner()
        assertTrue(r.send(KeyCodes.HOME))
        awaitKey(KeyCodes.HOME)

        tv.dropConnections()
        awaitCondition { tv.activeRemoteConnections == 0 }
        delay(100) // let the client notice the drop

        assertTrue(r.send(KeyCodes.BACK))
        awaitKey(KeyCodes.BACK)
    }

    @Test(timeout = 15_000)
    fun noTvReturnsFalse() = runBlocking<Unit> {
        assertFalse(runner().send(KeyCodes.HOME))
    }

    @Test(timeout = 15_000)
    fun unreachableTvReturnsFalse() = runBlocking<Unit> {
        pair()
        addTv(pairedTv.copy(host = WRONG_HOST))
        assertFalse(runner().send(KeyCodes.HOME))
    }

    @Test(timeout = 15_000)
    fun unpairedClientReturnsFalse() = runBlocking<Unit> {
        addTv()
        assertFalse(runner().send(KeyCodes.HOME))
    }

    @Test(timeout = 15_000)
    fun fingerprintMismatchReturnsFalseAndCloses() = runBlocking<Unit> {
        pair()
        addTv(pairedTv.copy(id = "00".repeat(32)))
        assertFalse(runner().send(KeyCodes.HOME))
        awaitCondition { tv.activeRemoteConnections == 0 }
        assertTrue(tv.received.none { it.hasRemoteKeyInject() })
    }

    @Test(timeout = 15_000)
    fun storeReadErrorReturnsFalse() = runBlocking<Unit> {
        val r = QuickCommandRunner(TvStore(FailingDataStore()), SessionFactory { s -> RemoteSession(connector, s) }, scope)
        assertFalse(r.send(KeyCodes.HOME))
    }

    private companion object {
        const val HOST = "127.0.0.1"
        const val WRONG_HOST = "192.0.2.1"
    }
}
