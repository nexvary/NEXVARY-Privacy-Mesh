package com.nexvary.privacymesh

import org.junit.Assert.*
import org.junit.Test

class PolicyTest {
    private val onion = "aaaqeayeaudaocajbifqydiob4ibceqtcqkrmfyydenbwha5dyp3kead.onion"
    private val i2p = "a".repeat(52) + ".b32.i2p"
    @Test fun boundedHosts() {
        assertEquals(Route.TOR, Policy.classify("https://$onion/a?q=b")?.route)
        assertEquals(Route.I2P, Policy.classify("https://$i2p/")?.route)
    }
    @Test fun invalidOrigins() {
        for (host in listOf("localhost","example.org","[::1]","127.0.0.1","$onion.evil","a.onion",
            "$onion.","user@$onion","$onion:443","$i2p@a.test","aaa.i2p","$i2p%00","$onion#x"))
            assertNull(host, Policy.classify("https://$host"))
    }
    @Test fun unsafePaths() {
        for (path in listOf("/../","/x/../p","/%2f","/a b","/\r\n","/\\evil","/é"))
            assertNull(Policy.classify("https://$onion$path"))
        assertNull(Policy.classify("http://$onion"))
    }
    @Test fun throttle() {
        var gate = Gate()
        repeat(5) { gate = gate.reject(100) }
        assertTrue(gate.locked(30099))
        assertEquals(gate, gate.reject(110))
        assertFalse(gate.locked(30100))
        repeat(3) { gate = gate.reject(gate.until) }
        assertEquals(210100L,gate.until)
        repeat(2) { gate = gate.reject(gate.until) }
        assertEquals(630100L,gate.until)
    }
    @Test fun purge() {
        val now = 900000000L
        assertEquals(listOf(Record(now,Event.OPENED)),retained(listOf(Record(1,Event.REQUEST),
            Record(now,Event.OPENED),Record(now+1,Event.FAILED)),now))
        assertEquals(1,retained(listOf(Record(1,Event.REQUEST)),now,30).size)
        assertEquals(100,retained(List(102){Record(now,Event.OPENED)},now).size)
    }
    @Test fun invalidVersionsAndRewrites() {
        for (bad in listOf("a".repeat(56) + ".onion", "b".repeat(52) + ".b32.i2p",
            "$onion//x","$onion/./", "$onion/path?key='value'", "$onion\\wrong",
            "$onion?u=\r\n","$onion:80", "user:secret@$onion")) {
            assertNull(bad, Policy.classify("https://$bad"))
        }
    }
}
