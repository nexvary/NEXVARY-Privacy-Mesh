package com.nexvary.privacymesh

import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class PeerOfferTest {
    @Test fun newerPortWinsRegardlessOfCacheOrder() {
        val stale = Offer("10.0.2.16", 3040, 90)
        val live = Offer("10.0.2.16", 4100, 95)
        assertSame(live, preferredOffer(listOf(stale, live)))
        assertSame(live, preferredOffer(listOf(live, stale)))
    }

    @Test fun differentHostCannotOverrideFirstHostUsingTimestamp() {
        val first = Offer("10.0.2.17", 4500, 0)
        val other = Offer("10.0.2.18", 4501, 9999999999L)
        assertSame(first, preferredOffer(listOf(first, other)))
    }

    @Test fun noCandidateAndLegacyAdvertisements() {
        assertNull(preferredOffer(emptyList()))
        val first = Offer("10.0.2.17", 3030, 0)
        assertSame(first, preferredOffer(listOf(first, Offer(first.ip, 3031, 0))))
    }
}
