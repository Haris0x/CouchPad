package com.projectp.tvremote.discovery

import kotlinx.coroutines.flow.Flow

/** A TV advertising `_androidtvremote2._tcp`: [name] is the service (friendly) name. */
data class DiscoveredTv(val name: String, val host: String, val port: Int)

/** Finds TVs on the local network. */
interface TvDiscovery {
    /** Cold: discovery runs while collected; each emission is the full, de-duplicated list seen so far. */
    fun discover(): Flow<List<DiscoveredTv>>
}
