package com.example.app404

import android.view.accessibility.AccessibilityNodeInfo

data class ParsedBooking(
    val appName: String,
    val bookingType: String,
    val fare: Double?,
    val pickupKm: Double,
    val tripKm: Double,
    val dropPickup: String,
    val acceptButtonText: String?,
    val confidence: Float
)

class BookingParser {
    companion object {
        private val ALLOWED_PACKAGES = setOf(
            "com.rapido.rider", "com.rapido.captain",
            "com.ubercab.driver", "com.porter.driver"
        )
        private val ACCEPT_BUTTONS = listOf("accept", "confirm", "take ride", "accept ride", "confirm booking")
        private val IGNORE_BUTTONS = listOf("go online", "offline")
        private val NOISE_WORDS = setOf(
            "services", "go to", "auto boost", "online", "offline", "accept", "accept ride",
            "confirm", "decline", "skip", "dismiss", "rapido", "uber", "porter", "auto",
            "bike", "cab", "parcel", "cash", "online payment", "postpaid", "prepaid", "pickup", "drop"
        )
    }

    fun parseLines(packageName: String, lines: List<String>, explicitAcceptText: String? = null): ParsedBooking? {
        if ((packageName !in ALLOWED_PACKAGES && !packageName.contains("rapido", true) && !packageName.contains("uber", true) && !packageName.contains("porter", true)) || lines.isEmpty()) return null
        val displayText = lines.joinToString(" | ")
        val acceptText = explicitAcceptText ?: lines.firstOrNull { line ->
            val lower = line.trim().lowercase()
            lower.isNotEmpty() && IGNORE_BUTTONS.none { lower.contains(it) } &&
                ACCEPT_BUTTONS.any { lower == it || lower.startsWith("$it ") || lower.endsWith(" $it") }
        }
        val fare = extractFare(displayText)
        val distancesKm = extractAllDistancesKm(lines)
        val pickupKm = extractPickupKm(lines, distancesKm)
        val tripKm = extractTripKm(lines, distancesKm)

        if (acceptText == null || (fare == null && pickupKm == 0.0 && tripKm == 0.0)) {
            return null
        }
        val dropPickup = extractAddresses(lines)
        return ParsedBooking(
            appName = appDisplayName(packageName),
            bookingType = detectBookingType(displayText),
            fare = fare,
            pickupKm = pickupKm,
            tripKm = tripKm,
            dropPickup = dropPickup,
            acceptButtonText = acceptText,
            confidence = if (fare != null && (pickupKm > 0 || tripKm > 0)) 1.0f else 0.7f
        )
    }

    fun parse(root: AccessibilityNodeInfo?): ParsedBooking? {
        if (root == null) return null
        val packageName = root.packageName?.toString() ?: return null
        if ((packageName !in ALLOWED_PACKAGES && !packageName.contains("rapido", true) && !packageName.contains("uber", true) && !packageName.contains("porter", true))) return null

        val lines = mutableListOf<String>()
        collectLines(root, lines)
        if (lines.isEmpty()) return null

        val displayText = lines.joinToString(" | ")
        val acceptText = findAcceptText(root)
        val fare = extractFare(displayText)
        val distancesKm = extractAllDistancesKm(lines)
        val pickupKm = extractPickupKm(lines, distancesKm)
        val tripKm = extractTripKm(lines, distancesKm)

        if (acceptText == null || (fare == null && pickupKm == 0.0 && tripKm == 0.0)) {
            return null
        }

        val dropPickup = extractAddresses(lines)

        return ParsedBooking(
            appName = appDisplayName(packageName),
            bookingType = detectBookingType(displayText),
            fare = fare,
            pickupKm = pickupKm,
            tripKm = tripKm,
            dropPickup = dropPickup,
            acceptButtonText = acceptText,
            confidence = if (fare != null && (pickupKm > 0 || tripKm > 0)) 1.0f else 0.7f
        )
    }

    private fun collectLines(node: AccessibilityNodeInfo, out: MutableList<String>) {
        val own = node.text?.toString()?.trim()
        if (!own.isNullOrEmpty() && (out.isEmpty() || out.last() != own)) {
            out.add(own)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectLines(child, out)
        }
    }

    private fun findAcceptText(node: AccessibilityNodeInfo): String? {
        val own = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
        if (own.isNotEmpty()) {
            val lower = own.lowercase()
            if (IGNORE_BUTTONS.none { lower.contains(it) } &&
                ACCEPT_BUTTONS.any { lower == it || lower.startsWith("$it ") || lower.endsWith(" $it") }
            ) {
                return own
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findAcceptText(child)
            if (found != null) return found
        }
        return null
    }

    private fun appDisplayName(pkg: String): String = when {
        pkg.contains("rapido", ignoreCase = true) -> "Rapido"
        pkg.contains("uber", ignoreCase = true) -> "Uber"
        pkg.contains("porter", ignoreCase = true) -> "Porter"
        else -> pkg
    }

    private fun detectBookingType(text: String): String = when {
        text.contains("auto", ignoreCase = true) -> "Auto"
        text.contains("parcel", ignoreCase = true) || text.contains("delivery", ignoreCase = true) -> "Parcel"
        text.contains("xl", ignoreCase = true) -> "Cab XL"
        text.contains("premier", ignoreCase = true) || text.contains("premium", ignoreCase = true) -> "Cab Premium"
        text.contains("cab", ignoreCase = true) || text.contains("uberx", ignoreCase = true) || text.contains("ubergo", ignoreCase = true) -> "Cab"
        text.contains("bike", ignoreCase = true) || text.contains("moto", ignoreCase = true) -> "Bike"
        else -> "Auto"
    }

    private fun extractFare(text: String): Double? {
        val currencyRegex = Regex("""(?:₹|rs\.?|inr)\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)
        val match = currencyRegex.find(text)
        if (match != null) return match.groupValues[1].toDoubleOrNull()
        return null
    }

    private fun extractAllDistancesKm(lines: List<String>): List<Double> {
        val list = mutableListOf<Double>()
        val distRegex = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(km|kms|m|mtr|meters?)""", RegexOption.IGNORE_CASE)
        for (line in lines) {
            for (m in distRegex.findAll(line)) {
                val value = m.groupValues[1].toDoubleOrNull() ?: continue
                val unit = m.groupValues[2].lowercase()
                val km = if (unit == "m" || unit.startsWith("mtr") || unit.startsWith("meter")) value / 1000.0 else value
                if (km in 0.01..250.0) list.add(Math.round(km * 100.0) / 100.0)
            }
        }
        return list
    }

    private fun extractPickupKm(lines: List<String>, allKm: List<Double>): Double {
        val tagged = Regex("""(?:pickup|away|from)[^0-9]{0,14}([0-9]+(?:\.[0-9]+)?)\s*(km|m)""", RegexOption.IGNORE_CASE)
        for (line in lines) {
            val m = tagged.find(line) ?: continue
            val v = m.groupValues[1].toDoubleOrNull() ?: continue
            val u = m.groupValues[2].lowercase()
            return if (u == "m") Math.round((v / 1000.0) * 100.0) / 100.0 else v
        }
        return allKm.firstOrNull() ?: 0.0
    }

    private fun extractTripKm(lines: List<String>, allKm: List<Double>): Double {
        val tagged = Regex("""(?:trip|ride|drop|journey|distance)[^0-9]{0,14}([0-9]+(?:\.[0-9]+)?)\s*(km|m)""", RegexOption.IGNORE_CASE)
        for (line in lines) {
            val m = tagged.find(line) ?: continue
            val v = m.groupValues[1].toDoubleOrNull() ?: continue
            val u = m.groupValues[2].lowercase()
            return if (u == "m") Math.round((v / 1000.0) * 100.0) / 100.0 else v
        }
        return if (allKm.size >= 2) allKm[1] else 0.0
    }

    private fun extractAddresses(lines: List<String>): String {
        val clean = lines.map { it.trim() }.filter { line ->
            val lower = line.lowercase()
            line.length in 6..120 &&
                lower !in NOISE_WORDS &&
                !line.startsWith("₹") &&
                !line.matches(Regex("""^[0-9.\s]+(km|kms|m|min|mins|sec|secs|₹)$""", RegexOption.IGNORE_CASE)) &&
                !line.matches(Regex("""^\d{1,2}:\d{2}\s*(am|pm)?$""", RegexOption.IGNORE_CASE)) &&
                ACCEPT_BUTTONS.none { lower == it }
        }.distinct()

        return when {
            clean.size >= 2 -> "Pickup: ${clean[0]}\nDrop: ${clean[1]}"
            clean.size == 1 -> "Location: ${clean[0]}"
            else -> "Address not visible on card"
        }
    }
}
