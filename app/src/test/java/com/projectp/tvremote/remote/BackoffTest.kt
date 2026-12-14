package com.projectp.tvremote.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class BackoffTest {

    @Test
    fun scheduleMatchesSpec() {
        val expected = listOf(500L, 1_000L, 2_000L, 4_000L, 5_000L, 5_000L, 5_000L)
        assertEquals(expected, (0..6).map { Backoff.delayMs(it) })
    }

    @Test
    fun largeAttemptCountsStayAtFiveSeconds() {
        assertEquals(5_000L, Backoff.delayMs(1_000))
        assertEquals(5_000L, Backoff.delayMs(Int.MAX_VALUE))
    }
}
