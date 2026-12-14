package com.projectp.tvremote.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** User-editable shortcut row; reads as [AppCatalog.defaults] until first modified. */
class ShortcutStore(private val dataStore: DataStore<Preferences>) {

    val shortcuts: Flow<List<Shortcut>> = dataStore.data.map { read(it) }.distinctUntilChanged()

    /** Appends [s]; ignored if a shortcut with the same id is already present. */
    suspend fun add(s: Shortcut) = update { list -> if (list.any { it.id == s.id }) list else list + s }

    suspend fun remove(id: String) = update { list -> list.filterNot { it.id == id } }

    suspend fun move(from: Int, to: Int) = update { list ->
        if (from !in list.indices || to !in list.indices) list
        else list.toMutableList().apply { add(to, removeAt(from)) }
    }

    private suspend fun update(change: (List<Shortcut>) -> List<Shortcut>) {
        dataStore.edit { prefs -> prefs[SHORTCUTS] = json.encodeToString(serializer, change(read(prefs))) }
    }

    private fun read(prefs: Preferences): List<Shortcut> {
        val raw = prefs[SHORTCUTS] ?: return AppCatalog.defaults
        return try {
            json.decodeFromString(serializer, raw)
        } catch (e: SerializationException) {
            AppCatalog.defaults
        } catch (e: IllegalArgumentException) {
            AppCatalog.defaults
        }
    }

    private companion object {
        val SHORTCUTS = stringPreferencesKey("shortcuts")
        val serializer = ListSerializer(Shortcut.serializer())
        val json = Json { ignoreUnknownKeys = true }
    }
}
