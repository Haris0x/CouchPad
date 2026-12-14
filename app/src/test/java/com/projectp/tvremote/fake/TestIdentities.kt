package com.projectp.tvremote.fake

import com.projectp.tvremote.crypto.ClientIdentity
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.File
import java.math.BigInteger
import java.nio.file.Files
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.Date

/** Test helper: RSA identities backed by PKCS12 files in temp directories (deleted on JVM exit). */
object TestIdentities {
    /** Shared phone-side identity (generated once per test JVM; RSA keygen is slow). */
    val client: ClientIdentity by lazy { newIdentity() }

    /** Shared TV-side identity for [FakeTvServer]. */
    val server: ClientIdentity by lazy { newIdentity() }

    /** A fresh identity in its own temp file. */
    fun newIdentity(): ClientIdentity {
        val dir = Files.createTempDirectory("tvremote-identity").toFile()
        dir.deleteOnExit()
        val file = File(dir, "identity.p12")
        file.deleteOnExit() // registered after dir, so deleted before it
        return ClientIdentity.loadOrCreate(file)
    }

    /** A self-signed EC (P-256) certificate and key, for a TV whose certificate is not RSA. */
    val ecServer: Pair<X509Certificate, PrivateKey> by lazy {
        val keyPair = KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()
        val name = X500Name("CN=ec-tv")
        val now = System.currentTimeMillis()
        val holder = JcaX509v3CertificateBuilder(
            name, BigInteger.ONE, Date(now - 86_400_000L), Date(now + 86_400_000L), name, keyPair.public,
        ).build(JcaContentSignerBuilder("SHA256withECDSA").build(keyPair.private))
        JcaX509CertificateConverter().getCertificate(holder) to keyPair.private
    }
}
