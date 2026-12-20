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
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

class BookingAccessibilityService : AccessibilityService() {

    companion object {

        fun notifyAppTogglesChanged() {
            instance?.let { svc ->
                svc.lastAppCacheSyncMs = 0L
                val pr = RulesPrefs.create(svc)
                svc.cachedRapidoEnabled = pr.appRapidoEnabled()
                svc.cachedUberEnabled = pr.appUberEnabled()
                svc.cachedOlaEnabled = pr.appOlaEnabled()
            }
        }
        fun setOnTripState(active: Boolean, appName: String = "") {
            instance?.let { svc ->
                RulesPrefs.create(svc).setOnTripActive(active, appName)
                svc.perAppProcessing.clear()
            }
        }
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
            "^(accept|accept ride|confirm|confirm ride|take ride|start ride|accept booking|match)$",
            RegexOption.IGNORE_CASE
        )
    }

    @Volatile internal var cachedRapidoEnabled = true
    @Volatile internal var cachedUberEnabled = true
    @Volatile internal var cachedOlaEnabled = true
    @Volatile internal var lastAppCacheSyncMs = 0L
    internal val perAppProcessing = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private fun isAppEnabledCached(appName: String): Boolean {
        val now = System.currentTimeMillis()
        if (lastAppCacheSyncMs == 0L || now - lastAppCacheSyncMs > 1000L) {
            lastAppCacheSyncMs = now
            val pr = RulesPrefs.create(this)
            cachedRapidoEnabled = pr.appRapidoEnabled()
            cachedUberEnabled = pr.appUberEnabled()
            cachedOlaEnabled = pr.appOlaEnabled()
        }
        val k = appName.lowercase()
        return when {
            k.contains("rapido") -> cachedRapidoEnabled
            k.contains("uber") -> cachedUberEnabled
            k.contains("ola") -> cachedOlaEnabled
            else -> true
        }
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs by lazy { RulesPrefs.create(this) }
    private val parser by lazy { BookingParser() }
    private val ruleEngine by lazy { RuleEngine(prefs) }
    private val dao by lazy { AppDatabase.getInstance(this).bookingDao() }

    private var tts: TextToSpeech? = null
    private var wakeLock: PowerManager.WakeLock? = null
    // V145_PER_APP_ISOLATION
    private data class AppEpochState(
        var lastSig: String = "",
        var lastSigTime: Long = 0L,
        var epoch: Long = 0L,
        val busy: AtomicBoolean = AtomicBoolean(false)
    )
    private val appStates = java.util.concurrent.ConcurrentHashMap<String, AppEpochState>()
    private fun appStateFor(appName: String): AppEpochState =
        appStates.computeIfAbsent(appName.lowercase()) { AppEpochState() }
    private var lastSpokenSig = ""
    private var lastSpokenTime = 0L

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
            serviceInfo?.let { info ->
                info.flags = info.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
                val pkgs = (info.packageNames?.toSet().orEmpty() + BOOKING_PACKAGES).toTypedArray()
                info.packageNames = pkgs
                this.serviceInfo = info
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
        if (!isScreenOn && !prefs.acceptScreenOff()) return
        val candidateRoots = mutableListOf<AccessibilityNodeInfo>()
        try {
            windows?.forEach { w ->
                val r = w.root ?: return@forEach
                val wp = r.packageName?.toString()?.lowercase() ?: ""
                    if ((wp.contains("rapido") && !isAppEnabledCached("rapido")) ||
                        (wp.contains("uber") && !isAppEnabledCached("uber")) ||
                        (wp.contains("ola") && !isAppEnabledCached("ola"))) return@forEach
                if (wp != packageName.lowercase() && (wp in BOOKING_PACKAGES || wp.contains("rapido") || wp.contains("uber") || wp.contains("ola"))) {
                    candidateRoots.add(r)
                }
            }
        } catch (_: Throwable) { }
        rootInActiveWindow?.let { r ->
            val wp = r.packageName?.toString()?.lowercase() ?: ""
                    if ((wp.contains("rapido") && !isAppEnabledCached("rapido")) ||
                        (wp.contains("uber") && !isAppEnabledCached("uber")) ||
                        (wp.contains("ola") && !isAppEnabledCached("ola"))) return@let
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
        
        val appKey = booking.appName.lowercase()
        val st = appStateFor(appKey)
        val sig = "${appKey}_${booking.fare}_${booking.pickupKm}_${booking.tripKm}_${booking.pickupText}_${booking.dropText}_${booking.dropPickup}"
        val now = System.currentTimeMillis()
        if (sig == st.lastSig && (now - st.lastSigTime) < 8000L) return
        if (!st.busy.compareAndSet(false, true)) return
        st.epoch += 1L
        val activeEpoch = st.epoch
        try {
            st.lastSig = sig
            st.lastSigTime = now

            val rejectReason = ruleEngine.evaluate(booking)
            if (rejectReason != null) {
                val ms = String.format(Locale.US, "%.2f", (System.nanoTime() - t0) / 1_000_000.0)
                saveLog(booking, false, "$rejectReason (${ms}ms)")
                return
            }

            if (prefs.serviceMode().equals("MONITOR", true) || prefs.monitorMode()) {
                if (booking.appName.equals("Rapido", ignoreCase = true)) {
                    evaluateMonitorActivatePlanAndLog(booking, root, t0)
                } else {
                    val msStr = String.format(java.util.Locale.US, "%.2fms", (System.nanoTime() - t0) / 1_000_000.0)
                    saveLog(booking, false, "Monitored match ($msStr)")
                }
                return
            }

            val isRapidoBooking = booking.appName.lowercase().contains("rapido") && isAppEnabledCached("rapido")
            val activateFlowActive = isRapidoBooking && isEighteenPerKmToggleEnabled()
            if (activateFlowActive) {
                if (!enforceActivatePlanAfterRules(booking, root, t0, false)) {
                    return
                }
                val minDelayNs = 200_000_000L
                val clickDoneNs = System.nanoTime()
                try {
                    Thread.sleep(200L)
                } catch (_: InterruptedException) { }
                while ((System.nanoTime() - clickDoneNs) < minDelayNs) {
                    Thread.onSpinWait()
                }
            }
            if (prefs.isOnTripActive()) {
                saveLog(booking, false, "On Trip")
                return
            }
            val appKey = booking.appName.lowercase(Locale.US)
            val nowMs = System.currentTimeMillis()
            val prevMs = perAppProcessing[appKey] ?: 0L
            if (nowMs - prevMs < 400L) return
            perAppProcessing[appKey] = nowMs
            val olaRawText = buildString {
                if (appKey.contains("ola")) {
                    val t = mutableListOf<String>()
                    try { collectNodeTexts(root, t) } catch (_: Throwable) { }
                    append(t.joinToString(" "))
                }
            }
            if (appKey.contains("ola") && shouldFastRejectOlaLateAccept(booking, olaRawText)) {
                val msFast = String.format(Locale.US, "%.2f", (System.nanoTime() - t0) / 1_000_000.0)
                saveLog(booking, false, "Miss (${msFast}ms - Ola no-recharge/plan guard)")
                return
            }
            if (activateFlowActive && !shouldBypassActivatePlanForRate20(booking)) {
                if (!enforceActivatePlanAfterRules(booking, root, t0, false)) {
                    return
                }
            }
            val clicked = findAndClickRecursive(root, ACCEPT_PATTERN)
            val confirmed = clicked && verifyRideConfirmedAfterClick(booking)
            val ms = String.format(Locale.US, "%.2f", (System.nanoTime() - t0) / 1_000_000.0)
            if (confirmed) {
                val speakNow = System.currentTimeMillis()
                if (prefs.speakOnAccept() && !(sig == lastSpokenSig && (speakNow - lastSpokenTime) < 12000L)) {
                    lastSpokenSig = sig
                    lastSpokenTime = speakNow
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
                prefs.setOnTripActive(true, booking.appName)
                if (prefs.goToAutoOff() && prefs.goToEnabled()) prefs.setGoToEnabled(false)
                val okLabel = "Accept (${ms}ms)"
                saveLog(booking, true, okLabel)
            } else {
                val missReason = when {
                    appKey.contains("ola") && !clicked -> "Miss (${ms}ms - Ola buffer/button not ready)"
                    !clicked -> "Miss (${ms}ms - ride removed during buffer)"
                    else -> "Miss (${ms}ms - rejected/failed after tap)"
                }
                saveLog(booking, false, missReason)
            }
        } finally {
            st.busy.set(false)
        }
    }

    private fun shouldFastRejectOlaLateAccept(booking: ParsedBooking, text: String): Boolean {
        if (!booking.appName.lowercase().contains("ola")) return false
        val l = text.lowercase(Locale.US)
        val noRechargeSignals = listOf("recharge", "top up", "low balance", "insufficient", "wallet")
        return noRechargeSignals.any { l.contains(it) }
    }

    private fun verifyRideConfirmedAfterClick(booking: ParsedBooking): Boolean {
        val failMarkers = listOf(
            "no longer available", "not available", "missed", "ride missed",
            "expired", "too late", "already taken", "cancelled", "canceled",
            "declined", "failed", "unable to accept"
        )
        val loadingMarkers = listOf(
            "loading", "confirming", "verifying", "matching", "please wait", "processing"
        )
        val confirmMarkers = listOf(
            "navigate to pickup", "pickup in", "enter otp", "otp",
            "start ride", "trip started", "ride accepted", "drop off"
        )

        for (attempt in 0..10) {
            try { Thread.sleep(180L) } catch (_: InterruptedException) { }
            val active = try { rootInActiveWindow } catch (_: Throwable) { null } ?: continue
            val texts = mutableListOf<String>()
            try {
                collectNodeTexts(active, texts)
            } catch (_: Throwable) {
                continue
            }
            if (texts.isEmpty()) continue
            val joined = texts.joinToString(" ").lowercase(Locale.US)
            val successMarkers = listOf(
                "navigate to pickup", "pickup in", "enter otp", "otp",
                "start ride", "trip started", "ride accepted", "drop off", "arriving"
            )
            if (successMarkers.any { joined.contains(it) }) return true
            if (confirmMarkers.any { joined.contains(it) }) return true
            if (failMarkers.any { joined.contains(it) }) return false
            if (loadingMarkers.any { joined.contains(it) }) continue
        }
        val stillShowingAccept = try {
            val cur = rootInActiveWindow
            if (cur != null) {
                val curTexts = mutableListOf<String>()
                collectNodeTexts(cur, curTexts)
                curTexts.any { ACCEPT_PATTERN.matches(it.trim()) }
            } else false
        } catch (_: Throwable) { false }
        return !stillShowingAccept
    }

    private fun collectNodeTexts(node: AccessibilityNodeInfo?, out: MutableList<String>) {
        if (node == null) return
        node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(it) }
        for (i in 0 until node.childCount) {
            collectNodeTexts(node.getChild(i), out)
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
            if (!rect.isEmpty) {
                val tapped = tapRandomHumanPoint(rect)
                if (tapped) return true
                val clickTarget = if (node.isClickable) node else container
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
        val padX = (rect.width() * 0.10f).toInt().coerceAtLeast(4)
        val padY = (rect.height() * 0.10f).toInt().coerceAtLeast(4)
        val minX = (rect.left + padX).coerceAtMost(rect.centerX()).toFloat()
        val maxX = (rect.right - padX).coerceAtLeast(rect.centerX()).toFloat()
        val minY = (rect.top + padY).coerceAtMost(rect.centerY()).toFloat()
        val maxY = (rect.bottom - padY).coerceAtLeast(rect.centerY()).toFloat()

        // Right-hand thumb natural bias + directional variety (left, right, up, down)
        val zone = Random.nextInt(100)
        val biasX = when {
            zone < 22 -> -rect.width() * Random.nextFloat() * 0.28f   // left shift
            zone < 62 -> rect.width() * Random.nextFloat() * 0.34f    // right-hand thumb natural side
            else -> rect.width() * (Random.nextFloat() - 0.42f) * 0.45f
        }
        val biasY = when {
            zone % 3 == 0 -> -rect.height() * Random.nextFloat() * 0.26f // upper shift
            zone % 3 == 1 -> rect.height() * Random.nextFloat() * 0.28f  // lower shift
            else -> rect.height() * (Random.nextFloat() - 0.45f) * 0.40f
        }

        var cx = (rect.centerX() + biasX).coerceIn(minX, maxX)
        var cy = (rect.centerY() + biasY).coerceIn(minY, maxY)

        // Avoid repeating the same pixel spot as the previous tap
        if (lastThumbX >= 0f && lastThumbY >= 0f) {
            var tries = 0
            while (tries < 6 && kotlin.math.hypot((cx - lastThumbX).toDouble(), (cy - lastThumbY).toDouble()) < 14.0) {
                cx = if (maxX > minX) (minX + Random.nextFloat() * (maxX - minX)) else rect.centerX().toFloat()
                cy = if (maxY > minY) (minY + Random.nextFloat() * (maxY - minY)) else rect.centerY().toFloat()
                tries++
            }
        }
        lastThumbX = cx
        lastThumbY = cy

        // Variable thumb pressure -> smaller pixel footprint (light tap) vs larger pixel footprint (firm thumb press)
        val firmPress = Random.nextBoolean()
        val maxThumbRx = (rect.width() * 0.32f).coerceIn(12f, 46f)
        val maxThumbRy = (rect.height() * 0.32f).coerceIn(10f, 38f)
        val thumbRx = if (firmPress) {
            maxThumbRx * (0.72f + Random.nextFloat() * 0.28f)
        } else {
            maxThumbRx * (0.35f + Random.nextFloat() * 0.32f)
        }
        val thumbRy = if (firmPress) {
            maxThumbRy * (0.72f + Random.nextFloat() * 0.28f)
        } else {
            maxThumbRy * (0.35f + Random.nextFloat() * 0.32f)
        }

        val builder = GestureDescription.Builder()

        // Primary thumb core roll (slight right-hand downward-inward micro-roll)
        val rollDx = (thumbRx * 0.28f) * (if (Random.nextInt(100) < 70) 1f else -1f)
        val rollDy = (thumbRy * 0.24f) * (if (Random.nextInt(100) < 65) 1f else -1f)
        val coreEndX = (cx + rollDx).coerceIn(minX, maxX)
        val coreEndY = (cy + rollDy).coerceIn(minY, maxY)
        val midX = ((cx + coreEndX) / 2f + Random.nextFloat() * 4f - 2f).coerceIn(minX, maxX)
        val midY = ((cy + coreEndY) / 2f + Random.nextFloat() * 4f - 2f).coerceIn(minY, maxY)

        val corePath = Path().apply {
            moveTo(cx, cy)
            quadTo(midX, midY, coreEndX, coreEndY)
        }
        builder.addStroke(GestureDescription.StrokeDescription(corePath, 0L, durationMs))

        // Surrounding thumb-pad contact area (fewer contacts on light tap, wider pad on firm press)
        val padContacts = if (firmPress) Random.nextInt(4, 7) else Random.nextInt(2, 4)
        for (i in 0 until padContacts) {
            val angle = (2.0 * Math.PI * i / padContacts) + (Random.nextDouble() * 0.85 - 0.42)
            val distScale = 0.55f + Random.nextFloat() * 0.45f
            val px = (cx + (kotlin.math.cos(angle) * thumbRx * distScale).toFloat()).coerceIn(minX, maxX)
            val py = (cy + (kotlin.math.sin(angle) * thumbRy * distScale).toFloat()).coerceIn(minY, maxY)
            val pxEnd = (px + rollDx * 0.6f).coerceIn(minX, maxX)
            val pyEnd = (py + rollDy * 0.6f).coerceIn(minY, maxY)
            val startOffset = Random.nextLong(0L, 6L)
            val contactDur = (durationMs - startOffset).coerceAtLeast(10L)
            val edgePath = Path().apply {
                moveTo(px, py)
                lineTo(pxEnd, pyEnd)
            }
            builder.addStroke(GestureDescription.StrokeDescription(edgePath, startOffset, contactDur))
        }

        return builder.build()
    }

    private fun tapRandomHumanPoint(rect: Rect): Boolean {
        val gesture = buildThumbImpressionGesture(rect, Random.nextLong(18L, 38L))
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
        super.onDestroy()
    }

    // App-specific accept dispatchers using natural human thumb touch (never robotic 0ms center click)
    private fun acceptForApp(appName: String, root: AccessibilityNodeInfo, buttonLabel: String?) {
        if (prefs.monitorMode()) return
        when (appName.lowercase()) {
            "uber" -> if (isAppEnabledCached("uber")) acceptUber(root, buttonLabel)
            "rapido" -> if (isAppEnabledCached("rapido")) acceptRapido(root, buttonLabel)
            "ola" -> if (isAppEnabledCached("ola")) acceptOla(root, buttonLabel)
            else -> performHumanThumbTap(root, buttonLabel, delayRangeMs = 0L..0L)
        }
    }

    private fun acceptUber(root: AccessibilityNodeInfo, buttonLabel: String?) {
        // Uber Match / Accept bottom-sheet button: slight reaction pause + thumb tap
        performHumanThumbTap(root, buttonLabel ?: "Match", delayRangeMs = 0L..0L)
    }

    private fun acceptRapido(root: AccessibilityNodeInfo, buttonLabel: String?) {
        // Rapido Captain Accept button: thumb-zone randomized pixel gesture
        performHumanThumbTap(root, buttonLabel ?: "Accept", delayRangeMs = 0L..0L)
    }

    private fun acceptOla(root: AccessibilityNodeInfo, buttonLabel: String?) {
        performHumanThumbTap(root, buttonLabel ?: "Accept", delayRangeMs = 0L..0L)
    }

    private fun performHumanThumbTap(root: AccessibilityNodeInfo, label: String?, delayRangeMs: LongRange) {
        val targetNode = findClickableAcceptNode(root, label) ?: return
        val rect = Rect(); targetNode.getBoundsInScreen(rect)
        if (rect.width() <= 4 || rect.height() <= 4) return
        val dur = Random.nextLong(22L, 38L)
        val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
        try {
            var dispatched = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val cb = object : AccessibilityService.GestureResultCallback() {
                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        try {
                            if (!targetNode.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)) {
                                dispatchGesture(buildThumbImpressionGesture(rect, dur), null, null)
                            }
                        } catch (_: Throwable) { }
                    }
                }
                dispatched = dispatchGesture(buildThumbImpressionGesture(rect, dur), cb, mainHandler)
            }
            if (!dispatched) {
                targetNode.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            }
        } catch (_: Throwable) {
            try { targetNode.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) } catch (_: Throwable) { }
        }
        // Quick second safety tap (10ms later) with fresh random duration to avoid overlapping new cards
        mainHandler.postDelayed({
            try {
                val dur2 = Random.nextLong(18L, 34L)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    dispatchGesture(buildThumbImpressionGesture(rect, dur2), null, null)
                }
                targetNode.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
            } catch (_: Throwable) { }
        }, 10L)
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
            val rng = java.util.concurrent.ThreadLocalRandom.current()
            val rightThumbHalfW = minOf(chosenRect.width() * 0.22f, 28f)
            val rightThumbHalfH = minOf(chosenRect.height() * 0.30f, 22f)
            val biasRightX = minOf(chosenRect.width() * 0.06f, 10f)
            val offsetX = rng.nextDouble((-rightThumbHalfW).toDouble(), rightThumbHalfW.toDouble()).toFloat() + biasRightX
            val offsetY = rng.nextDouble((-rightThumbHalfH).toDouble(), rightThumbHalfH.toDouble()).toFloat()

            val padX = minOf(8f, chosenRect.width() * 0.08f)
            val padY = minOf(6f, chosenRect.height() * 0.12f)
            val tapX = (chosenRect.exactCenterX() + offsetX).coerceIn(chosenRect.left + padX, chosenRect.right - padX)
            val tapY = (chosenRect.exactCenterY() + offsetY).coerceIn(chosenRect.top + padY, chosenRect.bottom - padY)

            val endJitterX = rng.nextDouble(-2.5, 2.5).toFloat()
            val endJitterY = rng.nextDouble(-2.0, 2.0).toFloat()
            val pressDurationMs = rng.nextLong(25L, 45L)

            val path = android.graphics.Path().apply {
                moveTo(tapX, tapY)
                lineTo(
                    (tapX + endJitterX).coerceIn(chosenRect.left + 2f, chosenRect.right - 2f),
                    (tapY + endJitterY).coerceIn(chosenRect.top + 2f, chosenRect.bottom - 2f)
                )
            }
            val stroke = android.accessibilityservice.GestureDescription.StrokeDescription(path, 0L, pressDurationMs)
            val gesture = android.accessibilityservice.GestureDescription.Builder().addStroke(stroke).build()
            thumbGestureOk = try {
                dispatchGesture(gesture, null, null)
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

    private fun waitAfterActivatePlan50Ms() {
        val minDelayNs = 200_000_000L
        val clickDoneNs = System.nanoTime()
        try {
            Thread.sleep(200L)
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

    private var lastActivatePlanClickSig: String? = null
    private var lastActivatePlanClickAtMs: Long = 0L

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
        val rideSig = booking?.let { "${it.appName}|${it.fare}|${it.pickupKm}|${it.tripKm}|${it.pickupText}|${it.dropText}" }
        val nowMs = System.currentTimeMillis()
        if (rideSig != null && rideSig == lastActivatePlanClickSig && (nowMs - lastActivatePlanClickAtMs) < 3500L) {
            return true
        }
        val clicked = findAndClickActivatePlanEveryRide(rootNode)
        if (!clicked) {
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
        if (rideSig != null) {
            lastActivatePlanClickSig = rideSig
            lastActivatePlanClickAtMs = System.currentTimeMillis()
        }
        waitAfterActivatePlan50Ms()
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
        waitAfterActivatePlan50Ms()
        val msStr = String.format(Locale.US, "%.2fms", (System.nanoTime() - startNs) / 1_000_000.0)
        saveLog(booking, false, "Monitored match: Activate plan clicked ($msStr)")
    }
}

