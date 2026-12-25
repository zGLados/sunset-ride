package io.github.zglados.sunsetride

import android.graphics.Color
import android.widget.LinearLayout
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Mass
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
import kotlin.math.sin

/** Imports a made-up export twice, next to the same ride in Health Connect: it must count once. */
@RunWith(AndroidJUnit4::class)
class StravaImportTest {
    @get:Rule
    val permissions: GrantPermissionRule = GrantPermissionRule.grant(
        *(HealthData.requested + listOf("EXERCISE", "WEIGHT").map { "android.permission.health.WRITE_$it" }).toTypedArray(),
    )

    private fun shot(name: String) {
        Thread.sleep(2500)
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("screencap -p /sdcard/Download/app-$name.png").close()
        Thread.sleep(1500)
    }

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

        // A few more made-up rides and weigh-ins, so the screenshots show the charts filled.
        dao.save(
            List(24) { i ->
                val time = start.minus(2L + i * 3, ChronoUnit.DAYS).epochSecond
                val seconds = 2400L + i * 37 % 60 * 60
                StravaRide(100L + i, time, "Sample ride", "Ride", false, seconds, seconds, seconds * 6.1, 90.0, seconds * .13)
            },
        )
        HealthConnectClient.getOrCreate(context).insertRecords(
            List(60) { i ->
                WeightRecord(
                    time = Instant.now().minus(i.toLong(), ChronoUnit.DAYS).minusSeconds(60), zoneOffset = ZoneOffset.UTC,
                    weight = Mass.kilograms(80 + i * .03 + sin(i * 2.4) * .4), metadata = Metadata.manualEntry(),
                )
            },
        )
        ActivityScenario.launch(MainActivity::class.java).use { app ->
            Thread.sleep(5000)
            for (screen in Screen.entries) {
                app.onActivity { it.screen = screen }
                shot(screen.name.lowercase())
            }
        }
        // The widget in its five states, drawn like on a home screen
        val now = Instant.now()
        ActivityScenario.launch(MainActivity::class.java).use { app ->
            app.onActivity { activity ->
                val list = LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(40, 300, 40, 40)
                    setBackgroundColor(Color.DKGRAY)
                }
                for (hoursAgo in listOf(null, 5L, 40L, 90L)) {
                    val progress = Progress(60.0, hoursAgo?.let { now.minus(it, ChronoUnit.HOURS) })
                    val view = RideWidget.views(activity, progress.at(now, Goals())).apply(activity, list)
                    list.addView(view, LinearLayout.LayoutParams(800, 260).apply { bottomMargin = 40 })
                }
                val paused = Progress(60.0, now.minus(60, ChronoUnit.HOURS)).at(now, Goals(), listOf(Pause(now.minus(9, ChronoUnit.HOURS), null)))
                list.addView(RideWidget.views(activity, paused).apply(activity, list), LinearLayout.LayoutParams(800, 260))
                activity.setContentView(list)
            }
            shot("widget")
        }
        // A running pause, and the reminder settings
        val store = Store(context)
        store.pauses = listOf(Pause(now.minus(20, ChronoUnit.MINUTES), null))
        store.reminder = Reminder(on = true)
        ActivityScenario.launch(MainActivity::class.java).use { app ->
            Thread.sleep(5000)
            shot("paused")
            app.onActivity { it.screen = Screen.RIDES }
            shot("pause")
        }
        assertEquals("No ride since the pause began", null, store.pauses.single().end)
        store.pauses = emptyList()
        store.reminder = Reminder()
        dao.deleteAll()
        assertTrue(dao.all().isEmpty())
    }
}
