package com.projectp.tvremote.protocol.remote

/** TV volume as last reported by `remote_set_volume_level`. */
data class VolumeInfo(val level: Int, val max: Int, val muted: Boolean)

/** Why a [RemoteSession] ended. */
sealed interface SessionEnd {
    /** [RemoteSession.close] was called (or the session's scope was cancelled). */
    data object ClosedByClient : SessionEnd

    /** The socket closed or failed, or the connection could not be established. */
    data object ConnectionLost : SessionEnd

    /** Nothing was heard from the TV (and no command sent) for `pingTimeoutMs`. */
    data object PingTimeout : SessionEnd

    /** The TV refused the client certificate while connecting (needs re-pairing). */
    data object CertificateRejected : SessionEnd
}
