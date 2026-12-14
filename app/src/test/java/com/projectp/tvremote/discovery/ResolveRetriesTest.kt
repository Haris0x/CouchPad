package com.projectp.tvremote.discovery

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResolveRetriesTest {

    private val retries = ResolveRetries()

    @Test
    fun failedResolveIsRetriedOnceThenDropped() {
        assertTrue(retries.onFailed("TV"))
        assertFalse(retries.onFailed("TV"))
    }

    @Test
    fun droppedServiceGetsAFreshRetryWhenFoundAgain() {
        retries.onFailed("TV")
        retries.onFailed("TV") // dropped
        assertTrue(retries.onFailed("TV"))
    }

    @Test
    fun successOrLossResetsTheRetry() {
        retries.onFailed("TV")
        retries.onResolved("TV")
        assertTrue(retries.onFailed("TV"))

        retries.onLost("TV")
        assertTrue(retries.onFailed("TV"))
    }

    @Test
    fun servicesAreTrackedSeparately() {
        assertTrue(retries.onFailed("Living Room"))
        assertTrue(retries.onFailed("Bedroom"))
        assertFalse(retries.onFailed("Living Room"))
        assertFalse(retries.onFailed("Bedroom"))
    }
}
