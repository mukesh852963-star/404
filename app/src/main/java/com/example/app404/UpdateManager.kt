package com.example.app404

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.CountDownTimer
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

object UpdateManager {

    private const val VERSION_JSON_URL =
        "https://raw.githubusercontent.com/mukesh852963-star/404/main/version.json"
    private const val PREF_NAME = "app404_update_state"
    private const val CHANNEL_ID = "app404_force_update"
    private const val NOTIF_ID = 40499
    private const val GRACE_PERIOD_MS = 24L * 60L * 60L * 1000L // 24 Hours

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeDialog: AlertDialog? = null
    private var activeTimer: CountDownTimer? = null

    fun getCurrentVersionCode(context: Context): Long {
        return try {
            val pInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pInfo.longVersionCode else {
                @Suppress("DEPRECATION")
                pInfo.versionCode.toLong()
            }
        } catch (_: Throwable) {
            1L
        }
    }

    fun isUpdateAvailable(context: Context): Boolean {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val latestCode = sp.getLong("latest_version_code", 0L)
        return latestCode > getCurrentVersionCode(context)
    }

    fun isExpiredLockout(context: Context): Boolean {
        if (!isUpdateAvailable(context)) return false
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val releaseMs = sp.getLong("release_timestamp_ms", 0L)
        if (releaseMs <= 0L) return false
        return System.currentTimeMillis() >= (releaseMs + GRACE_PERIOD_MS)
    }

    fun getRemainingMillis(context: Context): Long {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val releaseMs = sp.getLong("release_timestamp_ms", 0L)
        if (releaseMs <= 0L) return GRACE_PERIOD_MS
        val deadline = releaseMs + GRACE_PERIOD_MS
        return (deadline - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    fun checkInBackground(context: Context, onStateReady: (() -> Unit)? = null) {
        val appCtx = context.applicationContext
        executor.execute {
            try {
                val conn = (URL(VERSION_JSON_URL + "?t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 4000
                    requestMethod = "GET"
                }
                if (conn.responseCode == 200) {
                    val raw = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(raw)
                    val latestCode = json.optLong("latestVersionCode", 0L)
                    val releaseMs = json.optLong("releaseTimestampMs", System.currentTimeMillis())
                    val apkUrl = json.optString("apkUrl", "")
                    val notes = json.optString("releaseNotes", "New update available.")

                    appCtx.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
                        .putLong("latest_version_code", latestCode)
                        .putLong("release_timestamp_ms", releaseMs)
                        .putString("apk_url", apkUrl)
                        .putString("release_notes", notes)
                        .apply()
                }
                conn.disconnect()
            } catch (_: Throwable) {
                // Keep cached values if offline or slow network
            }

            mainHandler.post {
                evaluateNotificationsAndDisconnect(appCtx)
                onStateReady?.invoke()
            }
        }
    }

    fun evaluateNotificationsAndDisconnect(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (!isUpdateAvailable(context)) {
            nm.cancel(NOTIF_ID)
            return
        }

        if (isExpiredLockout(context)) {
            // 24h expired: Stop floating overlay and disconnect Accessibility immediately
            try {
                context.stopService(Intent(context, OverlayService::class.java))
            } catch (_: Throwable) { }
            BookingAccessibilityService.disconnectNow()
            showCountdownNotification(context, 0L, locked = true)
        } else {
            showCountdownNotification(context, getRemainingMillis(context), locked = false)
        }
    }

    private fun showCountdownNotification(context: Context, remMs: Long, locked: Boolean) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "App Update Alerts",
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(ch)
        }

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("trigger_update_now", true)
        }
        val pi = PendingIntent.getActivity(
            context,
            4041,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hrs = remMs / (1000 * 60 * 60)
        val mins = (remMs / (1000 * 60)) % 60
        val title = if (locked) {
            "404 Disconnected — Update Required"
        } else {
            "New 404 Update Available (${hrs}h ${mins}m left)"
        }
        val body = if (locked) {
            "24-hour grace period ended. Tap Update Now to restore Accessibility & services."
        } else {
            "Update within ${hrs}h ${mins}m before auto-disconnect."
        }

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setOngoing(true)
            .setContentIntent(pi)
            .addAction(android.R.drawable.stat_sys_download_done, "Update Now", pi)
            .build()

        nm.notify(NOTIF_ID, notif)
    }

    fun checkAndEnforceOnActivity(activity: Activity) {
        if (activity.intent?.getBooleanExtra("trigger_update_now", false) == true) {
            activity.intent.removeExtra("trigger_update_now")
            if (isUpdateAvailable(activity)) {
                startInAppApkDownload(activity)
            }
        }

        // Show cached state immediately, then refresh from GitHub
        if (isUpdateAvailable(activity)) {
            showUpdateDialog(activity, isExpiredLockout(activity))
        }
        checkInBackground(activity) {
            if (!activity.isFinishing && isUpdateAvailable(activity)) {
                showUpdateDialog(activity, isExpiredLockout(activity))
            }
        }
    }

    private fun showUpdateDialog(activity: Activity, locked: Boolean) {
        if (activity.isFinishing) return
        activeTimer?.cancel()
        activeDialog?.dismiss()

        val sp = activity.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val notes = sp.getString("release_notes", "A new version of 404 is ready.") ?: ""

        val builder = AlertDialog.Builder(activity)
            .setTitle(if (locked) "⛔ App Disconnected — Update Required" else "🚀 New Update Available")
            .setMessage("$notes\n\nTime remaining: calculating...")
            .setCancelable(!locked)
            .setPositiveButton("Update Now", null)

        if (!locked) {
            builder.setNegativeButton("Later") { d, _ ->
                activeTimer?.cancel()
                d.dismiss()
            }
        }

        val dialog = builder.create()
        dialog.setCanceledOnTouchOutside(!locked)
        dialog.show()
        activeDialog = dialog

        dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.setOnClickListener {
            startInAppApkDownload(activity)
        }

        val rem = getRemainingMillis(activity)
        if (rem <= 0L || locked) {
            dialog.setMessage("$notes\n\n⛔ 24-hour timer expired. All permissions & actions are disconnected until you update.")
        } else {
            activeTimer = object : CountDownTimer(rem, 1000L) {
                override fun onTick(millisUntilFinished: Long) {
                    val h = millisUntilFinished / 3600000
                    val m = (millisUntilFinished % 3600000) / 60000
                    val s = (millisUntilFinished % 60000) / 1000
                    dialog.setMessage(
                        "$notes\n\n⏳ Auto-Disconnect Timer: ${String.format("%02d:%02d:%02d", h, m, s)}\n(24 घंटे के अंदर अपडेट न करने पर ऐप डिस्कनेक्ट हो जाएगी)"
                    )
                }
                override fun onFinish() {
                    evaluateNotificationsAndDisconnect(activity)
                    showUpdateDialog(activity, locked = true)
                }
            }.start()
        }
    }

    fun startInAppApkDownload(context: Context) {
        val sp = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val url = sp.getString("apk_url", "") ?: ""
        if (url.isBlank()) {
            Toast.makeText(context, "Update URL not configured yet.", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val fileName = "app404_update.apk"
            try {
                val existing = java.io.File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    fileName
                )
                if (existing.exists()) existing.delete()
            } catch (_: Throwable) { }

            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle("404 App Update")
                .setDescription("Downloading latest version...")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                .setAllowedOverMetered(true)

            val appCtx = context.applicationContext
            var downloadId = -1L

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context, intent: Intent) {
                    val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                    if (downloadId != -1L && id == downloadId) {
                        try { appCtx.unregisterReceiver(this) } catch (_: Throwable) { }
                        try {
                            val apkUri = dm.getUriForDownloadedFile(downloadId)
                            if (apkUri != null) {
                                val installIntent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                appCtx.startActivity(installIntent)
                            } else {
                                mainHandler.post {
                                    Toast.makeText(appCtx, "Update downloaded; open Downloads to install.", Toast.LENGTH_LONG).show()
                                }
                            }
                        } catch (installErr: Throwable) {
                            mainHandler.post {
                                Toast.makeText(appCtx, "Install launch failed: ${installErr.message}", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appCtx.registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                appCtx.registerReceiver(receiver, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE))
            }

            downloadId = dm.enqueue(req)
            Toast.makeText(context, "Downloading new 404 update...", Toast.LENGTH_LONG).show()
        } catch (t: Throwable) {
            mainHandler.post {
                Toast.makeText(context, "Download failed (${t.javaClass.simpleName}): opening browser...", Toast.LENGTH_LONG).show()
            }
            try {
                val browser = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(browser)
            } catch (_: Throwable) {
                mainHandler.post {
                    Toast.makeText(context, "Update failed: check internet or APK URL.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
}
