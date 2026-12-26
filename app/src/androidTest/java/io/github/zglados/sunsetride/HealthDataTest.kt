package io.github.zglados.sunsetride

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Mass
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

/** Writes a sample ride and weight to Health Connect and reads both back with the app's own code. */
@RunWith(AndroidJUnit4::class)
class HealthDataTest {
    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        *(HealthData.requested + listOf("EXERCISE", "DISTANCE", "WEIGHT").map { "android.permission.health.WRITE_$it" })
            .toTypedArray(),
    )

    @Test
    fun readsRideAndWeight() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val end = Instant.now().truncatedTo(ChronoUnit.SECONDS).minus(1, ChronoUnit.HOURS)
        val start = end.minus(45, ChronoUnit.MINUTES)
        val utc = ZoneOffset.UTC
        HealthConnectClient.getOrCreate(context).insertRecords(
            listOf(
                ExerciseSessionRecord(
                    startTime = start, startZoneOffset = utc, endTime = end, endZoneOffset = utc,
                    metadata = Metadata.manualEntry(),
                    exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_BIKING, title = "Test ride",
                ),
                DistanceRecord(
                    startTime = start, startZoneOffset = utc, endTime = end, endZoneOffset = utc,
                    distance = Length.kilometers(17.5), metadata = Metadata.manualEntry(),
                ),
                WeightRecord(time = end, zoneOffset = utc, weight = Mass.kilograms(79.8), metadata = Metadata.manualEntry()),
            ),
        )

        val data = HealthData(context).load()
        val ride = data.workouts!!.first { it.start == start }
        assertEquals(45, ride.minutes)
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_BIKING, ride.type)
        assertEquals(17.5, ride.km!!, 0.01)
        assertNull("Climb was not written", ride.climbMeters)
        // The widget reads fewer details, but needs the distance for the same level as the app
        val quick = HealthData(context).bikeRides(details = false).first { it.start == start }
        assertEquals(17.5, quick.km!!, 0.01)
        assertEquals(17.5, HealthData(context).bikeRides().first { it.start == start }.km!!, 0.01)
        assertEquals(79.8, data.weighIns!!.first { it.time == end }.kg, 0.01)
    }
}
