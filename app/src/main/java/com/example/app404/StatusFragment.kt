package com.example.app404

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import androidx.fragment.app.Fragment
import com.example.app404.databinding.FragmentStatusBinding

class StatusFragment : Fragment() {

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
                android.net.Uri.parse("package:${context.packageName}")
            )
            startActivity(intent)
        }

        binding.btnBatteryGrant.setOnClickListener {
            try {
                val intent = Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    android.net.Uri.parse("package:${context.packageName}")
                )
                startActivity(intent)
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
        }

        binding.btnToggleEngine.setOnClickListener {
            val prefs = RulesPrefs.create(context)
            val nextState = !prefs.engineEnabled()
            prefs.saveEngineEnabled(nextState)

            // Service को भी तुरंत broadcast से सूचित करें
            val toggleIntent = Intent("com.example.app404.ACTION_TOGGLE_ENGINE").apply {
                setPackage(context.packageName)
                putExtra("engine_enabled", nextState)
            }
            context.sendBroadcast(toggleIntent)

            if (nextState) {
                try {
                    val serviceIntent = Intent(context, BookingAccessibilityService::class.java)
                    context.startService(serviceIntent)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            updateStatus()
        }

        updateStatus()
    }

    override fun onResume() {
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
                if (info.resolveInfo?.serviceInfo?.packageName == context.packageName) {
                    return true
                }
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
            ) {
                return true
            }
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
            context.resources.getColor(
                if (pmIgnored) R.color.green_accept else R.color.red_reject,
                null
            )
        )

        val overlayPermission = Settings.canDrawOverlays(context)
        binding.permFloatingStatus.text = if (overlayPermission) "Granted" else "Not granted"
        binding.btnFloatingGrant.visibility = if (overlayPermission) View.GONE else View.VISIBLE
        binding.permFloatingStatus.setTextColor(
            context.resources.getColor(
                if (overlayPermission) R.color.green_accept else R.color.red_reject,
                null
            )
        )

        val accessibilityGranted = isAccessibilityEnabled(context)
        binding.permReadingStatus.text = if (accessibilityGranted) "Granted" else "Not granted"
        binding.btnReadGrant.visibility = if (accessibilityGranted) View.GONE else View.VISIBLE
        binding.permReadingStatus.setTextColor(
            context.resources.getColor(
                if (accessibilityGranted) R.color.green_accept else R.color.red_reject,
                null
            )
        )

        val prefs = RulesPrefs.create(context)
        val engineOn = prefs.engineEnabled()
        binding.engineStatus.text = if (engineOn) "ON" else "OFF"
        binding.engineStatus.setTextColor(
            context.resources.getColor(
                if (engineOn) R.color.green_accept else R.color.red_reject,
                null
            )
        )
        binding.btnToggleEngine.text = if (engineOn) "Turn 404 off" else "Turn 404 on"
        binding.btnToggleEngine.setBackgroundColor(
            context.resources.getColor(
                if (engineOn) R.color.red_reject else R.color.accent_blue,
                null
            )
        )
    }

    companion object {
        fun newInstance(): StatusFragment = StatusFragment()
    }
}
