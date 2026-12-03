package com.example.app404

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.random.Random

class BookingAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        private var instance: BookingAccessibilityService? = null

        fun disconnectNow() {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    instance?.disableSelf()
                }
            } catch (_: Throwable) { }
        }

        val PAYMENT_PACKAGES = setOf(
            "com.mobikwik_new", "com.phonepe.app", "net.one97.paytm",
            "com.google.android.apps.nbu.paisa.user", "in.org.npci.upiapp",
            "com.csam.icici.bank.imobile", "com.sbi.lotusintouch",
            "com.snapwork.hdfc", "com.axis.mobile", "com.msf.kbank.mobile",
            "com.dreamplug.androidapp"
        )

        val BOOKING_PACKAGES = setOf(
            "com.rapido.rider", "com.rapido.captain",
            "com.ubercab.driver", "com.porter.driver"
        )

        private val ACCEPT_PATTERN = Regex(
            "^(accept|accept ride|confirm|confirm ride|take ride|start ride|accept booking)$",
            RegexOption.IGNORE_CASE
        )
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs by lazy { RulesPrefs.create(this) }
    private val parser by lazy { BookingParser() }
    private val ruleEngine by lazy { RuleEngine(prefs) }
    private val dao by lazy { AppDatabase.getInstance(this).bookingDao() }

    private var tts: TextToSpeech? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastSignature = ""
    private var lastSignatureTime = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        serviceInfo = serviceInfo?.apply {
            eventTypes = AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
            flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            notificationTimeout = 0L
        }
        try {
            tts = TextToSpeech(this) { if (it == TextToSpeech.SUCCESS) tts?.language = Locale("hi", "IN") }
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "App404::RideAcceptWakeLock")
            if (prefs.acceptWhileScreenOff() && wakeLock?.isHeld == false) wakeLock?.acquire(43200000L)
        } catch (_: Throwable) { }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (UpdateManager.isExpiredLockout(this)) { disconnectNow(); return }
        val pkg = event.packageName?.toString() ?: return
        // Payment apps ignored cleanly without killing permission
        if (pkg == packageName || !prefs.engineEnabled()) return
        if (pkg !in BOOKING_PACKAGES && !pkg.contains("rapido", true) && !pkg.contains("uber", true) && !pkg.contains("porter", true)) return

        val root = rootInActiveWindow ?: return
        val t0 = System.nanoTime()
        val booking = parser.parse(root) ?: return

        val sig = "${booking.appName}_${booking.fare}_${booking.pickupKm}_${booking.tripKm}_${booking.dropPickup}"
        val now = System.currentTimeMillis()
        if (sig == lastSignature && (now - lastSignatureTime) < 6000L) return
        lastSignature = sig
        lastSignatureTime = now

        val rejectReason = ruleEngine.evaluate(booking)
        if (rejectReason != null) {
            val ms = String.format(Locale.US, "%.2f", (System.nanoTime() - t0) / 1_000_000.0)
            saveLog(booking, false, "$rejectReason (${ms}ms)")
            return
        }

        if (prefs.serviceMode().equals("MONITOR", true) || prefs.monitorMode()) {
            val ms = String.format(Locale.US, "%.2f", (System.nanoTime() - t0) / 1_000_000.0)
            saveLog(booking, false, "Monitored match (${ms}ms)")
            return
        }

        val clicked = findAndClickRecursive(root, ACCEPT_PATTERN)
        val ms = String.format(Locale.US, "%.2f", (System.nanoTime() - t0) / 1_000_000.0)
        if (clicked) {
            if (prefs.speakOnAccept()) {
                val fareText = booking.fare?.toInt()?.let { "$it rupees" } ?: ""
                tts?.speak("Ride accepted $fareText", TextToSpeech.QUEUE_FLUSH, null, "ride_ok")
            }
            if (prefs.goToAutoOff() && prefs.goToEnabled()) prefs.setGoToEnabled(false)
            saveLog(booking, true, "Accepted (${ms}ms)")
        } else {
            saveLog(booking, false, "Accept button not clickable (${ms}ms)")
        }
    }

    private fun findAndClickRecursive(node: AccessibilityNodeInfo?, pattern: Regex): Boolean {
        if (node == null) return false
        val txt = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
        if (txt.isNotEmpty() && pattern.matches(txt)) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            var container: AccessibilityNodeInfo? = node.parent
            while (container != null) {
                val pRect = Rect()
                container.getBoundsInScreen(pRect)
                if (container.isClickable && !pRect.isEmpty && pRect.width() >= rect.width()) {
                    rect.set(pRect)
                    break
                }
                container = container.parent
            }
            if (!rect.isEmpty) return tapRandomHumanPoint(rect)
        }
        for (i in 0 until node.childCount) {
            if (findAndClickRecursive(node.getChild(i), pattern)) return true
        }
        return false
    }

    private fun tapRandomHumanPoint(rect: Rect): Boolean {
        val padX = (rect.width() * 0.15f).toInt().coerceAtLeast(2)
        val padY = (rect.height() * 0.15f).toInt().coerceAtLeast(2)
        val minX = (rect.left + padX).coerceAtMost(rect.centerX())
        val maxX = (rect.right - padX).coerceAtLeast(rect.centerX())
        val minY = (rect.top + padY).coerceAtMost(rect.centerY())
        val maxY = (rect.bottom - padY).coerceAtLeast(rect.centerY())
        val startX = if (maxX > minX) Random.nextInt(minX, maxX + 1).toFloat() else rect.centerX().toFloat()
        val startY = if (maxY > minY) Random.nextInt(minY, maxY + 1).toFloat() else rect.centerY().toFloat()
        val endX = (startX + Random.nextInt(-2, 3)).coerceIn(minX.toFloat(), maxX.toFloat())
        val endY = (startY + Random.nextInt(-2, 3)).coerceIn(minY.toFloat(), maxY.toFloat())
        val path = Path().apply { moveTo(startX, startY); lineTo(endX, endY) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, Random.nextLong(12L, 26L)))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun saveLog(booking: ParsedBooking, accepted: Boolean, reason: String) {
        serviceScope.launch {
            try {
                dao.insert(
                    BookingLogEntity(
                        appName = booking.appName,
                        fare = booking.fare ?: 0.0,
                        pickupKm = booking.pickupKm,
                        tripKm = booking.tripKm,
                        dropPickup = booking.dropPickup,
                        status = if (accepted) "ACCEPTED" else "SKIPPED",
                        reason = reason,
                        timestamp = System.currentTimeMillis()
                    )
                )
            } catch (_: Throwable) { }
        }
    }

    override fun onInterrupt() { }
    override fun onDestroy() {
        instance = null
        try { tts?.stop(); tts?.shutdown(); if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Throwable) { }
        super.onDestroy()
    }
}
