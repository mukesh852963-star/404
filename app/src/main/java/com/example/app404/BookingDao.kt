package com.example.app404

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Delete
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

@Dao
interface BookingDao {

    @androidx.room.Insert
    suspend fun insert(entity: BookingLogEntity): Long

    @Query("UPDATE booking_logs SET accepted = :accepted, reason = :reason WHERE id = :id")
    suspend fun updateStatusById(id: Long, accepted: Boolean, reason: String)

    @Query("DELETE FROM booking_logs")
    suspend fun clearAll()

    @Query("SELECT * FROM booking_logs ORDER BY timestamp DESC")
    fun getAllFlow(): Flow<List<BookingLogEntity>>

    @Query("SELECT * FROM booking_logs WHERE CAST(strftime('%s', datetime(timestamp / 1000, 'unixepoch')) AS INTEGER) >= :startOfDay ORDER BY timestamp DESC")
    fun getTodayFlow(startOfDay: Long): Flow<List<BookingLogEntity>>

    @Query("SELECT * FROM booking_logs WHERE CAST(strftime('%s', datetime(timestamp / 1000, 'unixepoch')) AS INTEGER) >= :startOfDay AND CAST(strftime('%s', datetime(timestamp / 1000, 'unixepoch')) AS INTEGER) < :startOfTomorrow ORDER BY timestamp DESC")
    fun getRangeFlow(startOfDay: Long, startOfTomorrow: Long): Flow<List<BookingLogEntity>>

    @Query("SELECT fare FROM booking_logs")
    fun getAllFaresFlow(): Flow<List<Double>>

    @Query("SELECT COUNT(*) FROM booking_logs")
    fun getCountFlow(): Flow<Int>
}
