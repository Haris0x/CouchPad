package com.projectp.tvremote.crypto

import com.projectp.tvremote.fake.FakeTvServer
import com.projectp.tvremote.fake.TestIdentities
import com.projectp.tvremote.protocol.pairing.PairingSession
import com.projectp.tvremote.protocol.remote.KeyCodes
import com.projectp.tvremote.protocol.remote.RemoteSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.TimeUnit

class ClientIdentityTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun createsThenReloadsTheSameIdentity() {
        val file = File(tmp.root, "identity.p12")
        assertFalse(file.exists())

        val created = ClientIdentity.loadOrCreate(file)
        assertTrue(file.exists())
        val reloaded = ClientIdentity.loadOrCreate(file)

        assertEquals(
            ClientIdentity.fingerprint(created.certificate),
            ClientIdentity.fingerprint(reloaded.certificate),
        )
        assertArrayEquals(created.privateKey.encoded, reloaded.privateKey.encoded)
    }

    @Test
    fun keyIsRsa2048AndCertificateIsSelfSignedForTwentyYears() {
        val identity = ClientIdentity.loadOrCreate(File(tmp.root, "identity.p12"))
        val cert = identity.certificate

        assertEquals("RSA", identity.privateKey.algorithm)
        assertEquals(2048, (cert.publicKey as RSAPublicKey).modulus.bitLength())
        assertEquals("CN=atvremote", cert.subjectX500Principal.name)
        assertEquals(cert.subjectX500Principal, cert.issuerX500Principal)
        cert.verify(cert.publicKey) // throws if not self-signed
        cert.checkValidity()
        val validDays = TimeUnit.MILLISECONDS.toDays(cert.notAfter.time - System.currentTimeMillis())
        assertTrue("valid for $validDays days", validDays >= 20 * 365 - 1)
    }

    /** AppContainer relies on this: an unreadable keystore fails with a checked I/O or security error. */
    @Test
    fun corruptOrEmptyFileFailsWithIoOrSecurityException() {
        for (content in listOf(ByteArray(0), "not a keystore".toByteArray(), ByteArray(64) { 0x30 })) {
            val file = File(tmp.root, "identity.p12").apply { writeBytes(content) }
            val error = runCatching { ClientIdentity.loadOrCreate(file) }.exceptionOrNull()
            assertTrue("$error", error is IOException || error is GeneralSecurityException)
        }
    }

    /**
     * A TV listing CA names in its CertificateRequest must still get our self-signed certificate
     * (a key manager choosing by issuer would present none, and the TV would look like it rejected us).
     */
    @Test(timeout = 15_000)
    fun clientCertificateIsPresentedWhenServerListsUnrelatedIssuers() = runBlocking {
        val unrelatedCa = TestIdentities.ecServer.first // CN=ec-tv: not our issuer (CN=atvremote)
        val client = TestIdentities.client
        val scopeJob = SupervisorJob()
        val scope = CoroutineScope(scopeJob + Dispatchers.IO)
        FakeTvServer(TestIdentities.server, acceptedIssuers = listOf(unrelatedCa)).use { tv ->
            PairingSession(client.connector(), client.certificate, "Test Phone").use { pairing ->
                pairing.start(HOST, tv.pairingPort)
                pairing.finish(tv.currentCode)
            }
            assertEquals(setOf(client.certificate), tv.trustedClients)

            val session = RemoteSession(client.connector(), scope)
            try {
                session.connect(HOST, tv.remotePort)
                assertTrue(session.sendKey(KeyCodes.HOME))
                tv.awaitMessage(2_000) { it.hasRemoteKeyInject() }
            } finally {
                session.close()
            }
            withTimeout(2_000) { scopeJob.children.forEach { it.join() } }
            withTimeout(2_000) { while (tv.activeRemoteConnections > 0) delay(10) }
            assertEquals(emptyList<Throwable>(), tv.handlerFailures)
        }
    }

    @Test
    fun fingerprintIsLowercaseHexSha256() {
        val identity = ClientIdentity.loadOrCreate(File(tmp.root, "identity.p12"))

        val fingerprint = ClientIdentity.fingerprint(identity.certificate)

        assertTrue(fingerprint, fingerprint.matches(Regex("[0-9a-f]{64}")))
    }

    private companion object {
        const val HOST = "127.0.0.1"
    }
}
