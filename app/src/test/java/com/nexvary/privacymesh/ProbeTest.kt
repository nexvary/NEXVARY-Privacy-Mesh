package com.nexvary.privacymesh

import org.junit.Assert.*
import org.junit.Test
import java.net.*
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class ProbeTest {
    private fun simulate(line: String?, port: Int): Probe {
        ServerSocket(0,1,InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 3500
            val peer = FutureTask {
                server.accept().use {
                    it.soTimeout = 2000
                    val request = it.getInputStream().bufferedReader()
                    assertEquals("HEAD / HTTP/1.0", request.readLine())
                    assertEquals("Host: 127.0.0.1:$port", request.readLine())
                    assertEquals("", request.readLine())
                    if (line == null) Thread.sleep(1800) else it.getOutputStream().write(line.toByteArray())
                }
            }
            thread(isDaemon = true) { peer.run() }
            val result = probe(port) { socket, target ->
                assertEquals(port, target.port)
                assertEquals(server.inetAddress, target.address)
                socket.connect(server.localSocketAddress, 1000)
            }
            peer.get(5, TimeUnit.SECONDS)
            return result
        }
    }
    @Test fun wrongService() { assertEquals(Probe.UNKNOWN, simulate("not a proxy!\r\n",4444)) }
    @Test fun slowService() { assertEquals(Probe.TIMEOUT, simulate(null,8888)) }
    @Test fun httpOnly() { assertEquals(Probe.HTTP, simulate("HTTP/1.1 404 Not Found\r\n",43110)) }
    @Test fun closedPort() {
        assertEquals(Probe.ABSENT, probe(4444) { _,_ -> throw ConnectException() })
    }

    @Test fun otherPortsRejectedBeforeConnecting() {
        for (port in listOf(0, 80, 443, 4445, 65535)) {
            assertThrows(IllegalArgumentException::class.java) {
                probe(port) { _,_ -> fail("Unexpected connection") }
            }
        }
    }
}
