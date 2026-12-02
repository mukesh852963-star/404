package com.example.app404

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.OnLifecycleEvent
import com.example.app404.databinding.FragmentRulesBinding

class RulesFragment : Fragment() {

    private lateinit var binding: FragmentRulesBinding
    private lateinit var rulesPrefs: RulesPrefs

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        try {
            binding = FragmentRulesBinding.inflate(inflater, container, false)
            rulesPrefs = RulesPrefs.create(requireContext())
        } catch (e: Exception) {
            val tv = android.widget.TextView(requireContext())
            tv.text = "Rules UI Error: ${e.message}"
            tv.setTextColor(android.graphics.Color.WHITE)
            tv.setPadding(32, 32, 32, 32)
            return tv
        }

        try {
            initializeFields()
            setListeners()
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Rules reset: ${e.message}", Toast.LENGTH_SHORT).show()
            try {
                requireContext().getSharedPreferences("rules_prefs", Context.MODE_PRIVATE).edit().clear().apply()
                initializeFields()
                setListeners()
            } catch (ex: Exception) {
                ex.printStackTrace()
            }
        }
        return binding.root
    }

    private fun initializeFields() {
        // Booking types
        binding.chkBike.isChecked = rulesPrefs.bookingType() == "Bike" || rulesPrefs.bookingType() == "all"
        binding.chkAuto.isChecked = rulesPrefs.bookingType() == "Auto"
        binding.chkParcel.isChecked = rulesPrefs.bookingType() == "Parcel"
        binding.chkCab.isChecked = rulesPrefs.bookingType() == "Cab"

        // Boost/Saver
        binding.chkBoost.isChecked = rulesPrefs.boostSaver() == "Boost"

        // Bina label
        binding.chkBinaLabel.isChecked = rulesPrefs.binaLabel()

        // Trip distance
        binding.etTripMin.setText("${rulesPrefs.tripDistanceMin()} km")
        binding.etTripMax.setText("${rulesPrefs.tripDistanceMax()} km")

        // Pickup distance
        binding.etPickupMax.setText("${rulesPrefs.pickupDistanceMax()} km")

        // Kamai filter
        binding.chkKamaiFilter.isChecked = rulesPrefs.isKamaiFilterEnabled()
        binding.etMinFare.setText(rulesPrefs.minFare().toString())
        binding.etMaxFare.setText(rulesPrefs.maxFare()?.toString().orEmpty())
        binding.etFallbackMinKm.setText("${rulesPrefs.fallbackMinKm()} km")

        // Per km / per hour
        binding.chkRateFilter.isChecked = rulesPrefs.isPerKmToggle()
        binding.etMinPerKm.setText(rulesPrefs.minPerKm().toString())
        binding.etRapidoRate.setText(rulesPrefs.rapidoRate().toString())
        binding.etUberRate.setText(rulesPrefs.uberRate().toString())
        binding.etPorterRate.setText(rulesPrefs.porterRate().toString())

        // Extra / Tip
        binding.chkExtraTip.isChecked = rulesPrefs.isExtraToggle()
        binding.etMinExtra.setText(rulesPrefs.minExtra().toString())

        // Route & Areas
        binding.chkGoTo.isChecked = rulesPrefs.goToKeywords().isNotEmpty()
        binding.etGoTo.setText(rulesPrefs.goToKeywords())
        binding.chkBlockedAreas.isChecked = rulesPrefs.blockedAreas().isNotEmpty()
        binding.etBlockedAreas.setText(rulesPrefs.blockedAreas())
        binding.chkMultipleRides.isChecked = rulesPrefs.isMultipleRides()

        // Advanced
        binding.chkFloatingButton.isChecked = rulesPrefs.isFloatingButtonEnabled()
        binding.chkScreenOffWake.isChecked = rulesPrefs.isScreenOffWake()
    }

    private fun setListeners() {
        // Save Rules button
        binding.btnSaveRules.setOnClickListener {
            saveRules()
        }

        // Restore defaults
        binding.btnRestoreDefaults.setOnClickListener {
            restoreDefaults()
        }

        // Checkbox listeners
        binding.chkBike.setOnClickListener { /* handle */ }
        binding.chkAuto.setOnClickListener { /* handle */ }
        binding.chkParcel.setOnClickListener { /* handle */ }
        binding.chkCab.setOnClickListener { /* handle */ }

        binding.chkBoost.setOnClickListener { /* handle */ }
        binding.chkBinaLabel.setOnClickListener { /* handle */ }

        binding.chkKamaiFilter.setOnClickListener { /* handle */ }
        binding.chkRateFilter.setOnClickListener { /* handle */ }
        binding.chkExtraTip.setOnClickListener { /* handle */ }

        binding.chkGoTo.setOnClickListener { /* handle */ }
        binding.chkBlockedAreas.setOnClickListener { /* handle */ }
        binding.chkMultipleRides.setOnClickListener { /* handle */ }

        binding.chkFloatingButton.setOnClickListener { /* handle */ }
        binding.chkScreenOffWake.setOnClickListener { /* handle */ }
    }

    private fun saveRules() {
        val type = when {
            binding.chkCab.isChecked -> "Cab"
            binding.chkParcel.isChecked -> "Parcel"
            binding.chkAuto.isChecked -> "Auto"
            binding.chkBike.isChecked -> "Bike"
            else -> "Bike"
        }
        rulesPrefs.saveString("pref_booking_type", type)
        rulesPrefs.saveTripDistanceMin(binding.etTripMin.text.toString())
        rulesPrefs.saveTripDistanceMax(binding.etTripMax.text.toString())
        rulesPrefs.savePickupDistanceMax(binding.etPickupMax.text.toString())
        rulesPrefs.saveMinFare(binding.etMinFare.text.toString())
        rulesPrefs.saveMaxFare(binding.etMaxFare.text.toString())
        rulesPrefs.saveFallbackMinKm(binding.etFallbackMinKm.text.toString())
        rulesPrefs.savePerKmToggle(binding.chkRateFilter.isChecked.toString())
        rulesPrefs.saveMinPerKm(binding.etMinPerKm.text.toString())
        rulesPrefs.saveRapidoRate(binding.etRapidoRate.text.toString())
        rulesPrefs.saveUberRate(binding.etUberRate.text.toString())
        rulesPrefs.savePorterRate(binding.etPorterRate.text.toString())
        rulesPrefs.saveExtraToggle(binding.chkExtraTip.isChecked.toString())
        rulesPrefs.saveMinExtra(binding.etMinExtra.text.toString())
        rulesPrefs.saveGoToKeywords(binding.etGoTo.text.toString())
        rulesPrefs.saveBlockedAreas(binding.etBlockedAreas.text.toString())
        rulesPrefs.saveMultipleRides(binding.chkMultipleRides.isChecked.toString())
        rulesPrefs.saveFloatingButton(binding.chkFloatingButton.isChecked.toString())
        rulesPrefs.saveScreenOffWake(binding.chkScreenOffWake.isChecked.toString())
        rulesPrefs.saveBoostSaver(binding.chkBoost.isChecked.toString())
        rulesPrefs.saveBinaLabel(binding.chkBinaLabel.isChecked.toString())

        Toast.makeText(requireContext(), "Rules saved", Toast.LENGTH_SHORT).show()
    }

    private fun restoreDefaults() {
        binding.chkBike.isChecked = true
        binding.chkAuto.isChecked = false
        binding.chkParcel.isChecked = false
        binding.chkCab.isChecked = false
        binding.chkBoost.isChecked = false
        binding.chkBinaLabel.isChecked = false
        binding.etTripMin.setText("0.5 km")
        binding.etTripMax.setText("80 km")
        binding.etPickupMax.setText("1.2 km")
        binding.etMinFare.setText("70")
        binding.etMaxFare.setText("")
        binding.etFallbackMinKm.setText("0.1 km")
        binding.chkRateFilter.isChecked = false
        binding.etMinPerKm.setText("2")
        binding.etRapidoRate.setText("")
        binding.etUberRate.setText("")
        binding.etPorterRate.setText("")
        binding.chkExtraTip.isChecked = false
        binding.etMinExtra.setText("0")
        binding.chkGoTo.isChecked = false
        binding.etGoTo.setText("Sector 62, Botanical Garden, Pari Chowk")
        binding.chkBlockedAreas.isChecked = false
        binding.etBlockedAreas.setText("")
        binding.chkMultipleRides.isChecked = false
        binding.chkFloatingButton.isChecked = true
        binding.chkScreenOffWake.isChecked = false
        Toast.makeText(requireContext(), "Defaults restored", Toast.LENGTH_SHORT).show()
    }

    companion object {
        fun newInstance(): RulesFragment = RulesFragment()
    }
}
