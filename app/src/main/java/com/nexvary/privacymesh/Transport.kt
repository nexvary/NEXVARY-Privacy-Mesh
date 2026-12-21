package com.nexvary.privacymesh

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.*
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class Transport {
    private val active = AtomicReference<Call?>()
    fun cancel() { active.get()?.cancel() }

    // A single explicit CONNECT proxy. No system proxy selector, DNS fallback or redirects.
    internal fun client(port: Int): OkHttpClient {
        require(port in 1..65535)
        val local = InetAddress.getByAddress(byteArrayOf(127,0,0,1))
        return OkHttpClient.Builder()
            .proxy(Proxy(Proxy.Type.HTTP,InetSocketAddress(local,port)))
            .dns(object : Dns {
                override fun lookup(hostname: String): List<InetAddress> {
                    if (hostname == "127.0.0.1") return listOf(local)
                    throw UnknownHostException()
                }
            })
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(30,TimeUnit.SECONDS).build()
    }

    fun run(target: Target, torPort: Int?, payload: ByteArray?, file: Boolean, valid: () -> Boolean): String {
        require(Policy.classify(target.uri.toASCIIString()) == target)
        val port = when (target.route) {
            Route.I2P -> 4444
            Route.TOR -> requireNotNull(torPort)
        }
        val sent = java.util.concurrent.atomic.AtomicBoolean()
        val http = client(port).newBuilder().addNetworkInterceptor { chain ->
            if (!valid() || !sent.compareAndSet(false,true)) throw java.io.IOException("Request denied")
            chain.proceed(chain.request())
        }.build()
        val request = Request.Builder().url(target.uri.toASCIIString()).apply {
            if (payload != null) {
                require(payload.size in 1..1048576)
                val mime = if (file) "application/octet-stream" else "text/plain; charset=utf-8"
                post(payload.toRequestBody(mime.toMediaType()))
            }
        }.build()
        val call = http.newCall(request)
        check(active.compareAndSet(null,call))
        try {
            check(valid())
            return call.execute().use { response ->
                check(response.isSuccessful && valid())
                if (payload != null) return@use response.code.toString()
                val body = requireNotNull(response.body)
                check(body.contentType()?.type == "text")
                val source = body.source()
                check(!source.request(65537))
                source.readUtf8()
            }
        } finally {
            http.connectionPool.evictAll()
            active.compareAndSet(call,null)
        }
    }
}

enum class Probe { ABSENT, TIMEOUT, UNKNOWN, HTTP }
// HEAD only, on fixed loopback endpoints. HTTP syntax is not proof of network identity.
fun probe(port: Int): Probe {
    require(port in listOf(4444,8888,43110))
    return try {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1",port),1000)
            socket.soTimeout = 1500
            socket.getOutputStream().write("HEAD / HTTP/1.0\r\nHost: 127.0.0.1:$port\r\n\r\n".toByteArray())
            val prefix = ByteArray(12)
            java.io.DataInputStream(socket.getInputStream()).readFully(prefix)
            if (Regex("HTTP/1[.][01] [1-5][0-9]{2}").matches(String(prefix))) Probe.HTTP else Probe.UNKNOWN
        }
    } catch (_: SocketTimeoutException) { Probe.TIMEOUT }
    catch (_: ConnectException) { Probe.ABSENT }
    catch (_: java.io.IOException) { Probe.UNKNOWN }
}
