package com.nexvary.privacymesh

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.*
import android.view.*
import android.widget.*
import java.io.File
import java.security.SecureRandom
import java.util.Locale

/** Only a fresh, disposable emulator installation with a synthetic identity. */
class LabRunner : Instrumentation() {
    private var timed = false
    private var argumentsBridge = false
    private var scenario = "views"
    private var pairArgs = Bundle()
    override fun onCreate(arguments: Bundle?) {
        argumentsBridge = arguments?.getString("bridge") == "required"
        scenario = arguments?.getString("scenario") ?: "views"
        timed = scenario == "endurance-2h"
        if (timed) scenario = "endurance"
        if (scenario.startsWith("pair-")) pairArgs = Bundle(requireNotNull(arguments))
        super.onCreate(arguments)
        start()
    }
    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()

    private fun await(step: String, action: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 1200000
        do {
            var ok = false
            var failure: Throwable? = null
            runOnMainSync { try { ok = action() } catch (e: Throwable) { failure = e } }
            failure?.let { throw it }
            if (ok) return
            SystemClock.sleep(if (scenario == "endurance") 65 else 300)
        } while (SystemClock.elapsedRealtime() < deadline)
        error(step)
    }

    override fun onStart() {
        var step = "guard"
        val started = SystemClock.elapsedRealtime()
        val times = StringBuilder()
        fun mark(name: String) {
            times.append(" ").append(name).append("=").append(SystemClock.elapsedRealtime() - started)
        }
        try {
            val ctx = targetContext
            check(ctx.packageName == "com.nexvary.privacymesh.capture" && BuildConfig.DEBUG)
            check(Build.HARDWARE in listOf("ranchu","goldfish"))
            // Explicit live test only. No destination, credentials or payload from the caller.
            if (scenario == "live-tor" || scenario == "live-tor-check") {
                step = "circuit"
                val session = Session(ctx) {}
                try {
                    val path = File(ctx.filesDir,"public-test-bridge")
                    val selected = if (path.exists()) {
                        val line = path.readText()
                        check(path.delete())
                        requireNotNull(bridgeLine(line))
                    } else null
                    if (scenario == "live-tor-check" && argumentsBridge) check(selected != null)
                    runOnMainSync { session.start(selected) }
                    val deadline = SystemClock.elapsedRealtime() + 310_000L
                    while (session.port() == null && !session.failed && SystemClock.elapsedRealtime() < deadline)
                        SystemClock.sleep(250)
                    val port = checkNotNull(session.port())
                    mark("circuit_ms")
                    if (scenario == "live-tor-check") {
                        step = "tor-project-check"
                        // Emulator-only check through the same fixed proxy. Never log the exit IP.
                        val client = session.transport.client(port).newBuilder()
                            .readTimeout(60, java.util.concurrent.TimeUnit.SECONDS)
                            .callTimeout(90, java.util.concurrent.TimeUnit.SECONDS).build()
                        val request = okhttp3.Request.Builder()
                            .url("https://check.torproject.org/api/ip").build()
                        client.newCall(request).execute().use { response ->
                            check(response.isSuccessful && session.port() == port)
                            check(org.json.JSONObject(response.peekBody(4096).string()).getBoolean("IsTor"))
                        }
                        mark("verified_exit_ms")
                    } else {
                        step = "onion-https"
                        val target = requireNotNull(Policy.classify(
                            "https://duckduckgogg42xjoc72x3sjasowoarfbgcmvfimaftt6twagswzczad.onion/robots.txt"))
                        val text = session.transport.run(target, port, null, false) { session.port() == port }
                        check(text.contains("user-agent:", ignoreCase = true))
                        mark("onion_https_ms")
                    }
                } finally {
                    runOnMainSync { session.stop() }
                }
                check(session.port() == null)
                finish(Activity.RESULT_OK, Bundle().apply { putString("stream","MESH_LIVE_OK $times") })
                return
            }
            if (scenario.startsWith("pair-")) {
                step = scenario
                val result = PairLab(ctx, pairArgs) { message ->
                    sendStatus(1, Bundle().apply { putString("mesh", message) })
                }.run()
                finish(Activity.RESULT_OK, Bundle().apply { putString("mesh", result) })
                return
            }
            if (scenario == "recreate") {
                step = "recreate"
                check(Vault(ctx).exists())
                var current = startActivitySync(Intent(ctx,MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                repeat(4) { index ->
                    await("locked-window") {
                        val content = current.findViewById<ViewGroup>(android.R.id.content)
                        val field = content.tree().filterIsInstance<EditText>().singleOrNull()
                            ?: return@await false
                        check(field.text.isEmpty() && !field.isSaveEnabled)
                        check(current.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                        if (Build.VERSION.SDK_INT >= 30) check(current.window.insetsController != null)
                        field.isShown && field.isLaidOut && content.isAttachedToWindow
                    }
                    if (index < 3) {
                        val previous = current
                        val monitor = addMonitor(MainActivity::class.java.name,null,false)
                        runOnMainSync { previous.recreate() }
                        current = checkNotNull(waitForMonitorWithTimeout(monitor,240000))
                        check(previous !== current)
                    }
                }
                finish(Activity.RESULT_OK,Bundle().apply { putString("stream","MESH_LAB_OK recreated 3") })
                return
            }
            if (scenario == "idle" || scenario == "independent" || scenario == "slim") {
                step = scenario
                if (scenario == "idle") SystemClock.sleep(45000) else {
                    val count = if (scenario == "slim") 1 else 10
                    val file = File(ctx.filesDir,"$scenario.csv")
                    check(file.createNewFile())
                    file.appendText("slot,create_ms,unlock_ms,restores,fields\n")
                    val random = SecureRandom()
                    for (slot in 1..count) {
                        val vault = Vault(ctx,slot)
                        check(!vault.exists())
                        val code = CharArray(8) { '0' + random.nextInt(10) }
                        val t = SystemClock.elapsedRealtime()
                        val original = code.copyOf()
                        val fresh = vault.create(code.copyOf())
                        val saved = SystemClock.elapsedRealtime()
                        val access = vault.unlock(code)
                        val opened = SystemClock.elapsedRealtime()
                        check(access is Access.Open && access.record.id == fresh.id && code.all { it.code == 0 })
                        val phrase = CharArray(20) { 'a' + random.nextInt(26) }
                        val rows = List(250) { Contact("مثال + Mesh 🌿".padEnd(40,'x'),Backup.identity(),it.toLong(),it%2==0) }
                        val sizes = if (count == 1) listOf(250) else listOf(10,100,250)
                        for (size in sizes) {
                            val expected = Snapshot(fresh.id,rows.take(size))
                            val backup = Backup.seal(expected,phrase)
                            val copy = Backup.open(backup,phrase)
                            check(copy == expected)
                            vault.save(vault.read().restored(copy))
                            val read = Vault(ctx,slot).read()
                            check(read.id == fresh.id && read.contacts == rows.take(size))
                        }
                        phrase.fill(0.toChar())
                        val replacement = CharArray(10) { '0' + random.nextInt(10) }
                        val trust = PeerTrust().remember("A".repeat(64)).block("B".repeat(64))
                        val prepared = vault.save(vault.read().copy(peers = trust,idleMinutes = 2))
                        val denied = vault.changePin(prepared.revision,CharArray(7) { '0' },replacement.copyOf()) { true }
                        check(denied is Access.Denied && vault.read().gate.failures == 1)
                        val changed = vault.changePin(vault.read().revision,original.copyOf(),replacement.copyOf()) { true }
                        check(changed is Access.Open && changed.record.salt != prepared.salt)
                        check(vault.unlock(original) is Access.Denied)
                        val reopened = Vault(ctx,slot).unlock(replacement)
                        check(reopened is Access.Open && reopened.record.contacts == rows)
                        check(reopened.record.peers == trust && reopened.record.idleMinutes == 2)
                        file.appendText("$slot,${saved-t},${opened-saved},${sizes.size},${sizes.sum()*4}\n")
                    }
                }
                finish(Activity.RESULT_OK,Bundle().apply { putString("stream","MESH_LAB_OK $scenario") })
                return
            }
            if (scenario == "seed" || scenario == "check-records") {
                step = scenario
                val marker = File(ctx.filesDir, "synthetic-check")
                val store = Vault(ctx)
                val ui = ctx.getSharedPreferences("ui",android.content.Context.MODE_PRIVATE)
                val old = store.read()
                // Only a lab vault that completed the synthetic legacy restore.
                if (scenario == "seed") {
                    val legacy = Backup.open(context.assets.open("synthetic.nxb1").bufferedReader().use {
                        it.readText().trim()
                    }, "example-only".toCharArray())
                    check(old.contacts == legacy.people && old.id == legacy.id && !marker.exists())
                    val contacts = List(250) {
                        Contact("رفيق 🌿 Mesh $it".padEnd(40,'x'),Backup.identity(),it.toLong(),it%2==0)
                    }
                    for (count in listOf(10,100,250)) {
                        val saved = store.save(store.read().copy(contacts=contacts.take(count), days=90))
                        check(store.read() == saved && saved.contacts == contacts.take(count))
                    }
                }
                val current = store.read()
                check(current.days == 90 && current.contacts.size == 250)
                check(ui.getString("lang", null) == "ar")
                val fingerprint = java.security.MessageDigest.getInstance("SHA-256")
                for (person in current.contacts) {
                    fingerprint.update(person.name.toByteArray())
                    fingerprint.update(person.id.toByteArray())
                    fingerprint.update(person.created.toString().toByteArray())
                    fingerprint.update(person.verified.toString().toByteArray())
                }
                fingerprint.update(current.id.toByteArray())
                fingerprint.update(ui.getBoolean("dark",true).toString().toByteArray())
                val digest = fingerprint.digest()
                if (scenario == "seed") {
                    check(marker.createNewFile())
                    marker.writeBytes(digest)
                }
                check(marker.readBytes().contentEquals(digest))
                finish(Activity.RESULT_OK,Bundle().apply { putString("stream","MESH_RECORDS_OK $scenario 250") })
                return
            }
            if (scenario in listOf("restore","reopen")) {
                step = scenario
                // Only the synthetic installation created by the preceding ten-view test.
                check(listOf("en","ar").all { lang ->
                    (0..4).all { File(ctx.filesDir,"$lang-$it.png").length() > 0 }
                })
                val vault = Vault(ctx)
                val original = vault.read()
                val sample = context.assets.open("synthetic.nxb1").bufferedReader().use { it.readText().trim() }
                fun phrase() = "example-only".toCharArray()
                val legacy = Backup.open(sample,phrase())
                if (scenario == "restore") {
                    check(original.contacts.isEmpty() && original.id != legacy.id)
                    val preview = original.restored(legacy)
                    check(vault.read() == original)
                    val restored = vault.save(preview)
                    check(restored.verifier == original.verifier && restored.days == original.days)
                    check(restored.restored(legacy) == restored)
                    val exported = Backup.seal(Snapshot(restored.id,restored.contacts),phrase())
                    check(Backup.open(exported,phrase()) == legacy)
                }
                val after = Vault(ctx).read()
                check(after.id == legacy.id && after.contacts == legacy.people && after.contacts.single().verified)
                finish(Activity.RESULT_OK,Bundle().apply { putString("stream","MESH_MIGRATION_OK $scenario") })
                return
            }
            check(scenario in listOf("views","endurance","quick","light") && !Vault(ctx).exists())
            val activity = startActivitySync(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            fun root() = activity.findViewById<ViewGroup>(android.R.id.content)
            fun button(label: String) = root().tree().filterIsInstance<Button>().firstOrNull { it.text.toString() == label || it.contentDescription?.toString() == label }
            val initial = if (ctx.resources.configuration.locales[0].language == "ar") "ar" else "en"
            step = "create"
            val pin = (100000 + SecureRandom().nextInt(900000)).toString()
            await(step) {
                val b = button(ctx.getString(R.string.create)) ?: return@await false
                check(root().tree().none { it is EditText })
                b.performClick()
            }
            mark("submitted_ms")
            step = "open-home"
            await(step) {
                val tree = root().tree()
                check(tree.none { it is ProgressBar && it.isIndeterminate })
                button(ctx.getString(R.string.chats))?.isSelected == true
            }
            mark("home_ms")
            step = "default-unlocked"
            val fresh = Vault(ctx).read()
            check(!fresh.appLock && fresh.verifier.isEmpty())
            runOnMainSync {
                callActivityOnPause(activity)
                callActivityOnResume(activity)
            }
            await(step) {
                check(button(ctx.getString(R.string.unlock)) == null)
                button(ctx.getString(R.string.settings))?.performClick() == true
            }
            step = "opt-in-lock"
            await(step) {
                button(if (initial == "ar") "تفعيل قفل التطبيق" else "Enable App Lock")?.performClick() == true
            }
            await(step) {
                val fields = root().tree().filterIsInstance<EditText>()
                if (fields.size != 2) return@await false
                check(fields.none { it.isSaveEnabled })
                fields.forEach { it.setText(pin) }
                button(ctx.getString(R.string.confirm))?.performClick() == true
            }
            await(step) { button(ctx.getString(R.string.lock)) != null }
            check(Vault(ctx).read().id == fresh.id)
            check(Vault(ctx).read().appLock)
            await(step) { button(ctx.getString(R.string.chats))?.performClick() == true }
            val tabs = listOf(R.string.chats,R.string.contacts_tab,R.string.calls,R.string.networks,R.string.settings)
            if (scenario == "light") {
                step = "switch-theme"
                await(step) { button(ctx.getString(R.string.settings))?.performClick() == true }
                await(step) { button(ctx.getString(R.string.theme))?.performClick() == true }
                check(ctx.resources.configuration.fontScale >= 1.25f)
            }
            for (lang in listOf(initial, if (initial == "en") "ar" else "en")) {
                val config = Configuration(ctx.resources.configuration).apply { setLocale(Locale.forLanguageTag(lang)) }
                val ui = ctx.createConfigurationContext(config)
                for ((index,id) in tabs.withIndex()) {
                    step = "$lang-$index"
                    await(step) { button(ui.getString(id))?.performClick() == true }
                    var bitmap: Bitmap? = null
                    await(step) {
                        val view = root()
                        if (view.isLayoutRequested || view.width == 0 || button(ui.getString(id))?.isSelected != true) return@await false
                        check(view.getChildAt(0).layoutDirection == config.layoutDirection)
                        check(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                        check(view.tree().filterIsInstance<Button>().none { b ->
                            val l = b.layout
                            l != null && (0 until l.lineCount).any { l.getEllipsisCount(it) > 0 }
                        })
                        bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
                            view.draw(Canvas(it))
                        }
                        true
                    }
                    mark(step)
                    File(ctx.filesDir,"$step.png").outputStream().use {
                        check(bitmap!!.compress(Bitmap.CompressFormat.PNG,100,it))
                    }
                    bitmap!!.recycle()
                }
                if (lang == initial) await("language") { button(ui.getString(R.string.language))?.performClick() == true }
            }
            if (scenario == "light") {
                check(!ctx.getSharedPreferences("ui",android.content.Context.MODE_PRIVATE).getBoolean("dark",true))
            }
            // The lock action must remove every old page and credential before re-entry.
            step = "lock"
            val last = Configuration(ctx.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(if (initial == "en") "ar" else "en"))
            }
            val localized = ctx.createConfigurationContext(last)
            await(step) { button(localized.getString(R.string.lock))?.performClick() == true }
            await(step) {
                check(button(localized.getString(R.string.chats)) == null)
                val unlock = button(localized.getString(R.string.unlock)) ?: return@await false
                val field = root().tree().filterIsInstance<EditText>().single()
                check(field.text.isEmpty())
                field.setText(pin)
                unlock.performClick()
            }
            mark("unlock_ms")
            step = "reentry"
            await(step) {
                check(root().tree().none { it is ProgressBar && it.isIndeterminate })
                button(localized.getString(R.string.settings))?.isSelected == true
            }
            mark("unlocked_ms")
            if (scenario == "endurance" || scenario == "quick") {
                // Same instrumentation may be installed over either fresh capture build.
                // Only synthetic values on a disposable guest, no actual credentials or IDs in files.
                val data = File(ctx.filesDir,"cycles.csv")
                check(data.createNewFile())
                data.appendText("trial,index,ms,rss_kib,threads,fd\n")
                fun record(name: String,index: Int,t0: Long) {
                    val dt = SystemClock.elapsedRealtime() - t0
                    val rss = File("/proc/self/status").useLines { lines ->
                        lines.firstOrNull { it.startsWith("VmRSS:") }?.filter { it.isDigit() }
                    }.orEmpty()
                    val threads = File("/proc/self/task").list()?.size ?: -1
                    val fds = File("/proc/self/fd").list()?.size ?: -1
                    data.appendText("$name,$index,$dt,$rss,$threads,$fds\n")
                }
                val full = scenario == "endurance"
                val candidate = ctx.packageManager.getPackageInfo(ctx.packageName,0).versionName in listOf("1.1.0-RC1.2","1.1.0-RC1.3","1.1.0-RC1.4","2.0.0-dev.1","2.0.0-dev.2")
                val correct = if (full) 200 else 2
                fun submit(value: String, iCheck: Boolean = false): Long {
                    var t = 0L
                    await("submit") {
                        val b = button(localized.getString(R.string.unlock)) ?: return@await false
                        val field = root().tree().filterIsInstance<EditText>().single()
                        check(field.text.isEmpty())
                        field.setText(value)
                        t = SystemClock.elapsedRealtime()
                        check(b.performClick())
                        // A detached button cannot enqueue a second auth operation.
                        if (candidate && iCheck) b.performClick()
                        true
                    }
                    return t
                }
                val started = SystemClock.elapsedRealtime()
                var next = 0
                while (if (timed) SystemClock.elapsedRealtime() - started < 7_200_000L else next < correct) {
                    val i = next++
                    step = "lock-$i"
                    await(step) { button(localized.getString(R.string.lock))?.performClick() == true }
                    if (i < (if (full) 50 else 1)) {
                        step = "deny-$i"
                        val t = submit((if (pin.first()=='1') "2" else "1") + pin.drop(1))
                        await(step) {
                            check(button(localized.getString(R.string.chats)) == null)
                            button(localized.getString(R.string.unlock)) != null
                        }
                        check(Vault(ctx).read().gate.failures == 1)
                        record("denied",i,t)
                    }
                    step = "open-$i"
                    val t = submit(pin, i == 0)
                    await(step) {
                        val tab = button(localized.getString(R.string.settings))
                        tab?.isSelected == true && tab.isLaidOut && tab.isShown && !root().isLayoutRequested
                    }
                    record("unlock",i,t)
                    check(Vault(ctx).read().gate == Gate())
                    val pair = listOf(R.string.chats,R.string.settings)
                    for (target in if (full && i < 50) pair + pair else pair) {
                        step = "navigate-$i"
                        val nav = SystemClock.elapsedRealtime()
                        await(step) { button(localized.getString(target))?.performClick() == true }
                        await(step) {
                            val b = button(localized.getString(target))
                            b?.isSelected == true && b.isLaidOut && !root().isLayoutRequested
                        }
                        record(if (target == R.string.chats) "home" else "settings",i,nav)
                    }
                }
                step = "pause-during-auth"
                await(step) { button(localized.getString(R.string.lock))?.performClick() == true }
                await(step) {
                    val b = button(localized.getString(R.string.unlock)) ?: return@await false
                    root().tree().filterIsInstance<EditText>().single().setText(pin)
                    b.performClick()
                    callActivityOnPause(activity)
                    check(button(localized.getString(R.string.chats)) == null)
                    callActivityOnResume(activity)
                    true
                }
                await(step) {
                    check(button(localized.getString(R.string.chats)) == null)
                    button(localized.getString(R.string.unlock)) != null
                }
                waitForIdleSync()
                runOnMainSync {
                    check(button(localized.getString(R.string.settings)) == null)
                    check(root().tree().filterIsInstance<EditText>().single().text.isEmpty())
                    check(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                }
                mark("pause_safe_ms")
            }
            finish(Activity.RESULT_OK,Bundle().apply { putString("stream","MESH_LAB_OK 10 $times") })
        } catch (e: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream","MESH_LAB_FAIL $step $times "+e.javaClass.simpleName) })
        }
    }
}
