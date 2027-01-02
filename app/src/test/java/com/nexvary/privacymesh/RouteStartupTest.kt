package com.nexvary.privacymesh

import org.junit.Assert.*
import org.junit.Test

class RouteStartupTest {
    @Test fun progressIsBoundedAndNeverContainsLogText() {
        assertEquals(45, bootstrapProgress("NOTICE BOOTSTRAP PROGRESS=45 TAG=foo"))
        assertEquals(100, bootstrapProgress("PROGRESS=100"))
        for (bad in listOf(null,"PROGRESS=-1","PROGRESS=101","XPROGRESS=12","PROGRESS=4x")) {
            assertNull(bootstrapProgress(bad))
        }
    }

    @Test fun onlyFreshEstablishedLoopbackRoutesCanBeUsed() {
        val circuit = Circuit(0)
        circuit.update(1,false,"127.0.0.1:8118")
        assertNull(circuit.port(1))
        for (bad in listOf("192.0.2.1:8118","127.0.0.1:0","127.0.0.1:65536","127.0.0.1:80 127.0.0.1:81")) {
            circuit.update(2,true,bad)
            assertNull(circuit.port(2))
        }
        circuit.update(3,true,"  \"127.0.0.1:8118\"\n")
        assertEquals(8118,circuit.port(3))
        assertNull(circuit.port(3 + Circuit.FRESH_MS))
    }

    @Test fun bootstrapExtensionRequiresForwardProgressAndHasAHardLimit() {
        val c = Circuit(0)
        c.observeProgress(110_000, 20)
        assertFalse(c.expired(120_000))
        c.observeProgress(160_000, 20)
        c.observeProgress(165_000, 10)
        c.observeProgress(169_000, 101)
        assertTrue(c.expired(170_000))
        c.observeProgress(170_000, 30)
        assertTrue(c.expired(170_001))
        val slow = Circuit(0)
        for (i in 1..5) slow.observeProgress(60_000L + i * 45_000L, i * 15)
        assertFalse(slow.expired(299_999))
        assertTrue(slow.expired(300_000))
    }

    @Test fun bootstrapCannotExtendEstablishedRouteFreshness() {
        val c = Circuit(0)
        c.update(100_000, true, "127.0.0.1:8118")
        c.observeProgress(102_000, 95)
        assertTrue(c.expired(103_000))
    }
}
