package com.example.app404

class RuleEngine(private val prefs: RulesPrefs) {

    fun evaluate(booking: ParsedBooking): String? {
        val rawLower = "${booking.bookingType} ${booking.dropPickup}".lowercase()

        // 1. Booking Type Checks (Post Server, Unlabeled, Extra Trip)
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

        // 2. Travel Distance (Min & Max Km) + Fixed Min Km Base
        val minKm = maxOf(prefs.minTripKm(), prefs.fixedMinKm())
        val maxKm = prefs.maxTripKm()
        if (booking.tripKm > 0.0) {
            if (booking.tripKm < minKm) return "Trip ${booking.tripKm}km < Min ${minKm}km"
            if (booking.tripKm > maxKm) return "Trip ${booking.tripKm}km > Max ${maxKm}km"
        }

        // 3. Active Pickup Distance Check
        if (prefs.pickupActive() && booking.pickupKm > 0.0 && booking.pickupKm > prefs.maxPickupKm()) {
            return "Pickup ${booking.pickupKm}km > Max ${String.format(java.util.Locale.US, "%.1f", prefs.maxPickupKm())}km"
        }

        // 4. Earning Filter (Min & Max Fare only)
        val fare = booking.fare
        if (prefs.earningFilterEnabled() && fare != null) {
            if (fare < prefs.minFare()) return "Fare ₹$fare < Min ₹${prefs.minFare()}"
            if (fare > prefs.maxFare()) return "Fare ₹$fare > Max ₹${prefs.maxFare()}"
        }

        // 5. Per-Km Rate Check (Per-Hour removed)
        val minRate = prefs.minPerKmRate()
        if (minRate > 0f && fare != null && booking.tripKm > 0.0) {
            val rate = fare / booking.tripKm
            if (rate < minRate) return "Rate ₹${String.format("%.1f", rate)}/km < ₹$minRate/km"
        }

        // 6. Blocked Areas Check (Always active)
        val addrLower = booking.dropPickup.lowercase()
        val blocked = parseList(prefs.blockedAreas())
        for (b in blocked) {
            if (addrLower.contains(b)) return "Blocked area: $b"
        }

        // 7. Allowed Pickup Areas Check
        val allowedPickups = parseList(prefs.allowedPickupAreas())
        if (allowedPickups.isNotEmpty() && allowedPickups.none { addrLower.contains(it) }) {
            return "Pickup outside allowed areas"
        }

        // 8. Go-To Mode & Multiple Routes Check
        if (prefs.goToEnabled()) {
            val targets = parseList(prefs.allowedDropAreas()) + parseList(prefs.multipleRoutes())
            if (targets.isNotEmpty() && targets.none { addrLower.contains(it) }) {
                return "Not matching Go-To / Multiple Routes"
            }
        }

        return null
    }

    private fun parseList(raw: String): List<String> =
        raw.split(",", "\n", ";")
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
}
