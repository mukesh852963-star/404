package com.example.app404

import android.content.Context
import android.content.SharedPreferences

class RulesPrefs(private val sharedPrefs: SharedPreferences) {

    private val TYPE_KEY = "booking_type"
    private val DISTANCE_MIN_KEY = "trip_distance_min"
    private val DISTANCE_MAX_KEY = "trip_distance_max"
    private val PICKUP_MAX_KEY = "pickup_distance_max"
    private val KAMAI_MIN_KEY = "min_fare"
    private val KAMAI_MAX_KEY = "max_fare"
    private val KAMAI_TOGGLE_KEY = "kamai_toggle"
    private val FALLBACK_MIN_KEY = "fallback_min_km"
    private val PER_KM_TOGGLE_KEY = "per_km_toggle"
    private val MIN_PER_KM_KEY = "min_per_km"
    private val RAPI_DO_RATE_KEY = "rapido_rate"
    private val UBER_RATE_KEY = "uber_rate"
    private val PORTER_RATE_KEY = "porter_rate"
    private val EXTRA_TOGGLE_KEY = "extra_toggle"
    private val MIN_EXTRA_KEY = "min_extra"
    private val GO_TO_KEY = "go_to_keywords"
    private val BLOCKED_AREAS_KEY = "blocked_areas"
    private val MULTIPLE_RIDES_KEY = "multiple_rides"
    private val FLOATING_BUTTON_KEY = "floating_button"
    private val SCREEN_OFF_KEY = "screen_off_wake"
    private val BOOST_KEY = "boost_saver"
    private val BINA_LABEL_KEY = "bina_label"
    private val ENGINE_KEY = "engine_enabled"
    private val MODE_KEY = "service_mode"

    private val defaultValues = mapOf(
        TYPE_KEY to "Bike",
        DISTANCE_MIN_KEY to "0.5",
        DISTANCE_MAX_KEY to "80",
        PICKUP_MAX_KEY to "1.2",
        KAMAI_MIN_KEY to "70",
        KAMAI_MAX_KEY to "",
        KAMAI_TOGGLE_KEY to "false",
        FALLBACK_MIN_KEY to "0.1",
        PER_KM_TOGGLE_KEY to "false",
        MIN_PER_KM_KEY to "2",
        RAPI_DO_RATE_KEY to "",
        UBER_RATE_KEY to "",
        PORTER_RATE_KEY to "",
        EXTRA_TOGGLE_KEY to "false",
        MIN_EXTRA_KEY to "0",
        GO_TO_KEY to "Sector 62, Botanical Garden, Pari Chowk",
        BLOCKED_AREAS_KEY to "",
        MULTIPLE_RIDES_KEY to "false",
        FLOATING_BUTTON_KEY to "true",
        SCREEN_OFF_KEY to "false",
        BOOST_KEY to "all",
        BINA_LABEL_KEY to "false",
        ENGINE_KEY to "false",
        MODE_KEY to "monitor"
    )

    private fun get(key: String): String {
        return sharedPrefs.getString(key, defaultValues[key] ?: defaultValues[key]!!.toString()) ?: ""
    }

    private fun save(key: String, value: String) {
        sharedPrefs.edit().putString(key, value).apply()
    }

    fun bookingType(): String = get(TYPE_KEY)

    fun tripDistanceMin(): Double = get(DISTANCE_MIN_KEY).toDoubleOrNull() ?: 0.5
    fun tripDistanceMax(): Double = get(DISTANCE_MAX_KEY).toDoubleOrNull() ?: 80.0
    fun pickupDistanceMax(): Double = get(PICKUP_MAX_KEY).toDoubleOrNull() ?: 1.2

    fun isKamaiFilterEnabled(): Boolean = get(KAMAI_TOGGLE_KEY).toBoolean()
    fun minFare(): Double = get(KAMAI_MIN_KEY).toDoubleOrNull() ?: 70.0
    fun maxFare(): Double? = get(KAMAI_MAX_KEY).toDoubleOrNull()
    fun fallbackMinKm(): Double = get(FALLBACK_MIN_KEY).toDoubleOrNull() ?: 0.1

    fun isPerKmToggle(): Boolean = get(PER_KM_TOGGLE_KEY).toBoolean()
    fun minPerKm(): Double = get(MIN_PER_KM_KEY).toDoubleOrNull() ?: 2.0
    fun rapidoRate(): Double = get(RAPI_DO_RATE_KEY).toDoubleOrNull() ?: 0.0
    fun uberRate(): Double = get(UBER_RATE_KEY).toDoubleOrNull() ?: 0.0
    fun porterRate(): Double = get(PORTER_RATE_KEY).toDoubleOrNull() ?: 0.0

    fun isExtraToggle(): Boolean = get(EXTRA_TOGGLE_KEY).toBoolean()
    fun minExtra(): Double = get(MIN_EXTRA_KEY).toDoubleOrNull() ?: 0.0

    fun goToKeywords(): String = get(GO_TO_KEY)
    fun blockedAreas(): String = get(BLOCKED_AREAS_KEY)
    fun isBlockedArea(text: String): Boolean {
        val keywords = blockedAreas().split(",").map { it.trim().lowercase() }
        return keywords.any { text.lowercase().contains(it) }
    }

    fun isMultipleRides(): Boolean = get(MULTIPLE_RIDES_KEY).toBoolean()
    fun isFloatingButtonEnabled(): Boolean = get(FLOATING_BUTTON_KEY).toBoolean()
    fun isScreenOffWake(): Boolean = get(SCREEN_OFF_KEY).toBoolean()

    fun boostSaver(): String = get(BOOST_KEY)
    fun binaLabel(): Boolean = get(BINA_LABEL_KEY).toBoolean()

    fun engineEnabled(): Boolean = get(ENGINE_KEY).toBoolean()
    fun saveEngineEnabled(v: Boolean) { save(ENGINE_KEY, v.toString()) }

    fun serviceMode(): String = get(MODE_KEY)
    fun saveServiceMode(v: String) { save(MODE_KEY, v) }

    fun saveString(key: String, value: String) {
        val mappedKey = when (key) {
            "pref_booking_type" -> TYPE_KEY
            "pref_trip_distance_min" -> DISTANCE_MIN_KEY
            "pref_trip_distance_max" -> DISTANCE_MAX_KEY
            "pref_pickup_distance_max" -> PICKUP_MAX_KEY
            "pref_min_fare" -> KAMAI_MIN_KEY
            "pref_max_fare" -> KAMAI_MAX_KEY
            "pref_fallback_min_km" -> FALLBACK_MIN_KEY
            "pref_per_km_toggle" -> PER_KM_TOGGLE_KEY
            "pref_min_per_km" -> MIN_PER_KM_KEY
            "pref_rapido_rate" -> RAPI_DO_RATE_KEY
            "pref_uber_rate" -> UBER_RATE_KEY
            "pref_porter_rate" -> PORTER_RATE_KEY
            "pref_extra_toggle" -> EXTRA_TOGGLE_KEY
            "pref_min_extra" -> MIN_EXTRA_KEY
            "pref_go_to_keywords" -> GO_TO_KEY
            "pref_blocked_areas_keywords" -> BLOCKED_AREAS_KEY
            "pref_multiple_rides" -> MULTIPLE_RIDES_KEY
            "pref_floating_button" -> FLOATING_BUTTON_KEY
            "pref_screen_off_wake" -> SCREEN_OFF_KEY
            "pref_boost_saver" -> BOOST_KEY
            "pref_bina_label" -> BINA_LABEL_KEY
            else -> key
        }
        save(mappedKey, value)
    }

    fun saveTripDistanceMin(v: String) { save(DISTANCE_MIN_KEY, v) }
    fun saveTripDistanceMax(v: String) { save(DISTANCE_MAX_KEY, v) }
    fun savePickupDistanceMax(v: String) { save(PICKUP_MAX_KEY, v) }
    fun saveMinFare(v: String) { save(KAMAI_MIN_KEY, v) }
    fun saveMaxFare(v: String) { save(KAMAI_MAX_KEY, v) }
    fun saveFallbackMinKm(v: String) { save(FALLBACK_MIN_KEY, v) }
    fun savePerKmToggle(v: String) { save(PER_KM_TOGGLE_KEY, v) }
    fun saveMinPerKm(v: String) { save(MIN_PER_KM_KEY, v) }
    fun saveRapidoRate(v: String) { save(RAPI_DO_RATE_KEY, v) }
    fun saveUberRate(v: String) { save(UBER_RATE_KEY, v) }
    fun savePorterRate(v: String) { save(PORTER_RATE_KEY, v) }
    fun saveExtraToggle(v: String) { save(EXTRA_TOGGLE_KEY, v) }
    fun saveMinExtra(v: String) { save(MIN_EXTRA_KEY, v) }
    fun saveGoToKeywords(v: String) { save(GO_TO_KEY, v) }
    fun saveBlockedAreas(v: String) { save(BLOCKED_AREAS_KEY, v) }
    fun saveMultipleRides(v: String) { save(MULTIPLE_RIDES_KEY, v) }
    fun saveFloatingButton(v: String) { save(FLOATING_BUTTON_KEY, v) }
    fun saveScreenOffWake(v: String) { save(SCREEN_OFF_KEY, v) }
    fun saveBoostSaver(v: String) { save(BOOST_KEY, v) }
    fun saveBinaLabel(v: String) { save(BINA_LABEL_KEY, v) }

    companion object {
        fun create(context: Context): RulesPrefs {
            return RulesPrefs(context.getSharedPreferences("com.example.app404.rules", Context.MODE_PRIVATE))
        }
    }
}
