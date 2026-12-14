package com.projectp.tvremote.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsStoreTest {

    @get:Rule
    val ds = DataStoreRule()

    private val store by lazy { SettingsStore(ds.dataStore) }

    @Test
    fun defaults() = runTest {
        assertEquals(Settings(ControlMode.DPAD, haptics = true, keepScreenOn = true), store.settings.first())
    }

    @Test
    fun setControlMode() = runTest {
        store.setControlMode(ControlMode.TOUCHPAD)
        assertEquals(Settings(controlMode = ControlMode.TOUCHPAD), store.settings.first())
        store.setControlMode(ControlMode.DPAD)
        assertEquals(Settings(), store.settings.first())
    }

    @Test
    fun setHaptics() = runTest {
        store.setHaptics(false)
        assertEquals(Settings(haptics = false), store.settings.first())
    }

    @Test
    fun setKeepScreenOn() = runTest {
        store.setKeepScreenOn(false)
        assertEquals(Settings(keepScreenOn = false), store.settings.first())
    }
}
