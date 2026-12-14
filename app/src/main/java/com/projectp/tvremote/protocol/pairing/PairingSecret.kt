package com.projectp.tvremote.protocol.pairing

import java.math.BigInteger
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey

/**
 * Polo pairing secret: SHA-256 over client modulus, client exponent, server modulus,
 * server exponent (unsigned big-endian, minimal length) and the last two code bytes.
 * The first code byte is a check byte that must equal hash[0]. Matches tronikos/androidtvremote2.
 */
object PairingSecret {
    private val HEX6 = Regex("[0-9a-fA-F]{6}")

    /**
     * code: 6 hex chars (any case). Returns the 32-byte secret, or null if the code is
     * malformed or hash[0] != codeBytes[0] (mistyped).
     * @throws IllegalArgumentException if either certificate does not carry an RSA key.
     */
    fun compute(client: X509Certificate, server: X509Certificate, code: String): ByteArray? {
        if (!HEX6.matches(code)) return null
        val codeBytes = ByteArray(3) { i -> code.substring(2 * i, 2 * i + 2).toInt(16).toByte() }
        val clientKey = requireNotNull(client.publicKey as? RSAPublicKey) { "Client certificate key is not RSA" }
        val serverKey = requireNotNull(server.publicKey as? RSAPublicKey) { "Server certificate key is not RSA" }

        val hash = MessageDigest.getInstance("SHA-256").run {
            update(unsigned(clientKey.modulus))
            update(unsigned(clientKey.publicExponent))
            update(unsigned(serverKey.modulus))
            update(unsigned(serverKey.publicExponent))
            update(codeBytes[1])
            update(codeBytes[2])
            digest()
        }
        return if (hash[0] == codeBytes[0]) hash else null
    }

    /** `BigInteger.toByteArray()` with the single leading 0x00 sign byte stripped, if present. */
    private fun unsigned(value: BigInteger): ByteArray {
        val bytes = value.toByteArray()
        return if (bytes.size > 1 && bytes[0] == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes
    }
}
