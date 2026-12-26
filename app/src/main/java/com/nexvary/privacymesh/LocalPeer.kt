package com.nexvary.privacymesh

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.Closeable
import java.net.*
import java.security.*
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.CompletableFuture
import javax.net.ssl.*

/** Single foreground operation, bound to a private IPv4 Wi-Fi interface. */
internal class LocalPeer(private val cm: ConnectivityManager, private val nsd: NsdManager) : Closeable {
    private val network = requireNotNull(cm.activeNetwork)
    private val link = requireNotNull(cm.getLinkProperties(network)).linkAddresses.first {
        it.address is Inet4Address && it.address.isSiteLocalAddress
    }
    val address = link.address
    private val open = mutableListOf<Closeable>()
    @Volatile private var closed = false
    val decision = CompletableFuture<Boolean>()
    // Keystore authorizations cannot be changed on an existing key. Retain v1
    // for rollback. A new installation certificate requires a fresh comparison.
    private val alias = "mesh-local-peer-v2"
    private val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val hasLegacyIdentity = store.containsAlias("mesh-local-peer-v1")
    init {
        check(cm.getNetworkCapabilities(network)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true)
        synchronized(LocalPeer::class.java) {
            if (!store.containsAlias(alias)) {
                val generator = KeyPairGenerator.getInstance("EC","AndroidKeyStore")
                generator.initialize(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY)
                    // Android TLS hashes the handshake before calling the EC signer.
                    // Authorize prehashed input only on this dedicated TLS key.
                    .setDigests(KeyProperties.DIGEST_NONE, KeyProperties.DIGEST_SHA256)
                    .setAlgorithmParameterSpec(java.security.spec.ECGenParameterSpec("secp256r1")).build())
                generator.generateKeyPair()
            }
        }
    }
    private val cert = store.getCertificate(alias) as X509Certificate
    val print = PeerChannel.fingerprint(cert)
    private fun tls(pin: String) = PeerChannel.context(store.getKey(alias,null) as PrivateKey,cert,pin)
    @Synchronized private fun <T: Closeable> track(item: T): T {
        if (closed) { item.close(); error("Cancelled") }
        open.add(item)
        return item
    }
    @Synchronized override fun close() {
        closed = true
        decision.complete(false)
        open.forEach { runCatching { it.close() } }
        open.clear()
    }
    private fun local(other: InetAddress): Boolean {
        if (other !is Inet4Address || !other.isSiteLocalAddress || other == address) return false
        return (0 until link.prefixLength).all { bit ->
            val mask = 128 shr (bit%8)
            ((address.address[bit/8].toInt() xor other.address[bit/8].toInt()) and mask) == 0
        }
    }
    private fun secure(socket: SSLSocket): SSLSocket {
        check(local(socket.inetAddress) && network == cm.activeNetwork && !closed)
        socket.soTimeout = 15000
        socket.enabledProtocols = socket.supportedProtocols.filter { it == "TLSv1.3" || it == "TLSv1.2" }.toTypedArray()
        socket.startHandshake()
        socket.soTimeout = 65000
        return socket
    }
    fun connect(ip: String, port: Int, pin: String): SSLSocket {
        val parts = ip.split('.')
        require(parts.size == 4 && parts.all { it.length in 1..3 && it.toInt() in 0..255 && it.toInt().toString() == it })
        val remote = InetAddress.getByAddress(parts.map { it.toInt().toByte() }.toByteArray())
        require(port in 1024..65535 && local(remote))
        val socket = track(tls(pin).socketFactory.createSocket() as SSLSocket)
        network.bindSocket(socket)
        socket.bind(InetSocketAddress(address,0))
        socket.connect(InetSocketAddress(remote,port),5000)
        return secure(socket)
    }
    fun listen(pin: String, ready: (Int)->Unit): SSLSocket {
        val server = track(tls(pin).serverSocketFactory.createServerSocket(0,1,address) as SSLServerSocket)
        server.needClientAuth = true
        server.soTimeout = 90000
        ready(server.localPort)
        val registration = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {}
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) {}
        }
        runCatching {
            nsd.registerService(NsdServiceInfo().apply {
                serviceType = TYPE
                serviceName = "Mesh-" + UUID.randomUUID().toString().take(8)
                port = server.localPort
            },NsdManager.PROTOCOL_DNS_SD,registration)
            track(Closeable { nsd.unregisterService(registration) })
        }
        val socket = track(server.accept() as SSLSocket)
        server.close()
        return secure(socket)
    }
    @Suppress("DEPRECATION")
    fun discover(found: (String,Int)->Unit, failed: ()->Unit) {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) {}
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) { failed() }
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
            override fun onServiceLost(info: NsdServiceInfo) {}
            private var resolving = false
            override fun onServiceFound(info: NsdServiceInfo) {
                if (closed || resolving || !info.serviceName.startsWith("Mesh-")) return
                resolving = true
                runCatching {
                    nsd.resolveService(info,object : NsdManager.ResolveListener {
                        override fun onResolveFailed(service: NsdServiceInfo,code: Int) { failed() }
                        override fun onServiceResolved(service: NsdServiceInfo) {
                            val host = service.host
                            if (!closed && host != null && local(host)) found(requireNotNull(host.hostAddress),service.port)
                            else failed()
                        }
                    })
                }.onFailure { failed() }
            }
        }
        nsd.discoverServices(TYPE,NsdManager.PROTOCOL_DNS_SD,listener)
        track(Closeable { nsd.stopServiceDiscovery(listener) })
    }
    companion object { private const val TYPE = "_nxmesh._tcp." }
}
