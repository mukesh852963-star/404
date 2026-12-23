package com.example.app404

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "booking_logs")
data class BookingLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val appName: String,
    val fare: Double,
    val pickupKm: Double,
    val tripKm: Double,
    val dropPickup: String,
    val fullCardText: String = "",
    val status: String,
    val reason: String,
    val timestamp: Long = System.currentTimeMillis()
)