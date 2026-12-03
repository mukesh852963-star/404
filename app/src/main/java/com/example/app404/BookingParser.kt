package com.example.app404

import android.view.accessibility.AccessibilityNodeInfo

data class ParsedBooking(
    val appName: String,
    val bookingType: String,
    val fare: Double?,
    val extraTip: Double = 0.0,
    val isMultiStop: Boolean = false,
    val pickupKm: Double,
    val tripKm: Double,
    val dropPickup: String,
    val pickupText: String = "",
    val dropText: String = "",
    val acceptButtonText: String?,
    val confidence: Float
)

class BookingParser {
    companion object {
        private val UBER_ACCEPT = listOf("match", "accept", "accept ride", "confirm")
        private val RAPIDO_ACCEPT = listOf("accept", "accept ride", "confirm", "take ride")
        private val OLA_ACCEPT = listOf("accept", "accept ride", "confirm", "confirm booking", "accept booking")
        private val IGNORE_BUTTONS = listOf("go online", "offline", "on duty", "off duty")
    }

    fun parseLines(packageName: String, lines: List<String>, explicitAcceptText: String? = null): ParsedBooking? {
        if (lines.isEmpty()) return null
        val pkg = packageName.lowercase()
        if (pkg == "com.example.app404") return null
        val targets = when {
            pkg.contains("uber") -> UBER_ACCEPT
            pkg.contains("rapido") -> RAPIDO_ACCEPT
            pkg.contains("ola") -> OLA_ACCEPT
            else -> return null
        }
        val acceptText = explicitAcceptText ?: lines.firstOrNull { line ->
            val lower = line.trim().lowercase()
            lower.isNotEmpty() && IGNORE_BUTTONS.none { lower.contains(it) } &&
                targets.any { lower == it || lower.startsWith("$it ") || lower.endsWith(" $it") }
        } ?: return null

        val joined = lines.joinToString(" | ")
        val fare = extractFare(joined)
        val allKm = extractAllDistancesKm(lines)
        val pickupKm = allKm.getOrElse(0) { 0.0 }
        val tripKm = allKm.getOrElse(1) { 0.0 }
        if (fare == null && pickupKm == 0.0 && tripKm == 0.0) return null

        val addrs = lines.map { it.trim() }.filter { line ->
            line.length in 6..120 && !line.startsWith("₹") &&
                !line.matches(Regex("""^[0-9.\s]+(km|kms|m|min|mins)$""", RegexOption.IGNORE_CASE))
        }.distinct()

        return ParsedBooking(
            appName = when {
                pkg.contains("uber") -> "Uber"
                pkg.contains("rapido") -> "Rapido"
                pkg.contains("ola") -> "Ola"
                else -> packageName
            },
            bookingType = detectBookingType(joined),
            fare = fare,
            pickupKm = pickupKm,
            tripKm = tripKm,
            dropPickup = when {
                addrs.size >= 2 -> "Pickup: ${addrs[0]}\nDrop: ${addrs[1]}"
                addrs.size == 1 -> "Location: ${addrs[0]}"
                else -> "Ride Card"
            },
            acceptButtonText = acceptText,
            confidence = 1.0f
        )
    }

    fun parse(root: AccessibilityNodeInfo?): ParsedBooking? {
        if (root == null) return null
        val pkg = root.packageName?.toString()?.lowercase() ?: return null
        if (pkg == "com.example.app404") return null

        val lines = mutableListOf<String>()
        collectLines(root, lines)
        if (lines.isEmpty()) return null

        return when {
            pkg.contains("uber") -> parseUber(root, lines)
            pkg.contains("rapido") -> parseRapido(root, lines)
            pkg.contains("ola") -> parseOla(root, lines)
            else -> null
        }
    }

    // 1. Dedicated Uber Parser (foreground + minimized popup bottom-sheet)
    private fun parseUber(root: AccessibilityNodeInfo, lines: List<String>): ParsedBooking? {
        val acceptText = findButtonText(root, UBER_ACCEPT) ?: return null
        val joined = lines.joinToString(" | ")
        val fare = extractFare(joined)

        val bracketKm = mutableListOf<Double>()
        val uberDistRegex = Regex("""\(\s*([0-9]+(?:\.[0-9]+)?)\s*(km|m)\s*\)""", RegexOption.IGNORE_CASE)
        for (line in lines) {
            for (m in uberDistRegex.findAll(line)) {
                val v = m.groupValues[1].toDoubleOrNull() ?: continue
                val u = m.groupValues[2].lowercase()
                val km = if (u == "m") Math.round((v / 1000.0) * 100.0) / 100.0 else v
                if (km in 0.01..250.0) bracketKm.add(km)
            }
        }
        val allKm = if (bracketKm.isNotEmpty()) bracketKm else extractAllDistancesKm(lines)
        val pickupKm = allKm.getOrElse(0) { 0.0 }
        val tripKm = allKm.getOrElse(1) { 0.0 }
        if (fare == null && pickupKm == 0.0 && tripKm == 0.0) return null

        val uberNoise = setOf("auto", "uberx", "ubergo", "premier", "moto", "cash payment", "online payment", "match", "accept", "accept ride")
        val addrs = lines.map { it.trim() }.filter { line ->
            val l = line.lowercase()
            line.length in 6..120 &&
                l !in uberNoise &&
                !line.startsWith("₹") &&
                !line.startsWith("★") &&
                !line.matches(Regex("""^\d+\s*mins?\s*\(.*\)$""", RegexOption.IGNORE_CASE))
        }.distinct()

        val addrText = when {
            addrs.size >= 2 -> "Pickup: ${addrs[0]}\nDrop: ${addrs[1]}"
            addrs.size == 1 -> "Location: ${addrs[0]}"
            else -> "Uber Ride Card"
        }

        return ParsedBooking(
            appName = "Uber",
            bookingType = detectBookingType(joined),
            fare = fare,
            pickupKm = pickupKm,
            tripKm = tripKm,
            dropPickup = addrText,
            acceptButtonText = acceptText,
            confidence = 1.0f
        )
    }

    // 2. Dedicated Rapido Parser (foreground + minimized floating overlay card)
    private fun parseRapido(root: AccessibilityNodeInfo, lines: List<String>): ParsedBooking? {
        val acceptText = findButtonText(root, RAPIDO_ACCEPT) ?: return null
        val joined = lines.joinToString(" | ")
        val fare = extractFare(joined)
        val allKm = extractAllDistancesKm(lines)
        val pickupKm = allKm.getOrElse(0) { 0.0 }
        val tripKm = allKm.getOrElse(1) { 0.0 }
        if (fare == null && pickupKm == 0.0 && tripKm == 0.0) return null

        val rapidoNoise = setOf("services", "go to", "auto boost", "online", "offline", "accept", "accept ride", "auto", "bike", "cab", "parcel", "cash", "postpaid")
        val addrs = lines.map { it.trim() }.filter { line ->
            val l = line.lowercase()
            line.length in 6..120 &&
                l !in rapidoNoise &&
                !line.startsWith("₹") &&
                !line.matches(Regex("""^[0-9.\s]+(km|kms|m|min|mins)$""", RegexOption.IGNORE_CASE))
        }.distinct()

        val addrText = when {
            addrs.size >= 2 -> "Pickup: ${addrs[0]}\nDrop: ${addrs[1]}"
            addrs.size == 1 -> "Location: ${addrs[0]}"
            else -> "Rapido Ride Card"
        }

        return ParsedBooking(
            appName = "Rapido",
            bookingType = detectBookingType(joined),
            fare = fare,
            pickupKm = pickupKm,
            tripKm = tripKm,
            dropPickup = addrText,
            acceptButtonText = acceptText,
            confidence = 1.0f
        )
    }

    // 3. Dedicated Ola Driver Parser (foreground + minimized popup card)
    private fun parseOla(root: AccessibilityNodeInfo, lines: List<String>): ParsedBooking? {
        val acceptText = findButtonText(root, OLA_ACCEPT) ?: return null
        val joined = lines.joinToString(" | ")
        val fare = extractFare(joined)
        val allKm = extractAllDistancesKm(lines)
        val pickupKm = allKm.getOrElse(0) { 0.0 }
        val tripKm = allKm.getOrElse(1) { 0.0 }
        if (fare == null && pickupKm == 0.0 && tripKm == 0.0) return null

        val olaNoise = setOf("ola", "auto", "mini", "prime", "bike", "cash", "ola money", "accept", "accept ride", "confirm", "on duty", "off duty")
        val addrs = lines.map { it.trim() }.filter { line ->
            val l = line.lowercase()
            line.length in 6..120 &&
                l !in olaNoise &&
                !line.startsWith("₹") &&
                !line.matches(Regex("""^[0-9.\s]+(km|kms|m|min|mins)$""", RegexOption.IGNORE_CASE))
        }.distinct()

        val addrText = when {
            addrs.size >= 2 -> "Pickup: ${addrs[0]}\nDrop: ${addrs[1]}"
            addrs.size == 1 -> "Location: ${addrs[0]}"
            else -> "Ola Ride Card"
        }

        return ParsedBooking(
            appName = "Ola",
            bookingType = detectBookingType(joined),
            fare = fare,
            pickupKm = pickupKm,
            tripKm = tripKm,
            dropPickup = addrText,
            acceptButtonText = acceptText,
            confidence = 1.0f
        )
    }

    private fun collectLines(node: AccessibilityNodeInfo, out: MutableList<String>) {
        val own = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
        if (own.isNotEmpty() && (out.isEmpty() || out.last() != own)) {
            out.add(own)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectLines(child, out)
        }
    }

    private fun findButtonText(node: AccessibilityNodeInfo, targets: List<String>): String? {
        val own = (node.text?.toString() ?: node.contentDescription?.toString() ?: "").trim()
        if (own.isNotEmpty()) {
            val lower = own.lowercase()
            if (IGNORE_BUTTONS.none { lower.contains(it) } &&
                targets.any { lower == it || lower.startsWith("$it ") || lower.endsWith(" $it") }
            ) {
                return own
            }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findButtonText(child, targets)
            if (found != null) return found
        }
        return null
    }

    private fun detectBookingType(text: String): String = when {
        text.contains("auto", ignoreCase = true) -> "Auto"
        text.contains("parcel", ignoreCase = true) || text.contains("delivery", ignoreCase = true) -> "Parcel"
        text.contains("xl", ignoreCase = true) -> "Cab XL"
        text.contains("premier", ignoreCase = true) || text.contains("premium", ignoreCase = true) || text.contains("prime", ignoreCase = true) -> "Cab Premium"
        text.contains("cab", ignoreCase = true) || text.contains("uberx", ignoreCase = true) || text.contains("ubergo", ignoreCase = true) || text.contains("mini", ignoreCase = true) -> "Cab"
        text.contains("bike", ignoreCase = true) || text.contains("moto", ignoreCase = true) -> "Bike"
        else -> "Auto"
    }

    private fun extractFare(text: String): Double? {
        val currencyRegex = Regex("""(?:₹|rs\.?|inr)\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)
        val match = currencyRegex.find(text)
        return match?.groupValues?.get(1)?.toDoubleOrNull()
    }

    private fun extractAllDistancesKm(lines: List<String>): List<Double> {
        val list = mutableListOf<Double>()
        val distRegex = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(km|kms|m|mtr|meters?)\b""", RegexOption.IGNORE_CASE)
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
}
