package com.nexvary.privacymesh

import android.app.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.*
import android.os.*
import android.text.*
import android.text.method.PasswordTransformationMethod
import android.view.*
import android.widget.*
import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.*
import java.util.*
import java.util.concurrent.Executors
import com.nexvary.privacymesh.R.string as S

class MainActivity : Activity() {
    companion object {
        private val disk = Executors.newSingleThreadExecutor()
        private val worker = Executors.newFixedThreadPool(3)
    }
    private val prefs by lazy { getSharedPreferences("ui", MODE_PRIVATE) }
    private val dark by lazy { prefs.getBoolean("dark",true) }
    private val ink by lazy { Color.parseColor(if (dark) "#F1FAFF" else "#10263B") }
    private val paper by lazy { Color.parseColor(if (dark) "#0B1929" else "#F1F6FA") }
    private val panel by lazy { Color.parseColor(if (dark) "#172F46" else "#FFFFFF") }
    private val accent by lazy { Color.parseColor(if (dark) "#67E4C7" else "#006653") }
    private val vault by lazy { Vault(applicationContext) }
    private val session by lazy { Session(this) { refresh() } }
    private var status: TextView? = null
    private var state: State? = null
    private var page = 0
    @Volatile private var epoch = 0L
    private var dialog: AlertDialog? = null
    private lateinit var column: LinearLayout
    private var pending: Pair<Int,Uri>? = null
    private var file: ByteArray? = null
    private var scanned = ""
    private val tabs = listOf(S.home,S.networks,S.share,S.audit,S.settings)
    override fun attachBaseContext(base: Context) {
        val code = base.getSharedPreferences("ui", MODE_PRIVATE).getString("lang",null)
        val config = Configuration(base.resources.configuration)
        if (code != null) config.setLocale(Locale.forLanguageTag(code))
        super.attachBaseContext(base.createConfigurationContext(config))
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
    private val manager by lazy { getSystemService(ConnectivityManager::class.java) }
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) { session.transport.cancel() }
    }
    override fun onResume() {
        super.onResume()
        manager.registerDefaultNetworkCallback(callback)
        if (state == null) login()
    }
    override fun onPause() { manager.unregisterNetworkCallback(callback); shield(); super.onPause() }
    private fun shield() {
        epoch++
        dialog?.dismiss()
        state = null
        status = null
        file?.fill(0)
        file = null
        scanned = ""
        session.stop()
        canvas()
    }
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun canvas() {
        status = null
        val root = ScrollView(this).apply {
            layoutDirection = resources.configuration.layoutDirection
            setBackgroundColor(paper)
            setOnApplyWindowInsetsListener { view, ins ->
                @Suppress("DEPRECATION")
                view.setPadding(ins.systemWindowInsetLeft,ins.systemWindowInsetTop,
                    ins.systemWindowInsetRight,ins.systemWindowInsetBottom)
                ins
            }
        }
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18),dp(22),dp(18),dp(28))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        root.addView(column)
        setContentView(root)
        label("NEXVARY  /  MESH",true)
    }
    private fun <V: View> add(view: V): V {
        column.addView(view,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = dp(10) })
        return view
    }
    private fun card(color: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(14).toFloat() }
    private fun label(value: String, title: Boolean = false) = add(TextView(this).apply {
        text = value
        textSize = if (title) 22f else 16f
        setTextColor(if (title) accent else ink)
        setPadding(dp(14),dp(12),dp(14),dp(12))
        if (title) setTypeface(null,Typeface.BOLD) else background = card(panel)
    })
    private fun say(id: Int) = label(getString(id))
    private fun field(id: Int, length: Int = 2048) = add(EditText(this).apply {
        hint = getString(id)
        setTextColor(ink)
        setHintTextColor(ink)
        background = card(panel)
        setPadding(dp(14),dp(14),dp(14),dp(14))
        minHeight = dp(52)
        filters = arrayOf(InputFilter.LengthFilter(length))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        isSaveEnabled = false
    })
    private fun button(name: String, action: () -> Unit) = Button(this).apply {
        text = name
        isAllCaps = false
        background = card(accent)
        setTextColor(paper)
        minHeight = dp(48)
        setPadding(dp(14),dp(8),dp(14),dp(8))
        setOnClickListener { action() }
    }
    private fun act(id: Int, action: () -> Unit) = add(button(getString(id),action))
    private fun toast(id: Int) = Toast.makeText(this,id,Toast.LENGTH_LONG).show()
    private fun confirm(message: String, action: () -> Unit) {
        dialog = AlertDialog.Builder(this).setMessage(message)
            .setNegativeButton(S.cancel,null).setPositiveButton(S.confirm) { _,_ -> action() }.create()
        dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog?.show()
    }
    private fun <T> async(storage: Boolean, job: () -> T, success: (T) -> Unit) {
        val generation = epoch
        (if (storage) disk else worker).execute {
            val result = runCatching { job() }
            runOnUiThread {
                if (epoch == generation && !isDestroyed) result.fold(success) {
                    if (storage) { shield(); say(S.vault_error) }
                    else { toast(S.failed); if (state != null) show(page) }
                }
            }
        }
    }
    private fun login() {
        canvas()
        say(S.migration)
        async(true,{ vault.exists() }) { existing ->
            val pin = field(S.pin,12).apply {
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                transformationMethod = PasswordTransformationMethod.getInstance()
            }
            act(if (existing) S.unlock else S.create) {
                val input = pin.text.toString()
                pin.text.clear()
                if (!input.matches(Regex("[0-9]{6,12}"))) { toast(S.pin); return@act }
                canvas()
                say(S.wait_label)
                async(true,{
                    if (!existing) vault.create(input) to true else {
                        val old = vault.read()
                        val now = System.currentTimeMillis()
                        when {
                            old.gate.locked(now) -> old to false
                            !old.check(input) -> vault.save(old.copy(gate = old.gate.reject(now))) to false
                            else -> vault.save(old.copy(gate = Gate()).event(Event.OPENED)) to true
                        }
                    }
                }) { (record,ok) ->
                    if (ok) { state = record; resumePicker() }
                    else { toast(if (record.gate.locked(System.currentTimeMillis())) S.locked else S.failed); login() }
                }
            }
            language()
        }
    }
    private fun update(next: State) {
        canvas()
        say(S.wait_label)
        async(true,{ vault.save(next) }) { state = it; show(page) }
    }
    private fun language() {
        act(S.language) {
            prefs.edit().putString("lang",if (resources.configuration.locales[0].language == "ar") "en" else "ar").apply()
            recreate()
        }
    }
    private fun show(index: Int) {
        val record = state ?: return
        page = index
        canvas()
        val config = resources.configuration
        val perLine = when {
            config.screenWidthDp / config.fontScale >= 610 -> 5
            config.screenWidthDp / config.fontScale >= 310 -> 3
            else -> 2
        }
        tabs.withIndex().chunked(perLine).forEach { group ->
            val row = add(LinearLayout(this))
            for ((i,id) in group) {
                val tab = button(getString(id)) { show(i) }.apply {
                    setPadding(dp(4),dp(8),dp(4),dp(8))
                    isSelected = i == index
                    if (isSelected) {
                        setTextColor(accent)
                        background = card(panel)
                        setTypeface(null,Typeface.BOLD)
                    }
                }
                row.addView(tab,LinearLayout.LayoutParams(0,-2,1f).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                })
            }
        }
        label(getString(tabs[page]),true)
        when (page) {
            0 -> {
                status = say(S.status)
                act(S.networks) { show(1) }
                say(S.intro)
                label(getString(S.reader),true)
                request(false)
                refresh()
            }
            1 -> networks()
            2 -> { request(true); identity(record) }
            3 -> {
                say(S.checks)
                label(getString(S.retention,record.days))
                act(S.change_days) {
                    val choices = arrayOf("7","30","90","365")
                    dialog = AlertDialog.Builder(this).setTitle(S.change_days).setItems(choices) { _,i ->
                        confirm(getString(S.retention,choices[i].toInt())) {
                            update(record.copy(days = choices[i].toInt()))
                        }
                    }.create()
                    dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    dialog?.show()
                }
                label(diagnostics(retained(record.events,System.currentTimeMillis(),record.days)))
                act(S.export) { picker(3) }
                act(S.clear) { confirm(getString(S.clear)) { update(record.copy(events = emptyList())) } }
            }
            4 -> {
                language()
                act(S.theme) { prefs.edit().putBoolean("dark",!dark).apply(); recreate() }
                say(S.migration)
                act(S.import_backup) { picker(4) }
                act(S.export_backup) { picker(5) }
                label(getString(S.about),true)
                label("NEXVARY Privacy Mesh 1.1.0\nNexvary Inc.")
                for (url in links) add(button(url.removePrefix("mailto:")) {
                    confirm(getString(S.leave) + "\n" + url) {
                        runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) }.onFailure { toast(S.failed) }
                    }
                })
            }
        }
        act(S.lock) { shield(); login() }
    }
    private val links = listOf("https://github.com/nexvary/NEXVARY-Privacy-Mesh","https://nexvary.com/",
        "https://nexvary.net/","https://github.com/nexvary","https://x.com/Nexvary",
        "https://www.youtube.com/@NexvaryInc","https://www.facebook.com/share/14p9krEn5ij/","mailto:info@nexvary.com")
    private fun refresh() {
        val view = status ?: return
        async(false,{
            when {
                getSystemService(ConnectivityManager::class.java).activeNetwork == null -> S.offline
                session.port() != null -> S.circuit
                session.started -> S.starting
                else -> S.status
            }
        }) { if (status === view) view.setText(it) }
    }
    private fun networks() {
        status = say(S.status)
        refresh()
        act(S.start) { runCatching { session.start(); refresh() }.onFailure { toast(S.failed) } }
        act(S.stop) { session.stop(); refresh() }
        say(S.external)
        val result = label("I2P · 4444\nHyphanet · 8888\nZeroNet · 43110")
        act(S.probe) {
            result.setText(S.wait_label)
            async(false,{ listOf(4444,8888,43110).map { probe(it) } }) { results ->
                result.text = listOf("I2P","Hyphanet","ZeroNet").zip(results).joinToString("\n") { (name,out) ->
                    name + " · " + getString(when (out) {
                        Probe.HTTP -> S.http
                        Probe.ABSENT -> S.absent
                        Probe.TIMEOUT -> S.timeout
                        Probe.UNKNOWN -> S.unknown
                    })
                }
                refresh()
            }
        }
    }
    private fun request(post: Boolean) {
        val address = field(S.address).apply { textDirection = View.TEXT_DIRECTION_LTR }
        val message = if (post && file == null) field(S.message,8192) else null
        if (post) {
            say(S.manual)
            if (file == null) act(S.pick) { picker(1) }
            else {
                label(getString(S.chosen) + " " + file?.size)
                act(S.cancel) { file?.fill(0); file = null; show(2) }
            }
        }
        act(if (post) S.send else S.open) {
            val target = Policy.classify(address.text.toString())
            val bytes = if (post) file ?: message?.text?.toString()?.toByteArray() else null
            if (target == null || (post && (bytes == null || bytes.isEmpty()))) {
                toast(S.failed)
                return@act
            }
            val binary = post && file != null
            val summary = when {
                binary -> getString(S.chosen) + " " + bytes?.size
                post -> message?.text.toString()
                else -> ""
            }
            confirm("${target.route} · ${if (post) "POST" else "GET"}\n${target.uri}\n$summary") {
                val generation = epoch
                val network = manager.activeNetwork
                if (network == null) { toast(S.offline); return@confirm }
                canvas()
                say(S.busy)
                act(S.cancel) { epoch++; session.transport.cancel(); show(page) }
                async(false,{
                    val port = if (target.route == Route.TOR) session.port() else null
                    session.transport.run(target,port,bytes,binary) {
                        generation == epoch && network == manager.activeNetwork && (target.route != Route.TOR || (port != null && session.port() == port))
                    }
                }) { result ->
                    if (binary) { bytes?.fill(0); file = null }
                    val next = requireNotNull(state).event(Event.REQUEST)
                    async(true,{ vault.save(next) }) {
                        state = it
                        canvas()
                        label(target.uri.host,true)
                        label(result)
                        act(S.home) { show(0) }
                        act(S.lock) { shield(); login() }
                    }
                }
            }
        }
    }
    private fun identity(record: State) {
        say(S.identity)
        label(record.id + "\n" + Backup.fingerprint(record.id))
        val qr = add(ImageView(this).apply {
            contentDescription = getString(S.qr_label)
            adjustViewBounds = true
            maxHeight = dp(210)
        })
        async(false,{
            val matrix = QRCodeWriter().encode("nexvary:identity:" + record.id,BarcodeFormat.QR_CODE,320,320)
            Bitmap.createBitmap(IntArray(320*320) { if (matrix[it%320,it/320]) Color.BLACK else Color.WHITE },
                320,320,Bitmap.Config.ARGB_8888)
        }) { qr.setImageBitmap(it) }
        act(S.rotate) {
            confirm(getString(S.rotate)) { update(record.copy(id = Backup.identity()).event(Event.ROTATED)) }
        }
        val name = field(S.name,40)
        val id = field(S.contact,529).apply { setText(scanned) }
        act(S.qr) { picker(2) }
        act(S.save) {
            val key = name.text.toString().trim()
            val value = runCatching { Backup.normalize(id.text.toString()) }.getOrNull()
            if (key.isBlank() || value == null || key.any { it.isISOControl() } || record.contacts.any { it.id == value } || record.contacts.size >= 250) toast(S.failed)
            else {
                scanned = ""
                update(record.copy(contacts = record.contacts + Contact(key,value,System.currentTimeMillis(),false)).event(Event.CONTACT))
            }
        }
        act(S.compare) {
            val candidate = runCatching { Backup.normalize(id.text.toString()) }.getOrNull()
            val found = record.contacts.find { it.name == name.text.toString().trim() && it.id == candidate }
            if (found == null) toast(S.mismatch)
            else confirm(getString(S.match) + "\n" + Backup.fingerprint(found.id) + "\n" + getString(S.verify)) {
                update(record.copy(contacts = record.contacts.map {
                    if (it.id == found.id) it.copy(verified = true) else it
                }).event(Event.CONTACT))
            }
        }
        record.contacts.forEach {
            label(it.name + "\n" + it.id + "\n" + Backup.fingerprint(it.id) +
                if (it.verified) " · " + getString(S.local_check) else "")
        }
    }
    private fun picker(code: Int) {
        val intent = Intent(if (code == 3 || code == 5) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_LOCAL_ONLY,true)
        intent.type = when (code) { 2 -> "image/*"; 3,5 -> "text/plain"; else -> "*/*" }
        if (code == 5) intent.putExtra(Intent.EXTRA_TITLE,"mesh.nxb1")
        if (code == 3) intent.putExtra(Intent.EXTRA_TITLE,"mesh-counts.txt")
        runCatching { startActivityForResult(intent,code) }.onFailure { toast(S.failed) }
    }
    @Deprecated("Framework activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        val uri = data?.data
        if (resultCode == RESULT_OK && uri?.scheme == "content") pending = requestCode to uri
    }
    private fun resumePicker() {
        val selection = pending
        if (selection == null) { show(page); return }
        pending = null
        val (code,uri) = selection
        if (code == 4 || code == 5) { backupScreen(uri,code == 4); return }
        val report = requireNotNull(state).let { diagnostics(retained(it.events,System.currentTimeMillis(),it.days)) }
        async(false,{
            if (code == 3) {
                requireNotNull(contentResolver.openOutputStream(uri,"wt")).use { it.write(report.toByteArray()) }
                return@async ByteArray(0) to ""
            }
            val bytes = requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(n > 0 && out.size() + n <= 1048576)
                    out.write(buffer,0,n)
                }
                out.toByteArray()
            }
            require(bytes.isNotEmpty())
            if (code == 1) return@async bytes to ""
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            require(w in 1..2048 && h in 1..2048)
            val pixels = IntArray(w*h)
            requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size)).getPixels(pixels,0,w,0,0,w,h)
            val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w,h,pixels)))
            val value = QRCodeReader().decode(bitmap).text
            ByteArray(0) to Backup.normalize(value)
        }) { (bytes,value) ->
            if (code == 1) file = bytes
            if (code == 2) scanned = value
            if (code == 3) toast(S.done)
            show(if (code == 3) 3 else 2)
        }
    }

    private fun backupScreen(uri: Uri, importing: Boolean) {
        val current = requireNotNull(state)
        canvas()
        say(S.migration)
        val secret = field(S.passphrase,128).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            transformationMethod = PasswordTransformationMethod.getInstance()
        }
        act(if (importing) S.import_backup else S.export_backup) {
            val pass = CharArray(secret.length())
            TextUtils.getChars(secret.text,0,secret.length(),pass,0)
            secret.text.clear()
            if (pass.size !in 8..128) { pass.fill('\u0000'); toast(S.passphrase); return@act }
            canvas()
            say(S.wait_label)
            async(false,{
                try {
                    if (importing) {
                        val data = requireNotNull(contentResolver.openInputStream(uri)).use { input ->
                            val buffer = ByteArray(8192)
                            val out = java.io.ByteArrayOutputStream()
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                require(count > 0 && out.size() + count <= 1048576)
                                out.write(buffer,0,count)
                            }
                            out.toString("US-ASCII")
                        }
                        Backup.open(data,pass)
                    } else {
                        val data = Backup.seal(Snapshot(current.id,current.contacts),pass)
                        requireNotNull(contentResolver.openOutputStream(uri,"wt")).use { it.write(data.toByteArray()) }
                        null
                    }
                } finally { pass.fill('\u0000') }
            }) { incoming ->
                show(4)
                if (incoming == null) toast(S.done)
                else {
                    val preview = getString(S.replace) + "\n" + Backup.fingerprint(current.id) + " → " +
                        Backup.fingerprint(incoming.id) + "\n" + current.contacts.size + " → " + incoming.people.size
                    confirm(preview) { update(current.copy(id = incoming.id,contacts = incoming.people)) }
                }
            }
        }
        act(S.cancel) { show(4) }
    }
}
