package com.nexvary.privacymesh

import org.junit.Assert.*
import org.junit.Test
import java.net.*
import kotlin.concurrent.thread

class ProbeTest {
    private fun simulate(line: String?, port: Int): Probe {
        ServerSocket(port,1,InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 3500
            val peer = thread {
                server.accept().use {
                    it.soTimeout = 2000
                    it.getInputStream().bufferedReader().readLine()
                    if (line == null) Thread.sleep(1800) else it.getOutputStream().write(line.toByteArray())
                }
            }
            val result = probe(port)
            peer.join()
            return result
        }
    }
    @Test fun wrongService() { assertEquals(Probe.UNKNOWN, simulate("not a proxy!\r\n",4444)) }
    @Test fun slowService() { assertEquals(Probe.TIMEOUT, simulate(null,8888)) }
    @Test fun httpOnly() { assertEquals(Probe.HTTP, simulate("HTTP/1.1 404 Not Found\r\n",43110)) }
    @Test fun closedPort() {
        ServerSocket(4444,1,InetAddress.getByName("127.0.0.1")).close()
        assertEquals(Probe.ABSENT, probe(4444))
    }
}
