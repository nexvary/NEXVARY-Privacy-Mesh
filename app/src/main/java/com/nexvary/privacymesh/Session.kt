package com.nexvary.privacymesh

import android.content.*
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import org.torproject.jni.TorService
import java.util.concurrent.*

/** One short-lived, confirmed route. No successful connection is inferred from a port alone. */
internal class Circuit(private val startedAt: Long) {
    private data class Sample(val observedAt: Long, val port: Int)
    @Volatile private var sample: Sample? = null

    fun port(now: Long): Int? = sample?.takeIf { now - it.observedAt in 0L until FRESH_MS }?.port

    fun update(now: Long, established: Boolean, listener: String?): Boolean {
        val previous = sample?.port
        val endpoint = listener?.removeSurrounding("\"")
        val number = endpoint?.takeIf { it.startsWith("127.0.0.1:") }?.substringAfter(':')?.toIntOrNull()
        sample = if (established && number != null && number in 1..65535) Sample(now,number) else null
        return previous != sample?.port
    }

    fun expired(now: Long) = if (sample == null) now - startedAt >= START_MS else port(now) == null

    companion object {
        const val FRESH_MS = 3000L
        const val START_MS = 120000L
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

    fun port(): Int? {
        val current = binding ?: return null
        return current.circuit.port(SystemClock.elapsedRealtime())?.takeIf { binding === current }
    }

    fun start() {
        if (started) return
        failed = false
        if (!supported) { failed = true; changed(); return }
        val next = Binding()
        binding = next
        // TorService's static initializer loads libtor. Resolve it on our dedicated worker,
        // only on explicit user action, before Android instantiates the service on the UI thread.
        next.poll = try {
            control.submit {
                val loaded = try {
                    Class.forName(TorService::class.java.name)
                    true
                } catch (_: LinkageError) { false }
                  catch (_: ClassNotFoundException) { false }
                  catch (_: SecurityException) { false }
                next.schedule(0) {
                    if (!loaded) { next.fail(); return@schedule }
                    next.requested = true
                    val bound = try {
                        context.bindService(Intent(context,TorService::class.java),next,Context.BIND_AUTO_CREATE)
                    } catch (_: RuntimeException) { false }
                    if (!bound) next.fail()
                }
            }
        } catch (_: RejectedExecutionException) { next.fail(); return }
        next.schedule(10000) { if (!next.requested) next.fail() }
        next.schedule(Circuit.START_MS) {
            if (next.circuit.expired(SystemClock.elapsedRealtime())) next.fail()
        }
    }

    fun stop() {
        val old = binding
        binding = null
        failed = false
        transport.cancel()
        if (old != null) {
            main.removeCallbacksAndMessages(old)
            old.poll?.cancel(true)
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
            stop()
            failed = true
            changed()
        }

        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            if (binding !== this) return
            val service = (binder as? TorService.LocalBinder)?.service ?: return fail()
            checkCircuit(service)
        }
        override fun onServiceDisconnected(name: ComponentName) = fail()
        override fun onBindingDied(name: ComponentName) = fail()
        override fun onNullBinding(name: ComponentName) = fail()

        private fun checkCircuit(service: TorService) {
            if (binding !== this) return
            val began = SystemClock.elapsedRealtime()
            if (circuit.expired(began)) return fail()
            val job = try {
                control.submit {
                    val listener = runCatching {
                        if (service.torControlConnection == null ||
                            service.getInfo("status/circuit-established") != "1") null
                        else service.getInfo("net/listeners/httptunnel")
                    }.getOrNull()
                    schedule(0) {
                        val now = SystemClock.elapsedRealtime()
                        if (now - began >= 2000 || circuit.expired(now)) return@schedule fail()
                        val was = circuit.port(now)
                        if (circuit.update(now,listener != null,listener)) {
                            if (was != null) transport.cancel()
                            changed()
                        }
                        schedule(1000) { checkCircuit(service) }
                    }
                }
            } catch (_: RejectedExecutionException) { return fail() }
            poll = job
            schedule(2000) { if (!job.isDone) fail() }
        }
    }

    companion object {
        // A stalled native control channel cannot consume the app's UI or vault workers.
        private val control = ThreadPoolExecutor(0,1,15,TimeUnit.SECONDS,SynchronousQueue<Runnable>())
    }
}
