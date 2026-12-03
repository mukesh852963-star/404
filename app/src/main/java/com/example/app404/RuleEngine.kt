package com.example.app404

import org.json.JSONArray
import java.util.Locale

class RuleEngine(private val prefs: RulesPrefs) {

    private fun fmt(v: Number): String = String.format(Locale.US, "%.1f", v.toDouble())

    fun evaluate(booking: ParsedBooking): String? {
        val rawLower = "${booking.bookingType} ${booking.dropPickup}".lowercase()

        // 1. Booking Type Checks
        val isPostServer = rawLower.contains("postpaid") || rawLower.contains("post server") || rawLower.contains("post-paid")
        if (isPostServer && !prefs.allowPostServer()) {
            return "Post Server booking disabled"
        }

        val isUnlabeled = booking.bookingType.isBlank() || booking.bookingType.equals("standard", true) || booking.bookingType.equals("unknown", true)
        if (isUnlabeled && !prefs.allowUnlabeled()) {
            return "Unlabeled booking disabled"
        }

        val isExtraTrip = rawLower.contains("extra") || rawLower.contains("multi") || rawLower.contains("stop") || rawLower.contains("+1")
        if (isExtraTrip && !prefs.allowExtraTrip()) {
            return "Extra trip ride disabled"
        }

        // 2. Travel Distance (Min & Max Km only)
        val minKm = prefs.minTripKm()
        val maxKm = prefs.maxTripKm()
        if (booking.tripKm > 0.0) {
            if (booking.tripKm < minKm) return "Trip ${fmt(booking.tripKm)}km < Min ${fmt(minKm)}km"
            if (booking.tripKm > maxKm) return "Trip ${fmt(booking.tripKm)}km > Max ${fmt(maxKm)}km"
        }

        // 3. Active Pickup Distance Check
        if (prefs.pickupActive() && booking.pickupKm > 0.0 && booking.pickupKm > prefs.maxPickupKm()) {
            return "Pickup ${fmt(booking.pickupKm)}km > Max ${fmt(prefs.maxPickupKm())}km"
        }

        // 4. Earning Filter
        val fare = booking.fare
        if (prefs.earningFilterEnabled() && fare != null) {
            if (fare < prefs.minFare()) return "Fare ₹${fmt(fare)} < Min ₹${fmt(prefs.minFare())}"
            if (fare > prefs.maxFare()) return "Fare ₹${fmt(fare)} > Max ₹${fmt(prefs.maxFare())}"
        }

        // 5. Per-Km Rate Check
        val minRate = prefs.minPerKmRate()
        if (minRate > 0f && fare != null && booking.tripKm > 0.0) {
            val rate = fare / booking.tripKm
            if (rate < minRate) return "Rate ₹${fmt(rate)}/km < ₹${fmt(minRate)}/km"
        }

        val addrLower = booking.dropPickup.lowercase()

        // 6. Blocked Areas Check (only when switch is ON)
        if (prefs.blockedAreasEnabled()) {
            val blocked = parseActiveList(prefs.blockedAreas())
            for (b in blocked) {
                if (addrLower.contains(b)) return "Blocked area: $b"
            }
        }

        // 7. Blocked Pickup Areas Check (only when switch is ON)
        if (prefs.blockedPickupEnabled()) {
            val blockedPickups = parseActiveList(prefs.allowedPickupAreas())
            for (bp in blockedPickups) {
                if (addrLower.contains(bp)) return "Blocked pickup area: $bp"
            }
        }

        // 8. Go-To Mode (Strictly Allowed Drop Areas when switch is ON)
        if (prefs.goToEnabled()) {
            val targets = parseActiveList(prefs.allowedDropAreas())
            if (targets.isNotEmpty() && targets.none { addrLower.contains(it) }) {
                return "Outside Go-To drop areas"
            }
        }

        return null
    }

    private fun parseActiveList(raw: String): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.startsWith("[")) {
            return try {
                val arr = JSONArray(trimmed)
                val out = mutableListOf<String>()
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    if (obj.optBoolean("enabled", true)) {
                        val n = obj.optString("name", "").trim().lowercase()
                        if (n.isNotEmpty()) out.add(n)
                    }
                }
                out
            } catch (_: Throwable) {
                emptyList()
            }
        }
        return trimmed.split(",", "\n", ";")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
    }
}
