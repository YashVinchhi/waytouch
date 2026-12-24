package com.yash.remotecontrol

import android.graphics.BitmapFactory
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val udpSocket by lazy { DatagramSocket() }
    private val authToken = "yash-remote-2026"
    private val udpMagic = 0x59415348

    private lateinit var feedback: FeedbackManager
    private lateinit var tvHostBadge: TextView
    private lateinit var tvServicesStatus: TextView
    private lateinit var panelTrackpad: View
    private lateinit var panelApps: View
    private lateinit var panelServices: View
    private lateinit var panelKeyboard: View
    private lateinit var servicesContainer: LinearLayout
    private lateinit var tabButtons: List<Button>

    private var currentHost: String = "192.168.1.5"
    private var cachedHost: String = ""
    private var cachedAddress: InetAddress? = null

    private var currentTab = 0
    private var lastX = 0f
    private var lastY = 0f
    private var lastTickTime = 0L
    private var lastVolumeUpTime = 0L

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }

        val prefs = getSharedPreferences("rc_prefs", Context.MODE_PRIVATE)
        feedback = FeedbackManager(this).apply {
            sfxEnabled = prefs.getBoolean("sfx_enabled", true)
        }

        currentHost = prefs.getString("host", "192.168.1.5") ?: "192.168.1.5"
        tvHostBadge = findViewById(R.id.tvHostBadge)
        tvHostBadge.text = "PC: $currentHost"
        tvServicesStatus = findViewById(R.id.tvServicesStatus)

        panelTrackpad = findViewById(R.id.panelTrackpad)
        panelApps = findViewById(R.id.panelApps)
        panelServices = findViewById(R.id.panelServices)
        panelKeyboard = findViewById(R.id.panelKeyboard)
        servicesContainer = findViewById(R.id.servicesContainer)

        val tabTrackpad = findViewById<Button>(R.id.tabTrackpad)
        val tabApps = findViewById<Button>(R.id.tabApps)
        val tabServices = findViewById<Button>(R.id.tabServices)
        val tabKeyboard = findViewById<Button>(R.id.tabKeyboard)
        tabButtons = listOf(tabTrackpad, tabApps, tabServices, tabKeyboard)

        tabTrackpad.attachPressAnimation()
        tabApps.attachPressAnimation()
        tabServices.attachPressAnimation()
        tabKeyboard.attachPressAnimation()

        tabTrackpad.setOnClickListener { showTab(0, it) }
        tabApps.setOnClickListener {
            showTab(1, it)
            refreshApps()
        }
        tabServices.setOnClickListener {
            showTab(2, it)
            refreshServices()
        }
        tabKeyboard.setOnClickListener { showTab(3, it) }

        val btnSfxToggle = findViewById<ImageButton>(R.id.btnSfxToggle)
        btnSfxToggle.setImageResource(if (feedback.sfxEnabled) R.drawable.ic_volume_on else R.drawable.ic_volume_off)
        btnSfxToggle.attachPressAnimation()
        btnSfxToggle.setOnClickListener {
            feedback.sfxEnabled = !feedback.sfxEnabled
            prefs.edit().putBoolean("sfx_enabled", feedback.sfxEnabled).apply()
            btnSfxToggle.setImageResource(if (feedback.sfxEnabled) R.drawable.ic_volume_on else R.drawable.ic_volume_off)
            if (feedback.sfxEnabled) feedback.playTap(it)
        }

        val btnSettings = findViewById<ImageButton>(R.id.btnSettings).apply { attachPressAnimation() }
        btnSettings.setOnClickListener {
            feedback.playTap(it)
            showSettingsDialog(prefs)
        }

        val btnUnlock = findViewById<Button>(R.id.btnUnlock).apply { attachPressAnimation() }
        btnUnlock.setOnClickListener {
            feedback.playTap(it)
            saveHost()
            authenticateAndUnlock(it)
        }

        val trackpad = findViewById<TrackpadView>(R.id.trackpadView)
        trackpad.setOnTouchListener { _, event ->
            trackpad.onTrackpadTouch(event)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    saveHost()
                    lastX = event.x
                    lastY = event.y
                    feedback.playTick()
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ((event.x - lastX) * 1.4f).roundToInt().coerceIn(-127, 127)
                    val dy = ((event.y - lastY) * 1.4f).roundToInt().coerceIn(-127, 127)
                    lastX = event.x
                    lastY = event.y
                    if (dx != 0 || dy != 0) {
                        sendUdp(1, dx, dy, 0)
                        val now = System.currentTimeMillis()
                        if (now - lastTickTime > 48L) {
                            lastTickTime = now
                            feedback.playTick()
                        }
                    }
                }
            }
            true
        }

        findViewById<Button>(R.id.btnLeftClick).setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(80L)
                        .setInterpolator(DecelerateInterpolator()).start()
                    feedback.playTap(v)
                    saveHost()
                    sendUdp(2, 0, 0, 1)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140L)
                        .setInterpolator(OvershootInterpolator(2.2f)).start()
                    sendUdp(2, 0, 0, 0)
                    true
                }
                else -> false
            }
        }
        findViewById<Button>(R.id.btnRightClick).apply {
            attachPressAnimation()
            setOnClickListener {
                feedback.playRightClick(it)
                saveHost()
                sendUdp(3, 0, 0, 2)
            }
        }

        val etType = findViewById<EditText>(R.id.etType)
        val btnSendText = findViewById<Button>(R.id.btnSendText).apply { attachPressAnimation() }
        val sendTextAction = {
            saveHost()
            val txt = etType.text.toString()
            if (txt.isNotEmpty()) {
                feedback.playSuccess(btnSendText)
                postJson("/type", JSONObject().put("text", txt))
                etType.setText("")
            } else {
                feedback.playError(btnSendText)
                shakeView(etType)
            }
        }
        btnSendText.setOnClickListener { sendTextAction() }
        etType.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendTextAction()
                true
            } else {
                false
            }
        }

        setupApps()
        setupKeyboard()
        findViewById<Button>(R.id.btnRefreshServices).apply {
            attachPressAnimation()
            setOnClickListener {
                feedback.playTap(it)
                saveHost()
                refreshServices()
            }
        }

        val work = PeriodicWorkRequestBuilder<ServiceCheckWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "service_check", ExistingPeriodicWorkPolicy.KEEP, work
        )
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP && event?.repeatCount == 0) {
            val now = System.currentTimeMillis()
            if (now - lastVolumeUpTime <= 450L) {
                lastVolumeUpTime = 0L
                val unlockBtn = findViewById<View>(R.id.btnUnlock)
                feedback.playTap(unlockBtn)
                saveHost()
                authenticateAndUnlock(unlockBtn)
                return true
            }
            lastVolumeUpTime = now
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        super.onDestroy()
        feedback.release()
    }

    private fun saveHost() {
        getSharedPreferences("rc_prefs", Context.MODE_PRIVATE)
            .edit().putString("host", currentHost.trim()).apply()
    }

    private fun showSettingsDialog(prefs: android.content.SharedPreferences) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(56, 32, 56, 16)
        }
        val lblHost = TextView(this).apply {
            text = "PC IP Address"
            textSize = 13f
            setTextColor(0xFF7A8194.toInt())
        }
        val etHostInput = EditText(this).apply {
            setText(currentHost)
            hint = "e.g. 192.168.1.5"
            isSingleLine = true
        }
        val lblPass = TextView(this).apply {
            text = "PC Unlock Password (optional)"
            textSize = 13f
            setTextColor(0xFF7A8194.toInt())
            setPadding(0, 24, 0, 0)
        }
        val etPassInput = EditText(this).apply {
            setText(prefs.getString("pc_pass", ""))
            hint = "Leave blank to keep unchanged"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
        }
        layout.addView(lblHost)
        layout.addView(etHostInput)
        layout.addView(lblPass)
        layout.addView(etPassInput)

        AlertDialog.Builder(this)
            .setTitle("PC Connection Settings")
            .setView(layout)
            .setPositiveButton("Save") { _, _ ->
                val newHost = etHostInput.text.toString().trim()
                if (newHost.isNotEmpty()) {
                    currentHost = newHost
                    cachedAddress = null
                    tvHostBadge.text = "PC: $currentHost"
                    saveHost()
                }
                val newPass = etPassInput.text.toString()
                if (newPass.isNotEmpty()) {
                    prefs.edit().putString("pc_pass", newPass).apply()
                }
                feedback.playSuccess()
                Toast.makeText(this, "Settings saved", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel") { _, _ -> feedback.playTap() }
            .show()
    }

    private fun showTab(idx: Int, triggerView: View? = null) {
        if (idx == currentTab) return
        currentTab = idx
        feedback.playTabSwitch(triggerView)

        tabButtons.forEachIndexed { i, btn ->
            val active = i == idx
            btn.backgroundTintList = ColorStateList.valueOf(
                if (active) 0xFF1976D2.toInt() else 0xFF1D212D.toInt()
            )
            btn.setTextColor(if (active) 0xFFFFFFFF.toInt() else 0xFFA0A8BC.toInt())
        }

        val panels = listOf(panelTrackpad, panelApps, panelServices, panelKeyboard)
        panels.forEachIndexed { i, panel ->
            if (i == idx) {
                panel.visibility = View.VISIBLE
                panel.alpha = 0f
                panel.translationY = 18f
                panel.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(200L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            } else {
                panel.visibility = View.GONE
            }
        }
    }

    private fun authenticateAndUnlock(triggerView: View) {
        val pass = getSharedPreferences("rc_prefs", Context.MODE_PRIVATE).getString("pc_pass", "") ?: ""
        if (pass.isEmpty()) {
            feedback.playError(triggerView)
            Toast.makeText(this, "Set PC password in Settings first", Toast.LENGTH_SHORT).show()
            return
        }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    feedback.playUnlock(triggerView)
                    postJson("/unlock", JSONObject().put("password", pass))
                    Toast.makeText(this@MainActivity, "Unlocking PC...", Toast.LENGTH_SHORT).show()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    feedback.playError(triggerView)
                }
            })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock PC")
            .setSubtitle("Verify fingerprint to send password")
            .setNegativeButtonText("Cancel")
            .build()
        prompt.authenticate(info)
    }

    private fun setupApps() {
        // Dynamic apps are loaded via refreshApps() when opening the Apps tab.
    }

    private fun refreshApps() {
        val host = currentHost.trim()
        val container = findViewById<LinearLayout>(R.id.appsContainer)
        io.execute {
            try {
                val conn = (URL("http://$host:9877/apps").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3000
                    setRequestProperty("X-Auth-Token", authToken)
                }
                val body = conn.inputStream.bufferedReader().readText()
                val arr = JSONArray(body)
                runOnUiThread {
                    container.removeAllViews()
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val name = obj.getString("name")
                        val cmd = obj.getString("cmd")
                        val icon = obj.optString("icon", "")
                        addAppCard(container, name, cmd, icon)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Apps load error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun addAppCard(container: LinearLayout, name: String, cmd: String, iconName: String) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_surface_card)
            setPadding(28, 22, 28, 22)
            attachPressAnimation()
            setOnClickListener {
                feedback.playSuccess(it)
                saveHost()
                postJson(
                    "/launch",
                    JSONObject().put("cmd", cmd),
                    onSuccess = {
                        runOnUiThread {
                            Toast.makeText(this@MainActivity, "Launching $name", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onError = { err ->
                        runOnUiThread {
                            Toast.makeText(this@MainActivity, "Launch failed: $err", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        }
        val ivIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_apps)
            layoutParams = LinearLayout.LayoutParams(84, 84).apply {
                marginEnd = 24
            }
        }
        if (iconName.isNotEmpty()) {
            val host = currentHost.trim()
            io.execute {
                try {
                    val conn = (URL("http://$host:9877/app-icon?name=$iconName").openConnection() as HttpURLConnection).apply {
                        connectTimeout = 2500
                        setRequestProperty("X-Auth-Token", authToken)
                    }
                    if (conn.responseCode == 200) {
                        val bmp = BitmapFactory.decodeStream(conn.inputStream)
                        if (bmp != null) {
                            runOnUiThread { ivIcon.setImageBitmap(bmp) }
                        }
                    }
                } catch (_: Exception) {}
            }
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val tvName = TextView(this).apply {
            text = name
            setTextColor(0xFFF4F6FB.toInt())
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        val tvCmd = TextView(this).apply {
            text = cmd
            setTextColor(0xFF8A93A8.toInt())
            textSize = 12f
        }
        textCol.addView(tvName)
        textCol.addView(tvCmd)

        val tvLaunch = TextView(this).apply {
            text = "Launch →"
            setTextColor(0xFF64B5F6.toInt())
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        card.addView(ivIcon)
        card.addView(textCol)
        card.addView(tvLaunch)

        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 12 }
        container.addView(card, lp)
    }

    private fun setupKeyboard() {
        val container = findViewById<LinearLayout>(R.id.keyboardContainer)
        var chordMode = false
        val chordKeys = mutableListOf<String>()

        val chordBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_surface_card)
            setPadding(20, 16, 20, 16)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }
        val tvChordPreview = TextView(this).apply {
            text = "Tap keys to type, or enable Chord Mode"
            setTextColor(0xFF94A3B8.toInt())
            textSize = 12f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnChordToggle = Button(this).apply {
            text = "Chord: OFF"
            textSize = 11f
            isAllCaps = false
            setTextColor(0xFFF8FAFC.toInt())
            setBackgroundResource(R.drawable.bg_input)
            backgroundTintList = ColorStateList.valueOf(0xFF1A2030.toInt())
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                96
            ).apply { marginEnd = 8 }
            attachPressAnimation()
        }
        val btnSendChord = Button(this).apply {
            text = "Send"
            textSize = 11f
            isAllCaps = false
            setTextColor(0xFF0B0E14.toInt())
            setBackgroundResource(R.drawable.bg_input)
            backgroundTintList = ColorStateList.valueOf(0xFF38BDF8.toInt())
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                96
            )
            attachPressAnimation()
        }

        fun updateChordUi() {
            btnChordToggle.text = if (chordMode) "Chord: ON" else "Chord: OFF"
            btnChordToggle.backgroundTintList = ColorStateList.valueOf(
                if (chordMode) 0xFF10B981.toInt() else 0xFF1A2030.toInt()
            )
            btnChordToggle.setTextColor(
                if (chordMode) 0xFF0B0E14.toInt() else 0xFFF8FAFC.toInt()
            )
            btnSendChord.visibility = if (chordMode && chordKeys.isNotEmpty()) View.VISIBLE else View.GONE
            tvChordPreview.text = if (!chordMode) {
                "Tap keys to send directly"
            } else if (chordKeys.isEmpty()) {
                "Tap multiple keys (e.g. Ctrl, K, O)"
            } else {
                chordKeys.joinToString(" + ")
            }
        }

        btnChordToggle.setOnClickListener {
            feedback.playTap(it)
            chordMode = !chordMode
            if (!chordMode) chordKeys.clear()
            updateChordUi()
        }
        btnSendChord.setOnClickListener {
            if (chordKeys.isNotEmpty()) {
                feedback.playSuccess(it)
                saveHost()
                postJson("/key", JSONObject().put("key", chordKeys.joinToString("+")))
                chordKeys.clear()
                updateChordUi()
            }
        }

        chordBar.addView(tvChordPreview)
        chordBar.addView(btnChordToggle)
        chordBar.addView(btnSendChord)
        container.addView(chordBar)

        fun addSection(title: String, keys: List<Pair<String, String>>, columns: Int = 4, accent: Int = 0xFF1A2030.toInt()) {
            val header = TextView(this).apply {
                text = title.uppercase()
                setTextColor(0xFF64748B.toInt())
                textSize = 11f
                letterSpacing = 0.12f
                setPadding(4, 18, 4, 8)
            }
            container.addView(header)

            keys.chunked(columns).forEach { rowKeys ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = 8 }
                }
                rowKeys.forEach { (label, combo) ->
                    val btn = Button(this).apply {
                        text = label
                        textSize = 12f
                        isAllCaps = false
                        setTextColor(0xFFE2E8F0.toInt())
                        setBackgroundResource(R.drawable.bg_input)
                        if (accent != 0xFF1A2030.toInt() && accent != 0xFF232734.toInt()) {
                            backgroundTintList = ColorStateList.valueOf(accent)
                        }
                        setPadding(4, 0, 4, 0)
                        layoutParams = LinearLayout.LayoutParams(0, 108, 1f).apply {
                            marginEnd = 6
                        }
                        attachPressAnimation()
                        setOnClickListener {
                            feedback.playTap(it)
                            if (chordMode) {
                                if (chordKeys.contains(combo)) chordKeys.remove(combo) else chordKeys.add(combo)
                                updateChordUi()
                            } else {
                                saveHost()
                                postJson("/key", JSONObject().put("key", combo))
                            }
                        }
                    }
                    row.addView(btn)
                }
                container.addView(row)
            }
        }

        val liveInput = EditText(this).apply {
            hint = "Tap here to type with phone keyboard..."
            setHintTextColor(0xFF7A8194.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            textSize = 14f
            setBackgroundResource(R.drawable.bg_input)
            setPadding(32, 24, 32, 24)
            imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 12 }
        }
        var ignoreChange = false
        liveInput.addTextChangedListener(object : TextWatcher {
            private var prevText = ""
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                prevText = s?.toString() ?: ""
            }
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (ignoreChange || s == null) return
                val newText = s.toString()
                var prefix = 0
                val minLen = minOf(prevText.length, newText.length)
                while (prefix < minLen && prevText[prefix] == newText[prefix]) {
                    prefix++
                }
                val toDelete = prevText.length - prefix
                val toAdd = newText.substring(prefix)
                if (toDelete > 0 || toAdd.isNotEmpty()) {
                    saveHost()
                    repeat(toDelete) {
                        postJson("/key", JSONObject().put("key", "backspace"))
                    }
                    if (toAdd.isNotEmpty()) {
                        postJson("/type", JSONObject().put("text", toAdd))
                    }
                }
            }
            override fun afterTextChanged(s: Editable?) {
                if (!ignoreChange && s != null && s.length > 40) {
                    ignoreChange = true
                    s.clear()
                    ignoreChange = false
                }
            }
        })
        liveInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE) {
                saveHost()
                postJson("/key", JSONObject().put("key", "enter"))
                ignoreChange = true
                liveInput.setText("")
                ignoreChange = false
                true
            } else false
        }
        liveInput.setOnClickListener {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showSoftInput(liveInput, InputMethodManager.SHOW_IMPLICIT)
        }
        container.addView(liveInput)

        addSection(
            "COMMON SHORTCUTS",
            listOf(
                "Copy\nCtrl+C" to "ctrl+c",
                "Paste\nCtrl+V" to "ctrl+v",
                "Cut\nCtrl+X" to "ctrl+x",
                "Undo\nCtrl+Z" to "ctrl+z",
                "Redo\nCtrl+Y" to "ctrl+y",
                "All\nCtrl+A" to "ctrl+a",
                "Save\nCtrl+S" to "ctrl+s",
                "Close\nCtrl+W" to "ctrl+w",
                "New Tab\nCtrl+T" to "ctrl+t",
                "Reopen\nCtrl+⇧+T" to "ctrl+shift+t",
                "Switch\nAlt+Tab" to "alt+tab",
                "Desktop\nWin+D" to "super+d"
            ),
            columns = 4,
            accent = 0xFF1E3A5F.toInt()
        )

        addSection(
            "MODIFIERS & LOCKS",
            listOf(
                "Ctrl" to "ctrl",
                "Shift" to "shift",
                "Alt" to "alt",
                "Super/Win" to "super",
                "Fn" to "fn",
                "CapsLock" to "capslock",
                "NumLock" to "numlock"
            ),
            columns = 4,
            accent = 0xFF2B2F3C.toInt()
        )

        addSection(
            "NAVIGATION & EDITING",
            listOf(
                "Esc" to "esc",
                "Tab" to "tab",
                "Enter" to "enter",
                "Space" to "space",
                "Bksp" to "backspace",
                "Delete" to "delete",
                "Insert" to "insert",
                "PrtSc" to "prtsc",
                "Home" to "home",
                "End" to "end",
                "PgUp" to "pageup",
                "PgDn" to "pagedown",
                "←" to "left",
                "↑" to "up",
                "↓" to "down",
                "→" to "right"
            ),
            columns = 4
        )

        addSection(
            "FUNCTION KEYS (F1 – F12)",
            (1..12).map { "F$it" to "f$it" },
            columns = 4
        )
    }

    private fun refreshServices() {
        val host = currentHost.trim()
        tvServicesStatus.visibility = View.VISIBLE
        tvServicesStatus.text = "Loading services from $host..."
        io.execute {
            try {
                val conn = (URL("http://$host:9877/services").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3000
                    setRequestProperty("X-Auth-Token", authToken)
                }
                val body = conn.inputStream.bufferedReader().readText()
                val arr = JSONArray(body)
                runOnUiThread {
                    servicesContainer.removeAllViews()
                    if (arr.length() == 0) {
                        tvServicesStatus.visibility = View.VISIBLE
                        tvServicesStatus.text = "No services reported by daemon"
                    } else {
                        tvServicesStatus.visibility = View.GONE
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            val name = obj.getString("name")
                            val unit = obj.getString("unit")
                            val running = obj.getBoolean("running")
                            addServiceRow(name, unit, running, i)
                        }
                    }
                    feedback.playSuccess()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    tvServicesStatus.visibility = View.VISIBLE
                    tvServicesStatus.text = "Could not reach $host:9877\n${e.message}"
                    feedback.playError()
                }
            }
        }
    }

    private fun addServiceRow(name: String, unit: String, running: Boolean, index: Int) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundResource(R.drawable.bg_surface_card)
            setPadding(28, 22, 28, 22)
            alpha = 0f
            translationY = 24f
        }
        val tv = TextView(this).apply {
            text = "$name\n${if (running) "● RUNNING" else "● STOPPED"}"
            setTextColor(if (running) 0xFF66BB6A.toInt() else 0xFFEF5350.toInt())
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btn = Button(this).apply {
            text = if (running) "Stop" else "Start"
            backgroundTintList = ColorStateList.valueOf(
                if (running) 0xFFC62828.toInt() else 0xFF2E7D32.toInt()
            )
            setTextColor(0xFFFFFFFF.toInt())
            attachPressAnimation()
            setOnClickListener {
                feedback.playTap(it)
                postJson("/service", JSONObject().put("unit", unit).put("action", if (running) "stop" else "start"))
                servicesContainer.postDelayed({ refreshServices() }, 1200)
            }
        }
        row.addView(tv)
        row.addView(btn)
        val lp = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = 16 }
        servicesContainer.addView(row, lp)

        row.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(index * 45L)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun View.attachPressAnimation() {
        setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate()
                        .scaleX(0.94f)
                        .scaleY(0.94f)
                        .setDuration(80L)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate()
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(140L)
                        .setInterpolator(OvershootInterpolator(2.2f))
                        .start()
                }
            }
            false
        }
    }

    private fun shakeView(view: View) {
        view.animate().cancel()
        view.translationX = 0f
        view.animate()
            .translationX(14f)
            .setDuration(45L)
            .withEndAction {
                view.animate()
                    .translationX(-14f)
                    .setDuration(45L)
                    .withEndAction {
                        view.animate()
                            .translationX(0f)
                            .setDuration(45L)
                            .start()
                    }
                    .start()
            }
            .start()
    }

    private fun sendUdp(type: Int, x: Int, y: Int, state: Int) {
        val host = currentHost.trim()
        io.execute {
            try {
                if (host != cachedHost || cachedAddress == null) {
                    cachedHost = host
                    cachedAddress = InetAddress.getByName(host)
                }
                val buf = ByteBuffer.allocate(10).order(ByteOrder.BIG_ENDIAN)
                    .putInt(udpMagic)
                    .put(type.toByte())
                    .putShort(x.toShort())
                    .putShort(y.toShort())
                    .put(state.toByte())
                    .array()
                udpSocket.send(DatagramPacket(buf, buf.size, cachedAddress, 9876))
            } catch (_: Exception) {}
        }
    }

    private fun postJson(
        path: String,
        json: JSONObject,
        onSuccess: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        val host = currentHost.trim()
        io.execute {
            try {
                val conn = (URL("http://$host:9877$path").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 3000
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("X-Auth-Token", authToken)
                }
                conn.outputStream.write(json.toString().toByteArray())
                val code = conn.responseCode
                if (code in 200..299) {
                    onSuccess?.invoke()
                } else {
                    val errBody = conn.errorStream?.bufferedReader()?.readText()?.trim().orEmpty()
                    onError?.invoke(if (errBody.isNotEmpty()) "HTTP $code: $errBody" else "HTTP $code")
                }
            } catch (e: Exception) {
                onError?.invoke(e.message ?: "network error")
            }
        }
    }
}
