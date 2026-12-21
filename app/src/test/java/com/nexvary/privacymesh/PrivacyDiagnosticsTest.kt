package com.nexvary.privacymesh

import org.junit.Assert.*
import org.junit.Test

class PrivacyDiagnosticsTest {
    private fun snapshot(online: Boolean? = true, tor: TorState = TorState.STOPPED) =
        LocalObservation(online, tor, Finding.VERIFIED, Finding.UNKNOWN, Finding.UNKNOWN)

    @Test fun reportsContainOnlyAggregateAuditData() {
        val report = snapshot().report(35,listOf(Record(123456789,Event.CONTACT),Record(111222333,Event.CONTACT)))
        assertTrue(report.contains("CONTACT=2"))
        assertTrue(report.contains("DNS / IPv4 / IPv6 / WebRTC / route leakage: NOT TESTED"))
        assertFalse(report.contains("123456789"))
        assertFalse(report.contains("111222333"))
        assertFalse(report.contains("nx-"))
        assertFalse(report.contains("://"))
        assertTrue(report.contains("TOR_CIRCUIT=UNAVAILABLE"))
        assertTrue(report.contains("LAST_EXPORT_READBACK=UNKNOWN"))
    }

    @Test fun claimsRequireNetworkAndCircuit() {
        assertEquals(Finding.UNAVAILABLE,TorState.CIRCUIT.finding(false))
        assertEquals(Finding.UNKNOWN,TorState.CIRCUIT.finding(null))
        assertEquals(Finding.WARNING,TorState.STARTING.finding(true))
        assertEquals(Finding.FAILED,TorState.FAILED.finding(true))
        assertEquals(Finding.VERIFIED,TorState.CIRCUIT.finding(true))
        assertEquals(Finding.UNKNOWN,snapshot(null).connectivity)
    }

    @Test fun httpIsNeverAcceptedAsProtocolEvidence() {
        for (probe in Probe.entries) {
            val state = snapshot().copy(listeners=mapOf(4444 to probe))
            assertNotEquals(Finding.VERIFIED,state.gateway(4444))
            assertEquals(Finding.NOT_TESTED,state.gateway(8888))
        }
    }

    @Test fun staleResultsCannotSurviveRouteChangeOrExpiry() {
        val history = ProbeHistory()
        val ticket = history.invalidate()
        val readings = mapOf(4444 to Probe.HTTP)
        assertTrue(history.record(ticket,100,readings))
        assertEquals(readings,history.current(30_099))
        assertTrue(history.current(30_100).isEmpty())
        val second = history.invalidate()
        assertFalse(history.record(ticket,30_101,readings))
        assertTrue(history.record(second,30_102,readings))
        history.invalidate()
        assertTrue(history.current(30_103).isEmpty())
    }
}
