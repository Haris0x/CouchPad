package com.projectp.tvremote.protocol

import com.projectp.tvremote.proto.polo.OuterMessage
import com.projectp.tvremote.proto.polo.outerMessage
import com.projectp.tvremote.proto.remote.RemoteDirection
import com.projectp.tvremote.proto.remote.RemoteMessage
import com.projectp.tvremote.proto.remote.remoteKeyInject
import com.projectp.tvremote.proto.remote.remoteMessage
import org.junit.Assert.assertEquals
import org.junit.Test

class ProtoSmokeTest {

    @Test
    fun outerMessageRoundTrips() {
        val msg = outerMessage {
            protocolVersion = 2
            status = OuterMessage.Status.STATUS_OK
        }

        val parsed = OuterMessage.parseFrom(msg.toByteArray())

        assertEquals(msg, parsed)
        assertEquals(2, parsed.protocolVersion)
        assertEquals(OuterMessage.Status.STATUS_OK, parsed.status)
    }

    @Test
    fun remoteKeyInjectRoundTrips() {
        val msg = remoteMessage {
            remoteKeyInject = remoteKeyInject {
                keyCode = 23 // KEYCODE_DPAD_CENTER
                direction = RemoteDirection.SHORT
            }
        }

        val parsed = RemoteMessage.parseFrom(msg.toByteArray())

        assertEquals(msg, parsed)
        assertEquals(23, parsed.remoteKeyInject.keyCode)
        assertEquals(RemoteDirection.SHORT, parsed.remoteKeyInject.direction)
    }
}
