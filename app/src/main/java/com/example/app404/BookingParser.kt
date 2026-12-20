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
    val fullCardText: String = "",
    val acceptButtonText: String?,
    val confidence: Float
)

private fun isCardUiNoiseLine(s: String): Boolean {
    val t = s.trim().lowercase()
    if (t.isEmpty()) return true
    if (t in setOf("accept", "reject", "auto", "auto boost", "go online", "offline", "on duty", "off duty")) return true
    return Regex("""^(see\s+\d+\s+more\s+orders?|\d+\s+orders?|home|orders|go\s*to|services?)$""").matches(t)
}

class BookingParser {
    companion object {
        private val UBER_ACCEPT = listOf("match", "accept", "accept ride", "confirm")
        private val RAPIDO_ACCEPT = listOf("accept", "accept ride", "confirm", "take ride")
        private val OLA_ACCEPT = listOf("accept", "accept ride", "confirm", "confirm booking", "accept booking")
        private val IGNORE_BUTTONS = listOf("go online", "offline", "on duty", "off duty")
        private val DEC_FARE_REGEX: Regex = Regex("""₹\s*([0-9]+(?:\.[0-9]{1,2})?)""")
        private val KM_MIN_LINE_REGEX: Regex = Regex("""^[0-9.\s]+(km|kms|m|min|mins)$""", RegexOption.IGNORE_CASE)
        private val DIST_REGEX: Regex = Regex("""([0-9]+(?:\.[0-9]+)?)\s*(km|kms|m|mtr|meters?)\b""", RegexOption.IGNORE_CASE)
        private val CURRENCY_REGEX: Regex = Regex("""(?:₹|rs\.?|inr)\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)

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
        val fullCard = lines.joinToString("\n")
        var (totalFare, extraAmt) = extractFareBreakdown(lines)
        if (totalFare == null) {
            val decFareRegex = DEC_FARE_REGEX
            for (l in lines) {
                val m = decFareRegex.find(l)
                if (m != null) {
                    totalFare = m.groupValues[1].toDoubleOrNull()
                    if (totalFare != null) break
                }
            }
        }
        val allKm = extractAllDistancesKm(lines)
        val (pickupKm, tripKm) = resolvePickupAndTripKm(lines, allKm)
        if (totalFare == null && pickupKm == 0.0 && tripKm == 0.0) return null

        val commonNoise = setOf(
            "reject", "decline", "skip", "cancel", "close", "dismiss", "pass",
            "accept", "accept ride", "confirm", "confirm ride", "take ride", "match",
            "services", "go to", "auto boost", "online", "offline", "auto", "bike", "cab", "parcel", "cash", "postpaid"
        )
        val addrs = lines.map { it.trim() }.filter { line ->
            val l = line.lowercase()
            line.length in 6..160 &&
                l !in commonNoise &&
                !line.startsWith("₹") &&
                !line.startsWith("+") &&
                !isExtraOrFareNoiseLine(line) &&
                !line.matches(KM_MIN_LINE_REGEX) && !isCardUiNoiseLine(line)
        }.distinct()

        val pText = addrs.getOrElse(0) { "" }
        val dText = addrs.getOrElse(1) { "" }

        return ParsedBooking(
            appName = when {
                pkg.contains("uber") -> "Uber"
                pkg.contains("rapido") -> "Rapido"
                pkg.contains("ola") -> "Ola"
                else -> packageName
            },
            bookingType = detectBookingType(joined),
            fare = totalFare,
            extraTip = extraAmt,
            pickupKm = pickupKm,
            tripKm = tripKm,
            dropPickup = when {
                addrs.size >= 2 -> "Pickup: ${addrs[0]}\nDrop: ${addrs[1]}"
                addrs.size == 1 -> "Pickup: ${addrs[0]}"
                else -> "Ride Card"
            },
            pickupText = pText,
            dropText = dText,
            fullCardText = lines.joinToString("\n"),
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

        val lowerAll = lines.joinToString(" ").lowercase()
        return when {
            pkg.contains("uber") -> parseUber(root, lines)
            pkg.contains("rapido") -> parseRapido(root, lines)
            pkg.contains("ola") -> parseOla(root, lines)
            lowerAll.contains("uber") || (lowerAll.contains("match") && lowerAll.contains("₹")) -> parseUber(root, lines)
            else -> null
        }
    }

    // 1. Dedicated Uber Parser (foreground + minimized popup bottom-sheet)
    private fun parseUber(root: AccessibilityNodeInfo, lines: List<String>): ParsedBooking? {
        val acceptText = findButtonText(root, UBER_ACCEPT) ?: run {
            val hasUberHint = lines.any { l ->
                val low = l.lowercase()
                low.contains("uber") || low.contains("match") || low.contains("exclusive") || low.contains("request")
            }
            if (hasUberHint || lines.any { val t = it.trim(); t.equals("Match", ignoreCase = true) || it.contains("₹") || it.contains("km", true) || it.contains("min", true) || it.contains("pickup", true) || it.contains("drop", true) }) "Match" else "Card"
        }
        val joined = lines.joinToString(" | ")
        val fullCard = lines.joinToString("\n")
        val lowerLines = lines.map { it.trim().lowercase() }
        val joinedLower = lowerLines.joinToString(" | ")
        val homeDashboardMarkers = listOf(
            "search for places", "safety toolkit", "trip radar",
            "unable to go offline", "you're online", "waybill",
            "see upcoming promotions", "see driving time", "phone battery remaining"
        )
        // UBER_V164_SHADE_GUARD: reject notification shade / status-bar dumps
        val shadeNoiseMarkers = listOf(
            "notification", "signal strength", "bars of", "battery ", "bluetooth connected",
            "location requests", "v-appstore", "download manager", "flipkart", "kb/s"
        )
        val hasUberStrongCard = Regex("""₹\s*[1-9][0-9,]*(?:\.[0-9]{1,2})?""").containsMatchIn(joinedLower) && (lowerLines.any { it == "match" || it.startsWith("match ") || it.contains("exclusive") } || Regex("""\b\d+\s*mins?\s*\(\s*\d+(?:\.\d+)?\s*km\s*\)""", RegexOption.IGNORE_CASE).containsMatchIn(joinedLower))
        if (shadeNoiseMarkers.any { joinedLower.contains(it) } && !hasUberStrongCard) return null
        val hasDashboardNoise = homeDashboardMarkers.any { joinedLower.contains(it) }
        val hasExplicitOfferCue = lowerLines.any {
            it == "match" || it.startsWith("match ") || it.contains("exclusive") ||
            it.contains("accept ride") || it.contains("delivery") || it.contains("package")
        }
        val hasPositiveFareCue = Regex("""₹\s*[1-9][0-9,]*(?:\.[0-9]{1,2})?""").containsMatchIn(joinedLower)
        val hasMiniCardCue = lowerLines.any {
            it.contains("match") || it.contains("exclusive") || it.contains("accept") ||
            it.contains("decline") || it.contains("pickup") || it.contains("drop") ||
            it.contains("min away") || it.contains("mins away") ||
            Regex("""\b[0-9]+(?:\.[0-9]+)?\s*(?:km|m)\b""").containsMatchIn(it)
        }
        // UBER_V162_CARD_PATTERNS: dark/light mini-window cards without explicit uber/pickup/drop words
        val hasUberScreenshotCard = (
            lowerLines.any { it == "match" || it.startsWith("match ") } &&
            (lowerLines.any { it == "auto" || it.contains("cash payment") || it.contains("★") } ||
             Regex("""\b\d+\s*mins?\s*\(\s*\d+(?:\.\d+)?\s*km\s*\)""", RegexOption.IGNORE_CASE).containsMatchIn(joinedLower))
        )
        // UBER_V160_CARD_ISOLATION: if dashboard noise is mixed with a mini-window offer, keep only offer/metric lines
        val effectiveLines: List<String> = if (hasDashboardNoise && (hasExplicitOfferCue || hasPositiveFareCue || hasMiniCardCue)) {
            val filtered = lines.filter { ln ->
                val l = ln.trim().lowercase()
                val isNoise = homeDashboardMarkers.any { l.contains(it) } ||
                    l == "home" || l == "today" || l == "₹0.00" || l == "0" ||
                    l == "preferences" || l == "recommended for you" || l == "agenda" ||
                    l == "later today" || l == "earnings" || l == "menu" || l == "inbox"
                !isNoise
            }
            if (filtered.isNotEmpty()) filtered else lines
        } else {
            lines
        }
        val activeLines = effectiveLines
        if (hasDashboardNoise && !hasExplicitOfferCue && !hasPositiveFareCue && !hasMiniCardCue && !hasUberScreenshotCard) return null

        var (totalFare, extraAmt) = extractFareBreakdown(activeLines)
        if (totalFare == null) {
            val decFareRegex = DEC_FARE_REGEX
            for (l in activeLines) {
                val m = decFareRegex.find(l)
                if (m != null) {
                    totalFare = m.groupValues[1].toDoubleOrNull()
                    if (totalFare != null) break
                }
            }
        }

        val bracketKm = mutableListOf<Double>()
        val uberDistRegex = Regex("""\(\s*([0-9]+(?:\.[0-9]+)?)\s*(km|m)\s*\)""", RegexOption.IGNORE_CASE)
        for (line in activeLines) {
            for (m in uberDistRegex.findAll(line)) {
                val v = m.groupValues[1].toDoubleOrNull() ?: continue
                val u = m.groupValues[2].lowercase()
                val km = if (u == "m") Math.round((v / 1000.0) * 100.0) / 100.0 else v
                if (km in 0.01..250.0) bracketKm.add(km)
            }
        }
        val allKm = if (bracketKm.isNotEmpty()) bracketKm else extractAllDistancesKm(activeLines)
        val (pickupKm, tripKm) = resolvePickupAndTripKm(activeLines, allKm)
        val lowerJoined = joined.lowercase()
        val hasExplicitCardSignal = hasUberScreenshotCard || listOf(
            "pickup", "drop", "parcel", "package", "delivery", "connect",
            "accept ride", "confirm", "exclusive", "min away", "mins away", "ride request", "trip request"
        ).any { lowerJoined.contains(it) } || bracketKm.isNotEmpty()
        val hasTripOrParcelSignal = (pickupKm > 0.0 || tripKm > 0.0 || hasExplicitCardSignal)
        val hasRealAccept = activeLines.any {
            val l = it.trim().lowercase()
            l == "match" || l.startsWith("match ") ||
                l == "accept" || l.startsWith("accept ") ||
                l == "accept ride" || l == "confirm" ||
                l.contains("accept") && l.length <= 20
        }
        val hasHomeNoiseOnly = listOf(
            "you're online", "safety toolkit", "unable to go offline",
            "see driving time", "search for places", "waybill",
            "drive pass", "expires ", "opportunities", "discover", "inbox", "menu", "earnings"
        ).any { lowerJoined.contains(it) }
        val isUberHomeScreen = hasHomeNoiseOnly && !hasRealAccept && !hasExplicitCardSignal && pickupKm <= 0.0 && tripKm <= 0.0
        if (isUberHomeScreen) return null
        val hasRideMetric = (totalFare != null && totalFare > 0.0) || pickupKm > 0.0 || tripKm > 0.0
        // UBER_V163_SAFE_FALLBACK: ensure mini-window Auto/Match/decimal-fare cards pass parseUber
        val hasUberParcelOrRide = hasRideMetric || hasTripOrParcelSignal || hasRealAccept || hasUberScreenshotCard
        if (!hasUberParcelOrRide) return null

        val uberNoise = setOf(
            "auto", "uberx", "ubergo", "premier", "moto", "cash payment", "online payment",
            "match", "accept", "accept ride", "reject", "decline", "skip", "cancel", "close", "dismiss"
        )
        val addrs = activeLines.map { it.trim() }.filter { line ->
            val l = line.lowercase()
            line.length in 6..160 &&
                l !in uberNoise &&
                !line.startsWith("₹") &&
                !line.startsWith("+") &&
                !line.startsWith("★") &&
                !line.matches(Regex("""^\d+\s*mins?\s*\(.*\)$""", RegexOption.IGNORE_CASE))
        }.distinct()

        val pText = addrs.getOrElse(0) { "" }
        val dText = addrs.getOrElse(1) { "" }
        val addrText = when {
            addrs.size >= 2 -> "Pickup: ${addrs[0]}\nDrop: ${addrs[1]}"
            addrs.size == 1 -> "Pickup: ${addrs[0]}"
            else -> "Uber Ride Card"
        }

        return ParsedBooking(
            appName = "Uber",
            bookingType = detectBookingType(joined),
            fare = totalFare,
            extraTip = extraAmt,
            pickupKm = pickupKm,
            tripKm = tripKm,
            dropPickup = addrText,
            pickupText = pText,
            dropText = dText,
            fullCardText = lines.joinToString("\n"),
            acceptButtonText = acceptText,
            confidence = 1.0f
        )
    }

    // 2. Dedicated Rapido Parser (foreground + minimized floating overlay card)
    private fun parseRapido(root: AccessibilityNodeInfo, lines: List<String>): ParsedBooking? {
        val acceptText = findButtonText(root, RAPIDO_ACCEPT) ?: return null
        val joined = lines.joinToString(" | ")
        val fullCard = lines.joinToString("\n")
        val (totalFare, extraAmt) = extractFareBreakdown(lines)
        val allKm = extractAllDistancesKm(lines)
        val (pickupKm, tripKm) = resolvePickupAndTripKm(lines, allKm)
        if (totalFare == null && pickupKm == 0.0 && tripKm == 0.0) return null

        val rapidoNoise = setOf(
            "services", "go to", "auto boost", "online", "offline", "accept", "accept ride",
            "reject", "decline", "skip", "cancel", "close", "dismiss", "pass",
            "auto", "bike", "cab", "parcel", "order", "orders", "cash", "postpaid", "online payment"
        )
        val addrs = lines.map { it.trim() }.filter { line ->
            val l = line.lowercase()
            line.length in 6..160 &&
                l !in rapidoNoise &&
                !line.startsWith("₹") &&
                !line.startsWith("+") &&
                !isExtraOrFareNoiseLine(line) &&
                !line.matches(KM_MIN_LINE_REGEX) && !isCardUiNoiseLine(line)
        }.distinct()

        val pText = addrs.getOrElse(0) { "" }
        val dText = addrs.getOrElse(1) { "" }
        val addrText = when {
            addrs.size >= 2 -> "Pickup: ${addrs[0]}\nDrop: ${addrs[1]}"
            addrs.size == 1 -> "Pickup: ${addrs[0]}"
            else -> "Rapido Ride Card"
        }

        return ParsedBooking(
            appName = "Rapido",
            bookingType = detectBookingType(joined),
            fare = totalFare,
            extraTip = extraAmt,
            pickupKm = pickupKm,
            tripKm = tripKm,
            dropPickup = addrText,
            pickupText = pText,
            dropText = dText,
            fullCardText = lines.joinToString("\n"),
            acceptButtonText = acceptText,
            confidence = 1.0f
        )
    }

    // 3. Dedicated Ola Driver Parser (foreground + minimized popup card)
    private fun parseOla(root: AccessibilityNodeInfo, lines: List<String>): ParsedBooking? {
        val acceptText = findButtonText(root, OLA_ACCEPT) ?: return null
        val joined = lines.joinToString(" | ")
        val fullCard = lines.joinToString("\n")
        val (totalFare, extraAmt) = extractFareBreakdown(lines)
        val allKm = extractAllDistancesKm(lines)
        val (pickupKm, tripKm) = resolvePickupAndTripKm(lines, allKm)
        if (totalFare == null && pickupKm == 0.0 && tripKm == 0.0) return null

        val olaNoise = setOf(
            "ola", "auto", "mini", "prime", "bike", "cash", "ola money", "accept", "accept ride",
            "confirm", "on duty", "off duty", "reject", "decline", "skip", "cancel", "close", "dismiss"
        )
        val addrs = lines.map { it.trim() }.filter { line ->
            val l = line.lowercase()
            line.length in 6..160 &&
                l !in olaNoise &&
                !line.startsWith("₹") &&
                !line.startsWith("+") &&
                !isExtraOrFareNoiseLine(line) &&
                !line.matches(KM_MIN_LINE_REGEX) && !isCardUiNoiseLine(line)
        }.distinct()

        val pText = addrs.getOrElse(0) { "" }
        val dText = addrs.getOrElse(1) { "" }
        val addrText = when {
            addrs.size >= 2 -> "Pickup: ${addrs[0]}\nDrop: ${addrs[1]}"
            addrs.size == 1 -> "Pickup: ${addrs[0]}"
            else -> "Ola Ride Card"
        }

        return ParsedBooking(
            appName = "Ola",
            bookingType = detectBookingType(joined),
            fare = totalFare,
            extraTip = extraAmt,
            pickupKm = pickupKm,
            tripKm = tripKm,
            dropPickup = addrText,
            pickupText = pText,
            dropText = dText,
            fullCardText = lines.joinToString("\n"),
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
            val isUberMatchBtn = lower.contains("match") && !lower.contains("no match") && !lower.contains("mismatch")
            if (isUberMatchBtn || (IGNORE_BUTTONS.none { lower.contains(it) } &&
                targets.any { lower == it || lower.contains(it) }
            )) {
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

    private fun resolvePickupAndTripKm(lines: List<String>, rawDistances: List<Double>): Pair<Double, Double> {
        var labeledPickup: Double? = null
        var labeledTrip: Double? = null
        var sawZeroDistLine = false
        val distRegex = DIST_REGEX

        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val lower = line.lowercase()
            for (m in distRegex.findAll(line)) {
                val value = m.groupValues[1].toDoubleOrNull() ?: continue
                val unit = m.groupValues[2].lowercase()
                val km = if (unit == "m" || unit.startsWith("mtr") || unit.startsWith("meter")) value / 1000.0 else value
                if (km == 0.0 && (lower.contains("pickup") || lower.contains("pick") || lower.contains("away") || lower.contains("from") || lower.matches(Regex("""^[0-9.]+\s*(km|kms|m|mtr|meters?)$""", RegexOption.IGNORE_CASE)))) {
                    sawZeroDistLine = true
                }
                if (km !in 0.01..250.0) continue
                val rounded = Math.round(km * 100.0) / 100.0
                when {
                    lower.contains("drop") || lower.contains("trip") || lower.contains("to ") || lower.endsWith(" to") -> {
                        if (labeledTrip == null) labeledTrip = rounded
                    }
                    lower.contains("pickup") || lower.contains("pick") || lower.contains("away") || lower.contains("from") -> {
                        if (labeledPickup == null) labeledPickup = rounded
                    }
                }
            }
        }

        if (labeledPickup != null || labeledTrip != null) {
            val p = labeledPickup ?: if (sawZeroDistLine && labeledTrip != null) 0.0 else (rawDistances.firstOrNull { it != labeledTrip } ?: 0.0)
            val t = labeledTrip ?: rawDistances.firstOrNull { it != p } ?: 0.0
            return Pair(p, t)
        }

        if (sawZeroDistLine && rawDistances.size == 1) {
            return Pair(0.0, rawDistances[0])
        }

        val first = rawDistances.getOrElse(0) { 0.0 }
        val second = rawDistances.getOrElse(1) { 0.0 }
        return Pair(first, second)
    }

    private fun isExtraOrFareNoiseLine(line: String): Boolean {
        val l = line.trim().lowercase()
        if (l.isEmpty()) return false
        return l.contains("customer added") ||
            l.contains("extra") ||
            l.contains("tip") ||
            l.contains("surge") ||
            l.contains("surcharge") ||
            l.contains("boost") ||
            l.contains("bonus") ||
            l.matches(Regex("""^\d+\s+orders?$""", RegexOption.IGNORE_CASE)) ||
            l == "orders" ||
            l == "order"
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

    private fun extractFareBreakdown(lines: List<String>): Pair<Double?, Double> {
        val plusAmountRegex = Regex("""\+\s*(?:₹|rs\.?|inr)?\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)
        val extraKeywordRegex = Regex("""(?:tip|extra|surge|boost|bonus|incentive|surcharge)[^0-9]{0,12}(?:₹|rs\.?|inr)?\s*([0-9]+(?:\.[0-9]+)?)""", RegexOption.IGNORE_CASE)
        val currencyRegex = CURRENCY_REGEX

        var baseFare: Double? = null
        var extraTotal = 0.0
        var addedExtraAmount: Double? = null

        for (raw in lines) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            val lower = line.lowercase()

            val isTotalSummaryLine = lower.contains("total") || lower.contains("net fare")
            val isExtraLine = !isTotalSummaryLine && (
                lower.startsWith("+") ||
                    lower.contains("tip") ||
                    lower.contains("extra") ||
                    lower.contains("surge") ||
                    lower.contains("boost") ||
                    lower.contains("bonus") ||
                    lower.contains("surcharge")
            )

            if (isExtraLine) {
                var lineExtra: Double? = null
                val pm = plusAmountRegex.find(line)
                if (pm != null) {
                    val v = pm.groupValues[1].toDoubleOrNull()
                    if (v != null && v > 0.0 && v <= 2000.0) lineExtra = v
                }
                if (lineExtra == null) {
                    val ek = extraKeywordRegex.find(line)
                    if (ek != null) {
                        val v = ek.groupValues[1].toDoubleOrNull()
                        if (v != null && v > 0.0 && v <= 2000.0) lineExtra = v
                    }
                }
                if (lineExtra == null) {
                    val cm = currencyRegex.find(line)
                    if (cm != null) {
                        val v = cm.groupValues[1].toDoubleOrNull()
                        if (v != null && v > 0.0 && v <= 2000.0) lineExtra = v
                    }
                }
                if (lineExtra != null && addedExtraAmount != lineExtra) {
                    extraTotal += lineExtra
                    addedExtraAmount = lineExtra
                }
            } else {
                val inlinePlus = plusAmountRegex.findAll(line).toList()
                if (inlinePlus.isNotEmpty()) {
                    val cleanBasePart = line.substringBefore("+")
                    val bm = currencyRegex.find(cleanBasePart)
                    if (baseFare == null && bm != null) {
                        baseFare = bm.groupValues[1].toDoubleOrNull()
                    }
                    for (pm in inlinePlus) {
                        val v = pm.groupValues[1].toDoubleOrNull()
                        if (v != null && v > 0.0 && v <= 2000.0 && addedExtraAmount != v) {
                            extraTotal += v
                            addedExtraAmount = v
                        }
                    }
                } else if (baseFare == null && !isTotalSummaryLine) {
                    val m = currencyRegex.find(line)
                    if (m != null) {
                        baseFare = m.groupValues[1].toDoubleOrNull()
                    }
                }
            }
        }

        val roundedExtra = Math.round(extraTotal * 100.0) / 100.0
        val total = when {
            baseFare != null -> Math.round((baseFare + roundedExtra) * 100.0) / 100.0
            roundedExtra > 0.0 -> roundedExtra
            else -> null
        }
        return Pair(total, roundedExtra)
    }

    private fun extractAllDistancesKm(lines: List<String>): List<Double> {
        val list = mutableListOf<Double>()
        val distRegex = DIST_REGEX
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
