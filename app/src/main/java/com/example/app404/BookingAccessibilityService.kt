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
        engineActive = RulesPrefs.create(this).engineEnabled()
        _statusFlow.value = _statusFlow.value.copy(serviceConnected = true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!engineActive) return
        if (event == null) return

        if (System.currentTimeMillis() - lastBookingTime < 200L) return

        val root = event.source ?: rootInActiveWindow ?: windows?.lastOrNull { it.root != null }?.root ?: return
        val pkg = root.packageName?.toString() ?: return
        if (!isBookingApp(pkg)) return

        val booking = parser.parse(root)
        if (booking == null) {
            lastBookingTime = System.currentTimeMillis()
            return
        }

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

    private fun clickAccept(root: AccessibilityNodeInfo, acceptButtonText: String?) {
        if (acceptButtonText != null) {
            for (i in 0 until root.childCount) {
                val child = root.getChild(i) ?: continue
                val text = child.text?.toString()
                if (text != null && ACCEPT_BUTTONS.matches(text)) {
                    child.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    return
                }
            }
        }
        performGlobalAction(GLOBAL_ACTION_BACK)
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
