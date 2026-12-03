package com.example.app404

import org.json.JSONArray
import java.util.Locale

class RuleEngine(private val prefs: RulesPrefs) {
    private fun fmt(v: Number): String = String.format(Locale.US, "%.1f", v.toDouble())
    fun evaluate(booking: ParsedBooking): String? {
        val rawLower = "${booking.bookingType} ${booking.dropPickup}".lowercase()
        val isUnlabeled = booking.fare == null || booking.fare <= 0.0
        if (isUnlabeled && !prefs.allowUnlabeled()) return "Unlabeled booking (No fare shown) disabled"
        val isMultiStop = booking.isMultiStop || rawLower.contains("stop") || rawLower.contains("multi")
        if (isMultiStop && !prefs.allowExtraTrip()) return "Multi-Stop ride disabled"
        if (booking.extraTip > 0.0) {
            if (!prefs.allowExtraTip()) return "Extra Tip / Surcharge ride disabled"
            if (booking.extraTip < prefs.minExtraTip()) return "Extra Tip ₹${fmt(booking.extraTip)} < Min ₹${fmt(prefs.minExtraTip())}"
            if (booking.extraTip > prefs.maxExtraTip()) return "Extra Tip ₹${fmt(booking.extraTip)} > Max ₹${fmt(prefs.maxExtraTip())}"
        }
        if (booking.tripKm > 0.0) {
            if (booking.tripKm < prefs.minTripKm()) return "Trip ${fmt(booking.tripKm)}km < Min ${fmt(prefs.minTripKm())}km"
            if (booking.tripKm > prefs.maxTripKm()) return "Trip ${fmt(booking.tripKm)}km > Max ${fmt(prefs.maxTripKm())}km"
        }
        if (prefs.pickupActive() && booking.pickupKm > 0.0 && booking.pickupKm > prefs.maxPickupKm()) return "Pickup ${fmt(booking.pickupKm)}km > Max ${fmt(prefs.maxPickupKm())}km"
        val fare = booking.fare
        if (prefs.earningFilterEnabled() && fare != null && fare > 0.0) {
            if (fare < prefs.minFare()) return "Total Fare ₹${fmt(fare)} < Min ₹${fmt(prefs.minFare())}"
            if (fare > prefs.maxFare()) return "Total Fare ₹${fmt(fare)} > Max ₹${fmt(prefs.maxFare())}"
        }
        val minRate = prefs.minPerKmRate()
        if (minRate > 0f && fare != null && fare > 0.0 && booking.tripKm > 0.0) {
            val rate = fare / booking.tripKm
            if (rate < minRate) return "Rate ₹${fmt(rate)}/km < ₹${fmt(minRate)}/km"
        }
        val addrLower = booking.dropPickup.lowercase()
        if (prefs.blockedAreasEnabled()) {
            for (b in parseActiveList(prefs.blockedAreas())) if (addrLower.contains(b)) return "Blocked area: $b"
        }
        if (prefs.blockedPickupEnabled()) {
            for (bp in parseActiveList(prefs.allowedPickupAreas())) if (addrLower.contains(bp)) return "Blocked pickup area: $bp"
        }
        if (prefs.goToEnabled()) {
            val targets = parseActiveList(prefs.allowedDropAreas())
            if (targets.isNotEmpty() && targets.none { addrLower.contains(it) }) return "Outside Go-To drop areas"
        }
        return null
    }
    private fun parseActiveList(raw: String): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("[")) {
            return try {
                val arr = JSONArray(trimmed); val out = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    if (obj.optBoolean("enabled", true)) { val n = obj.optString("name", "").trim().lowercase(); if (n.isNotEmpty()) out.add(n) }
                }
                out
            } catch (_: Throwable) { emptyList() }
        }
        return trimmed.split(",", "\n", ";").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    }
}
