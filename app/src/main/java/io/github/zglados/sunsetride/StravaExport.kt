package io.github.zglados.sunsetride

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.io.IOException
import java.io.InputStream
import java.io.Reader
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DateTimeParseException
import java.util.Locale
import java.util.zip.ZipInputStream

/** A ride from the Strava account export. The Strava ID keeps a second import from adding it twice. */
@Entity(tableName = "strava_rides")
data class StravaRide(
    @PrimaryKey val id: Long,
    val startEpochSecond: Long,
    val name: String,
    val type: String,
    val indoor: Boolean,
    val elapsedSeconds: Long,
    val movingSeconds: Long?,
    val meters: Double,
    val climbMeters: Double?,
    val kcal: Double?,
) {
    val start: Instant get() = Instant.ofEpochSecond(startEpochSecond)
}

data class StravaExport(
    val rides: List<StravaRide>,
    /** Activity type to count, for everything that is not a bike ride. */
    val otherTypes: Map<String, Int>,
    val unreadable: Int,
)

/** The message is shown to the user. */
class ImportException(message: String) : Exception(message)

/** Reads activities.csv from the export ZIP as a stream, so large exports with GPS files work too. */
fun readStravaExport(input: InputStream): StravaExport {
    try {
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name.substringAfterLast('/') == "activities.csv") {
                    return parseActivities(zip.reader(Charsets.UTF_8))
                }
            }
        }
    } catch (e: IOException) {
        throw ImportException("The file is damaged or not a ZIP file.")
    }
    throw ImportException("This is not a Strava export: activities.csv is missing.")
}

private enum class Column(val required: Boolean, vararg val names: String) {
    ID(true, "activity id", "aktivitäts-id"),
    DATE(true, "activity date", "aktivitätsdatum"),
    NAME(false, "activity name", "name der aktivität"),
    TYPE(true, "activity type", "aktivitätsart", "aktivitätstyp"),
    ELAPSED(true, "elapsed time", "verstrichene zeit"),
    MOVING(false, "moving time", "bewegungszeit"),
    DISTANCE(true, "distance", "distanz"),
    CLIMB(false, "elevation gain", "höhenzunahme"),
    CALORIES(false, "calories", "kalorien"),
}

fun parseActivities(reader: Reader): StravaExport {
    val rows = csvRows(reader).iterator()
    if (!rows.hasNext()) throw ImportException("activities.csv is empty.")
    val header = rows.next().map { Normalizer.normalize(it.trim('\uFEFF', ' '), Normalizer.Form.NFC).lowercase(Locale.ROOT) }
    // Strava repeats some columns: first a rounded value, later the exact one.
    val columns = Column.entries.associateWith { c -> header.indices.filter { header[it] in c.names } }
    val missing = Column.entries.filter { it.required && columns.getValue(it).isEmpty() }
    if (missing.isNotEmpty()) {
        throw ImportException(
            "Unknown export format. Missing: ${missing.joinToString { it.names.first() }}. " +
                "Columns found: ${header.joinToString()}",
        )
    }
    val german = header[columns.getValue(Column.DATE).first()] == "aktivitätsdatum"
    val distance = columns.getValue(Column.DISTANCE)

    val rides = mutableListOf<StravaRide>()
    val other = sortedMapOf<String, Int>()
    val ratios = mutableListOf<Double>()
    var unreadable = 0
    for (row in rows) {
        if (row.all { it.isBlank() }) continue
        fun last(c: Column) = columns.getValue(c).mapNotNull { row.getOrNull(it)?.trim()?.ifEmpty { null } }.lastOrNull()
        fun value(c: Column) = last(c)?.let { number(it, german) }

        val type = last(Column.TYPE)
        if (type != null && !isRide(type)) {
            other.merge(type, 1, Int::plus)
            continue
        }
        val id = last(Column.ID)?.toLongOrNull()
        val start = last(Column.DATE)?.let(::date)
        val elapsed = value(Column.ELAPSED)
        // With two distance columns only the second one is in metres; do not mix them up.
        val exact = row.getOrNull(distance.last())?.let { number(it, german) }
        if (type == null || id == null || start == null || elapsed == null || exact == null) {
            unreadable++
            continue
        }
        if (distance.size > 1) {
            val rounded = row.getOrNull(distance.first())?.let { number(it, german) }
            if (rounded != null && rounded > 1) ratios += exact / rounded
        }
        rides += StravaRide(
            id = id,
            startEpochSecond = start.epochSecond,
            name = last(Column.NAME) ?: type,
            type = type,
            indoor = listOf("virtual", "virtuell", "indoor").any { it in type.lowercase(Locale.ROOT) },
            elapsedSeconds = elapsed.toLong(),
            movingSeconds = value(Column.MOVING)?.toLong(),
            meters = if (distance.size > 1) exact else exact * 1000,
            climbMeters = value(Column.CLIMB),
            kcal = value(Column.CALORIES),
        )
    }
    // Kilometres give 1000, miles 1609. Anything else means that the columns are not what we think.
    if (ratios.isNotEmpty() && ratios.sorted()[ratios.size / 2] !in 900.0..1700.0) {
        throw ImportException("Unknown export format: the distance columns do not fit together.")
    }
    if (rides.isEmpty() && unreadable > 0) {
        throw ImportException("None of the $unreadable rides could be read. The date or number format is unknown.")
    }
    return StravaExport(rides.distinctBy { it.id }, other, unreadable)
}

private val rideType = Regex("""\b(ride|e-?bike|handcycle|velomobile)\b|rad(fahrt|fahren)|bike-?fahrt|gravel-?fahrt""")

/** Unknown types are listed by name in the preview, so a wrongly skipped one is easy to spot. */
private fun isRide(type: String) = rideType.containsMatchIn(type.lowercase(Locale.ROOT))

private fun number(text: String, german: Boolean): Double? {
    val s = text.trim()
    return when {
        german && ',' in s -> s.replace(".", "").replace(',', '.')
        else -> s.replace(",", "")
    }.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
}

private val dateFormats: List<DateTimeFormatter> = listOf(
    "MMM d, yyyy, h:mm:ss a" to Locale.US,
    "MMM d, yyyy, H:mm:ss" to Locale.US,
    "d MMM yyyy, H:mm:ss" to Locale.US,
    "d MMM yyyy, H:mm:ss" to Locale.UK,
    "d.M.yyyy, H:mm:ss" to Locale.GERMANY,
    "d. MMM yyyy, H:mm:ss" to Locale.GERMANY,
    "yyyy-MM-dd H:mm:ss" to Locale.ROOT,
).map { (pattern, locale) -> DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(pattern).toFormatter(locale) }

/** Strava writes the time in UTC and without a zone. */
private fun date(text: String): Instant? {
    val clean = text.trim().replace('\u202F', ' ').replace('\u00A0', ' ')
    for (format in dateFormats) {
        try {
            return LocalDateTime.parse(clean, format).toInstant(ZoneOffset.UTC)
        } catch (_: DateTimeParseException) {
            // try the next format
        }
    }
    return null
}

/** CSV with quoted fields that may contain commas, doubled quotes and line breaks. */
internal fun csvRows(reader: Reader): Sequence<List<String>> = sequence {
    val input = reader.buffered()
    var row = mutableListOf<String>()
    val field = StringBuilder()
    var quoted = false
    var next = input.read()
    while (next != -1) {
        val c = next.toChar()
        next = input.read()
        when {
            quoted && c == '"' && next == '"'.code -> {
                field.append('"')
                next = input.read()
            }
            c == '"' -> quoted = !quoted
            quoted -> field.append(c)
            c == ',' -> {
                row += field.toString()
                field.clear()
            }
            c == '\n' -> {
                row += field.toString()
                field.clear()
                yield(row)
                row = mutableListOf()
            }
            c != '\r' -> field.append(c)
        }
    }
    if (field.isNotEmpty() || row.isNotEmpty()) yield(row + field.toString())
}
