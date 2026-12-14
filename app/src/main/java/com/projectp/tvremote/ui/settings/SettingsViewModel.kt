package com.projectp.tvremote.ui.settings

import android.app.Application
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.projectp.tvremote.TvRemoteApp
import com.projectp.tvremote.data.ControlMode
import com.projectp.tvremote.data.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import com.projectp.tvremote.ui.launchStoreWrite
import kotlinx.coroutines.flow.stateIn

class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val store = (app as TvRemoteApp).container.settingsStore

    /** Null until loaded. */
    val settings: StateFlow<Settings?> = store.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), null)

    val version: StateFlow<String> = flow { emit(readVersion()) }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    fun setControlMode(mode: ControlMode) {
        launchStoreWrite { store.setControlMode(mode) }
    }

    fun setHaptics(on: Boolean) {
        launchStoreWrite { store.setHaptics(on) }
    }

    fun setKeepScreenOn(on: Boolean) {
        launchStoreWrite { store.setKeepScreenOn(on) }
    }

    private fun readVersion(): String {
        val app = getApplication<Application>()
        val pm = app.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(app.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") // replacement needs API 33
            pm.getPackageInfo(app.packageName, 0)
        }
        return info.versionName.orEmpty()
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
