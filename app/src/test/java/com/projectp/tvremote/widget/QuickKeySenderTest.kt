package com.projectp.tvremote.widget

import com.projectp.tvremote.protocol.remote.KeyCodes
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickKeySenderTest {

    private val viaApp = mutableListOf<Int>()
    private val viaRunner = mutableListOf<Int>()

    private fun send(appConnected: Boolean, appResult: Boolean = true, runnerResult: Boolean = true) = runBlocking {
        sendQuickKey(
            keyCode = KeyCodes.HOME,
            appConnected = appConnected,
            sendViaApp = { viaApp += it; appResult },
            sendViaRunner = { viaRunner += it; runnerResult },
        )
    }

    @Test
    fun connectedAppSessionIsUsedAndRunnerSkipped() {
        assertTrue(send(appConnected = true))
        assertEquals(listOf(KeyCodes.HOME), viaApp)
        assertEquals(emptyList<Int>(), viaRunner)
    }

    @Test
    fun appSendFailingFallsBackToRunner() {
        assertTrue(send(appConnected = true, appResult = false))
        assertEquals(listOf(KeyCodes.HOME), viaApp)
        assertEquals(listOf(KeyCodes.HOME), viaRunner)
    }

    @Test
    fun appNotConnectedUsesRunnerOnly() {
        assertFalse(send(appConnected = false, runnerResult = false))
        assertEquals(emptyList<Int>(), viaApp)
        assertEquals(listOf(KeyCodes.HOME), viaRunner)
    }
}
