package com.nexvary.privacymesh

import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Principal
import java.security.PrivateKey
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Locale
import javax.net.ssl.*

/** TLS authenticates both ends against exact, independently supplied certificate fingerprints.
 * This framing carries one bounded offer and an application receipt. No automatic retry. */
internal object PeerChannel {
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
    fun fingerprint(cert: X509Certificate) = digest(cert.encoded).joinToString("") { "%02X".format(Locale.ROOT,it) }

    fun context(key: PrivateKey, certificate: X509Certificate, expected: String): SSLContext {
        require(expected.matches(Regex("[0-9a-fA-F]{64}")) && !expected.equals(fingerprint(certificate),true))
        val keys = object : X509KeyManager {
            override fun getClientAliases(type: String, issuers: Array<out Principal>?) =
                if (type == key.algorithm) arrayOf("peer") else null
            override fun getServerAliases(type: String, issuers: Array<out Principal>?) = getClientAliases(type,issuers)
            override fun chooseClientAlias(types: Array<out String>, issuers: Array<out Principal>?, socket: Socket?) =
                if (key.algorithm in types) "peer" else null
            override fun chooseServerAlias(type: String, issuers: Array<out Principal>?, socket: Socket?) =
                getServerAliases(type,issuers)?.first()
            override fun getPrivateKey(alias: String) = key.takeIf { alias == "peer" }
            override fun getCertificateChain(alias: String) = arrayOf(certificate).takeIf { alias == "peer" }
        }
        val trust = PinnedPeerTrust(expected)
        return SSLContext.getInstance("TLS").apply { init(arrayOf(keys),arrayOf(trust),null) }
    }

    // Peers exchange fingerprints, not CA certificates. Never fall back to public roots.
    // Only an exact, current installation leaf can enter the platform trust store.
    // Lint flags any custom manager. Both roles delegate to the platform below,
    // after verifying the out-of-band fingerprint. Covered by PeerChannelTest.
    @android.annotation.SuppressLint("CustomX509TrustManager")
    private class PinnedPeerTrust(private val expected: String) : X509TrustManager {
        override fun getAcceptedIssuers() = emptyArray<X509Certificate>()

        private fun platform(chain: Array<out X509Certificate>, authType: String): X509TrustManager {
            if (authType.isBlank()) throw CertificateException("Missing peer authentication type")
            val leaf = chain.singleOrNull() ?: throw CertificateException("Expected one installation certificate")
            leaf.checkValidity()
            if (!expected.equals(fingerprint(leaf),true)) throw CertificateException("Peer certificate mismatch")
            val anchors = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
                load(null, null)
                setCertificateEntry("peer", leaf)
            }
            val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            factory.init(anchors)
            return factory.trustManagers.filterIsInstance<X509TrustManager>().single()
        }

        override fun checkClientTrusted(chain: Array<out X509Certificate>, authType: String) =
            platform(chain,authType).checkClientTrusted(chain,authType)

        override fun checkServerTrusted(chain: Array<out X509Certificate>, authType: String) =
            platform(chain,authType).checkServerTrusted(chain,authType)
    }

    private fun validate(name: String, size: Int) {
        require(name.length <= 120 && name !in setOf(".","..") && name == name.trim())
        require(name.none { it == '/' || it == '\\' || it.isISOControl() || it.category == CharCategory.FORMAT })
        require(Charsets.UTF_8.newEncoder().canEncode(name))
        require(size in 1..(if (name.isEmpty()) 32768 else 1048576))
    }

    private fun chunks(bytes: ByteArray, progress: (Int) -> Unit, work: (Int,Int) -> Unit) {
        var offset = 0
        while (offset < bytes.size) {
            val count = minOf(16384,bytes.size-offset)
            work(offset,count)
            offset += count
            progress(100*offset/bytes.size)
        }
    }

    fun send(socket: SSLSocket, name: String, bytes: ByteArray, progress: (Int) -> Unit) {
        validate(name,bytes.size)
        val output = DataOutputStream(socket.outputStream)
        val input = DataInputStream(socket.inputStream)
        val hash = digest(bytes)
        output.writeUTF(name)
        output.writeInt(bytes.size)
        output.write(hash)
        output.flush()
        check(input.readUnsignedByte() == 1)
        chunks(bytes,progress) { start,count -> output.write(bytes,start,count) }
        output.flush()
        val receipt = ByteArray(32)
        input.readFully(receipt)
        check(receipt.contentEquals(hash))
    }

    fun receive(socket: SSLSocket, accept: (String,Int)->Boolean, progress: (Int)->Unit,
                store: (String,ByteArray)->Unit) {
        val input = DataInputStream(socket.inputStream)
        val output = DataOutputStream(socket.outputStream)
        val nameLength = input.readUnsignedShort()
        require(nameLength <= 360)
        val header = ByteArray(nameLength+2)
        header[0] = (nameLength shr 8).toByte()
        header[1] = nameLength.toByte()
        input.readFully(header,2,nameLength)
        val name = DataInputStream(header.inputStream()).readUTF()
        val size = input.readInt()
        validate(name,size)
        val hash = ByteArray(32)
        input.readFully(hash)
        val accepted = accept(name,size)
        output.writeBoolean(accepted)
        output.flush()
        check(accepted)
        val bytes = ByteArray(size)
        try {
            chunks(bytes,progress) { start,count -> input.readFully(bytes,start,count) }
            check(digest(bytes).contentEquals(hash))
            store(name,bytes)
            output.write(hash)
            output.flush()
        } finally { bytes.fill(0) }
    }
}
