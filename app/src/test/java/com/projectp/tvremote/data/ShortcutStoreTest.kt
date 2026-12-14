package com.projectp.tvremote.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ShortcutStoreTest {

    @get:Rule
    val ds = DataStoreRule()

    private val store by lazy { ShortcutStore(ds.dataStore) }

    private val custom = Shortcut(id = "custom-1", label = "Kodi", link = "market://launch?id=org.xbmc.kodi")

    private fun ids(list: List<Shortcut>) = list.map { it.id }

    @Test
    fun firstReadSeedsDefaults() = runTest {
        assertEquals(AppCatalog.defaults, store.shortcuts.first())
    }

    @Test
    fun addAppendsToDefaults() = runTest {
        store.add(custom)
        assertEquals(AppCatalog.defaults + custom, store.shortcuts.first())
    }

    @Test
    fun addIgnoresDuplicateId() = runTest {
        store.add(custom)
        store.add(custom.copy(label = "Kodi again"))
        store.add(AppCatalog.defaults.first())
        assertEquals(AppCatalog.defaults + custom, store.shortcuts.first())
    }

    @Test
    fun removeDeletesById() = runTest {
        store.remove("netflix")
        assertEquals(AppCatalog.defaults.drop(1), store.shortcuts.first())
    }

    @Test
    fun explicitlyEmptiedListStaysEmpty() = runTest {
        AppCatalog.defaults.forEach { store.remove(it.id) }
        assertEquals(emptyList<Shortcut>(), store.shortcuts.first())
    }

    @Test
    fun moveForward() = runTest {
        store.move(0, 2)
        assertEquals(listOf("youtube", "primevideo", "netflix", "disneyplus"), ids(store.shortcuts.first()))
    }

    @Test
    fun moveBackward() = runTest {
        store.move(3, 0)
        assertEquals(listOf("disneyplus", "netflix", "youtube", "primevideo"), ids(store.shortcuts.first()))
    }

    @Test
    fun moveToLastIndex() = runTest {
        store.move(0, 3)
        assertEquals(listOf("youtube", "primevideo", "disneyplus", "netflix"), ids(store.shortcuts.first()))
    }

    @Test
    fun moveOutOfRangeIsNoOp() = runTest {
        store.move(-1, 0)
        store.move(0, 4)
        store.move(4, 0)
        store.move(0, -1)
        assertEquals(AppCatalog.defaults, store.shortcuts.first())
    }

    @Test
    fun corruptJsonReadsAsDefaults() = runTest {
        ds.dataStore.edit { it[stringPreferencesKey("shortcuts")] = "[[[" }
        assertEquals(AppCatalog.defaults, store.shortcuts.first())
    }
}
