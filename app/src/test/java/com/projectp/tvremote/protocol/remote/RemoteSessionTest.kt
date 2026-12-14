package com.projectp.tvremote.protocol.remote

import com.projectp.tvremote.crypto.ClientIdentity
import com.projectp.tvremote.fake.FakeTvServer
import com.projectp.tvremote.fake.TestIdentities
import com.projectp.tvremote.proto.remote.RemoteDirection
import com.projectp.tvremote.proto.remote.RemoteMessage
import com.projectp.tvremote.protocol.pairing.PairingSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.ServerSocket

class RemoteSessionTest {

    private val client = TestIdentities.client
    private lateinit var tv: FakeTvServer
    private val scopeJob = SupervisorJob()
    private val scope = CoroutineScope(scopeJob + Dispatchers.IO)
    private val sessions = mutableListOf<RemoteSession>()

    @Before
    fun setUp() {
        tv = FakeTvServer(TestIdentities.server)
        PairingSession(client.connector(), client.certificate, "Test Phone").use { pairing ->
            pairing.start(HOST, tv.pairingPort)
            pairing.finish(tv.currentCode)
        }
    }

    @After
    fun tearDown() = runBlocking {
        sessions.forEach { it.close() }
        // No leaked coroutines: everything the sessions launched has finished.
        withTimeout(2_000) { scopeJob.children.forEach { it.join() } }
        // No leaked sockets: the fake saw every remote connection close.
        awaitCondition { tv.activeRemoteConnections == 0 }
        tv.close()
        assertEquals(emptyList<Throwable>(), tv.handlerFailures)
    }

    private fun newSession(identity: ClientIdentity = client, pingTimeoutMs: Long = 16_000) =
        RemoteSession(identity.connector(), scope, pingTimeoutMs).also { sessions += it }

    private suspend fun connected(pingTimeoutMs: Long = 16_000): RemoteSession =
        newSession(pingTimeoutMs = pingTimeoutMs).also { it.connect(HOST, tv.remotePort) }

    private fun awaitReceived(predicate: (RemoteMessage) -> Boolean) = tv.awaitMessage(2_000, predicate)

    private suspend fun awaitCondition(timeoutMs: Long = 2_000, condition: () -> Boolean) {
        withTimeout(timeoutMs) { while (!condition()) delay(10) }
    }

    private fun RemoteSession.sendsNothing(): Boolean =
        !sendKey(KeyCodes.HOME) && !launchAppLink("https://example.com") && !sendText("x")

    @Test(timeout = 15_000)
    fun connectSucceedsAfterPairingAndReportsVolume() = runBlocking {
        val session = connected()

        assertEquals(TestIdentities.server.certificate, session.serverCertificate)
        val volume = withTimeout(2_000) { session.volume.first { it != null } }
        assertEquals(VolumeInfo(level = 20, max = 100, muted = false), volume)
    }

    @Test(timeout = 15_000)
    fun handshakeRepliesMatchReference() = runBlocking {
        connected()

        val configure = awaitReceived { it.hasRemoteConfigure() }.remoteConfigure
        // Reference: active features (PING|KEY|IME|POWER|VOLUME|APP_LINK = 615) & TV features.
        assertEquals(615 and FakeTvServer.SERVER_FEATURES, configure.code1)
        assertEquals(1, configure.deviceInfo.unknown1)
        assertEquals("1", configure.deviceInfo.unknown2)
        assertEquals("atvremote", configure.deviceInfo.packageName)
        assertEquals("1.0.0", configure.deviceInfo.appVersion)
        assertEquals(configure.code1, awaitReceived { it.hasRemoteSetActive() }.remoteSetActive.active)
    }

    @Test(timeout = 15_000)
    fun sendKeyInjectsKeyWithDirection() = runBlocking {
        val session = connected()

        assertTrue(session.sendKey(KeyCodes.HOME))
        assertTrue(session.sendKey(KeyCodes.DPAD_UP, KeyDirection.START_LONG))
        assertTrue(session.sendKey(KeyCodes.DPAD_UP, KeyDirection.END_LONG))

        val home = awaitReceived { it.hasRemoteKeyInject() && it.remoteKeyInject.keyCode == 3 }.remoteKeyInject
        assertEquals(RemoteDirection.SHORT, home.direction)
        awaitReceived {
            it.hasRemoteKeyInject() && it.remoteKeyInject.keyCode == 19 &&
                it.remoteKeyInject.direction == RemoteDirection.START_LONG
        }
        awaitReceived {
            it.hasRemoteKeyInject() && it.remoteKeyInject.keyCode == 19 &&
                it.remoteKeyInject.direction == RemoteDirection.END_LONG
        }
        val keys = tv.received.filter { it.hasRemoteKeyInject() }.map { it.remoteKeyInject.direction }
        assertEquals(listOf(RemoteDirection.SHORT, RemoteDirection.START_LONG, RemoteDirection.END_LONG), keys)
    }

    @Test(timeout = 15_000)
    fun launchAppLinkSendsLink() = runBlocking {
        val session = connected()

        assertTrue(session.launchAppLink("https://www.netflix.com/title"))

        awaitReceived {
            it.hasRemoteAppLinkLaunchRequest() && it.remoteAppLinkLaunchRequest.appLink == "https://www.netflix.com/title"
        }
        Unit
    }

    @Test(timeout = 15_000)
    fun sendTextUsesLastImeCountersAndPutsCursorAtEnd() = runBlocking {
        val session = connected()
        assertFalse(session.textFieldActive.value)

        tv.sendImeBatchEdit(imeCounter = 3, fieldCounter = 7)
        withTimeout(2_000) { session.textFieldActive.first { it } }
        assertTrue(session.sendText("hi"))

        val edit = awaitReceived { it.hasRemoteImeBatchEdit() }.remoteImeBatchEdit
        assertEquals(3, edit.imeCounter)
        assertEquals(7, edit.fieldCounter)
        assertEquals(1, edit.editInfoCount)
        assertEquals(1, edit.getEditInfo(0).insert)
        val field = edit.getEditInfo(0).textFieldStatus
        assertEquals("hi", field.value)
        // Reference remote.py send_text: start = end = len(text).
        assertEquals(2, field.start)
        assertEquals(2, field.end)
    }

    @Test(timeout = 15_000)
    fun sendTextRejectsEmptyText() = runBlocking {
        val session = connected()

        assertFalse(session.sendText(""))
    }

    @Test(timeout = 15_000)
    fun pingsAreAnsweredWithMatchingVal1() = runBlocking {
        tv.pingIntervalMs = 50
        connected()

        awaitReceived { it.hasRemotePingResponse() && it.remotePingResponse.val1 == 1 }
        awaitReceived { it.hasRemotePingResponse() && it.remotePingResponse.val1 == 2 }
        Unit
    }

    @Test(timeout = 15_000)
    fun regularPingsKeepSessionAlive() = runBlocking {
        tv.pingIntervalMs = 50
        val session = connected(pingTimeoutMs = 300)

        assertNull(withTimeoutOrNull(1_000) { session.awaitEnd() })
        assertTrue(session.sendKey(KeyCodes.HOME))
    }

    @Test(timeout = 15_000)
    fun missingPingsEndSessionWithPingTimeout() = runBlocking {
        tv.stopPinging()
        val session = connected(pingTimeoutMs = 300)

        assertEquals(SessionEnd.PingTimeout, withTimeout(3_000) { session.awaitEnd() })
        assertTrue(session.sendsNothing())
    }

    /** A dead-but-writable socket: key presses alone must not keep the session "connected". */
    @Test(timeout = 15_000)
    fun outgoingCommandsDoNotKeepSilentSessionAliveBeyondTwicePingTimeout() = runBlocking {
        tv.stopPinging()
        val session = connected(pingTimeoutMs = 300)
        val started = System.nanoTime()
        val presser = launch { while (session.sendKey(KeyCodes.HOME)) delay(50) }

        assertEquals(SessionEnd.PingTimeout, withTimeoutOrNull(3_000) { session.awaitEnd() })
        val elapsedMs = (System.nanoTime() - started) / 1_000_000
        presser.join()
        // Last incoming message arrived right after connect; the limit is 2 * pingTimeoutMs (+ slack).
        assertTrue("ended after $elapsedMs ms", elapsedMs < 1_200)
        assertTrue(session.sendsNothing())
    }

    @Test(timeout = 15_000)
    fun droppedConnectionEndsSessionWithConnectionLost() = runBlocking {
        val session = connected()
        withTimeout(2_000) { session.volume.first { it != null } }

        tv.dropConnections()

        assertEquals(SessionEnd.ConnectionLost, withTimeout(3_000) { session.awaitEnd() })
        assertTrue(session.sendsNothing())
    }

    @Test(timeout = 15_000)
    fun closeEndsSessionWithClosedByClient() = runBlocking {
        val session = connected()

        session.close()

        assertEquals(SessionEnd.ClosedByClient, withTimeout(2_000) { session.awaitEnd() })
        assertTrue(session.sendsNothing())
        session.close() // idempotent
        assertEquals(SessionEnd.ClosedByClient, session.awaitEnd())
    }

    @Test(timeout = 15_000)
    fun cancellingScopeEndsSessionWithClosedByClient() = runBlocking {
        val sessionScope = CoroutineScope(Job(scopeJob) + Dispatchers.IO)
        val session = RemoteSession(client.connector(), sessionScope).also { sessions += it }
        session.connect(HOST, tv.remotePort)
        awaitCondition { tv.activeRemoteConnections == 1 }

        sessionScope.cancel()

        assertEquals(SessionEnd.ClosedByClient, withTimeout(2_000) { session.awaitEnd() })
        assertTrue(session.sendsNothing())
        awaitCondition { tv.activeRemoteConnections == 0 }
        // The scope's job can now complete: no session coroutine is left running.
        withTimeout(2_000) { sessionScope.coroutineContext[Job]!!.join() }
    }

    @Test(timeout = 15_000)
    fun sendBeforeConnectReturnsFalse() {
        assertTrue(newSession().sendsNothing())
    }

    @Test(timeout = 15_000)
    fun unpairedClientIsRejected() = runBlocking {
        val session = newSession(identity = TestIdentities.server) // never paired as a client

        try {
            session.connect(HOST, tv.remotePort)
            fail("connect should have thrown")
        } catch (e: CertificateRejectedException) {
            // expected
        }
        assertEquals(SessionEnd.CertificateRejected, withTimeout(2_000) { session.awaitEnd() })
        assertTrue(session.sendsNothing())
    }

    @Test(timeout = 15_000)
    fun unreachableHostThrowsIOExceptionNotRejection() = runBlocking {
        val closedPort = ServerSocket(0).use { it.localPort }
        val session = newSession()

        try {
            session.connect(HOST, closedPort)
            fail("connect should have thrown")
        } catch (e: CertificateRejectedException) {
            fail("refused connection is not a certificate rejection")
        } catch (e: IOException) {
            // expected
        }
        assertEquals(SessionEnd.ConnectionLost, withTimeout(2_000) { session.awaitEnd() })
    }

    private companion object {
        const val HOST = "127.0.0.1"
    }
}
