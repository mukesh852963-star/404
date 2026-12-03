package com.example.app404

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import java.util.Locale
import java.util.Locale
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import kotlin.random.Random
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BookingAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var engineActive: Boolean = false
    private var mode: String = "monitor"
    private val parser by lazy { BookingParser() }
    private val prefs by lazy { RulesPrefs.create(this) }
    private val ruleEngine by lazy { RuleEngine(prefs) }

    private val _statusFlow = MutableStateFlow(ServiceStatus())
    val statusFlow: StateFlow<ServiceStatus> = _statusFlow.asStateFlow()

    private var lastSignature = ""
    private var lastBookingTime = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        try {
            tts = TextToSpeech(this) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    tts?.language = Locale("hi", "IN")
                }
            }
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "App404::RideAcceptWakeLock")
            if (prefs.acceptWhileScreenOff() && wakeLock?.isHeld == false) {
                wakeLock?.acquire(12 * 60 * 60 * 1000L)
            }
        } catch (_: Throwable) { }
        instance = this
        val info = serviceInfo ?: return
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        info.notificationTimeout = 60
        setServiceInfo(info)

        engineActive = prefs.engineEnabled()
        mode = prefs.serviceMode()
        _statusFlow.value = _statusFlow.value.copy(serviceConnected = true, engineOn = engineActive, mode = mode)
    }
    private var tts: TextToSpeech? = null
    private var wakeLock: PowerManager.WakeLock? = null
            }
            val pm = getSystemService(POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "App404::RideAcceptWakeLock")
            if (prefs.acceptWhileScreenOff() && wakeLock?.isHeld == false) {
                wakeLock?.acquire(12 * 60 * 60 * 1000L)
            }
        } catch (_: Throwable) { }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (UpdateManager.isExpiredLockout(this)) {
            disconnectNow()
            return
        }

        val pkg = event.packageName?.toString() ?: return
        if (pkg in PAYMENT_PACKAGES) {
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                    disableSelf()
                }
            } catch (_: Throwable) { }
            return
        }

        engineActive = prefs.engineEnabled()
        mode = prefs.serviceMode()
        if (!engineActive || event == null) return

        val candidateRoots = mutableListOf<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { candidateRoots.add(it) }
        windows?.forEach { w -> w.root?.let { candidateRoots.add(it) } }
        event.source?.let { candidateRoots.add(it) }

        var matchedRoot: AccessibilityNodeInfo? = null
        var booking: ParsedBooking? = null
        for (node in candidateRoots) {
            val pkg = node.packageName?.toString() ?: continue
            if (!isBookingApp(pkg)) continue
            val parsed = parser.parse(node)
            if (parsed != null) {
                matchedRoot = node
                booking = parsed
                break
            }
        }

        if (booking == null || matchedRoot == null) return

        val now = System.currentTimeMillis()
        val sig = "${booking.appName}|${booking.fare}|${booking.pickupKm}|${booking.tripKm}|${booking.dropPickup.take(35)}"
        if (sig == lastSignature && (now - lastBookingTime) < 6000L) return

        lastSignature = sig
        lastBookingTime = now

        val declineReason = ruleEngine.evaluate(booking)
        val accepted = declineReason == null

        if (mode == "active") {
            if (accepted) {
                val clicked = clickTarget(matchedRoot, ACCEPT_BUTTONS)
                if (clicked && prefs.goToEnabled() && prefs.goToAutoOff()) {
                    prefs.setGoToEnabled(false)
                }
            } else if (prefs.declineMode() == "skip") {
                clickTarget(matchedRoot, DECLINE_BUTTONS)
            }
        }

        val reason = if (accepted) {
            "Accepted (${mode.uppercase()}): ₹${booking.fare ?: 0} | P:${booking.pickupKm}km | T:${booking.tripKm}km"
        } else {
            declineReason ?: "Declined"
        }

        saveLog(booking, accepted, reason)
    }

    private fun clickTarget(root: AccessibilityNodeInfo, pattern: Regex): Boolean {
        if (findAndClickRecursive(root, pattern)) return true
        windows?.forEach { w ->
            val r = w.root ?: return@forEach
            if (findAndClickRecursive(r, pattern)) return true
        }
        return false
    }

    private fun findAndClickRecursive(node: AccessibilityNodeInfo?, pattern: Regex): Boolean {
        if (node == null) return false
        val txt = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
        if (txt.isNotEmpty() && pattern.matches(txt)) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            // If text node bounds are tiny, walk up to its clickable container button bounds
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
            if (!rect.isEmpty) {
                return tapRandomHumanPoint(rect)
            }
        }
        for (i in 0 until node.childCount) {
            if (findAndClickRecursive(node.getChild(i), pattern)) return true
        }
        return false
    }

    private fun tapRandomHumanPoint(rect: Rect): Boolean {
        // Keep a safe 15% inner padding so taps never miss the button edge
        val padX = (rect.width() * 0.15f).toInt().coerceAtLeast(2)
        val padY = (rect.height() * 0.15f).toInt().coerceAtLeast(2)
        val minX = (rect.left + padX).coerceAtMost(rect.centerX())
        val maxX = (rect.right - padX).coerceAtLeast(rect.centerX())
        val minY = (rect.top + padY).coerceAtMost(rect.centerY())
        val maxY = (rect.bottom - padY).coerceAtLeast(rect.centerY())

        val startX = if (maxX > minX) Random.nextInt(minX, maxX + 1).toFloat() else rect.centerX().toFloat()
        val startY = if (maxY > minY) Random.nextInt(minY, maxY + 1).toFloat() else rect.centerY().toFloat()

        // Slight 1-3px finger micro-drift + randomized 12ms-25ms touch duration
        val endX = (startX + Random.nextInt(-2, 3)).coerceIn(minX.toFloat(), maxX.toFloat())
        val endY = (startY + Random.nextInt(-2, 3)).coerceIn(minY.toFloat(), maxY.toFloat())
        val durationMs = Random.nextLong(12L, 26L)

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    private fun saveLog(booking: ParsedBooking, accepted: Boolean, reason: String) {
        val dao = AppDatabase.getInstance(this).bookingDao()
        serviceScope.launch {
            dao.insert(
                BookingLogEntity(
                    appName = booking.appName,
                    fare = booking.fare ?: 0.0,
                    pickupKm = booking.pickupKm,
                    tripKm = booking.tripKm,
                    dropPickup = booking.dropPickup,
                    status = if (accepted) "ACCEPTED" else "DECLINED",
                    reason = reason
                )
            )
        }
    }

    private fun isBookingApp(pkg: String): Boolean = pkg in BOOKING_PACKAGES

    fun toggleEngine(active: Boolean) {
        engineActive = active
        _statusFlow.value = _statusFlow.value.copy(engineOn = active)
    }

    fun setMode(m: String) {
        mode = m
        _statusFlow.value = _statusFlow.value.copy(mode = m)
    }

    override fun onInterrupt() {
        _statusFlow.value = _statusFlow.value.copy(serviceConnected = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        _statusFlow.value = _statusFlow.value.copy(serviceConnected = false)
    }

    data class ServiceStatus(
        val serviceConnected: Boolean = false,
        val engineOn: Boolean = false,
        val mode: String = "monitor"
    )

    companion object {
        @Volatile
        private var instance: BookingAccessibilityService? = null

        fun disconnectNow() {
            try {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                    instance?.disableSelf()
                }
            } catch (_: Throwable) { }
        }

                val PAYMENT_PACKAGES = setOf(
            "com.mobikwik_new",
            "com.phonepe.app",
            "net.one97.paytm",
            "com.google.android.apps.nbu.paisa.user",
            "in.org.npci.upiapp",
            "com.csam.icici.bank.imobile",
            "com.sbi.lotusintouch",
            "com.snapwork.hdfc",
            "com.axis.mobile",
            "com.msf.kbank.mobile",
            "com.dreamplug.androidapp"
        )
        val BOOKING_PACKAGES = setOf(
            "com.rapido.rider",
            "com.rapido.captain",
            "com.ubercab.driver",
            "com.porter.driver"
        )
        private val ACCEPT_BUTTONS = Regex("(?i)^(accept|accept ride|confirm|confirm booking|take ride|approve|yes)$")
        private val DECLINE_BUTTONS = Regex("(?i)^(decline|reject|skip|pass|cancel|no)$")
    }
}
