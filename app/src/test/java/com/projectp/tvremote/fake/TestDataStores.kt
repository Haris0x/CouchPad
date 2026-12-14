package com.projectp.tvremote.fake

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

/** A Preferences DataStore whose reads and writes always fail with [IOException]; counts read attempts. */
class FailingDataStore : DataStore<Preferences> {
    private val reads = AtomicInteger()

    /** Number of times [data] has been collected. */
    val readAttempts: Int get() = reads.get()

    override val data: Flow<Preferences> = flow {
        reads.incrementAndGet()
        throw IOException("disk unavailable")
    }

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        throw IOException("disk unavailable")
}

/** Delegates to [delegate] and counts the values its [data] flow has delivered. */
class CountingDataStore(private val delegate: DataStore<Preferences>) : DataStore<Preferences> {
    private val emitted = AtomicInteger()

    /** Number of preference snapshots delivered to collectors so far. */
    val emissions: Int get() = emitted.get()

    override val data: Flow<Preferences> = delegate.data.onEach { emitted.incrementAndGet() }

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        delegate.updateData(transform)
}
