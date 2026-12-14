package com.projectp.tvremote.protocol.wire

import com.projectp.tvremote.proto.polo.OuterMessage
import com.projectp.tvremote.proto.polo.PairingRequest
import com.google.protobuf.InvalidProtocolBufferException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException

class FramingTest {

    private fun message(clientName: String): OuterMessage = OuterMessage.newBuilder()
        .setProtocolVersion(2)
        .setStatus(OuterMessage.Status.STATUS_OK)
        .setPairingRequest(
            PairingRequest.newBuilder().setServiceName("atvremote").setClientName(clientName)
        )
        .build()

    @Test
    fun roundTripsSmallMessageWithSingleByteLength() {
        val msg = message("phone")
        val out = ByteArrayOutputStream()

        Framing.write(out, msg)

        val bytes = out.toByteArray()
        assertTrue(msg.serializedSize < 128)
        assertEquals(msg.serializedSize, bytes[0].toInt())
        assertEquals(msg.serializedSize + 1, bytes.size)
        assertEquals(msg, Framing.read(ByteArrayInputStream(bytes), OuterMessage.parser()))
    }

    @Test
    fun roundTripsLargeMessageWithMultiByteVarintLength() {
        val msg = message("x".repeat(300))
        val out = ByteArrayOutputStream()

        Framing.write(out, msg)

        val bytes = out.toByteArray()
        val size = msg.serializedSize
        assertTrue(size > 127)
        assertEquals(size + 2, bytes.size)
        assertEquals((size and 0x7f) or 0x80, bytes[0].toInt() and 0xff)
        assertEquals(size ushr 7, bytes[1].toInt())
        assertEquals(msg, Framing.read(ByteArrayInputStream(bytes), OuterMessage.parser()))
    }

    @Test
    fun readsTwoMessagesWrittenBackToBack() {
        val first = message("first")
        val second = message("y".repeat(200))
        val out = ByteArrayOutputStream()
        Framing.write(out, first)
        Framing.write(out, second)

        val input = ByteArrayInputStream(out.toByteArray())

        assertEquals(first, Framing.read(input, OuterMessage.parser()))
        assertEquals(second, Framing.read(input, OuterMessage.parser()))
        assertThrows(EOFException::class.java) { Framing.read(input, OuterMessage.parser()) }
    }

    @Test
    fun readOnEmptyStreamThrowsEof() {
        assertThrows(EOFException::class.java) {
            Framing.read(ByteArrayInputStream(ByteArray(0)), OuterMessage.parser())
        }
    }

    @Test
    fun readOnTruncatedMessageThrowsEof() {
        val out = ByteArrayOutputStream()
        Framing.write(out, message("truncated"))
        val bytes = out.toByteArray()

        assertThrows(EOFException::class.java) {
            Framing.read(ByteArrayInputStream(bytes.copyOf(bytes.size - 3)), OuterMessage.parser())
        }
    }

    @Test
    fun readOnStreamEndingInsideLengthVarintThrowsEof() {
        assertThrows(EOFException::class.java) {
            Framing.read(ByteArrayInputStream(byteArrayOf(0x80.toByte())), OuterMessage.parser())
        }
    }

    @Test
    fun socketTimeoutWhileReadingLengthPropagatesUnchanged() {
        val timeout = SocketTimeoutException("Read timed out")
        // First byte has the continuation bit set, so the length needs a second read, which times out.
        val input = object : InputStream() {
            private var calls = 0
            override fun read(): Int = if (calls++ == 0) 0x80 else throw timeout
        }

        val thrown = assertThrows(SocketTimeoutException::class.java) { Framing.read(input, OuterMessage.parser()) }
        assertSame(timeout, thrown)
    }

    @Test
    fun malformedLengthVarintThrowsInvalidProtocolBufferNotEof() {
        val elevenContinuationBytes = ByteArray(11) { 0xFF.toByte() }

        val thrown = assertThrows(IOException::class.java) {
            Framing.read(ByteArrayInputStream(elevenContinuationBytes), OuterMessage.parser())
        }
        assertTrue(thrown is InvalidProtocolBufferException)
    }
}
