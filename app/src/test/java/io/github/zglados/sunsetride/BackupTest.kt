package io.github.zglados.sunsetride

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class BackupTest {
    private fun at(second: Long) = Instant.ofEpochSecond(1_700_000_000 + second)
    private val settings = BackupSettings(
        Goals(120, 84, 4), false, listOf(Pause(at(0), at(500)), Pause(at(900), null)), Reminder(true, 12, 23, 7), setOf("first", "far"), 8,
    )
    private val imported = listOf(
        StravaRide(1, 1_600_000_000, "Rain, \"wind\"\nand sun", "Ride", false, 3000, null, 15_000.5, null, 312.0),
        StravaRide(2, 1_600_100_000, "", "Virtual Ride", true, 3000, 2900, 0.0, 12.0, null),
    )
    private val recordings = listOf(
        Recording(7, 1_700_000_000_000, 1_700_003_000_000, 2_473_000, 14_736.110212521915, 21.48),
        Recording(9, 1_700_100_000_000, 1_700_103_000_000, 100, 150.0, 0.0),
    )
    private val tracks = mapOf(
        7L to List(1203) { TrackPoint(7, it / 600, GpsPoint(1_700_000_000_000 + it * 1000, 25.77 + it * 1e-5, -80.19, 3.79f, 10.0 + it, 5.5f, 1.5f)) },
        9L to listOf(TrackPoint(9, 0, GpsPoint(1_700_100_000_000, 25.77, -80.19, 5f, null, null))),
    )
    private val picture = byteArrayOf(1, 2, 0, -1)

    private fun file(): ByteArray = runBlocking {
        ByteArrayOutputStream().also { out ->
            writeBackup(Backup(at(1), settings, imported, recordings, picture), out) { tracks.getValue(it.id) }
        }.toByteArray()
    }

    /** The same file with one entry changed, or left out. */
    private fun changed(name: String, change: (String) -> String?): ByteArray = ByteArrayOutputStream().also { out ->
        val from = ZipInputStream(file().inputStream())
        ZipOutputStream(out).use { to ->
            generateSequence { from.nextEntry }.forEach { entry ->
                val bytes = from.readBytes()
                val new = if (entry.name == name) change(bytes.decodeToString())?.toByteArray() else bytes
                if (new != null) {
                    to.putNextEntry(ZipEntry(entry.name))
                    to.write(new)
                    to.closeEntry()
                }
            }
        }
    }.toByteArray()

    private fun error(bytes: ByteArray) =
        assertThrows(ImportException::class.java) { runBlocking { readBackup(bytes.inputStream()) } }.message!!

    @Test
    fun olderBackupsHaveTheStandardSpeed() = runBlocking {
        val old = changed("settings.csv") { text -> text.lines().filterNot { it.startsWith("minRideKmh") }.joinToString("\n") }
        assertEquals(settings.copy(minRideKmh = RideMeter.MIN_KMH), readBackup(old.inputStream()).settings)
    }

    @Test
    fun everythingComesBack() = runBlocking {
        val points = mutableListOf<TrackPoint>()
        var first: List<Recording>? = null
        val read = readBackup(file().inputStream(), { assertTrue(points.isEmpty()); first = it }, { points += it })
        assertEquals(at(1), read.created)
        assertEquals(settings, read.settings)
        assertEquals(imported, read.imported)
        assertEquals(recordings, read.recordings)
        assertEquals(recordings, first)
        assertArrayEquals(picture, read.picture)
        assertEquals(tracks.values.flatten(), points)
    }

    @Test
    fun backupWithoutHeightAccuracyComesBack() = runBlocking {
        val points = mutableListOf<TrackPoint>()
        // Before v0.0.11 the lines of the positions had one value less
        val old = changed("tracks.csv") { text ->
            text.trim().lines().joinToString("\n", postfix = "\n") { if (it.count { c -> c == ',' } == 7) it.substringBeforeLast(',') else it }
        }
        readBackup(old.inputStream(), {}, { points += it })
        assertEquals(tracks.values.flatten().map { it.copy(altitudeAccuracy = null) }, points)
    }

    @Test
    fun emptyAppCanBeSaved() = runBlocking {
        val none = BackupSettings(Goals(), true, emptyList(), Reminder(), emptySet())
        val out = ByteArrayOutputStream()
        writeBackup(Backup(at(1), none, emptyList(), emptyList(), null), out) { emptyList() }
        val read = readBackup(out.toByteArray().inputStream())
        assertEquals(none, read.settings)
        assertTrue(read.recordings.isEmpty() && read.imported.isEmpty() && read.picture == null)
    }

    @Test
    fun damagedFilesAreRefused() {
        val whole = file()
        for (size in listOf(0, 10, whole.size / 4, whole.size / 2)) error(whole.copyOf(size))
        for (name in listOf("imported.csv", "recordings.csv", "tracks.csv")) {
            assertTrue(name, "damaged" in error(changed(name) { null }))
            assertTrue(name, "damaged" in error(changed(name) { it.lines().dropLast(2).joinToString("\n") }))
        }
        assertTrue("not a backup" in error(changed("settings.csv") { null }))
        assertTrue("newer version" in error(changed("settings.csv") { it.replace("format,1", "format,2") }))
    }

    @Test
    fun pausesAndBadgesAreAdded() {
        val here = BackupSettings(Goals(), true, listOf(Pause(at(400), at(600))), Reminder(), setOf("week"))
        val both = settings.addedTo(here)
        assertEquals(settings.goals, both.goals)
        assertEquals("The overlapping pause of this phone wins", listOf(Pause(at(400), at(600)), Pause(at(900), null)), both.pauses)
        assertEquals(setOf("week", "first", "far"), both.seenBadges)
        assertEquals("Twice is the same as once", both, settings.addedTo(both))
    }
}
