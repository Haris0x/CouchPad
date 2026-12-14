package com.projectp.tvremote.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Paired TVs (JSON list) and the id of the last-used one. */
class TvStore(private val dataStore: DataStore<Preferences>) {

    val tvs: Flow<List<PairedTv>> = dataStore.data.map { readTvs(it) }.distinctUntilChanged()

    val lastUsedId: Flow<String?> = dataStore.data.map { it[LAST_USED] }.distinctUntilChanged()

    val lastUsed: Flow<PairedTv?> = dataStore.data
        .map { prefs -> prefs[LAST_USED]?.let { id -> readTvs(prefs).firstOrNull { it.id == id } } }
        .distinctUntilChanged()

    suspend fun upsert(tv: PairedTv) = edit { prefs ->
        val list = readTvs(prefs)
        val index = list.indexOfFirst { it.id == tv.id }
        writeTvs(prefs, if (index >= 0) list.toMutableList().apply { set(index, tv) } else list + tv)
    }

    suspend fun remove(id: String) = edit { prefs ->
        val remaining = readTvs(prefs).filterNot { it.id == id }
        writeTvs(prefs, remaining)
        if (prefs[LAST_USED] == id) {
            val fallback = remaining.firstOrNull()?.id
            if (fallback != null) prefs[LAST_USED] = fallback else prefs.remove(LAST_USED)
        }
    }

    suspend fun rename(id: String, name: String) = modify(id) { it.copy(name = name) }

    suspend fun updateHost(id: String, host: String) = modify(id) { it.copy(host = host) }

    /** Records the TV's mDNS service name; no-op for an unknown [id]. */
    suspend fun updateServiceName(id: String, serviceName: String) =
        modify(id) { it.copy(serviceName = serviceName) }

    suspend fun setLastUsed(id: String) = edit { prefs ->
        if (readTvs(prefs).any { it.id == id }) prefs[LAST_USED] = id
    }

    private suspend fun modify(id: String, change: (PairedTv) -> PairedTv) = edit { prefs ->
        writeTvs(prefs, readTvs(prefs).map { if (it.id == id) change(it) else it })
    }

    private suspend fun edit(block: (MutablePreferences) -> Unit) {
        dataStore.edit { block(it) }
    }

    private fun readTvs(prefs: Preferences): List<PairedTv> {
        val raw = prefs[TVS] ?: return emptyList()
        return try {
            json.decodeFromString(serializer, raw)
        } catch (e: SerializationException) {
            emptyList()
        } catch (e: IllegalArgumentException) {
            emptyList()
        }
    }

    private fun writeTvs(prefs: MutablePreferences, list: List<PairedTv>) {
        prefs[TVS] = json.encodeToString(serializer, list)
    }

    private companion object {
        val TVS = stringPreferencesKey("tvs")
        val LAST_USED = stringPreferencesKey("last_used_tv")
        val serializer = ListSerializer(PairedTv.serializer())
        val json = Json { ignoreUnknownKeys = true }
    }
}
