package io.github.zglados.sunsetride

import android.content.Context
import androidx.room.AutoMigration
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

/** Imported and recorded rides only. Rides from Health Connect are always read fresh and never copied. */
@Database(
    entities = [StravaRide::class, Recording::class, TrackPoint::class], version = 3,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3)],
)
abstract class RideDatabase : RoomDatabase() {
    abstract fun strava(): StravaRideDao
    abstract fun recordings(): RecordingDao

    companion object {
        @Volatile private var instance: RideDatabase? = null

        fun get(context: Context): RideDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, RideDatabase::class.java, "rides.db")
                .build().also { instance = it }
        }
    }
}
