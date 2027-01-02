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
        // Serialize persistent operations across Activity recreation; keep connectivity away from this lane.
        // Main-thread hint only. Never cache credentials, key handles or unlocked state.
        private var knownLogin: Pair<String?,Boolean?>? = null
        private val disk = Executors.newSingleThreadExecutor()
        private val worker by lazy { Executors.newFixedThreadPool(3) }
        private val monitor by lazy { Executors.newSingleThreadExecutor() }
    }

    private var ui: Context = this
    private var appearanceReady = false
    private var languageCode: String? = null
    private var themePreference: Boolean? = true
    private var dark = true
    private val ink get() = if (dark) 0xFFE6EDF1.toInt() else 0xFF10263B.toInt()
    private val paper get() = if (dark) 0xFF030506.toInt() else 0xFFF1F6FA.toInt()
    private val panel get() = if (dark) 0xFF101416.toInt() else 0xFFFFFFFF.toInt()
    private val accent get() = if (dark) 0xFF48FF94.toInt() else 0xFF006653.toInt()
    private val vault by lazy { Vault(applicationContext) }
    private val sessionHolder = lazy { Session(this) { runOnUiThread { invalidateRoute() } } }
    private val session get() = sessionHolder.value
    private var status: TextView? = null
    private var state: State? = null
    private var page = 0
    private var restoreY = 0
    private var contactPage = 0
    @Volatile private var epoch = 0L
    private var dialog: AlertDialog? = null
    private lateinit var column: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var dock: LinearLayout
    private var pending: Pair<Int,Uri>? = null
    private var pickingDocument = false
    private var file: ByteArray? = null
    private var scanned = ""
    private val tabs = intArrayOf(S.chats,S.networks,S.contacts_tab,S.audit,S.settings,S.calls)
    private val pageOffsets = IntArray(tabs.size)
    private val destinations = listOf(0,2,5,1,4)
    private lateinit var toolbar: LinearLayout
    private lateinit var signal: TextView
    private var backupStatus = Finding.UNKNOWN
    private val probes = ProbeHistory()
    private var gatewayView: TextView? = null
    private var diagnosticView: TextView? = null
    private var submit: Button? = null
    private var startTor: Button? = null
    private var tabsVisible = false
    private var fullyDrawn = false
    private var backupPassword: PendingPin? = null
    private var pendingPin: PendingPin? = null
    private var loginInput: EditText? = null
    private var foreground = false
    private val createdAt = System.nanoTime()
    @Volatile private var checkId = 0L
    private var requestPending = false
    private var cancelAction: (() -> Unit)? = null
    private var watched: ConnectivityManager.NetworkCallback? = null
    private val manager by lazy { getSystemService(ConnectivityManager::class.java) }

    private fun tr(id: Int, vararg args: Any): String = when (id) {
        S.migration, S.import_backup, S.export_backup, S.diag_backup -> ui.getString(id, Backup.FORMAT)
        else -> if (args.isEmpty()) ui.getString(id) else ui.getString(id,*args)
    }

    private fun renderAppearance(lang: String?, preference: Boolean?) {
        themePreference = preference
        val night = preference ?: ((resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)
        languageCode = lang
        dark = night
        appearanceReady = true
        ui = if (lang == null && night) this else {
            val config = Configuration(resources.configuration)
            if (lang != null) config.setLocale(Locale.forLanguageTag(lang))
            ContextThemeWrapper(this, if (night) R.style.MeshTheme else R.style.MeshDay).apply {
                applyOverrideConfiguration(config)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder()
                .detectDiskReads().detectDiskWrites().detectNetwork().penaltyLog().build())
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        // Edge to edge is enforced from target 35. Older versions need the explicit opt-in.
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT in 30..34) window.setDecorFitsSystemWindows(false)
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        if (Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT
            ) { back() }
        }
        page = savedInstanceState?.getInt("tab")?.takeIf { it in tabs.indices } ?: 0
        restoreY = savedInstanceState?.getInt("offset") ?: 0
        // Start the storage task before inflating the first view. Its callback runs on
        // the next main-loop turn, after resume, or is discarded on pause.
        prepareLogin()
        // Draw one opaque, non-sensitive placeholder. No spinner competing with Keystore.
        setContentView(TextView(this).apply {
            setBackgroundColor(paper)
            setTextColor(ink)
            gravity = Gravity.CENTER
            textSize = 18f
            setText(S.opening)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        })
    }

    // API 33+ uses the registered OnBackInvokedCallback in onCreate. This override
    // also handles legacy dispatch when predictive gestures are disabled.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Deprecated("Android 8–12 back dispatch")
    override fun onBackPressed() {
        back()
    }

    private fun back() {
        if (pendingPin != null) {
            shield()
            login()
            return
        }
        val cancel = cancelAction
        when {
            cancel != null -> cancel()
            state != null && tabsVisible && page == 3 -> show(4)
            state != null && tabsVisible && page != 0 -> show(0)
            else -> finish()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        // Scroll position and tab only. Re-authenticate before restoring the tab.
        outState.putInt("tab",page)
        outState.putInt("offset",if (tabsVisible) scroll.scrollY else restoreY)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        loginInput?.let { field ->
            // A locked screen contains no record. Resume with an empty credential.
            field.text.clear()
            reportLogin(field)
            return
        }
        if (!appearanceReady) {
            if (preparing != epoch) prepareLogin()
        } else login()
    }

    private var preparing = -1L
    private fun prepareLogin() {
        val ticket = epoch
        preparing = ticket
        async(true,{
            check(ticket == epoch)
            val prefs = applicationContext.getSharedPreferences("ui",MODE_PRIVATE)
            Triple(prefs.getString("lang",null), if (prefs.getBoolean("systemTheme",false)) null else prefs.getBoolean("dark",true), vault.exists())
        }) { (lang,night,existing) ->
            renderAppearance(lang,night)
            openOrPrompt(existing)
        }
    }

    override fun onPause() {
        foreground = false
        if (tabsVisible) restoreY = scroll.scrollY
        val field = loginInput
        if (field != null && state == null && dialog == null) {
            epoch++
            field.text.clear()
            field.clearFocus()
        } else shield(keepTunnel = pickingDocument && state != null)
        super.onPause()
    }

    override fun onDestroy() {
        timer.removeCallbacks(expire)
        if (sessionHolder.isInitialized()) session.stop()
        super.onDestroy()
    }

    private fun watchNetwork() {
        if (watched != null) return
        val callback = object : ConnectivityManager.NetworkCallback() {
            private var previous: Network? = null
            private fun changed(cancel: Boolean) = runOnUiThread {
                if (watched === this) {
                    if (cancel) {
                        probes.invalidate()
                        gatewayView?.setText(tr(S.expired))
                    }
                    if (cancel && sessionHolder.isInitialized()) session.transport.cancel()
                    if (cancel && peer != null) { dialog?.dismiss(); show(2); toast(S.peer_error) }
                    invalidateRoute()
                }
            }
            override fun onAvailable(network: Network) {
                val switched = previous != null && previous != network
                previous = network
                changed(switched)
            }
            override fun onLost(network: Network) { previous = null; changed(true) }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { changed(false) }
        }
        watched = callback
        monitor.execute {
            if (runCatching { manager.registerDefaultNetworkCallback(callback) }.isFailure) {
                runOnUiThread {
                    if (watched === callback) {
                        watched = null
                        invalidateRoute()
                    }
                }
            }
        }
    }

    private val timer = Handler(Looper.getMainLooper())
    private val expire = Runnable {
        if (foreground && state != null) { shield(); login() }
    }
    private fun armLock() {
        timer.removeCallbacks(expire)
        val minutes = state?.takeIf { it.appLock }?.idleMinutes ?: return
        timer.postDelayed(expire,minutes * 60000L)
    }
    override fun onUserInteraction() {
        super.onUserInteraction()
        armLock()
    }

    // Consent lasts only for the unlocked foreground session. Sensitive sub-screens
    // call canvas() independently and always start protected.
    private var allowScreenshots = false

    private fun applyCapturePolicy() {
        if (allowScreenshots && foreground && state != null && tabsVisible) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun shield(keepTunnel: Boolean = false) {
        allowScreenshots = false
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        timer.removeCallbacks(expire)
        epoch++
        backupPassword?.cancel()
        backupPassword = null
        pendingPin?.cancel()
        pendingPin = null
        dialog?.dismiss()
        dialog = null
        state = null
        status = null
        cancelAction = null
        requestPending = false
        backupStatus = Finding.UNKNOWN
        watched?.let { target -> monitor.execute { runCatching { manager.unregisterNetworkCallback(target) } } }
        watched = null
        file?.fill(0)
        file = null
        scanned = ""
        probes.invalidate()
        if (::column.isInitialized) canvas()
        if (sessionHolder.isInitialized()) {
            if (keepTunnel) session.transport.cancel() else session.stop()
        }
    }

    private fun changeAppearance(lang: String?, night: Boolean?) {
        val context = applicationContext
        disk.execute {
            context.getSharedPreferences("ui",MODE_PRIVATE).edit().putString("lang",lang)
                .putBoolean("systemTheme",night == null).putBoolean("dark",night ?: true).apply()
        }
        if (knownLogin != null) knownLogin = lang to night
        renderAppearance(lang,night)
        if (state == null) login() else show(page)
    }

    private val density by lazy { resources.displayMetrics.density }
    private fun dp(n: Int) = (n * density).toInt()
    private fun progress(message: Int) {
        say(message).accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        // Static accessible status keeps the renderer idle during expensive local work.
    }

    private val navigation = ArrayList<Button>(5)
    private var headerCount = 0

    private fun canvas(keepTabs: Boolean = false) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        stopPeer()
        val reuse = keepTabs && tabsVisible && scroll.context === ui
        if (::toolbar.isInitialized) toolbar.visibility = View.GONE
        if (!reuse) {
            navigation.clear()
            if (::dock.isInitialized) dock.removeAllViews()
            headerCount = 0
        }
        loginInput?.text?.clear()
        loginInput = null
        epoch++
        status = null
        diagnosticView = null
        submit = null
        startTor = null
        gatewayView = null
        tabsVisible = false
        cancelAction = null
        if (::scroll.isInitialized && scroll.context === ui) {
            // Only non-sensitive headings and tab buttons survive a page switch.
            column.removeViews(headerCount, column.childCount - headerCount)
            scroll.scrollTo(0,0)
            return
        }
        val frame = LinearLayout(ui).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = ui.resources.configuration.layoutDirection
            setBackgroundColor(paper)
            setOnApplyWindowInsetsListener { view, ins ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val edges = ins.getInsets(WindowInsets.Type.systemBars() or
                        WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
                    view.setPadding(edges.left,edges.top,edges.right,edges.bottom)
                }
                ins
            }
        }
        column = LinearLayout(ui).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16),dp(8),dp(16),dp(24))
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        }
        scroll = ScrollView(ui).apply { addView(column) }
        dock = LinearLayout(ui).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(panel)
        }
        toolbar = LinearLayout(ui).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8),dp(6),dp(8),dp(6))
            visibility = View.GONE
        }
        frame.addView(toolbar,LinearLayout.LayoutParams(-1,-2))
        frame.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        frame.addView(dock,LinearLayout.LayoutParams(-1,-2))
        setContentView(frame)
        // PhoneWindow needs its decor installed before looking up the insets controller.
        // A warm recreation can reach this path without ever drawing the placeholder.
        if (Build.VERSION.SDK_INT >= 30) {
            val bars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (dark) 0 else bars,bars)
        }

    }
    private fun <V: View> add(view: V): V {
        column.addView(view,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin = dp(10) })
        return view
    }
    private val yellow get() = if (dark) 0xFFFFF449.toInt() else 0xFF695900.toInt()
    private fun card(color: Int) = GradientDrawable().apply {
        if (dark && color == panel) {
            orientation = GradientDrawable.Orientation.TOP_BOTTOM
            colors = intArrayOf(0xFF171F22.toInt(),panel,0xFF080A0C.toInt())
        } else setColor(color)
        setStroke(dp(1), if (dark) 0xFF47555C.toInt() else 0xFF667681.toInt())
        cornerRadius = dp(14).toFloat()
    }

    private fun Button.symbol(id: Int, above: Boolean = false) {
        val icon = when (id) {
            S.chats -> R.drawable.chat42
            S.contacts_tab -> R.drawable.people42
            S.calls -> R.drawable.phone42
            S.home -> R.drawable.mesh_home
            S.networks -> R.drawable.mesh_networks
            S.share, S.send, S.quick_contacts -> R.drawable.mesh_share
            S.audit, S.route_report -> R.drawable.mesh_audit
            S.settings -> R.drawable.mesh_settings
            S.lock, S.unlock, S.create -> R.drawable.mesh_lock
            S.start -> R.drawable.mesh_start
            S.stop -> R.drawable.mesh_stop
            S.export_backup, S.import_backup -> R.drawable.mesh_backup
            S.probe, S.recheck, S.open -> R.drawable.mesh_probe
            else -> return
        }
        compoundDrawablePadding = dp(if (above) 4 else 10)
        setCompoundDrawablesRelativeWithIntrinsicBounds(if (above) 0 else icon,if (above) icon else 0,0,0)
    }
    private fun label(value: String, title: Boolean = false) = add(TextView(ui).apply {
        text = value
        textSize = if (title) 25f else 15f
        setTextColor(if (title) accent else ink)
        setPadding(dp(14),dp(12),dp(14),dp(12))
        if (title) {
            setTypeface(null,Typeface.BOLD)
            if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        } else setLineSpacing(dp(3).toFloat(),1f)
    })
    private fun say(id: Int) = label(tr(id))
    private fun field(id: Int, length: Int = 2048) = add(EditText(ui).apply {
        hint = tr(id)
        setTextColor(ink)
        setHintTextColor(ink)
        background = card(panel)
        setPadding(dp(14),dp(14),dp(14),dp(14))
        minHeight = dp(52)
        filters = arrayOf(InputFilter.LengthFilter(length))
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        isSaveEnabled = false
        imeOptions = imeOptions or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        if (Build.VERSION.SDK_INT >= 34) setAccessibilityDataSensitive(View.ACCESSIBILITY_DATA_SENSITIVE_YES)
    })
    private fun button(name: String, action: () -> Unit) = Button(ui).apply {
        text = name
        isAllCaps = false
        backgroundTintList = null
        background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x445AAB91),card(panel),null)
        setTextColor(android.content.res.ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf()),
            intArrayOf(if (dark) 0xFF96A1A8.toInt() else 0xFF596368.toInt(),accent)))
        minHeight = dp(48)
        setPadding(dp(14),dp(8),dp(14),dp(8))
        setOnClickListener { action() }
    }
    private fun act(id: Int, action: () -> Unit) = add(button(tr(id),action).apply { symbol(id) })
    private fun toast(id: Int) = Toast.makeText(this,tr(id),Toast.LENGTH_LONG).show()
    private fun confirm(message: String, action: () -> Unit) {
        dialog = AlertDialog.Builder(ui).setMessage(message)
            .setNegativeButton(tr(S.cancel),null).setPositiveButton(tr(S.confirm)) { _,_ -> action() }.create()
        dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog?.show()
    }
    private fun <T> async(storage: Boolean, job: () -> T, error: Int = S.failed, success: (T) -> Unit) {
        val generation = epoch
        (if (storage) disk else worker).execute {
            val result = runCatching { job() }
            runOnUiThread {
                if (!foreground && preparing == generation) preparing = -1L
                if (foreground && epoch == generation && !isDestroyed && !isFinishing) result.fold(success) {
                    requestPending = false
                    if (storage) {
                        shield()
                        say(S.vault_error)
                        act(S.retry) { if (appearanceReady) login() else prepareLogin() }

                    } else {
                        val message = if (error != S.network_failed) error else when (it) {
                            is javax.net.ssl.SSLException -> S.route_tls
                            is java.net.ConnectException -> S.route_refused
                            is java.io.InterruptedIOException -> S.route_timeout
                            is ResponseRejected -> S.route_response
                            else -> error
                        }
                        if (state != null) show(page)
                        if (error == S.network_failed && state != null) say(message) else toast(message)
                    }
                }
            }
        }
    }
    private fun afterDraw(view: View, action: () -> Unit) {
        val generation = epoch
        view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                view.viewTreeObserver.removeOnPreDrawListener(this)
                view.post {
                    if (foreground && generation == epoch && !isDestroyed && !isFinishing &&
                        view.isAttachedToWindow && view.isShown && view.width > 0 && view.height > 0) action()
                }
                return true
            }
        })
        view.invalidate()
    }

    private fun reportLogin(field: EditText) {
        if (fullyDrawn) return
        afterDraw(field) {
            if (!fullyDrawn && loginInput === field && field.isEnabled && field.isFocusable) {
                fullyDrawn = true
                elapsed(Phase.READY,createdAt)
                reportFullyDrawn()
            }
        }
    }

    private fun login() {
        if (knownLogin != null) return openOrPrompt(true)
        canvas()
        progress(S.opening)
        async(true,{ vault.exists() }) { openOrPrompt(it) }
    }

    private fun localized(en: String, ar: String) =
        if (ui.resources.configuration.locales[0].language == "ar") ar else en

    private fun openOrPrompt(existing: Boolean) {
        if (!existing) return loginForm(false)
        canvas()
        progress(S.opening)
        async(true,{ vault.read() }) { record ->
            if (record.appLock || record.gate.failures != 0) {
                loginForm(true)
            } else {
                knownLogin = languageCode to themePreference
                state = record
                watchNetwork()
                resumePicker()
            }
        }
    }

    private fun loginForm(existing: Boolean) {
        if (existing) knownLogin = languageCode to themePreference
        canvas()
        if (!existing) {
            label(tr(S.mesh_wordmark)).apply {
                setTextColor(accent)
                letterSpacing = .12f
                setTypeface(null,Typeface.BOLD)
            }
            label(localized("Your private space", "مساحتك الخاصة"), true).apply {
                textSize = 29f
                setPadding(0, dp(42), 0, dp(8))
            }
            label(localized("Create a local identity without a phone number or email.", "أنشئ هوية محلية دون رقم هاتف أو بريد إلكتروني."))
            label(localized("Storage is encrypted. Anyone using your unlocked device can open Mesh until you enable App Lock in Settings.",
                "التخزين مشفّر. يمكن لمن يستخدم جهازك المفتوح دخول التطبيق حتى تفعّل القفل من الإعدادات."))
            val ticket = epoch
            act(S.create) {
                if (ticket == epoch && foreground) {
                    canvas()
                    progress(S.wait_label)
                    async(true, { vault.createWithoutPin() }) { record ->
                        knownLogin = languageCode to themePreference
                        state = record
                        watchNetwork()
                        show(0)
                    }
                }
            }.apply {
                background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(accent) }
                setTextColor(paper)
            }
            language()
            return
        }
        say(S.migration)
        val pin = field(S.pin,12).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            transformationMethod = PasswordTransformationMethod.getInstance()
        }
        loginInput = pin
        act(S.unlock) {
            if (!foreground || loginInput !== pin || pendingPin != null) return@act
            val request = System.nanoTime()
            val input = measured(Phase.INPUT) {
                val value = pin.text
                try {
                    if (validPin(value)) CharArray(value.length) { value[it] } else null
                } finally { value.clear() }
            }
            if (input == null) { toast(S.pin); return@act }
            canvas()
            progress(S.wait_label)
            afterDraw(column) { elapsed(Phase.FEEDBACK,request) }
            val ticket = epoch
            val secret = PendingPin(input)
            pendingPin = secret
            val queued = System.nanoTime()
            async(true,{
                secret.consume { chars ->
                    elapsed(Phase.QUEUE,queued)
                    check(ticket == epoch)
                    vault.unlock(chars)
                }
            }) { result ->
                pendingPin = null
                when (result) {
                    is Access.Open -> {
                        measured(Phase.UI) {
                            knownLogin = languageCode to themePreference
                            state = result.record
                            armLock()
                            watchNetwork()
                            resumePicker()
                        }
                        afterDraw(column) { elapsed(Phase.VISIBLE,request) }
                    }
                    is Access.Denied -> {
                        toast(if (result.locked) S.locked else S.denied_pin)
                        loginForm(true)
                    }
                }
            }
        }
        language()
        reportLogin(pin)
    }
    private fun update(next: State, notice: Int? = null, restoring: Boolean = false) {
        canvas()
        progress(S.wait_label)
        val ticket = epoch
        async(true,{ check(ticket == epoch); vault.save(next) }) { saved ->
            state = saved
            if (restoring) backupStatus = Finding.UNKNOWN
            armLock()
            show(page)
            notice?.let { toast(it) }
        }
    }
    private fun enrollLock(record: State) {
        canvas()
        label(localized("Set up App Lock", "إعداد قفل التطبيق"), true)
        fun secretField(id: Int) = field(id,12).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            transformationMethod = PasswordTransformationMethod.getInstance()
        }
        val first = secretField(S.new_pin)
        val second = secretField(S.repeat_pin)
        val form = epoch
        act(S.confirm) {
            if (epoch != form || !foreground) return@act
            if (!validPin(first.text) || !TextUtils.equals(first.text,second.text)) {
                second.text.clear()
                toast(S.pin_mismatch)
                return@act
            }
            val secret = PendingPin(CharArray(first.length()) { first.text[it] })
            first.text.clear()
            second.text.clear()
            pendingPin = secret
            canvas()
            progress(S.wait_label)
            val ticket = epoch
            async(true, { secret.consume { chars -> check(ticket == epoch); vault.enroll(record.revision, chars) } }) {
                pendingPin = null
                state = it
                armLock()
                show(4)
            }
        }
        act(S.cancel) { show(4) }
    }

    private fun changePin(record: State) {
        canvas()
        fun entry(id: Int) = field(id,12).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            transformationMethod = PasswordTransformationMethod.getInstance()
        }
        val current = entry(S.current_pin)
        val next = entry(S.new_pin)
        val repeat = entry(S.repeat_pin)
        val form = epoch
        act(S.change_pin) {
            if (form != epoch || !foreground) return@act
            if (!validPin(current.text) || !validPin(next.text) || !TextUtils.equals(next.text,repeat.text)) {
                toast(S.pin_mismatch)
                return@act
            }
            val old = PendingPin(CharArray(current.length()) { current.text[it] })
            val replacement = PendingPin(CharArray(next.length()) { next.text[it] })
            listOf(current,next,repeat).forEach { it.text.clear() }
            pendingPin = old
            backupPassword = replacement
            canvas()
            progress(S.wait_label)
            val ticket = epoch
            async(true,{
                try {
                    old.consume { before -> replacement.consume { after ->
                        vault.changePin(record.revision,before,after) { ticket == epoch }
                    } }
                } finally { replacement.cancel() }
            }) { result ->
                shield()
                login()
                toast(when (result) {
                    is Access.Open -> S.pin_changed
                    is Access.Denied -> if (result.locked) S.locked else S.denied_pin
                })
            }
        }
        act(S.cancel) { show(4) }
    }

    private fun language() {
        act(S.language) {
            changeAppearance(if (ui.resources.configuration.locales[0].language == "ar") "en" else "ar",themePreference)
        }
    }
    private fun topBar(record: State) {
        toolbar.removeAllViews()
        toolbar.visibility = View.VISIBLE
        fun icon(drawable: Int, description: String, action: () -> Unit) {
            toolbar.addView(ImageButton(ui).apply {
                contentDescription = description
                setImageResource(drawable)
                setPadding(dp(10),dp(10),dp(10),dp(10))
                background = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x3348FF94),null,
                    GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) })
                setOnClickListener { action() }
            },dp(48),dp(48))
        }
        icon(R.drawable.people42,tr(S.identity)) { identity(record) }
        val heading = LinearLayout(ui).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
        }
        heading.addView(TextView(ui).apply {
            text = tr(tabs[page])
            setTextColor(ink)
            setTypeface(null,Typeface.BOLD)
            gravity = Gravity.CENTER
            textSize = 17f
            if (Build.VERSION.SDK_INT >= 28) isAccessibilityHeading = true
        })
        signal = TextView(ui).apply {
            textSize = 12f
            setTextColor(ink)
            background = card(panel)
            gravity = Gravity.CENTER
            setPadding(dp(4),dp(7),dp(4),dp(7))
            text = tr(S.unverified)
        }
        heading.addView(signal)
        toolbar.addView(heading,LinearLayout.LayoutParams(0,-2,1f))
        icon(R.drawable.search42,tr(S.directory_search)) { show(2); searchRequested = true }
        icon(R.drawable.more42,localized("More options","خيارات إضافية")) {
            dialog = AlertDialog.Builder(ui).setItems(arrayOf(tr(S.settings),tr(S.audit),tr(S.export_backup))) { _,which ->
                when (which) { 0 -> show(4); 1 -> show(3); 2 -> picker(5) }
            }.create()
            dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            dialog?.show()
        }
    }

    private var searchRequested = false

    private fun show(index: Int) {
        val record = state ?: return
        if (tabsVisible) pageOffsets[page] = scroll.scrollY
        if (index != page) restoreY = pageOffsets[index]
        searchRequested = false
        page = index
        canvas(keepTabs = true)
        tabsVisible = true
        if (navigation.isEmpty()) {
            val row = LinearLayout(ui)
            dock.addView(row,LinearLayout.LayoutParams(-1,-2))
            val config = ui.resources.configuration
            val compact = config.screenWidthDp / config.fontScale < 350
            for (i in destinations) {
                val id = tabs[i]
                val tab = button(tr(id)) { if (!tabsVisible || i != page) show(i) }.apply {
                    symbol(id,true)
                    contentDescription = tr(id)
                    tooltipText = tr(id)
                    if (compact) text = null
                    textSize = 11f
                    minWidth = 0
                    minimumWidth = 0
                    setPadding(0,dp(9),0,dp(9))
                }
                navigation.add(tab)
                row.addView(tab,LinearLayout.LayoutParams(0,-2,1f))
            }
            headerCount = column.childCount
        }
        navigation.forEachIndexed { i, tab ->
            val selected = destinations[i] == index
            tab.isSelected = selected
            tab.setTextColor(if (selected) accent else ink)
            tab.background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x3348FF94),
                GradientDrawable().apply {
                    setColor(if (!selected) panel else if (dark) 0xFF15382D.toInt() else paper)
                    cornerRadius = dp(18).toFloat()
                },null)
            tab.setTypeface(null,if (selected) Typeface.BOLD else Typeface.NORMAL)
        }
        topBar(record)
        refresh()
        when (page) {
            0 -> {
                directInvite(false)
                if (BuildConfig.BUILD_TYPE != "release") act(S.peer) { confirm(tr(S.peer_help)) { peerScreen(requestAccess = true) } }.apply {
                    background = card(accent)
                    setTextColor(paper)
                }
                act(S.quick_contacts) { show(2) }
                act(S.reader) {
                    canvas()
                    cancelAction = { show(0) }
                    label(tr(S.reader),true)
                    say(S.intro)
                    request(false)
                    act(S.cancel) { show(0) }
                    refresh()
                }
                refresh()
            }
            5 -> {
                directInvite(true)
                act(S.quick_contacts) { show(2) }
            }
            1 -> networks()
            2 -> {
                status = say(S.status)
                if (BuildConfig.BUILD_TYPE != "release") act(S.peer) { confirm(tr(S.peer_help)) { peerScreen(requestAccess = true) } }
                if (file != null) request(true) else act(S.send) {
                    canvas()
                    cancelAction = { show(2) }
                    label(tr(S.send),true)
                    request(true)
                    act(S.cancel) { show(2) }
                    refresh()
                }
                act(S.identity) { identity(record) }
                add(button(localized("Add contact","إضافة جهة اتصال")) { addContact(record) })
                if (scanned.isNotEmpty()) { addContact(record); return }
                contactList(record)
                refresh()
            }
            3 -> {
                label(tr(S.home_summary,record.contacts.size,record.peers.trusted.size))
                diagnosticPanel(record)
                label(tr(S.retention,record.days))
                act(S.change_days) {
                    val choices = arrayOf("7","30","90","365")
                    dialog = AlertDialog.Builder(ui).setTitle(tr(S.change_days)).setItems(choices) { _,i ->
                        confirm(tr(S.retention,choices[i].toInt())) {
                            update(record.copy(days = choices[i].toInt()))
                        }
                    }.create()
                    dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    dialog?.show()
                }
                act(S.export) { confirm(tr(S.confirm_export)) { picker(3) } }
                act(S.clear) { confirm(tr(S.clear)) { update(record.copy(events = emptyList())) } }
            }
            4 -> {
                act(S.audit) { show(3) }
                language()
                act(if (allowScreenshots) S.capture_disable else S.capture_enable) {
                    if (allowScreenshots) {
                        allowScreenshots = false
                        show(4)
                    } else {
                        val ticket = epoch
                        confirm(tr(S.capture_warning)) {
                            if (foreground && state != null && ticket == epoch) {
                                allowScreenshots = true
                                show(4)
                            }
                        }
                    }
                }
                if (record.verifier.isNotEmpty()) act(S.change_pin) { changePin(record) }
                add(button(if (record.appLock) localized("Disable App Lock", "تعطيل قفل التطبيق")
                    else localized("Enable App Lock", "تفعيل قفل التطبيق")) {
                    if (record.appLock) confirm(localized(
                        "Allow anyone using this device to open this vault without the PIN? Encryption stays on.",
                        "هل تسمح لأي شخص يستخدم الجهاز بفتح الخزنة دون الرمز؟ سيبقى التشفير مفعّلًا.")) {
                        update(record.copy(appLock = false))
                    } else if (record.verifier.isEmpty()) enrollLock(record) else update(record.copy(appLock = true))
                })
                if (record.appLock) add(button(tr(S.idle_minutes,record.idleMinutes)) {
                    val choices = listOf(5,15,30,60)
                    dialog = AlertDialog.Builder(ui).setItems(choices.map { tr(S.idle_minutes,it) }.toTypedArray()) { _,i ->
                        update(record.copy(idleMinutes = choices[i]))
                    }.create()
                    dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    dialog?.show()
                })
                act(S.theme) { changeAppearance(languageCode,!dark) }
                act(S.system_theme) { changeAppearance(languageCode,null) }.isEnabled = themePreference != null
                val backupTitle = localized("Backup and restore","النسخ الاحتياطي والاستعادة")
                add(button(backupTitle) {
                    canvas()
                    cancelAction = { show(4) }
                    label(backupTitle,true)
                    if (record.exportTime > 0) label(tr(S.last_export,
                        java.text.DateFormat.getDateTimeInstance().format(Date(record.exportTime)),record.exportBytes))
                    if (record.exportTime <= 0) say(S.no_export)
                    say(S.migration)
                    act(S.import_backup) { picker(4) }
                    act(S.export_backup) { picker(5) }
                    act(S.cancel) { show(4) }
                }.apply { symbol(S.export_backup) })
                act(S.about) {
                    canvas()
                    cancelAction = { show(4) }
                    label(tr(S.about),true)
                    label(tr(S.about_build,BuildConfig.VERSION_NAME))
                    for (url in links()) add(button(url.removePrefix("mailto:")) {
                        confirm(tr(S.leave) + "\n" + url) {
                            runCatching { startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url))) }.onFailure { toast(S.failed) }
                        }
                    })
                    act(S.cancel) { show(4) }
                }
            }
        }
        applyCapturePolicy()
        if (state?.appLock == true) act(S.lock) { shield(); login() }
        if (restoreY > 0) {
            val y = restoreY
            restoreY = 0
            val root = scroll
            val shown = epoch
            root.post { if (shown == epoch) root.scrollTo(0,y) }
        }
    }
    private fun links() = listOf("https://github.com/nexvary/NEXVARY-Privacy-Mesh","https://nexvary.com/",
        "https://nexvary.net/","https://github.com/nexvary","https://x.com/Nexvary",
        "https://www.youtube.com/@NexvaryInc","https://www.facebook.com/nexvary/","mailto:info@nexvary.com")
    private fun findLabel(value: Finding): String = tr(when(value) {
        Finding.VERIFIED -> S.diag_verified
        Finding.WARNING -> S.diag_warning
        Finding.FAILED -> S.diag_failed
        Finding.UNAVAILABLE -> S.diag_unavailable
        Finding.UNKNOWN -> S.diag_unknown
        Finding.NOT_TESTED -> S.diag_untested
    })

    private fun diagnosticPanel(record: State) {
        label(tr(S.diag_title),true)
        label(tr(S.privacy_state,record.contacts.count { it.verified },record.contacts.size))
        say(S.privacy_access)
        label(tr(S.diag_android,Build.VERSION.SDK_INT,BuildConfig.VERSION_NAME))
        label(tr(S.diag_policy),true)
        say(S.diag_rules)
        label(tr(S.diag_local),true)
        diagnosticView = say(S.wait_label).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        act(S.diag_refresh) { refresh() }
        say(S.diag_gateway)
        act(S.networks) { show(1) }
        label(tr(S.diag_protection) + " · " + findLabel(Finding.NOT_TESTED),true)
        say(S.checks)
        label(tr(S.diag_activity),true)
        val events = retained(record.events,System.currentTimeMillis(),record.days)
        label(Event.entries.joinToString("\n") { event ->
            tr(when (event) {
                Event.CREATED -> S.ev_created
                Event.OPENED -> S.ev_opened
                Event.CONTACT -> S.ev_contact
                Event.ROTATED -> S.ev_rotated
                Event.REQUEST -> S.ev_request
                Event.FAILED -> S.ev_failed
            }) + " · " + events.count { it.event == event }
        })
        refresh()
    }

    private fun diagnosticsText(sample: LocalObservation): String = with(sample) {
        val clock = java.text.DateFormat.getTimeInstance(
            java.text.DateFormat.MEDIUM,ui.resources.configuration.locales[0])
        listOf(
            tr(S.diag_time,clock.format(Date())),
            tr(S.diag_running) + " · " + findLabel(Finding.VERIFIED),
            tr(S.diag_vault) + " · " + findLabel(Finding.VERIFIED),
            tr(S.diag_access) + " · " + findLabel(permission),
            tr(S.diag_storage) + " · " + findLabel(storage),
            tr(S.diag_default) + " · " + findLabel(connectivity),
            tr(S.diag_service) + " · " + tr(when (tor) {
                TorState.FAILED -> S.tor_failed
                TorState.STOPPED -> S.tor_stopped
                TorState.CIRCUIT -> S.circuit
                TorState.STARTING -> S.starting
            }),
            tr(S.diag_circuit) + " · " + findLabel(tor.finding(online)),
            "I2P · " + findLabel(gateway(4444)),
            "Hyphanet · " + findLabel(gateway(8888)),
            "ZeroNet · " + findLabel(gateway(43110)),
            tr(S.diag_backup) + " · " + findLabel(backup)
        ).joinToString("\n")
    }

    private fun invalidateRoute() {
        submit?.isEnabled = false
        startTor?.isEnabled = false
        status?.text = tr(S.unverified)
        diagnosticView?.text = tr(S.wait_label)
        if (state != null) refresh()
    }

    private fun isOnline(): Boolean? = runCatching { manager.activeNetwork != null }.getOrNull()

    // Local state only. A scan neither starts Tor nor probes a remote host.
    private fun observe(tor: TorState, backup: Finding, values: Map<Int,Probe>): LocalObservation {
        val granted = listOf(android.Manifest.permission.INTERNET,android.Manifest.permission.ACCESS_NETWORK_STATE)
            .all { checkSelfPermission(it) == android.content.pm.PackageManager.PERMISSION_GRANTED }
        val storage = runCatching {
            if (StatFs(filesDir.path).availableBytes >= 2L * 1024 * 1024) Finding.VERIFIED else Finding.WARNING
        }.getOrDefault(Finding.UNKNOWN)
        return LocalObservation(isOnline(),tor,if (granted) Finding.VERIFIED else Finding.FAILED,storage,backup,values)
    }

    private fun torStatus() = when {
        !sessionHolder.isInitialized() -> TorState.STOPPED
        session.failed -> TorState.FAILED
        !session.started -> TorState.STOPPED
        session.port() != null -> TorState.CIRCUIT
        else -> TorState.STARTING
    }

    private fun refresh() {
        if (!tabsVisible && status == null && diagnosticView == null && submit == null) return
        val id = ++checkId
        val generation = epoch
        val backup = backupStatus
        val values = probes.current(SystemClock.elapsedRealtime())
        val full = diagnosticView != null
        val tor = torStatus()
        worker.execute {
            if (epoch != generation || id != checkId) return@execute
            val reading = if (full) runCatching { observe(tor,backup,values) }.getOrNull() else null
            val online = if (full) reading?.online else isOnline()
            runOnUiThread {
                if (epoch != generation || id != checkId || state == null) return@runOnUiThread
                if (tabsVisible) {
                    signal.text = when (online) {
                        true -> localized("Network available","الشبكة متاحة")
                        false -> tr(S.offline)
                        null -> tr(S.unverified)
                    }
                    signal.setTextColor(if (online == true) accent else yellow)
                }
                val available = online == true && watched != null
                val connection = when {
                    online == false -> S.offline
                    !available -> S.unverified
                    tor == TorState.FAILED -> S.tor_failed
                    tor == TorState.CIRCUIT -> S.circuit
                    tor == TorState.STARTING -> S.starting
                    else -> S.ready
                }
                status?.let { view ->
                    val message = if (connection == S.starting || connection == S.tor_failed)
                        tr(connection) + "\n" + torDetail() else tr(connection)
                    if (view.text != message) view.text = message
                }
                diagnosticView?.text = if (reading == null) tr(S.unverified) else diagnosticsText(reading)
                submit?.isEnabled = available
                startTor?.isEnabled = available && session.supported && !session.started
                if (full || tor == TorState.STARTING || tor == TorState.CIRCUIT) {
                    val view = diagnosticView ?: status
                    view?.postDelayed({
                        if (generation == epoch && id == checkId) refresh()
                    },if (full) 15_000L else 3_000L)
                }
            }
        }
    }

    private fun torDetail(): String {
        val phase = when (session.stage) {
            Session.Stage.IDLE -> S.tor_stopped
            Session.Stage.LOADING -> S.route_loading
            Session.Stage.BINDING -> S.route_binding
            Session.Stage.CONTROL -> S.route_control
            Session.Stage.BOOTSTRAP -> S.route_bootstrap
            Session.Stage.TUNNEL -> S.route_tunnel
            Session.Stage.READY -> if (session.port() != null) S.circuit else S.unverified
        }
        return tr(phase) + (session.progress?.let { " · $it%" } ?: "")
    }

    private fun routeReport() {
        val readings = probes.current(SystemClock.elapsedRealtime())
        val report = buildString {
            appendLine("Mesh " + BuildConfig.VERSION_NAME + " · Android API " + Build.VERSION.SDK_INT)
            appendLine("Tor · " + if (!session.supported) tr(S.tor_unsupported) else torStatus().name + " · " + torDetail())
            for ((name,port) in listOf("I2P" to 4444,"Hyphanet" to 8888,"ZeroNet" to 43110)) {
                appendLine("$name · $port · " + (readings[port]?.name ?: tr(S.unverified)))
            }
        }
        confirm(report + "\n" + tr(S.route_copy)) {
            runCatching {
                requireNotNull(getSystemService(android.content.ClipboardManager::class.java))
                    .setPrimaryClip(ClipData.newPlainText("Mesh",report))
            }.onFailure { toast(S.failed) }
        }
    }

    private fun bridgeScreen() {
        canvas()
        cancelAction = { show(1) }
        label(localized("Tor bridge","جسر تور"),true)
        label(localized("Paste one complete bridge line. Stop Tor before switching. Use public test bridges only.",
            "ألصق سطر جسر كاملًا. أوقف تور قبل التبديل. استخدم جسور اختبار عامة فقط."))
        label(localized("Supported transports","وسائل النقل المدعومة"), true)
        label("obfs4  ·  Snowflake  ·  WebTunnel").apply {
            gravity = Gravity.CENTER
            background = card(panel)
            setTextColor(accent)
        }
        val entry = field(S.contact,2049).apply {
            hint = "obfs4 · snowflake · webtunnel · IPv4"
            textDirection = View.TEXT_DIRECTION_LTR
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            imeOptions = imeOptions or android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        }
        add(button(localized("Start with bridge","تشغيل باستخدام الجسر")) {
            val line = bridgeLine(entry.text.toString())
            if (line == null) entry.error = localized("Check the bridge format","تحقّق من صيغة الجسر")
            else if (!session.started) {
                entry.text.clear()
                session.start(line)
                show(1)
            }
        })
        act(S.cancel) { entry.text.clear(); show(1) }
    }

    private fun networks() {
        status = say(S.status)
        if (!session.supported) say(S.tor_unsupported)
        startTor = act(S.start) {
            runCatching { session.start() }.onFailure { toast(S.tor_failed) }
            invalidateRoute()
        }.apply { isEnabled = false }
        add(button(localized("Connect via bridge","الاتصال عبر جسر")) {
            if (session.started) toast(S.stop) else bridgeScreen()
        })
        act(S.stop) { session.stop(); show(1) }
        if (session.usingBridge) label(localized("Bridge mode selected","تم اختيار وضع الجسور"))
        act(S.recheck) { watchNetwork(); refresh() }
        act(S.route_report) { routeReport() }
        add(button(localized("Advanced gateways","البوابات المتقدمة")) {
            canvas()
            cancelAction = { show(1) }
            act(S.cancel) { show(1) }
            gateways()
        })
        refresh()
    }

    private fun gateways() {
        say(S.route_help)
        say(S.external)
        say(S.probe_help)
        val result = label("I2P · 4444\nHyphanet · 8888\nZeroNet · 43110")
        gatewayView = result
        lateinit var probeAction: Button
        probeAction = act(S.probe) {
            val ticket = probes.invalidate()
            result.text = tr(S.wait_label)
            probeAction.isEnabled = false
            val generation = epoch
            async(false,{
                listOf(4444,8888,43110).associateWith {
                    check(generation == epoch)
                    val start = SystemClock.elapsedRealtime()
                    val observation = probe(it)
                    Triple(observation,SystemClock.elapsedRealtime() - start,Date())
                }
            }) { timings ->
                val results = timings.mapValues { it.value.first }
                probeAction.isEnabled = true
                if (!probes.record(ticket,SystemClock.elapsedRealtime(),results)) return@async
                result.text = listOf("I2P" to 4444,"Hyphanet" to 8888,"ZeroNet" to 43110).joinToString("\n") { (name,port) ->
                    name + " · " + tr(when (results.getValue(port)) {
                        Probe.HTTP -> S.http
                        Probe.ABSENT -> S.absent
                        Probe.TIMEOUT -> S.timeout
                        Probe.UNKNOWN -> S.unknown
                    }) + "\n" + tr(S.probe_timing,timings.getValue(port).second,
                        java.text.DateFormat.getTimeInstance().format(timings.getValue(port).third))
                }
                result.postDelayed({
                    if (probeAction.isEnabled && gatewayView === result && probes.current(SystemClock.elapsedRealtime()).isEmpty()) {
                        result.text = tr(S.expired)
                    }
                },30_000)
            }
        }
        refresh()
    }

    private var peer: LocalPeer? = null
    private var peerPayload: ByteArray? = null
    private var peerDeadline: Runnable? = null
    private var room: DirectRoom? = null
    private fun direct(calls: Boolean, online: Boolean = false) {
        val permissions = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 37) permissions.add(android.Manifest.permission.ACCESS_LOCAL_NETWORK)
        if (calls) {
            permissions.add(android.Manifest.permission.RECORD_AUDIO)
            permissions.add(android.Manifest.permission.CAMERA)
        }
        val required = permissions.filter { checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
        if (required.isNotEmpty()) {
            requestPermissions(required.toTypedArray(),46)
            return
        }
        canvas()
        cancelAction = { show(page) }
        progress(S.wait_label)
        async(false,{ LocalPeer(manager,getSystemService(android.net.nsd.NsdManager::class.java)) },S.peer_error) { local ->
            canvas()
            peer = local
            val ticket = epoch
            cancelAction = { show(page) }
            label(if (online) localized("Internet relay","وسيط الإنترنت") else localized("Pair devices","إقران الجهازين"),true)
            label((if (online) "TLS" else local.address.hostAddress.orEmpty())+"\n"+local.print).apply {
                textDirection = View.TEXT_DIRECTION_LTR
                setTextIsSelectable(true)
                background = card(panel)
            }
            val pin = field(S.peer_pin,96)
            val ip = field(S.peer_ip,15)
            val port = field(S.peer_port,5).apply { inputType = InputType.TYPE_CLASS_NUMBER }
            if (online) {
                ip.hint = localized("Relay IPv4","عنوان الوسيط IPv4")
                port.hint = localized("Relay TCP port","منفذ الوسيط TCP")
            }
            val user = if (online && calls) field(S.peer_ip,128).apply { hint = localized("TURN username","اسم مستخدم TURN") } else null
            val password = if (online && calls) field(S.peer_ip,256).apply {
                hint = localized("TURN password","كلمة مرور TURN")
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            } else null
            val note = label(if (online) localized("Verify fingerprints independently. Join on both devices within 90 seconds. Media uses TURN on UDP 3478 only.",
                "تحقق من البصمتين عبر قناة مستقلة. انضم من الجهازين خلال 90 ثانية. الوسائط عبر TURN فقط بمنفذ UDP 3478.") else localized("Verify both fingerprints in person. One device listens, the other connects.",
                "تحقّق من البصمتين حضوريًا. اختر الاستماع على جهاز والاتصال على الآخر."))
            var busy = false
            fun open(host: Boolean) {
                if (busy) return
                val expected = pin.text.toString().replace(" ","").uppercase(Locale.ROOT)
                val target = ip.text.toString()
                val number = port.text.toString().toIntOrNull()
                if (state?.peers?.accepts(expected) != true || expected == local.print ||
                    (!host && (number == null || number !in 1024..65535))) { toast(S.peer_error); return }
                val relay = if (online) runCatching {
                    Relay(target,requireNotNull(number),user?.text?.toString().orEmpty(),password?.text?.toString().orEmpty()).also {
                        require(!calls || it.user.isNotBlank())
                    }
                }.getOrElse { toast(S.peer_error); return } else null
                busy = true
                note.text = tr(S.wait_label)
                worker.execute {
                    val result = runCatching {
                        if (relay != null) local.relay(relay,expected) else if (host) local.listen(expected) { n -> runOnUiThread {
                            if (ticket == epoch) note.text = "Port $n"
                        }} else local.connect(target,requireNotNull(number),expected)
                    }
                    runOnUiThread {
                        if (ticket != epoch || !foreground) { monitor.execute { local.close() }; return@runOnUiThread }
                        val socket = result.getOrNull()
                        if (socket == null) { toast(S.peer_error); show(page); return@runOnUiThread }
                        val frame = scroll.parent as LinearLayout
                        scroll.visibility = View.GONE
                        val live = DirectRoom(ui,socket,calls,relay,::localized) { show(page) }
                        room = live
                        frame.addView(live.root,LinearLayout.LayoutParams(-1,0,1f))
                        live.start()
                    }
                }
            }
            if (!online) add(button(localized("Listen","استماع")) { open(true) })
            add(button(if (online) localized("Join","انضمام") else localized("Connect","اتصال")) { open(false) })
            act(S.cancel) { show(page) }
        }
    }

    private fun directInvite(calls: Boolean) {
        val title = if (calls) localized("Voice and video","الصوت والفيديو") else localized("New conversation","محادثة جديدة")
        emptyPanel(if (calls) R.drawable.phone42 else R.drawable.chat42,title,
            localized("Direct Wi-Fi · Both devices must be online. The local IP is visible to the peer. No Tor or relay. Messages disappear when you leave.",
                "واي فاي مباشر · يجب اتصال الجهازين. يرى الطرف الآخر عنوانك المحلي. لا يمر الاتصال عبر تور أو وسيط. تختفي الرسائل عند الخروج."))
        add(button(localized("Pair over Wi-Fi","إقران عبر واي فاي")) { direct(calls) }).apply {
            background = card(accent)
            setTextColor(paper)
        }
        label(localized("Internet · Your own relay sees IPs, timing and a stable pair ID. No Tor. Both devices must stay online. No chat history.",
            "الإنترنت · يرى الوسيط العناوين والتوقيت ومعرّفًا ثابتًا للزوج. دون تور. تتطلب الجلسة اتصال الطرفين ولا تحفظ المحادثات."))
        add(button(localized("Internet relay","وسيط الإنترنت")) { direct(calls,true) })
    }


    private fun stopPeer() {
        room?.let {
            (it.root.parent as? LinearLayout)?.removeView(it.root)
            scroll.visibility = View.VISIBLE
            it.close()
        }
        room = null
        peerDeadline?.let { timer.removeCallbacks(it) }
        peerDeadline = null
        peerPayload?.fill(0)
        peerPayload = null
        val active = peer ?: return
        peer = null
        dialog?.dismiss()
        active.decision.complete(false)
        monitor.execute { active.close() }
    }

    private fun peerScreen(destination: Uri? = null, outgoing: ByteArray? = null, requestAccess: Boolean = false) {
        if (BuildConfig.BUILD_TYPE == "release" || state == null || !foreground) {
            outgoing?.fill(0)
            return
        }
        if (Build.VERSION.SDK_INT >= 37 && checkSelfPermission(android.Manifest.permission.ACCESS_LOCAL_NETWORK)
            != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            outgoing?.fill(0)
            show(2)
            toast(S.peer_permission)
            // Permission UI may lock the vault. Never resume a previous transfer on grant.
            if (requestAccess) requestPermissions(arrayOf(android.Manifest.permission.ACCESS_LOCAL_NETWORK), 37)
            return
        }
        canvas()
        peerPayload = outgoing
        progress(S.wait_label)
        async(false,{ LocalPeer(manager,getSystemService(android.net.nsd.NsdManager::class.java)) },S.peer_error) { local ->
            peerPayload = null
            canvas()
            peerPayload = outgoing
            peer = local
            val ticket = epoch
            cancelAction = { show(2) }
            label(tr(S.peer),true)
            say(S.peer_help)
            if (local.hasLegacyIdentity) say(S.peer_new_identity)
            label(local.address.hostAddress.orEmpty() + "\n" + local.print.chunked(8).joinToString(" "))
                .textDirection = View.TEXT_DIRECTION_LTR
            val pin = field(S.peer_pin,96).apply { textDirection = View.TEXT_DIRECTION_LTR }
            val record = requireNotNull(state)
            val trust = record.peers
            if (trust.trusted.isNotEmpty()) act(S.peer_known) {
                val choices = trust.trusted.toList()
                dialog = AlertDialog.Builder(ui).setItems(choices.toTypedArray()) { _,i ->
                    pin.setText(choices[i])
                }.create()
                dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                dialog?.show()
            }
            if (trust.blocked.isNotEmpty()) act(S.peer_blocked) {
                val choices = trust.blocked.toList()
                dialog = AlertDialog.Builder(ui).setItems(choices.toTypedArray()) { _,i ->
                    confirm(tr(S.peer_unblock) + "\n" + choices[i]) {
                        update(record.copy(peers = trust.forget(choices[i])))
                    }
                }.create()
                dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                dialog?.show()
            }
            fun entered() = pin.text.toString().replace(" ","").uppercase(Locale.ROOT)
            act(S.peer_block) {
                val value = entered()
                if (!trust.accepts(value) || trust.blocked.size >= 32) toast(S.peer_error)
                else confirm(tr(S.peer_block) + "\n" + value) { update(record.copy(peers = trust.block(value))) }
            }
            act(S.peer_remove) {
                val value = entered()
                if (value !in trust.trusted) toast(S.peer_error)
                else confirm(tr(S.peer_remove) + "\n" + value) { update(record.copy(peers = trust.forget(value))) }
            }
            val ip = field(S.peer_ip,15).apply { textDirection = View.TEXT_DIRECTION_LTR }
            val port = field(S.peer_port,5).apply { inputType = InputType.TYPE_CLASS_NUMBER }
            val info = say(S.peer_notice)
            lateinit var discovery: Button
            discovery = act(S.discover) {
                discovery.isEnabled = false
                val fail = { runOnUiThread {
                    if (epoch == ticket) {
                        discovery.isEnabled = true
                        info.text = tr(S.peer_error)
                    }
                } }
                runCatching {
                    local.discover({ host,number ->
                        runOnUiThread {
                            if (epoch == ticket) {
                                ip.setText(host)
                                port.setText(String.format(Locale.ROOT,"%d",number))
                                discovery.isEnabled = true
                                info.text = tr(S.peer_notice)
                            }
                        }
                    },fail)
                }.onFailure { fail() }
            }
            val text = if (outgoing == null) field(S.message,8192) else null
            val name = if (outgoing != null) field(S.peer_name,120) else null
            if (outgoing == null) act(S.pick) { picker(6) }
            else label(tr(S.chosen) + " " + outgoing.size)
            if (destination == null) act(S.peer_destination) { picker(7) }
            else say(S.peer_ready)
            fun begin(sending: Boolean) {
                if (ticket != epoch || peer !== local) return
                val expected = entered()
                val host = ip.text.toString()
                val number = port.text.toString().toIntOrNull() ?: 0
                val title = name?.text?.toString()?.trim().orEmpty()
                if (!trust.accepts(expected) || expected == local.print ||
                    (sending && (host.isEmpty() || number !in 1024..65535 ||
                        (name != null && title.isEmpty()) || text?.text?.isEmpty() == true))) {
                    toast(S.peer_error)
                    return
                }
                val summary = if (sending) "$host · $number\n" + (text?.text?.toString() ?: "$title · ${requireNotNull(outgoing).size} B")
                    else tr(S.peer_receive)
                confirm(summary + "\n" + expected) {
                    if (ticket != epoch || peer !== local) return@confirm
                    val data = if (sending) outgoing ?: text?.text?.toString()?.toByteArray() else null
                    if (sending) peerPayload = null
                    peer = null
                    canvas()
                    peer = local
                    val generation = epoch
                    val status = say(S.busy).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
                    cancelAction = { show(2) }
                    act(S.cancel) { show(2) }
                    fun active() = generation == epoch && !local.decision.isCancelled
                    fun display(value: String) = runOnUiThread { if (active()) status.text = value }
                    val progress: (Int)->Unit = { value -> check(active()); display("$value%") }
                    val deadline = Runnable { if (active()) { dialog?.dismiss(); show(2); toast(S.peer_error) } }
                    peerDeadline = deadline
                    timer.postDelayed(deadline,180000)
                    async(false,{
                        try {
                            check(active())
                            var result: String? = null
                            if (sending) {
                                local.connect(host,number,expected).use {
                                    PeerChannel.send(it,title,requireNotNull(data),progress)
                                }
                            } else {
                                local.listen(expected) { display("${local.address.hostAddress} · $it") }.use { socket ->
                                    PeerChannel.receive(socket,{ offered,size ->
                                        if (offered.isNotEmpty() && destination == null) false
                                        else {
                                            runOnUiThread {
                                                if (active()) {
                                                    confirm(tr(S.peer_offer,offered.ifEmpty { tr(S.message) },size)) {
                                                        local.decision.complete(true)
                                                    }
                                                    dialog?.setOnDismissListener { local.decision.complete(false) }
                                                }
                                            }
                                            local.decision.get(55,java.util.concurrent.TimeUnit.SECONDS) && active()
                                        }
                                    },progress) { offered,bytes ->
                                        check(active())
                                        if (offered.isEmpty()) result = bytes.decodeToString(throwOnInvalidSequence = true)
                                        else {
                                            val uri = requireNotNull(destination)
                                            requireNotNull(contentResolver.openInputStream(uri)).use { check(it.read() == -1) }
                                            check(active())
                                            requireNotNull(contentResolver.openOutputStream(uri,"wt")).use { it.write(bytes) }
                                            val copy = ByteArray(bytes.size)
                                            try {
                                                requireNotNull(contentResolver.openInputStream(uri)).use {
                                                    java.io.DataInputStream(it).readFully(copy)
                                                    check(it.read() == -1 && copy.contentEquals(bytes))
                                                }
                                            } finally { copy.fill(0) }
                                        }
                                        check(active())
                                    }
                                }
                            }
                            result
                        } finally {
                            data?.fill(0)
                            local.close()
                        }
                    },S.peer_error) { received ->
                        canvas()
                        say(S.peer_done)
                        if (received != null) label(received)
                        if (expected !in trust.trusted && trust.trusted.size < 32) act(S.peer_remember) {
                            confirm(tr(S.peer_remember) + "\n" + expected) {
                                update(record.copy(peers = trust.remember(expected)))
                            }
                        }
                        act(S.share) { show(2) }
                        if (state?.appLock == true) act(S.lock) { shield(); login() }
                    }
                }
            }
            act(S.peer_send) { begin(true) }
            act(S.peer_receive) { begin(false) }
            act(S.cancel) { show(2) }
        }
    }

    private fun request(post: Boolean) {
        val address = field(S.address).apply { textDirection = View.TEXT_DIRECTION_LTR }
        val message = if (post && file == null) field(S.message,8192) else null
        if (post) {
            say(S.manual)
            if (file == null) act(S.pick) { picker(1) }
            else {
                label(tr(S.chosen) + " " + file?.size)
                act(S.cancel) { file?.fill(0); file = null; show(2) }
            }
        }
        submit = act(if (post) S.send else S.open) {
            val target = Policy.classify(address.text.toString())
            val bytes = if (post) file ?: message?.text?.toString()?.toByteArray() else null
            if (target == null || (post && (bytes == null || bytes.isEmpty()))) {
                toast(S.invalid_target)
                return@act
            }
            if (target.route == Route.TOR && torStatus() != TorState.CIRCUIT) {
                toast(S.tor_required)
                return@act
            }
            val binary = post && file != null
            val summary = when {
                binary -> tr(S.chosen) + " " + bytes?.size
                post -> message?.text.toString()
                else -> ""
            }
            confirm("${target.route} · ${if (post) "POST" else "GET"}\n${target.uri}\n$summary") {
                if (requestPending || watched == null) return@confirm
                canvas()
                val generation = epoch
                requestPending = true
                progress(S.busy)
                val transport = session.transport
                cancelAction = {
                    requestPending = false
                    epoch++
                    transport.cancel()
                    show(page)
                    toast(S.cancelled)
                }
                act(S.cancel) { cancelAction?.invoke() }
                async(false,{
                    val network = requireNotNull(manager.activeNetwork)
                    val port = if (target.route == Route.TOR) session.port() else null
                    transport.run(target,port,bytes,binary) {
                        generation == epoch && network == manager.activeNetwork && (target.route != Route.TOR || (port != null && session.port() == port))
                    }
                }, S.network_failed) { result ->
                    requestPending = false
                    cancelAction = null
                    if (binary) { bytes?.fill(0); file = null }
                    val next = requireNotNull(state).event(Event.REQUEST)
                    async(true,{ vault.save(next) }) {
                        state = it
                        canvas()
                        label(target.uri.host,true)
                        label(result)
                        act(S.home) { show(0) }
                        if (state?.appLock == true) act(S.lock) { shield(); login() }
                    }
                }
            }
        }.apply { isEnabled = false }
    }
    private fun emptyPanel(icon: Int, headline: String, detail: String) {
        add(LinearLayout(ui).apply {
            orientation = LinearLayout.VERTICAL
            background = card(panel)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20),dp(30),dp(20),dp(30))
            addView(ImageView(ui).apply { setImageResource(icon) },dp(54),dp(54))
            addView(TextView(ui).apply {
                text = headline
                gravity = Gravity.CENTER
                textSize = 19f
                setTypeface(null,Typeface.BOLD)
                setTextColor(ink)
                setPadding(0,dp(16),0,dp(6))
            })
            addView(TextView(ui).apply {
                text = detail
                gravity = Gravity.CENTER
                textSize = 14f
                setTextColor(if (dark) 0xFFB5C2CB.toInt() else ink)
            })
        })
    }

    private fun identity(record: State) {
        canvas()
        cancelAction = { show(page) }
        act(S.cancel) { show(page) }
        say(S.identity)
        val identifier = label(record.id).apply { textDirection = View.TEXT_DIRECTION_LTR }
        val qr = add(ImageView(ui).apply {
            contentDescription = tr(S.qr_label)
            adjustViewBounds = true
            maxHeight = dp(210)
        })
        async(false,{
            val matrix = QRCodeWriter().encode("nexvary:identity:" + record.id,BarcodeFormat.QR_CODE,320,320)
            ContactDirectory.fullPrint(record.id) to Bitmap.createBitmap(IntArray(320*320) { if (matrix[it%320,it/320]) Color.BLACK else Color.WHITE },
                320,320,Bitmap.Config.ARGB_8888)
        }) { (print,bitmap) ->
            identifier.text = tr(S.identity_lines,record.id,print)
            qr.setImageBitmap(bitmap)
        }
        act(S.rotate) {
            confirm(tr(S.rotate)) {
                canvas()
                progress(S.wait_label)
                async(false,{ Backup.identity() }) { update(record.copy(id = it,peers = PeerTrust(blocked = record.peers.blocked)).event(Event.ROTATED)) }
            }
        }
    }

    private fun addContact(record: State) {
        canvas()
        cancelAction = { show(2) }
        label(localized("Add contact","إضافة جهة اتصال"),true)
        val name = field(S.name,41)
        val id = field(S.contact,530).apply {
            textDirection = View.TEXT_DIRECTION_LTR
            setText(scanned)
            scanned = ""
        }
        act(S.qr) { picker(2) }
        act(S.save) { saveContact(record,name,id,null) }
        act(S.compare) {
            val candidate = runCatching { Backup.normalize(id.text.toString()) }.getOrNull()
            val found = record.contacts.find { it.name == name.text.toString().trim() && it.id == candidate }
            if (found == null) id.error = tr(S.mismatch) else compareContact(record,found)
        }
        act(S.cancel) { show(2) }
    }

    private fun contactList(record: State) {
        label(tr(S.directory,record.contacts.size),true)
        if (record.contacts.isEmpty()) {
            say(S.directory_empty)
            return
        }
        val locale = ui.resources.configuration.locales[0]
        val pendingIndex = say(S.wait_label)
        async(false,{
            ContactDirectory(record.contacts,locale) to record.contacts.associate { it.id to Backup.fingerprint(it.id) }
        }) { (index,prints) ->
            pendingIndex.visibility = View.GONE
            directory(record,index,prints)
        }
    }

    private fun saveContact(record: State, name: EditText, id: EditText, old: Contact?) {
        if (old == null && record.contacts.size >= 250) {
            id.error = tr(S.directory_full)
            return
        }
        val entry = try {
            ContactDirectory.proposed(record.id,record.contacts,name.text.toString(),id.text.toString(),old)
        } catch (_: IllegalArgumentException) {
            id.error = tr(S.directory_invalid)
            return
        }
        val save = {
            scanned = ""
            val next = if (old == null) record.contacts + entry
                else record.contacts.map { if (it.id == old.id) entry else it }
            update(record.copy(contacts = next).event(Event.CONTACT))
        }
        val warnings = mutableListOf<String>()
        if (old != null && old.id != entry.id) warnings += tr(S.directory_changed)
        if (ContactDirectory.nameConflict(record.contacts,entry,old)) warnings += tr(S.directory_duplicate)
        if (warnings.isEmpty()) save()
        else confirm(warnings.joinToString("\n") + "\n" + entry.name + "\n\u2066" +
            ContactDirectory.fullPrint(entry.id) + "\u2069",save)
    }

    private fun compareContact(record: State, person: Contact) {
        confirm(tr(S.match) + "\n" + person.name + "\n" + tr(S.directory_check) +
            "\n\u2066" + ContactDirectory.fullPrint(person.id) + "\u2069\n" + tr(S.verify)) {
            markContact(record,person,true)
        }
    }

    private fun markContact(record: State, person: Contact, compared: Boolean) {
        update(record.copy(contacts = record.contacts.map {
            if (it.id == person.id) it.copy(verified = compared) else it
        }).event(Event.CONTACT))
    }

    private fun deleteContacts(record: State, selected: Set<String>, prints: Map<String,String>) {
        val ids = selected.toSet()
        val names = record.contacts.filter { it.id in ids }.joinToString("\n") {
            it.name + " · \u2066" + prints.getValue(it.id) + "\u2069"
        }
        confirm(tr(S.directory_confirm,ids.size) + "\n" + names) {
            update(record.copy(contacts = ContactDirectory.remove(record.contacts,ids)).event(Event.CONTACT))
        }
    }

    private fun contactDetails(record: State, person: Contact, prints: Map<String,String>) {
        canvas()
        cancelAction = { show(page) }
        label(tr(S.directory_details),true)
        label(person.name)
        label(person.id).textDirection = View.TEXT_DIRECTION_LTR
        label(ContactDirectory.fullPrint(person.id)).textDirection = View.TEXT_DIRECTION_LTR
        say(if (person.verified) S.local_check else S.directory_unchecked)
        val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM,
            java.text.DateFormat.SHORT,ui.resources.configuration.locales[0])
        label(tr(S.directory_created, if (person.created > 0) date.format(Date(person.created)) else tr(S.diag_unknown)))
        act(S.compare) { compareContact(record,person) }
        if (person.verified) act(S.directory_revoke) {
            confirm(tr(S.directory_revoke)) { markContact(record,person,false) }
        }
        say(S.directory_limits)
        val name = field(S.name,41).apply { setText(person.name) }
        val id = field(S.contact,530).apply { textDirection = View.TEXT_DIRECTION_LTR; setText(person.id) }
        act(S.directory_edit) { saveContact(record,name,id,person) }
        act(S.directory_remove) { deleteContacts(record,setOf(person.id),prints) }
        act(S.cancel) { show(page) }
    }

    private fun directory(record: State, index: ContactDirectory, prints: Map<String,String>) {
        val search = field(S.directory_search,512)
        if (searchRequested) {
            searchRequested = false
            search.requestFocus()
            search.post { if (search.isAttachedToWindow) scroll.scrollTo(0,search.top) }
        }
        val selected = mutableSetOf<String>()
        var newest = true
        var verified: Boolean? = null
        lateinit var render: (Boolean) -> Unit
        val order = act(S.directory_alpha) {
            newest = !newest
            render(true)
        }
        val filter = act(S.directory_all) {
            verified = when (verified) { null -> true; true -> false; false -> null }
            render(true)
        }
        val summary = say(S.directory_all).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE }
        val previous = act(S.previous) { contactPage--; render(false) }
        // Rebind at most ten rows. No view or selection survives a page switch or lock.
        var found = emptyList<Contact>()
        val size = minOf(10,record.contacts.size)
        val rows = List(size) { rowIndex ->
            val row = add(LinearLayout(ui).apply { gravity = Gravity.CENTER_VERTICAL; background = card(panel) })
            val box = CheckBox(ui).apply { isSaveEnabled = false }
            val details = button(tr(S.directory_details)) {
                val position = contactPage * size + rowIndex
                found.getOrNull(position)?.let { person ->
                    contactDetails(record,person,prints)
                }
            }.apply {
                background = null
                setTextColor(ink)
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
            }
            row.addView(box,LinearLayout.LayoutParams(dp(48),dp(48)))
            row.addView(details,LinearLayout.LayoutParams(0,-2,1f))
            Triple(row,box,details)
        }
        val next = act(S.next) { contactPage++; render(false) }
        val delete = add(button(tr(S.directory_delete,0)) { deleteContacts(record,selected,prints) })
        fun selectionChanged() {
            delete.visibility = if (selected.isEmpty()) View.GONE else View.VISIBLE
            delete.text = tr(S.directory_delete,selected.size)
        }
        render = { reset ->
            order.text = tr(if (newest) S.directory_alpha else S.directory_newest)
            filter.text = tr(S.directory_filter,tr(when (verified) {
                null -> S.directory_all
                true -> S.local_check
                false -> S.directory_unchecked
            }))
            if (reset) {
                selected.clear()
                contactPage = 0
            }
            found = index.find(search.text.toString(),verified,newest)
            val last = (found.size - 1).coerceAtLeast(0) / rows.size
            contactPage = contactPage.coerceIn(0,last)
            summary.text = if (found.isEmpty()) tr(S.directory_none)
                else tr(S.directory_count,found.size,contactPage+1,last+1)
            previous.visibility = if (contactPage > 0) View.VISIBLE else View.GONE
            next.visibility = if (contactPage < last) View.VISIBLE else View.GONE
            rows.forEachIndexed { i,(row,box,details) ->
                val person = found.getOrNull(contactPage * rows.size + i)
                row.visibility = if (person == null) View.GONE else View.VISIBLE
                if (person != null) {
                    val print = prints.getValue(person.id)
                    box.contentDescription = tr(S.directory_select,person.name,print)
                    box.setOnCheckedChangeListener(null)
                    box.isChecked = person.id in selected
                    box.setOnCheckedChangeListener { _, checked ->
                        if (checked) selected.add(person.id) else selected.remove(person.id)
                        selectionChanged()
                    }
                    details.text = tr(S.contact_lines,person.name,"\u2066$print\u2069",
                        tr(if (person.verified) S.local_check else S.directory_unchecked))
                }
            }
            selectionChanged()
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { render(true) }
        })
        render(false)
    }

    private fun picker(code: Int) {
        val intent = Intent(if (code == 3 || code == 5 || code == 7) Intent.ACTION_CREATE_DOCUMENT else Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_LOCAL_ONLY,true)
        intent.type = when (code) { 2 -> "image/*"; 3,5 -> "text/plain"; else -> "*/*" }
        if (code == 7) { intent.type = "application/octet-stream"; intent.putExtra(Intent.EXTRA_TITLE,"mesh-received.bin") }
        if (code == 5) intent.putExtra(Intent.EXTRA_TITLE,"mesh.nxb1")
        if (code == 3) intent.putExtra(Intent.EXTRA_TITLE,"mesh-counts.txt")
        pickingDocument = true
        runCatching { startActivityForResult(intent,code) }.onFailure {
            pickingDocument = false
            toast(S.failed)
        }
    }
    @Deprecated("Framework activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        pickingDocument = false
        val uri = data?.data
        if (resultCode == RESULT_OK && uri?.scheme == "content") pending = requestCode to uri
    }
    private fun resumePicker() {
        val selection = pending
        if (selection == null) { show(page); return }
        pending = null
        val (code,uri) = selection
        if (code == 7) { peerScreen(uri); return }
        if (code == 4 || code == 5) { backupScreen(uri,code == 4); return }
        val record = requireNotNull(state)
        val backup = backupStatus
        val tor = torStatus()
        val generation = epoch
        async(false,{
            if (code == 3) {
                val report = observe(tor,backup,emptyMap()).report(Build.VERSION.SDK_INT,
                    retained(record.events,System.currentTimeMillis(),record.days))
                check(generation == epoch)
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
            if (code == 1 || code == 6) return@async bytes to ""
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            val w = bounds.outWidth
            val h = bounds.outHeight
            require(w in 1..2048 && h in 1..2048)
            val pixels = IntArray(w*h)
            requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size)).getPixels(pixels,0,w,0,0,w,h)
            val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(w,h,pixels)))
            val value = QRCodeReader().decode(bitmap).text
            ByteArray(0) to Backup.qrIdentity(value)
        }, S.file_failed) { (bytes,value) ->
            if (code == 6) { peerScreen(outgoing = bytes); return@async }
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
        val repeat = if (importing) null else field(S.pass_repeat,128).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            transformationMethod = PasswordTransformationMethod.getInstance()
        }
        if (!importing) {
            label(tr(S.export_count,current.contacts.size))
            val feedback = say(S.pass_short)
            secret.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun afterTextChanged(s: Editable?) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    feedback.text = tr(when (backupAdvice(s)) {
                        BackupAdvice.SHORT -> S.pass_short
                        BackupAdvice.PATTERN -> S.pass_pattern
                        BackupAdvice.MEDIUM -> S.pass_medium
                        BackupAdvice.LONG -> S.pass_long
                    })
                }
            })
        }
        val form = epoch
        act(if (importing) S.import_backup else S.export_backup) {
            if (epoch != form || !foreground) return@act
            if (repeat != null && !TextUtils.equals(secret.text,repeat.text)) {
                repeat.text.clear()
                repeat.error = tr(S.pass_mismatch)
                return@act
            }
            repeat?.text?.clear()
            val pass = CharArray(secret.length())
            TextUtils.getChars(secret.text,0,secret.length(),pass,0)
            secret.text.clear()
            if (pass.size !in 8..128) { pass.fill('\u0000'); toast(S.passphrase); return@act }
            canvas()
            progress(S.wait_label)
            val generation = epoch
            if (!importing) backupStatus = Finding.UNKNOWN
            val credential = PendingPin(pass)
            backupPassword = credential
            if (importing) {
                cancelAction = { credential.cancel(); backupPassword = null; show(4) }
                act(S.cancel) { cancelAction?.invoke() }
            }
            async(false,{
                credential.consume { password ->
                    check(generation == epoch)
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
                        check(generation == epoch)
                        Triple(Backup.open(data,password),Finding.UNKNOWN,data.length)
                    } else {
                        val data = Backup.seal(Snapshot(current.id,current.contacts),password)
                        check(generation == epoch)
                        val encoded = data.toByteArray()
                        // CREATE_DOCUMENT should be fresh. Refuse providers returning existing data.
                        requireNotNull(contentResolver.openInputStream(uri)).use { check(it.read() == -1) }
                        check(generation == epoch)
                        requireNotNull(contentResolver.openOutputStream(uri,"wt")).use { it.write(encoded) }
                        val readback = checkBackupCopy(encoded, { contentResolver.openInputStream(uri) }) { actual ->
                            generation == epoch &&
                                Backup.open(actual,password) == Snapshot(current.id,current.contacts)
                        }
                        Triple(null,readback,encoded.size)
                    }
                }
            }, S.backup_failed) { (incoming,readback,size) ->
                backupPassword = null
                if (incoming == null) {
                    backupStatus = readback
                    if (readback == Finding.VERIFIED)
                        update(current.copy(exportTime = System.currentTimeMillis(),exportBytes = size),S.verify_backup)
                    else {
                        show(4)
                        val warning = if (readback == Finding.FAILED) S.backup_damaged else S.backup_warning
                        dialog = AlertDialog.Builder(ui).setMessage(tr(warning))
                            .setPositiveButton(android.R.string.ok,null).create()
                        dialog?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        dialog?.show()
                    }
                } else {
                    show(4)
                    val preview = listOf(
                        tr(S.replace),
                        tr(S.restore_current,current.contacts.size) + "\n\u2066" +
                            ContactDirectory.fullPrint(current.id) + "\u2069",
                        tr(S.restore_incoming,incoming.people.size) + "\n\u2066" +
                            ContactDirectory.fullPrint(incoming.id) + "\u2069"
                    ).joinToString("\n\n")
                    confirm(preview) { update(current.restored(incoming),S.restore_done,restoring = true) }
                }
            }
        }
        act(S.cancel) { show(4) }
    }
}
