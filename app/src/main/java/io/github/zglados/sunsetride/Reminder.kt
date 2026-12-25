package io.github.zglados.sunsetride

import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Settings of the reminder before the workout window ends. Quiet hours are full hours; the same hour twice means none. */
data class Reminder(val on: Boolean = false, val leadHours: Int = 12, val quietFrom: Int = 21, val quietTo: Int = 8) {
    /** The quiet period around [time], or null. */
    fun quiet(time: Instant, zone: ZoneId): Pair<Instant, Instant>? {
        if (quietFrom == quietTo) return null
        val today = time.atZone(zone).toLocalDate()
        return listOf(today.minusDays(1), today).map { day ->
            val lastDay = if (quietTo > quietFrom) day else day.plusDays(1)
            day.atTime(LocalTime.of(quietFrom, 0)).atZone(zone).toInstant() to
                lastDay.atTime(LocalTime.of(quietTo, 0)).atZone(zone).toInstant()
        }.firstOrNull { (from, to) -> time >= from && time < to }
    }

    companion object {
        val LEADS = listOf(6, 12, 24)

        /** Android may deliver a bit late, so stay clear of the quiet hours. */
        val MARGIN: Duration = Duration.ofMinutes(30)
    }
}

/**
 * When to remind of a window from [open] to [end]: [Reminder.leadHours] before its end. If that is in the quiet
 * hours, shortly before them; if that is over too, right after them. Null if the window has closed by then.
 */
fun reminderTime(open: Instant, end: Instant, now: Instant, reminder: Reminder, zone: ZoneId): Instant? {
    val earliest = maxOf(open, now)
    val wanted = maxOf(end.minus(Duration.ofHours(reminder.leadHours.toLong())), earliest)
    val (quietStart, quietEnd) = reminder.quiet(wanted, zone) ?: return wanted.takeIf { it < end }
    val before = quietStart.minus(Reminder.MARGIN)
    return (if (before >= earliest) before else quietEnd).takeIf { it < end }
}
