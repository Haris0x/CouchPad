package com.projectp.tvremote.remote

/** Reconnect delays from the spec: 0.5 s, 1 s, 2 s, 4 s, then every 5 s. */
object Backoff {
    private val schedule = longArrayOf(500, 1_000, 2_000, 4_000)
    private const val STEADY_MS = 5_000L

    fun delayMs(attempt: Int): Long = schedule.getOrElse(attempt.coerceAtLeast(0)) { STEADY_MS }
}
