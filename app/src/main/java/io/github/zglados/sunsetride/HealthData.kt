package io.github.zglados.sunsetride

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ElevationGainedRecord
import androidx.health.connect.client.records.ExerciseRouteResult
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SpeedRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.reflect.KClass

/** One workout. A null value means that the source app did not deliver it (or access was denied). */
data class Workout(
    val start: Instant,
    val minutes: Long,
    val type: Int,
    val title: String?,
    val source: String,
    val km: Double?,
    val climbMeters: Double?,
    val totalKcal: Double?,
    val activeKcal: Double?,
    val speedSamples: Int?,
    val heartRateSamples: Int?,
    val hasRoute: Boolean,
)

data class Snapshot(val workouts: List<Workout>?, val weighIns: List<WeighIn>?)

/** Reads workouts and weight from Health Connect. Never writes. */
class HealthData(private val context: Context) {
    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    fun status(): Int = HealthConnectClient.getSdkStatus(context)

    suspend fun granted(): Set<String> = client.permissionController.getGrantedPermissions()

    /** What to ask for: background access only where this phone supports it. */
    fun permissionsToRequest(): Set<String> =
        if (canReadInBackground()) requested + HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND else requested

    fun canReadInBackground(): Boolean = status() == HealthConnectClient.SDK_AVAILABLE &&
        client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
        HealthConnectFeatures.FEATURE_STATUS_AVAILABLE

    suspend fun load(days: Long = 90): Snapshot {
        val granted = granted()
        val range = TimeRangeFilter.after(Instant.now().minus(days, ChronoUnit.DAYS))
        val workouts = read(ExerciseSessionRecord::class, range, granted, limit = 20)?.map { workout(it, granted) }
        val weighIns = read(WeightRecord::class, range, granted, limit = 30)
            ?.map { WeighIn(it.time, it.weight.inKilograms, it.metadata.dataOrigin.packageName) }
        return Snapshot(workouts, weighIns)
    }

    /** All bike rides Health Connect holds. Without [details] only start, duration, title and distance, which takes far fewer reads. */
    suspend fun bikeRides(details: Boolean = true): List<HealthRide> {
        if (status() != HealthConnectClient.SDK_AVAILABLE) return emptyList()
        val granted = granted()
        if (HealthPermission.getReadPermission(ExerciseSessionRecord::class) !in granted) return emptyList()
        val sessions = mutableListOf<ExerciseSessionRecord>()
        var page: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(ExerciseSessionRecord::class, TimeRangeFilter.after(Instant.EPOCH), pageToken = page),
            )
            sessions += response.records
            page = response.pageToken
        } while (!page.isNullOrEmpty())
        val bike = sessions.filter { it.exerciseType in bikeTypes }
        // The distance limits the time that counts, so the widget needs it for the same level as the app.
        val distances = if (details) emptyList() else distances(bike, granted)
        return bike.map {
            val w = workout(it, if (details) granted else emptySet())
            HealthRide(
                w.start, w.minutes, w.title, it.exerciseType == ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY,
                if (details) w.km else distanceOf(it, distances), w.climbMeters, w.totalKcal ?: w.activeKcal,
            )
        }
    }

    /** All distances from the apps that recorded [sessions], in few reads instead of one for each ride. */
    private suspend fun distances(sessions: List<ExerciseSessionRecord>, granted: Set<String>): List<DistanceRecord> {
        if (sessions.isEmpty() || HealthPermission.getReadPermission(DistanceRecord::class) !in granted) return emptyList()
        val all = mutableListOf<DistanceRecord>()
        var page: String? = null
        do {
            val response = client.readRecords(
                ReadRecordsRequest(
                    DistanceRecord::class, TimeRangeFilter.between(sessions.minOf { it.startTime }, sessions.maxOf { it.endTime }),
                    dataOriginFilter = sessions.map { it.metadata.dataOrigin }.toSet(), pageSize = 5000, pageToken = page,
                ),
            )
            all += response.records
            page = response.pageToken
        } while (!page.isNullOrEmpty())
        return all
    }

    private fun distanceOf(session: ExerciseSessionRecord, distances: List<DistanceRecord>): Double? = distances
        .filter { it.metadata.dataOrigin == session.metadata.dataOrigin && it.startTime >= session.startTime && it.startTime < session.endTime }
        .ifEmpty { null }?.sumOf { it.distance.inKilometers }

    /** Weigh-ins of the last year, newest first. */
    suspend fun weighIns(): List<WeighIn> {
        if (status() != HealthConnectClient.SDK_AVAILABLE) return emptyList()
        val range = TimeRangeFilter.after(Instant.now().minus(365, ChronoUnit.DAYS))
        return read(WeightRecord::class, range, granted()).orEmpty()
            .map { WeighIn(it.time, it.weight.inKilograms, it.metadata.dataOrigin.packageName) }
    }

    private suspend fun workout(session: ExerciseSessionRecord, granted: Set<String>): Workout {
        val origin = session.metadata.dataOrigin
        val range = TimeRangeFilter.between(session.startTime, session.endTime)
        // Only values from the app that recorded the workout, so other apps do not count twice.
        suspend fun <T : Record> values(type: KClass<T>): List<T>? =
            read(type, range, granted)?.filter { it.metadata.dataOrigin == origin }?.ifEmpty { null }

        return Workout(
            start = session.startTime,
            minutes = Duration.between(session.startTime, session.endTime).toMinutes(),
            type = session.exerciseType,
            title = session.title,
            source = origin.packageName,
            km = values(DistanceRecord::class)?.sumOf { it.distance.inKilometers },
            climbMeters = values(ElevationGainedRecord::class)?.sumOf { it.elevation.inMeters },
            totalKcal = values(TotalCaloriesBurnedRecord::class)?.sumOf { it.energy.inKilocalories },
            activeKcal = values(ActiveCaloriesBurnedRecord::class)?.sumOf { it.energy.inKilocalories },
            speedSamples = values(SpeedRecord::class)?.sumOf { it.samples.size },
            heartRateSamples = values(HeartRateRecord::class)?.sumOf { it.samples.size },
            hasRoute = session.exerciseRouteResult !is ExerciseRouteResult.NoData,
        )
    }

    /** Newest records first; null without permission. */
    private suspend fun <T : Record> read(
        type: KClass<T>,
        range: TimeRangeFilter,
        granted: Set<String>,
        limit: Int = 1000,
    ): List<T>? {
        if (HealthPermission.getReadPermission(type) !in granted) return null
        return client.readRecords(
            ReadRecordsRequest(type, range, ascendingOrder = false, pageSize = limit),
        ).records
    }

    companion object {
        private val bikeTypes = setOf(
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING, ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY,
        )
        private val types = listOf(
            ExerciseSessionRecord::class, DistanceRecord::class, ElevationGainedRecord::class,
            SpeedRecord::class, TotalCaloriesBurnedRecord::class, ActiveCaloriesBurnedRecord::class,
            HeartRateRecord::class, WeightRecord::class,
        )
        val readPermissions: Set<String> = types.map { HealthPermission.getReadPermission(it) }.toSet()
        val requested: Set<String> = readPermissions + HealthPermission.PERMISSION_READ_HEALTH_DATA_HISTORY
    }
}
