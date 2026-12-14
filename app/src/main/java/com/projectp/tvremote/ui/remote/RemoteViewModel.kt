package com.projectp.tvremote.ui.remote

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.projectp.tvremote.TvRemoteApp
import com.projectp.tvremote.data.PairedTv
import com.projectp.tvremote.data.Settings
import com.projectp.tvremote.data.Shortcut
import com.projectp.tvremote.protocol.remote.KeyDirection
import com.projectp.tvremote.remote.ConnectionState
import com.projectp.tvremote.ui.launchStoreWrite
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/** Everything the remote screen shows. [tvs] is null until the TV list has been read. */
data class RemoteUiState(
    val connection: ConnectionState = ConnectionState.NoTv,
    val tvs: List<PairedTv>? = null,
    val shortcuts: List<Shortcut> = emptyList(),
    val settings: Settings = Settings(),
    val textFieldActive: Boolean = false,
) {
    /** The TV the controller is working with, if any. */
    val currentTv: PairedTv?
        get() = when (val c = connection) {
            is ConnectionState.Connecting -> c.tv
            is ConnectionState.Connected -> c.tv
            is ConnectionState.Reconnecting -> c.tv
            is ConnectionState.NeedsPairing -> c.tv
            ConnectionState.NoTv, ConnectionState.NoWifi -> null
        }

    val connected: Boolean get() = connection is ConnectionState.Connected
}

/** Maps controller and store flows to [RemoteUiState] and forwards commands. */
class RemoteViewModel(app: Application) : AndroidViewModel(app) {

    private val container = (app as TvRemoteApp).container
    private val controller = container.controller

    val state: StateFlow<RemoteUiState> = combine(
        controller.state,
        container.tvStore.tvs,
        container.shortcutStore.shortcuts,
        container.settingsStore.settings,
        controller.textFieldActive,
    ) { connection, tvs, shortcuts, settings, textFieldActive ->
        RemoteUiState(connection, tvs, shortcuts, settings, textFieldActive)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), RemoteUiState())

    /** False when not connected. */
    fun sendKey(keyCode: Int, direction: KeyDirection = KeyDirection.SHORT): Boolean =
        controller.sendKey(keyCode, direction)

    fun launch(link: String): Boolean = controller.launch(link)

    fun sendText(text: String): Boolean = controller.sendText(text)

    fun selectTv(id: String) = controller.selectTv(id)

    fun renameTv(id: String, name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        launchStoreWrite { container.tvStore.rename(id, trimmed) }
    }

    fun forgetTv(id: String) {
        launchStoreWrite { container.tvStore.remove(id) }
    }

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
