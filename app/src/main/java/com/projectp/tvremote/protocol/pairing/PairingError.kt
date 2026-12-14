package com.projectp.tvremote.protocol.pairing

/**
 * Typed pairing failures. Singletons, so stack traces and suppression are disabled
 * (a shared instance must not carry state from whichever call threw it first).
 */
sealed class PairingError(msg: String) : Exception(msg, null, false, false) {
    /** Code mistyped (rejected locally) or the TV answered STATUS_BAD_SECRET. */
    object BadCode : PairingError("Pairing code is incorrect")

    /** The TV answered with an error status or an unexpected message. */
    object Rejected : PairingError("TV rejected pairing")

    /** Could not connect, or the connection closed / failed mid-pairing. */
    object ConnectionLost : PairingError("Connection to TV lost")

    /** The TV did not answer in time. */
    object Timeout : PairingError("TV did not respond in time")
}
