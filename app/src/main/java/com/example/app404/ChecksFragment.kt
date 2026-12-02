package com.example.app404

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.RadioGroup
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.lifecycle.LifecycleOwner
import com.example.app404.databinding.FragmentChecksBinding

class ChecksFragment : Fragment() {

    private lateinit var binding: FragmentChecksBinding

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentChecksBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val context = requireContext()

        binding.radioMode.setOnCheckedChangeListener { _, checkedId ->
            val mode = if (checkedId == R.id.rb_active) "active" else "monitor"
            RulesPrefs.create(context).saveServiceMode(mode)
            updateBanner()
        }

        updateBanner()
    }

    override fun onResume() {
        super.onResume()
        updateBanner()
    }

    private fun updateBanner() {
        val context = requireContext()
        val prefs = RulesPrefs.create(context)
        val engineEnabled = prefs.engineEnabled()
        val accessibilityEnabled = isAccessibilityEnabled(context)
        val overlayPermission = Settings.canDrawOverlays(context)

        val bannerText = if (!engineEnabled) {
            context.getString(R.string.engine_off)
        } else if (!accessibilityEnabled) {
            context.getString(R.string.accessibility_missing)
        } else if (!overlayPermission) {
            context.getString(R.string.overlay_off)
        } else {
            context.getString(R.string.all_ready)
        }

        binding.diagnosticBanner.text = bannerText
        binding.diagnosticBanner.setTextColor(
            if (bannerText == context.getString(R.string.all_ready)) {
                context.resources.getColor(R.color.green_accept, null)
            } else {
                context.resources.getColor(R.color.red_reject, null)
            }
        )
    }

    private fun isAccessibilityEnabled(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as android.view.accessibility.AccessibilityManager
        return manager.isEnabled()
    }

    companion object {
        fun newInstance(): ChecksFragment = ChecksFragment()
    }
}
