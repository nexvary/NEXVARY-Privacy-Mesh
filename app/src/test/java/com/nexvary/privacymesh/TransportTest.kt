package com.nexvary.privacymesh

import org.junit.Assert.*
import org.junit.Test
import java.net.*
import kotlin.concurrent.thread

class TransportTest {
    @Test fun fixedProxy() {
        val client = Transport().client(4444)
        assertEquals(Proxy.Type.HTTP,client.proxy?.type())
        assertFalse(client.followRedirects || client.followSslRedirects || client.retryOnConnectionFailure)
        assertThrows(UnknownHostException::class.java) { client.dns.lookup("example.org") }
        assertThrows(IllegalArgumentException::class.java) { Transport().client(-1) }
    }
    @Test fun wrongProxy() {
        val host = "a".repeat(55) + "d.onion"
        val target = Policy.classify("https://$host/")!!
        ServerSocket(0,1,InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 3000
            var first = ""
            val peer = thread {
                server.accept().use {
                    it.soTimeout = 2000
                    first = it.getInputStream().bufferedReader().readLine()
                    it.getOutputStream().write("HTTP/1.1 302 Found\r\nLocation: https://example.org/\r\nContent-Length: 0\r\n\r\n".toByteArray())
                }
            }
            assertThrows(java.io.IOException::class.java) {
                Transport().run(target,server.localPort,null,false) { true }
            }
            peer.join()
            assertEquals("CONNECT $host:443 HTTP/1.1",first)
        }
    }
    @Test fun lostRoute() {
        val target = Policy.classify("https://" + "a".repeat(55) + "d.onion/")!!
        assertThrows(IllegalArgumentException::class.java) { Transport().run(target,null,null,false) { true } }
        assertThrows(IllegalStateException::class.java) { Transport().run(target,8118,null,false) { false } }
    }
}
