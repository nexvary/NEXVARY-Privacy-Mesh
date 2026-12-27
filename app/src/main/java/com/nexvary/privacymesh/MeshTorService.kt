package com.nexvary.privacymesh

import android.app.Application
import android.content.Intent
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import org.torproject.jni.TorService

/** Only this non-exported service runs in :mesh_tor. Native Tor state never
 * shares a process with the vault, and a restart gets a fresh native runtime. */
class MeshTorService : TorService() {
    private val status = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code != IBinder.FIRST_CALL_TRANSACTION || reply == null)
                return super.onTransact(code, data, reply, flags)
            if (Binder.getCallingUid() != Process.myUid()) return false
            data.enforceInterface(TOR_STATUS)
            // Never expose arbitrary control commands or raw bootstrap messages.
            val answer = if (torControlConnection == null) null else getInfo("status/circuit-established")?.trim()
            val progress = if (answer == "0") bootstrapProgress(getInfo("status/bootstrap-phase")) else null
            val listener = if (answer == "1") getInfo("net/listeners/httptunnel") else null
            reply.writeNoException()
            reply.writeInt(if (answer == "1" || answer == "0") 1 else 0)
            reply.writeInt(if (answer == "1") 1 else 0)
            reply.writeInt(progress ?: -1)
            reply.writeString(listener)
            return true
        }
    }

    override fun onBind(intent: Intent): IBinder = status

    override fun onDestroy() {
        super.onDestroy()
        // Avoid reinitializing process-global native mutexes after shutdown.
        if (Build.VERSION.SDK_INT >= 28 && Application.getProcessName() == packageName + ":mesh_tor") {
            Process.killProcess(Process.myPid())
        }
    }
}
