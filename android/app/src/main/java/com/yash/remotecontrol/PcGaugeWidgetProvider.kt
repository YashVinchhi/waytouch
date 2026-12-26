package com.yash.remotecontrol

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.widget.RemoteViews
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

class PcGaugeWidgetProvider : AppWidgetProvider() {

    companion object {
        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, PcGaugeWidgetProvider::class.java))
            if (ids.isEmpty()) return
            updateWidgets(context, mgr, ids)
        }

        private fun updateWidgets(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
            val host = context.getSharedPreferences("rc_prefs", Context.MODE_PRIVATE)
                .getString("host", "192.168.1.64") ?: "192.168.1.64"

            thread(isDaemon = true) {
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

                val bmp = renderGaugesStatic(cpu, mem, netKbps, online)
                val intent = Intent(context, TaskManagerActivity::class.java).apply {
                    putExtra("server_ip", host)
                }
                val pending = PendingIntent.getActivity(
                    context, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_pc_gauge)
                    views.setImageViewBitmap(R.id.widgetGaugeImage, bmp)
                    views.setOnClickPendingIntent(R.id.widgetGaugeImage, pending)
                    appWidgetManager.updateAppWidget(id, views)
                }
            }
        }

        private fun renderGaugesStatic(cpu: Float, mem: Float, netKbps: Float, online: Boolean): Bitmap {
            val w = 900
            val h = 320
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFFFFF") }
            val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E2E2E6")
                style = Paint.Style.STROKE
                strokeWidth = 4f
            }
            canvas.drawRoundRect(RectF(2f, 2f, w - 2f, h - 2f), 32f, 32f, bg)
            canvas.drawRoundRect(RectF(2f, 2f, w - 2f, h - 2f), 32f, 32f, border)

            val netPct = (netKbps / 1024f * 10f).coerceIn(0f, 100f)
            val netLabel = if (netKbps >= 1024f) String.format("%.1f MB/s", netKbps / 1024f) else "${netKbps.toInt()} KB/s"

            drawGaugeStatic(canvas, w * 0.18f, h * 0.52f, 88f, cpu, "${cpu.toInt()}%", "CPU", Color.parseColor("#18181B"))
            drawGaugeStatic(canvas, w * 0.50f, h * 0.52f, 88f, mem, "${mem.toInt()}%", "RAM", Color.parseColor("#52525B"))
            drawGaugeStatic(canvas, w * 0.82f, h * 0.52f, 88f, netPct, netLabel, if (online) "NET" else "OFFLINE", Color.parseColor("#FB923C"))

            return bmp
        }

        private fun drawGaugeStatic(
            canvas: Canvas,
            cx: Float,
            cy: Float,
            radius: Float,
            pct: Float,
            valueText: String,
            labelText: String,
            color: Int
        ) {
            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.parseColor("#2E2E2E")
                style = Paint.Style.STROKE
                strokeWidth = 18f
                strokeCap = Paint.Cap.ROUND
            }
            val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeWidth = 18f
                strokeCap = Paint.Cap.ROUND
            }
            val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.parseColor("#F3F3F3")
                textSize = if (valueText.length > 5) 26f else 36f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            }
            val lblPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = Color.parseColor("#A0A0A0")
                textSize = 24f
                textAlign = Paint.Align.CENTER
            }

            val oval = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
            canvas.drawArc(oval, 135f, 270f, false, trackPaint)
            canvas.drawArc(oval, 135f, 270f * (pct.coerceIn(0f, 100f) / 100f), false, arcPaint)
            canvas.drawText(valueText, cx, cy + 12f, valPaint)
            canvas.drawText(labelText, cx, cy + radius + 30f, lblPaint)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateWidgets(context, appWidgetManager, appWidgetIds)
    }
}
