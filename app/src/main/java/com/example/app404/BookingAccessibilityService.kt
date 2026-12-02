package com.example.app404

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class BookingAccessibilityService : AccessibilityService() {

    private var engineActive: Boolean = false
    private var mode: String = "monitor"

    private val parser by lazy { BookingParser() }
    private val ruleEngine by lazy { RuleEngine(RulesPrefs.create(this)) }

    private val _statusFlow = MutableStateFlow(ServiceStatus())
    val statusFlow: StateFlow<ServiceStatus> = _statusFlow.asStateFlow()

    private var lastBookingTime = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        val info = serviceInfo ?: return
        info.eventTypes = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        info.feedbackType = AccessibilityServiceInfo.FEEDBACK_GENERIC
        info.flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        info.notificationTimeout = 100
        setServiceInfo(info)
        val prefs = RulesPrefs.create(this)
        engineActive = prefs.engineEnabled()
        mode = prefs.serviceMode()
        _statusFlow.value = _statusFlow.value.copy(serviceConnected = true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val livePrefs = RulesPrefs.create(this)
        engineActive = livePrefs.engineEnabled()
        mode = livePrefs.serviceMode()
        if (!engineActive) return
        if (event == null) return

        if (System.currentTimeMillis() - lastBookingTime < 200L) return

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
        val root = matchedRoot

        lastBookingTime = System.currentTimeMillis()

        val result = ruleEngine.evaluate(booking)
        val accepted = result == null

        if (mode == "active" && accepted) {
            clickAccept(root, booking.acceptButtonText)
        }

        val reason = if (accepted) {
            "Accepted: ₹${booking.fare ?: 0} | ${booking.pickupKm}km pickup | ${booking.tripKm}km trip"
        } else {
            result
        }

        CoroutineScope(Dispatchers.IO).launch {
            saveLog(booking, reason ?: "")
        }
    }

    private fun findAndClickRecursive(node: AccessibilityNodeInfo?): Boolean {
        if (node == null) return false
        val txt = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
        if (txt.isNotEmpty() && ACCEPT_BUTTONS.matches(txt)) {
            var target: AccessibilityNodeInfo? = node
            while (target != null) {
                if (target.isClickable && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    return true
                }
                target = target.parent
            }
        }
        for (i in 0 until node.childCount) {
            if (findAndClickRecursive(node.getChild(i))) return true
        }
        return false
    }

    private fun clickAccept(root: AccessibilityNodeInfo, acceptButtonText: String?) {
        if (findAndClickRecursive(root)) return
        windows?.forEach { w ->
            if (findAndClickRecursive(w.root)) return
        }
    }

    private fun saveLog(booking: ParsedBooking, reason: String) {
        val dao = AppDatabase.getInstance(this).bookingDao()
        CoroutineScope(Dispatchers.IO).launch {
            dao.insert(
                BookingLogEntity(
                    appName = booking.appName,
                    fare = booking.fare ?: 0.0,
                    pickupKm = booking.pickupKm,
                    tripKm = booking.tripKm,
                    dropPickup = booking.dropPickup,
                    status = if (reason.startsWith("Accepted")) "ACCEPTED" else "DECLINED",
                    reason = reason
                )
            )
        }
    }

    private fun isBookingApp(pkg: String): Boolean {
        return pkg in BOOKING_PACKAGES
    }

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
        val BOOKING_PACKAGES = setOf(
            "com.rapido.rider",
            "com.rapido.captain",
            "com.ubercab.driver",
            "com.porter.driver"
        )
        private val ACCEPT_BUTTONS = Regex("(?i)(accept|approve|yes|confirm booking|cab confirm)")
    }
}
