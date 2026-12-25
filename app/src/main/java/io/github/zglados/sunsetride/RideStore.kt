package io.github.zglados.sunsetride

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert

@Dao
interface StravaRideDao {
    @Query("SELECT * FROM strava_rides ORDER BY startEpochSecond DESC")
    suspend fun all(): List<StravaRide>

    /** A ride with a known Strava ID is updated, not added again. */
    @Upsert
    suspend fun save(rides: List<StravaRide>)

    @Query("DELETE FROM strava_rides")
    suspend fun deleteAll()
}

/** Imported rides only. Rides from Health Connect are always read fresh and never copied. */
@Database(entities = [StravaRide::class], version = 1)
abstract class RideDatabase : RoomDatabase() {
    abstract fun strava(): StravaRideDao

    companion object {
        @Volatile private var instance: RideDatabase? = null

        fun get(context: Context): RideDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, RideDatabase::class.java, "rides.db")
                .build().also { instance = it }
        }
    }
}
