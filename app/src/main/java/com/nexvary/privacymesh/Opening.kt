package com.nexvary.privacymesh

import android.os.Trace
import android.util.Log

/** Synthetic capture builds only. Never accept labels, IDs or messages from callers outside this enum. */
internal enum class Phase { INPUT, QUEUE, STORE, KDF, VERIFY, READ, DECRYPT_AND_VERIFY, PARSE, WRITE, UI, VISIBLE, READY, FEEDBACK }

// Local JVM tests also build the capture variant, but Android tracing APIs
// are stubs there. Only the Android runtime can collect these timings.
internal val captureTiming = BuildConfig.DEBUG && BuildConfig.APPLICATION_ID.endsWith(".capture") &&
    System.getProperty("java.vm.name") == "Dalvik"

internal inline fun <T> measured(phase: Phase, work: () -> T): T {
    if (!captureTiming) return work()
    val start = System.nanoTime()
    Trace.beginSection(phase.name)
    return try { work() } finally {
        Trace.endSection()
        elapsed(phase, start)
    }
}

internal fun elapsed(phase: Phase, start: Long) {
    if (captureTiming) {
        Log.i("MeshTiming",phase.name + " " + (System.nanoTime() - start) / 1000L)
    }
}

internal fun validPin(value: CharSequence) = value.length in 6..12 && value.all { it in '0'..'9' }

/** State changes are serialized by the vault. No rejected attempt returns a record to the UI. */
internal sealed class Access {
    class Open(val record: State) : Access()
    class Denied(val locked: Boolean) : Access()
}

internal fun decide(old: State, now: Long, matches: () -> Boolean, save: (State) -> State): Access {
    if (old.gate.locked(now)) return Access.Denied(true)
    if (!matches()) {
        val rejected = save(old.copy(gate = old.gate.reject(now)))
        return Access.Denied(rejected.gate.locked(now))
    }
    return Access.Open(save(old.copy(gate = Gate()).event(Event.OPENED)))
}

/** Only the worker or the cancellation path may own the pending characters. */
internal class PendingPin(input: CharArray) {
    private val pending = java.util.concurrent.atomic.AtomicReference<CharArray?>(input)
    fun cancel() { pending.getAndSet(null)?.fill(0.toChar()) }
    fun <T> consume(action: (CharArray) -> T): T {
        val value = checkNotNull(pending.getAndSet(null))
        return try { action(value) } finally { value.fill(0.toChar()) }
    }
}
