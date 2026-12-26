package com.nexvary.privacymesh

import org.junit.Assert.*
import org.junit.Test

class PeerTrustTest {
    private val pin = "A".repeat(64)
    @Test fun revocationAndBlocking() {
        val known = PeerTrust().remember(pin)
        assertEquals(PeerTrust(),known.forget(pin))
        val blocked = known.block(pin)
        assertTrue(blocked.trusted.isEmpty())
        assertFalse(blocked.accepts(pin))
        assertThrows(IllegalArgumentException::class.java) { blocked.remember(pin) }
        assertTrue(blocked.forget(pin).accepts(pin))
        assertFalse(known.toString().contains(pin))
    }
    @Test fun restoreDropsTrustButPreservesBlocks() {
        val before = PeerTrust().remember(pin).block("B".repeat(64))
        val after = State(peers=before).restored(Snapshot(Backup.identity(),emptyList()))
        assertTrue(after.peers.trusted.isEmpty())
        assertEquals(before.blocked,after.peers.blocked)
    }
    @Test fun rejectAmbiguousOrOversizeLists() {
        assertThrows(IllegalArgumentException::class.java) { PeerTrust(setOf(pin),setOf(pin)) }
        assertThrows(IllegalArgumentException::class.java) { PeerTrust().remember("short") }
        assertThrows(IllegalArgumentException::class.java) { PeerTrust((0..32).map { it.toString().padStart(64,'0') }.toSet()) }
    }
}
