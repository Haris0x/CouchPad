package com.projectp.tvremote.ui.shortcuts

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.projectp.tvremote.TvRemoteApp
import com.projectp.tvremote.data.AppCatalog
import com.projectp.tvremote.data.Shortcut
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import com.projectp.tvremote.ui.launchStoreWrite
import kotlinx.coroutines.flow.stateIn
import java.util.UUID

data class ShortcutEditorState(
    val current: List<Shortcut> = emptyList(),
    /** Catalogue entries not already on the remote. */
    val catalogue: List<Shortcut> = emptyList(),
    val loaded: Boolean = false,
)

class ShortcutEditorViewModel(app: Application) : AndroidViewModel(app) {

    private val store = (app as TvRemoteApp).container.shortcutStore

    val state: StateFlow<ShortcutEditorState> = store.shortcuts
        .map { current ->
            val ids = current.map { it.id }.toSet()
            ShortcutEditorState(current, AppCatalog.all.filterNot { it.id in ids }, loaded = true)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ShortcutEditorState())

    fun add(shortcut: Shortcut) {
        launchStoreWrite { store.add(shortcut) }
    }

    fun remove(id: String) {
        launchStoreWrite { store.remove(id) }
    }

    fun move(from: Int, to: Int) {
        launchStoreWrite { store.move(from, to) }
    }

    /** [link] must already be validated with [AppCatalog.linkFromUserInput]. */
    fun addCustom(label: String, link: String) =
        add(Shortcut(id = "custom-${UUID.randomUUID()}", label = label.trim(), link = link))

    private companion object {
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
