package com.example.app404
class RuleEngine(private val prefs: RulesPrefs) {
    fun evaluate(b: ParsedBooking): String? {
        val raw = (b.bookingType + " " + b.dropPickup).lowercase()
        val type = b.bookingType.lowercase()
        val isBike = type.contains("bike") || type.contains("moto")
        val isAuto = type.contains("auto")
        val isParcel = type.contains("parcel") || type.contains("porter") || type.contains("delivery")
        val isCab = type.contains("cab") || type.contains("go") || type.contains("sedan") || type.contains("xl") || type.contains("premier")

        if (isBike && !prefs.allowBike()) return "Declined: Bike disabled"
        if (isAuto && !prefs.allowAuto()) return "Declined: Auto disabled"
        if (isParcel && !prefs.allowParcel()) return "Declined: Parcel disabled"
        if (isCab && !prefs.allowCab()) return "Declined: Cab disabled"
        if (!isBike && !isAuto && !isParcel && !isCab && !prefs.allowBinaLabel()) return "Declined: Bina label disabled"
        if (!prefs.allowBoost() && (raw.contains("boost") || raw.contains("saver"))) return "Declined: Boost/Saver disabled"

        if (isCab) {
            if (!prefs.allowCabXl() && raw.contains("xl")) return "Declined: Cab XL disabled"
            if (!prefs.allowCabIntercity() && raw.contains("intercity")) return "Declined: Intercity disabled"
            if (!prefs.allowCabPremium() && (raw.contains("premium") || raw.contains("premier"))) return "Declined: Premium disabled"
            if (!prefs.allowCabEconomy() && raw.contains("economy")) return "Declined: Economy disabled"
            if (!prefs.allowCabPriority() && raw.contains("priority")) return "Declined: Priority disabled"
            if (!prefs.allowCabNonAc() && raw.contains("non ac")) return "Declined: Non AC disabled"
        }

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
