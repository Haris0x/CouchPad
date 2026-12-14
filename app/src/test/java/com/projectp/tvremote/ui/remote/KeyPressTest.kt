package com.projectp.tvremote.ui.remote

import com.projectp.tvremote.protocol.remote.KeyDirection
import com.projectp.tvremote.protocol.remote.KeyDirection.END_LONG
import com.projectp.tvremote.protocol.remote.KeyDirection.SHORT
import com.projectp.tvremote.protocol.remote.KeyDirection.START_LONG
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KeyPressTest {

    private val sent = mutableListOf<KeyDirection>()

    /** Holds the key for [holdMs] of virtual time, then releases it. */
    private fun hold(behavior: PressBehavior, holdMs: Long, cancelled: Boolean = false) = runTest {
        val press = KeyPress(behavior) { sent += it }
        val job = launch { press.whileHeld() }
        runCurrent()
        advanceTimeBy(holdMs)
        runCurrent()
        job.cancel()
        press.release(cancelled)
    }

    @Test
    fun tapSendsOneShortOnRelease() {
        hold(PressBehavior.TAP, 2_000)
        assertEquals(listOf(SHORT), sent)
    }

    @Test
    fun cancelledTapSendsNothing() {
        hold(PressBehavior.TAP, 50, cancelled = true)
        assertEquals(emptyList<KeyDirection>(), sent)
    }

    @Test
    fun repeatSendsImmediatelyThenEvery120msAfter400ms() {
        hold(PressBehavior.REPEAT, 399)
        assertEquals(listOf(SHORT), sent)
        sent.clear()
        hold(PressBehavior.REPEAT, 400)
        assertEquals(listOf(SHORT, SHORT), sent)
        sent.clear()
        hold(PressBehavior.REPEAT, 400 + 120 * 3)
        assertEquals(List(5) { SHORT }, sent)
    }

    @Test
    fun repeatSendsNothingMoreOnRelease() {
        hold(PressBehavior.REPEAT, 10, cancelled = true)
        assertEquals(listOf(SHORT), sent)
    }

    @Test
    fun longPressQuickReleaseIsShort() {
        hold(PressBehavior.LONG_PRESS, LONG_PRESS_MS - 1)
        assertEquals(listOf(SHORT), sent)
    }

    @Test
    fun longPressHeldSendsStartThenEnd() {
        hold(PressBehavior.LONG_PRESS, LONG_PRESS_MS + 2_000)
        assertEquals(listOf(START_LONG, END_LONG), sent)
    }

    @Test
    fun cancelledLongPressStillEndsAStartedPress() {
        hold(PressBehavior.LONG_PRESS, LONG_PRESS_MS, cancelled = true)
        assertEquals(listOf(START_LONG, END_LONG), sent)
        sent.clear()
        hold(PressBehavior.LONG_PRESS, 10, cancelled = true)
        assertEquals(emptyList<KeyDirection>(), sent)
    }
}
