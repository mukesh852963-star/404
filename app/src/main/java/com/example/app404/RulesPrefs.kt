package com.example.app404
import android.content.Context
import android.content.SharedPreferences

class RulesPrefs(private val sp: SharedPreferences) {
    fun engineEnabled(): Boolean = sp.getBoolean("engine_enabled", false)
    fun setEngineEnabled(v: Boolean) = sp.edit().putBoolean("engine_enabled", v).apply()
    fun saveEngineEnabled(v: Boolean) = setEngineEnabled(v)
    fun serviceMode(): String = sp.getString("service_mode", "monitor") ?: "monitor"
    fun saveServiceMode(v: String) = sp.edit().putString("service_mode", v).apply()
    fun allowBike(): Boolean = sp.getBoolean("allow_bike", true)
    fun setAllowBike(v: Boolean) = sp.edit().putBoolean("allow_bike", v).apply()
    fun allowAuto(): Boolean = sp.getBoolean("allow_auto", true)
    fun setAllowAuto(v: Boolean) = sp.edit().putBoolean("allow_auto", v).apply()
    fun allowParcel(): Boolean = sp.getBoolean("allow_parcel", true)
    fun setAllowParcel(v: Boolean) = sp.edit().putBoolean("allow_parcel", v).apply()
    fun allowCab(): Boolean = sp.getBoolean("allow_cab", true)
    fun setAllowCab(v: Boolean) = sp.edit().putBoolean("allow_cab", v).apply()
    fun allowCabAc(): Boolean = sp.getBoolean("cab_ac", true)
    fun setAllowCabAc(v: Boolean) = sp.edit().putBoolean("cab_ac", v).apply()
    fun allowCabEconomy(): Boolean = sp.getBoolean("cab_economy", true)
    fun setAllowCabEconomy(v: Boolean) = sp.edit().putBoolean("cab_economy", v).apply()
    fun allowCabPremium(): Boolean = sp.getBoolean("cab_premium", true)
    fun setAllowCabPremium(v: Boolean) = sp.edit().putBoolean("cab_premium", v).apply()
    fun allowCabNonAc(): Boolean = sp.getBoolean("cab_non_ac", true)
    fun setAllowCabNonAc(v: Boolean) = sp.edit().putBoolean("cab_non_ac", v).apply()
    fun allowCabPriority(): Boolean = sp.getBoolean("cab_priority", true)
    fun setAllowCabPriority(v: Boolean) = sp.edit().putBoolean("cab_priority", v).apply()
    fun allowCabAcPriority(): Boolean = sp.getBoolean("cab_ac_priority", true)
    fun setAllowCabAcPriority(v: Boolean) = sp.edit().putBoolean("cab_ac_priority", v).apply()
    fun allowCabXl(): Boolean = sp.getBoolean("cab_xl", true)
    fun setAllowCabXl(v: Boolean) = sp.edit().putBoolean("cab_xl", v).apply()
    fun allowCabIntercity(): Boolean = sp.getBoolean("cab_intercity", true)
    fun setAllowCabIntercity(v: Boolean) = sp.edit().putBoolean("cab_intercity", v).apply()
    fun allowBoost(): Boolean = sp.getBoolean("allow_boost", true)
    fun setAllowBoost(v: Boolean) = sp.edit().putBoolean("allow_boost", v).apply()
    fun allowBinaLabel(): Boolean = sp.getBoolean("allow_bina_label", true)
    fun setAllowBinaLabel(v: Boolean) = sp.edit().putBoolean("allow_bina_label", v).apply()
    fun tripDistanceMin(): Double = sp.getFloat("trip_min", 0f).toDouble()
    fun setTripDistanceMin(v: Double) = sp.edit().putFloat("trip_min", v.toFloat()).apply()
    fun tripDistanceMax(): Double = sp.getFloat("trip_max", 100f).toDouble()
    fun setTripDistanceMax(v: Double) = sp.edit().putFloat("trip_max", v.toFloat()).apply()
    fun pickupDistanceMax(): Double = sp.getFloat("pickup_max", 0.6f).toDouble()
    fun setPickupDistanceMax(v: Double) = sp.edit().putFloat("pickup_max", v.toFloat()).apply()
    fun kamaiFilterEnabled(): Boolean = sp.getBoolean("kamai_enabled", false)
    fun setKamaiFilterEnabled(v: Boolean) = sp.edit().putBoolean("kamai_enabled", v).apply()
    fun minFare(): Double = if (kamaiFilterEnabled()) sp.getFloat("min_fare", 0f).toDouble() else 0.0
    fun setMinFare(v: Double) = sp.edit().putFloat("min_fare", v.toFloat()).apply()
    fun maxFare(): Double = sp.getFloat("max_fare", 0f).toDouble()
    fun setMaxFare(v: Double) = sp.edit().putFloat("max_fare", v.toFloat()).apply()
    fun rateFilterEnabled(): Boolean = sp.getBoolean("rate_enabled", false)
    fun setRateFilterEnabled(v: Boolean) = sp.edit().putBoolean("rate_enabled", v).apply()
    fun minPerKm(): Double = sp.getFloat("min_per_km", 0f).toDouble()
    fun setMinPerKm(v: Double) = sp.edit().putFloat("min_per_km", v.toFloat()).apply()
    fun rapidoRate(): Double = sp.getFloat("rapido_rate", 0f).toDouble()
    fun setRapidoRate(v: Double) = sp.edit().putFloat("rapido_rate", v.toFloat()).apply()
    fun uberRate(): Double = sp.getFloat("uber_rate", 0f).toDouble()
    fun setUberRate(v: Double) = sp.edit().putFloat("uber_rate", v.toFloat()).apply()
    fun porterRate(): Double = sp.getFloat("porter_rate", 0f).toDouble()
    fun setPorterRate(v: Double) = sp.edit().putFloat("porter_rate", v.toFloat()).apply()
    fun extraTipEnabled(): Boolean = sp.getBoolean("extra_tip_enabled", false)
    fun setExtraTipEnabled(v: Boolean) = sp.edit().putBoolean("extra_tip_enabled", v).apply()
    fun minExtra(): Double = sp.getFloat("min_extra", 0f).toDouble()
    fun setMinExtra(v: Double) = sp.edit().putFloat("min_extra", v.toFloat()).apply()
    fun goToEnabled(): Boolean = sp.getBoolean("goto_enabled", false)
    fun setGoToEnabled(v: Boolean) = sp.edit().putBoolean("goto_enabled", v).apply()
    fun goToAreas(): String = sp.getString("goto_areas", "") ?: ""
    fun setGoToAreas(v: String) = sp.edit().putString("goto_areas", v).apply()
    fun goToAutoOff(): Boolean = sp.getBoolean("goto_auto_off", false)
    fun setGoToAutoOff(v: Boolean) = sp.edit().putBoolean("goto_auto_off", v).apply()
    fun goToOverrideKm(): Double = sp.getFloat("goto_override_km", 0f).toDouble()
    fun setGoToOverrideKm(v: Double) = sp.edit().putFloat("goto_override_km", v.toFloat()).apply()
    fun blockedAreasEnabled(): Boolean = sp.getBoolean("blocked_enabled", false)
    fun setBlockedAreasEnabled(v: Boolean) = sp.edit().putBoolean("blocked_enabled", v).apply()
    fun blockedPickupAreas(): String = sp.getString("blocked_pickup", "") ?: ""
    fun setBlockedPickupAreas(v: String) = sp.edit().putString("blocked_pickup", v).apply()
    fun blockedAreas(): String = sp.getString("blocked_areas", "") ?: ""
    fun setBlockedAreas(v: String) = sp.edit().putString("blocked_areas", v).apply()
    fun isBlockedArea(text: String): Boolean {
        if (!blockedAreasEnabled()) return false
        val low = text.lowercase()
        val all = (blockedPickupAreas() + "," + blockedAreas()).split(",").map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        return all.any { low.contains(it) }
    }
    fun multipleRides(): Boolean = sp.getBoolean("multiple_rides", false)
    fun setMultipleRides(v: Boolean) = sp.edit().putBoolean("multiple_rides", v).apply()
    fun declineMode(): String = sp.getString("decline_mode", "expire") ?: "expire"
    fun setDeclineMode(v: String) = sp.edit().putString("decline_mode", v).apply()
    fun floatingButton(): Boolean = sp.getBoolean("floating_btn", true)
    fun setFloatingButton(v: Boolean) = sp.edit().putBoolean("floating_btn", v).apply()
    fun voiceAnnounce(): Boolean = sp.getBoolean("voice_announce", true)
    fun setVoiceAnnounce(v: Boolean) = sp.edit().putBoolean("voice_announce", v).apply()
    fun screenOffWake(): Boolean = sp.getBoolean("screen_off_wake", false)
    fun setScreenOffWake(v: Boolean) = sp.edit().putBoolean("screen_off_wake", v).apply()
    fun maxExtraStops(): Int = sp.getInt("max_extra_stops", 2)
    fun setMaxExtraStops(v: Int) = sp.edit().putInt("max_extra_stops", v).apply()
    fun resetDefaults() { sp.edit().clear().apply() }
    companion object {
        fun create(context: Context): RulesPrefs = RulesPrefs(context.getSharedPreferences("com.example.app404.rules", Context.MODE_PRIVATE))
    }
}
