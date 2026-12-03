package com.example.app404
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.fragment.app.Fragment
import java.util.Locale

class RulesFragment : Fragment() {
    private lateinit var prefs: RulesPrefs

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        return try { inflater.inflate(R.layout.fragment_rules, container, false) }
        catch (t: Throwable) { TextView(requireContext()).apply { text = "Rules UI Error: ${t.message}"; setPadding(32, 64, 32, 32) } }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        view.post { bindCollapsibleSwitches(view) }
        super.onViewCreated(view, savedInstanceState)
        prefs = RulesPrefs.create(requireContext())

        val chkBike = view.findViewById<CheckBox>(R.id.chk_bike) ?: return
        val chkAuto = view.findViewById<CheckBox>(R.id.chk_auto)
        val chkParcel = view.findViewById<CheckBox>(R.id.chk_parcel)
        val chkCab = view.findViewById<CheckBox>(R.id.chk_cab)
        val swCabAc = view.findViewById<Switch>(R.id.sw_cab_ac)
        val swCabEconomy = view.findViewById<Switch>(R.id.sw_cab_economy)
        val swCabPremium = view.findViewById<Switch>(R.id.sw_cab_premium)
        val swCabNonAc = view.findViewById<Switch>(R.id.sw_cab_non_ac)
        val swCabPriority = view.findViewById<Switch>(R.id.sw_cab_priority)
        val swCabAcPriority = view.findViewById<Switch>(R.id.sw_cab_ac_priority)
        val swCabXl = view.findViewById<Switch>(R.id.sw_cab_xl)
        val swCabIntercity = view.findViewById<Switch>(R.id.sw_cab_intercity)
        val chkBoost = view.findViewById<Switch>(R.id.chk_boost)
        val chkBina = view.findViewById<Switch>(R.id.chk_bina_label)
        val etTripMin = view.findViewById<EditText>(R.id.et_trip_min)
        val etTripMax = view.findViewById<EditText>(R.id.et_trip_max)
        val seekTripMin = view.findViewById<SeekBar>(R.id.seek_trip_min)
        val seekTripMax = view.findViewById<SeekBar>(R.id.seek_trip_max)
        val tvTripRangeSub = view.findViewById<TextView>(R.id.tv_trip_range_sub)
        val tvTripMinHint = view.findViewById<TextView>(R.id.tv_trip_min_hint)
        val tvTripMaxHint = view.findViewById<TextView>(R.id.tv_trip_max_hint)
        val etPickupMax = view.findViewById<EditText>(R.id.et_pickup_max)
        val seekPickupMax = view.findViewById<SeekBar>(R.id.seek_pickup_max)
        val tvPickupSub = view.findViewById<TextView>(R.id.tv_pickup_sub)
        val tvPickupHint = view.findViewById<TextView>(R.id.tv_pickup_hint)
        val chkKamai = view.findViewById<Switch>(R.id.chk_kamai_filter)
        val etMinFare = view.findViewById<EditText>(R.id.et_min_fare)
        val etMaxFare = view.findViewById<EditText>(R.id.et_max_fare)
        val chkRate = view.findViewById<Switch>(R.id.chk_rate_filter)
        val etMinPerKm = view.findViewById<EditText>(R.id.et_min_per_km)
        val etRapidoRate = view.findViewById<EditText>(R.id.et_rapido_rate)
        val etUberRate = view.findViewById<EditText>(R.id.et_uber_rate)
        val etPorterRate = view.findViewById<EditText>(R.id.et_porter_rate)
        val chkExtra = view.findViewById<Switch>(R.id.chk_extra_tip)
        val etMinExtra = view.findViewById<EditText>(R.id.et_min_extra)
        val chkGoTo = view.findViewById<Switch>(R.id.chk_go_to)
        val etGoTo = view.findViewById<EditText>(R.id.et_go_to)
        val swGoToAutoOff = view.findViewById<Switch>(R.id.sw_goto_auto_off)
        val etGoToOverride = view.findViewById<EditText>(R.id.et_goto_override_km)
        val chkBlocked = view.findViewById<Switch>(R.id.chk_blocked_areas)
        val etBlockedPickup = view.findViewById<EditText>(R.id.et_blocked_pickup)
        val etBlockedDrop = view.findViewById<EditText>(R.id.et_blocked_areas)
        val chkMulti = view.findViewById<Switch>(R.id.chk_multiple_rides)
        val rgDecline = view.findViewById<RadioGroup>(R.id.rg_decline_mode)
        val chkFloating = view.findViewById<Switch>(R.id.chk_floating_button)
        val chkVoice = view.findViewById<Switch>(R.id.chk_voice_announce)
        val chkScreenOff = view.findViewById<Switch>(R.id.chk_screen_off_wake)
        val seekStops = view.findViewById<SeekBar>(R.id.seek_extra_stops)
        val tvStopsVal = view.findViewById<TextView>(R.id.tv_extra_stops_val)

        fun loadValues() {
            chkBike.isChecked = prefs.allowBike(); chkAuto.isChecked = prefs.allowAuto()
            chkParcel.isChecked = prefs.allowParcel(); chkCab.isChecked = prefs.allowCab()
            swCabAc.isChecked = prefs.allowCabAc(); swCabEconomy.isChecked = prefs.allowCabEconomy()
            swCabPremium.isChecked = prefs.allowCabPremium(); swCabNonAc.isChecked = prefs.allowCabNonAc()
            swCabPriority.isChecked = prefs.allowCabPriority(); swCabAcPriority.isChecked = prefs.allowCabAcPriority()
            swCabXl.isChecked = prefs.allowCabXl(); swCabIntercity.isChecked = prefs.allowCabIntercity()
            chkBoost.isChecked = prefs.allowBoost(); chkBina.isChecked = prefs.allowBinaLabel()

            val tMin = prefs.tripDistanceMin().toInt().coerceIn(0, 100)
            val tMax = prefs.tripDistanceMax().toInt().coerceIn(0, 100)
            etTripMin.setText(tMin.toString()); etTripMax.setText(tMax.toString())
            seekTripMin.progress = tMin; seekTripMax.progress = tMax
            tvTripRangeSub.text = "$tMin – $tMax km"
            tvTripMinHint.text = "✓ Only rides longer than $tMin km will be taken"
            tvTripMaxHint.text = "✓ Rides longer than $tMax km will be left"

            val pMax = prefs.pickupDistanceMax()
            etPickupMax.setText(String.format(Locale.US, "%.1f", pMax))
            seekPickupMax.progress = (pMax * 10).toInt().coerceIn(0, 100)
            tvPickupSub.text = "≤ ${String.format(Locale.US, "%.1f", pMax)} km"
            tvPickupHint.text = "✓ Only pickups within ${String.format(Locale.US, "%.1f", pMax)} km will be taken"

            chkKamai.isChecked = prefs.kamaiFilterEnabled()
            etMinFare.setText(if (prefs.minFare() > 0) prefs.minFare().toInt().toString() else "")
            etMaxFare.setText(if (prefs.maxFare() > 0) prefs.maxFare().toInt().toString() else "")
            chkRate.isChecked = prefs.rateFilterEnabled()
            etMinPerKm.setText(if (prefs.minPerKm() > 0) prefs.minPerKm().toString() else "")
            etRapidoRate.setText(if (prefs.rapidoRate() > 0) prefs.rapidoRate().toString() else "")
            etUberRate.setText(if (prefs.uberRate() > 0) prefs.uberRate().toString() else "")
            etPorterRate.setText(if (prefs.porterRate() > 0) prefs.porterRate().toString() else "")
            chkExtra.isChecked = prefs.extraTipEnabled()
            etMinExtra.setText(if (prefs.minExtra() > 0) prefs.minExtra().toInt().toString() else "")
            chkGoTo.isChecked = prefs.goToEnabled(); etGoTo.setText(prefs.goToAreas())
            swGoToAutoOff.isChecked = prefs.goToAutoOff()
            etGoToOverride.setText(if (prefs.goToOverrideKm() > 0) prefs.goToOverrideKm().toString() else "")
            chkBlocked.isChecked = prefs.blockedAreasEnabled()
            etBlockedPickup.setText(prefs.blockedPickupAreas()); etBlockedDrop.setText(prefs.blockedAreas())
            chkMulti.isChecked = prefs.multipleRides()
            when (prefs.declineMode()) { "blocking" -> rgDecline.check(R.id.rb_when_blocking); "now" -> rgDecline.check(R.id.rb_decline_now); else -> rgDecline.check(R.id.rb_let_expire) }
            chkFloating.isChecked = prefs.floatingButton(); chkVoice.isChecked = prefs.voiceAnnounce()
            chkScreenOff.isChecked = prefs.screenOffWake()
            seekStops.progress = prefs.maxExtraStops().coerceIn(0, 5); tvStopsVal.text = seekStops.progress.toString()
        }
        loadValues()

        seekTripMin.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) { if (u) etTripMin.setText(p.toString()); tvTripMinHint.text = "✓ Only rides longer than $p km will be taken"; tvTripRangeSub.text = "$p – ${seekTripMax.progress} km" }
            override fun onStartTrackingTouch(sb: SeekBar?) {}; override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        seekTripMax.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) { if (u) etTripMax.setText(p.toString()); tvTripMaxHint.text = "✓ Rides longer than $p km will be left"; tvTripRangeSub.text = "${seekTripMin.progress} – $p km" }
            override fun onStartTrackingTouch(sb: SeekBar?) {}; override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        seekPickupMax.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) { val s = String.format(Locale.US, "%.1f", p / 10.0); if (u) etPickupMax.setText(s); tvPickupSub.text = "≤ $s km"; tvPickupHint.text = "✓ Only pickups within $s km will be taken" }
            override fun onStartTrackingTouch(sb: SeekBar?) {}; override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        seekStops.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, u: Boolean) { tvStopsVal.text = p.toString() }
            override fun onStartTrackingTouch(sb: SeekBar?) {}; override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        view.findViewById<Button>(R.id.btn_add_goto).setOnClickListener { etGoTo.requestFocus() }
        view.findViewById<Button>(R.id.btn_add_blocked_pickup).setOnClickListener { etBlockedPickup.requestFocus() }
        view.findViewById<Button>(R.id.btn_add_blocked_drop).setOnClickListener { etBlockedDrop.requestFocus() }
        view.findViewById<Button>(R.id.btn_restore_defaults).setOnClickListener { prefs.resetDefaults(); loadValues(); Toast.makeText(requireContext(), "Defaults restored", Toast.LENGTH_SHORT).show() }
        view.findViewById<Button>(R.id.btn_save_rules).setOnClickListener {
            prefs.setAllowBike(chkBike.isChecked); prefs.setAllowAuto(chkAuto.isChecked); prefs.setAllowParcel(chkParcel.isChecked); prefs.setAllowCab(chkCab.isChecked)
            prefs.setAllowCabAc(swCabAc.isChecked); prefs.setAllowCabEconomy(swCabEconomy.isChecked); prefs.setAllowCabPremium(swCabPremium.isChecked); prefs.setAllowCabNonAc(swCabNonAc.isChecked)
            prefs.setAllowCabPriority(swCabPriority.isChecked); prefs.setAllowCabAcPriority(swCabAcPriority.isChecked); prefs.setAllowCabXl(swCabXl.isChecked); prefs.setAllowCabIntercity(swCabIntercity.isChecked)
            prefs.setAllowBoost(chkBoost.isChecked); prefs.setAllowBinaLabel(chkBina.isChecked)
            prefs.setTripDistanceMin(etTripMin.text.toString().toDoubleOrNull() ?: 0.0)
            prefs.setTripDistanceMax(etTripMax.text.toString().toDoubleOrNull() ?: 100.0)
            prefs.setPickupDistanceMax(etPickupMax.text.toString().toDoubleOrNull() ?: 0.6)
            prefs.setKamaiFilterEnabled(chkKamai.isChecked)
            prefs.setMinFare(etMinFare.text.toString().toDoubleOrNull() ?: 0.0); prefs.setMaxFare(etMaxFare.text.toString().toDoubleOrNull() ?: 0.0)
            prefs.setRateFilterEnabled(chkRate.isChecked)
            prefs.setMinPerKm(etMinPerKm.text.toString().toDoubleOrNull() ?: 0.0); prefs.setRapidoRate(etRapidoRate.text.toString().toDoubleOrNull() ?: 0.0)
            prefs.setUberRate(etUberRate.text.toString().toDoubleOrNull() ?: 0.0); prefs.setPorterRate(etPorterRate.text.toString().toDoubleOrNull() ?: 0.0)
            prefs.setExtraTipEnabled(chkExtra.isChecked); prefs.setMinExtra(etMinExtra.text.toString().toDoubleOrNull() ?: 0.0)
            prefs.setGoToEnabled(chkGoTo.isChecked); prefs.setGoToAreas(etGoTo.text.toString()); prefs.setGoToAutoOff(swGoToAutoOff.isChecked); prefs.setGoToOverrideKm(etGoToOverride.text.toString().toDoubleOrNull() ?: 0.0)
            prefs.setBlockedAreasEnabled(chkBlocked.isChecked); prefs.setBlockedPickupAreas(etBlockedPickup.text.toString()); prefs.setBlockedAreas(etBlockedDrop.text.toString())
            prefs.setMultipleRides(chkMulti.isChecked)
            prefs.setDeclineMode(when (rgDecline.checkedRadioButtonId) { R.id.rb_when_blocking -> "blocking"; R.id.rb_decline_now -> "now"; else -> "expire" })
            prefs.setFloatingButton(chkFloating.isChecked); prefs.setVoiceAnnounce(chkVoice.isChecked); prefs.setScreenOffWake(chkScreenOff.isChecked)
            prefs.setMaxExtraStops(seekStops.progress)
            Toast.makeText(requireContext(), "Rules Saved!", Toast.LENGTH_SHORT).show()
        }
    }

    private fun bindCollapsibleSwitches(root: View) {
        val switchIds = listOf(
            R.id.chk_kamai_filter,
            R.id.chk_rate_filter,
            R.id.chk_extra_tip,
            R.id.chk_go_to,
            R.id.chk_blocked_areas
        )
        for (id in switchIds) {
            val sw = root.findViewById<android.widget.Switch>(id) ?: continue
            val parent = sw.parent as? android.view.ViewGroup ?: continue
            val swIndex = parent.indexOfChild(sw)
            fun updateChildren(expanded: Boolean) {
                for (i in (swIndex + 1) until parent.childCount) {
                    parent.getChildAt(i).visibility = if (expanded) View.VISIBLE else View.GONE
                }
            }
            updateChildren(sw.isChecked)
            sw.setOnCheckedChangeListener { _, isChecked ->
                updateChildren(isChecked)
            }
        }
    }

}
