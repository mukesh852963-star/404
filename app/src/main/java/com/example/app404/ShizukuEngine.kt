package com.example.app404

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.Socket

class ShizukuEngine(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var connJob: Job? = null
    private val prefs by lazy { RulesPrefs.create(context) }
    private val parser by lazy { BookingParser() }
    private val ruleEngine by lazy { RuleEngine(prefs) }

    @Volatile private var daemonWriter: PrintWriter? = null
    private var lastSignature = ""
    private var lastActionTime = 0L

    companion object {
        fun isShizukuReady(): Boolean {
            return try {
                Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            } catch (_: Throwable) {
                false
            }
        }

        fun requestPermissionIfNeeded() {
            try {
                if (Shizuku.pingBinder() && Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    Shizuku.requestPermission(404)
                }
            } catch (_: Throwable) { }
        }
    }

    fun start() {
        if (connJob?.isActive == true) return
        connJob = scope.launch {
            while (isActive) {
                try {
                    if (!isShizukuReady()) {
                        delay(1000L)
                        continue
                    }
                    if (!tryConnectAndListen()) {
                        launchDaemonOnce()
                        delay(450L)
                    }
                } catch (_: Throwable) {
                    delay(800L)
                }
            }
        }
    }

    fun stop() {
        try { daemonWriter?.println("OFF") } catch (_: Throwable) { }
        connJob?.cancel()
        connJob = null
        daemonWriter = null
    }

    private fun launchDaemonOnce() {
        try {
            val apkPath = context.packageCodePath
            val cmd = "CLASSPATH=$apkPath app_process /system/bin com.example.app404.ShizukuDaemon >/dev/null 2>&1 &"
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            )
            method.isAccessible = true
            val proc = method.invoke(null, arrayOf("sh", "-c", cmd), null, null) as Process
            proc.waitFor()
        } catch (_: Throwable) { }
    }

    private suspend fun tryConnectAndListen(): Boolean {
        return try {
            val socket = Socket("127.0.0.1", 40499)
            socket.tcpNoDelay = true
            val writer = PrintWriter(socket.getOutputStream(), true)
            daemonWriter = writer
            writer.println(if (prefs.engineEnabled()) "ON" else "OFF")

            val reader = BufferedReader(InputStreamReader(socket.getInputStream()))
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                val msg = line ?: continue
                if (!prefs.engineEnabled()) {
                    writer.println("OFF")
                    continue
                }
                if (msg.startsWith("EVENT\t")) {
                    processFastEvent(msg, writer)
                }
            }
            true
        } catch (_: Throwable) {
            daemonWriter = null
            false
        }
    }

    private suspend fun processFastEvent(msg: String, writer: PrintWriter) {
        val parts = msg.split("\t", limit = 6)
        if (parts.size < 6) return
        val pkg = parts[1]
        val acceptLabel = parts[2]
        val cx = parts[3]
        val cy = parts[4]
        val lines = parts[5].split("||")

        val booking = parser.parseLines(pkg, lines, acceptLabel) ?: return
        val sig = "${booking.appName}|${booking.fare}|${booking.pickupKm}|${booking.tripKm}|${booking.dropPickup}"
        val now = System.currentTimeMillis()
        if (sig == lastSignature && (now - lastActionTime) < 5000L) return

        val declineReason = ruleEngine.evaluate(booking)
        val dao = AppDatabase.getInstance(context).bookingDao()
        if (declineReason == null) {
            // Instant ~1ms tap via localhost TCP_NODELAY + InputManager injection
            writer.println("TAP:$cx,$cy")
            lastSignature = sig
            lastActionTime = now
            dao.insert(
                BookingLogEntity(
                    appName = booking.appName,
                    fare = booking.fare ?: 0.0,
                    pickupKm = booking.pickupKm,
                    tripKm = booking.tripKm,
                    dropPickup = booking.dropPickup,
                    status = "ACCEPTED",
                    reason = "Shizuku Fast-Accept (<10ms)"
                )
            )
        } else {
            lastSignature = sig
            lastActionTime = now
            dao.insert(
                BookingLogEntity(
                    appName = booking.appName,
                    fare = booking.fare ?: 0.0,
                    pickupKm = booking.pickupKm,
                    tripKm = booking.tripKm,
                    dropPickup = booking.dropPickup,
                    status = "DECLINED",
                    reason = declineReason
                )
            )
        }
    }
}
