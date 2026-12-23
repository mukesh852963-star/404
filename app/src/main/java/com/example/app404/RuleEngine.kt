package com.example.app404

import org.json.JSONArray
import java.util.Locale

class RuleEngine(private val prefs: RulesPrefs) {
    private fun fmt(v: Number): String = String.format(Locale.US, "%.1f", v.toDouble())

    fun evaluate(booking: ParsedBooking): String? {
        val fullCardLower = listOf(booking.bookingType, booking.fullCardText, booking.dropPickup, booking.pickupText, booking.dropText)
            .filter { it.isNotBlank() }
            .joinToString(" | ")
            .lowercase()
        val pickupLower = booking.pickupText.ifBlank {
            booking.dropPickup.lines().firstOrNull { it.lowercase().startsWith("pickup:") }?.substringAfter(":") ?: ""
        }.trim().lowercase()
        val dropLower = booking.dropText.ifBlank {
            booking.dropPickup.lines().firstOrNull { it.lowercase().startsWith("drop:") }?.substringAfter(":") ?: ""
        }.trim().lowercase()

        // 1. Unlabeled Booking (No fare shown)
        val isUnlabeled = booking.fare == null || booking.fare <= 0.0
        if (isUnlabeled && !prefs.allowUnlabeled()) {
            return "Unlabeled booking (No fare shown) disabled"
        }

        // 2. Multi-Stop Ride
        val isMultiStop = booking.isMultiStop || fullCardLower.contains("stop") || fullCardLower.contains("multi")
        if (isMultiStop && !prefs.allowExtraTrip()) {
            return "Multi-Stop ride disabled"
        }

        // 3. Extra Tip / Surcharge
        if (booking.extraTip > 0.0) {
            if (!prefs.allowExtraTip()) return "Extra Tip / Surcharge ride disabled"
            if (booking.extraTip < prefs.minExtraTip()) return "Extra Tip ₹${fmt(booking.extraTip)} < Min ₹${fmt(prefs.minExtraTip())}"
        } else if (prefs.allowExtraTip() && prefs.minExtraTip() > 0f) {
            return "Extra Tip ₹0 < Min ₹${fmt(prefs.minExtraTip())}"
        }

        // 4. Travel Distance (strict: missing tripKm cannot bypass)
        if (booking.tripKm <= 0.0 && (prefs.minTripKm() > 0f || prefs.perKmEnabled())) {
            return "Rules not matched: Trip distance rule failed (tripKm <= 0.0 with distance filter active)"
        }
        if (booking.tripKm > 0.0) {
            if (booking.tripKm < prefs.minTripKm()) return "Rules not matched: Trip ${fmt(booking.tripKm)}km < Min ${fmt(prefs.minTripKm())}km"
            if (booking.tripKm > prefs.maxTripKm()) return "Rules not matched: Trip ${fmt(booking.tripKm)}km > Max ${fmt(prefs.maxTripKm())}km"
        }

        // 5. Pickup Distance
        if (prefs.pickupActive()) {
            if (booking.pickupKm < 0.0) return "Rules not matched: Pickup distance rule failed (negative pickupKm)"
            if (booking.pickupKm > prefs.maxPickupKm()) return "Rules not matched: Pickup ${fmt(booking.pickupKm)}km > Max ${fmt(prefs.maxPickupKm())}km"
        }

        // 6. Total Earning Filter
        val fare = booking.fare
        if (prefs.earningFilterEnabled()) {
            if (fare == null || fare <= 0.0) return "Rules not matched: Earning filter failed (fare missing or <= 0)"
            if (fare < prefs.minFare()) return "Rules not matched: Total Fare ₹${fmt(fare)} < Min ₹${fmt(prefs.minFare())}"
            if (fare > prefs.maxFare()) return "Rules not matched: Total Fare ₹${fmt(fare)} > Max ₹${fmt(prefs.maxFare())}"
        }

        // 7. Per-Km Rate Check (strict: ₹8/km floor)
        if (prefs.perKmEnabled()) {
            if (fare == null || fare <= 0.0 || booking.tripKm <= 0.0) {
                return "Rules not matched: Per-km rate rule failed (fare missing or tripKm <= 0)"
            }
            val minRate = prefs.minPerKmRate().coerceAtLeast(8.0f)
            val rate = fare / booking.tripKm
            if (rate < minRate) return "Rules not matched: Rate ₹${fmt(rate)}/km < ₹${fmt(minRate)}/km"
        }

        // PRIORITY 1: Separate Pickup vs Drop extraction & independent checks
        val labeledPickup = booking.dropPickup.lines().firstOrNull { line ->
            val l = line.trim().lowercase()
            l.startsWith("pickup:") || l.startsWith("pickup ") || l.startsWith("from:") || l.startsWith("from ")
        }?.substringAfter(":")?.trim().orEmpty()

        val labeledDrop = booking.dropPickup.lines().firstOrNull { line ->
            val l = line.trim().lowercase()
            l.startsWith("drop:") || l.startsWith("drop ") || l.startsWith("to:") || l.startsWith("to ")
        }?.substringAfter(":")?.trim().orEmpty()

        val pickupMatchScope = listOf(booking.pickupText, labeledPickup, pickupLower, booking.dropPickup, booking.fullCardText)
            .firstOrNull { it.isNotBlank() }?.trim()?.lowercase().orEmpty()

        val dropMatchScope = listOf(booking.dropText, labeledDrop, dropLower, booking.dropPickup, booking.fullCardText)
            .firstOrNull { it.isNotBlank() }?.trim()?.lowercase().orEmpty()

        if (prefs.blockedPickupEnabled()) {
            val blockedPickups = parseActiveList(prefs.allowedPickupAreas())
            if (pickupMatchScope.isBlank()) {
                return "Rules not matched: Blocked Pickup rule failed (pickup address not found in card)"
            }
            for (bp in blockedPickups) {
                if (pickupMatchScope.contains(bp)) return "Rules not matched: Blocked pickup '$bp'"
            }
        }

        if (prefs.blockedAreasEnabled()) {
            val blockedDrops = parseActiveList(prefs.blockedAreas())
            if (dropMatchScope.isBlank()) {
                return "Rules not matched: Blocked Drop rule failed (drop address not found in card)"
            }
            for (bd in blockedDrops) {
                if (dropMatchScope.contains(bd)) return "Rules not matched: Blocked drop '$bd'"
            }
        }

        // PRIORITY 2: Strict Go-To Mode checked against Drop location only
        if (prefs.goToEnabled()) {
            val targets = parseActiveList(prefs.allowedDropAreas())
            if (targets.isEmpty()) return "Go-To ON but no Go-To location added"
            if (dropMatchScope.isBlank()) return "Rules not matched: Go-To rule failed (drop address not found in card)"
            if (targets.none { dropMatchScope.contains(it) }) {
                val label = dropLower.ifBlank { booking.dropPickup.replace("\n", " ") }
                return "Drop '$label' outside Go-To list"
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
            } catch (_: Throwable) { emptyList() }
        }
        return trimmed.split(",", "\n", ";").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
    }
}
