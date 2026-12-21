package com.nexvary.privacymesh

import android.content.*
import android.os.IBinder
import org.torproject.jni.TorService

class Session(private val context: Context, private val changed: () -> Unit) : ServiceConnection {
    private var bound = false
    @Volatile private var engine: TorService? = null
    val transport = Transport()
    val started get() = bound
    fun start() {
        if (!bound) bound = context.bindService(Intent(context,TorService::class.java),this,Context.BIND_AUTO_CREATE)
    }
    override fun onServiceConnected(name: ComponentName, binder: IBinder) {
        if (bound) { engine = (binder as TorService.LocalBinder).service; changed() }
    }
    override fun onServiceDisconnected(name: ComponentName) {
        engine = null
        transport.cancel()
        changed()
    }
    fun port(): Int? = runCatching {
        val service = engine ?: return null
        if (service.getInfo("status/circuit-established") != "1") return null
        service.httpTunnelPort.takeIf { it in 1..65535 && engine === service }
    }.getOrNull()
    fun stop() {
        engine = null
        transport.cancel()
        if (bound) { bound = false; context.unbindService(this) }
    }
}
