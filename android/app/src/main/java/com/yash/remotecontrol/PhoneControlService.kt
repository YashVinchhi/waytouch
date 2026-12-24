package com.yash.remotecontrol

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.ServerSocket
import java.net.Socket
import kotlin.concurrent.thread

class PhoneControlService : Service() {

    companion object {
        const val PORT = 9878
        private const val CHANNEL_ID = "waytouch_phone_control"
        private const val TAG = "PhoneControlService"
    }

    @Volatile
    private var running = false
    private var serverSocket: ServerSocket? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(101, buildNotification())
        startServer()
        startWidgetUpdater()
    }

    private fun startWidgetUpdater() {
        thread(isDaemon = true, name = "WidgetUpdater") {
            while (running) {
                try {
                    PcGaugeWidgetProvider.updateAll(this)
                } catch (_: Exception) {}
                Thread.sleep(2000)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        try {
            serverSocket?.close()
        } catch (_: Exception) {}
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "WayTouch PC Control",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("WayTouch PC Control")
            .setContentText("Listening for PC commands on port $PORT")
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .build()
    }

    private fun startServer() {
        if (running) return
        running = true
        thread(isDaemon = true, name = "WayTouchPhoneServer") {
            try {
                serverSocket = ServerSocket(PORT)
                Log.i(TAG, "Listening on TCP:$PORT")
                while (running) {
                    val client = serverSocket?.accept() ?: break
                    thread(isDaemon = true) { handleClient(client) }
                }
            } catch (e: Exception) {
                if (running) Log.e(TAG, "Server error", e)
            }
        }
    }

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            val reader = BufferedReader(InputStreamReader(s.getInputStream()))
            val writer = PrintWriter(s.getOutputStream(), true)
            val line = reader.readLine()?.trim() ?: return

            when {
                line.equals("PING", ignoreCase = true) -> {
                    writer.println("PONG")
                }
                line.equals("ULK", ignoreCase = true) -> {
                    wakeAndUnlock(null)
                    writer.println("OK")
                }
                line.startsWith("ULK_APP ", ignoreCase = true) -> {
                    val query = line.substring(8).trim()
                    val pkg = resolvePackage(query)
                    if (pkg == null) {
                        writer.println("ERR App not found: $query")
                    } else {
                        wakeAndUnlock(pkg)
                        writer.println("OK $pkg")
                    }
                }
                line.startsWith("APP ", ignoreCase = true) -> {
                    val query = line.substring(4).trim()
                    val pkg = resolvePackage(query)
                    if (pkg == null) {
                        writer.println("ERR App not found: $query")
                    } else if (launchPackage(pkg)) {
                        writer.println("OK $pkg")
                    } else {
                        writer.println("ERR Failed to launch $pkg")
                    }
                }
                line.equals("LIST", ignoreCase = true) -> {
                    val pm = packageManager
                    val intent = Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_LAUNCHER)
                    }
                    val apps = pm.queryIntentActivities(intent, 0)
                        .map { "${it.activityInfo.packageName}|${it.loadLabel(pm)}" }
                        .distinct()
                        .sorted()
                    apps.forEach { writer.println(it) }
                    writer.println("END")
                }
                else -> {
                    writer.println("ERR Unknown command")
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun wakeAndUnlock(packageToLaunch: String?) {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val wl = pm.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "WayTouch:UnlockWakeLock"
        )
        wl.acquire(3000)

        val intent = Intent(this, UnlockActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (packageToLaunch != null) {
                putExtra("launch_package", packageToLaunch)
            }
        }
        startActivity(intent)
    }

    private fun resolvePackage(query: String): String? {
        val lower = query.lowercase()
        val shortcuts = mapOf(
            "whatsapp" to "com.whatsapp",
            "wa" to "com.whatsapp",
            "youtube" to "com.google.android.youtube",
            "yt" to "com.google.android.youtube",
            "instagram" to "com.instagram.android",
            "ig" to "com.instagram.android",
            "chrome" to "com.android.chrome",
            "spotify" to "com.spotify.music",
            "telegram" to "org.telegram.messenger",
            "tg" to "org.telegram.messenger",
            "discord" to "com.discord",
            "twitter" to "com.twitter.android",
            "x" to "com.twitter.android",
            "gmail" to "com.google.android.gm",
            "mail" to "com.google.android.gm",
            "maps" to "com.google.android.apps.maps",
            "camera" to "com.android.camera",
            "settings" to "com.android.settings",
            "clock" to "com.google.android.deskclock",
            "alarm" to "com.google.android.deskclock",
            "calculator" to "com.google.android.calculator",
            "calc" to "com.google.android.calculator",
            "calendar" to "com.google.android.calendar",
            "photos" to "com.google.android.apps.photos",
            "playstore" to "com.android.vending",
            "play" to "com.android.vending"
        )
        shortcuts[lower]?.let { pkg ->
            if (packageManager.getLaunchIntentForPackage(pkg) != null) return pkg
        }

        if (query.contains(".") && packageManager.getLaunchIntentForPackage(query) != null) {
            return query
        }

        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val activities = pm.queryIntentActivities(intent, 0)
        // Match by app label first, then package name
        activities.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(lower) }?.let {
            return it.activityInfo.packageName
        }
        activities.firstOrNull { it.activityInfo.packageName.lowercase().contains(lower) }?.let {
            return it.activityInfo.packageName
        }
        return null
    }

    private fun launchPackage(pkg: String): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
        return true
    }
}
