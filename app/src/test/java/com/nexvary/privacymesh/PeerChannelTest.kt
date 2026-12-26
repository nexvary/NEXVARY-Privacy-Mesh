package com.nexvary.privacymesh

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.nio.file.Files
import java.security.KeyStore
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import org.junit.Assert.*
import org.junit.Test

/** Two ephemeral EC identities on JVM loopback only. No Android or physical-device coverage. */
class PeerChannelTest {
    private class Identity(val key: PrivateKey, val cert: X509Certificate) {
        val pin = PeerChannel.fingerprint(cert)
        fun trusting(peer: Identity) = PeerChannel.context(key,cert,peer.pin)
    }

    companion object {
        private val loopback = InetAddress.getByAddress(byteArrayOf(127,0,0,1))
        private val alice by lazy { identity("Alice") }
        private val bob by lazy { identity("Bob") }

        private fun identity(name: String): Identity {
            val directory = Files.createTempDirectory("mesh-loopback")
            val file = directory.resolve("peer.p12")
            val pass = UUID.randomUUID().toString().toCharArray()
            try {
                val process = ProcessBuilder(
                    requireNotNull(System.getProperty("java.home")) + "/bin/keytool","-genkeypair","-keyalg","EC",
                    "-groupname","secp256r1","-alias","peer","-dname","CN=$name","-validity","1",
                    "-keystore",file.toString(),"-storetype","PKCS12","-storepass:env","MESH_TEST_PASS"
                ).apply { environment()["MESH_TEST_PASS"] = String(pass) }.start()
                if (!process.waitFor(20,TimeUnit.SECONDS)) {
                    process.destroyForcibly()
                    error("keytool timed out")
                }
                check(process.exitValue() == 0)
                val store = KeyStore.getInstance("PKCS12")
                Files.newInputStream(file).use { store.load(it,pass) }
                return Identity(store.getKey("peer",pass) as PrivateKey,store.getCertificate("peer") as X509Certificate)
            } finally {
                pass.fill('\u0000')
                Files.deleteIfExists(file)
                Files.deleteIfExists(directory)
            }
        }
    }

    private class Progress : (Int) -> Unit {
        var last = -1
        override fun invoke(value: Int) {
            assertTrue(value in 0..100 && value >= last)
            last = value
        }
    }

    /** Failures are captured separately so one broken endpoint cannot masquerade as two rejections. */
    private fun exchange(
        sender: SSLContext, receiver: SSLContext, name: String, bytes: ByteArray,
        approve: Boolean = true, expectOffer: Boolean = true
    ) {
        val upload = Progress()
        val download = Progress()
        var offers = 0
        var stores = 0
        val listener = receiver.serverSocketFactory.createServerSocket(0,1,loopback) as SSLServerSocket
        listener.use {
            listener.needClientAuth = true
            listener.soTimeout = 8000
            val receiving = FutureTask<Result<Unit>> {
                (listener.accept() as SSLSocket).use { socket ->
                    socket.soTimeout = 8000
                    socket.tcpNoDelay = true
                    runCatching {
                        PeerChannel.receive(socket, { offered, size ->
                            assertEquals(name,offered)
                            assertEquals(bytes.size,size)
                            offers++
                            approve
                        }, download) { stored, payload ->
                            assertTrue(approve && expectOffer)
                            assertEquals(1,offers)
                            assertEquals(name,stored)
                            assertArrayEquals(bytes,payload)
                            stores++
                        }
                    }
                }
            }
            thread(isDaemon=true,name="mesh-loopback-peer") { receiving.run() }
            val sent = (sender.socketFactory.createSocket() as SSLSocket).use { socket ->
                socket.soTimeout = 8000
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(loopback,listener.localPort),3000)
                runCatching { PeerChannel.send(socket,name,bytes.copyOf(),upload) }
            }
            val received = receiving.get(10,TimeUnit.SECONDS)
            if (approve && expectOffer) {
                sent.getOrThrow()
                received.getOrThrow()
                assertEquals(100,upload.last)
                assertEquals(100,download.last)
                assertEquals(1,stores)
            } else {
                for (failure in listOf(sent.exceptionOrNull(),received.exceptionOrNull())) {
                    assertTrue("Expected explicit failure",failure is Exception && failure !is SocketTimeoutException)
                }
                assertEquals(0,stores)
            }
            assertEquals(if (expectOffer) 1 else 0,offers)
        }
    }

    @Test fun hundredMessagesPerCategoryEachWay() {
        assertNotEquals(alice.pin,bob.pin)
        val a = alice.trusting(bob)
        val b = bob.trusting(alice)
        val examples = listOf("مرحبا بالعالم","Hello","نص Mesh ١٢٣","🌿 café 東京\nسطر ثانٍ")
        repeat(400) { n ->
            val text = examples[n % examples.size]
            exchange(a,b,"","$n $text".toByteArray())
            exchange(b,a,"","$n $text".toByteArray())
        }
    }

    @Test fun binaryTransfersBothWaysThroughOneMiB() {
        val a = alice.trusting(bob)
        val b = bob.trusting(alice)
        for (size in listOf(1024,10240,16383,16384,16385,65536,102400,524288,1048576)) {
            val bytes = ByteArray(size) { (it % 251).toByte() }
            exchange(a,b,"a-$size.bin",bytes)
            exchange(b,a,"تجربة-$size.bin",bytes.reversedArray())
        }
    }

    @Test fun simultaneousLongMessages() {
        val a = alice.trusting(bob)
        val b = bob.trusting(alice)
        val body = "حوار 🌿 ".repeat(900).toByteArray()
        val concurrent = FutureTask { exchange(a,b,"",body) }
        thread(isDaemon=true) { concurrent.run() }
        exchange(b,a,"",body)
        concurrent.get(15,TimeUnit.SECONDS)
    }

    @Test fun refusedOffersNeverStored() {
        for (name in listOf("","sample.bin")) {
            exchange(alice.trusting(bob),bob.trusting(alice),name,"اختبار".toByteArray(),approve=false)
        }
    }

    @Test fun oversizedPayloadRejectedBeforeConsent() {
        exchange(alice.trusting(bob),bob.trusting(alice),"too-large.bin",ByteArray(1048577),expectOffer=false)
        exchange(alice.trusting(bob),bob.trusting(alice),"",ByteArray(32769),expectOffer=false)
    }

    @Test fun rejectsInvalidAndSelfPinsBeforeListening() {
        for (pin in listOf("", "0".repeat(63), "X".repeat(64), alice.pin.lowercase())) {
            assertThrows(IllegalArgumentException::class.java) {
                PeerChannel.context(alice.key,alice.cert,pin)
            }
        }
    }

    @Test fun lowerCaseFingerprintStillRequiresTheSameCertificate() {
        val sender = PeerChannel.context(alice.key,alice.cert,bob.pin.lowercase())
        exchange(sender,bob.trusting(alice),"","بيانات تجريبية".toByteArray())
    }

    @Test fun wrongPinAtEitherEndpointFailsBeforeConsent() {
        val bytes = "synthetic".toByteArray()
        exchange(PeerChannel.context(alice.key,alice.cert,"0".repeat(64)),bob.trusting(alice),"",bytes,expectOffer=false)
        exchange(alice.trusting(bob),PeerChannel.context(bob.key,bob.cert,"0".repeat(64)),"",bytes,expectOffer=false)
    }

    @Test fun pathsAreNotBasenames() {
        val a = alice.trusting(bob)
        val b = bob.trusting(alice)
        for (name in listOf("../outside.bin","..\\outside.bin","/tmp/test.bin")) {
            exchange(a,b,name,byteArrayOf(1),expectOffer=false)
        }
    }
}
