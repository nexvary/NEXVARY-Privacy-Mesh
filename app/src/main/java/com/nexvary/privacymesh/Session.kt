package com.nexvary.privacymesh

import android.content.*
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.Parcel
import java.util.concurrent.*

/** One short-lived, confirmed route. No successful connection is inferred from a port alone. */
internal class Circuit(private val startedAt: Long) {
    private data class Sample(val observedAt: Long, val port: Int)
    @Volatile private var sample: Sample? = null

    fun port(now: Long): Int? = sample?.takeIf { now - it.observedAt in 0L until FRESH_MS }?.port

    fun update(now: Long, established: Boolean, listener: String?): Boolean {
        val previous = sample?.port
        val endpoint = listener?.trim()?.removeSurrounding("\"")
        val number = endpoint?.takeIf { it.startsWith("127.0.0.1:") }?.substringAfter(':')?.toIntOrNull()
        sample = if (established && number != null && number in 1..65535) Sample(now,number) else null
        return previous != sample?.port
    }

    private var bestProgress = 0
    private var deadline = startedAt + START_MS

    // A slow but advancing bootstrap may use up to five minutes. Repeated
    // progress values, stalls and late replies cannot keep a session alive.
    fun observeProgress(now: Long, percent: Int?) {
        if (sample != null || now >= deadline || percent == null || percent !in 1..100 || percent <= bestProgress) return
        bestProgress = percent
        deadline = maxOf(deadline, minOf(startedAt + MAX_START_MS, now + 60_000L))
    }

    fun expired(now: Long) = if (sample == null) now >= deadline else port(now) == null

    companion object {
        const val FRESH_MS = 3000L
        const val START_MS = 120000L
        const val MAX_START_MS = 300000L
    }
}

/** Foreground-only bound service. All binding callbacks and state mutations run on the main loop. */
class Session(private val context: Context, private val changed: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var binding: Binding? = null
    @Volatile var failed = false
        private set
    val transport = Transport()
    val started get() = binding != null
    // tor-android 0.4.9.18.1 uses FileObserver(File) during bootstrap, introduced in API 29.
    val supported get() = Build.VERSION.SDK_INT >= 29 && Build.SUPPORTED_ABIS.any {
        if (Process.is64Bit()) it == "arm64-v8a" || it == "x86_64" else it == "armeabi-v7a"
    }

    enum class Stage { IDLE, LOADING, BINDING, CONTROL, BOOTSTRAP, TUNNEL, READY }
    var stage = Stage.IDLE
        private set
    var progress: Int? = null
        private set

    fun port(): Int? {
        val current = binding ?: return null
        return current.circuit.port(SystemClock.elapsedRealtime())?.takeIf { binding === current }
    }

    // Accessed only by the serialized configuration worker.
    private var proxy: IPtProxy.Controller? = null
    private var method = ""

    private fun plugin(line: String): String {
        val name = line.substringBefore(' ')
        if (name !in setOf("obfs4","snowflake","webtunnel")) return ""
        val dir = context.getDir("mesh_pt",Context.MODE_PRIVATE)
        val controller = IPtProxy.Controller(dir.absolutePath,false,false,"ERROR",null)
        proxy = controller
        method = name
        controller.start(name,"")
        val port = controller.port(name)
        check(port in 1L..65535L && controller.localAddress(name) == "127.0.0.1:$port")
        return "ClientTransportPlugin $name socks5 127.0.0.1:$port\n"
    }

    var usingBridge = false
        private set

    fun start(bridge: String? = null) {
        require(bridge == null || bridgeLine(bridge) == bridge)
        if (started) return
        failed = false
        if (!supported) { failed = true; changed(); return }
        stage = Stage.LOADING
        progress = null
        val next = Binding()
        binding = next
        usingBridge = bridge != null
        configWriter.execute {
            val ok = runCatching {
                val file = java.io.File(context.getDir("TorService",Context.MODE_PRIVATE),"torrc")
                val config = if (bridge == null) "UseBridges 0\n" else
                    "SafeLogging 1\nUseBridges 1\n${plugin(bridge)}Bridge $bridge\n"
                if (proxy != null) check(config.lines().count { it.startsWith("Bridge ") } == 1)
                file.writeText(config)
                check(file.readText() == config)
            }.isSuccess
            main.post {
                if (binding === next) {
                    if (ok) bind(next) else next.fail()
                }
            }
        }
    }

    private fun bind(next: Binding) {
        stage = Stage.BINDING
        next.requested = true
        val bound = try {
            context.bindService(Intent(context,MeshTorService::class.java),next,Context.BIND_AUTO_CREATE)
        } catch (_: RuntimeException) { false }
        if (!bound) return next.fail()
        next.schedule(20_000) { if (stage == Stage.BINDING) next.fail() }
        next.schedule(Circuit.START_MS) {
            if (next.circuit.expired(SystemClock.elapsedRealtime())) next.fail()
        }
    }

    fun stop() {
        val old = binding
        binding = null
        if (usingBridge) {
            usingBridge = false
            configWriter.execute {
                runCatching { proxy?.stop(method) }
                proxy = null
                method = ""
                // Leave a closed profile rather than a direct fallback.
                runCatching { java.io.File(context.getDir("TorService",Context.MODE_PRIVATE),"torrc").writeText("DisableNetwork 1\n") }
            }
        }
        stage = Stage.IDLE
        progress = null
        failed = false
        transport.cancel()
        if (old != null) {
            main.removeCallbacksAndMessages(old)
            old.poll?.cancel(true)
            control.purge()
            if (old.requested) {
                try { context.unbindService(old) } catch (_: IllegalArgumentException) { /* Failed bind. */ }
            }
        }
    }

    private inner class Binding : ServiceConnection {
        val circuit = Circuit(SystemClock.elapsedRealtime())
        var poll: Future<*>? = null
        var requested = false

        fun schedule(delay: Long, action: () -> Unit) {
            main.postAtTime({ if (binding === this) action() },this,SystemClock.uptimeMillis()+delay)
        }

        fun fail() {
            if (binding !== this) return
            val last = stage
            stop()
            stage = last
            failed = true
            changed()
        }

        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            if (binding !== this) return
            val service = binder
            stage = Stage.CONTROL
            checkCircuit(service)
        }
        override fun onServiceDisconnected(name: ComponentName) = fail()
        override fun onBindingDied(name: ComponentName) = fail()
        override fun onNullBinding(name: ComponentName) = fail()

        private fun checkCircuit(service: IBinder) {
            if (binding !== this) return
            val began = SystemClock.elapsedRealtime()
            if (circuit.expired(began)) return fail()
            // Startup may block briefly on native initialization. Established routes
            // still expire under the original strict freshness and polling limits.
            val budget = if (circuit.port(began) == null) 10_000L else 2_000L
            val job = try {
                control.submit {
                    val snapshot = runCatching { readTorStatus(service) }.getOrNull()
                    if (snapshot == null) {
                        schedule(0) { fail() }
                        return@submit
                    }
                    val (connected, established, percent, listener) = snapshot
                    schedule(0) {
                        val now = SystemClock.elapsedRealtime()
                        if (now - began >= budget || circuit.expired(now)) return@schedule fail()
                        circuit.observeProgress(now, percent)
                        val was = circuit.port(now)
                        val routeChanged = circuit.update(now, established, listener)
                        progress = percent
                        stage = when {
                            circuit.port(now) != null -> Stage.READY
                            established -> Stage.TUNNEL
                            connected -> Stage.BOOTSTRAP
                            else -> Stage.CONTROL
                        }
                        if (routeChanged) {
                            if (was != null) transport.cancel()
                            changed()
                        }
                        schedule(1000) { checkCircuit(service) }
                    }
                }
            } catch (_: RejectedExecutionException) { return fail() }
            poll = job
            schedule(budget) { if (!job.isDone) fail() }
        }
    }

    companion object {
        // A stalled native control channel cannot consume the app's UI or vault workers.
        // An interrupted read on a previous binding can remain blocked in native I/O.
        // Reserve capacity for one replacement binding without accumulating workers.
        private val configWriter = Executors.newSingleThreadExecutor()
        private val control = ThreadPoolExecutor(0,2,15,TimeUnit.SECONDS,SynchronousQueue<Runnable>())
    }
}

internal fun bootstrapProgress(phase: String?): Int? =
    Regex("""(?:^|\s)PROGRESS=([0-9]{1,3})(?:\s|$)""")
        .find(phase.orEmpty())?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it in 0..100 }

internal const val TOR_STATUS = "com.nexvary.privacymesh.TorStatus"
internal data class TorSnapshot(val connected: Boolean, val established: Boolean, val percent: Int?, val listener: String?)

private fun readTorStatus(remote: IBinder): TorSnapshot {
    val request = Parcel.obtain()
    val reply = Parcel.obtain()
    try {
        request.writeInterfaceToken(TOR_STATUS)
        check(remote.transact(IBinder.FIRST_CALL_TRANSACTION, request, reply, 0))
        reply.readException()
        return TorSnapshot(reply.readInt() == 1, reply.readInt() == 1,
            reply.readInt().takeIf { it in 0..100 }, reply.readString())
    } finally {
        reply.recycle()
        request.recycle()
    }
}
