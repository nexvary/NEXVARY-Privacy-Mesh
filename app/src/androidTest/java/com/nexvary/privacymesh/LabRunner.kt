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
    private var scenario = "views"
    override fun onCreate(arguments: Bundle?) {
        scenario = arguments?.getString("scenario") ?: "views"
        super.onCreate(arguments)
        start()
    }
    private fun View.tree(): List<View> = listOf(this) + if (this is ViewGroup)
        (0 until childCount).flatMap { getChildAt(it).tree() } else emptyList()

    private fun await(step: String, action: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 360000
        do {
            var ok = false
            var failure: Throwable? = null
            runOnMainSync { try { ok = action() } catch (e: Throwable) { failure = e } }
            failure?.let { throw it }
            if (ok) return
            SystemClock.sleep(300)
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
            check(scenario == "views" && !Vault(ctx).exists())
            val activity = startActivitySync(Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            fun root() = activity.findViewById<ViewGroup>(android.R.id.content)
            fun button(label: String) = root().tree().filterIsInstance<Button>().firstOrNull { it.text.toString() == label }
            val initial = if (ctx.resources.configuration.locales[0].language == "ar") "ar" else "en"
            step = "create"
            val pin = (100000 + SecureRandom().nextInt(900000)).toString()
            await(step) {
                val b = button(ctx.getString(R.string.create)) ?: return@await false
                root().tree().filterIsInstance<EditText>().single().setText(pin)
                b.performClick()
            }
            mark("submitted_ms")
            step = "open-home"
            await(step) {
                val tree = root().tree()
                check(tree.none { it is ProgressBar && it.isIndeterminate })
                button(ctx.getString(R.string.home))?.isSelected == true
            }
            mark("home_ms")
            val tabs = listOf(R.string.home,R.string.networks,R.string.share,R.string.audit,R.string.settings)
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
            // The lock action must remove every old page and credential before re-entry.
            step = "lock"
            val last = Configuration(ctx.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(if (initial == "en") "ar" else "en"))
            }
            val localized = ctx.createConfigurationContext(last)
            await(step) { button(localized.getString(R.string.lock))?.performClick() == true }
            await(step) {
                check(button(localized.getString(R.string.home)) == null)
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
            finish(Activity.RESULT_OK,Bundle().apply { putString("stream","MESH_LAB_OK 10 $times") })
        } catch (e: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply { putString("stream","MESH_LAB_FAIL $step $times "+e.javaClass.simpleName) })
        }
    }
}
