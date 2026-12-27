package com.nexvary.privacymesh

import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.net.*
import java.nio.file.Files
import java.security.KeyStore
import java.util.*
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.SocketFactory
import javax.net.ssl.*
import kotlin.concurrent.thread

/**
 * JVM-only, local CONNECT listener and HTTPS origin in a single process.
 * No forwarding, external resolver, deterministic key or permanent certificate.
 */
class ControlledTransportTest {
    private val target = Policy.classify("https://$HOST/test")!!
    private val contacts = Collections.synchronizedList(mutableListOf<InetSocketAddress>())
    private val sender = Transport(OkHttpClient.Builder()
        .sslSocketFactory(keys.client.socketFactory,keys.trust)
        .socketFactory(Observer(contacts))
        .build())

    /** Independently observe and reject any attempt to open a non-loopback TCP socket. */
    private class Observer(private val contacts: MutableList<InetSocketAddress>, private val stalls: Int = 0) : SocketFactory() {
        override fun createSocket() = object : Socket() {
            override fun connect(endpoint: SocketAddress, timeout: Int) {
                val addr = endpoint as InetSocketAddress
                contacts += addr
                check(addr.address == local)
                if (contacts.size <= stalls) throw SocketTimeoutException("synthetic CONNECT stall")
                super.connect(endpoint,timeout)
            }
        }
        override fun createSocket(h: String,p: Int): Socket = error("Unexpected hostname socket")
        override fun createSocket(h: String,p: Int,a: InetAddress,q: Int): Socket = error("Unexpected hostname socket")
        override fun createSocket(h: InetAddress,p: Int): Socket = error("Unexpected address socket")
        override fun createSocket(h: InetAddress,p: Int,a: InetAddress,q: Int): Socket = error("Unexpected address socket")
    }

    @Test fun stalledTorGetReopensOnlyTheSameProxyBeforeSending() {
        val transport = Transport(OkHttpClient.Builder()
            .sslSocketFactory(keys.client.socketFactory,keys.trust)
            .socketFactory(Observer(contacts,1)).build())
        Peer().use { peer ->
            assertEquals("synthetic",transport.run(target,peer.port,null,false) { true })
            assertEquals(List(2) { InetSocketAddress(local,peer.port) },contacts)
        }
    }

    @Test fun stalledTorTunnelStopsAfterTwoAttemptsAndNeverRetriesPostOrLostSession() {
        val transport = Transport(OkHttpClient.Builder().socketFactory(Observer(contacts,3)).build())
        for ((body, limit) in listOf(null to 2, byteArrayOf(1) to 1, null to 1)) {
            contacts.clear()
            try {
                transport.run(target,9150,body,false) { limit == 2 || contacts.isEmpty() }
                fail("unexpected success")
            } catch (_: SocketTimeoutException) {
                assertEquals(List(limit) { InetSocketAddress(local,9150) },contacts)
            }
        }
    }

    private data class Seen(val tunnel: String, val headers: String, val bytes: ByteArray)
    private class Peer(
        private val status: String = "200 OK",
        private val body: String = "synthetic",
        private val headers: String = "",
        private val waitForClient: Boolean = false,
        port: Int = 0
    ) : java.io.Closeable {
        private val listener = ServerSocket(port,2,local).apply { soTimeout = 6000 }
        val port = listener.localPort
        val observed = CompletableFuture<Seen>()
        private val server = thread(isDaemon=true,name="mesh-test-origin") {
            try {
                listener.accept().use { socket ->
                    socket.soTimeout = 5000
                    val tunnel = readHeaders(socket.getInputStream())
                    check(tunnel.startsWith("CONNECT ") && tunnel.substringBefore(' ').length == 7)
                    socket.getOutputStream().write("HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray())
                    val tls = keys.server.socketFactory.createSocket(socket,"127.0.0.1",port,false) as SSLSocket
                    tls.use {
                        it.useClientMode = false
                        it.soTimeout = 5000
                        it.startHandshake()
                        val stream = it.inputStream
                        val head = readHeaders(stream)
                        val length = Regex("(?i)Content-Length: ([0-9]+)").find(head)?.groupValues?.get(1)?.toInt() ?: 0
                        check(length in 0..1048576)
                        val bytes = ByteArray(length)
                        java.io.DataInputStream(stream).readFully(bytes)
                        observed.complete(Seen(tunnel,head,bytes))
                        if (waitForClient) stream.read() else {
                            val out = it.outputStream
                            val reply = "HTTP/1.1 $status\r\nConnection: close\r\n$headers" +
                                "Content-Type: text/plain\r\nContent-Length: ${body.toByteArray().size}\r\n\r\n"
                            out.write(reply.toByteArray())
                            out.write(body.toByteArray())
                            out.flush()
                        }
                    }
                }
            } catch (failure: Throwable) {
                observed.completeExceptionally(failure)
            }
        }
        override fun close() {
            listener.close()
            server.join(6500)
            check(!server.isAlive)
        }
        private fun readHeaders(input: InputStream): String {
            val bytes = ByteArrayOutputStream()
            while (bytes.size() < 8192) {
                val b = input.read()
                if (b < 0) throw EOFException()
                bytes.write(b)
                if (b == 10 && bytes.toString("US-ASCII").endsWith("\r\n\r\n")) return bytes.toString("US-ASCII")
            }
            error("Header limit")
        }
    }

    @Test fun routedTextAndBinaryPostAreDeliveredOnce() {
        for (file in listOf(false,true)) {
            val bytes = if (file) ByteArray(102401){ (it%251).toByte() } else "اختبار مختبري".toByteArray()
            Peer().use {
                assertEquals("200",sender.run(target,it.port,bytes,file) { true })
                val seen = it.observed.get(3,TimeUnit.SECONDS)
                assertTrue(seen.tunnel.startsWith("CONNECT $HOST:443 HTTP/1.1\r\n"))
                assertFalse(seen.tunnel.contains("POST"))
                assertTrue(seen.headers.startsWith("POST /test HTTP/1.1"))
                assertTrue(seen.headers.contains(if (file) "application/octet-stream" else "text/plain"))
                assertArrayEquals(bytes,seen.bytes)
            }
        }
        assertEquals(2,contacts.size)
    }

    @Test fun doesNotRetainCookiesOrCacheContent() {
        val ports = mutableListOf<Int>()
        for (response in listOf("alpha","beta")) {
            Peer(body=response,headers="Set-Cookie: mesh=canary; Secure\r\nCache-Control: max-age=3600\r\n").use {
                ports += it.port
                assertEquals(response,sender.run(target,it.port,null,false) { true })
                val seen = it.observed.get(3,TimeUnit.SECONDS)
                assertFalse(seen.headers.contains("Cookie:",true))
                assertTrue(seen.headers.contains("Cache-Control: no-store",true))
                assertFalse(seen.headers.contains("Authorization:",true))
            }
        }
        assertEquals(ports,contacts.map { it.port })
    }

    @Test fun rejectsSelfSignedOriginWithDefaultTrust() {
        Peer().use { peer ->
            assertThrows(SSLException::class.java) {
                Transport().run(target,peer.port,null,false) { true }
            }
        }
    }

    @Test fun refusesWrongHostEvenWithLabTrust() {
        Peer().use { peer ->
            val wrong = Policy.classify("https://" + "a".repeat(55) + "d.onion/")!!
            assertThrows(SSLPeerUnverifiedException::class.java) {
                sender.run(wrong,peer.port,null,false) { true }
            }
        }
    }

    @Test fun redirectAndRetryResponsesNeverTriggerSecondPost() {
        for (status in listOf("307 Temporary Redirect","503 Service Unavailable")) {
            Peer(status,headers="Location: https://example.invalid/\r\nRetry-After: 0\r\n").use { peer ->
                assertThrows(ResponseRejected::class.java) {
                    sender.run(target,peer.port,"one".toByteArray(),false) { true }
                }
                assertArrayEquals("one".toByteArray(),peer.observed.get(3,TimeUnit.SECONDS).bytes)
            }
        }
        assertEquals(2,contacts.size)
    }

    @Test fun interruptionAndConcurrentRequestFailClosed() {
        Peer(waitForClient=true).use { peer ->
            val future = CompletableFuture.runAsync { sender.run(target,peer.port,null,false) { true } }
            peer.observed.get(4,TimeUnit.SECONDS)
            try {
                assertThrows(IllegalStateException::class.java) {
                    sender.run(target,peer.port,null,false) { true }
                }
            } finally { sender.cancel() }
            val error = assertThrows(ExecutionException::class.java) { future.get(3,TimeUnit.SECONDS) }
            assertTrue(error.cause is IOException)
            assertEquals(1,contacts.size)
        }
    }

    @Test fun lossBeforeUploadDoesNotDeliverPayload() {
        Peer().use { peer ->
            val first = AtomicBoolean(true)
            assertThrows(IOException::class.java) {
                sender.run(target,peer.port,"canary".toByteArray(),false) { first.getAndSet(false) }
            }
            assertThrows(ExecutionException::class.java) { peer.observed.get(3,TimeUnit.SECONDS) }
        }
        assertEquals(1,contacts.size)
    }

    @Test fun rejectsOversizeReaderContentAndInvalidPayload() {
        Peer(body="x".repeat(65537)).use { peer ->
            assertThrows(IllegalArgumentException::class.java) {
                sender.run(target,peer.port,ByteArray(1048577),true) { true }
            }
            assertTrue(contacts.isEmpty())
            assertThrows(ResponseRejected::class.java) {
                sender.run(target,peer.port,null,false) { true }
            }
        }
    }

    @Test fun localI2pUsesFixedProxyAndNoDirectRetry() {
        val i2p = Policy.classify("https://" + "a".repeat(52) + ".b32.i2p/")!!
        Peer(port=4444).use {
            assertEquals("synthetic",sender.run(i2p,null,null,false) { true })
            assertTrue(it.observed.get(3,TimeUnit.SECONDS).tunnel.startsWith("CONNECT ${i2p.uri.host}:443 "))
        }
        assertThrows(IOException::class.java) { sender.run(i2p,null,null,false) { true } }
        assertEquals(listOf(4444,4444),contacts.map { it.port })
    }

    companion object {
        private const val HOST = "aaaqeayeaudaocajbifqydiob4ibceqtcqkrmfyydenbwha5dyp3kead.onion"
        private val local = InetAddress.getByAddress(byteArrayOf(127,0,0,1))
        private data class LabKeys(val server: SSLContext, val client: SSLContext, val trust: X509TrustManager)
        private val keys: LabKeys by lazy {
            val directory = Files.createTempDirectory("mesh-tls")
            val file = directory.resolve("test.p12")
            val pass = UUID.randomUUID().toString().toCharArray()
            try {
                val i2p = "a".repeat(52) + ".b32.i2p"
                val process = ProcessBuilder(
                    requireNotNull(System.getProperty("java.home")) + "/bin/keytool", "-genkeypair", "-keyalg","EC",
                    "-groupname","secp256r1","-alias","local","-dname","CN=Test",
                    "-ext","SAN=DNS:$HOST,DNS:$i2p","-validity","1",
                    "-keystore",file.toString(),"-storetype","PKCS12","-storepass:env","MESH_LAB_CERT"
                ).apply { environment()["MESH_LAB_CERT"] = String(pass) }.start()
                if (!process.waitFor(20,TimeUnit.SECONDS)) { process.destroyForcibly(); error("keytool timed out") }
                check(process.exitValue() == 0)
                val store = KeyStore.getInstance("PKCS12")
                Files.newInputStream(file).use { store.load(it,pass) }
                val credentials = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
                credentials.init(store,pass)
                val anchors = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                anchors.init(store)
                val trust = anchors.trustManagers.filterIsInstance<X509TrustManager>().single()
                val server = SSLContext.getInstance("TLS").apply { init(credentials.keyManagers,null,null) }
                val client = SSLContext.getInstance("TLS").apply { init(null,arrayOf(trust),null) }
                LabKeys(server,client,trust)
            } finally {
                pass.fill('\u0000')
                Files.deleteIfExists(file)
                Files.deleteIfExists(directory)
            }
        }
    }
}
