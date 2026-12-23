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
    private var lastActivateClickMs: String? = null
    private var inFlightSig = ""
    private var inFlightUntil = 0L
    private val gestureThread by lazy {
        android.os.HandlerThread("App404GestureCb", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY).apply { start() }
    }
    private val gestureHandler by lazy { android.os.Handler(gestureThread.looper) }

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
        if (!prefs.engineEnabled()) return
        val pm = getSystemService(POWER_SERVICE) as? PowerManager
        val isScreenOn = pm?.isInteractive ?: true
        if (!isScreenOn && !prefs.acceptScreenOff()) return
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
            evaluateMonitorActivatePlanAndLog(booking, root, t0)
            return
        }

        val activateFlowActive = isEighteenPerKmToggleEnabled()
        var activateMsStr: String? = null
        if (activateFlowActive) {
            if (!enforceActivatePlanAfterRules(booking, root, t0, false)) {
                return
            }
            activateMsStr = String.format(Locale.US, "%.2f", (System.nanoTime() - t0) / 1_000_000.0)
        }
        val nowMs = System.currentTimeMillis()
        if (sig == inFlightSig && nowMs < inFlightUntil) return
        inFlightSig = sig
        inFlightUntil = nowMs + 1400L
        val freshRoot = rootInActiveWindow ?: root
        val gestureFirst = acceptForAppResult(booking.appName, freshRoot, "Accept")
        val actionClicked = if (!gestureFirst) findAndClickRecursive(freshRoot, ACCEPT_PATTERN) else false
        var clicked = gestureFirst || actionClicked
        val acceptMsStr = String.format(Locale.US, "%.2f", (System.nanoTime() - t0) / 1_000_000.0)
        val ms = String.format(Locale.US, "%.2f", (System.nanoTime() - t0) / 1_000_000.0)
        if (clicked) {
            if (prefs.speakOnAccept()) {
                val pKm = if (booking.pickupKm > 0.0) String.format(Locale.US, "%.1f km", booking.pickupKm) else ""
                val pPlace = booking.pickupText.trim().ifBlank {
                    booking.dropPickup.lines().firstOrNull { l -> l.trim().lowercase().startsWith("pickup:") }?.substringAfter(":")?.trim().orEmpty()
                }
                val dKm = if (booking.tripKm > 0.0) String.format(Locale.US, "%.1f km", booking.tripKm) else ""
                val dPlace = booking.dropText.trim().ifBlank {
                    booking.dropPickup.lines().firstOrNull { l -> l.trim().lowercase().startsWith("drop:") }?.substringAfter(":")?.trim().orEmpty()
                }
                val parts = mutableListOf<String>()
                if (pKm.isNotEmpty() || pPlace.isNotEmpty()) {
                    val pPart = listOf(pKm, pPlace).filter { it.isNotEmpty() }.joinToString(" ")
                    parts.add("Pickup $pPart")
                }
                if (dKm.isNotEmpty() || dPlace.isNotEmpty()) {
                    val dPart = listOf(dKm, dPlace).filter { it.isNotEmpty() }.joinToString(" ")
                    parts.add("Drop $dPart")
                }
                val speechText = if (parts.isNotEmpty()) parts.joinToString(", ") else {
                    val fareText = booking.fare?.toInt()?.let { "$it rupees" } ?: ""
                    "Ride accepted $fareText".trim()
                }
                tts?.speak(speechText, TextToSpeech.QUEUE_FLUSH, null, "ride_ok")
            }
            if (prefs.goToAutoOff() && prefs.goToEnabled()) prefs.setGoToEnabled(false)
            val okLabel = buildRideLogText(activateFlowActive, activateMsStr, acceptMsStr, "ACCEPTED", "Total ${ms}ms")
            saveLog(booking, true, okLabel)
        } else {
            val failLabel = buildRideLogText(activateFlowActive, activateMsStr, acceptMsStr, "MISS", "Total ${ms}ms")
            saveLog(booking, false, failLabel)
        }
    }

    private fun findAndClickActivateAcrossScreen(fallbackRoot: AccessibilityNodeInfo): Boolean {
        val actPattern = Regex("^(?i)activate\\s*plan.*$")
        try {
            val winList = windows
            if (winList != null) {
                for (w in winList) {
                    val wRoot = w?.root
                    if (wRoot != null && findAndClickRecursive(wRoot, actPattern)) {
                        return true
                    }
                }
            }
        } catch (_: Throwable) { }
        try {
            rootInActiveWindow?.let { activeRoot ->
                if (findAndClickRecursive(activeRoot, actPattern)) return true
            }
        } catch (_: Throwable) { }
        return findAndClickRecursive(fallbackRoot, actPattern)
    }

    private fun findAndClickRecursive(node: AccessibilityNodeInfo?, pattern: Regex): Boolean {
        if (node == null) return false
        val txt = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
        if (txt.isNotEmpty() && pattern.matches(txt) && node.isVisibleToUser && node.isEnabled) {
            val rect = Rect()
            node.getBoundsInScreen(rect)
            var container: AccessibilityNodeInfo? = node.parent
            while (container != null) {
                val pRect = Rect()
                container.getBoundsInScreen(pRect)
                if (container.isClickable && container.isEnabled && !pRect.isEmpty && pRect.width() <= (rect.width() * 1.25f).toInt() && pRect.height() <= (rect.height() * 1.8f).toInt()) {
                    rect.set(pRect)
                    break
                }
                container = container.parent
            }
            if (!rect.isEmpty) {
                val clickTarget = when { node.isClickable && node.isEnabled -> node; container?.isClickable == true && container.isEnabled -> container; else -> null }
                val tapped = tapRandomHumanPointWithFallback(rect, clickTarget)
                if (tapped) return true
                if (clickTarget != null && clickTarget.isClickable) {
                    if (clickTarget.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) return true
                }
            }
        }
        for (i in 0 until node.childCount) {
            if (findAndClickRecursive(node.getChild(i), pattern)) return true
        }
        return false
    }

    private var lastThumbX: Float = -1f
    private var lastThumbY: Float = -1f

    private fun buildThumbImpressionGesture(rect: Rect, durationMs: Long): GestureDescription {
        val insetX = (rect.width() * 0.22f).toInt().coerceAtMost((rect.width() / 4).coerceAtLeast(0))
        val insetY = (rect.height() * 0.22f).toInt().coerceAtMost((rect.height() / 4).coerceAtLeast(0))
        val left = (rect.left + insetX).toFloat()
        val right = (rect.right - insetX).toFloat()
        val top = (rect.top + insetY).toFloat()
        val bottom = (rect.bottom - insetY).toFloat()

        val cx = if (right > left) rect.exactCenterX().coerceIn(left, right) else rect.exactCenterX()
        val cy = if (bottom > top) rect.exactCenterY().coerceIn(top, bottom) else rect.exactCenterY()

        val dx = if (right - left > 6f) (Random.nextFloat() * 4f - 2f) else 0f
        val dy = if (bottom - top > 6f) (Random.nextFloat() * 4f - 2f) else 0f
        val x = (cx + dx).coerceIn(rect.left + 1f, rect.right - 1f)
        val y = (cy + dy).coerceIn(rect.top + 1f, rect.bottom - 1f)

        lastThumbX = x
        lastThumbY = y

        val tapDur = durationMs.coerceIn(35L, 75L)
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x, y)
        }
        return GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, tapDur))
            .build()
    }

    private fun performHumanThumbTap(root: AccessibilityNodeInfo, label: String?, delayRangeMs: LongRange): Boolean {
        val targetNode = findClickableAcceptNode(root, label) ?: return false
        val rect = Rect(); targetNode.getBoundsInScreen(rect)
        if (rect.width() <= 4 || rect.height() <= 4) return false
        if (!targetNode.isVisibleToUser || !targetNode.isEnabled) return false
        val isBoost = prefs.allowPostServer()
        val delay = if (isBoost) Random.nextLong(10L, 21L) else Random.nextLong(delayRangeMs.first, delayRangeMs.last + 1)
        val dur = Random.nextLong(48L, 88L)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            try {
                val liveRoot = rootInActiveWindow ?: root
                val liveNode = findClickableAcceptNode(liveRoot, label) ?: targetNode
                if (!liveNode.isVisibleToUser || !liveNode.isEnabled) return@postDelayed
                val liveRect = Rect(); liveNode.getBoundsInScreen(liveRect)
                if (liveRect.width() <= 4 || liveRect.height() <= 4) return@postDelayed
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val fallbackDone = java.util.concurrent.atomic.AtomicBoolean(false)
                    val cb = object : AccessibilityService.GestureResultCallback() {
                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (liveNode.isVisibleToUser && liveNode.isEnabled && fallbackDone.compareAndSet(false, true)) {
                                try { liveNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Throwable) { }
                            }
                        }
                    }
                    val ok = dispatchGesture(buildThumbImpressionGesture(liveRect, dur), cb, gestureHandler)
                    if (!ok && fallbackDone.compareAndSet(false, true)) {
                        liveNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    }
                } else {
                    liveNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                }
            } catch (_: Throwable) {
                try { targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Throwable) { }
            }
        }, delay)
        return true
    }

    private fun isStrictButtonLabel(text: String, label: String?): Boolean {
        val clean = text.replace(Regex("\\s+"), " ").trim().lowercase()
        if (clean.isEmpty()) return false
        if (!label.isNullOrBlank()) {
            val target = label.replace(Regex("\\s+"), " ").trim().lowercase()
            if (target == "activate plan" || target.contains("activate")) {
                return clean == "activate plan" || clean.startsWith("activate plan")
            }
            if (target == "accept" || target.contains("accept")) {
                return ACCEPT_PATTERN.matches(clean) || clean == "accept"
            }
            return clean == target
        }
        return ACCEPT_PATTERN.matches(clean)
    }

    private fun resolveSafeButtonNode(node: AccessibilityNodeInfo, label: String?): AccessibilityNodeInfo? {
        val own = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
        if (own.isNotEmpty() && isStrictButtonLabel(own, label)) {
            val leafRect = Rect()
            node.getBoundsInScreen(leafRect)
            var cur: AccessibilityNodeInfo? = node
            var hops = 0
            while (cur != null && hops < 3) {
                val r = Rect()
                cur.getBoundsInScreen(r)
                val reasonableSize = r.width() > 8 && r.height() > 8 &&
                    (leafRect.isEmpty || (r.width() <= leafRect.width() * 3 + 120 && r.height() <= leafRect.height() * 3 + 120))
                if (cur.isClickable && cur.isEnabled && cur.isVisibleToUser && reasonableSize) {
                    return cur
                }
                cur = cur.parent
                hops++
            }
            if (node.isVisibleToUser && node.isEnabled && leafRect.width() > 8 && leafRect.height() > 8) {
                return node
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = resolveSafeButtonNode(child, label)
            if (found != null) return found
        }
        return null
    }

    private fun findClickableAcceptNode(node: AccessibilityNodeInfo, label: String?): AccessibilityNodeInfo? {
        return resolveSafeButtonNode(node, label)
    }


    private fun isEighteenPerKmToggleEnabled(): Boolean {
        return try {
            val p = prefs
            val methodNames = listOf(
                "isEighteenPerKmEnabled",
                "is18PerKmEnabled",
                "isRate18Enabled",
                "activateBeforeAccept"
            )
            for (name in methodNames) {
                try {
                    val m = p.javaClass.getMethod(name)
                    val res = m.invoke(p)
                    if (res is Boolean) return res
                } catch (_: Throwable) {}
            }
            val sp = getSharedPreferences("app404_prefs", android.content.Context.MODE_PRIVATE)
            val keys = listOf("eighteen_per_km", "rate_18_per_km", "is_18_per_km", "activate_before_accept")
            for (k in keys) {
                if (sp.contains(k)) return sp.getBoolean(k, false)
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    private fun findAndClickActivatePlanEveryRide(rootNode: android.view.accessibility.AccessibilityNodeInfo?): Boolean {
        val dm = try {
            resources.displayMetrics
        } catch (_: Throwable) {
            android.content.res.Resources.getSystem().displayMetrics
        }
        val screenH = dm.heightPixels.coerceAtLeast(1)
        val tolY = screenH * 0.05f
        val actRegex = Regex("(?i).*activate\\s*plan.*")

        fun findInRoot(root: android.view.accessibility.AccessibilityNodeInfo?): Pair<android.view.accessibility.AccessibilityNodeInfo, android.graphics.Rect>? {
            if (root == null) return null
            val candidates = ArrayList<android.view.accessibility.AccessibilityNodeInfo>()
            val direct = try {
                root.findAccessibilityNodeInfosByText("Activate Plan")
            } catch (_: Throwable) {
                emptyList()
            }
            if (direct.isNotEmpty()) {
                for (m in direct) if (m != null) candidates.add(m)
            } else {
                fun walk(n: android.view.accessibility.AccessibilityNodeInfo?, depth: Int) {
                    if (n == null || depth > 24) return
                    candidates.add(n)
                    val cc = try { n.childCount } catch (_: Throwable) { 0 }
                    for (i in 0 until cc) {
                        val ch = try { n.getChild(i) } catch (_: Throwable) { null }
                        if (ch != null) walk(ch, depth + 1)
                    }
                }
                walk(root, 0)
            }

            for (node in candidates) {
                val visible = try { node.isVisibleToUser } catch (_: Throwable) { true }
                if (!visible) continue
                val txt = node.text?.toString()?.trim() ?: ""
                val desc = node.contentDescription?.toString()?.trim() ?: ""
                val matchesText = (txt.isNotEmpty() && actRegex.containsMatchIn(txt)) ||
                    (desc.isNotEmpty() && actRegex.containsMatchIn(desc))
                if (!matchesText) continue

                var buttonNode: android.view.accessibility.AccessibilityNodeInfo? = node
                var hops = 0
                while (buttonNode != null && hops < 10) {
                    val isClick = try { buttonNode.isClickable } catch (_: Throwable) { false }
                    if (isClick) break
                    buttonNode = buttonNode.parent
                    hops++
                }
                val candidate = buttonNode ?: node
                val candVisible = try { candidate.isVisibleToUser } catch (_: Throwable) { true }
                if (!candVisible) continue

                val rect = android.graphics.Rect()
                val gotBounds = try {
                    candidate.getBoundsInScreen(rect)
                    true
                } catch (_: Throwable) {
                    false
                }
                if (!gotBounds || rect.width() < 24 || rect.height() < 20) continue
                if (rect.top < 0 || rect.bottom > (screenH + tolY).toInt()) continue
                return Pair(candidate, rect)
            }
            return null
        }

        val primaryRoot = rootNode ?: try { rootInActiveWindow } catch (_: Throwable) { null }
        var match = findInRoot(primaryRoot)
        if (match == null) {
            val activeWinRoot = try { rootInActiveWindow } catch (_: Throwable) { null }
            if (activeWinRoot != null && activeWinRoot !== primaryRoot) {
                match = findInRoot(activeWinRoot)
            }
        }
        if (match == null) {
            try {
                val winList = windows
                if (winList != null) {
                    for (w in winList) {
                        val wr = try { w?.root } catch (_: Throwable) { null }
                        if (wr != null && wr !== primaryRoot) {
                            match = findInRoot(wr)
                            if (match != null) break
                        }
                    }
                }
            } catch (_: Throwable) {}
        }

        val (target, chosenRect) = match ?: return false

        var thumbGestureOk = false
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
            val dur = java.util.concurrent.ThreadLocalRandom.current().nextLong(48L, 88L)
            val gesture = buildThumbImpressionGesture(chosenRect, dur)
            thumbGestureOk = try {
                dispatchConfirmedGesture(chosenRect, null, dur)
            } catch (_: Throwable) {
                false
            }
        }

        val clickOk: Boolean = if (thumbGestureOk) {
            true
        } else {
            try {
                target.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            } catch (_: Throwable) {
                false
            }
        }

        return clickOk
    }

    private fun waitAfterActivatePlan250Ms() {
        val minDelayNs = 250_000_000L
        val clickDoneNs = System.nanoTime()
        try {
            Thread.sleep(250L)
        } catch (_: InterruptedException) { }
        while ((System.nanoTime() - clickDoneNs) < minDelayNs) {
            Thread.yield()
        }
    }

    private fun shouldBypassActivatePlanForRate20(booking: ParsedBooking?): Boolean {
        val fare = booking?.fare ?: return false
        val km = booking.tripKm
        if (fare <= 0.0 || km <= 0.0) return false
        return (fare / km) >= 20.0
    }

    private fun enforceActivatePlanAfterRules(
        booking: ParsedBooking?,
        rootNode: android.view.accessibility.AccessibilityNodeInfo?,
        startNs: Long,
        isMonitorMode: Boolean
    ): Boolean {
        if (!isEighteenPerKmToggleEnabled()) {
            return true
        }
        if (shouldBypassActivatePlanForRate20(booking)) {
            return true
        }
        val actClickStartNs = System.nanoTime()
        val clicked = findAndClickActivatePlanEveryRide(rootNode)
        if (!clicked) {
            lastActivateClickMs = null
            val ms = String.format(Locale.US, "%.2f", (System.nanoTime() - startNs) / 1_000_000.0)
            val b = booking
            if (b != null) {
                if (isMonitorMode) {
                    saveLog(b, false, "Monitored match: Activate plan not found (${ms}ms)")
                } else {
                    saveLog(b, false, "Declined: Activate plan not found (${ms}ms)")
                }
            }
            return false
        }
        lastActivateClickMs = String.format(Locale.US, "%.2f", (System.nanoTime() - actClickStartNs) / 1_000_000.0)
        waitAfterActivatePlan250Ms()
        return true
    }

    private fun evaluateMonitorActivatePlanAndLog(
        booking: ParsedBooking,
        rootNode: android.view.accessibility.AccessibilityNodeInfo?,
        startNs: Long
    ) {
        if (!isEighteenPerKmToggleEnabled()) {
            val msStr = String.format(Locale.US, "%.2fms", (System.nanoTime() - startNs) / 1_000_000.0)
            saveLog(booking, false, "Monitored match ($msStr)")
            return
        }
        if (shouldBypassActivatePlanForRate20(booking)) {
            val msStr = String.format(Locale.US, "%.2fms", (System.nanoTime() - startNs) / 1_000_000.0)
            saveLog(booking, false, "Monitored match ($msStr)")
            return
        }
        val clicked = findAndClickActivatePlanEveryRide(rootNode)
        if (!clicked) {
            val ms = String.format(Locale.US, "%.2f", (System.nanoTime() - startNs) / 1_000_000.0)
            saveLog(booking, false, "Declined: Activate plan not found (${ms}ms)")
            return
        }
        waitAfterActivatePlan250Ms()
        val msStr = String.format(Locale.US, "%.2fms", (System.nanoTime() - startNs) / 1_000_000.0)
        saveLog(booking, false, "Monitored match: Activate plan clicked ($msStr)")
    }
}
