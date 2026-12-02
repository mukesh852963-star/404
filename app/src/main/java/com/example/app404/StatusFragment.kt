package com.example.app404

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.example.app404.databinding.FragmentStatusBinding

class StatusFragment : Fragment() {

    private lateinit var binding: FragmentStatusBinding

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentStatusBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val context = requireContext()

        binding.btnReadGrant.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        binding.btnToggleEngine.setOnClickListener {
            val prefs = RulesPrefs.create(context)
            val current = prefs.engineEnabled()
            prefs.saveEngineEnabled(!current)
            if (!current) {
                try {
                    val serviceIntent = Intent(context, BookingAccessibilityService::class.java)
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                        context.startForegroundService(serviceIntent)
                    } else {
                        context.startService(serviceIntent)
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            updateStatus()
        }
    }

    override fun onResume() {
        super.onResume()
        updateStatus()
    }

    private fun updateStatus() {
        val context = requireContext()

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        val pmIgnored = powerManager.isIgnoringBatteryOptimizations(context.packageName)
        binding.permBatteryStatus.text = if (pmIgnored) "Granted" else "Not granted"

        val overlayPermission = Settings.canDrawOverlays(context)
        binding.permFloatingStatus.text = if (overlayPermission) "Granted" else "Not granted"

        binding.permReadingStatus.text = "Not granted"
        binding.permReadingStatus.setTextColor(
            context.resources.getColor(R.color.red_reject, null)
        )

        val prefs = RulesPrefs.create(context)
        val engineOn = prefs.engineEnabled()
        binding.engineStatus.text = if (engineOn) "ON" else "OFF"
        binding.engineStatus.setTextColor(
            if (engineOn) context.resources.getColor(R.color.green_accept, null)
            else context.resources.getColor(R.color.red_reject, null)
        )
        binding.btnToggleEngine.text = if (engineOn) "Turn 404 off" else "Turn 404 on"
        binding.btnToggleEngine.setBackgroundColor(
            if (engineOn) context.resources.getColor(R.color.red_reject, null)
            else context.resources.getColor(R.color.accent_blue, null)
        )
    }

    companion object {
        fun newInstance(): StatusFragment = StatusFragment()
    }
}
