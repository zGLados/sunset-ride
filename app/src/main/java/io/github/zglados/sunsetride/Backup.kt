package io.github.zglados.sunsetride

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Everything the user has set or earned, apart from the rides. */
data class BackupSettings(
    val goals: Goals,
    val autoGoals: Boolean,
    val pauses: List<Pause>,
    val reminder: Reminder,
    val seenBadges: Set<String>,
    val minRideKmh: Int = RideMeter.MIN_KMH,
)

/** What only this app knows. Rides and weight from Health Connect are not in it: Health Connect has its own backup. */
class Backup(
    val created: Instant,
    val settings: BackupSettings,
    val imported: List<StravaRide>,
    val recordings: List<Recording>,
    val picture: ByteArray?,
)

private const val FORMAT = 1
private const val CHUNK = 500

/** Writes the ZIP. The [points] of each recording are read one after the other, because long tracks need much memory. */
suspend fun writeBackup(backup: Backup, out: OutputStream, points: suspend (Recording) -> List<TrackPoint>) {
    ZipOutputStream(out).use { zip ->
        suspend fun file(name: String, write: suspend ((ByteArray) -> Unit) -> Unit) {
            zip.putNextEntry(ZipEntry(name))
            write { zip.write(it) }
            zip.closeEntry()
        }
        val s = backup.settings
        file("settings.csv") { write ->
            val values = listOf(
                "format" to FORMAT, "created" to backup.created, "recordings" to backup.recordings.size, "imported" to backup.imported.size,
                "km" to s.goals.km, "windowHours" to s.goals.windowHours, "ridesPerWeek" to s.goals.ridesPerWeek, "autoGoals" to s.autoGoals,
                "pauses" to pausesToText(s.pauses), "reminder" to s.reminder.on, "leadHours" to s.reminder.leadHours,
                "quietFrom" to s.reminder.quietFrom, "quietTo" to s.reminder.quietTo, "seenBadges" to s.seenBadges.sorted().joinToString(";"),
                "minRideKmh" to s.minRideKmh,
            )
            write(values.joinToString("") { (name, value) -> csvLine(name, value) }.toByteArray())
        }
        file("imported.csv") { write ->
            for (r in backup.imported) {
                val line = csvLine(
                    r.id, r.startEpochSecond, r.name, r.type, r.indoor, r.elapsedSeconds, r.movingSeconds, r.meters, r.climbMeters, r.kcal,
                )
                write(line.toByteArray())
            }
        }
        file("recordings.csv") { write ->
            for (r in backup.recordings) write(csvLine(r.id, r.startMillis, r.endMillis, r.movingMillis, r.meters, r.climbMeters).toByteArray())
        }
        backup.picture?.let { picture -> file("profile.jpg") { write -> write(picture) } }
        file("tracks.csv") { write ->
            for (recording in backup.recordings) {
                val track = points(recording)
                // The number of positions comes first, so a cut file is noticed
                write(csvLine(recording.id, track.size).toByteArray())
                for (part in track.chunked(CHUNK)) {
                    write(part.joinToString("") { csvLine(it.segment, it.time, it.lat, it.lon, it.accuracy, it.altitude, it.speed, it.altitudeAccuracy) }.toByteArray())
                }
            }
        }
    }
}

/**
 * Reads and checks a backup. The recordings arrive before their positions, both with the IDs of the old phone.
 * Fails with an [ImportException] if anything is missing.
 */
suspend fun readBackup(
    input: InputStream, onRecordings: suspend (List<Recording>) -> Unit = {}, onPoints: suspend (List<TrackPoint>) -> Unit = {},
): Backup {
    var values: Map<String, String>? = null
    var imported: List<StravaRide>? = null
    var recordings: List<Recording>? = null
    var picture: ByteArray? = null
    var tracks = false
    try {
        ZipInputStream(input).use { zip ->
            while (true) {
                val name = zip.nextEntry?.name ?: break
                val rows = { csvRows(zip.reader(Charsets.UTF_8)) }
                when (name) {
                    "settings.csv" -> {
                        values = rows().associate { it[0] to it[1] }
                        if (values["format"]?.toIntOrNull()?.let { it > FORMAT } == true) {
                            throw ImportException("This backup comes from a newer version of the app. Update the app first.")
                        }
                    }
                    "imported.csv" -> imported = rows().map(::importedRide).toList()
                    "recordings.csv" -> {
                        val list = rows().map(::recording).toList()
                        recordings = list
                        onRecordings(list)
                    }
                    "profile.jpg" -> picture = zip.readBytes()
                    "tracks.csv" -> {
                        readTracks(rows().iterator(), recordings ?: throw IOException("No recordings"), onPoints)
                        tracks = true
                    }
                }
            }
        }
        val v = values ?: throw ImportException("This is not a backup of Sunset Ride.")
        if (!tracks || imported?.size != v.getValue("imported").toInt() || recordings?.size != v.getValue("recordings").toInt()) {
            throw IOException("Incomplete")
        }
        return Backup(Instant.parse(v.getValue("created")), settings(v), imported, recordings, picture)
    } catch (e: Exception) {
        when (e) {
            is IOException, is IllegalArgumentException, is IndexOutOfBoundsException, is NoSuchElementException, is java.time.DateTimeException ->
                throw ImportException("The file is damaged or not a backup of Sunset Ride.")
            else -> throw e
        }
    }
}

private suspend fun readTracks(rows: Iterator<List<String>>, recordings: List<Recording>, onPoints: suspend (List<TrackPoint>) -> Unit) {
    for (recording in recordings) {
        val (id, count) = rows.next()
        if (id.toLong() != recording.id) throw IOException("Wrong track")
        var left = count.toInt()
        while (left > 0) {
            val part = List(minOf(left, CHUNK)) {
                val r = rows.next()
                val gps = GpsPoint(
                    r[1].toLong(), r[2].toDouble(), r[3].toDouble(), r[4].toFloat(), r[5].optional()?.toDouble(), r[6].optional()?.toFloat(),
                    r.getOrNull(7)?.optional()?.toFloat(), // not in backups before v0.0.11
                )
                TrackPoint(recording.id, r[0].toInt(), gps)
            }
            onPoints(part)
            left -= part.size
        }
    }
}

private fun String.optional() = ifEmpty { null }

private fun importedRide(r: List<String>) = StravaRide(
    r[0].toLong(), r[1].toLong(), r[2], r[3], r[4].toBooleanStrict(), r[5].toLong(), r[6].optional()?.toLong(), r[7].toDouble(),
    r[8].optional()?.toDouble(), r[9].optional()?.toDouble(),
)

private fun recording(r: List<String>) =
    Recording(r[0].toLong(), r[1].toLong(), r[2].toLong(), r[3].toLong(), r[4].toDouble(), r[5].toDouble())

private fun settings(v: Map<String, String>): BackupSettings {
    fun int(name: String) = v.getValue(name).toInt()
    return BackupSettings(
        Goals(int("km").coerceIn(Goals.KM), int("windowHours").coerceIn(Goals.WINDOW), int("ridesPerWeek").coerceIn(Goals.RIDES)),
        v.getValue("autoGoals").toBooleanStrict(),
        pausesFromText(v.getValue("pauses")),
        Reminder(
            v.getValue("reminder").toBooleanStrict(), int("leadHours").takeIf { it in Reminder.LEADS } ?: Reminder().leadHours,
            int("quietFrom").coerceIn(0, 23), int("quietTo").coerceIn(0, 23),
        ),
        v.getValue("seenBadges").split(";").filter { it.isNotEmpty() }.toSet(),
        v["minRideKmh"]?.toInt()?.coerceIn(RideMeter.MIN_KMH_RANGE) ?: RideMeter.MIN_KMH, // not in backups before v0.0.13
    )
}

/** Goals, reminder and slowest riding speed come from the backup, pauses and seen badges of both are kept. */
fun BackupSettings.addedTo(now: BackupSettings) = copy(
    pauses = (now.pauses + pauses.filter { old -> now.pauses.none { it.start == old.start || old.touches(it.start, it.end ?: Instant.MAX) } })
        .sortedBy { it.start },
    seenBadges = now.seenBadges + seenBadges,
)
