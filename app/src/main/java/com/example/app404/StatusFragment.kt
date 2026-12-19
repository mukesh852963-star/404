package com.example.app404

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.app404.databinding.FragmentStatusBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Calendar

class StatusFragment : Fragment() {
    private var btnFinishOnTripRef: android.widget.Button? = null

    private var _binding: FragmentStatusBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStatusBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val context = requireContext()

        binding.btnReadGrant.setOnClickListener {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                val componentName = "${context.packageName}/${BookingAccessibilityService::class.java.name}"
                putExtra(":settings:fragment_args_key", componentName)
                val bundle = Bundle().apply { putString(":settings:fragment_args_key", componentName) }
                putExtra(":settings:show_fragment_args", bundle)
            }
            startActivity(intent)
        }

        binding.btnFloatingGrant.setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
            startActivity(intent)
        }

        binding.btnBatteryGrant.setOnClickListener {
            try {
                val intent = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:${context.packageName}")
                )
                startActivity(intent)
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }

        
        // Direct Monitor (WATCH) / Active (ON) Mode Selector on Main Screen
        val modeContainer = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER
            val lp = android.widget.LinearLayout.LayoutParams(
                android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(0, 12, 0, 16)
            layoutParams = lp
        }
        val btnWatchMode = android.widget.Button(context).apply {
            text = "WATCH (Monitor)"
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = 10
            }
        }
        val btnActiveMode = android.widget.Button(context).apply {
            text = "ON (Active)"
            textSize = 13f
            setTypeface(null, android.graphics.Typeface.BOLD)
            layoutParams = android.widget.LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = 10
            }
        }
        fun refreshModeButtons() {
            val isActive = RulesPrefs.create(context).serviceMode().equals("active", ignoreCase = true)
            btnWatchMode.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(android.graphics.Color.parseColor(if (!isActive) "#0284C7" else "#1E293B"))
                cornerRadius = 20f
                setStroke(2, android.graphics.Color.parseColor(if (!isActive) "#38BDF8" else "#334155"))
            }
            btnWatchMode.setTextColor(android.graphics.Color.parseColor(if (!isActive) "#FFFFFF" else "#94A3B8"))

            btnActiveMode.background = android.graphics.drawable.GradientDrawable().apply {
                setColor(android.graphics.Color.parseColor(if (isActive) "#00C853" else "#1E293B"))
                cornerRadius = 20f
                setStroke(2, android.graphics.Color.parseColor(if (isActive) "#69F0AE" else "#334155"))
            }
            btnActiveMode.setTextColor(android.graphics.Color.parseColor(if (isActive) "#FFFFFF" else "#94A3B8"))
        }
        btnWatchMode.setOnClickListener {
            RulesPrefs.create(context).saveServiceMode("monitor")
            refreshModeButtons()

            updateStatus()
        }
        btnActiveMode.setOnClickListener {
            RulesPrefs.create(context).saveServiceMode("active")
            refreshModeButtons()
            updateStatus()
        }
        modeContainer.addView(btnWatchMode)
        modeContainer.addView(btnActiveMode)
        val toggleParent = binding.btnToggleEngine.parent as? android.view.ViewGroup
        val toggleIdx = toggleParent?.indexOfChild(binding.btnToggleEngine) ?: -1
        val btnReleaseUpdate = android.widget.Button(context).apply {
            text = "Update available"
            visibility = View.GONE
            setAllCaps(false)
            textSize = 13f
            setTextColor(android.graphics.Color.WHITE)
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = 24f
                setColor(android.graphics.Color.parseColor("#16A34A"))
            }
            val lp = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = 16
                bottomMargin = 12
            }
            layoutParams = lp
            setOnClickListener {
                Toast.makeText(context, "Checking release update...", Toast.LENGTH_SHORT).show()
                UpdateManager.checkInBackground(context)
            }
        }
        if (toggleParent != null && toggleIdx >= 0) {
            toggleParent.addView(modeContainer, toggleIdx)
            toggleParent.addView(btnReleaseUpdate, toggleIdx + 2)
            val appRow = android.widget.LinearLayout(requireContext()).apply {
                tag = "app_checkbox_row"
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(4, 14, 4, 2)
            }
            val prefsCb = RulesPrefs.create(requireContext())
            fun mkBox(label: String, checked: Boolean) = android.widget.CheckBox(requireContext()).apply {
                text = label; isChecked = checked
                setTextColor(android.graphics.Color.WHITE); textSize = 12.5f
                minHeight = 0; minimumHeight = 0; setPadding(2, 2, 12, 2)
            }
            val cbRapido = mkBox("Rapido", prefsCb.appRapidoEnabled())
            val cbUber = mkBox("Uber", prefsCb.appUberEnabled())
            val cbOla = mkBox("Ola", prefsCb.appOlaEnabled())
            var guarding = false
            fun wire(box: android.widget.CheckBox, setter: (Boolean) -> Unit) {
                box.setOnCheckedChangeListener { _, checked ->
                    if (guarding) return@setOnCheckedChangeListener
                    if (!checked && !cbRapido.isChecked && !cbUber.isChecked && !cbOla.isChecked) {
                        guarding = true; box.isChecked = true; guarding = false
                        setter(true)
                        android.widget.Toast.makeText(requireContext(), "1 ऐप ज़रूरी • 1 app required", android.widget.Toast.LENGTH_SHORT).show()
                        return@setOnCheckedChangeListener
                    }
                    setter(checked)
                }
            }
            wire(cbRapido) { prefsCb.setAppRapidoEnabled(it) }
            wire(cbUber) { prefsCb.setAppUberEnabled(it) }
            wire(cbOla) { prefsCb.setAppOlaEnabled(it) }
            appRow.addView(cbRapido); appRow.addView(cbUber); appRow.addView(cbOla)
            val btnIdx = toggleParent.indexOfChild(binding.btnToggleEngine)

            val btnFinishOnTrip = android.widget.Button(requireContext()).apply {
                btnFinishOnTripRef = this
                text = "Finish Trip"
                visibility = if (prefsCb.isOnTripActive()) android.view.View.VISIBLE else android.view.View.GONE
                setOnClickListener {
                    android.app.AlertDialog.Builder(requireContext())
                        .setTitle("Finish Trip?")
                        .setMessage("Trip finish karke Active/Watch mode mein aana hai?")
                        .setPositiveButton("Finish") { _, _ ->
                            BookingAccessibilityService.setOnTripState(false, "")
                            visibility = android.view.View.GONE
                            android.widget.Toast.makeText(requireContext(), "Active/Watch mode", android.widget.Toast.LENGTH_SHORT).show()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            }
            if (btnIdx >= 0) toggleParent.addView(btnFinishOnTrip, btnIdx + 2)
            if (btnIdx >= 0) toggleParent.addView(appRow, btnIdx + 1)
        }

        fun refreshReleaseUpdateButton() {
            btnReleaseUpdate.visibility = if (UpdateManager.isUpdateAvailable(context)) View.VISIBLE else View.GONE
        }
        refreshReleaseUpdateButton()
        UpdateManager.checkInBackground(context) {
            refreshReleaseUpdateButton()
        }
        refreshModeButtons()

        binding.btnToggleEngine.setOnClickListener {
            val prefs = RulesPrefs.create(context)
            val currentlyOn = prefs.engineEnabled() && isAccessibilityEnabled(context)
            if (!currentlyOn) {
                if (!isAccessibilityEnabled(context)) {
                    Toast.makeText(context, "Pehle 'Read the booking card' permission Grant karein", Toast.LENGTH_LONG).show()
                    binding.btnReadGrant.performClick()
                    return@setOnClickListener
                }
                prefs.saveEngineEnabled(true)
                if (Settings.canDrawOverlays(context)) {
                    try {
                        ContextCompat.startForegroundService(context, Intent(context, OverlayService::class.java))
                    } catch (_: Exception) { }
                }
            } else {
                prefs.saveEngineEnabled(false)
                try {
                    context.stopService(Intent(context, OverlayService::class.java))
                } catch (_: Exception) { }
            }
            updateStatus()
        }

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val startOfDaySec = cal.timeInMillis / 1000L

        viewLifecycleOwner.lifecycleScope.launch {
            AppDatabase.getInstance(context).bookingDao().getTodayFlow(startOfDaySec).collectLatest { logs ->
                if (_binding != null) {
                    val acc = logs.count { it.status == "ACCEPTED" }
                    val dec = logs.count { it.status != "ACCEPTED" }
                    binding.todayAcceptedCount.text = acc.toString()
                    binding.todayDeclinedCount.text = dec.toString()
                }
            }
        }

        updateStatus()
    }

    override fun onResume() {
        btnFinishOnTripRef?.visibility = if (RulesPrefs.create(requireContext()).isOnTripActive()) android.view.View.VISIBLE else android.view.View.GONE
        super.onResume()
        updateStatus()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun isAccessibilityEnabled(context: Context): Boolean {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val enabledServices = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
        if (enabledServices != null) {
            for (info in enabledServices) {
                if (info.resolveInfo?.serviceInfo?.packageName == context.packageName) return true
            }
        }
        val expectedComponent = "${context.packageName}/${BookingAccessibilityService::class.java.name}"
        val expectedShort = "${context.packageName}/.${BookingAccessibilityService::class.java.simpleName}"
        val settingValue = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(settingValue)
        while (splitter.hasNext()) {
            val componentName = splitter.next()
            if (componentName.equals(expectedComponent, ignoreCase = true) ||
                componentName.equals(expectedShort, ignoreCase = true) ||
                componentName.startsWith("${context.packageName}/", ignoreCase = true)
            ) return true
        }
        return false
    }

    private fun updateStatus() {
        val context = requireContext()

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val pmIgnored = powerManager.isIgnoringBatteryOptimizations(context.packageName)
        binding.permBatteryStatus.text = if (pmIgnored) "Granted" else "Not granted"
        binding.btnBatteryGrant.visibility = if (pmIgnored) View.GONE else View.VISIBLE
        binding.permBatteryStatus.setTextColor(
            context.resources.getColor(if (pmIgnored) R.color.green_accept else R.color.red_reject, null)
        )

        val overlayPermission = Settings.canDrawOverlays(context)
        binding.permFloatingStatus.text = if (overlayPermission) "Granted" else "Not granted"
        binding.btnFloatingGrant.visibility = if (overlayPermission) View.GONE else View.VISIBLE
        binding.permFloatingStatus.setTextColor(
            context.resources.getColor(if (overlayPermission) R.color.green_accept else R.color.red_reject, null)
        )

        val accessibilityGranted = isAccessibilityEnabled(context)
        binding.permReadingStatus.text = if (accessibilityGranted) "Granted" else "Not granted"
        binding.btnReadGrant.visibility = if (accessibilityGranted) View.GONE else View.VISIBLE
        binding.permReadingStatus.setTextColor(
            context.resources.getColor(if (accessibilityGranted) R.color.green_accept else R.color.red_reject, null)
        )

        val prefs = RulesPrefs.create(context)
        if (prefs.engineEnabled() && !accessibilityGranted) {
            prefs.saveEngineEnabled(false)
        }
        val engineOn = prefs.engineEnabled() && accessibilityGranted
        val mode = prefs.serviceMode().uppercase()

        if (engineOn && overlayPermission) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, OverlayService::class.java))
            } catch (_: Exception) { }
        }

        binding.heroBadge.text = if (engineOn) "ON" else "OFF"
        binding.heroTitle.text = if (engineOn) "404 is running ($mode)" else "404 is paused"
        binding.heroSubtitle.text = if (engineOn) {
            if (mode == "ACTIVE") "Matching bookings will be accepted automatically"
            else "Monitoring bookings and logging rule decisions"
        } else {
            if (!accessibilityGranted) "Grant 'Read the booking card' permission first"
            else "Turn on engine to watch Rapido & Uber cards"
        }

        binding.engineStatus.text = if (engineOn) "• LIVE" else "OFF"
        binding.engineStatus.setTextColor(
            context.resources.getColor(if (engineOn) R.color.green_accept else R.color.red_reject, null)
        )
        binding.btnToggleEngine.text = if (engineOn) "Turn 404 off" else "Turn 404 on"
    }

    companion object {
        fun newInstance(): StatusFragment = StatusFragment()
    }
}
