package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface CoPilotDao {
    @Query("SELECT * FROM ride_logs ORDER BY timestampMillis DESC LIMIT 300")
    fun observeRideLogs(): Flow<List<RideLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRideLog(log: RideLogEntity): Long

    @Query("UPDATE ride_logs SET accepted = :accepted, statusCode = :statusCode WHERE id = :id")
    suspend fun updateRideOutcome(id: Long, accepted: Boolean, statusCode: String)

    @Query("DELETE FROM ride_logs")
    suspend fun clearAllRideLogs()

    @Query("SELECT COUNT(*) FROM ride_logs")
    suspend fun getRideLogsCount(): Int
}

@Database(
    entities = [RideLogEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun coPilotDao(): CoPilotDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "ride_profit_copilot.db"
                )
                    .fallbackToDestructiveMigration(true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
