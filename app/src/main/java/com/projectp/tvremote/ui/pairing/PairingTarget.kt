package com.projectp.tvremote.ui.pairing

import com.projectp.tvremote.data.PairedTv
import com.projectp.tvremote.discovery.DiscoveredTv

private const val DEFAULT_REMOTE_PORT = 6466

/**
 * The TV being paired. [port] is the remote-control port stored with the TV. [serviceName] is the
 * TV's mDNS service name when it was picked from discovery. [replaceId] is set only for a "Pair
 * again" attempt: the stored TV that this pairing replaces.
 */
data class PairingTarget(
    val name: String,
    val host: String,
    val port: Int = DEFAULT_REMOTE_PORT,
    val serviceName: String? = null,
    val replaceId: String? = null,
) {
    companion object {
        /** A TV picked from the discovery list. */
        fun discovered(tv: DiscoveredTv): PairingTarget =
            PairingTarget(name = tv.name, host = tv.host, port = tv.port, serviceName = tv.name)

        /** A TV typed in by IP address or host name; its name defaults to [host]. */
        fun manual(host: String): PairingTarget = PairingTarget(name = host, host = host)

        /** "Pair again" for the stored TV [replaceId] (from the navigation arguments). */
        fun pairAgain(host: String, name: String?, port: Int?, replaceId: String?): PairingTarget =
            PairingTarget(name = name ?: host, host = host, port = port ?: DEFAULT_REMOTE_PORT, replaceId = replaceId)
    }
}

/** What to store after pairing: [tv] to upsert, and [removeId], a stale entry to delete, if any. */
data class PairingResult(val tv: PairedTv, val removeId: String?)

/**
 * The entry to store after pairing [target] succeeded with a TV whose certificate fingerprint is
 * [id], given the [stored] TVs. A TV already known (same [id], or the "Pair again" entry) keeps its
 * display name and, unless discovery gave a fresh one, its service name. The "Pair again" entry is
 * removed only when [target] is that attempt and the TV now has another id (factory reset).
 */
fun pairingResult(id: String, target: PairingTarget, stored: List<PairedTv>): PairingResult {
    val existing = stored.firstOrNull { it.id == id }
        ?: target.replaceId?.let { replaced -> stored.firstOrNull { it.id == replaced } }
    val tv = PairedTv(
        id = id,
        name = existing?.name ?: target.name,
        host = target.host,
        port = target.port,
        serviceName = target.serviceName ?: existing?.serviceName,
    )
    return PairingResult(tv, removeId = target.replaceId?.takeIf { it != id })
}
