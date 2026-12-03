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
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.util.Calendar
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
                    val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        viewLifecycleOwner.lifecycleScope.launch {
            AppDatabase.getInstance(context).bookingDao().getTodayFlow(cal.timeInMillis / 1000L).collectLatest { logs ->
                if (_binding != null) {
                    val dec = logs.filter { !it.status.equals("ACCEPTED", true) && !it.reason.contains("Monitor", true) }
                    val cFare = dec.count { it.reason.contains("fare", true) || it.reason.contains("rate", true) }
                    val cPick = dec.count { it.reason.contains("pickup", true) && !it.reason.contains("area", true) }
                    val cDist = dec.count { it.reason.contains("trip", true) || it.reason.contains("distance", true) }
                    val cArea = dec.count { it.reason.contains("area", true) || it.reason.contains("go-to", true) || it.reason.contains("block", true) }
                    val cVeh = dec.count { it.reason.contains("disabled", true) || it.reason.contains("post server", true) || it.reason.contains("extra", true) || it.reason.contains("vehicle", true) }
                    fun walk(vg: android.view.ViewGroup?) {
                        if (vg == null) return
                        for (i in 0 until vg.childCount) {
                            val ch = vg.getChildAt(i)
                            if (ch is android.widget.LinearLayout && ch.childCount >= 2) {
                                val t1 = (ch.getChildAt(0) as? android.widget.TextView)?.text?.toString()?.lowercase() ?: ""
                                val t2 = ch.getChildAt(ch.childCount - 1) as? android.widget.TextView
                                if (t2 != null) when {
                                    "low fare" in t1 -> t2.text = cFare.toString()
                                    "far pickup" in t1 -> t2.text = cPick.toString()
                                    "distance" in t1 -> t2.text = cDist.toString()
                                    "blocked" in t1 -> t2.text = cArea.toString()
                                    "vehicle" in t1 -> t2.text = cVeh.toString()
                                }
                            } else if (ch is android.view.ViewGroup) walk(ch)
                        }
                    }
                    walk(binding.root as? android.view.ViewGroup)
                }
            }
        }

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
