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
        val isMultiStop = booking.isMultiStop || Regex("""\b(multi[-\s]?stop|extra\s*stop|\d+\s*stops?)\b""").containsMatchIn(fullCardLower)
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

        // 4. Travel Distance
        if (booking.tripKm > 0.0) {
            if (booking.tripKm < prefs.minTripKm()) return "Trip ${fmt(booking.tripKm)}km < Min ${fmt(prefs.minTripKm())}km"
            if (booking.tripKm > prefs.maxTripKm()) return "Trip ${fmt(booking.tripKm)}km > Max ${fmt(prefs.maxTripKm())}km"
        }

        // 5. Pickup Distance
        if (prefs.pickupActive() && booking.pickupKm > 0.0 && booking.pickupKm > prefs.maxPickupKm()) {
            return "Pickup ${fmt(booking.pickupKm)}km > Max ${fmt(prefs.maxPickupKm())}km"
        }

        // 6. Total Earning Filter
        val fare = booking.fare
        if (prefs.earningFilterEnabled() && fare != null && fare > 0.0) {
            if (fare < prefs.minFare()) return "Total Fare ₹${fmt(fare)} < Min ₹${fmt(prefs.minFare())}"
            if (fare > prefs.maxFare()) return "Total Fare ₹${fmt(fare)} > Max ₹${fmt(prefs.maxFare())}"
        }

        // 7. Per-Km Rate Check (₹8/km floor)
        if (prefs.perKmEnabled() && fare != null && fare > 0.0 && booking.tripKm > 0.0) {
            val minRate = prefs.minPerKmRate().coerceAtLeast(8.0f)
            val rate = fare / booking.tripKm
            if (rate < minRate) return "Rate ₹${fmt(rate)}/km < ₹${fmt(minRate)}/km"
        }

        // PRIORITY 1: Strict separate Pickup Block vs Drop Block checks
        val rawPickupField = booking.pickupText.ifBlank {
            booking.dropPickup.lines().firstOrNull { line ->
                val l = line.trim().lowercase()
                l.startsWith("pickup:") || l.startsWith("pickup ") || l.startsWith("from:") || l.startsWith("from ")
            }?.substringAfter(":")?.trim().orEmpty()
        }.lowercase()

        val rawDropField = booking.dropText.ifBlank {
            booking.dropPickup.lines().firstOrNull { line ->
                val l = line.trim().lowercase()
                l.startsWith("drop:") || l.startsWith("drop ") || l.startsWith("to:") || l.startsWith("to ")
            }?.substringAfter(":")?.trim().orEmpty()
        }.lowercase()

        val pickupMatchScope = rawPickupField.ifBlank { pickupLower }
        val dropMatchScope = rawDropField.ifBlank { dropLower }

        if (prefs.blockedPickupEnabled() && pickupMatchScope.isNotEmpty()) {
            val blockedPickups = parseActiveList(prefs.allowedPickupAreas())
            for (bp in blockedPickups) {
                if (normArea(pickupMatchScope).contains(normArea(bp))) return "Blocked pickup matched: $bp"
            }
        }

        if (prefs.blockedAreasEnabled() && dropMatchScope.isNotEmpty()) {
            val blockedDrops = parseActiveList(prefs.blockedAreas())
            for (bd in blockedDrops) {
                if (normArea(dropMatchScope).contains(normArea(bd))) return "Blocked drop matched: $bd"
            }
        }

        // PRIORITY 2: Strict Go-To Mode checked against Drop location only
        if (prefs.goToEnabled()) {
            val targets = parseActiveList(prefs.allowedDropAreas())
            if (targets.isEmpty()) return "Go-To ON but no Go-To location added"
            if (dropMatchScope.isBlank()) return "Go-To ON but Drop address not readable"
            val nd = normArea(dropMatchScope)
                if (targets.none { nd.contains(normArea(it)) }) {
                val label = dropLower.ifBlank { booking.dropPickup.replace("\n", " ") }
                return "Drop '$label' outside Go-To list"
            }
        }

        return null
    }

    private fun normArea(s: String): String =
        s.lowercase(Locale.US).replace(Regex("""[^a-z0-9\s]"""), " ").replace(Regex("""\s+"""), " ").trim()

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
