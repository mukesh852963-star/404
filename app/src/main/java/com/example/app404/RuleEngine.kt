package com.example.app404

class RuleEngine(private val prefs: RulesPrefs) {

    fun evaluate(b: BookingParser.ParsedBooking): String? {
        val allowedTypes = setOf("Bike", "Auto", "Parcel", "Cab")
        if (!allowedTypes.contains(b.bookingType)) {
            return "Declined: Wrong vehicle type"
        }
        if (b.pickupKm > prefs.pickupDistanceMax()) {
            return "Declined: Pickup ${b.pickupKm}km > max ${prefs.pickupDistanceMax()}km"
        }
        if (b.tripKm < prefs.tripDistanceMin() || b.tripKm > prefs.tripDistanceMax()) {
            return "Declined: Distance out of range"
        }
        if (b.fare != null && b.fare < prefs.minFare()) {
            return "Declined: Low fare"
        }
        if (prefs.blockedAreas().isNotEmpty() && prefs.isBlockedArea(b.dropPickup)) {
            return "Declined: Blocked area matched"
        }
        return null
    }
}
