import pathlib, re

src = pathlib.Path("app/src/main/java/com/example/app404")

# 1. RulesPrefs.kt: Append Extra Tip methods cleanly before closing brace
rp = src / "RulesPrefs.kt"
rt = rp.read_text()
if "allowExtraTip" not in rt:
    add = '''
    fun allowExtraTip(): Boolean = sp.getBoolean("allow_extra_tip", true)
    fun setAllowExtraTip(v: Boolean) = sp.edit().putBoolean("allow_extra_tip", v).apply()
    fun minExtraTip(): Float = sp.getFloat("min_extra_tip", 0f)
    fun setMinExtraTip(v: Float) = sp.edit().putFloat("min_extra_tip", v).apply()
    fun maxExtraTip(): Float = sp.getFloat("max_extra_tip", 500f)
    fun setMaxExtraTip(v: Float) = sp.edit().putFloat("max_extra_tip", v).apply()
'''
    idx = rt.rfind("}")
    rp.write_text(rt[:idx] + add + "\n}\n")

# 2. BookingParser.kt: Add extraTip, isMultiStop & Base + Extra/Tip sum
bp = src / "BookingParser.kt"
bt = bp.read_text()
if "val extraTip:" not in bt:
    bt = bt.replace("val fare: Double?,", "val fare: Double?,\n    val extraTip: Double = 0.0,\n    val isMultiStop: Boolean = false,")

fn = '''    private fun extractFareDetails(lines: List<String>): Triple<Double?, Double, String?> {
        val baseRegex = Regex("""(?:₹|rs\\.?|inr)\\s*([0-9]+(?:\\.[0-9]+)?)""", RegexOption.IGNORE_CASE)
        val plusRegex = Regex("""(?:\\+\\s*(?:₹|rs\\.?|inr)?\\s*([0-9]+(?:\\.[0-9]+)?)|(?:tip|extra|bonus|surge|incentive|surcharge)\\s*[:\\-]?\\s*(?:₹|rs\\.?|inr)?\\s*([0-9]+(?:\\.[0-9]+)?))""", RegexOption.IGNORE_CASE)
        var baseFare: Double? = null; var extraSum = 0.0; var explicitTotal: Double? = null
        for (raw in lines) {
            val line = raw.trim(); val l = line.lowercase()
            if ("/km" in l || "per km" in l || "wallet" in l || "min" in l || "km" in l) continue
            if ("total" in l || "net fare" in l || "you earn" in l) {
                val tv = baseRegex.find(line)?.groupValues?.get(1)?.toDoubleOrNull()
                if (tv != null && tv in 1.0..10000.0) explicitTotal = tv
                continue
            }
            var rem = line
            for (pm in plusRegex.findAll(line)) {
                val num = pm.groupValues[1].ifEmpty { pm.groupValues[2] }.toDoubleOrNull()
                if (num != null && num in 1.0..5000.0) { extraSum += num; rem = rem.replace(pm.value, " ") }
            }
            for (bm in baseRegex.findAll(rem)) {
                val v = bm.groupValues[1].toDoubleOrNull() ?: continue
                if (v in 1.0..10000.0) {
                    if (baseFare == null) baseFare = v
                    else if (v != baseFare && v < baseFare) extraSum += v
                }
            }
        }
        val finalTot = explicitTotal ?: if (baseFare != null) Math.round((baseFare + extraSum) * 100.0) / 100.0 else if (extraSum > 0.0) extraSum else null
        val note = if (baseFare != null && extraSum > 0.0 && finalTot != null) "Fare: Base ₹${baseFare.toInt()} + Extra/Tip ₹${extraSum.toInt()} = Total ₹${finalTot.toInt()}" else null
        return Triple(finalTot, Math.round(extraSum * 100.0) / 100.0, note)
    }
    private fun detectMultiStop(lines: List<String>): Boolean = Regex("""(\\b[1-5]\\s*stops?\\b|multi[\\s-]?stop|add\\s*stop|\\+\\s*[1-3]\\s*stop|via\\s+point)""").containsMatchIn(lines.joinToString(" ").lowercase())
    private fun extractFare(text: String): Double? = extractFareDetails(text.split("|")).first'''

bt = re.sub(r'    private fun extractFareDetails\(lines: List<String>\)[\s\S]*?private fun extractFare\(text: String\): Double\? = extractFareDetails\(text\.split\("\|"\)\)\.first', fn, bt, count=1)
bt = bt.replace('val (fare, fareNote) = extractFareDetails(lines)', 'val (fare, extraTipAmt, fareNote) = extractFareDetails(lines)\n        val multiStop = detectMultiStop(lines)')
if "extraTip = extraTipAmt" not in bt:
    bt = bt.replace('fare = fare,', 'fare = fare,\n            extraTip = extraTipAmt,\n            isMultiStop = multiStop,')
bp.write_text(bt)
print("FIX 1 OK")
