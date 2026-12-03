package com.example.app404

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.graphics.Rect
import android.hardware.input.InputManager
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.PrintWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.Executors

object ShizukuDaemon {

    private val TARGET_PACKAGES = setOf(
        "com.rapido.rider",
        "com.rapido.captain",
        "com.ubercab.driver",
        "com.porter.driver"
    )
    private val ACCEPT_REGEX = Regex("(?i)^(accept|accept ride|confirm|confirm booking|take ride|approve|yes)$")

    @Volatile private var engineEnabled = true
    @Volatile private var outWriter: PrintWriter? = null

    @JvmStatic
    fun main(args: Array<String>) {
        Looper.prepareMainLooper()

        val ht = HandlerThread("UiAutoThread").apply { start() }
        val uiAuto = createUiAutomation(ht.looper) ?: return

        // Configure zero-delay event delivery
        try {
            val info = uiAuto.serviceInfo
            if (info != null) {
                info.eventTypes = AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED or AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                info.flags = AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
                info.notificationTimeout = 0L
                uiAuto.serviceInfo = info
            }
        } catch (_: Throwable) { }

        // Localhost control socket (port 40499) for instant rule/toggle sync & event streaming
        Executors.newSingleThreadExecutor().execute {
            try {
                val server = ServerSocket(40499, 1, InetAddress.getByName("127.0.0.1"))
                while (true) {
                    val client = server.accept()
                    outWriter = PrintWriter(client.getOutputStream(), true)
                    val reader = BufferedReader(InputStreamReader(client.getInputStream()))
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        when {
                            line == "ON" -> engineEnabled = true
                            line == "OFF" -> engineEnabled = false
                            line!!.startsWith("TAP:") -> {
                                val parts = line!!.removePrefix("TAP:").split(",")
                                if (parts.size == 2) {
                                    injectTap(parts[0].toFloat(), parts[1].toFloat())
                                }
                            }
                        }
                    }
                }
            } catch (_: Throwable) { }
        }

        // Event-driven listener: fires in 0ms-2ms when screen changes
        uiAuto.setOnAccessibilityEventListener { event ->
            if (!engineEnabled) return@setOnAccessibilityEventListener
            val pkg = event.packageName?.toString() ?: return@setOnAccessibilityEventListener
            if (pkg !in TARGET_PACKAGES) return@setOnAccessibilityEventListener

            val root = uiAuto.rootInActiveWindow ?: return@setOnAccessibilityEventListener
            val lines = ArrayList<String>(24)
            val rect = Rect()
            var acceptText: String? = null

            fun walk(node: AccessibilityNodeInfo?) {
                if (node == null) return
                val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
                if (label.isNotEmpty()) {
                    lines.add(label)
                    if (acceptText == null && ACCEPT_REGEX.matches(label)) {
                        node.getBoundsInScreen(rect)
                        if (!rect.isEmpty) {
                            acceptText = label
                        }
                    }
                }
                for (i in 0 until node.childCount) {
                    walk(node.getChild(i))
                }
            }

            walk(root)
            if (acceptText != null && lines.isNotEmpty()) {
                val payload = "EVENT\t$pkg\t$acceptText\t${rect.centerX()}\t${rect.centerY()}\t${lines.joinToString("||")}"
                outWriter?.println(payload)
            }
        }

        Looper.loop()
    }

    private fun createUiAutomation(looper: Looper): UiAutomation? {
        return try {
            val connClass = Class.forName("android.app.UiAutomationConnection")
            val conn = connClass.getDeclaredConstructor().newInstance()
            val iConnClass = Class.forName("android.app.IUiAutomationConnection")
            val ctor = UiAutomation::class.java.getDeclaredConstructor(Looper::class.java, iConnClass)
            ctor.isAccessible = true
            val uiAuto = ctor.newInstance(looper, conn)
            val connectMethod = UiAutomation::class.java.getDeclaredMethod("connect")
            connectMethod.isAccessible = true
            connectMethod.invoke(uiAuto)
            uiAuto
        } catch (_: Throwable) {
            null
        }
    }

    private fun injectTap(x: Float, y: Float) {
        try {
            val now = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            val up = MotionEvent.obtain(now, now + 8L, MotionEvent.ACTION_UP, x, y, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            val im = InputManager::class.java.getDeclaredMethod("getInstance").invoke(null) as InputManager
            val inject = InputManager::class.java.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
            inject.invoke(im, down, 0)
            inject.invoke(im, up, 0)
            down.recycle()
            up.recycle()
        } catch (_: Throwable) { }
    }
}
