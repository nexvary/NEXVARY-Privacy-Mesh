package com.nexvary.privacymesh

import org.junit.Assert.*
import org.junit.Test

class CircuitTest {
    @Test fun onlyBoundLoopbackAndEstablishedCircuitAreAccepted() {
        val circuit = Circuit(10)
        for (listener in listOf(null,"", "localhost:4444", "127.0.0.1:0","127.0.0.1:65536",
            "192.0.2.1:8118","127.0.0.1:8810 127.0.0.1:8811")) {
            circuit.update(12,true,listener)
            assertNull(circuit.port(12))
        }
        assertFalse(circuit.update(13,false,"127.0.0.1:8118"))
        assertTrue(circuit.update(14,true,"\"127.0.0.1:8118\""))
        assertEquals(8118,circuit.port(15))
    }

    @Test fun stopAndServiceLossInvalidateOldSample() {
        val circuit = Circuit(0)
        assertTrue(circuit.update(1,true,"127.0.0.1:8118"))
        assertFalse(circuit.update(2,true,"127.0.0.1:8118"))
        assertTrue(circuit.update(3,true,"127.0.0.1:8119"))
        assertTrue(circuit.update(4,false,null))
        assertNull(circuit.port(4))
        assertNull(Circuit(5).port(5))
    }

    @Test fun timeoutsAndStaleSamplesFailClosed() {
        val circuit = Circuit(0)
        assertFalse(circuit.expired(Circuit.START_MS-1))
        assertTrue(circuit.expired(Circuit.START_MS))
        val live = Circuit(0)
        live.update(1,true,"127.0.0.1:8118")
        assertTrue(live.expired(1+Circuit.FRESH_MS))
        assertNull(live.port(1+Circuit.FRESH_MS))
    }
}
