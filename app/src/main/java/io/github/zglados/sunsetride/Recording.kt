package io.github.zglados.sunsetride

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import java.time.Instant

/** A ride recorded by this app. Without an end it is still running, or it was interrupted. Times in milliseconds. */
@Entity(tableName = "recordings")
data class Recording(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startMillis: Long,
    val endMillis: Long? = null,
    val movingMillis: Long = 0,
    val meters: Double = 0.0,
    val climbMeters: Double = 0.0,
    val paused: Boolean = false,
) {
    val start: Instant get() = Instant.ofEpochMilli(startMillis)
    val km get() = meters / 1000

    fun with(meter: RideMeter) =
        copy(movingMillis = meter.movingMillis, meters = meter.meters, climbMeters = meter.climbMeters)

    /** The values to keep when the ride is over. */
    fun finishedWith(meter: RideMeter) = with(meter).copy(climbMeters = meter.climbWithoutEnd)

    companion object {
        /** Less is a test or a wrong tap and is not kept. */
        const val MIN_METERS = 100.0
    }
}

/** The track stays on the phone: it shows where the user lives. */
@Entity(tableName = "track_points", indices = [Index("recordingId")])
data class TrackPoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val recordingId: Long,
    val segment: Int,
    val time: Long,
    val lat: Double,
    val lon: Double,
    val accuracy: Float,
    val altitude: Double?,
    val speed: Float?,
    val altitudeAccuracy: Float? = null,
) {
    constructor(recordingId: Long, segment: Int, p: GpsPoint) :
        this(0, recordingId, segment, p.time, p.lat, p.lon, p.accuracy, p.altitude, p.speed, p.altitudeAccuracy)

    val gps get() = GpsPoint(time, lat, lon, accuracy, altitude, speed, altitudeAccuracy)
}

/** The state of an interrupted recording, worked out again from its track. */
fun replay(points: List<TrackPoint>, minKmh: Int) = RideMeter(minKmh).apply {
    for (point in points) {
        if (point.segment != segment) newSegment(point.segment)
        add(point.gps)
    }
}

@Dao
interface RecordingDao {
    @Query("SELECT * FROM recordings WHERE endMillis IS NOT NULL ORDER BY startMillis DESC")
    suspend fun finished(): List<Recording>

    @Query("SELECT * FROM recordings WHERE endMillis IS NULL ORDER BY id DESC LIMIT 1")
    suspend fun unfinished(): Recording?

    @Query("SELECT * FROM track_points WHERE recordingId = :id ORDER BY id")
    suspend fun points(id: Long): List<TrackPoint>

    @Query("SELECT MAX(time) FROM track_points WHERE recordingId = :id")
    suspend fun lastTime(id: Long): Long?

    @Insert
    suspend fun add(recording: Recording): Long

    @Update
    suspend fun update(recording: Recording)

    @Insert
    suspend fun addPoints(points: List<TrackPoint>)

    @Transaction
    suspend fun save(recording: Recording, points: List<TrackPoint>) {
        addPoints(points)
        update(recording)
    }

    @Query("DELETE FROM recordings WHERE id = :id")
    suspend fun deleteRecording(id: Long)

    @Query("DELETE FROM track_points WHERE recordingId = :id")
    suspend fun deletePoints(id: Long)

    @Transaction
    suspend fun delete(id: Long) {
        deletePoints(id)
        deleteRecording(id)
    }

    /** Ends a recording. False if it was too short and is gone. */
    @Transaction
    suspend fun finish(recording: Recording, endMillis: Long): Boolean {
        if (recording.meters < Recording.MIN_METERS) {
            delete(recording.id)
            return false
        }
        update(recording.copy(endMillis = maxOf(endMillis, recording.startMillis), paused = false))
        return true
    }
}
