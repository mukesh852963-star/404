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

        // 4. Travel Distance (strict: non-positive tripKm cannot bypass)
        if (booking.tripKm <= 0.0 && (prefs.minTripKm() > 0f || prefs.perKmEnabled())) {
            return "Decline [Trip Distance]: Rule minTrip=${fmt(prefs.minTripKm())}km / rateON=${prefs.perKmEnabled()} | Card trip=${fmt(booking.tripKm)}km"
        }
        if (booking.tripKm > 0.0) {
            if (booking.tripKm < prefs.minTripKm()) return "Decline [Trip Distance]: Rule minTrip=${fmt(prefs.minTripKm())}km | Card trip=${fmt(booking.tripKm)}km"
            if (booking.tripKm > prefs.maxTripKm()) return "Decline [Trip Distance]: Rule maxTrip=${fmt(prefs.maxTripKm())}km | Card trip=${fmt(booking.tripKm)}km"
        }

        // 5. Pickup Distance
        if (prefs.pickupActive()) {
            if (booking.pickupKm < 0.0) return "Decline [Pickup Distance]: Rule maxPickup=${fmt(prefs.maxPickupKm())}km | Card pickup=${fmt(booking.pickupKm)}km"
            if (booking.pickupKm > prefs.maxPickupKm()) return "Decline [Pickup Distance]: Rule maxPickup=${fmt(prefs.maxPickupKm())}km | Card pickup=${fmt(booking.pickupKm)}km"
        }

        // 6. Total Earning Filter
        val fare = booking.fare
        if (prefs.earningFilterEnabled()) {
            if (fare == null || fare <= 0.0) return "Decline [Earning]: Rule minFare=₹${fmt(prefs.minFare())}-₹${fmt(prefs.maxFare())} | Card fare=₹${fmt(fare ?: 0.0)}"
            if (fare < prefs.minFare()) return "Decline [Earning]: Rule minFare=₹${fmt(prefs.minFare())} | Card fare=₹${fmt(fare)}"
            if (fare > prefs.maxFare()) return "Decline [Earning]: Rule maxFare=₹${fmt(prefs.maxFare())} | Card fare=₹${fmt(fare)}"
        }

        // 7. Per-Km Rate Check (strict: ₹8/km floor)
        if (prefs.perKmEnabled()) {
            if (fare == null || fare <= 0.0 || booking.tripKm <= 0.0) {
                return "Decline [Rate/km]: Rule minRate=₹${fmt(prefs.minPerKmRate().coerceAtLeast(8.0f))}/km | Card fare=₹${fmt(fare ?: 0.0)}, trip=${fmt(booking.tripKm)}km"
            }
            val minRate = prefs.minPerKmRate().coerceAtLeast(8.0f)
            val rate = fare / booking.tripKm
            if (rate < minRate) return "Decline [Rate/km]: Rule minRate=₹${fmt(minRate)}/km | Card rate=₹${fmt(rate)}/km"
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

        val dpLines = booking.dropPickup.lines().map { it.trim() }.filter { it.isNotBlank() }
        val linePickupFallback = if (dpLines.size >= 2) dpLines.first() else ""
        val lineDropFallback = if (dpLines.size >= 2) dpLines.last() else ""

        val pickupMatchScope = listOf(booking.pickupText, labeledPickup, pickupLower, linePickupFallback)
            .firstOrNull { it.isNotBlank() }?.trim()?.lowercase().orEmpty()

        val pickupTokens = listOf(booking.pickupText, labeledPickup, pickupLower, linePickupFallback, pickupMatchScope)
            .map { it.trim().lowercase() }
            .filter { it.length >= 4 }

        val cardDropFallback = booking.fullCardText.lines()
            .map { it.trim() }
            .filter { line ->
                if (line.length < 6) return@filter false
                val l = line.lowercase()
                !l.startsWith("accept") &&
                    !l.startsWith("reject") &&
                    !l.startsWith("decline") &&
                    !l.startsWith("₹") &&
                    !l.matches(Regex("""^[0-9.\s]+(km|kms|m|min|mins)$""", RegexOption.IGNORE_CASE)) &&
                    l != "auto" && l != "auto boost" && l != "bike" && l != "cab" && l != "parcel"
            }
            .lastOrNull { line ->
                val l = line.lowercase()
                pickupTokens.none { tok -> l == tok || l.contains(tok) || tok.contains(l) }
            }
            .orEmpty()

        val dropMatchScope = listOf(booking.dropText, labeledDrop, dropLower, lineDropFallback, cardDropFallback)
            .firstOrNull { it.isNotBlank() }?.trim()?.lowercase().orEmpty()

        if (prefs.blockedPickupEnabled()) {
            val blockedPickups = parseActiveList(prefs.allowedPickupAreas())
            if (pickupMatchScope.isBlank()) {
                return "Decline [Blocked Pickup]: Card pickup text unavailable"
            }
            for (bp in blockedPickups) {
                if (pickupMatchScope.contains(bp.lowercase())) return "Decline [Blocked Pickup]: Matched '$bp'"
            }
        }

        if (prefs.blockedAreasEnabled()) {
            val blockedDrops = parseActiveList(prefs.blockedAreas())
            if (dropMatchScope.isBlank()) {
                return "Decline [Blocked Drop]: Card drop text unavailable"
            }
            for (bd in blockedDrops) {
                if (dropMatchScope.contains(bd.lowercase())) return "Decline [Blocked Drop]: Matched '$bd'"
            }
        }

        // PRIORITY 2: Strict Go-To Mode checked against Drop location only
        if (prefs.goToEnabled()) {
            val targets = parseActiveList(prefs.allowedDropAreas())
            if (targets.isEmpty()) return "Decline [Go-To]: Rule targets=empty | Go-To ON without location"
            if (dropMatchScope.isBlank()) return "Decline [Go-To]: Card drop text unavailable"
            if (targets.none { dropMatchScope.contains(it.lowercase()) }) {
                val label = dropMatchScope.ifBlank { booking.dropText.replace("\n", " ") }
                return "Decline [Go-To]: Rule targets=${targets.joinToString("/")} | Card drop '$label'"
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
