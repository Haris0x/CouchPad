package com.projectp.tvremote.ui.pairing

import com.projectp.tvremote.data.PairedTv
import com.projectp.tvremote.discovery.DiscoveredTv
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PairingResultTest {

    private val lounge = PairedTv(
        id = "aa", name = "Lounge", host = "192.168.1.10", port = 6466, serviceName = "Living Room TV",
    )
    private val bedroom = PairedTv(id = "bb", name = "Bedroom", host = "192.168.1.11")

    @Test
    fun discoveredTargetCarriesServiceNameAndNoReplace() {
        val target = PairingTarget.discovered(DiscoveredTv("Living Room TV", "192.168.1.20", 6466))
        assertEquals(PairingTarget("Living Room TV", "192.168.1.20", 6466, serviceName = "Living Room TV"), target)
        assertNull(target.replaceId)
    }

    @Test
    fun manualTargetIsNamedAfterHostWithoutServiceNameOrReplace() {
        assertEquals(PairingTarget("192.168.1.20", "192.168.1.20", 6466), PairingTarget.manual("192.168.1.20"))
    }

    @Test
    fun pairAgainTargetCarriesReplaceIdAndDefaults() {
        assertEquals(
            PairingTarget("Lounge", "192.168.1.10", 7000, replaceId = "aa"),
            PairingTarget.pairAgain("192.168.1.10", "Lounge", 7000, "aa"),
        )
        assertEquals(
            PairingTarget("192.168.1.10", "192.168.1.10", 6466, replaceId = null),
            PairingTarget.pairAgain("192.168.1.10", null, null, null),
        )
    }

    @Test
    fun pairAgainSameTvKeepsDisplayNameAndServiceName() {
        val target = PairingTarget.pairAgain(lounge.host, lounge.name, lounge.port, lounge.id)
        assertEquals(PairingResult(lounge, removeId = null), pairingResult("aa", target, listOf(lounge, bedroom)))
    }

    @Test
    fun pairAgainAfterFactoryResetReplacesOldEntryKeepingItsNames() {
        val target = PairingTarget.pairAgain(lounge.host, lounge.name, lounge.port, lounge.id)
        assertEquals(
            PairingResult(lounge.copy(id = "new"), removeId = "aa"),
            pairingResult("new", target, listOf(lounge, bedroom)),
        )
    }

    @Test
    fun differentTvPickedAfterFailedPairAgainRemovesNothing() {
        // "Pair again" for aa failed, the screen fell back to discovery and the user chose another TV.
        val target = PairingTarget.discovered(DiscoveredTv("Kitchen TV", "192.168.1.30", 6466))
        assertEquals(
            PairingResult(PairedTv("cc", "Kitchen TV", "192.168.1.30", 6466, serviceName = "Kitchen TV"), removeId = null),
            pairingResult("cc", target, listOf(lounge, bedroom)),
        )
    }

    @Test
    fun manualTvAfterFailedPairAgainRemovesNothing() {
        val target = PairingTarget.manual("192.168.1.30")
        assertEquals(
            PairingResult(PairedTv("cc", "192.168.1.30", "192.168.1.30", 6466), removeId = null),
            pairingResult("cc", target, listOf(lounge, bedroom)),
        )
    }

    @Test
    fun rePairingKnownTvFromDiscoveryKeepsUserNameAndRefreshesServiceName() {
        val target = PairingTarget.discovered(DiscoveredTv("Living Room TV 2", "192.168.1.40", 6466))
        assertEquals(
            PairingResult(
                lounge.copy(host = "192.168.1.40", serviceName = "Living Room TV 2"),
                removeId = null,
            ),
            pairingResult("aa", target, listOf(lounge, bedroom)),
        )
    }

    @Test
    fun rePairingKnownTvByIpKeepsNameAndServiceName() {
        val target = PairingTarget.manual("192.168.1.40")
        assertEquals(
            PairingResult(lounge.copy(host = "192.168.1.40"), removeId = null),
            pairingResult("aa", target, listOf(lounge, bedroom)),
        )
    }
}
