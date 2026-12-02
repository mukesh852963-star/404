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
        private val ACCEPT_BUTTONS = listOf("accept", "confirm", "take ride", "book", "yes", "go")
    }

    fun parse(root: AccessibilityNodeInfo?): ParsedBooking? {
        if (root == null) return null
        val packageName = root.packageName?.toString() ?: return null
        val displayText = readText(root)
        if (displayText.isBlank()) return null

        val acceptText = findText(root) { text ->
            val lower = text.trim().lowercase()
            ACCEPT_BUTTONS.any { lower == it || lower.contains(it) }
        }

        val fare = extractFare(displayText)
        val pickupKm = extractPickupKm(displayText)
        val tripKm = extractTripKm(displayText)
        val dropPickup = extractDropPickup(displayText)

        return ParsedBooking(
            appName = appDisplayName(packageName),
            bookingType = detectBookingType(displayText),
            fare = fare,
            pickupKm = pickupKm,
            tripKm = tripKm,
            dropPickup = dropPickup,
            acceptButtonText = acceptText,
            confidence = if (fare != null && dropPickup.isNotBlank()) 1.0f else 0.4f
        )
    }

    private fun readText(node: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        collectText(node, sb)
        return sb.toString()
    }

    private fun collectText(node: AccessibilityNodeInfo, sb: StringBuilder) {
        val own = node.text?.toString()
        if (!own.isNullOrBlank()) {
            sb.append(own).append(' ')
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectText(child, sb)
        }
    }

    private fun findText(node: AccessibilityNodeInfo, predicate: (String) -> Boolean): String? {
        val own = node.text?.toString()
        if (!own.isNullOrBlank() && predicate(own)) return own
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findText(child, predicate)
            if (found != null) return found
        }
        return null
    }

    private fun appDisplayName(pkg: String): String = when {
        pkg.contains("rapido", ignoreCase = true) -> "Rapido"
        pkg.contains("uber", ignoreCase = true) -> "Uber"
        pkg.contains("ola", ignoreCase = true) -> "Ola"
        pkg.contains("porter", ignoreCase = true) -> "Porter"
        else -> pkg
    }

    private fun detectBookingType(text: String): String = when {
        text.contains("auto", ignoreCase = true) -> "Auto"
        text.contains("parcel", ignoreCase = true) -> "Parcel"
        text.contains("cab", ignoreCase = true) -> "Cab"
        else -> "Bike"
    }

    private fun extractFare(text: String): Double? {
        val regex = Regex("""(?:₹|rs\.?|inr)\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)
        val match = regex.find(text) ?: return null
        return match.groupValues[1].toDoubleOrNull()
    }

    private fun extractPickupKm(text: String): Double {
        val regex = Regex("""(?:pickup|away|from)[^0-9]{0,12}([0-9]+(?:\.[0-9]+)?)\s*km""", RegexOption.IGNORE_CASE)
        val match = regex.find(text) ?: return 0.0
        return match.groupValues[1].toDoubleOrNull() ?: 0.0
    }

    private fun extractTripKm(text: String): Double {
        val regex = Regex("""(?:trip|ride|journey|distance|drop)[^0-9]{0,12}([0-9]+(?:\.[0-9]+)?)\s*km""", RegexOption.IGNORE_CASE)
        val match = regex.find(text) ?: return 0.0
        return match.groupValues[1].toDoubleOrNull() ?: 0.0
    }

    private fun extractDropPickup(text: String): String {
        val pickupIdx = text.indexOf("Pickup", ignoreCase = true)
        val dropIdx = text.indexOf("Drop", ignoreCase = true)
        return when {
            pickupIdx >= 0 && dropIdx > pickupIdx -> text.substring(pickupIdx, dropIdx).trim()
            pickupIdx >= 0 -> text.substring(pickupIdx).trim()
            dropIdx >= 0 -> text.substring(dropIdx).trim()
            else -> text.take(120).trim()
        }
    }
}
