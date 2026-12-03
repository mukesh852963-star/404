package com.example.app404

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import androidx.fragment.app.Fragment
import com.example.app404.databinding.FragmentChecksBinding

class ChecksFragment : Fragment() {

    private var _binding: FragmentChecksBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentChecksBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val context = requireContext()
        val prefs = RulesPrefs.create(context)

        if (prefs.serviceMode() == "active") {
            binding.radioMode.visibility = View.GONE
        binding.radioMode.check(R.id.rb_active)
        } else {
            binding.radioMode.visibility = View.GONE
        binding.radioMode.check(R.id.rb_monitor)
        }

        binding.radioMode.setOnCheckedChangeListener { _, checkedId ->
            val mode = if (checkedId == R.id.rb_active) "active" else "monitor"
            prefs.saveServiceMode(mode)
            updateBanner()
        }

        updateBanner()
    }

    override fun onResume() {
        super.onResume()
        updateBanner()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private fun updateBanner() {
        val context = requireContext()
        val prefs = RulesPrefs.create(context)
        val engineEnabled = prefs.engineEnabled()
        val accessibilityEnabled = isAccessibilityEnabled(context)
        val overlayPermission = Settings.canDrawOverlays(context)

        val ready = engineEnabled && accessibilityEnabled && overlayPermission
        binding.diagnosticBanner.text = when {
            !engineEnabled -> context.getString(R.string.engine_off)
            !accessibilityEnabled -> context.getString(R.string.accessibility_missing)
            !overlayPermission -> context.getString(R.string.overlay_off)
            else -> "Everything is working (${prefs.serviceMode().uppercase()} mode)"
        }
        binding.diagnosticBanner.setTextColor(
            context.resources.getColor(if (ready) R.color.green_accept else R.color.red_reject, null)
        )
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
        val settingValue = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(settingValue)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expectedComponent, ignoreCase = true)) return true
        }
        return false
    }

    companion object {
        fun newInstance(): ChecksFragment = ChecksFragment()
    }
}
