package com.yash.remotecontrol

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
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
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val iconPool = Executors.newFixedThreadPool(4)
    private val faviconCache = ConcurrentHashMap<String, Bitmap>()
    private val udpSocket by lazy { DatagramSocket() }
    private val authToken = "yash-remote-2026"
    private val udpMagic = 0x59415348

    private lateinit var feedback: FeedbackManager
    private lateinit var statusDot: View
    private lateinit var tvHostBadge: TextView
    private lateinit var tvConnectionState: TextView
    private lateinit var tvAppsStatus: TextView
    private lateinit var tvServicesStatus: TextView
    private lateinit var panelTrackpad: View
    private lateinit var panelApps: View
    private lateinit var panelServices: View
    private lateinit var panelKeyboard: View
    private lateinit var appsContainer: LinearLayout
    private lateinit var servicesContainer: LinearLayout

    private lateinit var tabContainers: List<LinearLayout>
    private lateinit var tabIcons: List<ImageView>
    private lateinit var tabLabels: List<TextView>

    private var currentHost: String = "192.168.1.5"
    private var cachedHost: String = ""
    private var cachedAddress: InetAddress? = null

    private var currentTab = 0
    private var lastTickTime = 0L
    private var lastVolumeUpTime = 0L

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(Intent(this, PhoneControlService::class.java))
        } else {
            startService(Intent(this, PhoneControlService::class.java))
        }

        val prefs = getSharedPreferences("rc_prefs", Context.MODE_PRIVATE)
        feedback = FeedbackManager(this).apply {
            sfxEnabled = prefs.getBoolean("sfx_enabled", true)
        }

        currentHost = prefs.getString("host", "192.168.1.5") ?: "192.168.1.5"
        statusDot = findViewById(R.id.statusDot)
        tvHostBadge = findViewById(R.id.tvHostBadge)
        tvConnectionState = findViewById(R.id.tvConnectionState)
        tvAppsStatus = findViewById(R.id.tvAppsStatus)
        tvServicesStatus = findViewById(R.id.tvServicesStatus)

        tvHostBadge.text = currentHost

        panelTrackpad = findViewById(R.id.panelTrackpad)
        panelApps = findViewById(R.id.panelApps)
        panelServices = findViewById(R.id.panelServices)
        panelKeyboard = findViewById(R.id.panelKeyboard)
        appsContainer = findViewById(R.id.appsContainer)
        servicesContainer = findViewById(R.id.servicesContainer)

        setupNavigation()
        setupHeaderActions(prefs)
        setupTrackpad()
        setupKeyboard()

        findViewById<Button>(R.id.btnRefreshApps).apply {
            attachPressAnimation()
            setOnClickListener {
                feedback.playTap(it)
                saveHost()
                refreshApps()
            }
        }
        findViewById<Button>(R.id.btnRefreshServices).apply {
            attachPressAnimation()
            setOnClickListener {
                feedback.playTap(it)
                saveHost()
                refreshServices()
            }
        }

        checkConnection()

        val work = PeriodicWorkRequestBuilder<ServiceCheckWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "service_check", ExistingPeriodicWorkPolicy.KEEP, work
        )
    }

    private fun setupNavigation() {
        tabContainers = listOf(
            findViewById(R.id.tabTrackpad),
            findViewById(R.id.tabApps),
            findViewById(R.id.tabServices),
            findViewById(R.id.tabKeyboard)
        )
        tabIcons = listOf(
            findViewById(R.id.iconTabTrackpad),
            findViewById(R.id.iconTabApps),
            findViewById(R.id.iconTabServices),
            findViewById(R.id.iconTabKeyboard)
        )
        tabLabels = listOf(
            findViewById(R.id.labelTabTrackpad),
            findViewById(R.id.labelTabApps),
            findViewById(R.id.labelTabServices),
            findViewById(R.id.labelTabKeyboard)
        )

        tabContainers.forEach { it.attachPressAnimation() }
        tabContainers[0].setOnClickListener { showTab(0, it) }
        tabContainers[1].setOnClickListener {
            showTab(1, it)
            refreshApps()
        }
        tabContainers[2].setOnClickListener {
            showTab(2, it)
            refreshServices()
        }
        tabContainers[3].setOnClickListener { showTab(3, it) }

        findViewById<View>(R.id.tabTaskManager).apply {
            attachPressAnimation()
            setOnClickListener {
                feedback.playTap(it)
                val tmIntent = Intent(this@MainActivity, TaskManagerActivity::class.java).apply {
                    val sp = getSharedPreferences("rc_prefs", Context.MODE_PRIVATE)
                    putExtra("server_ip", sp.getString("host", "192.168.1.64"))
                }
                startActivity(tmIntent)
            }
        }
    }

    private fun setupHeaderActions(prefs: SharedPreferences) {
        findViewById<View>(R.id.hostStatusPill).apply {
            attachPressAnimation()
            setOnClickListener {
                feedback.playTap(it)
                showSettingsDialog(prefs)
            }
        }

        val btnSfxToggle = findViewById<ImageButton>(R.id.btnSfxToggle)
        fun updateSfxIcon() {
            btnSfxToggle.setImageResource(if (feedback.sfxEnabled) R.drawable.ic_volume_on else R.drawable.ic_volume_off)
            btnSfxToggle.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(this, if (feedback.sfxEnabled) R.color.accent_cyan else R.color.text_muted)
            )
        }
        updateSfxIcon()
        btnSfxToggle.attachPressAnimation()
        btnSfxToggle.setOnClickListener {
            feedback.sfxEnabled = !feedback.sfxEnabled
            prefs.edit().putBoolean("sfx_enabled", feedback.sfxEnabled).apply()
            updateSfxIcon()
            if (feedback.sfxEnabled) feedback.playTap(it)
        }

        findViewById<ImageButton>(R.id.btnSettings).apply {
            attachPressAnimation()
            setOnClickListener { view ->
                feedback.playTap(view)
                val popup = android.widget.PopupMenu(this@MainActivity, view)
                popup.menu.add(0, 1, 0, "Task Manager (PC Resources)")
                popup.menu.add(0, 3, 1, "AOD Mode (PC Gauges)")
                popup.menu.add(0, 2, 2, "Settings")
                popup.setOnMenuItemClickListener { item ->
                    when (item.itemId) {
                        1 -> {
                            val tmIntent = Intent(this@MainActivity, TaskManagerActivity::class.java).apply {
                                putExtra("server_ip", prefs.getString("host", "192.168.1.64"))
                            }
                            startActivity(tmIntent)
                            true
                        }
                        3 -> {
                            val aodIntent = Intent(this@MainActivity, AodActivity::class.java).apply {
                                putExtra("server_ip", prefs.getString("host", "192.168.1.64"))
                            }
                            startActivity(aodIntent)
                            true
                        }
                        2 -> {
                            showSettingsDialog(prefs)
                            true
                        }
                        else -> false
                    }
                }
                popup.show()
            }
        }

        findViewById<View>(R.id.btnUnlock).apply {
            attachPressAnimation()
            setOnClickListener {
                feedback.playTap(it)
                saveHost()
                authenticateAndUnlock(it)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupTrackpad() {
        val trackpad = findViewById<TrackpadView>(R.id.trackpadView)
        trackpad.listener = object : TrackpadView.Listener {
            override fun onTouchStart() {
                saveHost()
                feedback.playTick()
            }

            override fun onMove(dx: Int, dy: Int) {
                sendUdp(1, dx, dy, 0)
                val now = System.currentTimeMillis()
                if (now - lastTickTime > 48L) {
                    lastTickTime = now
                    feedback.playTick()
                }
            }

            override fun onScroll(delta: Int) {
                sendUdp(4, delta, 0, 0)
                val now = System.currentTimeMillis()
                if (now - lastTickTime > 64L) {
                    lastTickTime = now
                    feedback.playTick()
                }
            }

            override fun onTapClick() {
                feedback.playTap(trackpad)
                sendUdp(2, 0, 0, 2)
            }

            override fun onTwoFingerTap() {
                feedback.playRightClick(trackpad)
                sendUdp(3, 0, 0, 2)
            }
        }

        findViewById<Button>(R.id.btnLeftClick).setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(75L)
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
        val btnSendText = findViewById<View>(R.id.btnSendText).apply { attachPressAnimation() }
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
    }

    private fun checkConnection() {
        val host = currentHost.trim()
        runOnUiThread {
            setConnectionBadge(ConnectionState.CHECKING, "Checking $host...")
        }
        io.execute {
            val start = System.currentTimeMillis()
            try {
                val conn = (URL("http://$host:9877/services").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 2000
                    readTimeout = 2000
                    setRequestProperty("X-Auth-Token", authToken)
                }
                val code = conn.responseCode
                val latency = System.currentTimeMillis() - start
                runOnUiThread {
                    if (code in 200..299) {
                        setConnectionBadge(ConnectionState.ONLINE, "Connected • ${latency}ms")
                    } else {
                        setConnectionBadge(ConnectionState.OFFLINE, "HTTP $code • Tap to edit")
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    setConnectionBadge(ConnectionState.OFFLINE, "Offline • Tap to configure")
                }
            }
        }
    }

    private enum class ConnectionState { CHECKING, ONLINE, OFFLINE }

    private fun setConnectionBadge(state: ConnectionState, label: String) {
        tvConnectionState.text = label
        val dotColor = when (state) {
            ConnectionState.ONLINE -> ContextCompat.getColor(this, R.color.accent_emerald)
            ConnectionState.OFFLINE -> ContextCompat.getColor(this, R.color.accent_coral)
            ConnectionState.CHECKING -> ContextCompat.getColor(this, R.color.accent_amber)
        }
        val textColor = when (state) {
            ConnectionState.ONLINE -> ContextCompat.getColor(this, R.color.accent_emerald)
            ConnectionState.OFFLINE -> ContextCompat.getColor(this, R.color.accent_coral)
            ConnectionState.CHECKING -> ContextCompat.getColor(this, R.color.text_muted)
        }
        statusDot.backgroundTintList = ColorStateList.valueOf(dotColor)
        tvConnectionState.setTextColor(textColor)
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

    private fun showSettingsDialog(prefs: SharedPreferences) {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(16), dp(24), dp(8))
        }

        val lblHost = TextView(this).apply {
            text = "PC IP ADDRESS"
            textSize = 11f
            letterSpacing = 0.1f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
        }
        val etHostInput = EditText(this).apply {
            setText(currentHost)
            hint = "e.g. 192.168.1.5"
            isSingleLine = true
            typeface = Typeface.MONOSPACE
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
            setBackgroundResource(R.drawable.bg_input)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        val lblPass = TextView(this).apply {
            text = "PC UNLOCK PASSWORD (OPTIONAL)"
            textSize = 11f
            letterSpacing = 0.1f
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
            setPadding(0, dp(16), 0, dp(6))
        }
        val etPassInput = EditText(this).apply {
            setText(prefs.getString("pc_pass", ""))
            hint = "Leave blank to keep unchanged"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
            setBackgroundResource(R.drawable.bg_input)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }

        layout.addView(lblHost)
        layout.addView(etHostInput, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(6) })
        layout.addView(lblPass)
        layout.addView(etPassInput, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        AlertDialog.Builder(this, R.style.Theme_WayTouch_Dialog)
            .setTitle("PC Connection")
            .setView(layout)
            .setPositiveButton("Save & Connect") { _, _ ->
                val newHost = etHostInput.text.toString().trim()
                if (newHost.isNotEmpty()) {
                    currentHost = newHost
                    cachedAddress = null
                    tvHostBadge.text = currentHost
                    saveHost()
                    checkConnection()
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

        val cyan = ContextCompat.getColor(this, R.color.accent_cyan)
        val primary = ContextCompat.getColor(this, R.color.text_primary)
        val muted = ContextCompat.getColor(this, R.color.text_muted)

        tabContainers.forEachIndexed { i, container ->
            val active = i == idx
            if (active) {
                container.setBackgroundResource(R.drawable.bg_nav_active)
            } else {
                container.setBackgroundColor(0x00000000)
            }
            tabIcons[i].imageTintList = ColorStateList.valueOf(if (active) cyan else muted)
            tabLabels[i].setTextColor(if (active) primary else muted)
        }

        val panels = listOf(panelTrackpad, panelApps, panelServices, panelKeyboard)
        panels.forEachIndexed { i, panel ->
            if (i == idx) {
                panel.visibility = View.VISIBLE
                panel.alpha = 0f
                panel.translationY = 16f
                panel.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(190L)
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
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    feedback.playUnlock(triggerView)
                    postJson("/unlock", JSONObject().put("password", pass))
                    Toast.makeText(this@MainActivity, "Unlocking PC...", Toast.LENGTH_SHORT).show()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    feedback.playError(triggerView)
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock PC")
            .setSubtitle("Verify fingerprint to send password")
            .setNegativeButtonText("Cancel")
            .build()
        prompt.authenticate(info)
    }

    private fun refreshApps() {
        val host = currentHost.trim()
        tvAppsStatus.text = "Loading apps from $host..."
        io.execute {
            try {
                val conn = (URL("http://$host:9877/apps").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3000
                    setRequestProperty("X-Auth-Token", authToken)
                }
                val body = conn.inputStream.bufferedReader().readText()
                val arr = JSONArray(body)
                runOnUiThread {
                    setConnectionBadge(ConnectionState.ONLINE, "Connected • $host")
                    appsContainer.removeAllViews()
                    if (arr.length() == 0) {
                        tvAppsStatus.text = "No apps configured"
                        addEmptyState(appsContainer, "No app shortcuts found on $host.", "Retry") { refreshApps() }
                    } else {
                        tvAppsStatus.text = "${arr.length()} Apps Ready"
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            addAppCard(
                                appsContainer,
                                obj.getString("name"),
                                obj.getString("cmd"),
                                obj.optString("icon", ""),
                                i
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setConnectionBadge(ConnectionState.OFFLINE, "Offline • Tap to configure")
                    tvAppsStatus.text = "Could not reach $host"
                    appsContainer.removeAllViews()
                    addEmptyState(
                        appsContainer,
                        "Unable to load apps from $host:9877\n${e.message ?: "Connection failed"}",
                        "Retry Connection"
                    ) { refreshApps() }
                }
            }
        }
    }

    private fun addAppCard(container: LinearLayout, name: String, cmd: String, iconName: String, index: Int) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_input)
            setPadding(dp(12), dp(9), dp(12), dp(9))
            alpha = 0f
            translationY = 16f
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

        val iconBox = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_surface_card)
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply {
                marginEnd = dp(12)
            }
        }
        val ivIcon = ImageView(this).apply {
            setImageResource(R.drawable.ic_apps)
            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
        }
        iconBox.addView(ivIcon)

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
                            runOnUiThread {
                                ivIcon.layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                                ivIcon.setImageBitmap(bmp)
                            }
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
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        }
        val tvCmd = TextView(this).apply {
            text = cmd
            typeface = Typeface.MONOSPACE
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
            textSize = 11.5f
            maxLines = 1
        }
        textCol.addView(tvName)
        textCol.addView(tvCmd)

        val launchPill = TextView(this).apply {
            text = "Open ↗"
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.accent_cyan))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setBackgroundResource(R.drawable.bg_keycap_accent)
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }

        card.addView(iconBox)
        card.addView(textCol)
        card.addView(launchPill)

        container.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(7) })

        card.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(index * 35L)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun setupKeyboard() {
        val container = findViewById<LinearLayout>(R.id.keyboardContainer)
        var chordMode = false
        val chordKeys = mutableListOf<String>()

        val liveInput = EditText(this).apply {
            hint = "Tap here to type with phone keyboard..."
            setHintTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            textSize = 14f
            setBackgroundResource(R.drawable.bg_surface_card)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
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

        val chordBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundResource(R.drawable.bg_surface_card)
            setPadding(dp(14), dp(10), dp(10), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
        }
        val tvChordPreview = TextView(this).apply {
            text = "Tap keys to send, or toggle Chord Mode"
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
            typeface = Typeface.MONOSPACE
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btnChordToggle = Button(this).apply {
            text = "Chord: OFF"
            textSize = 11.5f
            isAllCaps = false
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            setBackgroundResource(R.drawable.bg_keycap)
            setPadding(dp(12), 0, dp(12), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(36)
            ).apply { marginEnd = dp(6) }
            attachPressAnimation()
        }
        val btnSendChord = Button(this).apply {
            text = "Send"
            textSize = 11.5f
            isAllCaps = false
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.obsidian_bg))
            setBackgroundResource(R.drawable.bg_input)
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(this@MainActivity, R.color.accent_cyan))
            visibility = View.GONE
            setPadding(dp(14), 0, dp(14), 0)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                dp(36)
            )
            attachPressAnimation()
        }

        fun updateChordUi() {
            btnChordToggle.text = if (chordMode) "Chord: ON" else "Chord: OFF"
            btnChordToggle.setBackgroundResource(if (chordMode) R.drawable.bg_unlock_pill else R.drawable.bg_keycap)
            btnChordToggle.setTextColor(
                ContextCompat.getColor(this, if (chordMode) R.color.accent_emerald else R.color.text_primary)
            )
            btnSendChord.visibility = if (chordMode && chordKeys.isNotEmpty()) View.VISIBLE else View.GONE
            tvChordPreview.text = if (!chordMode) {
                "Tap keys to send directly"
            } else if (chordKeys.isEmpty()) {
                "Select keys (e.g. Ctrl + Shift + T)"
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

        fun addSection(title: String, keys: List<Pair<String, String>>, columns: Int = 4, isAccent: Boolean = false) {
            val header = TextView(this).apply {
                text = title
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
                textSize = 11f
                letterSpacing = 0.14f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(4), dp(14), dp(4), dp(8))
            }
            container.addView(header)

            keys.chunked(columns).forEach { rowKeys ->
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(7) }
                }
                rowKeys.forEachIndexed { idx, (label, combo) ->
                    val btn = Button(this).apply {
                        text = label
                        textSize = 12f
                        isAllCaps = false
                        setTextColor(
                            ContextCompat.getColor(
                                this@MainActivity,
                                if (isAccent) R.color.accent_cyan else R.color.text_primary
                            )
                        )
                        setBackgroundResource(if (isAccent) R.drawable.bg_keycap_accent else R.drawable.bg_keycap)
                        setPadding(dp(4), 0, dp(4), 0)
                        layoutParams = LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                            if (idx < rowKeys.lastIndex) marginEnd = dp(7)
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
            isAccent = true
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
            columns = 4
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
        tvServicesStatus.text = "Syncing services from $host..."
        io.execute {
            try {
                val conn = (URL("http://$host:9877/services").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 3000
                    setRequestProperty("X-Auth-Token", authToken)
                }
                val body = conn.inputStream.bufferedReader().readText()
                val arr = JSONArray(body)
                runOnUiThread {
                    setConnectionBadge(ConnectionState.ONLINE, "Connected • $host")
                    servicesContainer.removeAllViews()
                    if (arr.length() == 0) {
                        tvServicesStatus.text = "No services reported"
                        addEmptyState(servicesContainer, "No services reported by daemon on $host.", "Refresh") { refreshServices() }
                    } else {
                        var runningCount = 0
                        for (i in 0 until arr.length()) {
                            if (arr.getJSONObject(i).getBoolean("running")) runningCount++
                        }
                        tvServicesStatus.text = "$runningCount / ${arr.length()} Services Running"
                        for (i in 0 until arr.length()) {
                            val obj = arr.getJSONObject(i)
                            val rawUrl = obj.optString("url", "")
                            val visitUrl = if (rawUrl.isNotEmpty()) rawUrl.replace("{host}", host) else ""
                            addServiceRow(
                                name = obj.getString("name"),
                                unit = obj.getString("unit"),
                                running = obj.getBoolean("running"),
                                port = obj.optString("port", ""),
                                since = obj.optString("since", ""),
                                visitUrl = visitUrl,
                                index = i
                            )
                        }
                    }
                    feedback.playSuccess()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setConnectionBadge(ConnectionState.OFFLINE, "Offline • Tap to configure")
                    tvServicesStatus.text = "Could not reach $host"
                    servicesContainer.removeAllViews()
                    addEmptyState(
                        servicesContainer,
                        "Could not reach $host:9877\n${e.message ?: "Connection failed"}",
                        "Retry Connection"
                    ) { refreshServices() }
                    feedback.playError()
                }
            }
        }
    }

    private fun addEmptyState(container: LinearLayout, message: String, ctaLabel: String, onCta: () -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_surface_card)
            setPadding(dp(24), dp(28), dp(24), dp(28))
        }
        val tv = TextView(this).apply {
            text = message
            gravity = Gravity.CENTER
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
            textSize = 13.5f
        }
        val btn = Button(this).apply {
            text = ctaLabel
            isAllCaps = false
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.accent_cyan))
            setBackgroundResource(R.drawable.bg_keycap_accent)
            setPadding(dp(20), 0, dp(20), 0)
            attachPressAnimation()
            setOnClickListener {
                feedback.playTap(it)
                onCta()
            }
        }
        box.addView(tv)
        box.addView(btn, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)
        ).apply { topMargin = dp(16) })

        container.addView(box, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
    }

    private fun addServiceRow(
        name: String,
        unit: String,
        running: Boolean,
        port: String,
        since: String,
        visitUrl: String,
        index: Int
    ) {
        val cardBg = GradientDrawable().apply {
            setColor(ContextCompat.getColor(this@MainActivity, R.color.obsidian_surface))
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), ContextCompat.getColor(this@MainActivity, R.color.obsidian_border))
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = cardBg
            setPadding(dp(12), dp(9), dp(10), dp(9))
            alpha = 0f
            translationY = 14f
        }

        val iconBox = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.bg_input)
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply {
                marginEnd = dp(10)
            }
        }
        val ivFavicon = ImageView(this).apply {
            setImageResource(if (visitUrl.isNotEmpty()) R.drawable.ic_globe else R.drawable.ic_terminal)
            imageTintList = ColorStateList.valueOf(ContextCompat.getColor(this@MainActivity, R.color.text_muted))
            layoutParams = LinearLayout.LayoutParams(dp(17), dp(17))
        }
        iconBox.addView(ivFavicon)
        card.addView(iconBox)

        if (running && visitUrl.isNotEmpty()) {
            loadServiceFavicon(visitUrl, ivFavicon)
        }

        val infoCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            if (visitUrl.isNotEmpty()) {
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    feedback.playTap(it)
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(visitUrl)))
                    } catch (_: Exception) {
                        feedback.playError()
                    }
                }
            }
        }

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val dotBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    if (running) R.color.accent_emerald else R.color.accent_coral
                )
            )
        }
        val dot = View(this).apply {
            background = dotBg
            layoutParams = LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(9) }
        }
        topRow.addView(dot)

        val tvName = TextView(this).apply {
            text = if (visitUrl.isNotEmpty()) "$name  ↗" else name
            setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_primary))
            textSize = 14f
            includeFontPadding = false
            setTypeface(null, Typeface.BOLD)
        }
        topRow.addView(tvName)
        infoCol.addView(topRow)

        val metaParts = mutableListOf<String>()
        if (port.isNotEmpty()) metaParts.add(":$port")
        if (running && since.isNotEmpty()) {
            val shortSince = Regex("(\\d{2}:\\d{2})").find(since)?.value ?: since
            metaParts.add("Up $shortSince")
        } else if (!running) {
            metaParts.add("Stopped")
        }
        if (metaParts.isNotEmpty()) {
            val tvMeta = TextView(this).apply {
                text = metaParts.joinToString("  •  ")
                typeface = Typeface.MONOSPACE
                setTextColor(ContextCompat.getColor(this@MainActivity, R.color.text_secondary))
                textSize = 11f
                includeFontPadding = false
                setPadding(dp(17), dp(2), 0, 0)
            }
            infoCol.addView(tvMeta)
        }
        card.addView(infoCol)

        val btnBg = GradientDrawable().apply {
            setColor(if (running) 0xFF281218.toInt() else 0xFF0E2920.toInt())
            cornerRadius = dp(10).toFloat()
            setStroke(dp(1), if (running) 0xFF7F1D1D.toInt() else 0xFF065F46.toInt())
        }
        val toggleBtn = TextView(this).apply {
            text = if (running) "Stop" else "Start"
            textSize = 11.5f
            includeFontPadding = false
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = btnBg
            setTextColor(
                ContextCompat.getColor(
                    this@MainActivity,
                    if (running) R.color.accent_coral else R.color.accent_emerald
                )
            )
            isClickable = true
            isFocusable = true
            attachPressAnimation()
            setOnClickListener {
                feedback.playTap(it)
                text = "..."
                postJson("/service", JSONObject().put("unit", unit).put("action", if (running) "stop" else "start"))
                servicesContainer.postDelayed({ refreshServices() }, 1200)
            }
        }
        card.addView(toggleBtn, LinearLayout.LayoutParams(dp(54), dp(32)).apply { marginStart = dp(10) })

        servicesContainer.addView(card, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(6) })

        card.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(index * 40L)
            .setDuration(200L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun loadServiceFavicon(visitUrl: String, target: ImageView) {
        val cached = faviconCache[visitUrl]
        if (cached != null) {
            target.imageTintList = null
            target.layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
            target.setImageBitmap(cached)
            return
        }
        iconPool.execute {
            val bmp = fetchFaviconBitmap(visitUrl) ?: return@execute
            faviconCache[visitUrl] = bmp
            runOnUiThread {
                target.imageTintList = null
                target.layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
                target.setImageBitmap(bmp)
            }
        }
    }

    private fun fetchFaviconBitmap(baseUrl: String): Bitmap? {
        val candidates = LinkedHashSet<String>()
        try {
            val parsed = URL(baseUrl)
            val origin = if (parsed.port != -1) {
                "${parsed.protocol}://${parsed.host}:${parsed.port}"
            } else {
                "${parsed.protocol}://${parsed.host}"
            }
            val htmlConn = (parsed.openConnection() as HttpURLConnection).apply {
                connectTimeout = 1800
                readTimeout = 1800
                instanceFollowRedirects = true
            }
            if (htmlConn.responseCode in 200..299) {
                val contentType = htmlConn.contentType.orEmpty()
                if (contentType.contains("html", ignoreCase = true) || contentType.isEmpty()) {
                    val buf = ByteArray(16384)
                    val read = htmlConn.inputStream.read(buf)
                    if (read > 0) {
                        val html = String(buf, 0, read)
                        val linkRegex = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
                        val relRegex = Regex("""rel\s*=\s*["']([^"']*icon[^"']*)["']""", RegexOption.IGNORE_CASE)
                        val hrefRegex = Regex("""href\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        for (match in linkRegex.findAll(html)) {
                            val tag = match.value
                            if (relRegex.containsMatchIn(tag)) {
                                val href = hrefRegex.find(tag)?.groupValues?.getOrNull(1)?.trim()
                                if (!href.isNullOrEmpty() && !href.endsWith(".svg", ignoreCase = true)) {
                                    try {
                                        candidates.add(URL(parsed, href).toString())
                                    } catch (_: Exception) {}
                                }
                            }
                        }
                    }
                }
            }
            candidates.add("$origin/favicon.ico")
            candidates.add("$origin/favicon.png")
            candidates.add("$origin/apple-touch-icon.png")
            candidates.add("$origin/assets/img/favicon.png")
        } catch (_: Exception) {
            return null
        }

        for (iconUrl in candidates) {
            try {
                val conn = (URL(iconUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 1800
                    readTimeout = 1800
                    instanceFollowRedirects = true
                }
                if (conn.responseCode in 200..299) {
                    val bytes = conn.inputStream.readBytes()
                    if (bytes.isNotEmpty() && bytes.size < 512_000) {
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null) return bmp
                    }
                }
            } catch (_: Exception) {}
        }
        return null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun View.attachPressAnimation() {
        setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate()
                        .scaleX(0.95f)
                        .scaleY(0.95f)
                        .setDuration(75L)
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
