package com.yash.remotecontrol

import android.app.Activity
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Bundle
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread

class AodActivity : Activity() {

    private lateinit var aodView: AodView
    @Volatile
    private var running = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = 0.08f }

        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )

        aodView = AodView(this) { finish() }
        setContentView(aodView)
    }

    override fun onResume() {
        super.onResume()
        running = true
        val host = intent.getStringExtra("server_ip")
            ?: getSharedPreferences("rc_prefs", Context.MODE_PRIVATE).getString("host", "192.168.1.64")
            ?: "192.168.1.64"

        thread(isDaemon = true, name = "AodPoller") {
            while (running) {
                var cpu = 0f
                var mem = 0f
                var netKbps = 0f
                var online = false
                try {
                    val sock = Socket()
                    sock.connect(InetSocketAddress(host, 45931), 1500)
                    val line = BufferedReader(InputStreamReader(sock.getInputStream())).readLine()
                    sock.close()
                    if (!line.isNullOrEmpty()) {
                        val j = JSONObject(line)
                        cpu = j.optDouble("cpu", 0.0).toFloat()
                        mem = j.optDouble("mem_pct", 0.0).toFloat()
                        netKbps = (j.optDouble("net_rx_kbps", 0.0) + j.optDouble("net_tx_kbps", 0.0)).toFloat()
                        online = true
                    }
                } catch (_: Exception) {}

                runOnUiThread { aodView.update(cpu, mem, netKbps, online) }
                Thread.sleep(2000)
            }
        }
    }

    override fun onPause() {
        running = false
        super.onPause()
    }
}

private class AodView(context: Context, onExit: () -> Unit) : View(context) {

    private var cpu = 0f
    private var mem = 0f
    private var netKbps = 0f
    private var online = false

    private val dp = resources.displayMetrics.density
    private val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.getDefault())

    private val detector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            onExit()
            return true
        }
    })

    private val clockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E5E5E5")
        textSize = 64f * dp
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-thin", Typeface.NORMAL)
    }
    private val datePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#888888")
        textSize = 16f * dp
        textAlign = Paint.Align.CENTER
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#444444")
        textSize = 12f * dp
        textAlign = Paint.Align.CENTER
    }

    fun update(c: Float, m: Float, n: Float, on: Boolean) {
        cpu = c
        mem = m
        netKbps = n
        online = on
        invalidate()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        detector.onTouchEvent(event)
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.BLACK)

        // Subtle burn-in shift based on current minute
        val min = Calendar.getInstance().get(Calendar.MINUTE)
        val shiftX = ((min % 5) - 2) * 3f * dp
        val shiftY = (((min / 5) % 5) - 2) * 3f * dp
        canvas.save()
        canvas.translate(shiftX, shiftY)

        val now = Date()
        val cyClock = height * 0.30f
        canvas.drawText(timeFmt.format(now), width / 2f, cyClock, clockPaint)
        canvas.drawText(dateFmt.format(now), width / 2f, cyClock + 28f * dp, datePaint)

        val cyGauge = height * 0.58f
        val r = 38f * dp
        val netPct = (netKbps / 1024f * 10f).coerceIn(0f, 100f)
        val netLabel = if (netKbps >= 1024f) String.format("%.1fM", netKbps / 1024f) else "${netKbps.toInt()}K"

        drawGauge(canvas, width * 0.22f, cyGauge, r, cpu, "${cpu.toInt()}%", "CPU", Color.parseColor("#38BDF8"))
        drawGauge(canvas, width * 0.50f, cyGauge, r, mem, "${mem.toInt()}%", "RAM", Color.parseColor("#C084FC"))
        drawGauge(canvas, width * 0.78f, cyGauge, r, netPct, netLabel, if (online) "NET" else "OFF", Color.parseColor("#FB923C"))

        canvas.drawText("Double-tap to exit AOD", width / 2f, height - 32f * dp, hintPaint)
        canvas.restore()
    }

    private fun drawGauge(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        pct: Float,
        valueText: String,
        labelText: String,
        color: Int
    ) {
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.parseColor("#1E1E1E")
            style = Paint.Style.STROKE
            strokeWidth = 7f * dp
            strokeCap = Paint.Cap.ROUND
        }
        val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 7f * dp
            strokeCap = Paint.Cap.ROUND
        }
        val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.parseColor("#E0E0E0")
            textSize = 14f * dp
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val lblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.parseColor("#777777")
            textSize = 11f * dp
            textAlign = Paint.Align.CENTER
        }

        val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(oval, 135f, 270f, false, track)
        canvas.drawArc(oval, 135f, 270f * (pct.coerceIn(0f, 100f) / 100f), false, arc)
        canvas.drawText(valueText, cx, cy + 5f * dp, valPaint)
        canvas.drawText(labelText, cx, cy + radius + 16f * dp, lblPaint)
    }
}
