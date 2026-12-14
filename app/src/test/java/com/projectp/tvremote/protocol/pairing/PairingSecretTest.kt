package com.projectp.tvremote.protocol.pairing

import com.projectp.tvremote.fake.FakeTvServer
import com.projectp.tvremote.fake.TestIdentities
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Random

class PairingSecretTest {

    private val client = TestIdentities.client.certificate
    private val server = TestIdentities.server.certificate

    private fun code(seed: Long) = FakeTvServer.generateCode(client, server, Random(seed))

    @Test
    fun validCodeYieldsThirtyTwoByteSecretStartingWithCodeCheckByte() {
        for (seed in 0L until 20L) {
            val code = code(seed)

            val secret = PairingSecret.compute(client, server, code)

            assertNotNull("code $code", secret)
            assertEquals(32, secret!!.size)
            assertEquals(code.substring(0, 2).toInt(16).toByte(), secret[0])
        }
    }

    @Test
    fun flippingTheFirstHexCharReturnsNull() {
        val code = code(1)
        val flipped = (code[0].digitToInt(16) xor 0x8).toString(16) + code.substring(1)

        assertNull(PairingSecret.compute(client, server, flipped))
    }

    @Test
    fun acceptsLowerAndUpperCaseInput() {
        val code = code(2)

        val lower = PairingSecret.compute(client, server, code.lowercase())
        val upper = PairingSecret.compute(client, server, code.uppercase())

        assertNotNull(lower)
        assertArrayEquals(lower, upper)
    }

    @Test
    fun nonHexOrWrongLengthCodeReturnsNull() {
        assertNull(PairingSecret.compute(client, server, "zz1234"))
        assertNull(PairingSecret.compute(client, server, "12345g"))
        assertNull(PairingSecret.compute(client, server, "abc"))
        assertNull(PairingSecret.compute(client, server, "1234567"))
        assertNull(PairingSecret.compute(client, server, ""))
        assertNull(PairingSecret.compute(client, server, " 12345"))
    }
}
