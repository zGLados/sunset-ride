package io.github.zglados.sunsetride

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Saves a backup, deletes everything like on a new phone, and loads it twice. */
@RunWith(AndroidJUnit4::class)
class BackupLoadTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun movesToNewPhone() = runBlocking {
        val database = RideDatabase.get(context)
        val dao = database.recordings()
        suspend fun clear() {
            dao.finished().forEach { dao.delete(it.id) }
            database.strava().deleteAll()
        }
        clear()
        val file = File(context.cacheDir, "test-backup.zip")
        try {
            val ride = Recording(startMillis = 1_700_000_000_000, endMillis = 1_700_000_900_000, movingMillis = 900_000, meters = 4500.0, climbMeters = 12.0)
            val old = dao.add(ride)
            dao.addPoints(List(900) { TrackPoint(old, 0, GpsPoint(1_700_000_000_000 + it * 1000, 25.77 + it * 4.5e-5, -80.19, 4f, 10.0, 5f)) })
            val imported = StravaRide(5, 1_600_000_000, "Loop", "Ride", false, 3000, 2900, 15_000.0, 20.0, 300.0)
            database.strava().save(listOf(imported))
            val points = dao.points(old)
            saveBackup(context, Store(context).backup, file.outputStream())
            clear()

            // A cut file changes nothing
            val cut = File(context.cacheDir, "test-cut.zip").apply { writeBytes(file.readBytes().let { it.copyOf(it.size / 2) }) }
            assertThrows(ImportException::class.java) { runBlocking { loadBackup(context, cut) } }
            assertTrue(dao.finished().isEmpty() && database.strava().all().isEmpty())

            repeat(2) { loadBackup(context, file) }
            val new = dao.finished().single()
            assertEquals(ride, new.copy(id = 0))
            assertEquals(points.map { it.gps }, dao.points(new.id).map { it.gps })
            assertEquals(listOf(imported), database.strava().all())
        } finally {
            clear()
            file.delete()
        }
    }
}
