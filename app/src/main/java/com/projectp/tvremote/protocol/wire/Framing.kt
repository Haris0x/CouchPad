package com.projectp.tvremote.protocol.wire

import com.google.protobuf.InvalidProtocolBufferException
import com.google.protobuf.MessageLite
import com.google.protobuf.Parser
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Varint-length-prefixed protobuf framing used by both the pairing and remote channels. */
object Framing {
    /** Upper bound on an incoming frame; real messages are a few hundred bytes. */
    private const val MAX_FRAME_BYTES = 1 shl 20

    /** Writes varint length + message bytes in a single write, then flushes. Not thread-safe per stream. */
    fun write(out: OutputStream, message: MessageLite) {
        val buffer = ByteArrayOutputStream(message.serializedSize + 5)
        message.writeDelimitedTo(buffer)
        out.write(buffer.toByteArray())
        out.flush()
    }

    /**
     * Reads one framed message. Throws [EOFException] if the stream ends before or
     * inside a frame, and [InvalidProtocolBufferException] / [IOException] on malformed data.
     * Exceptions from [input] itself (e.g. `SocketTimeoutException`) propagate unchanged.
     */
    fun <T : MessageLite> read(input: InputStream, parser: Parser<T>): T {
        val size = readLength(input)
        if (size < 0 || size > MAX_FRAME_BYTES) throw IOException("Invalid frame length $size")
        val bytes = ByteArray(size)
        var read = 0
        while (read < size) {
            val n = input.read(bytes, read, size - read)
            if (n == -1) throw EOFException("Stream closed inside frame ($read of $size bytes)")
            read += n
        }
        return parser.parseFrom(bytes)
    }

    /** Reads a varint32 frame length (up to 10 bytes, upper bits discarded, as protobuf does). */
    private fun readLength(input: InputStream): Int {
        var result = 0
        for (i in 0 until MAX_VARINT_BYTES) {
            val b = input.read()
            if (b == -1) throw EOFException(if (i == 0) "Stream closed" else "Stream closed inside frame length")
            if (i < 5) result = result or ((b and 0x7f) shl (7 * i))
            if (b and 0x80 == 0) return result
        }
        throw InvalidProtocolBufferException("Malformed frame length varint")
    }

    private const val MAX_VARINT_BYTES = 10
}
