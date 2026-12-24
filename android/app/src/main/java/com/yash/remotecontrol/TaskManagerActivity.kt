package com.yash.remotecontrol

import android.app.Activity
import android.os.Bundle
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import kotlin.concurrent.thread

class TaskManagerActivity : Activity() {

    private lateinit var taskView: TaskManagerView
    @Volatile
    private var running = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        taskView = TaskManagerView(this)
        taskView.onEndTask = { pid ->
            val host = intent.getStringExtra("server_ip")
                ?: getSharedPreferences("rc_prefs", MODE_PRIVATE).getString("host", "192.168.1.64")
                ?: "192.168.1.64"
            thread(isDaemon = true) {
                try {
                    val sock = Socket()
                    sock.connect(InetSocketAddress(host, 45931), 1500)
                    sock.getOutputStream().write("KILL $pid\n".toByteArray())
                    sock.close()
                } catch (_: Exception) {}
            }
        }
        setContentView(taskView)
    }

    override fun onResume() {
        super.onResume()
        running = true
        val host = intent.getStringExtra("server_ip")
            ?: getSharedPreferences("rc_prefs", MODE_PRIVATE).getString("host", "192.168.1.64")
            ?: "192.168.1.64"

        thread(isDaemon = true, name = "TaskManagerPoller") {
            while (running) {
                try {
                    val sock = Socket()
                    sock.connect(InetSocketAddress(host, 45931), 1500)
                    val line = BufferedReader(InputStreamReader(sock.getInputStream())).readLine()
                    sock.close()
                    if (!line.isNullOrEmpty()) {
                        val parsed = parseStats(line)
                        runOnUiThread { taskView.updateStats(parsed) }
                    }
                } catch (_: Exception) {
                }
                Thread.sleep(1000)
            }
        }
    }

    override fun onPause() {
        running = false
        super.onPause()
    }

    private fun parseStats(jsonStr: String): SysStats {
        val j = JSONObject(jsonStr)
        val procs = mutableListOf<ProcInfo>()
        j.optJSONArray("procs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                procs.add(ProcInfo(o.optInt("pid"), o.optString("name"), o.optDouble("cpu", 0.0).toFloat(), o.optDouble("mem", 0.0).toFloat()))
            }
        }
        val disks = mutableListOf<DiskInfo>()
        j.optJSONArray("disks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                disks.add(DiskInfo(o.optString("mount"), o.optString("dev"), o.optDouble("used_gb", 0.0).toFloat(), o.optDouble("total_gb", 0.0).toFloat(), o.optDouble("pct", 0.0).toFloat(), o.optDouble("io_pct", 0.0).toFloat()))
            }
        }
        val gpus = mutableListOf<GpuInfo>()
        j.optJSONArray("gpus")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                gpus.add(GpuInfo(o.optString("name"), o.optDouble("util", 0.0).toFloat(), o.optDouble("mem_used_mb", 0.0).toFloat(), o.optDouble("mem_total_mb", 0.0).toFloat(), o.optDouble("temp", 0.0).toFloat()))
            }
        }
        return SysStats(
            cpu = j.optDouble("cpu", 0.0).toFloat(),
            cpuModel = j.optString("cpu_model", "CPU"),
            cpuGhz = j.optDouble("cpu_ghz", 0.0).toFloat(),
            cores = j.optInt("cores", 0),
            memUsedMb = j.optLong("mem_used_mb", 0),
            memTotalMb = j.optLong("mem_total_mb", 0),
            memCachedMb = j.optLong("mem_cached_mb", 0),
            memPct = j.optDouble("mem_pct", 0.0).toFloat(),
            netRxKbps = j.optDouble("net_rx_kbps", 0.0).toFloat(),
            netTxKbps = j.optDouble("net_tx_kbps", 0.0).toFloat(),
            uptimeSec = j.optLong("uptime_sec", 0),
            disks = disks,
            gpus = gpus,
            procs = procs
        )
    }
}
