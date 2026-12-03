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
            "com.ubercab.driver",
            "com.olacabs.oladriver", "com.olacabs.customer"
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

    private var tts: TextToSpeech? = null

    private fun announceAcceptedRide(booking: ParsedBooking) {
        if (!prefs.speakOnAccept()) return
        val farePart = booking.fare?.let { "Total fare ${it.toInt()} rupees." } ?: "Unlabeled fare."
        val pickupPart = if (booking.pickupKm > 0.0) "Pickup ${booking.pickupKm} kilometer." else ""
        val locLine = booking.dropPickup.lines()
            .firstOrNull { it.startsWith("Drop:") || it.startsWith("Location:") || it.startsWith("Pickup:") }
            ?.replace("Drop:", "Drop at")
            ?.replace("Location:", "Location")
            ?.replace("Pickup:", "Pickup from") ?: "${booking.appName} ride"
        val msg = "${booking.appName} ride accepted. $locLine. $pickupPart $farePart"
        try {
            if (tts == null) {
                tts = TextToSpeech(applicationContext) { status ->
                    if (status == TextToSpeech.SUCCESS) {
                        tts?.language = Locale("hi", "IN")
                        tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "ride_accept_tts")
                    }
                }
            } else {
                tts?.speak(msg, TextToSpeech.QUEUE_FLUSH, null, "ride_accept_tts")
            }
        } catch (_: Throwable) { }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (UpdateManager.isExpiredLockout(this)) { disconnectNow(); return }
        if (!prefs.engineEnabled()) return
        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        val isScreenOn = pm?.isInteractive ?: true
        if (!isScreenOn && !prefs.acceptScreenOff()) return
        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        val isScreenOn = pm?.isInteractive ?: true
        if (!isScreenOn && !prefs.acceptScreenOff()) return
        val candidateRoots = mutableListOf<AccessibilityNodeInfo>()
        try {
            windows?.forEach { w ->
                val r = w.root ?: return@forEach
                val wp = r.packageName?.toString()?.lowercase() ?: ""
                if (wp != packageName.lowercase() && (wp in BOOKING_PACKAGES || wp.contains("rapido") || wp.contains("uber") || wp.contains("ola"))) {
                    candidateRoots.add(r)
                }
            }
        } catch (_: Throwable) { }
        rootInActiveWindow?.let { r ->
            val wp = r.packageName?.toString()?.lowercase() ?: ""
            if (wp != packageName.lowercase() && (wp in BOOKING_PACKAGES || wp.contains("rapido") || wp.contains("uber") || wp.contains("ola"))) {
                if (candidateRoots.none { it == r }) candidateRoots.add(r)
            }
        }
        if (candidateRoots.isEmpty()) return
        var matchedRoot: AccessibilityNodeInfo? = null
        var parsedBooking: ParsedBooking? = null
        for (cand in candidateRoots) {
            val b = parser.parse(cand)
            if (b != null) {
                matchedRoot = cand
                parsedBooking = b
                break
            }
        }
        val root = matchedRoot ?: return
        val booking = parsedBooking ?: return
        val t0 = System.nanoTime()
        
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

    // App-specific accept dispatchers using natural human thumb touch (never robotic 0ms center click)
    private fun acceptForApp(appName: String, root: AccessibilityNodeInfo, buttonLabel: String?) {
        when (appName.lowercase()) {
            "uber" -> acceptUber(root, buttonLabel)
            "rapido" -> acceptRapido(root, buttonLabel)
            "ola" -> acceptOla(root, buttonLabel)
            else -> performHumanThumbTap(root, buttonLabel, delayRangeMs = 200L..380L)
        }
    }

    private fun acceptUber(root: AccessibilityNodeInfo, buttonLabel: String?) {
        // Uber Match / Accept bottom-sheet button: slight reaction pause + thumb tap
        performHumanThumbTap(root, buttonLabel ?: "Match", delayRangeMs = 190L..360L)
    }

    private fun acceptRapido(root: AccessibilityNodeInfo, buttonLabel: String?) {
        // Rapido Captain Accept button: thumb-zone randomized pixel gesture
        performHumanThumbTap(root, buttonLabel ?: "Accept", delayRangeMs = 170L..340L)
    }

    private fun acceptOla(root: AccessibilityNodeInfo, buttonLabel: String?) {
        performHumanThumbTap(root, buttonLabel ?: "Accept", delayRangeMs = 210L..410L)
    }

    private fun performHumanThumbTap(root: AccessibilityNodeInfo, label: String?, delayRangeMs: LongRange) {
        val targetNode = findClickableAcceptNode(root, label) ?: return
        val rect = Rect(); targetNode.getBoundsInScreen(rect)
        if (rect.width() <= 4 || rect.height() <= 4) return
        val isBoost = prefs.allowPostServer()
        val sx = (rect.width() * 0.24f).toInt().coerceAtLeast(5); val sy = (rect.height() * 0.20f).toInt().coerceAtLeast(4)
        val x1 = (rect.centerX() + Random.nextInt(-sx, sx + 1)).coerceIn(rect.left + 6, rect.right - 6).toFloat()
        val y1 = (rect.centerY() + Random.nextInt(-sy, sy + 1)).coerceIn(rect.top + 6, rect.bottom - 6).toFloat()
        val mx = (x1 + Random.nextInt(-4, 5)).coerceIn(rect.left + 4f, rect.right - 4f); val my = (y1 + Random.nextInt(-3, 4)).coerceIn(rect.top + 4f, rect.bottom - 4f)
        val x2 = (mx + Random.nextInt(-5, 6)).coerceIn(rect.left + 4f, rect.right - 4f); val y2 = (my + Random.nextInt(-4, 5)).coerceIn(rect.top + 4f, rect.bottom - 4f)
        val delay = if (isBoost) Random.nextLong(10L, 21L) else Random.nextLong(50L, 301L)
        val dur = Random.nextLong(60L, 120L)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val p = Path().apply { moveTo(x1, y1); quadTo(mx, my, x2, y2) }
                    dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0L, dur)).build(), null, null)
                }
            } catch (_: Throwable) { }
        }, delay)
    }

    private fun findClickableAcceptNode(node: AccessibilityNodeInfo, label: String?): AccessibilityNodeInfo? {
        val own = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
        if (own.isNotEmpty()) {
            val l = own.lowercase()
            val matched = if (!label.isNullOrBlank()) {
                l == label.lowercase() || l.contains(label.lowercase())
            } else {
                ACCEPT_PATTERN.matches(l)
            }
            if (matched) {
                var cur: AccessibilityNodeInfo? = node
                while (cur != null) {
                    if (cur.isClickable) return cur
                    cur = cur.parent
                }
                return node
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findClickableAcceptNode(child, label)
            if (found != null) return found
        }
        return null
    }

}
