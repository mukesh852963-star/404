package com.example.app404

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.app404.databinding.ActivityMainBinding
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DataSnapshot
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.TextView
import android.widget.ScrollView
import android.widget.ImageView
import android.provider.Settings
import android.net.Uri

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var statusFragment: StatusFragment
    private lateinit var rulesFragment: RulesFragment
    private lateinit var activityFragment: ActivityFragment
    private lateinit var checksFragment: ChecksFragment

    private val prefs by lazy { getSharedPreferences("gate_404_prefs", Context.MODE_PRIVATE) }
    private var mainUiInitialized = false

    override fun onResume() {
        expiryUiHandler.removeCallbacks(expiryTicker)
        expiryUiHandler.postDelayed(expiryTicker, 1_000L)
        super.onResume()
        UpdateManager.checkAndEnforceOnActivity(this)
        if (isPickingScreenshot || activePaymentDialog?.isShowing == true) {
            return
        }
        if (prefs.getBoolean("is_logged_in", false)) {
            mainUiInitialized = false
            binding.root.visibility = View.VISIBLE
            checkAccessAndOpen(openPlanOnExpire = true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.root.visibility = View.VISIBLE
        mainUiInitialized = false
        val savedMobile = prefs.getString("logged_in_mobile", "").orEmpty().trim()
        if (!prefs.getBoolean("is_logged_in", false) || savedMobile.length != 10 || !savedMobile.all { it.isDigit() }) {
            prefs.edit().putBoolean("is_logged_in", false).remove("logged_in_mobile").apply()
            showLoginPopup()
        } else {
            checkAccessAndOpen(openPlanOnExpire = true)
        }
    }

    private fun showLoginPopup() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 32, 48, 16)
        }

        val mobileInput = EditText(this).apply {
            hint = "Mobile Number (10 digits)"
            inputType = InputType.TYPE_CLASS_NUMBER
            keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789")
            filters = arrayOf(android.text.InputFilter.LengthFilter(10))
            setText("")
        }

        val loginBtn = Button(this).apply {
            text = "Login"
        }

        box.addView(mobileInput)
        box.addView(loginBtn)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Login")
            .setView(box)
            .setCancelable(false)
            .create()

        loginBtn.setOnClickListener {
            val mobile = mobileInput.text.toString().trim()

            if (mobile.length != 10 || !mobile.all { it.isDigit() }) {
                Toast.makeText(this@MainActivity, "Enter exact 10-digit mobile number", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (true) {
                loginBtn.isEnabled = false
                val deviceId = getDeviceToken()
                val db = FirebaseDatabase.getInstance(dbUrl)
                val userRef = db.getReference("users").child(mobile)
                val nowMs = System.currentTimeMillis()
                userRef.addListenerForSingleValueEvent(object : ValueEventListener {
                    override fun onDataChange(snap: DataSnapshot) {
                        if (isFinishing || isDestroyed) return
                        if (snap.exists()) {
                            val blockedNow = snap.child("is_blocked").getValue(Boolean::class.java)
                                ?: ((snap.child("is_blocked").value as? String)?.trim()?.equals("true", ignoreCase = true) == true)
                            val refreshMap = mutableMapOf<String, Any>(
                                "mobile" to mobile,
                                "active_device" to deviceId
                            )
                            if (!snap.hasChild("is_blocked")) {
                                refreshMap["is_blocked"] = false
                            }
                            if (!snap.hasChild("expiry_ms")) {
                                refreshMap["expiry_ms"] = 0L
                            }
                            if (!snap.hasChild("timer")) {
                                val expVal = parseLongFlexible(snap.child("expiry_ms").value) ?: 0L
                                val curMs = System.currentTimeMillis()
                                refreshMap["timer"] = if (expVal <= 0L || curMs >= expVal) "00/00/00" else formatSlashTimer(expVal - curMs)
                            }
                            if (blockedNow) {
                                userRef.updateChildren(refreshMap)
                                loginBtn.isEnabled = true
                                prefs.edit().putBoolean("is_logged_in", false).apply()
                                Toast.makeText(this@MainActivity, "This account is blocked", Toast.LENGTH_LONG).show()
                                return
                            }
                            userRef.updateChildren(refreshMap)
                                .addOnSuccessListener {
                                    if (isFinishing || isDestroyed) return@addOnSuccessListener
                                    loginBtn.isEnabled = true
                                    prefs.edit()
                                        .putBoolean("is_logged_in", true)
                                        .putString("logged_in_mobile", mobile)
                                        .putString("device_token", deviceId)
                                        .apply()
                                    dialog.dismiss()
                                    checkAccessAndOpen(openPlanOnExpire = true)
                                }
                                .addOnFailureListener { e ->
                                    if (isFinishing || isDestroyed) return@addOnFailureListener
                                    loginBtn.isEnabled = true
                                    prefs.edit()
                                        .putBoolean("is_logged_in", false)
                                        .apply()
                                    val errMsg = e.message?.takeIf { it.isNotBlank() } ?: "Database update failed"
                                    showLoginErrorNotification(errMsg)
                                    Toast.makeText(this@MainActivity, "Login failed: $errMsg", Toast.LENGTH_LONG).show()
                                }
                        } else {
                            val newUserData = mapOf<String, Any>(
                                "mobile" to mobile,
                                "active_device" to deviceId,
                                "is_blocked" to false,
                                "plan_days" to 0,
                                "expiry_ms" to 0L,
                                "timer" to "00/00/00"
                            )
                            userRef.setValue(newUserData)
                                .addOnSuccessListener {
                                    if (isFinishing || isDestroyed) return@addOnSuccessListener
                                    loginBtn.isEnabled = true
                                    prefs.edit()
                                        .putBoolean("is_logged_in", true)
                                        .putString("logged_in_mobile", mobile)
                                        .putString("device_token", deviceId)
                                        .apply()
                                    dialog.dismiss()
                                    checkAccessAndOpen(openPlanOnExpire = true)
                                }
                                .addOnFailureListener { e ->
                                    if (isFinishing || isDestroyed) return@addOnFailureListener
                                    loginBtn.isEnabled = true
                                    prefs.edit()
                                        .putBoolean("is_logged_in", false)
                                        .apply()
                                    val errMsg = e.message?.takeIf { it.isNotBlank() } ?: "Database update failed"
                                    showLoginErrorNotification(errMsg)
                                    Toast.makeText(this@MainActivity, "Login failed: $errMsg", Toast.LENGTH_LONG).show()
                                }
                        }
                    }

                    override fun onCancelled(error: DatabaseError) {
                        if (isFinishing || isDestroyed) return
                        loginBtn.isEnabled = true
                        val errMsg = error.message.takeIf { it.isNotBlank() } ?: "Database check failed"
                        Toast.makeText(this@MainActivity, "Login failed: $errMsg", Toast.LENGTH_LONG).show()
                    }
                })
                if (false) {
                    userRef.updateChildren(mapOf<String, Any>())
        }

        dialog.show()
    }
        }
        }

    private fun showLoginErrorNotification(reason: String) {
        try {
            val channelId = "app404_login_error_channel"
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val ch = android.app.NotificationChannel(
                    channelId,
                    "404 Login Errors",
                    android.app.NotificationManager.IMPORTANCE_HIGH
                )
                nm.createNotificationChannel(ch)
            }
            val notif = androidx.core.app.NotificationCompat.Builder(this, channelId)
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setContentTitle("404 Login Error")
                .setContentText("Firebase login failed: $reason")
                .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText("Firebase login failed: $reason"))
                .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            nm.notify(4041, notif)
        } catch (_: Exception) {
        }
    }

    private fun initMainUi() {
        binding.root.visibility = View.VISIBLE
        mainUiInitialized = true

        statusFragment = StatusFragment()
        rulesFragment = RulesFragment()
        activityFragment = ActivityFragment()
        checksFragment = ChecksFragment()

        val bottomNav = binding.bottomNavigation
        bottomNav.labelVisibilityMode = com.google.android.material.navigation.NavigationBarView.LABEL_VISIBILITY_LABELED

        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_status -> {
                    try {
                        supportFragmentManager.beginTransaction()
                            .replace(R.id.fragment_container, statusFragment)
                            .commit()
                    } catch (e: Exception) {
                        Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    true
                }
                R.id.nav_rules -> {
                    try {
                        supportFragmentManager.beginTransaction()
                            .replace(R.id.fragment_container, rulesFragment)
                            .commit()
                    } catch (e: Exception) {
                        Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    true
                }
                R.id.nav_activity -> {
                    try {
                        supportFragmentManager.beginTransaction()
                            .replace(R.id.fragment_container, activityFragment)
                            .commit()
                    } catch (e: Exception) {
                        Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    true
                }
                R.id.nav_checks -> {
                    try {
                        supportFragmentManager.beginTransaction()
                            .replace(R.id.fragment_container, checksFragment)
                            .commit()
                    } catch (e: Exception) {
                        Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                    true
                }
                else -> false
            }
        }

        bottomNav.selectedItemId = R.id.nav_status
    }

    private val dbUrl = "https://app404-e7c26-default-rtdb.asia-southeast1.firebasedatabase.app/"
    private val merchantId = "Q066089384@ybl"
    private val merchantDisplayName = "Purchase 404"
    private var selectedScreenshotUri: Uri? = null
    private var onScreenshotPickedCallback: ((Uri?) -> Unit)? = null
    private var isPickingScreenshot = false
    private var activePaymentDialog: AlertDialog? = null

    private val screenshotPicker = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        isPickingScreenshot = false
        selectedScreenshotUri = uri
        onScreenshotPickedCallback?.invoke(uri)
    }

    private fun getDeviceToken(): String {
        val existing = prefs.getString("device_token", null)
        if (!existing.isNullOrBlank()) return existing
        val androidId = try {
            Settings.Secure.getString(contentResolver, Settings.Secure.ANDROID_ID) ?: ""
        } catch (_: Exception) {
            ""
        }
        val token = if (androidId.isNotBlank()) androidId else java.util.UUID.randomUUID().toString()
        prefs.edit().putString("device_token", token).apply()
        return token
    }

    private fun forceReLogin(message: String) {
        mainUiInitialized = false
        binding.root.visibility = View.VISIBLE
        try {
            expiryUiHandler.removeCallbacks(expiryTicker)
        } catch (_: Throwable) {
        }
        prefs.edit()
            .putBoolean("is_logged_in", false)
            .remove("logged_in_mobile")
            .apply()
        if (message.isNotBlank()) {
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        }
        showLoginPopup()
    }

    fun checkAccessAndOpen(openPlanOnExpire: Boolean, onAllowed: (() -> Unit)? = null) {
        val mobile = prefs.getString("logged_in_mobile", "").orEmpty().trim()
        if (!prefs.getBoolean("is_logged_in", false) || mobile.length != 10 || !mobile.all { it.isDigit() }) {
            forceReLogin("")
            return
        }
        val deviceId = getDeviceToken()
        val userRef = FirebaseDatabase.getInstance(dbUrl).getReference("users").child(mobile)
        userRef.addListenerForSingleValueEvent(object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                if (isFinishing || isDestroyed) return
                if (!snapshot.exists()) {
                    forceReLogin("Login data not found on server. Please login again.")
                    return
                }
                val remoteMobile = snapshot.child("mobile").getValue(String::class.java)?.trim()
                if (!remoteMobile.isNullOrBlank() && remoteMobile != mobile) {
                    forceReLogin("Login mismatch on server. Please login again.")
                    return
                }
                val remoteDevice = snapshot.child("active_device").getValue(String::class.java)?.trim()
                if (remoteDevice.isNullOrBlank() || remoteDevice != deviceId) {
                    forceReLogin("This mobile number is active on another device")
                    return
                }

                val isBlocked = snapshot.child("is_blocked").getValue(Boolean::class.java)
                    ?: ((snapshot.child("is_blocked").value as? String)?.trim()?.equals("true", ignoreCase = true) == true)
                val autoHeal = mutableMapOf<String, Any>()
                if (!snapshot.hasChild("mobile")) {
                    autoHeal["mobile"] = mobile
                }
                if (!snapshot.hasChild("is_blocked")) {
                    autoHeal["is_blocked"] = false
                }
                if (autoHeal.isNotEmpty()) {
                    snapshot.ref.updateChildren(autoHeal)
                }
                if (isBlocked) {
                    forceReLogin("This account is blocked")
                    return
                }

                val expiryMillis = readExpiryMillis(snapshot)
                val now = System.currentTimeMillis()
                if (expiryMillis != null && expiryMillis > now) {
                    if (onAllowed != null) {
                        onAllowed.invoke()
                    } else {
                        initMainUi()
                    }
                } else {
                    if (isPickingScreenshot || activePaymentDialog?.isShowing == true || UpdateManager.hasPendingUpdate(this@MainActivity)) {
                        return
                    }
                    binding.root.visibility = View.VISIBLE
                    if (openPlanOnExpire) {
                        showPlansPopup(mobile)
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Plan expired. Select a plan to continue.",
                            Toast.LENGTH_LONG
                        ).show()
                        showPlansPopup(mobile)
                    }
                }
            }

            override fun onCancelled(error: DatabaseError) {
                if (isFinishing || isDestroyed) return
                forceReLogin("Login verification failed: ${error.message}")
            }
        })
    }

    private val expiryUiHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var lastExpiryMillis: Long? = null
    private val expiryTicker = object : Runnable {
        override fun run() {
            updateTopRightExpiryBadge(lastExpiryMillis)
            val m = prefs.getString("logged_in_mobile", "").orEmpty().trim()
            val exp = lastExpiryMillis ?: 0L
            val now = System.currentTimeMillis()
            if (exp > 0L) {
                pushTimerToFirebase(m, exp)
                if (now >= exp) {
                    lastExpiryMillis = null
                    updateTopRightExpiryBadge(null)
                    turnOffAppToggleOnExpiry()
                    if (m.length == 10 && m.all { it.isDigit() } && !isFinishing && !isDestroyed) {
                        if (!isPickingScreenshot && activePaymentDialog?.isShowing != true && !UpdateManager.hasPendingUpdate(this@MainActivity)) {
                            binding.root.visibility = View.VISIBLE
                            showPlansPopup(m)
                        }
                    }
                }
            }
            expiryUiHandler.postDelayed(this, 1_000L)
        }
    }

    private fun turnOffAppToggleOnExpiry() {
        try {
            RulesPrefs.create(this@MainActivity).setEngineEnabled(false)
        } catch (_: Throwable) {
        }
        try {
            prefs.edit().putBoolean("engine_enabled", false).apply()
        } catch (_: Throwable) {
        }
        try {
            BookingAccessibilityService.instance?.disableSelf()
        } catch (_: Throwable) {
        }
    }

    private fun formatSlashTimer(diffMs: Long): String {
        if (diffMs <= 0L) return "00/00/00"
        val totalSec = diffMs / 1000L
        val hh = totalSec / 3600L
        val mm = (totalSec % 3600L) / 60L
        val ss = totalSec % 60L
        return String.format(java.util.Locale.US, "%02d/%02d/%02d", hh, mm, ss)
    }

    private fun pushTimerToFirebase(mobile: String, expiryMs: Long) {
        val cleanMobile = mobile.trim()
        if (cleanMobile.length != 10 || !cleanMobile.all { it.isDigit() }) return
        val now = System.currentTimeMillis()
        val label = if (expiryMs <= 0L || now >= expiryMs) "00/00/00" else formatSlashTimer(expiryMs - now)
        try {
            val ref = FirebaseDatabase.getInstance(dbUrl)
                .getReference("users")
                .child(cleanMobile)
            ref.addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(s: DataSnapshot) {
                    if (!s.exists()) return
                    val blocked = s.child("is_blocked").getValue(Boolean::class.java)
                        ?: ((s.child("is_blocked").value as? String)?.trim()?.equals("true", ignoreCase = true) == true)
                    if (blocked) return
                    val updates = mutableMapOf<String, Any>(
                        "mobile" to cleanMobile,
                        "timer" to label
                    )
                    if (!s.hasChild("is_blocked")) {
                        updates["is_blocked"] = false
                    }
                    if (!s.hasChild("plan_days")) {
                        updates["plan_days"] = 0
                    }
                    if (!s.hasChild("expiry_ms")) {
                        updates["expiry_ms"] = expiryMs
                    }
                    val savedDev = prefs.getString("device_token", "").orEmpty().trim()
                    if (!s.hasChild("active_device") && savedDev.isNotEmpty()) {
                        updates["active_device"] = savedDev
                    }
                    ref.updateChildren(updates)
                }
                override fun onCancelled(error: DatabaseError) {}
            })
        } catch (_: Exception) {
        }
    }

    private fun updateTopRightExpiryBadge(expiryMillis: Long?) {
        val tv = binding.root.findViewById<TextView>(R.id.tv_top_right_expiry) ?: return
        val now = System.currentTimeMillis()
        if (expiryMillis == null || expiryMillis <= 0L || now >= expiryMillis) {
            tv.text = "00/00/00"
            return
        }
        tv.text = formatSlashTimer(expiryMillis - now)
    }

    private fun parseLongFlexible(v: Any?): Long? {
        return when (v) {
            is Long -> v
            is Int -> v.toLong()
            is Double -> v.toLong()
            is Float -> v.toLong()
            is String -> v.trim().toLongOrNull()
            else -> null
        }
    }

    private fun parseDaysFlexible(v: Any?): Double? {
        return when (v) {
            is Int -> v.toDouble()
            is Long -> v.toDouble()
            is Double -> v
            is Float -> v.toDouble()
            is String -> {
                val s = v.trim()
                if (s.isEmpty()) null else s.toDoubleOrNull()
            }
            else -> null
        }
    }

    private fun readExpiryMillis(snapshot: DataSnapshot): Long? {
        val now = System.currentTimeMillis()
        val mobile = snapshot.child("mobile").getValue(String::class.java)?.trim()
            ?: prefs.getString("logged_in_mobile", "").orEmpty().trim()

        var currentExpiryMs = parseLongFlexible(snapshot.child("expiry_ms").value) ?: 0L
        val rawPlanDays = snapshot.child("plan_days").value ?: snapshot.child("expiry").value
        val planDays = parseDaysFlexible(rawPlanDays)

        if (planDays != null && planDays > 0.0 && planDays < 10_000_000_000.0) {
            val baseMs = if (currentExpiryMs > now) currentExpiryMs else now
            val addMs = (planDays * 24.0 * 60.0 * 60.0 * 1000.0).toLong()
            currentExpiryMs = baseMs + addMs
            snapshot.ref.child("expiry_ms").setValue(currentExpiryMs)
            if (snapshot.hasChild("plan_days")) {
                snapshot.ref.child("plan_days").setValue(0)
            }
            if (snapshot.hasChild("expiry")) {
                snapshot.ref.child("expiry").setValue("0.00")
            }
        }

        if (currentExpiryMs <= 0L || now >= currentExpiryMs) {
            lastExpiryMillis = null
            expiryUiHandler.post { updateTopRightExpiryBadge(null) }
            if (currentExpiryMs > 0L && now >= currentExpiryMs) {
                expiryUiHandler.post { turnOffAppToggleOnExpiry() }
            }
            pushTimerToFirebase(mobile, 0L)
            return null
        }

        lastExpiryMillis = currentExpiryMs
        expiryUiHandler.post { updateTopRightExpiryBadge(currentExpiryMs) }
        pushTimerToFirebase(mobile, currentExpiryMs)
        return currentExpiryMs
    }

    private fun showPlansPopup(mobile: String) {
        if (UpdateManager.hasPendingUpdate(this)) {
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 28, 40, 24)
        }

        val plans = listOf(
            Triple("1 Day - ₹25", 25, 1),
            Triple("7 Days - ₹119", 119, 7),
            Triple("15 Days - ₹199 (Popular)", 199, 15),
            Triple("30 Days - ₹299 (Best Seller)", 299, 30)
        )

        var planDialog: AlertDialog? = null

        for ((label, amount, days) in plans) {
            val btn = Button(this).apply {
                text = label
                setOnClickListener {
                    planDialog?.dismiss()
                    openPaymentAndSubmitPopup(mobile, label, amount, days)
                }
            }
            box.addView(btn)
        }

        planDialog = AlertDialog.Builder(this)
            .setTitle("Select Plan")
            .setView(box)
            .setCancelable(false)
            .create()

        planDialog.show()
    }

    private fun openPaymentAndSubmitPopup(mobile: String, planLabel: String, amount: Int, days: Int) {
        val encodedName = Uri.encode(merchantDisplayName)
        val encodedNote = Uri.encode("$planLabel ($days d)")
        val payUri = Uri.parse(
            "upi://pay?pa=$merchantId&pn=$encodedName&am=$amount&cu=INR&tn=$encodedNote"
        )

        val scroll = ScrollView(this)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 24)
        }

        val headerTv = TextView(this).apply {
            text = "$merchantDisplayName | $planLabel"
            setPadding(0, 0, 0, 16)
        }

        val payNowBtn = Button(this).apply {
            text = "Pay ₹$amount ($merchantDisplayName)"
            setOnClickListener {
                try {
                    val intent = Intent(Intent.ACTION_VIEW, payUri)
                    startActivity(intent)
                } catch (_: Exception) {
                    Toast.makeText(this@MainActivity, "No UPI/Payment app found", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val mobileField = EditText(this).apply {
            hint = "10-Digit Mobile Number"
            inputType = InputType.TYPE_CLASS_PHONE
            setText(mobile)
        }

        val utrField = EditText(this).apply {
            hint = "UTR Number"
            inputType = InputType.TYPE_CLASS_TEXT
            setText("")
        }

        val previewImg = ImageView(this).apply {
            adjustViewBounds = true
            maxHeight = 320
            visibility = View.GONE
        }

        val pickShotBtn = Button(this).apply {
            text = "Select Screenshot"
            setOnClickListener {
                onScreenshotPickedCallback = { uri ->
                    if (uri != null) {
                        previewImg.setImageURI(uri)
                        previewImg.visibility = View.VISIBLE
                    }
                }
                isPickingScreenshot = true
                screenshotPicker.launch("image/*")
            }
        }

        val submitBtn = Button(this).apply {
            text = "Submit"
        }

        val helpBtn = Button(this).apply {
            text = "Help / Support"
            setOnClickListener {
                showHelpPopup(mobile, planLabel, amount)
            }
        }

        box.addView(headerTv)
        box.addView(helpBtn)
        box.addView(payNowBtn)
        box.addView(mobileField)
        box.addView(utrField)
        box.addView(pickShotBtn)
        box.addView(previewImg)
        box.addView(submitBtn)
        scroll.addView(box)

        val submitDialog = AlertDialog.Builder(this)
            .setTitle(merchantDisplayName)
            .setView(scroll)
            .setCancelable(false)
            .create()
        submitDialog.setOnDismissListener {
            if (activePaymentDialog === submitDialog) {
                activePaymentDialog = null
            }
        }
        activePaymentDialog = submitDialog

        submitBtn.setOnClickListener {
            val subMobile = mobileField.text.toString().trim()
            val utr = utrField.text.toString().trim()
            val shotUri = selectedScreenshotUri

            if (subMobile.length != 10 || !subMobile.all { it.isDigit() }) {
                Toast.makeText(this, "Enter valid 10-digit mobile number", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (utr.isEmpty()) {
                Toast.makeText(this, "Enter UTR number", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (shotUri == null) {
                Toast.makeText(this, "Select payment screenshot", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val payload = mapOf(
                "mobile" to subMobile,
                "utr" to utr,
                "plan" to planLabel,
                "amount" to amount,
                "days" to days,
                "screenshot_uri" to shotUri.toString(),
                "submitted_at" to System.currentTimeMillis()
            )

            val userRef = FirebaseDatabase.getInstance(dbUrl).getReference("users").child(subMobile)
            userRef.child("mobile").setValue(subMobile)
            userRef.child("payment_submission").setValue(payload)
                .addOnSuccessListener {
                    prefs.edit().putString("logged_in_mobile", subMobile).apply()
                    Toast.makeText(this, "Submitted", Toast.LENGTH_SHORT).show()
                    activePaymentDialog = null
                    submitDialog.dismiss()
                    checkAccessAndOpen(openPlanOnExpire = true)
                }
                .addOnFailureListener { e ->
                    Toast.makeText(this, "Submit failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }

        submitDialog.show()
    }

    private fun showHelpPopup(mobile: String, planLabel: String, amount: Int) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 16)
        }

        val presets = listOf(
            "Payment done, plan not activated",
            "Need help with payment",
            "Any help / Support request"
        )

        val customInput = EditText(this).apply {
            hint = "Write your message (optional)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setText("")
        }

        val sendBtn = Button(this).apply {
            text = "Send Help Message"
        }

        var helpDialog: AlertDialog? = null

        fun sendHelp(msg: String) {
            val cleanMsg = msg.trim()
            if (cleanMsg.isEmpty()) {
                Toast.makeText(this, "Select or write a message", Toast.LENGTH_SHORT).show()
                return
            }
            val helpMobile = prefs.getString("logged_in_mobile", mobile).orEmpty().trim()
            if (helpMobile.length != 10 || !helpMobile.all { it.isDigit() }) {
                Toast.makeText(this, "Valid 10-digit mobile not found", Toast.LENGTH_SHORT).show()
                return
            }
            val helpPayload = mapOf(
                "mobile" to helpMobile,
                "message" to cleanMsg,
                "plan" to planLabel,
                "amount" to amount,
                "status" to "new",
                "created_at" to System.currentTimeMillis()
            )
            val userRef = FirebaseDatabase.getInstance(dbUrl).getReference("users").child(helpMobile)
            userRef.child("mobile").setValue(helpMobile)
            userRef.child("new_help").setValue(helpPayload)
                .addOnSuccessListener {
                    Toast.makeText(this, "Help request sent", Toast.LENGTH_SHORT).show()
                    helpDialog?.dismiss()
                }
                .addOnFailureListener { e ->
                    Toast.makeText(this, "Failed: ${e.message}", Toast.LENGTH_SHORT).show()
                }
        }

        for (p in presets) {
            val btn = Button(this).apply {
                text = p
                setOnClickListener { sendHelp(p) }
            }
            box.addView(btn)
        }

        box.addView(customInput)
        box.addView(sendBtn)

        sendBtn.setOnClickListener {
            sendHelp(customInput.text.toString())
        }

        helpDialog = AlertDialog.Builder(this)
            .setTitle("Help / Support")
            .setView(box)
            .setNegativeButton("Close", null)
            .create()

        helpDialog.show()
    }

    companion object {
        fun newIntent(context: Context): Intent = Intent(context, MainActivity::class.java)
}
}
