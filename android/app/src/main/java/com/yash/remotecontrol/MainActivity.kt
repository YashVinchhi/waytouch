package com.yash.remotecontrol

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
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

    private lateinit var etHost: EditText
    private lateinit var panelTrackpad: View
    private lateinit var panelApps: View
    private lateinit var panelServices: View
    private lateinit var servicesContainer: LinearLayout

    private var lastX = 0f
    private var lastY = 0f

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
        etHost = findViewById(R.id.etHost)
        etHost.setText(prefs.getString("host", "192.168.1.5"))

        panelTrackpad = findViewById(R.id.panelTrackpad)
        panelApps = findViewById(R.id.panelApps)
        panelServices = findViewById(R.id.panelServices)
        servicesContainer = findViewById(R.id.servicesContainer)

        findViewById<Button>(R.id.tabTrackpad).setOnClickListener { showTab(0) }
        findViewById<Button>(R.id.tabApps).setOnClickListener { showTab(1) }
        findViewById<Button>(R.id.tabServices).setOnClickListener {
            showTab(2)
            refreshServices()
        }

        findViewById<Button>(R.id.btnSetPass).setOnClickListener {
            val input = EditText(this)
            AlertDialog.Builder(this)
                .setTitle("Save PC Password")
                .setView(input)
                .setPositiveButton("Save") { _, _ ->
                    prefs.edit().putString("pc_pass", input.text.toString()).apply()
                    Toast.makeText(this, "Password saved", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        findViewById<Button>(R.id.btnUnlock).setOnClickListener {
            saveHost()
            authenticateAndUnlock()
        }

        val trackpad = findViewById<View>(R.id.trackpadView)
        trackpad.setOnTouchListener { _, event ->
            saveHost()
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = event.x
                    lastY = event.y
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ((event.x - lastX) * 1.4f).roundToInt().coerceIn(-127, 127)
                    val dy = ((event.y - lastY) * 1.4f).roundToInt().coerceIn(-127, 127)
                    lastX = event.x
                    lastY = event.y
                    if (dx != 0 || dy != 0) sendUdp(1, dx, dy, 0)
                }
            }
            true
        }

        findViewById<Button>(R.id.btnLeftClick).setOnClickListener { saveHost(); sendUdp(2, 0, 0, 2) }
        findViewById<Button>(R.id.btnRightClick).setOnClickListener { saveHost(); sendUdp(3, 0, 0, 2) }

        val etType = findViewById<EditText>(R.id.etType)
        findViewById<Button>(R.id.btnSendText).setOnClickListener {
            saveHost()
            val txt = etType.text.toString()
            if (txt.isNotEmpty()) {
                postJson("/type", JSONObject().put("text", txt))
                etType.setText("")
            }
        }

        setupApps()
        findViewById<Button>(R.id.btnRefreshServices).setOnClickListener { saveHost(); refreshServices() }

        val work = PeriodicWorkRequestBuilder<ServiceCheckWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "service_check", ExistingPeriodicWorkPolicy.KEEP, work
        )
    }

    private fun saveHost() {
        getSharedPreferences("rc_prefs", Context.MODE_PRIVATE)
            .edit().putString("host", etHost.text.toString().trim()).apply()
    }

    private fun showTab(idx: Int) {
        panelTrackpad.visibility = if (idx == 0) View.VISIBLE else View.GONE
        panelApps.visibility = if (idx == 1) View.VISIBLE else View.GONE
        panelServices.visibility = if (idx == 2) View.VISIBLE else View.GONE
    }

    private fun authenticateAndUnlock() {
        val pass = getSharedPreferences("rc_prefs", Context.MODE_PRIVATE).getString("pc_pass", "") ?: ""
        if (pass.isEmpty()) {
            Toast.makeText(this, "Tap 'Set Pass' first", Toast.LENGTH_SHORT).show()
            return
        }
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    postJson("/unlock", JSONObject().put("password", pass))
                    Toast.makeText(this@MainActivity, "Unlocking PC...", Toast.LENGTH_SHORT).show()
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
        val apps = listOf(
            "Terminal" to "gnome-terminal",
            "Files" to "nautilus",
            "Browser" to "firefox",
            "VS Code" to "code"
        )
        val container = findViewById<LinearLayout>(R.id.appsContainer)
        apps.forEach { (name, cmd) ->
            val btn = Button(this).apply {
                text = "Open $name"
                setBackgroundColor(0xFF2C2C2C.toInt())
                setTextColor(0xFFFFFFFF.toInt())
                setOnClickListener {
                    saveHost()
                    postJson("/launch", JSONObject().put("cmd", cmd))
                    Toast.makeText(this@MainActivity, "Launching $name", Toast.LENGTH_SHORT).show()
                }
            }
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = 16 }
            container.addView(btn, lp)
        }
    }

    private fun refreshServices() {
        val host = etHost.text.toString().trim()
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
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        val name = obj.getString("name")
                        val unit = obj.getString("unit")
                        val running = obj.getBoolean("running")
                        addServiceRow(name, unit, running)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun addServiceRow(name: String, unit: String, running: Boolean) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(0xFF1E1E1E.toInt())
            setPadding(24, 20, 24, 20)
        }
        val tv = TextView(this).apply {
            text = "$name\n${if (running) "● RUNNING" else "● STOPPED"}"
            setTextColor(if (running) 0xFF66BB6A.toInt() else 0xFFEF5350.toInt())
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val btn = Button(this).apply {
            text = if (running) "Stop" else "Start"
            setBackgroundColor(if (running) 0xFFC62828.toInt() else 0xFF2E7D32.toInt())
            setTextColor(0xFFFFFFFF.toInt())
            setOnClickListener {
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
    }

    private fun sendUdp(type: Int, x: Int, y: Int, state: Int) {
        val host = etHost.text.toString().trim()
        io.execute {
            try {
                val buf = ByteBuffer.allocate(10).order(ByteOrder.BIG_ENDIAN)
                    .putInt(udpMagic)
                    .put(type.toByte())
                    .putShort(x.toShort())
                    .putShort(y.toShort())
                    .put(state.toByte())
                    .array()
                udpSocket.send(DatagramPacket(buf, buf.size, InetAddress.getByName(host), 9876))
            } catch (_: Exception) {}
        }
    }

    private fun postJson(path: String, json: JSONObject) {
        val host = etHost.text.toString().trim()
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
                conn.responseCode
            } catch (_: Exception) {}
        }
    }
}
