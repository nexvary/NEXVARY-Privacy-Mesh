package com.nexvary.privacymesh

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.os.SystemClock
import android.os.Bundle
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** Capture-only emulator checks. Host arguments carry endpoint metadata, never payloads. */
internal class PairLab(
    private val ctx: Context,
    private val args: Bundle,
    private val status: (String) -> Unit
) {
    private fun arg(name: String) = requireNotNull(args.getString(name))
    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(Locale.ROOT, it) }

    private fun guest(ip: String) {
        require(ip.matches(Regex("""10\.0\.2\.[0-9]{1,3}""")) && ip.substringAfterLast('.').toInt() in 16..254)
    }

    fun run(): String {
        val manager = requireNotNull(ctx.getSystemService(ConnectivityManager::class.java))
        val nsd = requireNotNull(ctx.getSystemService(NsdManager::class.java))
        // A newly started instrumentation process can briefly lack an active
        // network even while the emulator reports wlan0. Never retry a transfer.
        val deadline = SystemClock.elapsedRealtime() + 15000
        while (true) {
            val wifi = manager.activeNetwork
            if (wifi != null &&
                manager.getNetworkCapabilities(wifi)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true &&
                manager.getLinkProperties(wifi)?.linkAddresses?.any {
                    it.address is java.net.Inet4Address && it.address.isSiteLocalAddress
                } == true) break
            if (SystemClock.elapsedRealtime() >= deadline) throw java.util.concurrent.TimeoutException()
            SystemClock.sleep(200)
        }
        return LocalPeer(manager, nsd).use { peer ->
            val local = requireNotNull(peer.address.hostAddress)
            guest(local)
            val scenario = arg("scenario")
            if (scenario == "pair-info") return@use "PAIR_INFO $local ${peer.print}"
            val other = arg("ip")
            guest(other)
            require(other != local)
            val pin = arg("pin")
            require(pin.matches(Regex("[A-F0-9]{64}")) && pin != peer.print)
            val mode = arg("mode")
            require(mode in setOf("text", "file", "reject"))
            val name = if (mode == "file") "mesh-lab.bin" else ""
            val text = "NEXVARY • اختبار الاتصال".toByteArray()
            val size = if (name.isEmpty()) text.size else 65536
            var hash = ""
            var progress = 0
            var declined = false
            when (scenario) {
                "pair-receive" -> peer.listen(pin) { status("PAIR_READY $it") }.use { socket ->
                    check(socket.inetAddress.hostAddress == other)
                    try {
                        PeerChannel.receive(socket, { offered, length ->
                            check(offered == name && length == size)
                            declined = mode == "reject"
                            !declined
                        }, { progress = it }) { receivedName, bytes ->
                            check(!declined && receivedName == name && bytes.size == size)
                            if (name.isEmpty()) check(bytes.contentEquals(text))
                            val file = File.createTempFile("pair-", ".tmp", ctx.cacheDir)
                            try {
                                file.writeBytes(bytes)
                                val stored = file.readBytes()
                                check(bytes.contentEquals(stored))
                                hash = digest(stored)
                            } finally {
                                check(file.delete())
                            }
                        }
                    } catch (e: IllegalStateException) {
                        if (!declined) throw e
                    }
                }
                "pair-send" -> {
                    val port = arg("port").toInt()
                    if (args.getString("discover") == "yes") {
                        val found = CompletableFuture<Boolean>()
                        peer.discover({ host, servicePort -> found.complete(host == other && servicePort == port) },
                            { found.complete(false) })
                        check(found.get(25, TimeUnit.SECONDS))
                        status("PAIR_DISCOVERED")
                    }
                    peer.connect(other, port, pin).use { socket ->
                        val bytes = if (name.isEmpty()) text else ByteArray(size).also { SecureRandom().nextBytes(it) }
                        try {
                            PeerChannel.send(socket, name, bytes) { progress = it }
                            hash = digest(bytes)
                        } catch (e: IllegalStateException) {
                            if (mode != "reject" || progress != 0) throw e
                            declined = true
                        }
                    }
                }
                else -> error("Unknown test")
            }
            if (mode == "reject") {
                check(declined && progress == 0 && hash.isEmpty())
                "PAIR_DECLINED"
            } else {
                check(progress == 100 && hash.length == 64)
                "PAIR_OK $size $hash"
            }
        }
    }
}
