package com.example.app404

import android.content.Context

class RulesPrefs(context: Context) {
    private val sp = context.getSharedPreferences("rules_prefs_v2", Context.MODE_PRIVATE)

    companion object {
        fun create(context: Context): RulesPrefs = RulesPrefs(context)
    }

    fun engineEnabled(): Boolean = sp.getBoolean("engine_enabled", false)
    fun setEngineEnabled(v: Boolean) = sp.edit().putBoolean("engine_enabled", v).apply()
    fun saveEngineEnabled(v: Boolean) = setEngineEnabled(v)

    fun serviceMode(): String = sp.getString("service_mode", "accessibility") ?: "accessibility"
    fun setServiceMode(v: String) = sp.edit().putString("service_mode", v).apply()
    fun saveServiceMode(v: String) = setServiceMode(v)

    fun allowPostServer(): Boolean = sp.getBoolean("boost_service", true)
    fun setAllowPostServer(v: Boolean) = sp.edit().putBoolean("boost_service", v).apply()

    fun allowUnlabeled(): Boolean = sp.getBoolean("allow_unlabeled", false)
    fun setAllowUnlabeled(v: Boolean) = sp.edit().putBoolean("allow_unlabeled", v).apply()

    fun allowExtraTrip(): Boolean = sp.getBoolean("allow_multi_stop", false)
    fun setAllowExtraTrip(v: Boolean) = sp.edit().putBoolean("allow_multi_stop", v).apply()

    fun allowExtraTip(): Boolean = sp.getBoolean("allow_extra_tip", true)
    fun setAllowExtraTip(v: Boolean) = sp.edit().putBoolean("allow_extra_tip", v).apply()

    fun minExtraTip(): Float = sp.getFloat("min_extra_tip", 0f).coerceIn(0f, 500f)
    fun setMinExtraTip(v: Float) = sp.edit().putFloat("min_extra_tip", v.coerceIn(0f, 500f)).apply()

    fun minTripKm(): Float = sp.getFloat("min_trip_km", 0.0f).coerceIn(0f, 10f)
    fun setMinTripKm(v: Float) = sp.edit().putFloat("min_trip_km", v.coerceIn(0f, 10f)).apply()

    fun maxTripKm(): Float = sp.getFloat("max_trip_km", 200.0f).coerceIn(0f, 200f)
    fun setMaxTripKm(v: Float) = sp.edit().putFloat("max_trip_km", v.coerceIn(0f, 200f)).apply()

    fun pickupActive(): Boolean = sp.getBoolean("pickup_active", true)
    fun setPickupActive(v: Boolean) = sp.edit().putBoolean("pickup_active", v).apply()

    fun maxPickupKm(): Float = sp.getFloat("max_pickup_km", 3.0f).coerceIn(0.1f, 10f)
    fun setMaxPickupKm(v: Float) = sp.edit().putFloat("max_pickup_km", v.coerceIn(0.1f, 10f)).apply()

    fun earningFilterEnabled(): Boolean = sp.getBoolean("earning_filter", true)
    fun setEarningFilterEnabled(v: Boolean) = sp.edit().putBoolean("earning_filter", v).apply()

    fun minFare(): Float = sp.getFloat("min_fare", 50f).coerceIn(50f, 500f)
    fun setMinFare(v: Float) = sp.edit().putFloat("min_fare", v.coerceIn(50f, 500f)).apply()

    fun maxFare(): Float = sp.getFloat("max_fare", 2000f).coerceIn(50f, 2000f)
    fun setMaxFare(v: Float) = sp.edit().putFloat("max_fare", v.coerceIn(50f, 2000f)).apply()

    fun perKmEnabled(): Boolean = sp.getBoolean("per_km_enabled", true)
    fun setPerKmEnabled(v: Boolean) = sp.edit().putBoolean("per_km_enabled", v).apply()

    fun minPerKmRate(): Float = sp.getFloat("min_per_km", 8.0f).coerceIn(8f, 50f)
    fun setMinPerKmRate(v: Float) = sp.edit().putFloat("min_per_km", v.coerceIn(8f, 50f)).apply()

    fun goToEnabled(): Boolean = sp.getBoolean("goto_enabled", false)
    fun setGoToEnabled(v: Boolean) = sp.edit().putBoolean("goto_enabled", v).apply()

    fun goToAutoOff(): Boolean = sp.getBoolean("goto_auto_off", false)
    fun setGoToAutoOff(v: Boolean) = sp.edit().putBoolean("goto_auto_off", v).apply()

    fun allowedDropAreas(): String = sp.getString("allowed_drop_areas", "") ?: ""
    fun setAllowedDropAreas(v: String) = sp.edit().putString("allowed_drop_areas", v).apply()

    fun blockedAreasEnabled(): Boolean = sp.getBoolean("blocked_areas_enabled", false)
    fun setBlockedAreasEnabled(v: Boolean) = sp.edit().putBoolean("blocked_areas_enabled", v).apply()

    fun blockedAreas(): String = sp.getString("blocked_areas", "") ?: ""
    fun setBlockedAreas(v: String) = sp.edit().putString("blocked_areas", v).apply()

    fun blockedPickupEnabled(): Boolean = sp.getBoolean("blocked_pickup_enabled", false)
    fun setBlockedPickupEnabled(v: Boolean) = sp.edit().putBoolean("blocked_pickup_enabled", v).apply()

    fun allowedPickupAreas(): String = sp.getString("blocked_pickup_areas", "") ?: ""
    fun setAllowedPickupAreas(v: String) = sp.edit().putString("blocked_pickup_areas", v).apply()

    fun floatingEnabled(): Boolean = sp.getBoolean("floating_enabled", true)
    fun setFloatingEnabled(v: Boolean) = sp.edit().putBoolean("floating_enabled", v).apply()

    fun speakOnAccept(): Boolean = sp.getBoolean("speak_on_accept", true)
    fun setSpeakOnAccept(v: Boolean) = sp.edit().putBoolean("speak_on_accept", v).apply()

    fun acceptScreenOff(): Boolean = sp.getBoolean("accept_screen_off", false)
    fun setAcceptScreenOff(v: Boolean) = sp.edit().putBoolean("accept_screen_off", v).apply()

    fun activateBeforeAccept(): Boolean = sp.getBoolean("activate_before_accept", false)
    fun setActivateBeforeAccept(v: Boolean) = sp.edit().putBoolean("activate_before_accept", v).apply()

    fun onTripLockEnabled(): Boolean = sp.getBoolean("on_trip_lock_enabled", true)
    fun setOnTripLockEnabled(v: Boolean) = sp.edit().putBoolean("on_trip_lock_enabled", v).apply()

    fun restoreDefaults() {
        sp.edit()
            .putBoolean("boost_service", true)
            .putBoolean("allow_unlabeled", false)
            .putBoolean("allow_multi_stop", false)
            .putBoolean("allow_extra_tip", true)
            .putFloat("min_extra_tip", 0f)
            .putFloat("min_trip_km", 0.0f)
            .putFloat("max_trip_km", 200.0f)
            .putBoolean("pickup_active", true)
            .putFloat("max_pickup_km", 3.0f)
            .putBoolean("earning_filter", true)
            .putFloat("min_fare", 50f)
            .putFloat("max_fare", 2000f)
            .putBoolean("per_km_enabled", true)
            .putFloat("min_per_km", 8.0f)
            .putBoolean("goto_enabled", false)
            .putBoolean("blocked_areas_enabled", false)
            .putBoolean("blocked_pickup_enabled", false)
            .putBoolean("floating_enabled", true)
            .putBoolean("speak_on_accept", true)
            .putBoolean("accept_screen_off", false)
            .apply()
    }

    fun acceptWhileScreenOff(): Boolean = acceptScreenOff()
    fun setAcceptWhileScreenOff(v: Boolean) = setAcceptScreenOff(v)
    fun monitorMode(): Boolean = sp.getBoolean("monitor_mode", false)
    fun setMonitorMode(v: Boolean) = sp.edit().putBoolean("monitor_mode", v).apply()
    fun appRapidoEnabled(): Boolean = sp.getBoolean("app_rapido_enabled", true)
    fun setAppRapidoEnabled(v: Boolean) = sp.edit().putBoolean("app_rapido_enabled", v).apply()
    fun appUberEnabled(): Boolean = sp.getBoolean("app_uber_enabled", true)
    fun setAppUberEnabled(v: Boolean) = sp.edit().putBoolean("app_uber_enabled", v).apply()
    fun appOlaEnabled(): Boolean = sp.getBoolean("app_ola_enabled", true)

    fun isOnTripActive(): Boolean = sp.getBoolean("on_trip_active", false)
    fun setOnTripActive(active: Boolean, appName: String = "") {
        sp.edit().putBoolean("on_trip_active", active).putString("on_trip_app", if (active) appName else "").apply()
    }
    fun onTripApp(): String = sp.getString("on_trip_app", "") ?: ""
    fun setAppOlaEnabled(v: Boolean) = sp.edit().putBoolean("app_ola_enabled", v).apply()

}
