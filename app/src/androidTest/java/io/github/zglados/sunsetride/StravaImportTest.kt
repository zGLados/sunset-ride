package io.github.zglados.sunsetride

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Imports a made-up export twice, next to the same ride in Health Connect: it must count once. */
@RunWith(AndroidJUnit4::class)
class StravaImportTest {
    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        *(HealthData.requested + "android.permission.health.WRITE_EXERCISE").toTypedArray(),
    )

    @Test
    fun importedRideCountsOnce() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val start = Instant.now().truncatedTo(ChronoUnit.SECONDS).minus(5, ChronoUnit.DAYS)
        val end = start.plus(62, ChronoUnit.MINUTES)
        HealthConnectClient.getOrCreate(context).insertRecords(
            listOf(
                ExerciseSessionRecord(
                    startTime = start, startZoneOffset = ZoneOffset.UTC, endTime = end, endZoneOffset = ZoneOffset.UTC,
                    metadata = Metadata.manualEntry(), exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_BIKING,
                ),
            ),
        )

        fun day(time: Instant) =
            DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm:ss a", Locale.US).withZone(ZoneOffset.UTC).format(time)
        val old = start.minus(400, ChronoUnit.DAYS)
        val csv = "Activity ID,Activity Date,Activity Name,Activity Type,Elapsed Time,Distance,Distance\n" +
            "1,\"${day(start.plusSeconds(30))}\",Loop,Ride,3720,21.40,21400.0\n" +
            "2,\"${day(old)}\",Old ride,Ride,3000,18.00,18000.0\n" +
            "3,\"${day(old)}\",Jog,Run,1800,5.00,5000.0\n"
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use {
                it.putNextEntry(ZipEntry("activities.csv"))
                it.write(csv.toByteArray())
                it.closeEntry()
            }
        }.toByteArray()

        val dao = RideDatabase.get(context).strava()
        dao.deleteAll()
        repeat(2) { dao.save(readStravaExport(zip.inputStream()).rides) }
        assertEquals(listOf(1L, 2L), dao.all().map { it.id })

        val health = HealthData(context).bikeRides()
        assertTrue(health.any { it.start == start })
        val rides = mergeRides(health, dao.all())
        assertEquals(health.size + 1, rides.size)
        assertEquals("Distance comes from the import", 21.4, rides.first { it.start == start }.km!!, 0.01)

        ActivityScenario.launch(MainActivity::class.java).use {
            Thread.sleep(6000)
            InstrumentationRegistry.getInstrumentation().uiAutomation
                .executeShellCommand("screencap -p /sdcard/Download/import.png").close()
            Thread.sleep(3000)
        }
        dao.deleteAll()
        assertTrue(dao.all().isEmpty())
    }
}
