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
}
