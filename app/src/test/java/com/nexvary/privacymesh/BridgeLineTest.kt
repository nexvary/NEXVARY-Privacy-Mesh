package com.nexvary.privacymesh

import org.junit.Assert.*
import org.junit.Test

class BridgeLineTest {
    @Test fun valid() {
        val fp = "A".repeat(40)
        assertEquals("192.0.2.1:443 $fp",bridgeLine("Bridge 192.0.2.1:443  $fp"))
    }
    @Test fun rejects() {
        for (line in listOf("127.0.0.1:1","1.2.3.4:65536","256.1.1.1:80","obfs4 1.2.3.4:80",
            "1.2.3.4:80\nUseBridges 0","1.2.3.4:80 bad","1.2.3.4:0")) assertNull(bridgeLine(line))
    }
}
