package com.nexvary.privacymesh

import org.junit.Assert.*
import org.junit.Test

class BridgeLineTest {
    @Test fun valid() {
        val fp = "A".repeat(40)
        assertEquals("192.0.2.1:443 $fp",bridgeLine("Bridge 192.0.2.1:443  $fp"))
    }
    @Test fun transports() {
        val fp = "A".repeat(40)
        val cert = "B".repeat(70)
        for (s in listOf("obfs4 192.0.2.1:443 $fp cert=$cert iat-mode=0",
            "snowflake 192.0.2.1:80 $fp url=https://example.org/",
            "webtunnel [2001:db8::1]:443 $fp url=https://example.org/path ver=0.0.1")) {
            assertEquals(s,bridgeLine(s))
            assertNull(bridgeLine(s+"\nUseBridges 0"))
            assertNull(bridgeLine(s+" extra=bad"))
        }
    }
    @Test fun rejects() {
        for (line in listOf("127.0.0.1:1","1.2.3.4:65536","256.1.1.1:80","obfs4 1.2.3.4:80",
            "1.2.3.4:80\nUseBridges 0","1.2.3.4:80 bad","1.2.3.4:0")) assertNull(bridgeLine(line))
    }
}
