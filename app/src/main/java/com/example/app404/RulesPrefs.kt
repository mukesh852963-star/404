package com.example.app404

import android.content.Context
import android.content.SharedPreferences

class RulesPrefs private constructor(private val sp: SharedPreferences) {

    companion object {
        fun create(context: Context): RulesPrefs =
            RulesPrefs(context.getSharedPreferences("app404_rules", Context.MODE_PRIVATE))
    }

    fun engineEnabled(): Boolean = sp.getBoolean("engine_enabled", false)
    fun setEngineEnabled(v: Boolean) = sp.edit().putBoolean("engine_enabled", v).apply()

    fun monitorMode(): Boolean = sp.getBoolean("monitor_mode", false)
    fun setMonitorMode(v: Boolean) = sp.edit().putBoolean("monitor_mode", v).apply()

    fun floatingBubbleEnabled(): Boolean = sp.getBoolean("floating_bubble", true)
    fun setFloatingBubbleEnabled(v: Boolean) = sp.edit().putBoolean("floating_bubble", v).apply()

    // Booking types
    fun allowPostServer(): Boolean = sp.getBoolean("allow_post_server", true)
    fun setAllowPostServer(v: Boolean) = sp.edit().putBoolean("allow_post_server", v).apply()

    fun allowUnlabeled(): Boolean = sp.getBoolean("allow_unlabeled", true)
    fun setAllowUnlabeled(v: Boolean) = sp.edit().putBoolean("allow_unlabeled", v).apply()

    fun allowExtraTrip(): Boolean = sp.getBoolean("allow_extra_trip", true)
    fun setAllowExtraTrip(v: Boolean) = sp.edit().putBoolean("allow_extra_trip", v).apply()

    // Travel & Pickup Distance
    fun minTripKm(): Float = sp.getFloat("min_trip_km", 0.0f)
    fun setMinTripKm(v: Float) = sp.edit().putFloat("min_trip_km", v).apply()

    fun maxTripKm(): Float = sp.getFloat("max_trip_km", 100.0f)
    fun setMaxTripKm(v: Float) = sp.edit().putFloat("max_trip_km", v).apply()

    fun pickupActive(): Boolean = sp.getBoolean("pickup_active", true)
    fun setPickupActive(v: Boolean) = sp.edit().putBoolean("pickup_active", v).apply()

    fun maxPickupKm(): Float = sp.getFloat("max_pickup_km", 4.0f)
    fun setMaxPickupKm(v: Float) = sp.edit().putFloat("max_pickup_km", v).apply()

    // Earning Filter (Min & Max Fare only)
    fun earningFilterEnabled(): Boolean = sp.getBoolean("earning_filter_enabled", true)
    fun setEarningFilterEnabled(v: Boolean) = sp.edit().putBoolean("earning_filter_enabled", v).apply()

    fun minFare(): Float = sp.getFloat("min_fare", 50.0f).coerceAtLeast(50.0f)
    fun setMinFare(v: Float) = sp.edit().putFloat("min_fare", v).apply()

    fun maxFare(): Float = sp.getFloat("max_fare", 1000.0f).coerceAtMost(1000.0f)
    fun setMaxFare(v: Float) = sp.edit().putFloat("max_fare", v).apply()

    // Per Km Rate (Per Hour removed) & Fixed Minimum Km Base
    fun minPerKmRate(): Float = sp.getFloat("min_per_km_rate", 10.0f)
    fun setMinPerKmRate(v: Float) = sp.edit().putFloat("min_per_km_rate", v).apply()

    fun fixedMinKm(): Float = sp.getFloat("fixed_min_km", 2.0f)
    fun setFixedMinKm(v: Float) = sp.edit().putFloat("fixed_min_km", v).apply()

    // Go-To & Multi-Route Areas
        fun blockedAreasEnabled(): Boolean = sp.getBoolean("blocked_areas_enabled", true)
    fun setBlockedAreasEnabled(v: Boolean) = sp.edit().putBoolean("blocked_areas_enabled", v).apply()

    fun blockedPickupEnabled(): Boolean = sp.getBoolean("blocked_pickup_enabled", true)
    fun setBlockedPickupEnabled(v: Boolean) = sp.edit().putBoolean("blocked_pickup_enabled", v).apply()

    fun goToEnabled(): Boolean = sp.getBoolean("goto_enabled", false)
    fun setGoToEnabled(v: Boolean) = sp.edit().putBoolean("goto_enabled", v).apply()

    fun allowedDropAreas(): String = sp.getString("allowed_drop_areas", "") ?: ""
    fun setAllowedDropAreas(v: String) = sp.edit().putString("allowed_drop_areas", v).apply()

    fun blockedAreas(): String = sp.getString("blocked_areas", "") ?: ""
    fun setBlockedAreas(v: String) = sp.edit().putString("blocked_areas", v).apply()

    fun allowedPickupAreas(): String = sp.getString("allowed_pickup_areas", "") ?: ""
    fun setAllowedPickupAreas(v: String) = sp.edit().putString("allowed_pickup_areas", v).apply()

    fun multipleRoutes(): String = sp.getString("multiple_routes", "") ?: ""
    fun setMultipleRoutes(v: String) = sp.edit().putString("multiple_routes", v).apply()

    // Voice & Screen Off Accept
    fun speakOnAccept(): Boolean = sp.getBoolean("speak_on_accept", true)
    fun setSpeakOnAccept(v: Boolean) = sp.edit().putBoolean("speak_on_accept", v).apply()

    fun acceptWhileScreenOff(): Boolean = sp.getBoolean("accept_while_screen_off", true)
    fun setAcceptWhileScreenOff(v: Boolean) = sp.edit().putBoolean("accept_while_screen_off", v).apply()

    fun resetDefaults() {
        sp.edit()
            .putBoolean("floating_bubble", true)
            .putBoolean("allow_post_server", true)
            .putBoolean("allow_unlabeled", true)
            .putBoolean("allow_extra_trip", true)
            .putFloat("min_trip_km", 0.0f)
            .putFloat("max_trip_km", 100.0f)
            .putBoolean("pickup_active", true)
            .putFloat("max_pickup_km", 4.0f)
            .putBoolean("earning_filter_enabled", true)
            .putFloat("min_fare", 50.0f)
            .putFloat("max_fare", 1000.0f)
            .putFloat("min_per_km_rate", 10.0f)
            .putFloat("fixed_min_km", 2.0f)
            .putBoolean("goto_enabled", false)
            .putString("allowed_drop_areas", "")
            .putString("blocked_areas", "")
            .putString("allowed_pickup_areas", "")
            .putString("multiple_routes", "")
            .putBoolean("speak_on_accept", true)
            .putBoolean("accept_while_screen_off", true)
            .apply()
    }

    // Backward-compatible aliases used by StatusFragment, ChecksFragment, OverlayService & Service
    fun saveEngineEnabled(v: Boolean) = setEngineEnabled(v)
    fun serviceMode(): String = sp.getString("service_mode", if (monitorMode()) "MONITOR" else "ACTIVE") ?: "ACTIVE"
    fun saveServiceMode(mode: String) {
        sp.edit().putString("service_mode", mode).apply()
        setMonitorMode(mode.equals("MONITOR", ignoreCase = true))
    }
    fun goToAutoOff(): Boolean = sp.getBoolean("goto_auto_off", false)
    fun setGoToAutoOff(v: Boolean) = sp.edit().putBoolean("goto_auto_off", v).apply()
    fun declineMode(): Boolean = sp.getBoolean("decline_mode", false)
    fun setDeclineMode(v: Boolean) = sp.edit().putBoolean("decline_mode", v).apply()


    fun allowExtraTip(): Boolean = sp.getBoolean("allow_extra_tip", true)
    fun setAllowExtraTip(v: Boolean) = sp.edit().putBoolean("allow_extra_tip", v).apply()
    fun minExtraTip(): Float = sp.getFloat("min_extra_tip", 0f)
    fun setMinExtraTip(v: Float) = sp.edit().putFloat("min_extra_tip", v).apply()
    fun maxExtraTip(): Float = sp.getFloat("max_extra_tip", 500f)
    fun setMaxExtraTip(v: Float) = sp.edit().putFloat("max_extra_tip", v).apply()

}
