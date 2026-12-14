package com.projectp.tvremote.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class SettingsStore(private val dataStore: DataStore<Preferences>) {

    val settings: Flow<Settings> = dataStore.data.map { prefs ->
        val defaults = Settings()
        Settings(
            controlMode = prefs[CONTROL_MODE]
                ?.let { name -> ControlMode.entries.firstOrNull { it.name == name } }
                ?: defaults.controlMode,
            haptics = prefs[HAPTICS] ?: defaults.haptics,
            keepScreenOn = prefs[KEEP_SCREEN_ON] ?: defaults.keepScreenOn,
        )
    }.distinctUntilChanged()

    suspend fun setControlMode(m: ControlMode) {
        dataStore.edit { it[CONTROL_MODE] = m.name }
    }

    suspend fun setHaptics(on: Boolean) {
        dataStore.edit { it[HAPTICS] = on }
    }

    suspend fun setKeepScreenOn(on: Boolean) {
        dataStore.edit { it[KEEP_SCREEN_ON] = on }
    }

    private companion object {
        val CONTROL_MODE = stringPreferencesKey("control_mode")
        val HAPTICS = booleanPreferencesKey("haptics")
        val KEEP_SCREEN_ON = booleanPreferencesKey("keep_screen_on")
    }
}
