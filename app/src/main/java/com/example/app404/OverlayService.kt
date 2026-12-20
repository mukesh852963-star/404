package com.example.app404

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.AlertDialog
import android.widget.ImageView
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import kotlin.math.abs

class OverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var trashView: TextView? = null
    private var trashParams: WindowManager.LayoutParams? = null
    private var finishMenuVisible = false
    private val prefs by lazy { RulesPrefs.create(this) }
    private val shizukuEngine by lazy { ShizukuEngine(this) }
    private val handler = Handler(Looper.getMainLooper())

    private val refreshRunnable = object : Runnable {
        override fun run() {
            updateOverlayState()
            handler.postDelayed(this, 1000L)
        }
    }

        private fun applyCompactPill(target: View?, fillHex: String, strokeHex: String, textView: TextView? = null) {
        val v = target ?: return
        val d = resources.displayMetrics.density
        val padH = (8f * d).toInt().coerceAtLeast(12)
        val padV = (3f * d).toInt().coerceAtLeast(6)
        v.setPadding(padH, padV, padH, padV)
        textView?.setPadding(0, 0, 0, 0)
        v.minimumWidth = 0
        v.minimumHeight = 0
        textView?.minWidth = 0
        textView?.minHeight = 0
        v.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * d
            setColor(Color.parseColor(fillHex))
            setStroke((1.5f * d).toInt().coerceAtLeast(1), Color.parseColor(strokeHex))
        }
    }

    private fun applyBubbleStyle(view: android.widget.TextView?, label: String, fillHex: String, strokeHex: String, textHex: String = "#FFFFFF") {
        val tv = view ?: return
        tv.text = label
        tv.setTextColor(Color.parseColor(textHex))
        val density = resources.displayMetrics.density
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor(fillHex))
            setStroke((2.5f * density).toInt(), Color.parseColor(strokeHex))
        }
        tv.background = bg
    }

    override fun onCreate() {
        UpdateManager.checkInBackground(this)
        if (UpdateManager.isExpiredLockout(this)) { stopSelf(); return }
        super.onCreate()
        startForegroundServiceWithNotification()
        if (Settings.canDrawOverlays(this)) {
            createOverlay()
            shizukuEngine.start()
            handler.post(refreshRunnable)
        } else {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        updateOverlayState()
        return START_STICKY
    }

    private fun createOverlay() {
        if (overlayView != null) return
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val inflater = getSystemService(Context.LAYOUT_INFLATER_SERVICE) as LayoutInflater
        val view = inflater.inflate(R.layout.layout_floating_overlay, null)
        overlayView = view

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.x = (resources.displayMetrics.widthPixels * 0.02f).toInt()
        params.y = (resources.displayMetrics.heightPixels * 0.18f).toInt()
        windowManager?.addView(view, params)

        setupDragAndTap(view, params)
        view.findViewById<View>(R.id.btn_finish_trip_overlay)?.setOnClickListener {
            showFinishTripConfirm()
        }
        updateOverlayState()
    }

    private fun setupDragAndTap(view: View, params: WindowManager.LayoutParams) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var downTime = 0L

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    downTime = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dm = resources.displayMetrics
                    val sw = dm.widthPixels
                    val sh = dm.heightPixels
                    val vw = if (view.width > 0) view.width else (44 * dm.density).toInt()
                    val vh = if (view.height > 0) view.height else (28 * dm.density).toInt()
                    val density = dm.density
                    val topInset = (resources.getIdentifier("status_bar_height", "dimen", "android")
                        .takeIf { it > 0 }?.let { resources.getDimensionPixelSize(it) } ?: (24 * density).toInt()) + (14 * density).toInt()
                    val navInset = (resources.getIdentifier("navigation_bar_height", "dimen", "android")
                        .takeIf { it > 0 }?.let { resources.getDimensionPixelSize(it) } ?: (48 * density).toInt()) + (28 * density).toInt()
                    val marginX = (sw * 0.035f).toInt()
                    val minX = marginX
                    val maxX = (sw - vw - marginX).coerceAtLeast(minX)
                    val minY = topInset.coerceAtMost((sh * 0.12f).toInt()).coerceAtLeast((16 * density).toInt())
                    val bottomMargin = maxOf(navInset, minY + (24 * density).toInt(), (76 * density).toInt())
                    val maxY = (sh - vh - bottomMargin).coerceAtLeast(minY)
                    params.x = (initialX + (event.rawX - initialTouchX).toInt()).coerceIn(minX, maxX)
                    params.y = (initialY + (event.rawY - initialTouchY).toInt()).coerceIn(minY, maxY)
                    try {
                        windowManager?.updateViewLayout(view, params)
                    } catch (_: Exception) { }
                    updateTrashTargetVisibility(params.y + vh / 2, sh, sw)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dm = resources.displayMetrics
                    val sh = dm.heightPixels
                    val dx = abs(event.rawX - initialTouchX)
                    val dy = abs(event.rawY - initialTouchY)
                    val elapsed = System.currentTimeMillis() - downTime
                    val droppedOnTrash = isDroppedOnTrash(view, params)
                    hideTrashTarget()
                    if (droppedOnTrash) {
                        try {
                            overlayView?.let { windowManager?.removeViewImmediate(it) }
                        } catch (_: Exception) {
                            try { overlayView?.let { windowManager?.removeView(it) } } catch (_: Exception) { }
                        }
                        overlayView = null
                        stopSelf()
                    } else if (dx < 18f && dy < 18f && elapsed < 400L) {
                        handleBubbleTap()
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    hideTrashTarget()
                    true
                }
                else -> false
            }
        }
    }


    private fun ensureTrashTarget(sw: Int, sh: Int) {
        if (trashView != null) return
        val tv = TextView(this).apply {
            text = "🗑"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(28, 14, 28, 14)
            background = GradientDrawable().apply {
                cornerRadius = 40f
                setColor(Color.parseColor("#991B1B"))
                setStroke(3, Color.parseColor("#FCA5A5"))
            }
            visibility = View.GONE
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (sh * 0.74f).toInt()
        }
        try {
            windowManager?.addView(tv, lp)
            trashView = tv
            trashParams = lp
        } catch (_: Exception) { }
    }

    private fun updateTrashTargetVisibility(centerY: Int, sh: Int, sw: Int) {
        if (centerY < (sh * 0.54f).toInt()) {
            hideTrashTarget()
            return
        }
        ensureTrashTarget(sw, sh)
        trashView?.let { tv ->
            if (tv.visibility != View.VISIBLE) tv.visibility = View.VISIBLE
        }
    }

    private fun isDroppedOnTrash(view: View, params: WindowManager.LayoutParams): Boolean {
        val tv = trashView ?: return false
        if (tv.visibility != View.VISIBLE) return false
        val loc = IntArray(2)
        tv.getLocationOnScreen(loc)
        val vLoc = IntArray(2)
        view.getLocationOnScreen(vLoc)
        val vw = if (view.width > 0) view.width else (44 * resources.displayMetrics.density).toInt()
        val vh = if (view.height > 0) view.height else (28 * resources.displayMetrics.density).toInt()
        val cx = (if (vLoc[0] != 0 || vLoc[1] != 0) vLoc[0] else params.x) + vw / 2f
        val cy = (if (vLoc[0] != 0 || vLoc[1] != 0) vLoc[1] else params.y) + vh / 2f
        val pad = (36 * resources.displayMetrics.density)
        val left = loc[0] - pad
        val right = loc[0] + tv.width + pad
        val top = loc[1] - pad
        val bottom = loc[1] + tv.height + pad
        return cx in left..right && cy in top..bottom
    }

    private fun hideTrashTarget() {
        trashView?.let { tv ->
            try {
                if (tv.visibility != View.GONE) tv.visibility = View.GONE
            } catch (_: Exception) { }
        }
    }

    private fun handleBubbleTap() {
        if (prefs.isOnTripActive()) {
            finishMenuVisible = !finishMenuVisible
            updateOverlayState()
            return
        }
        val permOk = isAccessibilityGranted() || ShizukuEngine.isShizukuReady()
        if (!permOk) {
            ShizukuEngine.requestPermissionIfNeeded()
            Toast.makeText(this, "Accessibility permission grant karein", Toast.LENGTH_SHORT).show()
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
            updateOverlayState()
            return
        }

        val next = !prefs.engineEnabled()
        prefs.saveEngineEnabled(next)
        updateOverlayState()
        Toast.makeText(this, if (next) "404 ON" else "404 OFF", Toast.LENGTH_SHORT).show()
    }

    private fun showFinishTripConfirm() {
        val ctx = overlayView?.context ?: this
        val builder = AlertDialog.Builder(ctx)
            .setTitle("Finish Trip?")
            .setMessage("Kya aap trip finish karke Active/Watch mode mein aana chahte hain?")
            .setPositiveButton("Finish") { _, _ ->
                finishMenuVisible = false
                BookingAccessibilityService.setOnTripState(false, "")
                updateOverlayState()
                Toast.makeText(this, "Trip finished", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
        val dialog = builder.create()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            dialog.window?.setType(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        }
        dialog.show()
    }

    private fun updateOverlayState() {
        val view = overlayView ?: return
        val tv = view.findViewById<TextView>(R.id.tv_overlay_state) ?: return
        val lockIcon = view.findViewById<ImageView>(R.id.iv_overlay_lock_icon)
        val finishBtn = view.findViewById<View>(R.id.btn_finish_trip_overlay)
        val bubbleWrap = view.findViewById<View>(R.id.overlay_bubble_wrap)

        if (prefs.isOnTripActive()) {
            tv.text = "ON T"
            tv.textSize = 9.5f
            tv.setTextColor(Color.WHITE)
            lockIcon?.visibility = View.VISIBLE
            finishBtn?.visibility = if (finishMenuVisible) View.VISIBLE else View.GONE
            bubbleWrap?.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#EA580C"))
                setStroke(4, Color.parseColor("#FED7AA"))
            }
            return
        }

        finishMenuVisible = false
        lockIcon?.visibility = View.GONE
        finishBtn?.visibility = View.GONE
        applyCompactPill(bubbleWrap, "#161B22", "#30363D", tv)

        val permOk = isAccessibilityGranted()
        val engineOn = prefs.engineEnabled()
        val isMonitor = prefs.serviceMode().equals("monitor", ignoreCase = true)
        when {
            !permOk -> { tv.text = "FIX"; tv.setTextColor(Color.parseColor("#FF5F56")) }
            engineOn && isMonitor -> { tv.text = "W"; tv.setTextColor(Color.parseColor("#38BDF8")) }
            engineOn -> { tv.text = "ON"; tv.setTextColor(Color.parseColor("#3FB950")) }
            else -> { tv.text = "OFF"; tv.setTextColor(Color.parseColor("#D97706")) }
        }
        tv.textSize = 9.5f
    }

    private fun isAccessibilityGranted(): Boolean {
        val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val list = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        if (list != null) {
            for (info in list) {
                if (info.resolveInfo?.serviceInfo?.packageName == packageName) return true
            }
        }
        val expected = "$packageName/${BookingAccessibilityService::class.java.name}"
        val setting = Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(setting)
        while (splitter.hasNext()) {
            val comp = splitter.next()
            if (comp.equals(expected, ignoreCase = true) || comp.startsWith("$packageName/", ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    private fun createNotificationChannel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "overlay_channel",
                "404 Overlay Service",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        return "overlay_channel"
    }

    private fun startForegroundServiceWithNotification() {
        val channelId = createNotificationChannel()
        val notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("404 Active")
            .setContentText("Floating controller running")
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setOngoing(true)
            .build()
        startForeground(1, notification)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        shizukuEngine.stop()
        handler.removeCallbacks(refreshRunnable)
        overlayView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) { }
        }
        overlayView = null
    }
}
