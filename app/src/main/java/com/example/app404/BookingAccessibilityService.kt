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
    private var lastClickFailReason: String = "ACCEPT_NOT_CONFIRMED"
    private var lastActivateFailReason: String = "ACTIVATE_PLAN_NOT_FOUND"
    private var lastActivateDetailReason: String = "ACTIVATE_PLAN_NOT_FOUND"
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
            activateMsStr = if (shouldBypassActivatePlanForRate20(booking)) {
                "Bypassed (>=20/km)"
            } else {
                val actDoneNs = System.nanoTime()
                val actClickNs = (actDoneNs - 250_000_000L).coerceAtLeast(t0)
                String.format(Locale.US, "%.2f", (actClickNs - t0) / 1_000_000.0)
            }
        }
        val nowMs = System.currentTimeMillis()
        if (sig == inFlightSig && nowMs < inFlightUntil) return
        inFlightSig = sig
        inFlightUntil = nowMs + 1400L
        val freshRoot = rootInActiveWindow ?: root
        lastClickFailReason = "ACCEPT_NOT_CONFIRMED"
        val gestureFirst = acceptForAppResult(booking.appName, freshRoot, "Accept")
        val gestureFailReason = if (!gestureFirst) lastClickFailReason else ""
        val actionClicked = if (!gestureFirst) findAndClickRecursive(freshRoot, ACCEPT_PATTERN) else false
        val clicked = gestureFirst
        lastClickFailReason = when {
            gestureFirst -> "CONFIRMED: Accept gesture completed"
            actionClicked -> "CANCELLED_STRICT: Accept gesture not confirmed (fallback ACTION_CLICK tried)"
            gestureFailReason.isNotBlank() -> "CANCELLED_STRICT: $gestureFailReason"
            else -> "CANCELLED_STRICT: Accept click not confirmed"
        }
        if (!clicked) {
            inFlightUntil = 0L
        }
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
            val okLabel = buildRideLogText(activateFlowActive, activateMsStr, acceptMsStr, "ACCEPTED", "$lastClickFailReason | Total ${ms}ms")
            saveLog(booking, true, okLabel)
        } else {
            val failLabel = buildRideLogText(activateFlowActive, activateMsStr, acceptMsStr, "MISS", "$lastClickFailReason | Total ${ms}ms")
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
        val padX = (rect.width() * 0.14f).toInt().coerceAtLeast(6)
        val padY = (rect.height() * 0.16f).toInt().coerceAtLeast(5)
        val minX = (rect.left + padX).coerceAtMost(rect.centerX()).toFloat()
        val maxX = (rect.right - padX).coerceAtLeast(rect.centerX()).toFloat()
        val minY = (rect.top + padY).coerceAtMost(rect.centerY()).toFloat()
        val maxY = (rect.bottom - padY).coerceAtLeast(rect.centerY()).toFloat()

        // Center-locked safe tap inside button bounds (prevents edge/outside drift)
        val biasX = if (maxX > minX) (Random.nextFloat() * 4f - 2f) else 0f
        val biasY = if (maxY > minY) (Random.nextFloat() * 4f - 2f) else 0f

        var cx = (rect.centerX() + biasX).coerceIn(minX, maxX)
        var cy = (rect.centerY() + biasY).coerceIn(minY, maxY)

        if (lastThumbX >= 0f && lastThumbY >= 0f) {
            var tries = 0
            while (tries < 5 && kotlin.math.hypot((cx - lastThumbX).toDouble(), (cy - lastThumbY).toDouble()) < 12.0) {
                cx = if (maxX > minX) (minX + Random.nextFloat() * (maxX - minX)) else rect.centerX().toFloat()
                cy = if (maxY > minY) (minY + Random.nextFloat() * (maxY - minY)) else rect.centerY().toFloat()
                tries++
            }
        }
        lastThumbX = cx
        lastThumbY = cy

        // Micro-jitter inside touch-slop so Android never treats it as drag/cancel
        val jitterX = (Random.nextFloat() * 2.4f - 1.2f)
        val jitterY = (Random.nextFloat() * 2.0f - 1.0f)
        val endX = (cx + jitterX).coerceIn(rect.left + 2f, rect.right - 2f)
        val endY = (cy + jitterY).coerceIn(rect.top + 2f, rect.bottom - 2f)
        val tapDur = durationMs.coerceIn(15L, 25L)

        val thumbPath = Path().apply {
            moveTo(cx, cy)
            lineTo(endX, endY)
        }
        return GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(thumbPath, 0L, tapDur))
            .build()
    }

    private fun dispatchConfirmedGesture(
        rect: Rect,
        fallbackNode: AccessibilityNodeInfo?,
        durationMs: Long
    ): Boolean {
        val nodeOk = fallbackNode != null && fallbackNode.isVisibleToUser && fallbackNode.isEnabled
        val gesture = buildThumbImpressionGesture(rect, durationMs)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
            return try {
                nodeOk && fallbackNode!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            } catch (_: Throwable) { false }
        }
        val fallbackFired = java.util.concurrent.atomic.AtomicBoolean(false)
        val cb = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                inFlightUntil = 0L
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                if (nodeOk && fallbackFired.compareAndSet(false, true)) {
                    try {
                        fallbackNode!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                    } catch (_: Throwable) { }
                }
                inFlightUntil = 0L
            }
        }
        val doneLatch = java.util.concurrent.CountDownLatch(1)
        val gestureOk = java.util.concurrent.atomic.AtomicBoolean(false)
        val origCb = cb
        val trackedCb = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                gestureOk.set(true)
                try { origCb.onCompleted(gestureDescription) } finally { doneLatch.countDown() }
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                val fallbackDoneBefore = fallbackFired.get()
                try { origCb.onCancelled(gestureDescription) } finally {
                    var fallbackOk = false
                    val clickedFallback = if (nodeOk && !fallbackDoneBefore && fallbackNode != null && fallbackFired.compareAndSet(false, true)) {
                        fallbackOk = try { fallbackNode.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Throwable) { false }
                        fallbackOk
                    } else false
                    try { fallbackNode?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Throwable) { }
                    gestureOk.set(false)
                    lastClickFailReason = "Gesture cancelled (fallback ACTION_CLICK unconfirmed)"
                    doneLatch.countDown()
                }
            }
        }
        val queued = try {
            dispatchGesture(gesture, trackedCb, gestureHandler)
        } catch (_: Throwable) {
            false
        }
        if (!queued) {
            if (nodeOk && fallbackFired.compareAndSet(false, true)) {
                val okClick = try {
                    fallbackNode!!.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                } catch (_: Throwable) { false }
                inFlightUntil = 0L
                return okClick
            }
            inFlightUntil = 0L
            return false
        }
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            try { doneLatch.await(450L, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: Throwable) { }
            return gestureOk.get()
        }
        if (gestureHandler.looper == android.os.Looper.getMainLooper()) {
            lastClickFailReason = "ACTIVATE_PLAN_GESTURE_DISPATCHED"
            return true
        }
        val completedWait = try {
            doneLatch.await(450L, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (_: Throwable) { false }
        if (!completedWait) {
            lastClickFailReason = "Gesture callback timeout (450ms)"
            return false
        }
        val ok = gestureOk.get()
        if (!ok) lastClickFailReason = "Gesture cancelled & fallback failed"
        return ok
    }

    private fun tapRandomHumanPointWithFallback(
        rect: Rect,
        fallbackNode: AccessibilityNodeInfo?
    ): Boolean = dispatchConfirmedGesture(rect, fallbackNode, Random.nextLong(44L, 72L))

    private fun tapRandomHumanPoint(rect: Rect): Boolean =
        dispatchConfirmedGesture(rect, null, Random.nextLong(44L, 72L))

    private fun buildRideLogText(
        activateToggleOn: Boolean,
        activateMs: String?,
        acceptClickMs: String?,
        status: String,
        declineOrDetail: String
    ): String {
        val planLine = if (activateToggleOn) {
            if (!activateMs.isNullOrBlank()) { if (activateMs.first().isDigit()) "Activate plan click: ${activateMs}ms" else "Activate plan: $activateMs" } else "Activate plan click: N/A"
        } else {
            "Activate plan: Turned off"
        }
        val acceptLine = if (!acceptClickMs.isNullOrBlank()) "Accept click: ${acceptClickMs}ms" else "Accept click: N/A"
        val statusLine = "Status: $status"
        val parts = mutableListOf(planLine, acceptLine, statusLine)
        if (declineOrDetail.isNotBlank()) parts.add(declineOrDetail)
        return parts.joinToString("\n")
    }

    private fun saveLogPendingAndFinalize(
        booking: ParsedBooking,
        pendingReason: String,
        finalize: suspend () -> Pair<Boolean, String>
    ) {
        serviceScope.launch {
            var rowId = -1L
            try {
                rowId = dao.insert(
                    BookingLogEntity(
                        appName = booking.appName,
                        fare = booking.fare ?: 0.0,
                        pickupKm = booking.pickupKm,
                        tripKm = booking.tripKm,
                        dropPickup = booking.dropPickup,
                        fullCardText = booking.fullCardText,
                        status = "LOADING",
                        reason = pendingReason
                    )
                )
            } catch (_: Throwable) { }
            try {
                val (finalAccepted, finalReason) = finalize()
                if (rowId > 0L) {
                    dao.updateStatusById(rowId, if (finalAccepted) "ACCEPTED" else "MISS", finalReason)
                } else {
                    saveLog(booking, finalAccepted, finalReason)
                }
            } catch (_: Throwable) { }
        }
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
                        fullCardText = booking.fullCardText,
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
        try { gestureThread.quitSafely() } catch (_: Throwable) { }
        super.onDestroy()
    }

    // App-specific accept dispatchers using natural human thumb touch (never robotic 0ms center click)
    private fun acceptForAppResult(appName: String, root: AccessibilityNodeInfo, buttonLabel: String?): Boolean {
        val roots = buildList<AccessibilityNodeInfo> {
            rootInActiveWindow?.let { add(it) }
            add(root)
            try {
                windows?.forEach { w -> w.root?.let { add(it) } }
            } catch (_: Throwable) { }
        }
        val targetLabel = buttonLabel ?: "Accept"
        val matchedRoot = roots.firstOrNull { r ->
            val n = findClickableAcceptNode(r, targetLabel) ?: return@firstOrNull false
            val rect = Rect(); n.getBoundsInScreen(rect)
            rect.width() > 4 && rect.height() > 4 && n.isVisibleToUser && n.isEnabled
        } ?: return false
        acceptForApp(appName, matchedRoot, targetLabel)
        return true
    }

    private fun acceptForApp(appName: String, root: AccessibilityNodeInfo, buttonLabel: String?) {
        if (prefs.monitorMode()) return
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

    private fun performHumanThumbTap(root: AccessibilityNodeInfo, label: String?, delayRangeMs: LongRange): Boolean {
        val targetNode = findClickableAcceptNode(root, label) ?: return false
        val rect = Rect(); targetNode.getBoundsInScreen(rect)
        if (rect.width() <= 4 || rect.height() <= 4) return false
        if (!targetNode.isVisibleToUser || !targetNode.isEnabled) return false
        val isBoost = prefs.allowPostServer()
        val delay = if (isBoost) Random.nextLong(10L, 21L) else Random.nextLong(delayRangeMs.first, delayRangeMs.last + 1)
        val dur = Random.nextLong(15L, 26L)
        val confirmed = java.util.concurrent.atomic.AtomicBoolean(false)
        val latch = java.util.concurrent.CountDownLatch(1)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            try {
                val liveRoot = rootInActiveWindow ?: root
                val liveNode = findClickableAcceptNode(liveRoot, label) ?: targetNode
                if (!liveNode.isVisibleToUser || !liveNode.isEnabled) {
                    latch.countDown()
                    return@postDelayed
                }
                val liveRect = Rect(); liveNode.getBoundsInScreen(liveRect)
                if (liveRect.width() <= 4 || liveRect.height() <= 4) {
                    latch.countDown()
                    return@postDelayed
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    val fallbackDone = java.util.concurrent.atomic.AtomicBoolean(false)
                    val cb = object : AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            confirmed.set(true)
                            latch.countDown()
                        }
                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (liveNode.isVisibleToUser && liveNode.isEnabled && fallbackDone.compareAndSet(false, true)) {
                                try { liveNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Throwable) { }
                            }
                            confirmed.set(false)
                            lastClickFailReason = "Thumb tap cancelled (fallback ACTION_CLICK unconfirmed)"
                            latch.countDown()
                        }
                    }
                    val ok = dispatchGesture(buildThumbImpressionGesture(liveRect, dur), cb, gestureHandler)
                    if (!ok) {
                        if (liveNode.isVisibleToUser && liveNode.isEnabled && fallbackDone.compareAndSet(false, true)) {
                                try { liveNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Throwable) { }
                            }
                            confirmed.set(false)
                            lastClickFailReason = "Thumb tap cancelled (fallback ACTION_CLICK unconfirmed)"
                        latch.countDown()
                    }
                } else {
                    try { liveNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Throwable) { }
                    confirmed.set(false)
                    lastClickFailReason = "Thumb tap node unavailable (fallback ACTION_CLICK unconfirmed)"
                    latch.countDown()
                }
            } catch (_: Throwable) {
                try { targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Throwable) { }
                confirmed.set(false)
                lastClickFailReason = "Thumb tap exception (fallback ACTION_CLICK unconfirmed)"
                latch.countDown()
            }
        }, delay)
        val waitMs = delay + 450L
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            try { latch.await(waitMs, java.util.concurrent.TimeUnit.MILLISECONDS) } catch (_: Throwable) { }
            return confirmed.get()
        }
        if (gestureHandler.looper == android.os.Looper.getMainLooper()) {
            lastClickFailReason = "ACCEPT_GESTURE_DISPATCHED"
            return true
        }
        if (gestureHandler.looper == android.os.Looper.getMainLooper()) {
            lastClickFailReason = "ACCEPT_GESTURE_DISPATCHED"
            return true
        }
        val completedWait = try {
            latch.await(waitMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (_: Throwable) { false }
        if (!completedWait) {
            lastClickFailReason = "Accept gesture timeout (${waitMs}ms)"
            return false
        }
        val ok = confirmed.get()
        if (!ok) lastClickFailReason = if (targetNode == null) "ACCEPT_TARGET_ABSENT" else "ACCEPT_GESTURE_CANCELLED_OR_FAILED"
        return ok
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

    private fun findActivatePlanNodeAcrossWindows(
        rootNode: android.view.accessibility.AccessibilityNodeInfo?
    ): android.view.accessibility.AccessibilityNodeInfo? {
        rootNode?.let { findClickableAcceptNode(it, "Activate") }?.let { return it }
        val winList = try { windows } catch (_: Throwable) { emptyList() }
        for (w in winList) {
            val r = try { w?.root } catch (_: Throwable) { null } ?: continue
            findClickableAcceptNode(r, "Activate")?.let { return it }
        }
        return null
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

        val (target, chosenRect) = match ?: run {
            lastActivateDetailReason = "ACTIVATE_PLAN_NOT_FOUND"
            return false
        }

        var thumbGestureOk = false
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
            val dur = java.util.concurrent.ThreadLocalRandom.current().nextLong(15L, 26L)
            val gesture = buildThumbImpressionGesture(chosenRect, dur)
            thumbGestureOk = try {
                dispatchConfirmedGesture(chosenRect, target, dur)
            } catch (_: Throwable) {
                false
            }
        }

        var actionOk = false
        val clickOk: Boolean = if (thumbGestureOk) {
            lastActivateDetailReason = "ACTIVATE_PLAN_GESTURE_CLICKED"
            true
        } else {
            val gestureFail = lastClickFailReason.ifBlank { "GESTURE_NOT_CONFIRMED" }
            actionOk = try {
                target.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            } catch (t: Throwable) {
                lastActivateDetailReason = "ACTIVATE_PLAN_ACTION_EXCEPTION: ${t.javaClass.simpleName}"
                false
            }
            if (actionOk) {
                lastActivateDetailReason = "ACTIVATE_PLAN_ACTION_CLICKED"
                true
            } else {
                lastActivateDetailReason = if (gestureFail.contains("timeout", true)) "ACTIVATE_PLAN_GESTURE_TIMEOUT_450MS_ACTION_FALSE" else "ACTIVATE_PLAN_FAILED ($gestureFail / ACTION_CLICK_FALSE)"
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
        return km > 0.0 && (fare / km) >= 20.0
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
        val actNode = findActivatePlanNodeAcrossWindows(rootNode)
        val clicked = findAndClickActivatePlanEveryRide(rootNode)
        lastActivateFailReason = if (actNode == null && !clicked) "ACTIVATE_PLAN_NOT_FOUND" else lastActivateDetailReason
        if (!clicked) {
            lastActivateClickMs = null
            val ms = String.format(Locale.US, "%.2f", (System.nanoTime() - startNs) / 1_000_000.0)
            val b = booking
            if (b != null) {
                val actReason = lastActivateFailReason
                if (isMonitorMode) {
                    saveLog(b, false, "Monitored match: $actReason (${ms}ms)")
                } else {
                    saveLog(b, false, "Declined: $actReason (${ms}ms)")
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
        val actNode = findActivatePlanNodeAcrossWindows(rootNode)
        val clicked = if (actNode == null) false else findAndClickActivatePlanEveryRide(rootNode)
        lastActivateFailReason = if (actNode == null && !clicked) "ACTIVATE_PLAN_NOT_FOUND" else lastActivateDetailReason
        if (!clicked) {
            val ms = String.format(Locale.US, "%.2f", (System.nanoTime() - startNs) / 1_000_000.0)
            saveLog(booking, false, "Declined: $lastActivateFailReason (${ms}ms)")
            return
        }
        waitAfterActivatePlan250Ms()
        val msStr = String.format(Locale.US, "%.2fms", (System.nanoTime() - startNs) / 1_000_000.0)
        saveLog(booking, false, "Monitored match: $lastActivateFailReason ($msStr)")
    }
}
