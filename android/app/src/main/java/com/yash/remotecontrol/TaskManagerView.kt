package com.yash.remotecontrol

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View

data class ProcInfo(val pid: Int, val name: String, val cpu: Float, val mem: Float)
data class DiskInfo(val mount: String, val dev: String, val usedGb: Float, val totalGb: Float, val pct: Float, val ioPct: Float = 0f)
data class GpuInfo(val name: String, val util: Float, val memUsedMb: Float, val memTotalMb: Float, val temp: Float)

data class SysStats(
    val cpu: Float = 0f,
    val cpuModel: String = "CPU",
    val cpuGhz: Float = 0f,
    val cores: Int = 0,
    val memUsedMb: Long = 0,
    val memTotalMb: Long = 0,
    val memCachedMb: Long = 0,
    val memPct: Float = 0f,
    val netRxKbps: Float = 0f,
    val netTxKbps: Float = 0f,
    val uptimeSec: Long = 0,
    val disks: List<DiskInfo> = emptyList(),
    val gpus: List<GpuInfo> = emptyList(),
    val procs: List<ProcInfo> = emptyList()
)

class TaskManagerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private val histories = mutableMapOf<String, ArrayDeque<Float>>()
    private var stats = SysStats()
    private var activeTab = 0 // 0 = Performance, 1 = Processes
    private var selectedKey = "CPU"

    private val bgPaint = Paint().apply { color = Color.parseColor("#1C1C1C") }
    private val cardPaint = Paint().apply { color = Color.parseColor("#252526") }
    private val cardSelectedPaint = Paint().apply { color = Color.parseColor("#2D2D30") }
    private val borderPaint = Paint().apply {
        color = Color.parseColor("#383838")
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    private val gridPaint = Paint().apply {
        color = Color.parseColor("#2E2E2E")
        style = Paint.Style.STROKE
        strokeWidth = 1.5f
    }
    private val textPrimary = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#F3F3F3")
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val textSecondary = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#A0A0A0")
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val textMono = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E0E0E0")
        typeface = Typeface.MONOSPACE
    }

    private val dp = resources.displayMetrics.density
    private var tabRects = Array(2) { RectF() }
    private val sideHitboxes = mutableListOf<Pair<String, RectF>>()
    private var sortCol = 2 // 0=Name, 1=PID, 2=CPU, 3=Mem
    private var sortDesc = true
    private var selectedPid: Int? = null
    private var endTaskRect = RectF()
    private val headerHitboxes = Array(4) { RectF() }
    private val procRowHitboxes = mutableListOf<Pair<Int, RectF>>()
    var onEndTask: ((Int) -> Unit)? = null

    fun updateStats(newStats: SysStats) {
        stats = newStats
        pushHistory("CPU", newStats.cpu)
        pushHistory("MEM", newStats.memPct)
        newStats.disks.forEachIndexed { i, d -> pushHistory("DISK_$i", d.ioPct) }
        val netNorm = ((newStats.netRxKbps + newStats.netTxKbps) / 1024f * 10f).coerceIn(0f, 100f)
        pushHistory("NET", netNorm)
        newStats.gpus.forEachIndexed { i, g -> pushHistory("GPU_$i", g.util) }
        invalidate()
    }

    private fun pushHistory(key: String, v: Float) {
        val q = histories.getOrPut(key) { ArrayDeque(60) }
        if (q.size >= 60) q.removeFirst()
        q.addLast(v.coerceIn(0f, 100f))
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) {
            val x = event.x
            val y = event.y
            for (i in tabRects.indices) {
                if (tabRects[i].contains(x, y)) {
                    activeTab = i
                    invalidate()
                    return true
                }
            }
            if (activeTab == 0) {
                sideHitboxes.firstOrNull { it.second.contains(x, y) }?.let {
                    selectedKey = it.first
                    invalidate()
                    return true
                }
            } else {
                if (selectedPid != null && endTaskRect.contains(x, y)) {
                    onEndTask?.invoke(selectedPid!!)
                    selectedPid = null
                    invalidate()
                    return true
                }
                for (i in headerHitboxes.indices) {
                    if (headerHitboxes[i].contains(x, y)) {
                        if (sortCol == i) sortDesc = !sortDesc else { sortCol = i; sortDesc = (i >= 2) }
                        invalidate()
                        return true
                    }
                }
                procRowHitboxes.firstOrNull { it.second.contains(x, y) }?.let {
                    selectedPid = if (selectedPid == it.first) null else it.first
                    invalidate()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val pad = 12f * dp
        val tabH = 42f * dp
        val tabW = (width - pad * 3) / 2f

        val tabTitles = arrayOf("Performance", "Processes")
        for (i in 0..1) {
            val left = pad + i * (tabW + pad)
            tabRects[i] = RectF(left, pad, left + tabW, pad + tabH)
            canvas.drawRoundRect(tabRects[i], 8f * dp, 8f * dp, if (activeTab == i) cardSelectedPaint else cardPaint)
            if (activeTab == i) {
                val accent = Paint().apply { color = Color.parseColor("#38BDF8") }
                canvas.drawRect(left + 12f * dp, pad + tabH - 3f * dp, left + tabW - 12f * dp, pad + tabH, accent)
            }
            textPrimary.textSize = 14f * dp
            textPrimary.textAlign = Paint.Align.CENTER
            canvas.drawText(tabTitles[i], tabRects[i].centerX(), tabRects[i].centerY() + 5f * dp, textPrimary)
        }
        textPrimary.textAlign = Paint.Align.LEFT

        val contentTop = pad * 2 + tabH
        if (activeTab == 0) {
            drawPerformance(canvas, pad, contentTop)
        } else {
            drawProcesses(canvas, pad, contentTop)
        }
    }

    private data class SidebarItem(
        val key: String,
        val title: String,
        val value: String,
        val color: Int
    )

    private fun drawPerformance(canvas: Canvas, pad: Float, top: Float) {
        val items = mutableListOf<SidebarItem>()
        items.add(SidebarItem("CPU", "CPU", "${stats.cpu.toInt()}% • ${stats.cpuGhz} GHz", Color.parseColor("#38BDF8")))
        items.add(SidebarItem("MEM", "Memory", "${stats.memUsedMb / 1024}/${stats.memTotalMb / 1024} GB (${stats.memPct.toInt()}%)", Color.parseColor("#C084FC")))
        stats.disks.forEachIndexed { i, d ->
            val label = if (d.mount == "/") "Disk $i (/)" else "Disk $i (${d.mount.substringAfterLast('/')})"
            items.add(SidebarItem("DISK_$i", label, "${d.ioPct.toInt()}% • ${d.usedGb.toInt()}/${d.totalGb.toInt()} GB", Color.parseColor("#4ADE80")))
        }
        items.add(SidebarItem("NET", "Network", "${(stats.netRxKbps + stats.netTxKbps).toInt()} KB/s", Color.parseColor("#FB923C")))
        stats.gpus.forEachIndexed { i, g ->
            items.add(SidebarItem("GPU_$i", "GPU $i", "${g.util.toInt()}% • ${g.temp.toInt()}°C", Color.parseColor("#F472B6")))
        }

        val sideW = width * 0.33f
        val gap = 6f * dp
        val cardH = ((height - top - pad - gap * (items.size - 1)) / items.size.coerceAtLeast(1)).coerceIn(48f * dp, 68f * dp)

        sideHitboxes.clear()
        items.forEachIndexed { idx, item ->
            val cTop = top + idx * (cardH + gap)
            val rect = RectF(pad, cTop, pad + sideW, cTop + cardH)
            sideHitboxes.add(item.key to rect)
            val isSel = selectedKey == item.key
            canvas.drawRoundRect(rect, 6f * dp, 6f * dp, if (isSel) cardSelectedPaint else cardPaint)
            if (isSel) {
                val selBorder = Paint(borderPaint).apply { color = item.color; strokeWidth = 2f * dp }
                canvas.drawRoundRect(rect, 6f * dp, 6f * dp, selBorder)
            }
            textPrimary.textSize = 12f * dp
            canvas.drawText(item.title, rect.left + 8f * dp, rect.top + 17f * dp, textPrimary)
            textSecondary.textSize = 10.5f * dp
            canvas.drawText(item.value, rect.left + 8f * dp, rect.top + 32f * dp, textSecondary)

            val miniRect = RectF(rect.left + 8f * dp, rect.top + 38f * dp, rect.right - 8f * dp, rect.bottom - 5f * dp)
            drawSparkline(canvas, miniRect, histories[item.key] ?: ArrayDeque(), item.color, drawGrid = false)
        }

        // Right main panel
        val mainLeft = pad * 2 + sideW
        val mainRight = width - pad
        val mainRect = RectF(mainLeft, top, mainRight, height - pad)
        canvas.drawRoundRect(mainRect, 8f * dp, 8f * dp, cardPaint)

        val selItem = items.firstOrNull { it.key == selectedKey } ?: items.first()
        textPrimary.textSize = 18f * dp
        canvas.drawText(selItem.title, mainLeft + 14f * dp, top + 26f * dp, textPrimary)

        textSecondary.textSize = 11.5f * dp
        val subtitle = when {
            selItem.key == "CPU" -> stats.cpuModel.take(34)
            selItem.key == "MEM" -> "${stats.memUsedMb} / ${stats.memTotalMb} MB (${stats.memPct}%)"
            selItem.key.startsWith("DISK_") -> {
                val idx = selItem.key.removePrefix("DISK_").toIntOrNull() ?: 0
                val d = stats.disks.getOrNull(idx)
                if (d != null) "${d.dev} (${d.mount})" else ""
            }
            selItem.key.startsWith("GPU_") -> {
                val idx = selItem.key.removePrefix("GPU_").toIntOrNull() ?: 0
                stats.gpus.getOrNull(idx)?.name?.take(34) ?: "GPU"
            }
            else -> "RX ${stats.netRxKbps.toInt()} KB/s • TX ${stats.netTxKbps.toInt()} KB/s"
        }
        canvas.drawText(subtitle, mainLeft + 14f * dp, top + 44f * dp, textSecondary)

        val graphRect = RectF(mainLeft + 14f * dp, top + 58f * dp, mainRight - 14f * dp, top + 210f * dp)
        drawSparkline(canvas, graphRect, histories[selItem.key] ?: ArrayDeque(), selItem.color, drawGrid = true)

        // Detailed stats grid
        val infoTop = graphRect.bottom + 20f * dp
        val upD = stats.uptimeSec / 86400
        val upH = (stats.uptimeSec % 86400) / 3600
        val upM = (stats.uptimeSec % 3600) / 60
        val upS = stats.uptimeSec % 60
        val uptimeStr = String.format("%d:%02d:%02d:%02d", upD, upH, upM, upS)

        val rows: List<Pair<String, String>> = when {
            selItem.key == "CPU" -> listOf(
                "Utilization" to "${stats.cpu}%",
                "Speed" to "${stats.cpuGhz} GHz",
                "Logical Cores" to "${stats.cores}",
                "Up time" to uptimeStr
            )
            selItem.key == "MEM" -> listOf(
                "In use" to "${stats.memUsedMb} MB",
                "Available" to "${stats.memTotalMb - stats.memUsedMb} MB",
                "Cached" to "${stats.memCachedMb} MB",
                "Total" to "${stats.memTotalMb} MB"
            )
            selItem.key.startsWith("DISK_") -> {
                val idx = selItem.key.removePrefix("DISK_").toIntOrNull() ?: 0
                val d = stats.disks.getOrNull(idx)
                if (d != null) listOf(
                    "Mount" to d.mount,
                    "Used" to "${d.usedGb} GB",
                    "Free" to "${(d.totalGb - d.usedGb)} GB",
                    "Capacity" to "${d.totalGb} GB"
                ) else emptyList()
            }
            selItem.key.startsWith("GPU_") -> {
                val idx = selItem.key.removePrefix("GPU_").toIntOrNull() ?: 0
                val g = stats.gpus.getOrNull(idx)
                if (g != null) listOf(
                    "Utilization" to "${g.util}%",
                    "GPU Memory" to "${g.memUsedMb.toInt()} / ${g.memTotalMb.toInt()} MB",
                    "Temperature" to "${g.temp.toInt()} °C"
                ) else emptyList()
            }
            else -> listOf(
                "Receive" to "${stats.netRxKbps} KB/s",
                "Send" to "${stats.netTxKbps} KB/s",
                "Up time" to uptimeStr
            )
        }

        rows.forEachIndexed { idx, (k, v) ->
            val y = infoTop + idx * 24f * dp
            if (y < height - pad - 10f * dp) {
                textSecondary.textSize = 12f * dp
                canvas.drawText(k, mainLeft + 14f * dp, y, textSecondary)
                textMono.textSize = 12f * dp
                canvas.drawText(v, mainLeft + 115f * dp, y, textMono)
            }
        }
    }

    private fun drawSparkline(canvas: Canvas, rect: RectF, data: ArrayDeque<Float>, color: Int, drawGrid: Boolean) {
        if (drawGrid) {
            canvas.drawRect(rect, bgPaint)
            for (i in 1..3) {
                val y = rect.top + rect.height() * (i / 4f)
                canvas.drawLine(rect.left, y, rect.right, y, gridPaint)
            }
            for (i in 1..5) {
                val x = rect.left + rect.width() * (i / 6f)
                canvas.drawLine(x, rect.top, x, rect.bottom, gridPaint)
            }
            canvas.drawRect(rect, borderPaint)
        }

        if (data.size < 2) return
        val path = Path()
        val fillPath = Path()
        val stepX = rect.width() / 59f
        val startIdx = 60 - data.size

        data.forEachIndexed { idx, v ->
            val x = rect.left + (startIdx + idx) * stepX
            val y = rect.bottom - (v / 100f) * rect.height()
            if (idx == 0) {
                path.moveTo(x, y)
                fillPath.moveTo(x, rect.bottom)
                fillPath.lineTo(x, y)
            } else {
                path.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        val lastX = rect.left + (startIdx + data.size - 1) * stepX
        fillPath.lineTo(lastX, rect.bottom)
        fillPath.close()

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.argb(65, Color.red(color), Color.green(color), Color.blue(color))
            style = Paint.Style.FILL
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = if (drawGrid) 2.2f * dp else 1.5f * dp
        }
        canvas.drawPath(fillPath, fillPaint)
        canvas.drawPath(path, linePaint)
    }

    private fun drawProcesses(canvas: Canvas, pad: Float, top: Float) {
        val headerH = 38f * dp
        val rowH = 30f * dp
        val bottomBarH = if (selectedPid != null) 46f * dp else 0f
        val tableRect = RectF(pad, top, width - pad, height - pad - bottomBarH)
        canvas.drawRoundRect(tableRect, 8f * dp, 8f * dp, cardPaint)

        val colName = pad + 12f * dp
        val colPid = width * 0.48f
        val colCpu = width * 0.64f
        val colMem = width * 0.81f

        headerHitboxes[0] = RectF(pad, top, colPid, top + headerH)
        headerHitboxes[1] = RectF(colPid, top, colCpu, top + headerH)
        headerHitboxes[2] = RectF(colCpu, top, colMem, top + headerH)
        headerHitboxes[3] = RectF(colMem, top, width - pad, top + headerH)

        val arrow = if (sortDesc) " ▼" else " ▲"
        textSecondary.textSize = 11.5f * dp
        canvas.drawText("Name" + if (sortCol == 0) arrow else "", colName, top + 24f * dp, textSecondary)
        canvas.drawText("PID" + if (sortCol == 1) arrow else "", colPid, top + 24f * dp, textSecondary)
        canvas.drawText("${stats.cpu.toInt()}% CPU" + if (sortCol == 2) arrow else "", colCpu, top + 24f * dp, textSecondary)
        canvas.drawText("${stats.memPct.toInt()}% Mem" + if (sortCol == 3) arrow else "", colMem, top + 24f * dp, textSecondary)
        canvas.drawLine(pad, top + headerH, width - pad, top + headerH, borderPaint)

        val sorted = when (sortCol) {
            0 -> if (sortDesc) stats.procs.sortedByDescending { it.name.lowercase() } else stats.procs.sortedBy { it.name.lowercase() }
            1 -> if (sortDesc) stats.procs.sortedByDescending { it.pid } else stats.procs.sortedBy { it.pid }
            3 -> if (sortDesc) stats.procs.sortedByDescending { it.mem } else stats.procs.sortedBy { it.mem }
            else -> if (sortDesc) stats.procs.sortedByDescending { it.cpu } else stats.procs.sortedBy { it.cpu }
        }

        procRowHitboxes.clear()
        sorted.forEachIndexed { idx, p ->
            val yTop = top + headerH + idx * rowH
            if (yTop + rowH > tableRect.bottom) return@forEachIndexed
            val rowRect = RectF(pad + 2f * dp, yTop, width - pad - 2f * dp, yTop + rowH)
            procRowHitboxes.add(p.pid to rowRect)

            if (selectedPid == p.pid) {
                val selPaint = Paint().apply { color = Color.parseColor("#37373D") }
                canvas.drawRect(rowRect, selPaint)
            }

            if (p.cpu > 5f) {
                val alpha = ((p.cpu / 100f) * 140).toInt().coerceIn(25, 140)
                val heat = Paint().apply { color = Color.argb(alpha, 251, 146, 60) }
                canvas.drawRect(colCpu - 6f * dp, yTop + 2f * dp, colMem - 4f * dp, yTop + rowH - 2f * dp, heat)
            }

            val yText = yTop + 20f * dp
            textPrimary.textSize = 12f * dp
            canvas.drawText(p.name.take(18), colName, yText, textPrimary)
            textMono.textSize = 12f * dp
            canvas.drawText("${p.pid}", colPid, yText, textMono)
            canvas.drawText("${p.cpu}%", colCpu, yText, textMono)
            canvas.drawText("${p.mem}%", colMem, yText, textMono)
        }

        if (selectedPid != null) {
            val btnW = 110f * dp
            val btnH = 36f * dp
            endTaskRect = RectF(width - pad - btnW, height - pad - btnH, width - pad, height - pad)
            val btnPaint = Paint().apply { color = Color.parseColor("#C50F1F") }
            canvas.drawRoundRect(endTaskRect, 6f * dp, 6f * dp, btnPaint)
            textPrimary.textSize = 13f * dp
            textPrimary.textAlign = Paint.Align.CENTER
            canvas.drawText("End task", endTaskRect.centerX(), endTaskRect.centerY() + 4.5f * dp, textPrimary)
            textPrimary.textAlign = Paint.Align.LEFT
        }
    }
}
