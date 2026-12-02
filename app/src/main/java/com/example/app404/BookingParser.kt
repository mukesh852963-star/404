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

    fun parse(window: AccessibilityNodeInfo): ParsedBooking? {
        val appName = window.appId ?: return null
        val packageName = window.appId ?: ""
        val root = window.root
        if (root == null) return null

        val displayText = rootText(root)
        val acceptText = findText(root, ACCEPT_BUTTONS)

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
            confidence = if (fare != null && dropPickup.isNotBlank()) 1.0f else 0.5f
        )
    }

    private fun rootText(node: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        collectText(node, sb)
        return sb.toString()
    }

    private fun collectText(node: AccessibilityNodeInfo, sb: StringBuilder) {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectText(child, sb)
            for (j in 0 until child.eventCount) {
                sb.append(child.getText(j)?.toStringOrNull ?: "").append(' ')
            }
        }
    }

    private fun findText(node: AccessibilityNodeInfo, predicate: (String) -> Boolean): String? {
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val text = child.text?.toString()
            if (text != null && predicate(text)) return text
            val found = findText(child, predicate)
            if (found != null) return found
        }
        return null
    }

    private fun extractFare(text: String): Double? {
        val regex = Regex("(?:₹|INR|Rs\\.?)\\s?([0-9]{1,3}(?:[0-9]{3})*(?:\\.[0-9]{1,2})?)")
        val match = regex.find(text) ?: return null
        return match.groupValues[1].toDoubleOrNull()
    }

    private fun extractPickupKm(text: String): Double {
        val regex = Regex("(?i)(?:pickup|from)\\s*[:]?\\s*(\\d+(?:\\.\\d+)?)")
        val match = regex.find(text)
        return match?.groupValues[1]?.toDoubleOrNull() ?: 0.0
    }

    private fun extractTripKm(text: String): Double {
        val regex = Regex("(?i)(?:trip|ride|journey|distance)\\s*[:]?\\s*(\\d+(?:\\.\\d+)?)")
        val match = regex.find(text)
        return match?.groupValues[1]?.toDoubleOrNull() ?: 0.0
    }

    private fun extractDropPickup(text: String): String {
        val pickupIdx = text.indexOf("Pickup")
        val dropIdx = text.indexOf("Drop")
        return when {
            pickupIdx >= 0 && dropIdx >= 0 -> text.substring(pickupIdx, dropIdx).trim()
            pickupIdx >= 0 -> text.substring(pickupIdx).trim()
            dropIdx >= 0 -> text.substring(dropIdx).trim()
            else -> text.trim()
        }
    }

    private fun detectBookingType(text: String): String {
        return when {
            text.contains("bike", ignoreCase = true) -> "Bike"
            text.contains("auto", ignoreCase = true) -> "Auto"
            text.contains("parcel", ignoreCase = true) -> "Parcel"
            text.contains("cab", ignoreCase = true) -> "Cab"
            else -> "Bike"
        }
    }

    private fun appDisplayName(packageName: String): String = when {
        packageName.contains("rapido", ignoreCase = true) -> "Rapido"
        packageName.contains("ubercab", ignoreCase = true) -> "Uber"
        packageName.contains("porter", ignoreCase = true) -> "Porter"
        else -> packageName
    }

    companion object {
        val ACCEPT_BUTTONS = Regex("(?i)(accept|approve|yes|confirm|confirm booking|cab confirm)")
    }
}
