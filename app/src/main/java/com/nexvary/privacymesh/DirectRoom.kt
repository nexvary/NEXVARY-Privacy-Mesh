package com.nexvary.privacymesh

import android.app.AlertDialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.*
import android.widget.*
import org.webrtc.SurfaceViewRenderer
import java.io.*
import java.util.concurrent.*
import javax.net.ssl.SSLSocket

internal class DirectRoom(
    val ctx: Context, val socket: SSLSocket, val ready: Boolean, val relay: Relay?,
    val lang: (String,String)->String, val leave: ()->Unit
) : Closeable {
    private val main = Handler(Looper.getMainLooper())
    private val writer = Executors.newSingleThreadExecutor()
    private val input = DataInputStream(socket.inputStream)
    private val output = DataOutputStream(socket.outputStream)
    private val messages = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val history = ScrollView(ctx).apply { addView(messages) }
    private val pending = mutableMapOf<Int,TextView>()
    private var next = 0
    private var received = 0
    private var media: DirectMedia? = null
    private var phase = "idle"
    private var video = false
    private var muted = false
    private var incoming: AlertDialog? = null
    private var closed = false
    private val green = 0xff48ff94.toInt()
    private fun dp(v: Int) = (v*ctx.resources.displayMetrics.density).toInt()
    private fun caption(value: String) = TextView(ctx).apply {
        text = value
        setTextColor(0xffe6edf1.toInt())
        setPadding(dp(12),dp(8),dp(12),dp(8))
    }
    private val status = caption(if (relay == null) lang("Private Wi-Fi session","جلسة واي فاي خاصة") else lang("Relay · pinned TLS","وسيط · قناة موثقة"))
    private val stats = caption("").apply { visibility = View.GONE }
    private val screen = SurfaceViewRenderer(ctx).apply { visibility = View.GONE }
    private fun action(title: String, click: ()->Unit) = Button(ctx).apply {
        text = title
        isAllCaps = false
        setTextColor(green)
        setBackgroundColor(0xff101416.toInt())
        minWidth = 0
        setOnClickListener { click() }
    }
    private val controls = LinearLayout(ctx)
    private fun controls(active: Boolean) {
        controls.removeAllViews()
        fun add(b: Button) = controls.addView(b,LinearLayout.LayoutParams(0,-2,1f))
        if (active) {
            val b = action(lang("Mute","كتم")) {
                muted = !muted
                media?.mute(muted)
                (controls.getChildAt(0) as Button).text = if (muted) lang("Unmute","إلغاء الكتم") else lang("Mute","كتم")
            }
            add(b)
            if (video) add(action(lang("Flip","تبديل")) { runCatching { media?.switchCamera() } })
            add(action(lang("Hang up","إنهاء")) { end(true) })
        } else if (ready) {
            add(action(lang("Voice","صوت")) { dial(false) })
            add(action(lang("Video","فيديو")) { dial(true) })
        }
        add(action(lang("Exit","خروج"),leave))
    }

    val root = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(0xff030506.toInt())
        addView(status)
        addView(controls)
        addView(stats)
        addView(screen,LinearLayout.LayoutParams(-1,0,1.4f))
        addView(history,LinearLayout.LayoutParams(-1,0,1f))
        val compose = LinearLayout(ctx)
        val edit = EditText(ctx).apply {
            hint = lang("Message","رسالة")
            setHintTextColor(0xffb5c2cb.toInt())
            setTextColor(0xffe6edf1.toInt())
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            maxLines = 3
            filters = arrayOf(android.text.InputFilter.LengthFilter(2048))
        }
        compose.addView(edit,LinearLayout.LayoutParams(0,-2,1f))
        compose.addView(action(lang("Send","إرسال")) {
            val text = edit.text.toString().trim()
            if (text.isNotEmpty() && pending.size < 20) {
                val id = ++next
                pending[id] = bubble(text,true)
                emit("text","$id\n$text")
                edit.text.clear()
            }
        })
        addView(compose)
    }

    private fun bubble(body: String, mine: Boolean): TextView {
        val row = caption(body).apply {
            background = GradientDrawable().apply {
                setColor(if (mine) 0xff154536.toInt() else 0xff21292d.toInt())
                cornerRadius = dp(16).toFloat()
            }
            maxWidth = (ctx.resources.displayMetrics.widthPixels*.8).toInt()
        }
        messages.addView(row, LinearLayout.LayoutParams(-2,-2).apply {
            gravity = if (mine) Gravity.END else Gravity.START
            bottomMargin = dp(6)
        })
        if (messages.childCount > 100) messages.removeViewAt(0)
        history.post { history.fullScroll(View.FOCUS_DOWN) }
        return row
    }

    private fun onUi(block: ()->Unit) {
        main.post { if (!closed) runCatching(block).onFailure { leave() } }
    }
    private fun emit(kind: String, body: String = "") {
        if (closed) return
        writer.execute {
            try {
                output.writeUTF(kind)
                output.writeUTF(body)
                output.flush()
            } catch (_: IOException) { onUi(leave) }
        }
    }
    private fun heartbeat() {
        if (closed) return
        emit("ping")
        main.postDelayed({ heartbeat() },15000)
    }
    fun start() {
        controls(false)
        heartbeat()
        Thread({
            try {
                while (!socket.isClosed) {
                    val type = input.readUTF()
                    val body = input.readUTF()
                    if (type != "ping") {
                        val gate = CountDownLatch(1)
                        main.post {
                            try { if (!closed) runCatching { accept(type,body) }.onFailure { leave() } }
                            finally { gate.countDown() }
                        }
                        if (!gate.await(15,TimeUnit.SECONDS)) break
                    }
                }
            } catch (_: IOException) { /* peer left */ }
            finally { onUi(leave) }
        },"mesh-room").start()
    }
    private fun accept(type: String, body: String) {
        when (type) {
            "text" -> {
                val id = body.substringBefore('\n').toInt()
                val text = body.substringAfter('\n',"")
                require(id == received+1 && text.length in 1..2048)
                bubble(text,false)
                received = id
                emit("ack",id.toString())
            }
            "ack" -> pending.remove(body.toInt())?.append(lang("  ✓ Delivered","  ✓ تم الاستلام"))
            "voice","video" -> {
                if (!ready || phase != "idle") { emit("end"); return }
                video = type == "video"
                phase = "ring"
                incoming = AlertDialog.Builder(ctx)
                    .setTitle(if (video) lang("Incoming video call","مكالمة فيديو واردة") else lang("Incoming voice call","مكالمة صوتية واردة"))
                    .setPositiveButton(lang("Accept","قبول")) { _,_ ->
                        if (phase == "ring") { phase = "offer"; begin(false); if (media != null) emit("yes") }
                    }.setNegativeButton(lang("Decline","رفض")) { _,_ -> end(true) }
                    .setOnCancelListener { end(true) }.create().also {
                        it.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        it.show()
                    }
            }
            "yes" -> if (phase == "dial") { phase = "answer"; begin(true) }
            "offer","answer" -> if (phase == type) {
                phase = "active"
                media?.remoteDescription(type == "offer",body)
            }
            "ice" -> if (phase == "active") media?.remoteCandidate(body)
            "end" -> end(false)
            else -> error("Unexpected frame")
        }
    }
    private fun dial(withVideo: Boolean) {
        if (phase != "idle") return
        video = withVideo
        phase = "dial"
        emit(if (video) "video" else "voice")
        status.text = lang("Calling…","جارٍ الاتصال…")
        controls(true)
    }
    private fun begin(caller: Boolean) {
        status.text = if (relay != null) lang("TURN only","عبر TURN فقط") else lang("Direct WebRTC · Wi-Fi","اتصال مباشر · واي فاي")
        controls(true)
        stats.visibility = View.VISIBLE
        runCatching {
            val call = DirectMedia(ctx,relay,requireNotNull(socket.localAddress.hostAddress),
                requireNotNull(socket.inetAddress.hostAddress),screen,::emit,{ stats.text = it },{ end(true) })
            media = call
            call.start(caller,video)
            call.mute(muted)
        }.onFailure { end(true) }
    }
    private fun end(notify: Boolean) {
        if (notify) emit("end")
        phase = "idle"
        muted = false
        incoming?.dismiss()
        incoming = null
        media?.close()
        media = null
        stats.visibility = View.GONE
        screen.visibility = View.GONE
        controls(false)
        status.text = lang("Call ended","انتهت المكالمة")
    }
    override fun close() {
        closed = true
        main.removeCallbacksAndMessages(null)
        incoming?.dismiss()
        media?.close()
        writer.shutdownNow()
        Thread { runCatching { socket.close() } }.start()
    }
}

