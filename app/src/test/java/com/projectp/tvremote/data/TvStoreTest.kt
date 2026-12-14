package com.projectp.tvremote.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class TvStoreTest {

    @get:Rule
    val ds = DataStoreRule()

    private val store by lazy { TvStore(ds.dataStore) }

    private val a = PairedTv(id = "aa", name = "Living room", host = "192.168.1.10")
    private val b = PairedTv(id = "bb", name = "Bedroom", host = "192.168.1.11", port = 7000)
    private val c = PairedTv(id = "cc", name = "Office", host = "192.168.1.12")

    @Test
    fun emptyByDefault() = runTest {
        assertEquals(emptyList<PairedTv>(), store.tvs.first())
        assertNull(store.lastUsedId.first())
        assertNull(store.lastUsed.first())
    }

    @Test
    fun upsertAppendsNewTvs() = runTest {
        store.upsert(a)
        store.upsert(b)
        assertEquals(listOf(a, b), store.tvs.first())
    }

    @Test
    fun upsertReplacesExistingIdInPlace() = runTest {
        store.upsert(a)
        store.upsert(b)
        val a2 = a.copy(name = "Lounge", host = "10.0.0.5")
        store.upsert(a2)
        assertEquals(listOf(a2, b), store.tvs.first())
    }

    @Test
    fun removeDeletesById() = runTest {
        store.upsert(a)
        store.upsert(b)
        store.remove("aa")
        assertEquals(listOf(b), store.tvs.first())
    }

    @Test
    fun removeUnknownIdIsNoOp() = runTest {
        store.upsert(a)
        store.remove("zz")
        assertEquals(listOf(a), store.tvs.first())
    }

    @Test
    fun renameChangesOnlyName() = runTest {
        store.upsert(a)
        store.upsert(b)
        store.rename("bb", "Kids room")
        assertEquals(listOf(a, b.copy(name = "Kids room")), store.tvs.first())
    }

    @Test
    fun updateHostChangesOnlyHost() = runTest {
        store.upsert(a)
        store.updateHost("aa", "192.168.1.99")
        assertEquals(listOf(a.copy(host = "192.168.1.99")), store.tvs.first())
    }

    @Test
    fun setLastUsedExposesIdAndTv() = runTest {
        store.upsert(a)
        store.upsert(b)
        store.setLastUsed("bb")
        assertEquals("bb", store.lastUsedId.first())
        assertEquals(b, store.lastUsed.first())
    }

    @Test
    fun setLastUsedUnknownIdIsNoOp() = runTest {
        store.upsert(a)
        store.setLastUsed("aa")
        store.setLastUsed("zz")
        assertEquals("aa", store.lastUsedId.first())
    }

    @Test
    fun lastUsedReflectsUpdatedEntry() = runTest {
        store.upsert(a)
        store.setLastUsed("aa")
        store.rename("aa", "Lounge")
        assertEquals(a.copy(name = "Lounge"), store.lastUsed.first())
    }

    @Test
    fun removingLastUsedFallsBackToFirstRemaining() = runTest {
        store.upsert(a)
        store.upsert(b)
        store.upsert(c)
        store.setLastUsed("bb")
        store.remove("bb")
        assertEquals("aa", store.lastUsedId.first())
        assertEquals(a, store.lastUsed.first())
    }

    @Test
    fun removingOnlyTvClearsLastUsed() = runTest {
        store.upsert(a)
        store.setLastUsed("aa")
        store.remove("aa")
        assertNull(store.lastUsedId.first())
        assertNull(store.lastUsed.first())
    }

    @Test
    fun removingOtherTvKeepsLastUsed() = runTest {
        store.upsert(a)
        store.upsert(b)
        store.setLastUsed("bb")
        store.remove("aa")
        assertEquals("bb", store.lastUsedId.first())
    }

    @Test
    fun serviceNameSurvivesRename() = runTest {
        store.upsert(a.copy(serviceName = "Living Room TV"))
        store.rename("aa", "Lounge")
        assertEquals(listOf(a.copy(name = "Lounge", serviceName = "Living Room TV")), store.tvs.first())
    }

    @Test
    fun updateServiceNameChangesOnlyServiceName() = runTest {
        store.upsert(a)
        store.upsert(b)
        store.updateServiceName("aa", "Living Room TV")
        assertEquals(listOf(a.copy(serviceName = "Living Room TV"), b), store.tvs.first())
    }

    @Test
    fun updateServiceNameUnknownIdIsNoOp() = runTest {
        store.upsert(a)
        store.updateServiceName("zz", "Other")
        assertEquals(listOf(a), store.tvs.first())
    }

    @Test
    fun storedJsonWithoutServiceNameDecodes() = runTest {
        ds.dataStore.edit {
            it[stringPreferencesKey("tvs")] =
                """[{"id":"aa","name":"Living room","host":"192.168.1.10","port":6466}]"""
        }
        assertEquals(listOf(a), store.tvs.first())
        assertNull(store.tvs.first().single().serviceName)
    }

    @Test
    fun corruptJsonReadsAsEmpty() = runTest {
        ds.dataStore.edit { it[stringPreferencesKey("tvs")] = "{not json" }
        assertEquals(emptyList<PairedTv>(), store.tvs.first())
        store.upsert(a)
        assertEquals(listOf(a), store.tvs.first())
    }
}
