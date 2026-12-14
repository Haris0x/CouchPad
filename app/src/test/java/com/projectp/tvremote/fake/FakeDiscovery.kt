package com.projectp.tvremote.fake

import com.projectp.tvremote.discovery.DiscoveredTv
import com.projectp.tvremote.discovery.TvDiscovery
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import java.util.concurrent.atomic.AtomicInteger

/** Test double for [TvDiscovery]: emits [results] while collected and counts active collectors. */
class FakeDiscovery : TvDiscovery {
    val results = MutableStateFlow<List<DiscoveredTv>>(emptyList())

    private val active = AtomicInteger()

    /** Number of collectors currently running discovery. */
    val activeCollectors: Int get() = active.get()

    override fun discover(): Flow<List<DiscoveredTv>> = results
        .onStart { active.incrementAndGet() }
        .onCompletion { active.decrementAndGet() }
}
