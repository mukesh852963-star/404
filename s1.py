import pathlib, re
bp = pathlib.Path("app/src/main/java/com/example/app404/BookingParser.kt")
bt = bp.read_text()
fn = '''    private fun extractFareDetails(lines: List<String>): Pair<Double?, String?> {
        val cur = Regex("""(\\+?\\s*(?:₹|rs\\.?|inr)\\s*([0-9]+(?:\\.[0-9]+)?)|(?:tip|extra|bonus|surge|incentive|add)\\s*[:\\-]?\\s*(?:₹|rs\\.?|inr)?\\s*([0-9]+(?:\\.[0-9]+)?))""", RegexOption.IGNORE_CASE)
        var tot: Double? = null; var base: Double? = null; var ext = 0.0
        for (line in lines) {
            val l = line.lowercase()
            if ("/km" in l || "per km" in l || "wallet" in l) continue
            val isExt = "tip" in l || "extra" in l || "bonus" in l || "surge" in l || "incentive" in l || line.trim().startsWith("+")
            val isTot = "total" in l || "net fare" in l || "you earn" in l
            for (m in cur.findAll(line)) {
                val v = m.groupValues[2].ifEmpty { m.groupValues[3] }.toDoubleOrNull() ?: continue
                if (v <= 0.0 || v > 10000.0) continue
                if (isTot) tot = v
                else if (isExt || m.groupValues[1].trim().startsWith("+")) ext += v
                else if (base == null) base = v
                else if (v < base) ext += v
            }
        }
        val finalTot = tot ?: if (base != null) Math.round((base + ext) * 100.0) / 100.0 else if (ext > 0.0) ext else null
        val note = if (base != null && ext > 0.0 && finalTot != null) "Fare: Base ₹${base.toInt()} + Extra/Tip ₹${ext.toInt()} = Total ₹${finalTot.toInt()}" else null
        return Pair(finalTot, note)
    }
    private fun extractFare(text: String): Double? = extractFareDetails(text.split("|")).first'''
bt = re.sub(r'    private fun extractFare\(text: String\): Double\? \{[\s\S]*?\n    \}', fn, bt, count=1)
bt = bt.replace('val fare = extractFare(joined)', 'val (fare, fareNote) = extractFareDetails(lines)')
bt = bt.replace('dropPickup = addrText,', 'dropPickup = if (fareNote != null) "$fareNote\\n$addrText" else addrText,')
bp.write_text(bt)
print("S1 OK")
