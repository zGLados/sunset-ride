package io.github.zglados.sunsetride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** All data here is made up. */
class StravaExportTest {
    private val englishHeader = "Activity ID,Activity Date,Activity Name,Activity Type,Activity Description," +
        "Elapsed Time,Distance,Filename,Elapsed Time,Moving Time,Distance,Elevation Gain,Calories"
    private val english = """
        1,"Dec 5, 2025, 2:42:11 PM","Loop, with ""friends"" too",Ride,"Two
        lines",3720,"21.40",activities/9.fit.gz,3720.0,3480.0,21400.5,132.0,476.0
        2,"Sep 1, 2025, 12:05:00 AM",Zone 2,Virtual Ride,,1800,15.00,,1800.0,1800.0,15000.0,,
        3,"Sep 2, 2025, 7:00:00 AM",Jog,Run,,1800,5.00,,1800.0,1800.0,5000.0,,
        4,not a date,Broken,Ride,,1800,5.00,,1800.0,1800.0,5000.0,,
    """.trimIndent()

    private fun parse(csv: String) = parseActivities(csv.reader())

    @Test
    fun english() {
        val export = parse("\uFEFF$englishHeader\r\n$english\r\n")
        assertEquals(listOf(1L, 2L), export.rides.map { it.id })
        assertEquals(mapOf("Run" to 1), export.otherTypes)
        assertEquals(1, export.unreadable)
        val ride = export.rides[0]
        assertEquals("Loop, with \"friends\" too", ride.name)
        assertEquals(Instant.parse("2025-12-05T14:42:11Z"), ride.start)
        assertEquals(3720L, ride.elapsedSeconds)
        assertEquals(3480L, ride.movingSeconds)
        assertEquals(21400.5, ride.meters, 0.01)
        assertEquals(132.0, ride.climbMeters!!, 0.01)
        assertFalse(ride.indoor)
        val indoor = export.rides[1]
        assertTrue(indoor.indoor)
        assertEquals(Instant.parse("2025-09-01T00:05:00Z"), indoor.start)
        assertNull(indoor.climbMeters)
    }

    @Test
    fun german() {
        val export = parse(
            "Aktivitäts-ID,Aktivitätsdatum,Name der Aktivität,Aktivitätsart,Verstrichene Zeit,Distanz," +
                "Verstrichene Zeit,Bewegungszeit,Distanz,Höhenzunahme,Kalorien\n" +
                "7,\"05.12.2025, 14:42:11\",Feierabendrunde,Radfahrt,3720,\"21,40\",3720.0,3480.0,21400.5,\"132,5\",476\n" +
                "8,\"06.12.2025, 08:00:00\",Lauf,Lauf,3720,\"5,00\",3720.0,3480.0,5000.0,1,1\n",
        )
        val ride = export.rides.single()
        assertEquals(Instant.parse("2025-12-05T14:42:11Z"), ride.start)
        assertEquals(21400.5, ride.meters, 0.01)
        assertEquals(132.5, ride.climbMeters!!, 0.01)
        assertEquals(mapOf("Lauf" to 1), export.otherTypes)
    }

    @Test
    fun singleDistanceColumnIsInKilometres() {
        val export = parse("Activity ID,Activity Date,Activity Type,Elapsed Time,Distance\n1,\"Dec 5, 2025, 2:42:11 PM\",Ride,60,1.5")
        assertEquals(1500.0, export.rides.single().meters, 0.01)
    }

    @Test
    fun unknownFormatsAreRefused() {
        val missing = assertThrows(ImportException::class.java) { parse("Id,Fecha,Tipo\n1,2,3") }
        assertTrue(missing.message!!.contains("fecha"))
        assertThrows(ImportException::class.java) { parse("") }
        // Both distance columns in kilometres: refuse instead of guessing
        assertThrows(ImportException::class.java) {
            parse("Activity ID,Activity Date,Activity Type,Elapsed Time,Distance,Distance\n1,\"Dec 5, 2025, 2:42:11 PM\",Ride,60,21.4,21.4")
        }
        // Only unknown dates
        assertThrows(ImportException::class.java) {
            parse("Activity ID,Activity Date,Activity Type,Elapsed Time,Distance\n1,5/12/25,Ride,60,21.4")
        }
    }

    @Test
    fun zip() {
        val bytes = zip("activities/9.fit.gz" to "x".repeat(50_000), "activities.csv" to "$englishHeader\n$english")
        assertEquals(2, readStravaExport(bytes.inputStream()).rides.size)
        assertThrows(ImportException::class.java) { readStravaExport(zip("photo.txt" to "x").inputStream()) }
        assertThrows(ImportException::class.java) { readStravaExport("no zip".byteInputStream()) }
        val broken = zip("activities.csv" to "$englishHeader\n" + english.repeat(50)).copyOf(150)
        assertThrows(ImportException::class.java) { readStravaExport(broken.inputStream()) }
    }

    private fun zip(vararg files: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            for ((name, text) in files) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }
}
