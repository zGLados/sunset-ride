package io.github.zglados.sunsetride

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** What the widget needs of the rides. Saved, so it can be drawn at any time without reading Health Connect. */
data class WidgetRides(
    /** Start and distance of the rides of the last 8 calendar weeks. */
    val recent: List<Pair<Long, Double>> = emptyList(),
    /** Start of each workout, for the weeks in a row. */
    val workouts: List<Long> = emptyList(),
) {
    fun toText() = recent.joinToString(";") { "${it.first},${it.second}" } + "|" + workouts.joinToString(";")

    companion object {
        private const val RECENT_DAYS = 57L

        fun of(rides: List<Ride>, now: Instant) = WidgetRides(
            rides.filter { it.start > now.minus(Duration.ofDays(RECENT_DAYS)) && it.km != null }.map { it.start.epochSecond to it.km!! },
            workouts(rides).map { it.start.epochSecond },
        )

        /** Unreadable parts are left out. */
        fun fromText(text: String): WidgetRides {
            val (recent, workouts) = (text.split("|") + "").let { it[0] to it[1] }
            return WidgetRides(
                recent.split(";").mapNotNull { part ->
                    val values = part.split(",")
                    val km = values.getOrNull(1)?.toDoubleOrNull()
                    values[0].toLongOrNull()?.let { start -> km?.let { start to it } }
                },
                workouts.split(";").mapNotNull { it.toLongOrNull() },
            )
        }
    }
}

/** Everything the widget shows at one moment. */
data class WidgetState(val fitness: Fitness, val km: Double, val goalKm: Int, val weeks: Int, val weekKm: List<Double>)

fun widgetState(progress: Progress, rides: WidgetRides, now: Instant, goals: Goals, pauses: List<Pause>, zone: ZoneId = ZoneId.systemDefault()): WidgetState {
    fun ride(start: Long, km: Double?) = Ride(Instant.ofEpochSecond(start), 0, null, false, km, null, null)
    val recent = rides.recent.map { ride(it.first, it.second) }
    return WidgetState(
        progress.at(now, goals, pauses),
        sevenDays(recent, now).sumOf { it.km ?: 0.0 }, goals.km,
        weeksOfWorkouts(rides.workouts.map { ride(it, null) }, now, goals, pauses),
        bars(recent, now, monthly = false, Metric.DISTANCE, zone).map { it.value },
    )
}

/** Short enough for the space. [short] and [shortDetail] are for two tiles, [chip] for the middle of the ring. */
data class WidgetText(val title: String, val detail: String, val short: String, val shortDetail: String, val chip: String)

fun widgetText(fitness: Fitness): WidgetText {
    val until = fitness.until?.let { date(it, "EEE HH:mm") }.orEmpty()
    val level = "Level ${fitness.level}/4"
    // The exact time stays right even when Android delays the next refresh.
    return when (fitness.phase) {
        Phase.NONE -> WidgetText("Go for a ride", "${Rules.MIN_MINUTES} min in a day", "Ride", level, "Ride!")
        Phase.REST -> WidgetText("Resting", "Opens $until", "Resting", until, "Rest")
        Phase.OPEN -> timeLeft(fitness.left).let { WidgetText("$it left", "Ride by $until", it, until, it) }
        Phase.MISSED -> WidgetText("Missed", "Level is dropping", "Missed", level, "Ride!")
        Phase.PAUSED -> WidgetText("Paused", "Since ${date(fitness.pausedSince!!, "EEE d MMM")}", "Paused", level, "Pause")
    }
}

/** The layouts with the smallest space they fit into, in dp. A widget gets the closest one that is not too big. */
enum class WidgetSize(val layout: Int, val width: Int, val height: Int) {
    ONE(R.layout.widget_one, 40, 40),
    SMALL(R.layout.widget_small, 125, 40),
    ROW(R.layout.ride_widget, 170, 61),
    WIDE(R.layout.widget_wide, 270, 61),
    SQUARE(R.layout.widget_square, 110, 135),
    BIG(R.layout.widget_big, 270, 135),
    HUGE(R.layout.widget_huge, 270, 235);

    companion object {
        /** The same choice that Android 12 and newer make by themselves. */
        fun of(width: Int, height: Int): WidgetSize = entries.filter { it.width <= width && it.height <= height }.minByOrNull {
            (width - it.width) * (width - it.width) + (height - it.height) * (height - it.height)
        } ?: ONE
    }
}
