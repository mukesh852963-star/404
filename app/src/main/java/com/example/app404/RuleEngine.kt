package com.example.app404
class RuleEngine(private val prefs: RulesPrefs) {
    fun evaluate(b: ParsedBooking): String? {
        val raw = (b.bookingType + " " + b.dropPickup).lowercase()
        val type = b.bookingType.lowercase()
        // Vehicle type restrictions removed: Auto & Bike rides evaluate directly on distance, fare & rate rules
        if (!prefs.allowBoost() && (raw.contains("boost") || raw.contains("saver"))) return "Declined: Boost/Saver disabled"

        if (b.pickupKm > prefs.pickupDistanceMax()) return "Declined: Pickup ${b.pickupKm}km > ${prefs.pickupDistanceMax()}km"
        if (b.tripKm < prefs.tripDistanceMin() || b.tripKm > prefs.tripDistanceMax()) return "Declined: Distance ${b.tripKm}km out of range"

        if (prefs.kamaiFilterEnabled() && b.fare != null) {
            if (prefs.minFare() > 0 && b.fare < prefs.minFare()) return "Declined: Fare ₹${b.fare} < ₹${prefs.minFare()}"
            if (prefs.maxFare() > 0 && b.fare > prefs.maxFare()) return "Declined: Fare ₹${b.fare} > ₹${prefs.maxFare()}"
        }

        if (prefs.rateFilterEnabled() && b.tripKm > 0) {
            val minRate = prefs.minPerKm()
            val eff = b.fare ?: when {
                raw.contains("rapido") && prefs.rapidoRate() > 0 -> prefs.rapidoRate() * b.tripKm
                raw.contains("uber") && prefs.uberRate() > 0 -> prefs.uberRate() * b.tripKm
                raw.contains("porter") && prefs.porterRate() > 0 -> prefs.porterRate() * b.tripKm
                else -> null
            }
            if (eff != null && minRate > 0 && (eff / b.tripKm) < minRate) return "Declined: Rate below ₹$minRate/km"
        }

        if (prefs.extraTipEnabled() && prefs.minExtra() > 0) {
            val plusIdx = (b.bookingType + " " + b.dropPickup).indexOf('+')
            val tip = if (plusIdx >= 0) {
                (b.bookingType + " " + b.dropPickup).substring(plusIdx + 1).trim().trimStart('₹', ' ')
                    .takeWhile { it.isDigit() || it == '.' }.toDoubleOrNull() ?: 0.0
            } else 0.0
            if (tip < prefs.minExtra()) return "Declined: Extra ₹$tip < ₹${prefs.minExtra()}"
        }

        if (prefs.blockedAreasEnabled() && prefs.isBlockedArea(b.dropPickup)) return "Declined: Blocked area"

        if (prefs.goToEnabled() && prefs.goToAreas().isNotBlank()) {
            val ov = prefs.goToOverrideKm()
            if (!(ov > 0 && b.tripKm >= ov)) {
                val loc = b.dropPickup.lowercase()
                val targets = prefs.goToAreas().split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
                if (targets.isNotEmpty() && targets.none { loc.contains(it) }) return "Declined: Not Go To area"
            }
        }
        return null
    }
}
