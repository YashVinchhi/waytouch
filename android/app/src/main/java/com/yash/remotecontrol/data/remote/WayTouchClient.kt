package com.yash.remotecontrol.data.remote

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.yash.remotecontrol.domain.model.DiskInfo
import com.yash.remotecontrol.domain.model.GpuInfo
import com.yash.remotecontrol.domain.model.ProcInfo
import com.yash.remotecontrol.domain.model.RemoteApp
import com.yash.remotecontrol.domain.model.RemoteService
import com.yash.remotecontrol.domain.model.SysStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap

class WayTouchClient {
    companion object {
        private const val AUTH_TOKEN = "yash-remote-2026"
        private const val UDP_MAGIC = 0x59415348
        private const val UDP_PORT = 9876
        private const val HTTP_PORT = 9877
        private const val STATS_PORT = 45931
    }

    private val udpSocket by lazy { DatagramSocket() }
    private var cachedHost: String = ""
    private var cachedAddress: InetAddress? = null
    private val bitmapCache = ConcurrentHashMap<String, Bitmap>()

    suspend fun sendUdp(host: String, type: Int, x: Int, y: Int, state: Int) =
        withContext(Dispatchers.IO) {
            try {
                val trimmed = host.trim()
                if (trimmed.isEmpty()) return@withContext
                if (trimmed != cachedHost || cachedAddress == null) {
                    cachedHost = trimmed
                    cachedAddress = InetAddress.getByName(trimmed)
                }
                val buf = ByteBuffer.allocate(10).order(ByteOrder.BIG_ENDIAN)
                    .putInt(UDP_MAGIC)
                    .put(type.toByte())
                    .putShort(x.toShort())
                    .putShort(y.toShort())
                    .put(state.toByte())
                    .array()
                udpSocket.send(DatagramPacket(buf, buf.size, cachedAddress, UDP_PORT))
            } catch (_: Exception) {
            }
        }

    suspend fun postJson(host: String, path: String, json: JSONObject): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL("http://${host.trim()}:$HTTP_PORT$path").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 3000
                    readTimeout = 3000
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("X-Auth-Token", AUTH_TOKEN)
                }
                conn.outputStream.use { it.write(json.toString().toByteArray()) }
                val code = conn.responseCode
                if (code !in 200..299) {
                    val errBody = conn.errorStream?.bufferedReader()?.readText()?.trim().orEmpty()
                    throw IllegalStateException(
                        if (errBody.isNotEmpty()) "HTTP $code: $errBody" else "HTTP $code"
                    )
                }
            }
        }

    suspend fun fetchServices(host: String): Result<List<RemoteService>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL("http://${host.trim()}:$HTTP_PORT/services").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 2500
                    readTimeout = 2500
                    setRequestProperty("X-Auth-Token", AUTH_TOKEN)
                }
                val code = conn.responseCode
                if (code != 200) throw IllegalStateException("HTTP $code")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(body)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        add(
                            RemoteService(
                                name = obj.optString("name", "Service"),
                                unit = obj.optString("unit", ""),
                                running = obj.optBoolean("running", false),
                                url = obj.optString("url", "")
                            )
                        )
                    }
                }
            }
        }

    suspend fun fetchApps(host: String): Result<List<RemoteApp>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val conn = (URL("http://${host.trim()}:$HTTP_PORT/apps").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 2500
                    readTimeout = 2500
                    setRequestProperty("X-Auth-Token", AUTH_TOKEN)
                }
                val code = conn.responseCode
                if (code != 200) throw IllegalStateException("HTTP $code")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(body)
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.getJSONObject(i)
                        add(
                            RemoteApp(
                                name = obj.optString("name", "App"),
                                cmd = obj.optString("cmd", ""),
                                iconName = obj.optString("icon", "")
                            )
                        )
                    }
                }
            }
        }

    suspend fun fetchAppIcon(host: String, iconName: String): Bitmap? =
        withContext(Dispatchers.IO) {
            if (iconName.isBlank()) return@withContext null
            val cacheKey = "app:$host:$iconName"
            bitmapCache[cacheKey]?.let { return@withContext it }
            try {
                val encoded = Uri.encode(iconName)
                val conn = (URL("http://${host.trim()}:$HTTP_PORT/app-icon?name=$encoded").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 2000
                    readTimeout = 2000
                    setRequestProperty("X-Auth-Token", AUTH_TOKEN)
                }
                if (conn.responseCode == 200) {
                    val bmp = BitmapFactory.decodeStream(conn.inputStream)
                    if (bmp != null) {
                        bitmapCache[cacheKey] = bmp
                        return@withContext bmp
                    }
                }
            } catch (_: Exception) {
            }
            null
        }

    suspend fun fetchServiceFavicon(visitUrl: String): Bitmap? =
        withContext(Dispatchers.IO) {
            if (visitUrl.isBlank()) return@withContext null
            val parsed = Uri.parse(visitUrl)
            val scheme = parsed.scheme ?: return@withContext null
            val authority = parsed.encodedAuthority ?: return@withContext null
            val baseUrl = "$scheme://$authority"
            val cacheKey = "fav:$baseUrl"
            bitmapCache[cacheKey]?.let { return@withContext it }

            val candidates = listOf(
                "$baseUrl/favicon.ico",
                "$baseUrl/favicon.png",
                "$baseUrl/apple-touch-icon.png",
                "$baseUrl/assets/img/favicon.png"
            )
            for (candidate in candidates) {
                try {
                    val conn = (URL(candidate).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 1800
                        readTimeout = 1800
                        instanceFollowRedirects = true
                    }
                    if (conn.responseCode in 200..299) {
                        val bmp = BitmapFactory.decodeStream(conn.inputStream)
                        if (bmp != null) {
                            bitmapCache[cacheKey] = bmp
                            return@withContext bmp
                        }
                    }
                } catch (_: Exception) {
                }
            }
            null
        }

    suspend fun fetchSysStats(host: String): Result<SysStats> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sock = Socket()
                sock.connect(InetSocketAddress(host.trim(), STATS_PORT), 1500)
                val line = sock.use { s ->
                    BufferedReader(InputStreamReader(s.getInputStream())).readLine()
                }
                if (line.isNullOrBlank()) throw IllegalStateException("Empty telemetry")
                parseSysStats(line)
            }
        }

    suspend fun killProcess(host: String, pid: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sock = Socket()
                sock.connect(InetSocketAddress(host.trim(), STATS_PORT), 1500)
                sock.use { s ->
                    s.getOutputStream().write("KILL $pid\n".toByteArray())
                }
            }
        }

    private fun parseSysStats(jsonStr: String): SysStats {
        val j = JSONObject(jsonStr)
        val procs = mutableListOf<ProcInfo>()
        j.optJSONArray("procs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                procs.add(
                    ProcInfo(
                        pid = o.optInt("pid"),
                        name = o.optString("name"),
                        cpu = o.optDouble("cpu", 0.0).toFloat(),
                        mem = o.optDouble("mem", 0.0).toFloat()
                    )
                )
            }
        }
        val disks = mutableListOf<DiskInfo>()
        j.optJSONArray("disks")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                disks.add(
                    DiskInfo(
                        mount = o.optString("mount"),
                        dev = o.optString("dev"),
                        usedGb = o.optDouble("used_gb", 0.0).toFloat(),
                        totalGb = o.optDouble("total_gb", 0.0).toFloat(),
                        pct = o.optDouble("pct", 0.0).toFloat(),
                        ioPct = o.optDouble("io_pct", 0.0).toFloat()
                    )
                )
            }
        }
        val gpus = mutableListOf<GpuInfo>()
        j.optJSONArray("gpus")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                gpus.add(
                    GpuInfo(
                        name = o.optString("name"),
                        util = o.optDouble("util", 0.0).toFloat(),
                        memUsedMb = o.optDouble("mem_used_mb", 0.0).toFloat(),
                        memTotalMb = o.optDouble("mem_total_mb", 0.0).toFloat(),
                        temp = o.optDouble("temp", 0.0).toFloat()
                    )
                )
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
