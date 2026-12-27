package com.nexvary.privacymesh

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okio.BufferedSink
import java.io.IOException
import java.net.*
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal class ResponseRejected : IOException()

/** Every request gets a separate pool and a single fixed loopback CONNECT proxy. */
class Transport internal constructor(private val base: OkHttpClient? = null) {
    private val active = AtomicReference<Call?>()
    fun cancel() { active.get()?.cancel() }

    internal fun client(port: Int): OkHttpClient {
        require(port in 1..65535)
        val local = InetAddress.getByAddress(byteArrayOf(127,0,0,1))
        return (base?.newBuilder() ?: OkHttpClient.Builder())
            .proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(local,port)))
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    if (hostname == "127.0.0.1") return listOf(local)
                    throw UnknownHostException()
                }
            })
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .connectionPool(ConnectionPool(0,1,TimeUnit.SECONDS))
            .cookieJar(CookieJar.NO_COOKIES).cache(null)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(5,TimeUnit.SECONDS).readTimeout(10,TimeUnit.SECONDS)
            .writeTimeout(10,TimeUnit.SECONDS).callTimeout(30,TimeUnit.SECONDS).build()
    }

    fun run(target: Target, torPort: Int?, payload: ByteArray?, file: Boolean, valid: () -> Boolean): String {
        require(Policy.classify(target.uri.toASCIIString()) == target)
        val port = when (target.route) {
            Route.I2P -> 4444
            Route.TOR -> requireNotNull(torPort)
        }
        val sent = AtomicBoolean()
        val http = client(port).newBuilder()
            .apply {
                if (target.route == Route.TOR) {
                    // A fresh onion rendezvous can outlast a 30 s CONNECT read.
                    readTimeout(if (payload == null) 55L else 90L,TimeUnit.SECONDS)
                    callTimeout(120,TimeUnit.SECONDS)
                    // One new CONNECT for a stalled GET before any HTTP request
                    // was sent. Same call, deadline, session and loopback proxy.
                    if (payload == null) addInterceptor { chain ->
                        try {
                            chain.proceed(chain.request())
                        } catch (timeout: SocketTimeoutException) {
                            if (sent.get() || chain.call().isCanceled() || !valid()) throw timeout
                            chain.proceed(chain.request())
                        }
                    }
                }
            }.addNetworkInterceptor { chain ->
            if (!valid() || !sent.compareAndSet(false,true)) throw IOException("Request denied")
            chain.proceed(chain.request())
        }.build()
        val request = Request.Builder().url(target.uri.toASCIIString())
            .header("Cache-Control","no-store").apply {
                if (payload != null) {
                    require(payload.size in 1..1048576)
                    val mime = if (file) "application/octet-stream" else "text/plain; charset=utf-8"
                    post(object : RequestBody() {
                        override fun contentType() = mime.toMediaType()
                        override fun contentLength() = payload.size.toLong()
                        override fun isOneShot() = true
                        override fun writeTo(sink: BufferedSink) {
                            var offset = 0
                            while (offset < payload.size) {
                                if (!valid()) throw IOException("Route lost")
                                val count = minOf(payload.size - offset, 16384)
                                sink.write(payload,offset,count)
                                offset += count
                            }
                        }
                    })
                }
            }.build()
        val call = http.newCall(request)
        check(active.compareAndSet(null,call))
        try {
            check(valid())
            return call.execute().use { response ->
                check(valid() && !call.isCanceled())
                if (!response.isSuccessful) throw ResponseRejected()
                if (payload != null) return@use response.code.toString()
                val body = requireNotNull(response.body)
                if (body.contentType()?.type != "text") throw ResponseRejected()
                val source = body.source()
                if (source.request(65537)) throw ResponseRejected()
                check(valid() && !call.isCanceled())
                source.readUtf8()
            }
        } finally {
            http.connectionPool.evictAll()
            active.compareAndSet(call,null)
        }
    }
}

enum class Probe { ABSENT, TIMEOUT, UNKNOWN, HTTP }

// HEAD only. Read just a status prefix under an overall budget, including drip-fed replies.
fun probe(port: Int): Probe = probe(port) { socket, address -> socket.connect(address,1000) }

internal fun probe(port: Int, connect: (Socket, InetSocketAddress) -> Unit): Probe {
    require(port in listOf(4444,8888,43110))
    return try {
        Socket().use { socket ->
            connect(socket, InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127,0,0,1)),port))
            socket.getOutputStream().write("HEAD / HTTP/1.0\r\nHost: 127.0.0.1:$port\r\n\r\n".toByteArray())
            val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(1500)
            val prefix = ByteArray(12)
            val stream = socket.getInputStream()
            var used = 0
            while (used < prefix.size) {
                val remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime())
                if (remaining <= 0) return Probe.TIMEOUT
                socket.soTimeout = remaining.toInt()
                val n = stream.read(prefix,used,prefix.size-used)
                if (n <= 0) return Probe.UNKNOWN
                used += n
            }
            if (Regex("HTTP/1[.][01] [1-5][0-9]{2}").matches(String(prefix))) Probe.HTTP else Probe.UNKNOWN
        }
    } catch (_: SocketTimeoutException) { Probe.TIMEOUT }
    catch (_: ConnectException) { Probe.ABSENT }
    catch (_: IOException) { Probe.UNKNOWN }
}
