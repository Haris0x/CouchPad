package com.projectp.tvremote.protocol.pairing

import com.projectp.tvremote.fake.FakeTvServer
import com.projectp.tvremote.fake.TestIdentities
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.ServerSocket

class PairingSessionTest {

    private val client = TestIdentities.client
    private val serverIdentity = TestIdentities.server
    private lateinit var tv: FakeTvServer
    private val sessions = mutableListOf<PairingSession>()

    @Before
    fun setUp() {
        tv = FakeTvServer(serverIdentity)
    }

    @After
    fun tearDown() {
        sessions.forEach { it.close() }
        tv.close()
        assertEquals(emptyList<Throwable>(), tv.handlerFailures)
    }

    private fun newSession() =
        PairingSession(client.connector(), client.certificate, "Test Phone").also { sessions += it }

    @Test(timeout = 15_000)
    fun happyPathReturnsServerCertificateAndServerTrustsClient() {
        val session = newSession()

        session.start("127.0.0.1", tv.pairingPort)
        val serverCert = session.finish(tv.currentCode)

        assertEquals(serverIdentity.certificate, serverCert)
        assertTrue(tv.trustedClients.contains(client.certificate))
        assertEquals("Test Phone", tv.lastClientName)
        assertEquals(1, tv.secretAttempts)
    }

    @Test(timeout = 15_000)
    fun locallyInvalidCodeThrowsBadCodeWithoutSendingAndRetrySucceeds() {
        val session = newSession()
        session.start("127.0.0.1", tv.pairingPort)
        val good = tv.currentCode
        val bad = (good[0].digitToInt(16) xor 0x8).toString(16) + good.substring(1)

        assertThrows(PairingError.BadCode::class.java) { session.finish(bad) }
        assertEquals(0, tv.secretAttempts)
        assertFalse(tv.trustedClients.contains(client.certificate))

        assertEquals(serverIdentity.certificate, session.finish(good))
        assertTrue(tv.trustedClients.contains(client.certificate))
    }

    @Test(timeout = 15_000)
    fun isOpenFollowsSessionLifecycle() {
        val session = newSession()
        assertFalse(session.isOpen)

        session.start("127.0.0.1", tv.pairingPort)
        assertTrue(session.isOpen)

        session.finish(tv.currentCode)
        assertFalse(session.isOpen)
    }

    @Test(timeout = 15_000)
    fun locallyInvalidCodeLeavesSessionOpen() {
        val session = newSession()
        session.start("127.0.0.1", tv.pairingPort)
        val good = tv.currentCode
        val bad = (good[0].digitToInt(16) xor 0x8).toString(16) + good.substring(1)

        assertThrows(PairingError.BadCode::class.java) { session.finish(bad) }
        assertTrue(session.isOpen)
    }

    @Test(timeout = 15_000)
    fun codeRejectedByTvClosesSession() {
        val session = newSession()
        session.start("127.0.0.1", tv.pairingPort)
        val wrong = locallyValidWrongCode(tv.currentCode)

        assertThrows(PairingError.BadCode::class.java) { session.finish(wrong) }
        assertEquals(1, tv.secretAttempts)
        assertFalse(session.isOpen)
        assertTrue(tv.trustedClients.isEmpty())
    }

    @Test(timeout = 15_000)
    fun closeMakesSessionNotOpen() {
        val session = newSession()
        session.start("127.0.0.1", tv.pairingPort)
        session.close()
        assertFalse(session.isOpen)
    }

    /** A code that passes the local check byte but is not the one the TV shows. */
    private fun locallyValidWrongCode(good: String): String {
        val tail = "%04X".format((good.substring(2).toInt(16) + 1) and 0xFFFF)
        val check = FakeTvServer.expectedSecret(client.certificate, serverIdentity.certificate, "00$tail")[0]
        return "%02X".format(check) + tail
    }

    @Test(timeout = 15_000)
    fun rejectedPairingRequestThrowsRejected() {
        tv.rejectPairing = true
        val session = newSession()

        assertThrows(PairingError.Rejected::class.java) { session.start("127.0.0.1", tv.pairingPort) }
        assertTrue(tv.trustedClients.isEmpty())
    }

    @Test(timeout = 15_000)
    fun connectionDroppedAfterConfigurationMakesFinishThrowConnectionLost() {
        tv.dropAfterConfiguration = true
        val session = newSession()
        session.start("127.0.0.1", tv.pairingPort)

        assertThrows(PairingError.ConnectionLost::class.java) { session.finish(tv.currentCode) }
        assertTrue(tv.trustedClients.isEmpty())
    }

    @Test(timeout = 15_000)
    fun connectingToClosedPortThrowsConnectionLost() {
        val closedPort = ServerSocket(0).use { it.localPort }
        val session = newSession()

        assertThrows(PairingError.ConnectionLost::class.java) { session.start("127.0.0.1", closedPort) }
    }

    @Test(timeout = 15_000)
    fun finishWithoutStartThrowsConnectionLost() {
        assertThrows(PairingError.ConnectionLost::class.java) { newSession().finish("123456") }
    }

    @Test(timeout = 15_000)
    fun nonRsaServerCertificateMakesFinishThrowRejectedAndClose() {
        val (ecCert, ecKey) = TestIdentities.ecServer
        val ecTv = FakeTvServer(ecCert, ecKey)
        try {
            val session = newSession()
            session.start("127.0.0.1", ecTv.pairingPort)

            assertThrows(PairingError.Rejected::class.java) { session.finish(ecTv.currentCode) }
            // The connection was closed: a further finish has nothing to talk to.
            assertThrows(PairingError.ConnectionLost::class.java) { session.finish(ecTv.currentCode) }
            assertEquals(0, ecTv.secretAttempts)
            assertTrue(ecTv.handlerFailures.isEmpty())
        } finally {
            ecTv.close()
        }
    }
}
